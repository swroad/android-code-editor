package app.pocketcode.ui.theme

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import org.json.JSONObject

/** The available VS Code themes (flattened copies live in assets/textmate/themes). */
enum class VsThemeId(val id: String, val displayName: String, val dark: Boolean) {
    DarkModern("dark_modern", "Dark Modern", true),
    DarkPlus("dark_plus", "Dark+", true),
    Dark2026("dark_2026", "Dark 2026", true),
    LightModern("light_modern", "Light Modern", false),
    LightPlus("light_plus", "Light+", false),
    Light2026("light_2026", "Light 2026", false);

    companion object {
        fun of(id: String) = entries.firstOrNull { it.id == id } ?: DarkModern
    }
}

/** Workbench colors taken from a VS Code theme's "colors" section. */
@Immutable
class VsColors(
    val isDark: Boolean,
    val editorBg: Color,
    val editorFg: Color,
    val titleBarBg: Color,
    val titleBarFg: Color,
    val activityBarBg: Color,
    val activityBarFg: Color,
    val activityBarInactiveFg: Color,
    val activityBarActiveBorder: Color,
    val sideBarBg: Color,
    val sideBarFg: Color,
    val sideBarTitleFg: Color,
    val sideBarSectionHeaderBg: Color,
    val sideBarSectionHeaderFg: Color,
    val border: Color,
    val tabsBg: Color,
    val tabActiveBg: Color,
    val tabActiveFg: Color,
    val tabInactiveBg: Color,
    val tabInactiveFg: Color,
    val tabBorder: Color,
    val tabActiveBorderTop: Color,
    val statusBarBg: Color,
    val statusBarFg: Color,
    val statusBarRunningBg: Color,
    val panelBg: Color,
    val panelBorder: Color,
    val panelTitleActiveFg: Color,
    val panelTitleInactiveFg: Color,
    val panelTitleActiveBorder: Color,
    val inputBg: Color,
    val inputFg: Color,
    val inputBorder: Color,
    val inputPlaceholderFg: Color,
    val inputOptionActiveBg: Color,
    val inputOptionActiveBorder: Color,
    val focusBorder: Color,
    val buttonBg: Color,
    val buttonFg: Color,
    val buttonSecondaryBg: Color,
    val buttonSecondaryFg: Color,
    val listActiveSelectionBg: Color,
    val listActiveSelectionFg: Color,
    val listInactiveSelectionBg: Color,
    val listHoverBg: Color,
    val widgetBg: Color,
    val widgetBorder: Color,
    val menuBg: Color,
    val menuFg: Color,
    val menuSelectionBg: Color,
    val menuSelectionFg: Color,
    val menuBorder: Color,
    val descriptionFg: Color,
    val errorFg: Color,
    val warningFg: Color,
    val iconFg: Color,
    val badgeBg: Color,
    val badgeFg: Color,
    val linkFg: Color,
    val modifiedFg: Color,
    val terminalBg: Color,
    val terminalFg: Color,
    val terminalCursor: Color,
    val terminalAnsi: List<Color>,
) {
    companion object {
        fun load(context: Context, theme: VsThemeId): VsColors {
            val json = context.assets.open("textmate/themes/${theme.id}.json").bufferedReader().use { it.readText() }
            val colors = JSONObject(json).optJSONObject("colors") ?: JSONObject()
            return from(colors, theme.dark)
        }

        private fun parse(hex: String?): Color? {
            if (hex.isNullOrBlank() || !hex.startsWith("#")) return null
            val h = hex.substring(1)
            return try {
                when (h.length) {
                    3 -> Color(
                        red = h.substring(0, 1).repeat(2).toInt(16), green = h.substring(1, 2).repeat(2).toInt(16),
                        blue = h.substring(2, 3).repeat(2).toInt(16),
                    )
                    4 -> Color(
                        red = h.substring(0, 1).repeat(2).toInt(16), green = h.substring(1, 2).repeat(2).toInt(16),
                        blue = h.substring(2, 3).repeat(2).toInt(16), alpha = h.substring(3, 4).repeat(2).toInt(16),
                    )
                    6 -> Color(0xFF000000 or h.toLong(16))
                    8 -> {
                        val rgb = h.substring(0, 6).toLong(16)
                        val a = h.substring(6, 8).toLong(16)
                        Color((a shl 24) or rgb)
                    }
                    else -> null
                }
            } catch (e: NumberFormatException) {
                null
            }
        }

        fun from(c: JSONObject, dark: Boolean): VsColors {
            fun get(vararg keys: String): Color? {
                for (k in keys) parse(c.optString(k, ""))?.let { return it }
                return null
            }
            fun pick(default: Color, vararg keys: String): Color = get(*keys) ?: default

            val editorBg = pick(if (dark) Color(0xFF1F1F1F) else Color(0xFFFFFFFF), "editor.background")
            val editorFg = pick(if (dark) Color(0xFFCCCCCC) else Color(0xFF3B3B3B), "editor.foreground", "foreground")
            val fg = pick(editorFg, "foreground")
            val accent = pick(Color(0xFF0078D4), "focusBorder", "button.background")
            val sideBarBg = pick(if (dark) Color(0xFF181818) else Color(0xFFF8F8F8), "sideBar.background")
            val border = pick(if (dark) Color(0xFF2B2B2B) else Color(0xFFE5E5E5), "sideBar.border", "panel.border", "editorGroup.border")
            val widgetBg = pick(if (dark) Color(0xFF202020) else Color(0xFFF8F8F8), "editorWidget.background")
            val panelBg = pick(editorBg, "panel.background")
            val defaultAnsi = if (dark) listOf(
                0xFF000000, 0xFFCD3131, 0xFF0DBC79, 0xFFE5E510, 0xFF2472C8, 0xFFBC3FBC, 0xFF11A8CD, 0xFFE5E5E5,
                0xFF666666, 0xFFF14C4C, 0xFF23D18B, 0xFFF5F543, 0xFF3B8EEA, 0xFFD670D6, 0xFF29B8DB, 0xFFE5E5E5,
            ) else listOf(
                0xFF000000, 0xFFCD3131, 0xFF107C10, 0xFF949800, 0xFF0451A5, 0xFFBC05BC, 0xFF0598BC, 0xFF555555,
                0xFF666666, 0xFFCD3131, 0xFF14CE14, 0xFFB5BA00, 0xFF0451A5, 0xFFBC05BC, 0xFF0598BC, 0xFFA5A5A5,
            )
            val ansiNames = listOf(
                "Black", "Red", "Green", "Yellow", "Blue", "Magenta", "Cyan", "White",
                "BrightBlack", "BrightRed", "BrightGreen", "BrightYellow", "BrightBlue", "BrightMagenta", "BrightCyan", "BrightWhite",
            )
            val ansi = ansiNames.mapIndexed { i, n -> pick(Color(defaultAnsi[i]), "terminal.ansi$n") }
            val menuBg = pick(widgetBg, "menu.background", "dropdown.background")

            return VsColors(
                isDark = dark,
                editorBg = editorBg,
                editorFg = editorFg,
                titleBarBg = pick(sideBarBg, "titleBar.activeBackground"),
                titleBarFg = pick(fg, "titleBar.activeForeground"),
                activityBarBg = pick(sideBarBg, "activityBar.background"),
                activityBarFg = pick(fg, "activityBar.foreground"),
                activityBarInactiveFg = pick(fg.copy(alpha = 0.6f), "activityBar.inactiveForeground"),
                activityBarActiveBorder = pick(accent, "activityBar.activeBorder"),
                sideBarBg = sideBarBg,
                sideBarFg = pick(fg, "sideBar.foreground"),
                sideBarTitleFg = pick(fg, "sideBarTitle.foreground", "sideBar.foreground"),
                sideBarSectionHeaderBg = pick(sideBarBg, "sideBarSectionHeader.background"),
                sideBarSectionHeaderFg = pick(fg, "sideBarSectionHeader.foreground", "sideBar.foreground"),
                border = border,
                tabsBg = pick(sideBarBg, "editorGroupHeader.tabsBackground"),
                tabActiveBg = pick(editorBg, "tab.activeBackground"),
                tabActiveFg = pick(fg, "tab.activeForeground"),
                tabInactiveBg = pick(sideBarBg, "tab.inactiveBackground"),
                tabInactiveFg = pick(fg.copy(alpha = 0.6f), "tab.inactiveForeground"),
                tabBorder = pick(border, "tab.border"),
                tabActiveBorderTop = pick(accent, "tab.activeBorderTop", "tab.activeBorder"),
                statusBarBg = pick(Color(0xFF007ACC), "statusBar.background"),
                statusBarFg = pick(Color.White, "statusBar.foreground"),
                statusBarRunningBg = pick(Color(0xFFCC6633), "statusBar.debuggingBackground"),
                panelBg = panelBg,
                panelBorder = pick(border, "panel.border"),
                panelTitleActiveFg = pick(fg, "panelTitle.activeForeground"),
                panelTitleInactiveFg = pick(fg.copy(alpha = 0.6f), "panelTitle.inactiveForeground"),
                panelTitleActiveBorder = pick(accent, "panelTitle.activeBorder"),
                inputBg = pick(if (dark) Color(0xFF313131) else Color.White, "input.background"),
                inputFg = pick(fg, "input.foreground"),
                inputBorder = pick(border, "input.border"),
                inputPlaceholderFg = pick(fg.copy(alpha = 0.5f), "input.placeholderForeground"),
                inputOptionActiveBg = pick(accent.copy(alpha = 0.3f), "inputOption.activeBackground"),
                inputOptionActiveBorder = pick(accent, "inputOption.activeBorder"),
                focusBorder = accent,
                buttonBg = pick(accent, "button.background"),
                buttonFg = pick(Color.White, "button.foreground"),
                buttonSecondaryBg = pick(if (dark) Color(0xFF313131) else Color(0xFFE5E5E5), "button.secondaryBackground"),
                buttonSecondaryFg = pick(fg, "button.secondaryForeground"),
                listActiveSelectionBg = pick(accent.copy(alpha = 0.35f), "list.activeSelectionBackground", "list.inactiveSelectionBackground"),
                listActiveSelectionFg = pick(fg, "list.activeSelectionForeground"),
                listInactiveSelectionBg = pick(fg.copy(alpha = 0.12f), "list.inactiveSelectionBackground"),
                listHoverBg = pick(fg.copy(alpha = 0.08f), "list.hoverBackground"),
                widgetBg = widgetBg,
                widgetBorder = pick(border, "editorWidget.border", "widget.border"),
                menuBg = menuBg,
                menuFg = pick(fg, "menu.foreground", "dropdown.foreground"),
                menuSelectionBg = pick(accent, "menu.selectionBackground", "list.activeSelectionBackground"),
                menuSelectionFg = pick(Color.White, "menu.selectionForeground"),
                menuBorder = pick(border, "menu.border", "dropdown.border"),
                descriptionFg = pick(fg.copy(alpha = 0.7f), "descriptionForeground"),
                errorFg = pick(Color(0xFFF85149), "errorForeground", "editorError.foreground"),
                warningFg = pick(Color(0xFFCCA700), "editorWarning.foreground"),
                iconFg = pick(fg, "icon.foreground"),
                badgeBg = pick(accent, "badge.background", "activityBarBadge.background"),
                badgeFg = pick(Color.White, "badge.foreground", "activityBarBadge.foreground"),
                linkFg = pick(Color(0xFF4daafc), "textLink.foreground"),
                modifiedFg = pick(Color(0xFFE2C08D), "gitDecoration.modifiedResourceForeground"),
                terminalBg = pick(panelBg, "terminal.background"),
                terminalFg = pick(fg, "terminal.foreground"),
                terminalCursor = pick(pick(fg, "terminal.foreground"), "terminalCursor.foreground"),
                terminalAnsi = ansi,
            )
        }
    }
}
