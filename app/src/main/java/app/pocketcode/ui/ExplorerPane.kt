package app.pocketcode.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pocketcode.IdeViewModel
import app.pocketcode.editor.LanguageId
import app.pocketcode.files.FsEntry
import app.pocketcode.files.StorageAccess
import app.pocketcode.ui.theme.LocalVsColors

private class TreeRow(val entry: FsEntry, val depth: Int)

/** VS Code's Explorer view: the open folder as a tree, plus recent items. */
@Composable
fun ExplorerPane(vm: IdeViewModel, onOpened: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalVsColors.current
    Column(modifier.fillMaxSize().background(colors.sideBarBg)) {
        Row(Modifier.fillMaxWidth().height(36.dp), verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("탐색기", Modifier.weight(1f)) {
                ToolButton(Codicon.NEW_FILE, "새 파일", { vm.newFileIn(null) }, size = 30.dp)
                ToolButton(Codicon.NEW_FOLDER, "새 폴더", { vm.newFolderIn(null) }, size = 30.dp, enabled = vm.workspace != null)
                ToolButton(Codicon.REFRESH, "새로 고침", { vm.refreshExplorer() }, size = 30.dp, enabled = vm.workspace != null)
                ToolButton(Codicon.COLLAPSE_ALL, "모두 접기", { vm.collapseAll() }, size = 30.dp, enabled = vm.workspace != null)
                FolderMenuButton(vm)
            }
        }

        val root = vm.workspace
        val rows = remember(root, vm.expanded.toMap(), vm.children.toMap()) { buildRows(vm, root) }
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            if (!vm.hasStorageAccess && !vm.settings.storagePromptDismissed) {
                item { StorageCard(vm) }
            }
            vm.fileClipboard?.let { clip -> item(key = "clipboard") { ClipboardBanner(vm, clip, root) } }
            if (root == null) {
                item { NoFolder(vm) }
            } else {
                item {
                    WorkspaceHeader(vm, root)
                }
                if (vm.expanded[root.key] == true) {
                    items(rows, key = { it.entry.key }) { row -> TreeItem(vm, row, onOpened) }
                    if (rows.isEmpty() && vm.children[root.key] != null) {
                        item {
                            Text(
                                "빈 폴더예요.",
                                color = colors.descriptionFg,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(start = 28.dp, top = 6.dp, bottom = 6.dp),
                            )
                        }
                    }
                }
            }
            recentSection(vm, onOpened)
        }
    }
}

private fun buildRows(vm: IdeViewModel, root: FsEntry?): List<TreeRow> {
    root ?: return emptyList()
    val out = ArrayList<TreeRow>()
    fun walk(dir: FsEntry, depth: Int) {
        val list = vm.children[dir.key] ?: return
        for (e in list) {
            out += TreeRow(e, depth)
            if (e.isDirectory && vm.expanded[e.key] == true) walk(e, depth + 1)
        }
    }
    walk(root, 0)
    return out
}

