package app.pocketcode.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.pocketcode.files.FsEntry
import io.github.rosemoe.sora.text.Content
import io.github.rosemoe.sora.widget.CodeEditor
import java.nio.charset.Charset
import java.util.concurrent.atomic.AtomicLong

/** An open file (or an untitled buffer) shown in a tab. */
class EditorDocument(
    entry: FsEntry?,
    title: String,
    text: String,
    var charset: Charset = Charsets.UTF_8,
    var bom: Boolean = false,
    var crlf: Boolean = false,
    readOnly: Boolean = false,
) {
    val id: Long = nextId.incrementAndGet()

    var entry by mutableStateOf(entry)
    var name by mutableStateOf(title)
    var language by mutableStateOf(LanguageId.forFileName(title))
    var dirty by mutableStateOf(false)
    var readOnly by mutableStateOf(readOnly)
    var saving by mutableStateOf(false)

    /** Whether the editor view has keyboard focus (shows the symbol bar). */
    var focused by mutableStateOf(false)

    /** 1-based cursor position for the status bar. */
    var cursorLine by mutableIntStateOf(1)
    var cursorColumn by mutableIntStateOf(1)
    var selectedChars by mutableIntStateOf(0)

    /** The text buffer. Undo history lives here and survives switching tabs. */
    val content: Content = Content(text)

    /** Created lazily by the editor host, released when the tab closes. */
    var editor: CodeEditor? = null

    val isUntitled: Boolean get() = entry == null
    val key: String? get() = entry?.key

    fun text(): String = content.toString()

    fun rename(entry: FsEntry) {
        this.entry = entry
        name = entry.name
        language = LanguageId.forFileName(entry.name)
    }

    companion object {
        private val nextId = AtomicLong()
    }
}
