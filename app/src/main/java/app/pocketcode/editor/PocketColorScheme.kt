package app.pocketcode.editor

import io.github.rosemoe.sora.langs.textmate.TextMateColorScheme
import io.github.rosemoe.sora.langs.textmate.registry.ThemeRegistry

/**
 * TextMate colors plus the workbench colors Sora Editor does not take from VS Code themes.
 *
 * Sora draws the bracket pair next to the cursor with HIGHLIGHTED_DELIMITERS_FOREGROUND, whose
 * default is near-black, so brackets disappeared in dark themes. VS Code keeps the text color and
 * marks the pair with editorBracketMatch.background / editorBracketMatch.border instead.
 */
class PocketColorScheme(registry: ThemeRegistry) : TextMateColorScheme(registry, registry.currentThemeModel) {

    override fun applyDefault() {
        super.applyDefault()
        @Suppress("DEPRECATION")
        val colors = (rawTheme as? Map<*, *>)?.get("colors") as? Map<*, *>
        fun color(key: String): Int? = parseVsCodeColor(colors?.get(key) as? String)

        setColor(HIGHLIGHTED_DELIMITERS_FOREGROUND, getColor(TEXT_NORMAL))
        setColor(HIGHLIGHTED_DELIMITERS_BACKGROUND, color("editorBracketMatch.background") ?: 0x1A808080)
        setColor(HIGHLIGHTED_DELIMITERS_UNDERLINE, color("editorBracketMatch.border") ?: 0xFF888888.toInt())
        color("editor.selectionBackground")?.let { setColor(SELECTED_TEXT_BACKGROUND, it) }
    }

    companion object {
        /** VS Code colors are #RGB, #RGBA, #RRGGBB or #RRGGBBAA; Android wants ARGB. */
        fun parseVsCodeColor(value: String?): Int? {
            if (value == null || !value.startsWith("#")) return null
            val h = value.substring(1)
            val full = when (h.length) {
                3, 4 -> h.map { "$it$it" }.joinToString("")
                6, 8 -> h
                else -> return null
            }
            return try {
                val rgb = full.substring(0, 6).toLong(16)
                val alpha = if (full.length == 8) full.substring(6, 8).toLong(16) else 0xFF
                ((alpha shl 24) or rgb).toInt()
            } catch (e: NumberFormatException) {
                null
            }
        }
    }
}
