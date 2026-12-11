package app.pocketcode.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import app.pocketcode.R

val LocalVsColors = staticCompositionLocalOf<VsColors> { error("No VsColors provided") }

/** VS Code's icon font (Codicons, CC BY 4.0). */
val CodiconFont = FontFamily(Font(R.font.codicon))
/** VS Code's Seti file icon font. */
val SetiFont = FontFamily(Font(R.font.seti))

@Composable
fun PocketTheme(colors: VsColors, content: @Composable () -> Unit) {
    val scheme = if (colors.isDark) {
        darkColorScheme(
            primary = colors.buttonBg,
            onPrimary = colors.buttonFg,
            secondary = colors.buttonSecondaryBg,
            onSecondary = colors.buttonSecondaryFg,
            background = colors.editorBg,
            onBackground = colors.editorFg,
            surface = colors.widgetBg,
            onSurface = colors.editorFg,
            surfaceVariant = colors.inputBg,
            onSurfaceVariant = colors.descriptionFg,
            surfaceContainer = colors.menuBg,
            surfaceContainerHigh = colors.widgetBg,
            surfaceContainerHighest = colors.widgetBg,
            surfaceContainerLow = colors.sideBarBg,
            outline = colors.widgetBorder,
            outlineVariant = colors.border,
            error = colors.errorFg,
        )
    } else {
        lightColorScheme(
            primary = colors.buttonBg,
            onPrimary = colors.buttonFg,
            secondary = colors.buttonSecondaryBg,
            onSecondary = colors.buttonSecondaryFg,
            background = colors.editorBg,
            onBackground = colors.editorFg,
            surface = colors.widgetBg,
            onSurface = colors.editorFg,
            surfaceVariant = colors.inputBg,
            onSurfaceVariant = colors.descriptionFg,
            surfaceContainer = colors.menuBg,
            surfaceContainerHigh = colors.widgetBg,
            surfaceContainerHighest = colors.widgetBg,
            surfaceContainerLow = colors.sideBarBg,
            outline = colors.widgetBorder,
            outlineVariant = colors.border,
            error = colors.errorFg,
        )
    }
    val base = MaterialTheme.typography
    val typography = base.copy(
        bodyMedium = base.bodyMedium.copy(fontSize = 13.sp),
        bodySmall = base.bodySmall.copy(fontSize = 12.sp),
        labelMedium = base.labelMedium.copy(fontSize = 12.sp),
    )
    CompositionLocalProvider(LocalVsColors provides colors) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}

val UiTextStyle = TextStyle(fontSize = 13.sp)