@Composable
private fun FolderMenuButton(vm: IdeViewModel) {
    var open by remember { mutableStateOf(false) }
    Box {
        ToolButton(Codicon.ELLIPSIS, "폴더 메뉴", { open = true }, size = 30.dp)
        VsMenu(
            expanded = open,
            onDismiss = { open = false },
            entries = listOfNotNull(
                if (!vm.hasStorageAccess) {
                    MenuEntry("기기 파일 접근 허용...", Codicon.LOCK) { vm.actions?.requestStorageAccess() }
                } else null,
                MenuEntry("폴더 열기...", Codicon.FOLDER_OPENED) { vm.actions?.pickFolder() },
                MenuEntry("파일 열기...", Codicon.GO_TO_FILE) { vm.actions?.pickFile() },
                MenuEntry(
                    if (vm.hasStorageAccess) "기본 폴더 (Documents/PocketCode)" else "기본 폴더 (앱 내부)",
                    Codicon.HOME,
                ) { vm.openDefaultWorkspace() },
                MenuEntry("예제 다시 설치", Codicon.REFRESH) { vm.reinstallExamples() },
                MenuEntry("파일 저장 위치 바꾸기...", Codicon.MOVE) { vm.dialog = app.pocketcode.IdeDialog.BaseFolder },
                if (vm.hasStorageAccess) {
                    MenuEntry("내장 저장소 전체", Codicon.ROOT_FOLDER) { vm.setWorkspace(FsEntry.Local(StorageAccess.externalRoot())) }
                } else null,
                if (vm.workspace != null) MenuEntry("폴더 닫기", Codicon.CLOSE, dividerBefore = true) { vm.closeWorkspace() } else null,
            ),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WorkspaceHeader(vm: IdeViewModel, root: FsEntry) {
    val colors = LocalVsColors.current
    val open = vm.expanded[root.key] == true
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .height(30.dp)
                .background(colors.sideBarSectionHeaderBg)
                .combinedClickable(onClick = { vm.toggleFolder(root) }, onLongClick = { menu = true })
                .padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CodiconIcon(if (open) Codicon.CHEVRON_DOWN else Codicon.CHEVRON_RIGHT, tint = colors.sideBarSectionHeaderFg, size = 16.dp)
            Spacer(Modifier.width(2.dp))
            Text(
                root.name.uppercase(),
                color = colors.sideBarSectionHeaderFg,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        VsMenu(
            expanded = menu,
            onDismiss = { menu = false },
            entries = listOfNotNull(
                MenuEntry("새 파일...", Codicon.NEW_FILE) { vm.newFileIn(root) },
                MenuEntry("새 폴더...", Codicon.NEW_FOLDER) { vm.newFolderIn(root) },
                vm.fileClipboard?.let { clip -> MenuEntry("'${clip.entry.name}' 붙여넣기", Codicon.CLIPPY) { vm.paste(root) } },
                MenuEntry("새로 고침", Codicon.REFRESH, dividerBefore = true) { vm.refreshExplorer() },
            ),
        )
    }
}

/** Shown while a file is cut or copied: where it goes is picked with a long press on a folder. */
@Composable
private fun ClipboardBanner(vm: IdeViewModel, clip: app.pocketcode.FileClip, root: FsEntry?) {
    val colors = LocalVsColors.current
    Column(
        Modifier
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .fillMaxWidth()
            .border(1.dp, colors.focusBorder, RoundedCornerShape(6.dp))
            .background(colors.widgetBg, RoundedCornerShape(6.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CodiconIcon(if (clip.cut) Codicon.MOVE else Codicon.COPY, tint = colors.linkFg, size = 16.dp)
            Spacer(Modifier.width(6.dp))
            Text(
                (if (clip.cut) "옮기는 중: " else "복사한 항목: ") + clip.entry.name,
                color = colors.editorFg,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            "넣을 폴더를 길게 눌러 '붙여넣기'를 고르세요.",
            color = colors.descriptionFg,
            fontSize = 12.sp,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (root != null) VsButton("맨 위 폴더에 붙여넣기", { vm.paste(root) })
            VsButton("취소", { vm.fileClipboard = null }, secondary = true)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TreeItem(vm: IdeViewModel, row: TreeRow, onOpened: () -> Unit) {
    val colors = LocalVsColors.current
    val entry = row.entry
    var menu by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val activeKey = vm.activeDoc?.key
    val selected = entry.key == activeKey
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .height(30.dp)
                .background(if (selected) colors.listInactiveSelectionBg else colors.sideBarBg)
                .combinedClickable(
                    onClick = {
                        if (entry.isDirectory) {
                            vm.toggleFolder(entry)
                        } else {
                            vm.openEntry(entry)
                            onOpened()
                        }
                    },
                    onLongClick = { menu = true },
                )
                .padding(start = (8 + row.depth * 14).dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (entry.isDirectory) {
                val open = vm.expanded[entry.key] == true
                CodiconIcon(if (open) Codicon.CHEVRON_DOWN else Codicon.CHEVRON_RIGHT, tint = colors.sideBarFg, size = 16.dp)
                Spacer(Modifier.width(2.dp))
                CodiconIcon(if (open) Codicon.FOLDER_OPENED else Codicon.FOLDER, tint = colors.sideBarFg.copy(alpha = 0.85f), size = 15.dp)
            } else {
                Spacer(Modifier.width(18.dp))
                FileIconView(LanguageId.iconFor(entry.name), size = 15.dp)
            }
            Spacer(Modifier.width(6.dp))
            val doc = vm.docs.firstOrNull { it.key == entry.key }
            val cut = vm.fileClipboard?.let { it.cut && it.entry.key == entry.key } == true
            Text(
                entry.name,
                color = (if (doc?.dirty == true) colors.modifiedFg else colors.sideBarFg).let { if (cut) it.copy(alpha = 0.5f) else it },
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (doc?.dirty == true) CodiconIcon(Codicon.CIRCLE_FILLED, tint = colors.modifiedFg, size = 8.dp)
        }
        VsMenu(
            expanded = menu,
            onDismiss = { menu = false },
            entries = buildList {
                if (entry.isDirectory) {
                    add(MenuEntry("새 파일...", Codicon.NEW_FILE) { vm.newFileIn(entry) })
                    add(MenuEntry("새 폴더...", Codicon.NEW_FOLDER) { vm.newFolderIn(entry) })
                    add(MenuEntry("이 폴더를 작업 폴더로 열기", Codicon.FOLDER_OPENED) { vm.setWorkspace(entry) })
                } else {
                    add(MenuEntry("열기", Codicon.GO_TO_FILE) { vm.openEntry(entry); onOpened() })
                    if (LanguageId.forFileName(entry.name).runnable) {
                        add(MenuEntry("열고 실행", Codicon.PLAY) { vm.openEntry(entry); onOpened(); vm.runAfterOpen(entry) })
                    }
                }
                add(MenuEntry("잘라내기", null, dividerBefore = true) { vm.cut(entry) })
                add(MenuEntry("복사", Codicon.COPY) { vm.copy(entry) })
                vm.fileClipboard?.let { clip ->
                    val where = if (entry.isDirectory) "이 폴더에" else "같은 폴더에"
                    add(MenuEntry("'${clip.entry.name}' $where 붙여넣기", Codicon.CLIPPY) { vm.paste(entry) })
                }
                add(MenuEntry("다른 폴더로 이동...", Codicon.MOVE) { vm.moveTo(entry) })
                add(MenuEntry("이름 바꾸기...", Codicon.EDIT, dividerBefore = true) { vm.rename(entry) })
                add(MenuEntry("삭제", Codicon.TRASH, destructive = true) { vm.delete(entry) })
                add(MenuEntry("경로 복사", Codicon.COPY, dividerBefore = true) { clipboard.setText(AnnotatedString(entry.displayPath)) })
            },
        )
    }
}

@Composable
private fun StorageCard(vm: IdeViewModel) {
    val colors = LocalVsColors.current
    Column(
        Modifier
            .padding(10.dp)
            .fillMaxWidth()
            .border(1.dp, colors.widgetBorder, RoundedCornerShape(6.dp))
            .background(colors.widgetBg, RoundedCornerShape(6.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CodiconIcon(Codicon.INFO, tint = colors.linkFg, size = 16.dp)
            Spacer(Modifier.width(6.dp))
            Text("기기 파일에 바로 저장하기", color = colors.editorFg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Text(
            if (StorageAccess.usesSettingsScreen) {
                "'모든 파일 접근'을 허용하면 기기의 어떤 폴더든 열고, 고친 내용을 원래 파일에 바로 저장하고, 그 폴더에서 프로그램을 실행할 수 있어요. " +
                    "작업 폴더도 Documents/PocketCode로 옮겨져서 다른 파일 앱이나 PC에서 바로 보여요. 허용하지 않으면 지금 작업 폴더는 앱 안에만 있어요."
            } else {
                "저장소 권한을 허용하면 기기의 폴더를 열고 원래 파일에 바로 저장할 수 있어요."
            },
            color = colors.descriptionFg,
            fontSize = 12.sp,
            lineHeight = 17.sp,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VsButton("권한 허용", { vm.actions?.requestStorageAccess() })
            VsButton("나중에", { vm.settings.storagePromptDismissed = true }, secondary = true)
        }
    }
}

@Composable
private fun NoFolder(vm: IdeViewModel) {
    val colors = LocalVsColors.current
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("열린 폴더가 없어요.", color = colors.sideBarFg, fontSize = 13.sp)
        VsButton("폴더 열기", { vm.actions?.pickFolder() }, Modifier.fillMaxWidth(), icon = Codicon.FOLDER_OPENED)
        VsButton("파일 열기", { vm.actions?.pickFile() }, Modifier.fillMaxWidth(), secondary = true, icon = Codicon.GO_TO_FILE)
    }
}

private const val RECENT_COLLAPSED = 3

/**
 * Recently opened folders and files. Only the newest few show; a long press on the section title
 * (or the "더 보기" row) unfolds the rest, and another long press folds it again.
 */
@OptIn(ExperimentalFoundationApi::class)
private fun LazyListScope.recentSection(vm: IdeViewModel, onOpened: () -> Unit) {
    val folders = vm.settings.recentFolders.filter { it != vm.workspace?.key }.take(6)
    val files = vm.settings.recentFiles.take(10)
    val all = folders.map { it to true } + files.map { it to false }
    if (all.isEmpty()) return
    val expanded = vm.recentExpanded
    val shown = if (expanded) all else all.take(RECENT_COLLAPSED)
    val hidden = all.size - shown.size
    item(key = "recent-header") {
        val colors = LocalVsColors.current
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .height(28.dp)
                .combinedClickable(onClick = {}, onLongClick = { vm.recentExpanded = !expanded }),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionLabel("최근 항목", Modifier.weight(1f)) {
                if (all.size > RECENT_COLLAPSED) {
                    Text(
                        if (expanded) "길게 눌러 접기" else "길게 눌러 ${hidden}개 더",
                        color = colors.descriptionFg, fontSize = 11.sp, modifier = Modifier.padding(end = 8.dp),
                    )
                    CodiconIcon(if (expanded) Codicon.CHEVRON_UP else Codicon.CHEVRON_DOWN, tint = colors.descriptionFg, size = 14.dp)
                    Spacer(Modifier.width(6.dp))
                }
            }
        }
    }
    items(shown, key = { (key, folder) -> (if (folder) "rf:" else "rfile:") + key }) { (key, folder) ->
        RecentRow(vm, key, folder) {
            vm.openRecent(key)
            if (!folder) onOpened()
        }
    }
    if (hidden > 0) {
        item(key = "recent-more") {
            val colors = LocalVsColors.current
            Text(
                "… ${hidden}개 더 보기",
                color = colors.linkFg,
                fontSize = 12.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(onClick = { vm.recentExpanded = true }, onLongClick = { vm.recentExpanded = true })
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun RecentRow(vm: IdeViewModel, key: String, folder: Boolean, onClick: () -> Unit) {
    val colors = LocalVsColors.current
    val path = when {
        key.startsWith(FsEntry.KEY_FILE) -> key.removePrefix(FsEntry.KEY_FILE)
        else -> android.net.Uri.decode(key.removePrefix(FsEntry.KEY_SAF)).substringAfterLast(':').ifEmpty { key }
    }
    val name = path.trimEnd('/').substringAfterLast('/')
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (folder) CodiconIcon(Codicon.FOLDER, tint = colors.sideBarFg, size = 15.dp) else FileIconView(LanguageId.iconFor(name), size = 15.dp)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(name, color = colors.sideBarFg, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(path, color = colors.descriptionFg, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

