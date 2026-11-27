package app.pocketcode.ui

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pocketcode.IdeViewModel
import app.pocketcode.editor.LanguageId
import app.pocketcode.ui.theme.LocalVsColors
import io.github.rosemoe.sora.widget.CodeEditor

/** Keys that are awkward to reach on a phone keyboard, shown above the keyboard while editing. */
@Composable
fun SymbolBar(vm: IdeViewModel) {
    val colors = LocalVsColors.current
    val doc = vm.activeDoc ?: return
    val editor = doc.editor ?: return
    val symbols = when (doc.language) {
        LanguageId.Python -> listOf(":", "(", ")", "[", "]", "{", "}", "'", "\"", "=", "#", "+", "-", "*", "/", "%", "<", ">", "!", "_", ".", ",", "\\")
        LanguageId.Html -> listOf("<", ">", "/", "=", "\"", "'", "!", "-", "{", "}", ":", ";", "#", ".", "(", ")", "&", "_")
        LanguageId.Css -> listOf("{", "}", ":", ";", "#", ".", "-", "(", ")", "%", "\"", "'", ",", ">", "*", "!")
        else -> listOf("{", "}", "(", ")", ";", "[", "]", "=", "\"", "'", "<", ">", "+", "-", "*", "/", "%", "&", "|", "!", "#", ".", ",", ":", "_", "\\")
    }
    Row(
        Modifier
            .fillMaxWidth()
            .height(38.dp)
            .background(colors.sideBarBg)
            .drawBehind { drawLine(colors.border, Offset(0f, 0f), Offset(size.width, 0f), 1f) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KeyCap("⇥") { sendKey(editor, KeyEvent.KEYCODE_TAB) }
        ToolButton(Codicon.UNDO, "실행 취소", { if (editor.canUndo()) editor.undo() }, size = 38.dp, enabled = !doc.readOnly)
        ToolButton(Codicon.REDO, "다시 실행", { if (editor.canRedo()) editor.redo() }, size = 38.dp, enabled = !doc.readOnly)
        Row(Modifier.weight(1f).fillMaxHeight().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            for (s in symbols) KeyCap(s) { if (!doc.readOnly) editor.commitText(s) }
        }
        KeyCap("←") { sendKey(editor, KeyEvent.KEYCODE_DPAD_LEFT) }
        KeyCap("→") { sendKey(editor, KeyEvent.KEYCODE_DPAD_RIGHT) }
    }
}

@Composable
private fun KeyCap(label: String, onClick: () -> Unit) {
    val colors = LocalVsColors.current
    Box(
        Modifier
            .fillMaxHeight()
            .widthIn(min = 36.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = colors.editorFg, fontSize = 17.sp, fontFamily = FontFamily.Monospace)
    }
}

private fun sendKey(editor: CodeEditor, keyCode: Int) {
    editor.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
    editor.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
}
