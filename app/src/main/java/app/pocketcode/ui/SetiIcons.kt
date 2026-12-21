package app.pocketcode.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import app.pocketcode.editor.FileIcon
import app.pocketcode.editor.LanguageId
import app.pocketcode.ui.theme.LocalVsColors
import org.json.JSONObject

/**
 * VS Code's default file icon theme, Seti: the same icon and color for each file as in VS Code.
 * Imported by tools/import_seti_icons.py into res/font/seti.ttf and assets/seti/icon-theme.json.
 *
 * Lookup order as in VS Code: exact file name, then file extension (longest first, so "d.ts"
 * before "ts"), then the file's language, then the default file icon. Light themes have their
 * own colors for some icons.
 */
object SetiIcons {
    private class Maps(
        val file: String?,
        val extensions: Map<String, String>,
        val names: Map<String, String>,
        val languages: Map<String, String>,
    )

    private var definitions: Map<String, Pair<Char, Color>> = emptyMap()
    private var darkMaps: Maps? = null
    private var lightMaps: Maps? = null

    /** Loads the theme from the app's assets; called once at startup. */
    fun init(context: Context) {
        if (darkMaps != null) return
        try {
            val json = JSONObject(context.assets.open("seti/icon-theme.json").bufferedReader().use { it.readText() })
            val defs = json.getJSONObject("definitions")
            definitions = defs.keys().asSequence().associateWith { key ->
                val d = defs.getJSONArray(key)
                d.getInt(0).toChar() to parseColor(d.optString(1))
            }
            darkMaps = maps(json.getJSONObject("dark"))
            lightMaps = maps(json.getJSONObject("light"))
        } catch (e: Exception) {
            android.util.Log.w("PocketCode", "Seti icons unavailable", e)
        }
    }

    private fun maps(o: JSONObject): Maps {
        fun map(key: String): Map<String, String> {
            val m = o.optJSONObject(key) ?: return emptyMap()
            return m.keys().asSequence().associateWith { m.getString(it) }
        }
        return Maps(o.optString("file").takeIf { it.isNotEmpty() && it != "null" }, map("fileExtensions"), map("fileNames"), map("languageIds"))
    }

    private fun parseColor(hex: String): Color {
        if (!hex.startsWith("#") || hex.length != 7) return Color(0xFFD4D7D6)
        return Color(0xFF000000 or hex.substring(1).toLong(16))
    }

    /** VS Code's language id for files this app knows, so languageIds entries apply. */
    private fun languageOf(name: String): String? {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (LanguageId.forFileName(name)) {
            LanguageId.Python -> "python"
            LanguageId.C -> "c"
            LanguageId.Cpp -> "cpp"
            LanguageId.Java -> "java"
            LanguageId.Kotlin -> "kotlin"
            LanguageId.JavaScript -> "javascript"
            LanguageId.Html -> "html"
            LanguageId.Css -> "css"
            LanguageId.Json -> if (ext == "jsonc") "jsonc" else "json"
            LanguageId.Markdown -> "markdown"
            LanguageId.Shell -> "shellscript"
            LanguageId.PlainText -> when (ext) {
                "xml" -> "xml"
                "yml", "yaml" -> "yaml"
                "ini", "cfg", "conf" -> "ini"
                "toml" -> "toml"
                "csv" -> "csv"
                "log" -> "log"
                else -> null
            }
        }
    }

    /** The icon for [fileName], or null if the theme could not be loaded. */
    fun iconFor(fileName: String, dark: Boolean): FileIcon? {
        val base = darkMaps ?: return null
        val order = if (dark) listOf(base) else listOfNotNull(lightMaps, base)
        val lower = fileName.lowercase()
        fun find(pick: (Maps) -> String?): String? = order.firstNotNullOfOrNull(pick)

        val id = find { it.names[lower] }
            ?: run {
                // "archive.tar.gz" tries "tar.gz", then "gz".
                var rest = lower.substringAfter('.', "")
                var hit: String? = null
                while (rest.isNotEmpty() && hit == null) {
                    val ext = rest
                    hit = find { it.extensions[ext] }
                    rest = rest.substringAfter('.', "")
                }
                hit
            }
            ?: languageOf(fileName)?.let { lang -> find { it.languages[lang] } }
            ?: find { it.file }
            ?: return null
        val (glyph, color) = definitions[id] ?: return null
        return FileIcon(glyph, color, seti = true)
    }
}

/** The file's icon in the current theme: VS Code's Seti icon, or a codicon if Seti is unavailable. */
@Composable
fun fileIcon(fileName: String): FileIcon =
    SetiIcons.iconFor(fileName, LocalVsColors.current.isDark) ?: LanguageId.iconFor(fileName)
