package app.pocketcode.editor

import androidx.compose.ui.graphics.Color
import app.pocketcode.ui.Codicon

/** A file icon: a Codicons glyph, or a short label in the glyph's place (like VS Code's "C" and "JS" icons). */
data class FileIcon(val glyph: Char, val color: Color, val label: String? = null, val seti: Boolean = false)

/** How a language's files are run from the editor. */
enum class RunKind { Python, C, Java, Kotlin, JavaScript, HtmlPreview, None }

enum class LanguageId(
    val displayName: String,
    val scope: String?,
    val extensions: List<String>,
    val run: RunKind,
    val icon: Char,
    val iconColor: Color,
    val lineComment: String?,
    /** Drawn instead of [icon] in the explorer and tabs. */
    val iconLabel: String? = null,
) {
    Python("Python", "source.python", listOf("py", "pyw", "pyi"), RunKind.Python, Codicon.PYTHON, Color(0xFF3B8EEA), "#"),
    C("C", "source.c", listOf("c", "h"), RunKind.C, Codicon.FILE_CODE, Color(0xFF519ABA), "//", iconLabel = "C"),
    Cpp("C++", "source.cpp", listOf("cpp", "cc", "cxx", "hpp", "hh", "hxx"), RunKind.None, Codicon.FILE_CODE, Color(0xFF519ABA), "//", iconLabel = "C++"),
    Java("Java", "source.java", listOf("java"), RunKind.Java, Codicon.COFFEE, Color(0xFFE76F00), "//", iconLabel = "J"),
    Kotlin("Kotlin", "source.kotlin", listOf("kt", "kts"), RunKind.Kotlin, Codicon.FILE_CODE, Color(0xFFA97BFF), "//", iconLabel = "K"),
    JavaScript("JavaScript", "source.js", listOf("js", "mjs", "cjs"), RunKind.JavaScript, Codicon.FILE_CODE, Color(0xFFCBCB41), "//", iconLabel = "JS"),
    Html("HTML", "text.html.basic", listOf("html", "htm", "xhtml"), RunKind.HtmlPreview, Codicon.FILE_CODE, Color(0xFFE37933), null),
    Css("CSS", "source.css", listOf("css"), RunKind.None, Codicon.SYMBOL_COLOR, Color(0xFF519ABA), null),
    Json("JSON", "source.json", listOf("json", "jsonc"), RunKind.None, Codicon.JSON, Color(0xFFCBCB41), null),
    Markdown("Markdown", "text.html.markdown", listOf("md", "markdown"), RunKind.None, Codicon.MARKDOWN, Color(0xFF519ABA), null),
    Shell("Shell Script", "source.shell", listOf("sh", "bash"), RunKind.None, Codicon.TERMINAL, Color(0xFF89E051), "#"),
    PlainText("Plain Text", null, listOf("txt", "log", "csv", "ini", "cfg", "conf", "xml", "yml", "yaml", "toml", "gitignore"), RunKind.None, Codicon.FILE, Color(0xFF8C8C8C), null);

    val runnable: Boolean get() = run != RunKind.None

    companion object {
        fun forFileName(name: String): LanguageId {
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext.isEmpty()) return PlainText
            return entries.firstOrNull { ext in it.extensions } ?: PlainText
        }

        /** Icon shown for a file in the explorer and in tabs. */
        fun iconFor(name: String): FileIcon {
            val lower = name.lowercase()
            val ext = lower.substringAfterLast('.', "")
            return when (ext) {
                "png", "jpg", "jpeg", "gif", "webp", "bmp", "svg", "ico" -> FileIcon(Codicon.FILE_MEDIA, Color(0xFFA074C4))
                "zip", "tar", "gz", "7z", "rar", "jar", "apk" -> FileIcon(Codicon.FILE_ZIP, Color(0xFFD4A017))
                "so", "o", "a", "class", "dex", "bin", "exe" -> FileIcon(Codicon.FILE_BINARY, Color(0xFF8C8C8C))
                else -> forFileName(lower).let { FileIcon(it.icon, it.iconColor, it.iconLabel) }
            }
        }
    }
}
