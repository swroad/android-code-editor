package app.pocketcode.editor

import android.content.Context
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
 * It also draws the matching bracket pair as a box behind the text (see [PocketEditorRenderer]).
 */
class PocketCodeEditor(context: Context) : CodeEditor(context) {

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
        private const val OVERTYPE = ")]}\"'`"
        private val PAIRS = mapOf('(' to ')', '[' to ']', '{' to '}', '"' to '"', '\'' to '\'', '`' to '`')
    }
}
