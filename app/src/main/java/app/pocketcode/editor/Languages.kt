package app.pocketcode.editor

import androidx.compose.ui.graphics.Color
import app.pocketcode.ui.Codicon

/** How a language's files are run from the editor. */
enum class RunKind { Python, C, Java, JavaScript, HtmlPreview, None }

enum class LanguageId(
    val displayName: String,
    val scope: String?,
    val extensions: List<String>,
    val run: RunKind,
    val icon: Char,
    val iconColor: Color,
    val lineComment: String?,
) {
    Python("Python", "source.python", listOf("py", "pyw", "pyi"), RunKind.Python, Codicon.PYTHON, Color(0xFF3B8EEA), "#"),
    C("C", "source.c", listOf("c", "h"), RunKind.C, Codicon.FILE_CODE, Color(0xFF519ABA), "//"),
    Cpp("C++", "source.cpp", listOf("cpp", "cc", "cxx", "hpp", "hh", "hxx"), RunKind.None, Codicon.FILE_CODE, Color(0xFF519ABA), "//"),
    Java("Java", "source.java", listOf("java"), RunKind.Java, Codicon.COFFEE, Color(0xFFCC3E44), "//"),
    JavaScript("JavaScript", "source.js", listOf("js", "mjs", "cjs"), RunKind.JavaScript, Codicon.FILE_CODE, Color(0xFFCBCB41), "//"),
    Html("HTML", "text.html.basic", listOf("html", "htm", "xhtml"), RunKind.HtmlPreview, Codicon.GLOBE, Color(0xFFE37933), null),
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
        fun iconFor(name: String): Pair<Char, Color> {
            val lower = name.lowercase()
            val ext = lower.substringAfterLast('.', "")
            return when (ext) {
                "png", "jpg", "jpeg", "gif", "webp", "bmp", "svg", "ico" -> Codicon.FILE_MEDIA to Color(0xFFA074C4)
                "zip", "tar", "gz", "7z", "rar", "jar", "apk" -> Codicon.FILE_ZIP to Color(0xFFD4A017)
                "so", "o", "a", "class", "dex", "bin", "exe" -> Codicon.FILE_BINARY to Color(0xFF8C8C8C)
                else -> forFileName(lower).let { it.icon to it.iconColor }
            }
        }
    }
}
