package app.pocketcode.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pocketcode.IdeDialog
import app.pocketcode.IdeViewModel
import app.pocketcode.editor.EditorDocument
import app.pocketcode.editor.LanguageId
import app.pocketcode.ui.theme.LocalVsColors

/**
 * The tab strip with the editor actions (run, menu), like VS Code's editor title area.
 * With [terminalMode] (the terminal fills the screen) it lists the open terminals instead of files.
 */
@Composable
fun TitleBar(vm: IdeViewModel, showExplorerButton: Boolean, terminalMode: Boolean = false, onToggleExplorer: () -> Unit) {
    val colors = LocalVsColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .background(colors.tabsBg)
            .drawBehind {
                drawLine(colors.border, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1f)
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showExplorerButton) {
            ToolButton(Icons.explorer, "탐색기", onToggleExplorer, tint = colors.activityBarFg, size = 40.dp, iconSize = 20.dp)
        }
        if (terminalMode) {
            TerminalStrip(vm, Modifier.weight(1f))
            ToolButton(Codicon.ADD, "새 셸 터미널", { vm.runner.newShell() }, size = 36.dp, iconSize = 17.dp)
            ToolButton(Codicon.CLEAR_ALL, "터미널 지우기", { vm.runner.clear() }, size = 36.dp, iconSize = 17.dp, enabled = vm.runner.activeTab != null)
        } else {
            TabStrip(vm, Modifier.weight(1f))
        }
        val doc = vm.activeDoc
        val running = vm.runner.isRunning
        if (running) {
            ToolButton(Codicon.DEBUG_STOP, "중지", { vm.runner.stop() }, tint = colors.errorFg, size = 40.dp, iconSize = 18.dp)
        } else {
            val runnable = doc?.language?.runnable == true
            ToolButton(
                if (doc?.language == LanguageId.Html) Codicon.OPEN_PREVIEW else Codicon.PLAY,
                if (doc?.language == LanguageId.Html) "미리보기" else "실행",
                { vm.runActive() },
                tint = if (runnable) Icons.runGreen else colors.iconFg,
                enabled = doc != null,
                size = 40.dp,
                iconSize = 18.dp,
            )
        }
        MoreMenu(vm)
    }
}

private object Icons {
    const val explorer = Codicon.FILES
    val runGreen = androidx.compose.ui.graphics.Color(0xFF89D185)
}

@Composable
private fun MoreMenu(vm: IdeViewModel) {
    var open by remember { mutableStateOf(false) }
    Box {
        ToolButton(Codicon.ELLIPSIS, "더 보기", { open = true }, size = 40.dp, iconSize = 18.dp)
        val doc = vm.activeDoc
        VsMenu(
            expanded = open,
            onDismiss = { open = false },
            entries = listOf(
                MenuEntry("명령 팔레트...", Codicon.CHEVRON_RIGHT, "Ctrl+Shift+P") { vm.dialog = IdeDialog.QuickPick(">") },
                MenuEntry("파일로 이동...", Codicon.GO_TO_FILE, "Ctrl+P", enabled = vm.workspace != null) {
                    vm.dialog = IdeDialog.QuickPick("")
                },
                MenuEntry("새 파일", Codicon.NEW_FILE, "Ctrl+N", dividerBefore = true) { vm.newFileIn(null) },
                MenuEntry("파일 열기...", Codicon.GO_TO_FILE, "Ctrl+O") { vm.actions?.pickFile() },
                MenuEntry("폴더 열기...", Codicon.FOLDER_OPENED) { vm.actions?.pickFolder() },
                MenuEntry("저장", Codicon.SAVE, "Ctrl+S", enabled = doc != null, dividerBefore = true) { vm.save() },
                MenuEntry("다른 이름으로 저장...", null, "Ctrl+Shift+S", enabled = doc != null) { vm.saveAs() },
                MenuEntry("모두 저장", Codicon.SAVE_ALL, enabled = vm.docs.any { it.dirty }) { vm.saveAll() },
                MenuEntry("찾기", Codicon.SEARCH, "Ctrl+F", enabled = doc != null, dividerBefore = true) {
                    vm.findReplaceOpen = false; vm.findOpen = true
                },
                MenuEntry("바꾸기", Codicon.REPLACE, "Ctrl+H", enabled = doc != null && doc.readOnly.not()) {
                    vm.findReplaceOpen = true; vm.findOpen = true
                },
                MenuEntry("줄로 이동...", null, "Ctrl+G", enabled = doc != null) { vm.dialog = IdeDialog.GoToLine },
                MenuEntry(if (vm.panelOpen) "터미널 닫기" else "터미널 열기", Codicon.TERMINAL, "Ctrl+`", dividerBefore = true) {
                    vm.panelOpen = !vm.panelOpen
                },
                MenuEntry("새 셸 터미널", Codicon.TERMINAL_BASH) { vm.runner.newShell() },
                MenuEntry("Python 패키지 (pip)...", Codicon.EXTENSIONS) { vm.dialog = IdeDialog.Packages },
                MenuEntry("설정", Codicon.SETTINGS_GEAR, dividerBefore = true) { vm.dialog = IdeDialog.Settings },
                MenuEntry("Pocket Code 정보", Codicon.INFO) { vm.dialog = IdeDialog.About },
            ),
        )
    }
}

