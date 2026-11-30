package app.pocketcode.ui

import android.content.Context
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.pocketcode.IdeViewModel
import app.pocketcode.run.TerminalTab
import app.pocketcode.ui.theme.LocalVsColors
import com.termux.terminal.TerminalSession
import com.termux.view.TerminalView
import com.termux.view.TerminalViewClient

/**
 * The panel with the integrated terminal. [compact] is the full-screen terminal of the switched
 * phone layout: no maximize button, and closing goes back to the editor.
 */
@Composable
fun PanelPane(vm: IdeViewModel, modifier: Modifier = Modifier, compact: Boolean = false) {
    val colors = LocalVsColors.current
    val runner = vm.runner
    Column(modifier.fillMaxSize().background(colors.panelBg)) {
        // In the switched layout the title bar shows the terminal tabs and their buttons instead.
        if (!compact) Row(
            Modifier
                .fillMaxWidth()
                .height(36.dp)
                .drawBehind { drawLine(colors.panelBorder, Offset(0f, 0f), Offset(size.width, 0f), 1f) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.fillMaxHeight().padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                Text("터미널", color = colors.panelTitleActiveFg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp)
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.panelTitleActiveBorder),
                )
            }
            Row(
                Modifier.weight(1f).fillMaxHeight().horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (tab in runner.tabs) TerminalChip(vm, tab)
            }
            val active = runner.activeTab
            if (active?.running == true) {
                ToolButton(Codicon.DEBUG_STOP, "중지", { runner.stop() }, tint = colors.errorFg, size = 32.dp)
            }
            ToolButton(Codicon.ADD, "새 셸 터미널", { runner.newShell() }, size = 32.dp)
            ToolButton(Codicon.CLEAR_ALL, "터미널 지우기", { runner.clear() }, size = 32.dp, enabled = active != null)
            if (!compact) {
                ToolButton(
                    if (vm.panelMaximized) Codicon.CHEVRON_DOWN else Codicon.CHEVRON_UP,
                    if (vm.panelMaximized) "패널 크기 복원" else "패널 최대화",
                    { vm.panelMaximized = !vm.panelMaximized },
                    size = 32.dp,
                )
            }
            ToolButton(
                Codicon.CLOSE,
                if (compact) "편집기로 돌아가기" else "패널 닫기",
                { vm.panelOpen = false; vm.panelMaximized = false },
                size = 32.dp,
            )
        }
        runner.preparing?.let { msg ->
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.focusBorder, trackColor = colors.panelBg)
            Text(msg, color = colors.descriptionFg, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (runner.tabs.isEmpty() && runner.preparing == null) {
                Text(
                    "▶ 버튼으로 파일을 실행하면 여기에 결과가 나와요. + 버튼은 셸 터미널을 열어요.",
                    color = colors.descriptionFg,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(14.dp),
                )
            } else {
                TerminalHost(vm)
            }
        }
        if (runner.activeTab?.running == true) InputBar(vm)
    }
}

