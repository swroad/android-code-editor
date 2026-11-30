package app.pocketcode.editor

import android.content.Context
import android.graphics.Typeface
import app.pocketcode.settings.Settings
import io.github.rosemoe.sora.event.ContentChangeEvent
import io.github.rosemoe.sora.event.SelectionChangeEvent
import io.github.rosemoe.sora.langs.textmate.registry.ThemeRegistry
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.component.EditorAutoCompletion

/** Creates and configures Sora [CodeEditor] views. */
object EditorFactory {

    fun create(context: Context, doc: EditorDocument, settings: Settings, onEdit: (EditorDocument) -> Unit): CodeEditor {
        TextMate.ensureInitialized(context)
        val editor = PocketCodeEditor(context)
        editor.replaceComponent(EditorAutoCompletion::class.java, PocketCompletion(editor))
        editor.colorScheme = PocketColorScheme(ThemeRegistry.getInstance())
        editor.typefaceText = Typeface.MONOSPACE
        editor.typefaceLineNumber = Typeface.MONOSPACE
        editor.setText(doc.content, true, null)
        editor.isHighlightCurrentLine = true
        editor.isHighlightCurrentBlock = true
        editor.setPinLineNumber(true)
        editor.isStickyTextSelection = true
        editor.isCursorAnimationEnabled = true
        editor.setInterceptParentHorizontalScrollIfNeeded(true)
        editor.props.apply {
            symbolPairAutoCompletion = true
            boldMatchingDelimiters = false
            autoIndent = true
            deleteEmptyLineFast = false
            overScrollEnabled = false
        }
        applySettings(context, editor, doc, settings)

        editor.subscribeEvent(ContentChangeEvent::class.java) { event, _ ->
            if (event.action != ContentChangeEvent.ACTION_SET_NEW_TEXT) {
                onEdit(doc)
            }
        }
        editor.setOnFocusChangeListener { _, hasFocus -> doc.focused = hasFocus }
        editor.subscribeEvent(SelectionChangeEvent::class.java) { _, _ ->
            val cursor = editor.cursor
            doc.cursorLine = cursor.leftLine + 1
            doc.cursorColumn = cursor.leftColumn + 1
            doc.selectedChars = if (cursor.isSelected) cursor.right - cursor.left else 0
        }
        return editor
    }

    fun applySettings(context: Context, editor: CodeEditor, doc: EditorDocument, settings: Settings) {
        if (editor is PocketCodeEditor) {
            editor.languageId = doc.language
            editor.indentUnit = if (settings.insertSpaces) " ".repeat(settings.tabSize) else "\t"
        }
        editor.setTextSize(settings.fontSize)
        editor.tabWidth = settings.tabSize
        editor.isWordwrap = settings.wordWrap
        editor.isLineNumberEnabled = settings.lineNumbers
        editor.isScalable = settings.pinchZoom
        // VS Code's sticky scroll: the first lines of the blocks you are inside stay pinned at the top.
        editor.props.stickyScroll = settings.stickyScroll
        editor.isEditable = !doc.readOnly
        editor.setEditorLanguage(
            TextMate.createLanguage(context, doc.language, settings.tabSize, settings.insertSpaces, settings.autoComplete),
        )
    }
}
