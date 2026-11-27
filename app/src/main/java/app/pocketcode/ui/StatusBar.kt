package app.pocketcode.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pocketcode.IdeDialog
import app.pocketcode.IdeViewModel
import app.pocketcode.editor.LanguageId
import app.pocketcode.files.TextCodec
import app.pocketcode.ui.theme.LocalVsColors

@Composable
fun StatusBar(vm: IdeViewModel) {
    val colors = LocalVsColors.current
    val running = vm.runner.isRunning
    val bg = if (running) colors.statusBarRunningBg else colors.statusBarBg
    val fg = colors.statusBarFg
    val doc = vm.activeDoc
    BoxWithConstraints(Modifier.fillMaxWidth().height(24.dp).background(bg)) {
        val narrow = maxWidth < 420.dp
        Row(Modifier.fillMaxWidth().fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
            StatusItem(fg, onClick = { vm.explorerOpen = !vm.explorerOpen }) {
                CodiconIcon(Codicon.ROOT_FOLDER, tint = fg, size = 13.dp)
                Spacer(Modifier.width(4.dp))
                Text(vm.workspace?.name ?: "폴더 없음", color = fg, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (running) {
                StatusItem(fg, onClick = { vm.panelOpen = true }) {
                    CodiconIcon(Codicon.PLAY, tint = fg, size = 13.dp)
                    Spacer(Modifier.width(3.dp))
                    Text("실행 중", color = fg, fontSize = 12.sp, maxLines = 1)
                }
            }
            Spacer(Modifier.weight(1f))
            if (doc != null) {
                StatusItem(fg, onClick = { vm.dialog = IdeDialog.GoToLine }) {
                    val sel = if (doc.selectedChars > 0) " (${doc.selectedChars} 선택)" else ""
                    Text("줄 ${doc.cursorLine}, 열 ${doc.cursorColumn}$sel", color = fg, fontSize = 12.sp, maxLines = 1)
                }
                if (!narrow) {
                    IndentItem(vm, fg)
                    StatusItem(fg) { Text(TextCodec.displayName(doc.charset, doc.bom), color = fg, fontSize = 12.sp, maxLines = 1) }
                    StatusItem(fg, onClick = { doc.crlf = !doc.crlf; vm.onEdited(doc) }) {
                        Text(if (doc.crlf) "CRLF" else "LF", color = fg, fontSize = 12.sp)
                    }
                }
                LanguageItem(vm, fg)
            }
        }
    }
}

@Composable
private fun StatusItem(fg: Color, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxHeight()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@Composable
private fun IndentItem(vm: IdeViewModel, fg: Color) {
    var open by remember { mutableStateOf(false) }
    Box {
        StatusItem(fg, onClick = { open = true }) {
            Text(if (vm.settings.insertSpaces) "공백: ${vm.settings.tabSize}" else "탭 크기: ${vm.settings.tabSize}", color = fg, fontSize = 12.sp)
        }
        VsMenu(
            expanded = open,
            onDismiss = { open = false },
            entries = listOf(2, 4, 8).map { n ->
                MenuEntry("들여쓰기 ${n}칸", if (vm.settings.tabSize == n) Codicon.CHECK else null) {
                    vm.settings.tabSize = n
                    vm.applyEditorSettings()
                }
            } + MenuEntry(if (vm.settings.insertSpaces) "탭 문자로 들여쓰기" else "공백으로 들여쓰기", dividerBefore = true) {
                vm.settings.insertSpaces = !vm.settings.insertSpaces
                vm.applyEditorSettings()
            },
        )
    }
}

@Composable
private fun LanguageItem(vm: IdeViewModel, fg: Color) {
    val doc = vm.activeDoc ?: return
    var open by remember { mutableStateOf(false) }
    Box {
        StatusItem(fg, onClick = { open = true }) {
            Text(doc.language.displayName, color = fg, fontSize = 12.sp, maxLines = 1)
        }
        VsMenu(
            expanded = open,
            onDismiss = { open = false },
            entries = LanguageId.entries.map { lang ->
                MenuEntry(lang.displayName, if (lang == doc.language) Codicon.CHECK else null) { vm.setLanguage(doc, lang) }
            },
        )
    }
}