/** A terminal tab: its program, shell or task, with a close button. */
@Composable
fun TerminalChip(vm: IdeViewModel, tab: TerminalTab) {
    val colors = LocalVsColors.current
    val active = vm.runner.activeTab === tab
    Row(
        Modifier
            .padding(horizontal = 2.dp)
            .height(26.dp)
            .background(if (active) colors.listInactiveSelectionBg else colors.panelBg, RoundedCornerShape(4.dp))
            .clickable { vm.runner.select(tab) }
            .padding(start = 8.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CodiconIcon(
            when {
                tab.kind == TerminalTab.Kind.Shell -> Codicon.TERMINAL_BASH
                tab.kind == TerminalTab.Kind.Task -> Codicon.PACKAGE
                tab.running -> Codicon.PLAY
                else -> Codicon.TERMINAL
            },
            tint = if (tab.running && tab.kind != TerminalTab.Kind.Shell) Color89 else colors.panelTitleActiveFg,
            size = 13.dp,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            tab.title,
            color = if (active) colors.panelTitleActiveFg else colors.panelTitleInactiveFg,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        ToolButton(Codicon.CLOSE, "터미널 닫기", { vm.runner.close(tab) }, size = 22.dp, iconSize = 12.dp)
    }
}

private val Color89 = androidx.compose.ui.graphics.Color(0xFF89D185)

@Composable
private fun TerminalHost(vm: IdeViewModel) {
    val density = LocalDensity.current
    val colors = LocalVsColors.current
    val fontPx = with(density) { vm.settings.terminalFontSize.sp.toPx() }.toInt()
    AndroidView(
        modifier = Modifier.fillMaxSize().background(colors.terminalBg),
        factory = { ctx ->
            TerminalView(ctx, null).apply {
                setTerminalViewClient(ViewClient(ctx, this, vm))
                // setTextSize creates the renderer (monospace); setTypeface would fail before it.
                setTextSize(fontPx)
                tag = fontPx
                isFocusable = true
                isFocusableInTouchMode = true
                vm.runner.view = this
            }
        },
        update = { view ->
            if (view.tag != fontPx) {
                view.tag = fontPx
                view.setTextSize(fontPx)
            }
            vm.runner.activeTab?.let { if (view.currentSession !== it.session) view.attachSession(it.session) }
        },
    )
    DisposableEffect(Unit) {
        onDispose { vm.runner.view = null }
    }
}

/** A line editor for program input; works with any keyboard, including Korean IMEs. */
@Composable
private fun InputBar(vm: IdeViewModel) {
    val colors = LocalVsColors.current
    var text by rememberSaveable { mutableStateOf("") }
    val send = {
        vm.runner.sendText(text + "\r")
        text = ""
    }
    Row(
        Modifier
            .fillMaxWidth()
            .height(40.dp)
            .drawBehind { drawLine(colors.panelBorder, Offset(0f, 0f), Offset(size.width, 0f), 1f) }
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("^C", color = colors.errorFg, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clickable { vm.runner.interrupt() }.padding(horizontal = 8.dp, vertical = 6.dp))
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(colors.inputBg, RoundedCornerShape(3.dp))
                .border(1.dp, colors.inputBorder, RoundedCornerShape(3.dp))
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (text.isEmpty()) Text("프로그램에 보낼 입력 (Enter로 보내기)", color = colors.inputPlaceholderFg, fontSize = 13.sp, maxLines = 1)
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                textStyle = TextStyle(color = colors.inputFg, fontSize = 14.sp),
                cursorBrush = SolidColor(colors.inputFg),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        ToolButton(Codicon.SEND, "보내기", { send() }, size = 34.dp)
    }
}

private class ViewClient(
    private val context: Context,
    private val view: TerminalView,
    private val vm: IdeViewModel,
) : TerminalViewClient {
    override fun onScale(scale: Float): Float {
        val next = (vm.settings.terminalFontSize * scale).coerceIn(8f, 28f)
        if (kotlin.math.abs(next - vm.settings.terminalFontSize) > 0.5f) {
            vm.settings.terminalFontSize = next
            return 1f
        }
        return scale
    }

    override fun onSingleTapUp(e: MotionEvent) {
        view.requestFocus()
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(view, 0)
    }

    override fun shouldBackButtonBeMappedToEscape() = false
    override fun shouldEnforceCharBasedInput() = true
    override fun shouldUseCtrlSpaceWorkaround() = false
    override fun isTerminalViewSelected() = true
    override fun copyModeChanged(copyMode: Boolean) {}
    override fun onKeyDown(keyCode: Int, e: KeyEvent, session: TerminalSession): Boolean = false
    override fun onKeyUp(keyCode: Int, e: KeyEvent): Boolean = false
    override fun onLongPress(event: MotionEvent): Boolean = false
    override fun readControlKey() = false
    override fun readAltKey() = false
    override fun readShiftKey() = false
    override fun readFnKey() = false
    override fun onCodePoint(codePoint: Int, ctrlDown: Boolean, session: TerminalSession): Boolean = false
    override fun onEmulatorSet() {
        view.setTerminalCursorBlinkerRate(500)
        view.setTerminalCursorBlinkerState(true, true)
    }

    override fun logError(tag: String?, message: String?) {}
    override fun logWarn(tag: String?, message: String?) {}
    override fun logInfo(tag: String?, message: String?) {}
    override fun logDebug(tag: String?, message: String?) {}
    override fun logVerbose(tag: String?, message: String?) {}
    override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) {}
    override fun logStackTrace(tag: String?, e: Exception?) {}
}
