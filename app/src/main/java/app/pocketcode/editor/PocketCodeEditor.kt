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

    /** The coordinate held still while the gesture is locked to the other direction. */
    private var anchorX = 0f
    private var anchorY = 0f
    private var lastX = 0f
    private var lastY = 0f

    /**
     * Sora picks the scroll direction again for every move event, so a vertical swipe whose finger
     * drifts sideways for a moment scrolled sideways for that moment (and not at all at the left
     * edge). Like ScrollView and RecyclerView, the direction is decided once the finger has moved
     * past the touch slop, and the other coordinate is held still until the finger lifts.
     *
     * A thumb swipe often starts sideways, so the decision leans hard towards vertical: sideways
     * only for a clearly sideways start that can actually scroll that way, and a "sideways" swipe
     * that keeps going up or down turns vertical. Otherwise a whole swipe could be lost at the
     * left edge, where sideways cannot move.
     *
     * Pinch zoom, long-press selection, selection handles and scroll bar dragging are left alone.
     */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                lastX = downX
                lastY = downY
                axis = AXIS_UNDECIDED
            }
            MotionEvent.ACTION_POINTER_DOWN -> axis = AXIS_FREE
            MotionEvent.ACTION_MOVE -> when (axis) {
                AXIS_UNDECIDED -> decideAxis(event)
                AXIS_HORIZONTAL -> {
                    val dx = kotlin.math.abs(event.x - downX)
                    val dy = kotlin.math.abs(event.y - downY)
                    if (dy > touchSlop * 3 && dy > dx) lockTo(AXIS_VERTICAL)
                }
            }
        }
        val locked = axis == AXIS_VERTICAL || axis == AXIS_HORIZONTAL
        val action = event.actionMasked
        if (!locked || event.pointerCount != 1 ||
            (action != MotionEvent.ACTION_MOVE && action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL)
        ) {
            if (event.pointerCount == 1) {
                lastX = event.x
                lastY = event.y
            }
            return super.dispatchTouchEvent(event)
        }
        // The up event is locked too, or the fling velocity would see the sideways jump.
        val copy = MotionEvent.obtain(event)
        return try {
            if (axis == AXIS_VERTICAL) copy.setLocation(anchorX, event.y) else copy.setLocation(event.x, anchorY)
            lastX = copy.x
            lastY = copy.y
            super.dispatchTouchEvent(copy)
        } finally {
            copy.recycle()
        }
    }

    /** Holds the other coordinate where the editor last saw it, so locking causes no jump. */
    private fun lockTo(newAxis: Int) {
        axis = newAxis
        anchorX = lastX
        anchorY = lastY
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
        val moveX = event.x - downX
        val dx = kotlin.math.abs(moveX)
        val dy = kotlin.math.abs(event.y - downY)
        if (dx <= touchSlop && dy <= touchSlop) return
        lockTo(if (dx > dy * 2f && canScrollSideways(moveX)) AXIS_HORIZONTAL else AXIS_VERTICAL)
    }

    /** Whether a finger moving by [moveX] (right is positive) can scroll the code sideways. */
    private fun canScrollSideways(moveX: Float): Boolean {
        if (isWordwrap || scrollMaxX <= 0) return false
        val x = scroller.currX
        return if (moveX > 0) x > 0 else x < scrollMaxX
    }

    override fun onCreateRenderer(): EditorRenderer = PocketEditorRenderer(this)

    /** The bracket pair around the cursor, found by the language's bracket provider. */
    fun foundBracketPair(): PairedBracket? = styleDelegate?.foundBracketPair

    /** Called after every frame the editor draws; the minimap repaints with it. */
    var onDrawn: (() -> Unit)? = null

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        onDrawn?.invoke()
    }

    /** Set from the document's language and the indentation settings (EditorFactory.applySettings). */
    var languageId: LanguageId = LanguageId.PlainText
    var indentUnit: String = "    "

    override fun commitText(text: CharSequence, applyAutoIndent: Boolean, applySymbolCompletion: Boolean) {
        if (applyAutoIndent && props.autoIndent && text.length == 1 && text[0] == '\n' && !cursor.isSelected && isEditable) {
            enterWithIndent()
            return
        }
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

    /**
     * Enter goes through the language's newline handlers before commitText, and Sora's TextMate
     * handler did not indent after Python's `if x:`, so Enter is handled here first. Lines in a
     * comment keep the TextMate handler, which continues documentation comments with " * ".
     */
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        if ((keyCode == android.view.KeyEvent.KEYCODE_ENTER || keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER) &&
            !event.isCtrlPressed && !event.isAltPressed && !event.isShiftPressed &&
            isEditable && props.autoIndent && !cursor.isSelected && !inCommentLine() &&
            // With the completion list open, Enter picks the highlighted suggestion.
            !getComponent(io.github.rosemoe.sora.widget.component.EditorAutoCompletion::class.java).isShowing
        ) {
            enterWithIndent()
            ensureSelectionVisible()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun inCommentLine(): Boolean {
        if (languageId == LanguageId.Python) return false
        val t = text.getLineString(cursor.leftLine).trimStart()
        return t.startsWith("/*") || t.startsWith("*") || t.startsWith("//")
    }

    /** Enter, indented by [AutoIndent] (Sora's TextMate handler did not indent after Python's `if x:`). */
    private fun enterWithIndent() {
        val line = cursor.leftLine
        val col = cursor.leftColumn
        val lineText = text.getLineString(line)
        val enter = AutoIndent.onEnter(languageId, lineText.substring(0, col), lineText.substring(col), indentUnit, tabWidth)
        super.commitText(enter.beforeCursor + enter.afterCursor, false, false)
        if (enter.afterCursor.isNotEmpty()) {
            val lines = enter.beforeCursor.count { it == '\n' }
            setSelection(line + lines, enter.beforeCursor.substringAfterLast('\n').length)
        }
    }

    /** When the last single-character delete happened (see [onCreateInputConnection]). */
    private var lastDeleteAt = 0L

    /**
     * Holding Backspace makes keyboards such as Gboard speed up and delete whole words at a time
     * (deleteSurroundingText with several characters). In code that loses too much, so while
     * deletes are repeating, each request removes one character (or one indentation level).
     */
    override fun onCreateInputConnection(outAttrs: android.view.inputmethod.EditorInfo): android.view.inputmethod.InputConnection? {
        val base = super.onCreateInputConnection(outAttrs) ?: return null
        return object : android.view.inputmethod.InputConnectionWrapper(base, true) {
            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                val repeating = android.os.SystemClock.uptimeMillis() - lastDeleteAt < REPEAT_WINDOW_MS
                if (beforeLength > 1 && afterLength == 0 && repeating && !hasComposingText() && !cursor.isSelected && isEditable) {
                    deleteText()
                    return true
                }
                return super.deleteSurroundingText(beforeLength, afterLength)
            }
        }
    }

    override fun deleteText() {
        lastDeleteAt = android.os.SystemClock.uptimeMillis()
        // Backspace in the indentation removes one level, like VS Code (useTabStops).
        if (!cursor.isSelected && isEditable) {
            val line = cursor.leftLine
            val col = cursor.leftColumn
            val remove = AutoIndent.backspaceWidth(text.getLineString(line).substring(0, col), indentUnit, tabWidth)
            if (remove > 1) {
                text.delete(line, col - remove, line, col)
                return
            }
        }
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
        /** Deletes closer together than this count as one held Backspace. */
        private const val REPEAT_WINDOW_MS = 600L
        private const val AXIS_UNDECIDED = 0
        private const val AXIS_VERTICAL = 1
        private const val AXIS_HORIZONTAL = 2
        private const val AXIS_FREE = 3
        private const val OVERTYPE = ")]}\"'`"
        private val PAIRS = mapOf('(' to ')', '[' to ']', '{' to '}', '"' to '"', '\'' to '\'', '`' to '`')
    }
}
