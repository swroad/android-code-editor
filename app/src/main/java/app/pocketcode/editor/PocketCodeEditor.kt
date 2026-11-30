package app.pocketcode.editor

import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import io.github.rosemoe.sora.lang.brackets.PairedBracket
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.EditorRenderer

/**
 * Sora's CodeEditor with VS Code's typing behavior around auto-closed pairs:
 *
 * - typing a closing bracket or quote right before the same character moves over it
 *   ("autoClosingOvertype"), so typing `(` then `)` gives `()` instead of `())`;
 * - backspace between an empty pair deletes both halves ("autoClosingDelete").
 *
 * It also draws the matching bracket pair as a box behind the text (see [PocketEditorRenderer]),
 * and locks a drag to one direction for the whole gesture (see [dispatchTouchEvent]).
 */
class PocketCodeEditor(context: Context) : CodeEditor(context) {
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val longPressTimeout = ViewConfiguration.getLongPressTimeout()
    private var downX = 0f
    private var downY = 0f
    private var axis = AXIS_UNDECIDED

    /**
     * Sora picks the scroll direction again for every move event, so a vertical swipe whose finger
     * drifts sideways for a moment scrolled sideways for that moment. At the left edge that
     * sideways part cannot scroll at all, and the page seemed to catch while flicking through
     * code. Like ScrollView and RecyclerView, the direction is decided once, when the finger has
     * moved past the touch slop, and the other coordinate is held still until the finger lifts.
     * Pinch zoom, long-press selection, selection handles and scroll bar dragging are left alone.
     */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                axis = AXIS_UNDECIDED
            }
            MotionEvent.ACTION_POINTER_DOWN -> axis = AXIS_FREE
            MotionEvent.ACTION_MOVE -> if (axis == AXIS_UNDECIDED) decideAxis(event)
        }
        val locked = axis == AXIS_VERTICAL || axis == AXIS_HORIZONTAL
        val action = event.actionMasked
        if (!locked || event.pointerCount != 1 ||
            (action != MotionEvent.ACTION_MOVE && action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL)
        ) {
            return super.dispatchTouchEvent(event)
        }
        // The up event is locked too, or the fling velocity would see the sideways jump.
        val copy = MotionEvent.obtain(event)
        return try {
            if (axis == AXIS_VERTICAL) copy.setLocation(downX, event.y) else copy.setLocation(event.x, downY)
            super.dispatchTouchEvent(copy)
        } finally {
            copy.recycle()
        }
    }

    private fun decideAxis(event: MotionEvent) {
        val handler = eventHandler
        if (event.pointerCount != 1 || handler.hasAnyHeldHandle() || handler.holdVerticalScrollBar() ||
            handler.holdHorizontalScrollBar() || handler.isScaling
        ) {
            axis = AXIS_FREE
            return
        }
        // Held still long enough for a long press: that drags a selection, in any direction.
        if (event.eventTime - event.downTime >= longPressTimeout) {
            axis = AXIS_FREE
            return
        }
        val dx = kotlin.math.abs(event.x - downX)
        val dy = kotlin.math.abs(event.y - downY)
        if (dx <= touchSlop && dy <= touchSlop) return
        // Reading code is mostly up and down, so sideways needs a clearly sideways swipe.
        axis = if (dx > dy * 1.5f) AXIS_HORIZONTAL else AXIS_VERTICAL
    }

    override fun onCreateRenderer(): EditorRenderer = PocketEditorRenderer(this)

    /** The bracket pair around the cursor, found by the language's bracket provider. */
    fun foundBracketPair(): PairedBracket? = styleDelegate?.foundBracketPair

    override fun commitText(text: CharSequence, applyAutoIndent: Boolean, applySymbolCompletion: Boolean) {
        if (applySymbolCompletion && props.symbolPairAutoCompletion && text.length == 1 && !cursor.isSelected) {
            val ch = text[0]
            if (ch in OVERTYPE) {
                val line = cursor.leftLine
                val col = cursor.leftColumn
                val content = this.text
                val lineLength = content.getColumnCount(line)
                val escaped = col > 0 && content.charAt(line, col - 1) == '\\'
                if (col < lineLength && content.charAt(line, col) == ch && !escaped) {
                    setSelection(line, col + 1)
                    return
                }
            }
        }
        super.commitText(text, applyAutoIndent, applySymbolCompletion)
    }

    override fun deleteText() {
        if (!cursor.isSelected && props.symbolPairAutoCompletion) {
            val line = cursor.leftLine
            val col = cursor.leftColumn
            val content = text
            if (col > 0 && col < content.getColumnCount(line)) {
                val before = content.charAt(line, col - 1)
                val after = content.charAt(line, col)
                if (PAIRS[before] == after) {
                    content.delete(line, col - 1, line, col + 1)
                    return
                }
            }
        }
        super.deleteText()
    }

    companion object {
        private const val AXIS_UNDECIDED = 0
        private const val AXIS_VERTICAL = 1
        private const val AXIS_HORIZONTAL = 2
        private const val AXIS_FREE = 3
        private const val OVERTYPE = ")]}\"'`"
        private val PAIRS = mapOf('(' to ')', '[' to ']', '{' to '}', '"' to '"', '\'' to '\'', '`' to '`')
    }
}
