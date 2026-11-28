package app.pocketcode.editor

import io.github.rosemoe.sora.langs.textmate.TextMateColorScheme
import io.github.rosemoe.sora.langs.textmate.registry.ThemeRegistry

/**
 * TextMate colors plus the workbench colors Sora Editor does not take from VS Code themes.
 *
 * The bracket pair next to the cursor is marked with editorBracketMatch.background and
 * editorBracketMatch.border, as in VS Code; [PocketEditorRenderer] draws them as a box behind the
 * text. When a theme leaves them out, VS Code's own defaults are used.
 */
class PocketColorScheme(registry: ThemeRegistry) : TextMateColorScheme(registry, registry.currentThemeModel) {

    override fun applyDefault() {
        super.applyDefault()
        @Suppress("DEPRECATION")
        val colors = (rawTheme as? Map<*, *>)?.get("colors") as? Map<*, *>
        fun color(key: String): Int? = parseVsCodeColor(colors?.get(key) as? String)
        val dark = isDarkColor(getColor(WHOLE_BACKGROUND))

        setColor(HIGHLIGHTED_DELIMITERS_FOREGROUND, getColor(TEXT_NORMAL))
        setColor(HIGHLIGHTED_DELIMITERS_BACKGROUND, color("editorBracketMatch.background") ?: 0x1A006400)
        setColor(
            HIGHLIGHTED_DELIMITERS_UNDERLINE,
            color("editorBracketMatch.border") ?: if (dark) 0xFF888888.toInt() else 0xFFB9B9B9.toInt(),
        )
        color("editor.selectionBackground")?.let { setColor(SELECTED_TEXT_BACKGROUND, it) }
    }

    companion object {
        fun isDarkColor(argb: Int): Boolean {
            val r = (argb shr 16) and 0xFF
            val g = (argb shr 8) and 0xFF
            val b = argb and 0xFF
            return (0.299 * r + 0.587 * g + 0.114 * b) < 128
        }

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
