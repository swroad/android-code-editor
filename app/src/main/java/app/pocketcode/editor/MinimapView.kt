package app.pocketcode.editor

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * VS Code's minimap: the whole file in miniature at the right edge of the editor, each character
 * a small block in its syntax color, with a slider over the part that is on screen.
 *
 * Touching the map jumps there; dragging it (or the slider) scrolls the editor. Like VS Code, a
 * file taller than the map scrolls the map along with the editor.
 */
@SuppressLint("ViewConstructor")
class MinimapView(context: Context, private val editor: PocketCodeEditor) : View(context) {
    private val density = resources.displayMetrics.density
    /** Height of one line in the map (VS Code draws 2 px per line at scale 1). */
    private val lineHeight = 2.2f * density
    /** Width of one character; [MAX_COLUMNS] characters fill the map. */
    private val charWidth get() = (width - padding * 2) / MAX_COLUMNS
    private val padding = 4f * density
    private val paint = Paint()
    private var dragOffset = 0f
    private var dragging = false

    init {
        editor.onDrawn = ::onEditorDrawn
    }

    /** As tall as the file in miniature, at most as tall as the editor. */
    private fun desiredHeight(available: Int): Int = min(available, (lineCount * lineHeight + padding).roundToInt())

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val available = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), desiredHeight(available))
    }

    private fun onEditorDrawn() {
        val available = (parent as? View)?.height ?: height
        if (available > 0 && desiredHeight(available) != height) requestLayout() else invalidate()
    }

    private val lineCount get() = editor.text.lineCount

    /** First line drawn at the top of the map. */
    private fun mapFirstLine(): Float {
        val visibleLines = height / lineHeight
        if (lineCount <= visibleLines) return 0f
        val maxY = editor.scrollMaxY.coerceAtLeast(1)
        val ratio = editor.offsetY.toFloat() / maxY
        return ratio * (lineCount - visibleLines)
    }

    private fun editorFirstLine(): Float = editor.offsetY.toFloat() / editor.rowHeight.coerceAtLeast(1)
    private fun editorVisibleLines(): Float = editor.height.toFloat() / editor.rowHeight.coerceAtLeast(1)

    override fun onDraw(canvas: Canvas) {
        val scheme = editor.colorScheme
        val bg = scheme.getColor(EditorColorScheme.WHOLE_BACKGROUND)
        paint.color = Color.argb(235, Color.red(bg), Color.green(bg), Color.blue(bg))
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        // A faint line between the code and the map.
        paint.color = (scheme.getColor(EditorColorScheme.LINE_DIVIDER) and 0x00FFFFFF) or 0x40000000
        canvas.drawRect(0f, 0f, density, height.toFloat(), paint)

        val text = editor.text
        val first = mapFirstLine()
        val firstLine = first.toInt()
        val shift = (first - firstLine) * lineHeight
        val lines = min(lineCount - firstLine, (height / lineHeight).toInt() + 2)
        val spans = editor.styles?.spans
        val normal = scheme.getColor(EditorColorScheme.TEXT_NORMAL)
        val cw = charWidth
        for (i in 0 until lines) {
            val line = firstLine + i
            val top = i * lineHeight - shift
            val lineText = try {
                text.getLine(line)
            } catch (e: Exception) {
                break
            }
            val length = min(lineText.length, MAX_COLUMNS)
            if (length == 0) continue
            val lineSpans = try {
                spans?.read()?.getSpansOnLine(line)
            } catch (e: Exception) {
                null
            }
            var spanIndex = 0
            var color = normal
            var col = 0
            while (col < length) {
                // Advance to the span that covers this column.
                if (lineSpans != null) {
                    while (spanIndex + 1 < lineSpans.size && lineSpans[spanIndex + 1].column <= col) spanIndex++
                    color = lineSpans.getOrNull(spanIndex)?.let { scheme.getColor(it.foregroundColorId) } ?: normal
                }
                val c = lineText[col]
                if (c == ' ' || c == '\t') {
                    col++
                    continue
                }
                // One rectangle per run of visible characters with the same color.
                var end = col + 1
                while (end < length && lineText[end] != ' ' && lineText[end] != '\t' &&
                    (lineSpans == null || spanIndex + 1 >= lineSpans.size || lineSpans[spanIndex + 1].column > end)
                ) end++
                paint.color = (color and 0x00FFFFFF) or 0xB0000000.toInt()
                val left = padding + col * cw
                canvas.drawRect(left, top + lineHeight * 0.15f, left + (end - col) * cw, top + lineHeight * 0.85f, paint)
                col = end
            }
        }

        // The slider: the lines currently on screen.
        val sliderTop = (editorFirstLine() - first) * lineHeight
        val sliderHeight = max(editorVisibleLines() * lineHeight, 12 * density)
        paint.color = if (dragging) 0x50808080 else 0x30808080
        canvas.drawRect(0f, sliderTop, width.toFloat(), sliderTop + sliderHeight, paint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val first = mapFirstLine()
                val sliderTop = (editorFirstLine() - first) * lineHeight
                val sliderHeight = max(editorVisibleLines() * lineHeight, 12 * density)
                // Grabbing the slider keeps its offset; tapping elsewhere centers the slider there.
                dragOffset = if (event.y in sliderTop..(sliderTop + sliderHeight)) event.y - sliderTop else sliderHeight / 2
                dragging = true
                scrollTo(event.y)
            }
            MotionEvent.ACTION_MOVE -> scrollTo(event.y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                invalidate()
            }
        }
        return true
    }

    /** Scrolls the editor so that the slider's top is at [y] minus the grab offset. */
    private fun scrollTo(y: Float) {
        val visibleMapLines = height / lineHeight
        val sliderY = y - dragOffset
        val targetLine = if (lineCount <= visibleMapLines) {
            sliderY / lineHeight
        } else {
            // The map scrolls too: solve for the editor position whose slider lands under the finger.
            val maxY = editor.scrollMaxY.coerceAtLeast(1).toFloat()
            val rowHeight = editor.rowHeight.coerceAtLeast(1).toFloat()
            val k = (lineCount - visibleMapLines) / maxY
            // sliderY / lineHeight = offsetY / rowHeight - offsetY * k
            val offset = (sliderY / lineHeight) / (1f / rowHeight - k)
            offset / rowHeight
        }
        val maxY = editor.scrollMaxY
        val newY = (targetLine * editor.rowHeight).roundToInt().coerceIn(0, max(maxY, 0))
        val scroller = editor.scroller
        scroller.forceFinished(true)
        scroller.startScroll(scroller.currX, scroller.currY, 0, newY - scroller.currY, 0)
        scroller.abortAnimation()
        editor.invalidate()
        invalidate()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        if (editor.onDrawn != null) editor.onDrawn = null
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        editor.onDrawn = ::onEditorDrawn
    }

    companion object {
        const val MAX_COLUMNS = 80
    }
}
