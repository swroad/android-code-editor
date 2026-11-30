package app.pocketcode.editor

import android.graphics.Rect
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import io.github.rosemoe.sora.event.ScrollEvent
import io.github.rosemoe.sora.event.SelectionChangeEvent
import io.github.rosemoe.sora.event.Unsubscribe
import io.github.rosemoe.sora.widget.component.EditorAutoCompletion
import io.github.rosemoe.sora.widget.component.EditorCompletionAdapter
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The completion list, sized and placed for a phone:
 *
 * - rows and text follow the editor's font size (Sora used fixed 45 dp rows);
 * - it opens right under the line being typed, starting at the cursor, at most [MAX_ROWS] rows
 *   tall (Sora used 7/8 of the screen width on phones and up to 200 dp);
 * - above the line when there is no room below;
 * - it closes when the code scrolls, the cursor moves, or the screen is touched anywhere else.
 */
class PocketCompletion(private val ed: PocketCodeEditor) : EditorAutoCompletion(ed) {

    init {
        setAdapter(ScaledCompletionAdapter(ed))
    }

    private val rowsToShow get() = min(max(adapter?.count ?: 0, 1), MAX_ROWS)

    override fun updateCompletionWindowPosition(scrollEditor: Boolean) {
        val dp = ed.dpUnit
        val cursor = ed.cursor
        val rowHeight = ed.rowHeight
        val offset = ed.layout.getCharLayoutOffset(cursor.rightLine, cursor.rightColumn)
        val lineBottom = offset[0] - ed.offsetY
        val cursorX = ed.measureTextRegionOffset() + offset[1] - ed.offsetX
        val itemHeight = adapter?.itemHeight ?: rowHeight
        val wanted = itemHeight * rowsToShow

        val scale = ed.textSizePx / (14 * ed.resources.displayMetrics.scaledDensity)
        val width = min(ed.width - (8 * dp).toInt(), (260 * dp * scale.coerceIn(0.8f, 1.6f)).roundToInt())
        val left = (cursorX - 16 * dp).coerceIn(4 * dp, max(4 * dp, ed.width - width - 4 * dp))

        val gap = 2 * dp
        val below = ed.height - lineBottom - gap
        val above = lineBottom - rowHeight - gap
        val top: Float
        val maxHeight: Int
        if (below >= wanted || below >= above) {
            maxHeight = min(wanted.toFloat(), below).toInt().coerceAtLeast(itemHeight)
            top = lineBottom + gap
        } else {
            maxHeight = min(wanted.toFloat(), above).toInt().coerceAtLeast(itemHeight)
            top = lineBottom - rowHeight - gap - maxHeight
        }
        setMaxHeight(maxHeight)
        setLocation((left + ed.offsetX).toInt(), (top + ed.offsetY).toInt())
        setSize(width, min(height.takeIf { it > 0 } ?: maxHeight, maxHeight))
    }

    /** Moving the cursor yourself (arrows, volume keys, a tap) closes the list; typing keeps it. */
    override fun onSelectionChange(event: SelectionChangeEvent, unsubscribe: Unsubscribe) {
        if (event.cause == SelectionChangeEvent.CAUSE_KEYBOARD_OR_CODE || event.cause == SelectionChangeEvent.CAUSE_LONG_PRESS) {
            hide()
            return
        }
        super.onSelectionChange(event, unsubscribe)
    }

    /** Any scrolling by the user closes the list, instead of dragging it along. */
    override fun onEditorScroll(event: ScrollEvent, unsubscribe: Unsubscribe) {
        if (event.cause == ScrollEvent.CAUSE_USER_DRAG || event.cause == ScrollEvent.CAUSE_USER_FLING ||
            event.cause == ScrollEvent.CAUSE_SCALE_TEXT
        ) {
            hide()
            return
        }
        super.onEditorScroll(event, unsubscribe)
    }

    /** Called for every touch in the app window; the list itself is a separate window. */
    fun onTouchOutsideList(event: MotionEvent) {
        if (!isShowing || event.actionMasked != MotionEvent.ACTION_DOWN) return
        // Touches on the code are handled by the editor (a tap closes, a swipe scrolls and closes).
        val r = Rect()
        if (ed.getGlobalVisibleRect(r) && r.contains(event.rawX.toInt(), event.rawY.toInt())) return
        hide()
    }

    companion object {
        const val MAX_ROWS = 5
    }
}

/** Completion rows as tall as an editor line, with text in the editor's font size. */
private class ScaledCompletionAdapter(private val ed: PocketCodeEditor) : EditorCompletionAdapter() {

    override fun getItemHeight(): Int = max((ed.rowHeight * 1.15f).roundToInt(), (28 * ed.dpUnit).roundToInt())

    override fun getView(pos: Int, convertView: View?, parent: ViewGroup?, isCurrentCursorPosition: Boolean): View {
        val row = (convertView as? LinearLayout) ?: createRow()
        val item = getItem(pos)
        val textPx = ed.textSizePx
        val icon = row.getChildAt(0) as ImageView
        val label = row.getChildAt(1) as TextView
        val desc = row.getChildAt(2) as TextView

        val iconSize = (itemHeight * 0.55f).roundToInt()
        icon.layoutParams = (icon.layoutParams as LinearLayout.LayoutParams).apply { width = iconSize; height = iconSize }
        icon.setImageDrawable(item.icon)
        icon.visibility = if (item.icon != null) View.VISIBLE else View.GONE

        label.text = item.label
        label.setTextSize(TypedValue.COMPLEX_UNIT_PX, textPx * 0.95f)
        label.setTextColor(getThemeColor(EditorColorScheme.COMPLETION_WND_TEXT_PRIMARY))

        desc.text = item.desc
        desc.visibility = if (item.desc.isNullOrEmpty()) View.GONE else View.VISIBLE
        desc.setTextSize(TypedValue.COMPLEX_UNIT_PX, textPx * 0.75f)
        desc.setTextColor(getThemeColor(EditorColorScheme.COMPLETION_WND_TEXT_SECONDARY))

        row.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, itemHeight)
        row.setBackgroundColor(if (isCurrentCursorPosition) getThemeColor(EditorColorScheme.COMPLETION_WND_ITEM_CURRENT) else 0)
        row.tag = pos
        return row
    }

    private fun createRow(): LinearLayout {
        val pad = (8 * ed.dpUnit).roundToInt()
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(pad, 0, pad, 0)
            addView(ImageView(context), LinearLayout.LayoutParams(0, 0).apply { marginEnd = pad })
            addView(
                TextView(context).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    typeface = ed.typefaceText
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
            )
            addView(
                TextView(context).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = pad },
            )
        }
    }
}
