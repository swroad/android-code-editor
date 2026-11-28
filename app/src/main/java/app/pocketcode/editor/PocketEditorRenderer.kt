package app.pocketcode.editor

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import io.github.rosemoe.sora.widget.EditorRenderer
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme

/**
 * Marks the bracket pair next to the cursor the way VS Code does: a box behind the two characters
 * (editorBracketMatch.background and .border), leaving the glyphs exactly as the theme colored them.
 *
 * Sora paints the pair a second time on top of the finished text, in bold (FILL_AND_STROKE), so the
 * brackets looked thicker whenever the cursor touched them. Here the box is drawn together with the
 * other row backgrounds (current line, search matches, selection), before any text, and the
 * overlay pass is skipped.
 */
class PocketEditorRenderer(private val ed: PocketCodeEditor) : EditorRenderer(ed) {
    private val box = RectF()
    private val fill = Paint()
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val start = FloatArray(2)
    private val end = FloatArray(2)

    override fun patchHighlightedDelimiters(canvas: Canvas, textOffset: Float) {
        // Drawn under the text by patchSnippetRegions instead.
    }

    /** Called by drawRows after the row backgrounds and before the text. */
    override fun patchSnippetRegions(canvas: Canvas, textOffset: Float) {
        drawMatchingBrackets(canvas, textOffset)
        super.patchSnippetRegions(canvas, textOffset)
    }

    private fun drawMatchingBrackets(canvas: Canvas, textOffset: Float) {
        if (!ed.props.highlightMatchingDelimiters || ed.cursor.isSelected || ed.hasComposingText()) return
        val pair = ed.foundBracketPair() ?: return
        val scheme = ed.colorScheme
        fill.color = scheme.getColor(EditorColorScheme.HIGHLIGHTED_DELIMITERS_BACKGROUND)
        border.color = scheme.getColor(EditorColorScheme.HIGHLIGHTED_DELIMITERS_UNDERLINE)
        border.strokeWidth = ed.dpUnit.coerceAtLeast(1f)
        drawBox(canvas, textOffset, pair.leftIndex, pair.leftLength)
        drawBox(canvas, textOffset, pair.rightIndex, pair.rightLength)
    }

    private fun drawBox(canvas: Canvas, textOffset: Float, index: Int, length: Int) {
        val text = ed.text
        if (index < 0 || length <= 0 || index + length > text.length) return
        val pos = text.indexer.getCharPosition(index)
        val line = pos.line
        val column = pos.column
        if (column + length > text.getColumnCount(line)) return
        val layout = ed.layout
        val row = layout.getRowIndexForPosition(index)
        if (row < ed.firstVisibleRow || row > ed.lastVisibleRow) return

        layout.getCharLayoutOffset(line, column, start)
        layout.getCharLayoutOffset(line, column + length, end)
        val left = textOffset + start[1]
        // With word wrap the end of the bracket can fall at the start of the next row.
        val right = if (end[0] == start[0] && end[1] > start[1]) {
            textOffset + end[1]
        } else {
            left + paintGeneral.measureText(text.getLine(line), column, column + length)
        }
        box.set(left, (getRowTopForBackground(row) - ed.offsetY).toFloat(), right, (getRowBottomForBackground(row) - ed.offsetY).toFloat())

        if (Color.alpha(fill.color) != 0) canvas.drawRect(box, fill)
        if (Color.alpha(border.color) != 0) {
            val half = border.strokeWidth / 2f
            box.inset(half, half)
            canvas.drawRect(box, border)
        }
    }
}