/** The open terminals (runs, shells, pip tasks) as tabs. */
@Composable
private fun TerminalStrip(vm: IdeViewModel, modifier: Modifier) {
    val colors = LocalVsColors.current
    val listState = rememberLazyListState()
    val tabs = vm.runner.tabs
    val activeIndex = tabs.indexOf(vm.runner.activeTab)
    LaunchedEffect(activeIndex, tabs.size) {
        if (activeIndex >= 0) listState.animateScrollToItem(activeIndex)
    }
    if (tabs.isEmpty()) {
        Box(modifier.fillMaxHeight().padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
            Text("열린 터미널이 없어요", color = colors.tabInactiveFg, fontSize = 13.sp, maxLines = 1)
        }
        return
    }
    LazyRow(
        state = listState,
        modifier = modifier.fillMaxHeight().padding(start = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(tabs.size, key = { tabs[it].id }) { i -> TerminalChip(vm, tabs[i]) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabStrip(vm: IdeViewModel, modifier: Modifier) {
    val listState = rememberLazyListState()
    val active = vm.activeIndex
    LaunchedEffect(active, vm.docs.size) {
        if (active >= 0) listState.animateScrollToItem(active)
    }
    LazyRow(state = listState, modifier = modifier.fillMaxHeight()) {
        itemsIndexed(vm.docs, key = { _, d -> d.id }) { index, doc ->
            EditorTab(vm, doc, index == active, onClick = { vm.select(index) })
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EditorTab(vm: IdeViewModel, doc: EditorDocument, active: Boolean, onClick: () -> Unit) {
    val colors = LocalVsColors.current
    var menu by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val fileIcon = LanguageId.iconFor(doc.name)
    Box {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .background(if (active) colors.tabActiveBg else colors.tabInactiveBg)
                .drawBehind {
                    drawLine(colors.tabBorder, Offset(size.width - 0.5f, 0f), Offset(size.width - 0.5f, size.height), 1f)
                    if (active) drawLine(colors.tabActiveBorderTop, Offset(0f, 1f), Offset(size.width, 1f), 2.dp.toPx())
                }
                .combinedClickable(onClick = onClick, onLongClick = { menu = true })
                .padding(start = 10.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FileIconView(fileIcon, size = 14.dp)
            Box(Modifier.width(6.dp))
            Text(
                doc.name,
                color = if (active) colors.tabActiveFg else colors.tabInactiveFg,
                fontSize = 13.sp,
                fontStyle = if (doc.isUntitled) FontStyle.Italic else FontStyle.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 2.dp),
            )
            if (doc.readOnly) CodiconIcon(Codicon.LOCK, tint = colors.descriptionFg, size = 12.dp)
            val closeIcon = if (doc.dirty && !active) Codicon.CIRCLE_FILLED else Codicon.CLOSE
            ToolButton(
                closeIcon,
                "닫기",
                { vm.requestClose(doc) },
                tint = if (doc.dirty && !active) colors.tabInactiveFg else if (active) colors.tabActiveFg else colors.tabInactiveFg,
                size = 28.dp,
                iconSize = if (closeIcon == Codicon.CIRCLE_FILLED) 10.dp else 14.dp,
            )
            if (doc.dirty && active) {
                // VS Code shows a dot for unsaved changes; keep the close button usable on touch screens.
                CodiconIcon(Codicon.CIRCLE_FILLED, tint = colors.modifiedFg, size = 8.dp, modifier = Modifier.padding(end = 6.dp))
            }
        }
        VsMenu(
            expanded = menu,
            onDismiss = { menu = false },
            entries = listOfNotNull(
                MenuEntry("닫기", Codicon.CLOSE) { vm.requestClose(doc) },
                MenuEntry("다른 탭 닫기") { vm.closeOthers(doc) },
                MenuEntry("모두 닫기", Codicon.CLOSE_ALL) { vm.closeAll() },
                doc.entry?.let { e ->
                    MenuEntry("경로 복사", Codicon.COPY, dividerBefore = true) { clipboard.setText(AnnotatedString(e.displayPath)) }
                },
                MenuEntry("이름 바꾸기", Codicon.EDIT, enabled = doc.entry != null) { doc.entry?.let { vm.rename(it) } },
            ),
        )
    }
}

