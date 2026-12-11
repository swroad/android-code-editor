package app.pocketcode.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import app.pocketcode.editor.FileIcon
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pocketcode.ui.theme.CodiconFont
import app.pocketcode.ui.theme.LocalVsColors

/** Code points in VS Code's codicon font (see @vscode/codicons dist/codicon.csv). */
object Codicon {
    const val FILES = ''
    const val FOLDER = ''
    const val FOLDER_OPENED = ''
    const val ROOT_FOLDER = ''
    const val NEW_FILE = ''
    const val NEW_FOLDER = ''
    const val FILE = ''
    const val FILE_CODE = ''
    const val FILE_MEDIA = ''
    const val FILE_ZIP = ''
    const val FILE_BINARY = ''
    const val MARKDOWN = ''
    const val PYTHON = ''
    const val COFFEE = ''
    const val JSON = '\uEA8B'
    const val GLOBE = ''
    const val SYMBOL_COLOR = ''
    const val TERMINAL = ''
    const val TERMINAL_BASH = ''
    const val PLAY = ''
    const val DEBUG_STOP = ''
    const val SAVE = ''
    const val SAVE_ALL = ''
    const val SEARCH = ''
    const val SETTINGS_GEAR = ''
    const val CLOSE = ''
    const val CLOSE_ALL = ''
    const val CHEVRON_RIGHT = ''
    const val CHEVRON_DOWN = ''
    const val CHEVRON_UP = ''
    const val MENU = ''
    const val ELLIPSIS = ''
    const val REFRESH = ''
    const val TRASH = ''
    const val EDIT = ''
    const val ADD = ''
    const val CHECK = ''
    const val REPLACE = ''
    const val REPLACE_ALL = ''
    const val REGEX = ''
    const val CASE_SENSITIVE = ''
    const val WHOLE_WORD = ''
    const val ARROW_UP = ''
    const val ARROW_DOWN = ''
    const val ARROW_LEFT = ''
    const val ARROW_RIGHT = ''
    const val UNDO = ''
    const val REDO = ''
    const val WORD_WRAP = ''
    const val ZOOM_IN = ''
    const val ZOOM_OUT = ''
    const val MOVE = '\uEB22'
    const val CODE = '\uEAC4'
    const val PACKAGE = '\uEB29'
    const val EXTENSIONS = '\uEAE6'
    const val CLOUD_DOWNLOAD = '\uEAC2'
    const val VERIFIED = '\uEB77'
    const val LOADING = '\uEB19'
    const val UNFOLD = '\uEB73'
    const val COPY = ''
    const val CLIPPY = ''
    const val CIRCLE_FILLED = ''
    const val INFO = ''
    const val WARNING = ''
    const val ERROR = ''
    const val HOME = ''
    const val OPEN_PREVIEW = ''
    const val HISTORY = ''
    const val COLLAPSE_ALL = ''
    const val CLEAR_ALL = ''
    const val LAYOUT_PANEL = ''
    const val KEBAB_VERTICAL = ''
    const val STOP_CIRCLE = ''
    const val GO_TO_FILE = ''
    const val LINK_EXTERNAL = ''
    const val LOCK = ''
    const val SPARKLE = ''
    const val KEYBOARD_TAB = ''
    const val RECORD_KEYS = ''
    const val SEND = ''
}

@Composable
fun CodiconIcon(
    icon: Char,
    modifier: Modifier = Modifier,
    tint: Color = LocalVsColors.current.iconFg,
    size: Dp = 16.dp,
) {
    val fontSize = with(LocalDensity.current) { size.toSp() }
    Text(
        text = icon.toString(),
        modifier = modifier.size(size),
        style = TextStyle(
            fontFamily = CodiconFont,
            fontSize = fontSize,
            lineHeight = fontSize,
            color = tint,
            textAlign = TextAlign.Center,
        ),
    )
}

/** A file icon: the codicon glyph, or its short label ("C", "JS") drawn in the same box. */
@Composable
fun FileIconView(icon: FileIcon, size: Dp = 15.dp, modifier: Modifier = Modifier) {
    if (icon.seti) {
        // Seti glyphs fill about half of their em square; VS Code draws them at 150%.
        val fontSize = with(LocalDensity.current) { (size * 1.55f).toSp() }
        Box(modifier.size(size), contentAlignment = Alignment.Center) {
            Text(
                text = icon.glyph.toString(),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.wrapContentSize(unbounded = true),
                style = TextStyle(
                    fontFamily = app.pocketcode.ui.theme.SetiFont,
                    fontSize = fontSize,
                    lineHeight = fontSize,
                    color = icon.color,
                    textAlign = TextAlign.Center,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
            )
        }
        return
    }
    val label = icon.label
    if (label == null) {
        CodiconIcon(icon.glyph, modifier, tint = icon.color, size = size)
        return
    }
    // Sized from dp, not sp, so the label always fits the icon box whatever the system font size.
    val scale = when (label.length) {
        1 -> 1.0f
        2 -> 0.74f
        else -> 0.58f
    }
    val fontSize = with(LocalDensity.current) { (size * scale).toSp() }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Text(
            text = label,
            maxLines = 1,
            softWrap = false,
            style = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Bold,
                fontSize = fontSize,
                lineHeight = fontSize,
                letterSpacing = if (label.length > 1) (-0.04).sp * fontSize.value else 0.sp,
                color = icon.color,
                textAlign = TextAlign.Center,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
        )
    }
}
