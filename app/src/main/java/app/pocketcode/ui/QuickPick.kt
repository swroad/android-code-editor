package app.pocketcode.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.pocketcode.IdeDialog
import app.pocketcode.IdeViewModel
import app.pocketcode.editor.LanguageId
import app.pocketcode.files.FsEntry
import app.pocketcode.ui.theme.LocalVsColors
import app.pocketcode.ui.theme.VsThemeId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private class PickItem(
    val label: String,
    val detail: String?,
    val icon: Char,
    val iconTint: Color?,
    val fileIcon: app.pocketcode.editor.FileIcon? = null,
    val action: () -> Unit,
)

/**
 * VS Code's quick pick: without a prefix it opens files of the workspace by name (Ctrl+P);
 * with ">" it runs commands (Ctrl+Shift+P, F1).
 */
@Composable
fun QuickPickDialog(vm: IdeViewModel, initial: String) {
    val colors = LocalVsColors.current
    var value by remember { mutableStateOf(TextFieldValue(initial, TextRange(initial.length))) }
    val focus = remember { FocusRequester() }
    var files by remember { mutableStateOf<List<File>?>(null) }
    val root = vm.workspace?.localFile

    LaunchedEffect(root) {
        files = if (root == null) emptyList() else withContext(Dispatchers.IO) { listWorkspaceFiles(root) }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }

    val query = value.text
    val commandMode = query.startsWith(">")
    val items: List<PickItem> = if (commandMode) {
        val q = query.removePrefix(">").trim()
        commands(vm).filter { matches(it.label, q) }
    } else {
        val q = query.trim()
        val all = files.orEmpty()
        val dark = colors.isDark
        val openDocs = vm.docs.mapNotNull { it.entry?.localFile?.absolutePath }.toSet()
        all.asSequence()
            .filter { matches(it.name, q) || (q.contains('/') && matches(it.relativeTo(root!!).path, q)) }
            .sortedWith(compareBy<File>({ it.absolutePath !in openDocs }, { score(it.name, q) }, { it.name.length }))
            .take(200)
            .map { f ->
                val fileIcon = SetiIcons.iconFor(f.name, dark) ?: LanguageId.iconFor(f.name)
                PickItem(f.name, f.parentFile?.relativeToOrSelf(root!!)?.path?.ifEmpty { null }, fileIcon.glyph, fileIcon.color, fileIcon) {
                    vm.openEntry(FsEntry.Local(f))
                }
            }
            .toList()
    }

    Dialog(onDismissRequest = { vm.dialog = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().clickable(onClick = { vm.dialog = null }, indication = null,
            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }),
            contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .padding(top = 48.dp, start = 12.dp, end = 12.dp)
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .background(colors.widgetBg, RoundedCornerShape(6.dp))
                    .border(1.dp, colors.widgetBorder, RoundedCornerShape(6.dp))
                    .pointerInput(Unit) { detectTapGestures { } }
                    .padding(6.dp),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(colors.inputBg, RoundedCornerShape(3.dp))
                        .border(1.dp, colors.focusBorder, RoundedCornerShape(3.dp))
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    if (query.isEmpty()) {
                        Text(
                            if (root == null) "명령을 찾으려면 > 를 입력하세요" else "파일 이름으로 찾기 (> 를 입력하면 명령)",
                            color = colors.inputPlaceholderFg, fontSize = 14.sp,
                        )
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = { value = it },
                        singleLine = true,
                        textStyle = TextStyle(color = colors.inputFg, fontSize = 14.sp),
                        cursorBrush = SolidColor(colors.inputFg),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = {
                            items.firstOrNull()?.let { vm.dialog = null; it.action() }
                        }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                }
                LazyColumn(Modifier.heightIn(max = 420.dp).fillMaxWidth().padding(top = 4.dp)) {
                    itemsIndexed(items) { index, item ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(if (index == 0) colors.listActiveSelectionBg else Color.Transparent, RoundedCornerShape(3.dp))
                                .clickable { vm.dialog = null; item.action() }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val fileIcon = item.fileIcon
                            if (fileIcon != null) {
                                FileIconView(fileIcon, size = 15.dp)
                            } else {
                                CodiconIcon(item.icon, tint = item.iconTint ?: colors.iconFg, size = 15.dp)
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(item.label, color = colors.editorFg, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (item.detail != null) {
                                Spacer(Modifier.width(8.dp))
                                Text(item.detail, color = colors.descriptionFg, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    if (items.isEmpty()) {
                        item {
                            Text(
                                when {
                                    !commandMode && files == null -> "파일 목록을 읽는 중..."
                                    !commandMode && root == null -> "파일을 찾으려면 먼저 폴더를 여세요. > 를 입력하면 명령을 찾아요."
                                    else -> "일치하는 항목이 없어요."
                                },
                                color = colors.descriptionFg, fontSize = 13.sp,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun matches(text: String, query: String): Boolean {
    if (query.isEmpty()) return true
    val t = text.lowercase()
    val q = query.lowercase()
    if (t.contains(q)) return true
    var i = 0
    for (c in t) if (i < q.length && c == q[i]) i++
    return i == q.length
}

/** Lower is better: exact prefix, then substring, then fuzzy. */
private fun score(text: String, query: String): Int {
    if (query.isEmpty()) return 0
    val t = text.lowercase()
    val q = query.lowercase()
    return when {
        t.startsWith(q) -> 0
        t.contains(q) -> 1
        else -> 2
    }
}

private val skippedDirs = setOf("node_modules", "build", "__pycache__", ".git", ".gradle", ".idea", "venv", ".venv")

private fun listWorkspaceFiles(root: File, limit: Int = 5000): List<File> {
    val out = ArrayList<File>()
    root.walkTopDown()
        .onEnter { d -> d == root || (!d.name.startsWith(".") && d.name !in skippedDirs) }
        .filter { it.isFile }
        .take(limit)
        .forEach { out += it }
    return out
}

private fun commands(vm: IdeViewModel): List<PickItem> {
    val doc = vm.activeDoc
    val list = ArrayList<PickItem>()
    fun cmd(label: String, icon: Char = Codicon.CHEVRON_RIGHT, detail: String? = null, enabled: Boolean = true, action: () -> Unit) {
        if (enabled) list += PickItem(label, detail, icon, null, action = action)
    }
    cmd("실행: 현재 파일 실행", Codicon.PLAY, "F5", enabled = doc != null) { vm.runActive() }
    cmd("실행: 중지", Codicon.DEBUG_STOP, enabled = vm.runner.isRunning) { vm.runner.stop() }
    cmd("터미널: 새 셸 터미널", Codicon.TERMINAL_BASH) { vm.runner.newShell() }
    cmd("터미널: 지우기", Codicon.CLEAR_ALL, enabled = vm.runner.activeTab != null) { vm.runner.clear() }
    cmd("보기: 터미널 열기/닫기", Codicon.TERMINAL, "Ctrl+`") { vm.panelOpen = !vm.panelOpen }
    cmd("보기: 탐색기 열기/닫기", Codicon.FILES, "Ctrl+B") { vm.explorerOpen = !vm.explorerOpen }
    cmd("보기: 패널 최대화 전환", Codicon.CHEVRON_UP, enabled = vm.panelOpen) { vm.panelMaximized = !vm.panelMaximized }
    cmd("파일: 새 파일", Codicon.NEW_FILE, "Ctrl+N") { vm.newFileIn(null) }
    cmd("파일: 새 제목 없는 파일", Codicon.NEW_FILE) { vm.newUntitled() }
    cmd("Python: 패키지 관리 (pip)", Codicon.EXTENSIONS) { vm.dialog = IdeDialog.Packages }
    cmd("파일: 파일 열기...", Codicon.GO_TO_FILE, "Ctrl+O") { vm.actions?.pickFile() }
    cmd("파일: 폴더 열기...", Codicon.FOLDER_OPENED) { vm.actions?.pickFolder() }
    cmd("파일: 저장", Codicon.SAVE, "Ctrl+S", enabled = doc != null) { vm.save() }
    cmd("파일: 다른 이름으로 저장...", Codicon.SAVE, "Ctrl+Shift+S", enabled = doc != null) { vm.saveAs() }
    cmd("파일: 모두 저장", Codicon.SAVE_ALL) { vm.saveAll() }
    cmd("파일: 탭 닫기", Codicon.CLOSE, "Ctrl+W", enabled = doc != null) { doc?.let { vm.requestClose(it) } }
    cmd("파일: 모든 탭 닫기", Codicon.CLOSE_ALL, enabled = vm.docs.isNotEmpty()) { vm.closeAll() }
    cmd("편집: 찾기", Codicon.SEARCH, "Ctrl+F", enabled = doc != null) { vm.findReplaceOpen = false; vm.findOpen = true }
    cmd("편집: 바꾸기", Codicon.REPLACE, "Ctrl+H", enabled = doc != null) { vm.findReplaceOpen = true; vm.findOpen = true }
    cmd("편집: 줄로 이동...", Codicon.ARROW_DOWN, "Ctrl+G", enabled = doc != null) { vm.dialog = IdeDialog.GoToLine }
    cmd("보기: 자동 줄 바꿈 전환", Codicon.WORD_WRAP) { vm.settings.wordWrap = !vm.settings.wordWrap; vm.applyEditorSettings() }
    cmd("보기: 글꼴 크게", Codicon.ZOOM_IN, "Ctrl+=") {
        vm.settings.fontSize = (vm.settings.fontSize + 1).coerceAtMost(28f); vm.applyEditorSettings()
    }
    cmd("보기: 글꼴 작게", Codicon.ZOOM_OUT, "Ctrl+-") {
        vm.settings.fontSize = (vm.settings.fontSize - 1).coerceAtLeast(9f); vm.applyEditorSettings()
    }
    for (theme in VsThemeId.entries) {
        cmd("기본 설정: 색 테마 - ${theme.displayName}", Codicon.SYMBOL_COLOR, if (vm.settings.themeId == theme.id) "현재" else null) {
            vm.setTheme(theme)
        }
    }
    if (doc != null) {
        for (lang in LanguageId.entries) {
            cmd("언어 모드 변경: ${lang.displayName}", lang.icon, if (doc.language == lang) "현재" else null) { vm.setLanguage(doc, lang) }
        }
    }
    cmd("기본 설정: 설정 열기", Codicon.SETTINGS_GEAR) { vm.dialog = IdeDialog.Settings }
    cmd("도움말: Pocket Code 정보", Codicon.INFO) { vm.dialog = IdeDialog.About }
    return list
}
