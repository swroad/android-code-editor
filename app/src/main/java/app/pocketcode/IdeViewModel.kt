package app.pocketcode

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.pocketcode.editor.EditorDocument
import app.pocketcode.editor.EditorFactory
import app.pocketcode.editor.LanguageId
import app.pocketcode.editor.RunKind
import app.pocketcode.editor.TextMate
import app.pocketcode.files.FileOps
import app.pocketcode.files.FsEntry
import app.pocketcode.files.MediaIndex
import app.pocketcode.files.Samples
import app.pocketcode.files.StorageAccess
import app.pocketcode.files.TextCodec
import app.pocketcode.files.Workspace
import app.pocketcode.run.RunController
import app.pocketcode.run.RunRequest
import app.pocketcode.ui.theme.VsColors
import app.pocketcode.ui.theme.VsThemeId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Dialogs and prompts shown over the workbench. */
sealed class IdeDialog {
    data class NameInput(
        val title: String,
        val initial: String,
        val confirmLabel: String,
        /** Shown above the field, e.g. where a new file will be created. */
        val message: String? = null,
        val onConfirm: (String) -> Unit,
    ) : IdeDialog()

    data class Confirm(
        val title: String,
        val message: String,
        val confirmLabel: String,
        val destructive: Boolean = false,
        val onConfirm: () -> Unit,
    ) : IdeDialog()

    data class UnsavedChanges(val doc: EditorDocument, val then: () -> Unit) : IdeDialog()
    data object Settings : IdeDialog()
    data object GoToLine : IdeDialog()
    data object About : IdeDialog()

    /** Python packages, like VS Code's Extensions view: installed, suggested and PyPI search. */
    data object Packages : IdeDialog()

    /** Where the app's folder (examples and workspace) is stored; asked on first start. */
    data object BaseFolder : IdeDialog()

    /** VS Code's quick pick: files by name, or commands when the text starts with ">". */
    data class QuickPick(val initial: String = "") : IdeDialog()

    /** Pick a folder on shared storage (real paths) for Open Folder or Save As. */
    data class FolderChooser(val title: String, val start: File, val onChosen: (File) -> Unit) : IdeDialog()
}

/** A file or folder cut or copied in the explorer, waiting to be pasted into a folder. */
data class FileClip(val entry: FsEntry, val parent: FsEntry?, val cut: Boolean)

/** Things only the activity can do (system pickers, other activities). */
interface PlatformActions {
    fun pickFile()
    fun pickFolder()
    fun createDocument(suggestedName: String, onCreated: (Uri) -> Unit)
    fun requestStorageAccess()
    fun openHtmlPreview(doc: EditorDocument)
    fun shareText(text: String)
}

class IdeViewModel(app: Application) : AndroidViewModel(app) {
    private val context: Context get() = getApplication()
    val settings = (app as PocketApp).settings

    val snackbar = SnackbarHostState()
    val docs = mutableStateListOf<EditorDocument>()
    var activeIndex by mutableIntStateOf(-1)
        private set
    val activeDoc: EditorDocument? get() = docs.getOrNull(activeIndex)

    var dialog by mutableStateOf<IdeDialog?>(null)
    var colors by mutableStateOf(VsColors.load(app, VsThemeId.of(settings.themeId)))
        private set

    // Explorer
    var workspace by mutableStateOf<FsEntry?>(null)
        private set
    val expanded = mutableStateMapOf<String, Boolean>()
    val children = mutableStateMapOf<String, List<FsEntry>>()
    var explorerOpen by mutableStateOf(false)
    var hasStorageAccess by mutableStateOf(StorageAccess.hasAllFilesAccess(app))
        private set
    var fileClipboard by mutableStateOf<FileClip?>(null)
    /** The explorer's recent items show all entries instead of the newest few. */
    var recentExpanded by mutableStateOf(false)

    // Panel
    var panelOpen by mutableStateOf(false)
    var panelFraction by mutableStateOf(0.42f)
    var panelMaximized by mutableStateOf(false)
    /** True when the editor and the terminal take turns on screen (phones); set by the UI. */
    var switchLayout by mutableStateOf(false)

    // Find widget
    var findOpen by mutableStateOf(false)
    var findReplaceOpen by mutableStateOf(false)

    val runner = RunController(app, viewModelScope).apply {
        onShowPanel = { panelOpen = true }
    }

    var actions: PlatformActions? = null
    private val autoSaveJobs = HashMap<Long, Job>()
    private var restored = false

    /** True once grammars and the theme are loaded; editors are created only after that. */
    var editorReady by mutableStateOf(false)
        private set

    init {
        runner.applyColors(colors)
        viewModelScope.launch {
            val theme = VsThemeId.of(settings.themeId)
            try {
                withContext(Dispatchers.Default) { TextMate.loadTheme(app, theme.id, theme.dark, settings.grayComments) }
                TextMate.setTheme(theme.id, settings.grayComments)
            } catch (e: Exception) {
                android.util.Log.e("PocketCode", "TextMate setup failed", e)
            }
            editorReady = true
        }
    }

    // ------------------------------------------------------------------ startup / state

    fun onStart() {
        refreshStorageAccess()
        if (!restored) {
            restored = true
            restoreSession()
        } else {
            // Pick up files other apps changed while we were in the background.
            refreshExplorer()
        }
    }

    fun refreshStorageAccess() {
        val had = hasStorageAccess
        hasStorageAccess = StorageAccess.hasAllFilesAccess(context)
        if (hasStorageAccess && !had && restored && !settings.baseFolderChosen) {
            // Access was just granted: ask where the app's folder should go (files move there).
            baseFolderPromptDismissed = false
            dialog = IdeDialog.BaseFolder
        } else if (hasStorageAccess && !had && restored) {
            // Access was just granted: move the app-internal folder to the chosen folder.
            viewModelScope.launch {
                val prepared = prepareWorkspace()
                val ws = workspace
                if (ws == null || ws.localFile?.let { Workspace.isInternal(context, it) } == true) {
                    setWorkspace(FsEntry.Local(prepared.root))
                }
                message("작업 폴더가 ${displayLocation(FsEntry.Local(prepared.root))} 에 준비됐어요.")
            }
        }
    }

    /**
     * Creates Documents/PocketCode/{examples,workspace} (or the app-internal fallback), moves files
     * from older locations and points open tabs and stored keys at their new paths.
     */
    private suspend fun prepareWorkspace(): Workspace.Prepared {
        val oldRoot = settings.workspaceRoot
        val prepared = withContext(Dispatchers.IO) { Workspace.prepare(context, settings) }
        applyMoves(prepared, oldRoot)
        return prepared
    }

    /** Points stored keys, open tabs and the remembered folder at where [prepared] moved files. */
    private fun applyMoves(prepared: Workspace.Prepared, oldRoot: String) {
        if (prepared.moved.isNotEmpty()) {
            val internal = context.filesDir.absolutePath + "/"
            settings.remapKeys { key ->
                if (!key.startsWith(FsEntry.KEY_FILE)) return@remapKeys key
                val path = prepared.remap(key.removePrefix(FsEntry.KEY_FILE))
                // Keys still pointing into the app's private folder lead nowhere now.
                if (path.startsWith(internal) && !File(path).exists()) null else FsEntry.KEY_FILE + path
            }
            for (doc in docs) {
                val local = doc.entry?.localFile ?: continue
                val path = prepared.remap(local.absolutePath)
                if (path != local.absolutePath && File(path).exists()) doc.rename(FsEntry.Local(File(path)))
            }
            // An old app-internal root becomes the new root (with examples/ and workspace/), not just workspace/.
            val oldPath = oldRoot.removePrefix(FsEntry.KEY_FILE)
            if (oldRoot.startsWith(FsEntry.KEY_FILE) &&
                (oldPath == Workspace.legacyInternal(context).absolutePath || oldPath == Workspace.internalRoot(context).absolutePath)
            ) {
                settings.workspaceRoot = FsEntry.Local(prepared.root).key
            }
        }
    }

    /** Set when the user postpones choosing the folder (until access is granted or next start). */
    private var baseFolderPromptDismissed = false

    fun dismissBaseFolderPrompt() {
        baseFolderPromptDismissed = true
        dialog = null
    }

    /**
     * Uses `PocketCode` inside [picked] (or Documents/PocketCode for null) as the app's folder and
     * moves the current one there: examples, workspace and everything else in it. Open tabs,
     * recent items and the open folder follow.
     */
    fun chooseBaseFolder(picked: File?) {
        val newRoot = picked?.let { Workspace.rootIn(it) } ?: Workspace.sharedRoot()
        val oldRoot = Workspace.root(context)
        val oldKey = settings.workspaceRoot
        val oldBase = settings.baseFolder
        dialog = null
        settings.baseFolder = if (picked == null) "" else newRoot.absolutePath
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    flushDocsUnder(FsEntry.Local(oldRoot))
                    Workspace.relocate(context, settings, oldRoot, newRoot)
                }
            }
            result.onSuccess { prepared ->
                settings.baseFolderChosen = true
                applyMoves(prepared, oldKey)
                val ws = workspace?.localFile
                if (ws == null || FileOps.isSameOrInside(ws, oldRoot) || Workspace.isInternal(context, ws)) {
                    setWorkspace(FsEntry.Local(prepared.root))
                } else {
                    refreshExplorer()
                }
                val movedNote = if (oldRoot.absolutePath != newRoot.absolutePath && prepared.moved.isNotEmpty()) " (기존 파일도 옮겼어요)" else ""
                message("파일 저장 위치: ${displayLocation(FsEntry.Local(prepared.root))}$movedNote")
            }.onFailure { e ->
                settings.baseFolder = oldBase
                message("이 위치로 옮길 수 없어요: ${e.message}")
            }
        }
    }

    /** Where the app's folder is now, for display ("Documents/PocketCode"). */
    fun baseFolderLocation(): String = displayLocation(FsEntry.Local(Workspace.root(context)))

    /** Opens the folder chooser for a new location of the app's folder. */
    fun pickBaseFolder() {
        val start = Workspace.root(context).parentFile ?: StorageAccess.externalRoot()
        dialog = IdeDialog.FolderChooser("PocketCode 폴더를 둘 위치", start) { picked -> chooseBaseFolder(picked) }
    }

    /** [keys] as they are after [prepared] moved files. */
    private fun remapKeys(keys: List<String>, prepared: Workspace.Prepared): List<String> = keys.map { key ->
        if (key.startsWith(FsEntry.KEY_FILE)) FsEntry.KEY_FILE + prepared.remap(key.removePrefix(FsEntry.KEY_FILE)) else key
    }.distinct()

    private fun restoreSession() {
        // Read the saved tabs before anything can overwrite them.
        val savedTabs = settings.openTabs
        val wantedActive = settings.activeTab
        viewModelScope.launch {
            val prepared = prepareWorkspace()
            val tabs = remapKeys(savedTabs, prepared)
            val rootKey = settings.workspaceRoot
            val root = if (rootKey.isNotEmpty()) withContext(Dispatchers.IO) { FileOps.fromKey(context, rootKey) } else null
            if (root != null && root.isDirectory) {
                setWorkspace(root, remember = false)
            } else {
                setWorkspace(FsEntry.Local(prepared.root))
            }
            for (key in tabs) {
                val entry = withContext(Dispatchers.IO) { FileOps.fromKey(context, key) } ?: continue
                if (docs.any { it.key == entry.key }) continue
                loadDocument(entry).getOrNull()?.let { doc -> if (docs.none { it.key == doc.key }) docs += doc }
            }
            // Keep a tab the user picked while the session was being restored.
            if (docs.isNotEmpty() && (!userSelected || activeIndex !in docs.indices)) {
                activeIndex = if (userSelected) 0 else wantedActive.coerceIn(0, docs.lastIndex)
            }
            persistTabs()
            // First start (or the first start after this was added): ask where files should go.
            if (!settings.baseFolderChosen && !baseFolderPromptDismissed && dialog == null) dialog = IdeDialog.BaseFolder
        }
    }

    private fun persistTabs() {
        settings.openTabs = docs.mapNotNull { it.key }
        settings.activeTab = activeIndex.coerceAtLeast(0)
    }

    // ------------------------------------------------------------------ theme & settings

    fun setGrayComments(gray: Boolean) {
        settings.grayComments = gray
        setTheme(VsThemeId.of(settings.themeId))
    }

    fun setTheme(theme: VsThemeId) {
        settings.themeId = theme.id
        colors = VsColors.load(context, theme)
        runner.applyColors(colors)
        val gray = settings.grayComments
        viewModelScope.launch {
            try {
                withContext(Dispatchers.Default) { TextMate.loadTheme(context, theme.id, theme.dark, gray) }
                if (settings.themeId == theme.id && settings.grayComments == gray) TextMate.setTheme(theme.id, gray)
            } catch (e: Exception) {
                android.util.Log.e("PocketCode", "theme change failed", e)
            }
        }
    }

    fun applyEditorSettings() {
        for (doc in docs) doc.editor?.let { EditorFactory.applySettings(context, it, doc, settings) }
    }

    // ------------------------------------------------------------------ explorer

    fun setWorkspace(entry: FsEntry, remember: Boolean = true) {
        workspace = entry
        expanded.clear()
        children.clear()
        expanded[entry.key] = true
        loadChildren(entry)
        // The app's own folder opens with examples/ and workspace/ unfolded.
        val local = entry.localFile
        if (local != null && local.absolutePath == Workspace.root(context).absolutePath) {
            for (sub in listOf(Workspace.userDir(local), Workspace.examples(local))) {
                if (!sub.isDirectory) continue
                val child = FsEntry.Local(sub)
                expanded[child.key] = true
                loadChildren(child)
            }
        }
        if (remember) {
            settings.workspaceRoot = entry.key
            settings.pushRecentFolder(entry.key)
        }
    }

    fun openDefaultWorkspace() {
        viewModelScope.launch { setWorkspace(FsEntry.Local(prepareWorkspace().root)) }
    }

    /** Copies the examples that are missing from the examples folder again. */
    fun reinstallExamples() {
        fileOp("예제를 설치할 수 없어요") {
            val root = Workspace.root(context)
            val dir = Workspace.examples(root)
            val copied = Samples.install(context, dir)
            MediaIndex.update(context, dir)
            withContext(Dispatchers.Main) {
                if (workspace?.localFile?.absolutePath == root.absolutePath) refreshExplorer() else setWorkspace(FsEntry.Local(root))
                message(if (copied) "예제를 다시 설치했어요: ${displayLocation(FsEntry.Local(dir))}" else "예제가 모두 그대로 있어요.")
            }
        }
    }

    /** "Documents/PocketCode/workspace" for shared storage, the full path otherwise. */
    fun displayLocation(entry: FsEntry): String {
        val local = entry.localFile ?: return entry.displayPath
        val external = StorageAccess.externalRoot().absolutePath
        return when {
            Workspace.isInternal(context, local) -> "앱 내부 폴더/" + local.absolutePath.removePrefix(context.filesDir.absolutePath + "/")
            local.absolutePath.startsWith("$external/") -> local.absolutePath.removePrefix("$external/")
            else -> local.absolutePath
        }
    }

    fun closeWorkspace() {
        workspace = null
        settings.workspaceRoot = ""
        children.clear()
        expanded.clear()
    }

    fun toggleFolder(entry: FsEntry) {
        val open = !(expanded[entry.key] ?: false)
        expanded[entry.key] = open
        if (open) loadChildren(entry)
    }

    fun loadChildren(entry: FsEntry) {
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) {
                try {
                    FileOps.list(context, entry)
                } catch (e: Exception) {
                    null
                }
            }
            if (list == null) {
                message("폴더를 읽을 수 없어요: ${entry.name}")
            } else {
                children[entry.key] = list
            }
        }
    }

    fun refreshExplorer() {
        val root = workspace ?: return
        val open = expanded.filterValues { it }.keys
        loadChildren(root)
        for (key in open) {
            findLoaded(key)?.let { loadChildren(it) }
        }
    }

    fun collapseAll() {
        val root = workspace ?: return
        expanded.clear()
        expanded[root.key] = true
    }

    private fun findLoaded(key: String): FsEntry? {
        if (workspace?.key == key) return workspace
        for (list in children.values) list.firstOrNull { it.key == key }?.let { return it }
        return null
    }

    private fun parentDirOf(entry: FsEntry): FsEntry? {
        for ((parentKey, list) in children) {
            if (list.any { it.key == entry.key }) return findLoaded(parentKey)
        }
        return null
    }

    /** Where "new file" puts a file when no folder was picked. */
    private fun defaultNewFileDir(): FsEntry {
        val root = workspace
        val rootFile = root?.localFile
        if (rootFile != null && rootFile.absolutePath == Workspace.root(context).absolutePath) {
            return FsEntry.Local(Workspace.userDir(rootFile).apply { mkdirs() })
        }
        if (root != null) {
            // Next to the file being edited, as long as it is inside the open folder.
            val docDir = activeDoc?.entry?.localFile?.parentFile
            if (rootFile != null && docDir != null && FileOps.isSameOrInside(docDir, rootFile)) return FsEntry.Local(docDir)
            return root
        }
        return FsEntry.Local(Workspace.userDir(Workspace.root(context)).apply { mkdirs() })
    }

    fun newFileIn(dir: FsEntry?) {
        val target = dir ?: defaultNewFileDir()
        dialog = IdeDialog.NameInput("새 파일", "", "만들기", message = "위치: ${displayLocation(target)}") { name ->
            fileOp("파일을 만들 수 없어요") {
                val created = FileOps.createFile(context, target, name)
                MediaIndex.update(context, created)
                withContext(Dispatchers.Main) {
                    if (workspace == null) setWorkspace(FsEntry.Local(Workspace.root(context)))
                    expandTo(target)
                    openEntry(created)
                }
            }
        }
    }

    /** Unfolds [dir] (and, for real paths, its parents up to the open folder) and reloads it. */
    private fun expandTo(dir: FsEntry) {
        val rootFile = workspace?.localFile
        val local = dir.localFile
        if (rootFile != null && local != null && FileOps.isSameOrInside(local, rootFile)) {
            var f: File? = local
            while (f != null && FileOps.isSameOrInside(f, rootFile)) {
                val e = FsEntry.Local(f)
                expanded[e.key] = true
                if (children[e.key] == null || f == local) loadChildren(e)
                f = f.parentFile
            }
        } else {
            expanded[dir.key] = true
            loadChildren(dir)
        }
    }

    fun newFolderIn(dir: FsEntry?) {
        val target = dir ?: workspace ?: return
        dialog = IdeDialog.NameInput("새 폴더", "", "만들기", message = "위치: ${displayLocation(target)}") { name ->
            fileOp("폴더를 만들 수 없어요") {
                val created = FileOps.createDirectory(context, target, name)
                MediaIndex.update(context, created)
                withContext(Dispatchers.Main) { expandTo(target) }
            }
        }
    }

    fun rename(entry: FsEntry) {
        dialog = IdeDialog.NameInput("이름 바꾸기", entry.name, "바꾸기") { name ->
            if (name == entry.name) return@NameInput
            fileOp("이름을 바꿀 수 없어요") {
                flushDocsUnder(entry)
                val renamed = FileOps.rename(context, entry, name)
                MediaIndex.update(context, entry.localFile, renamed.localFile)
                withContext(Dispatchers.Main) {
                    followMove(entry, renamed)
                    parentDirOf(entry)?.let { loadChildren(it) } ?: refreshExplorer()
                }
            }
        }
    }

    fun delete(entry: FsEntry) {
        val what = if (entry.isDirectory) "폴더 '${entry.name}'와(과) 그 안의 모든 파일" else "'${entry.name}'"
        dialog = IdeDialog.Confirm("삭제", "$what 을(를) 삭제할까요? 되돌릴 수 없어요.", "삭제", destructive = true) {
            fileOp("삭제할 수 없어요") {
                val parent = parentDirOf(entry)
                FileOps.delete(context, entry)
                MediaIndex.update(context, entry)
                withContext(Dispatchers.Main) {
                    if (fileClipboard?.entry?.let { it.key == entry.key || it.key.startsWith(entry.key + "/") } == true) fileClipboard = null
                    docs.filter { it.key == entry.key || (it.key?.startsWith(entry.key + "/") == true) }
                        .forEach { closeDocNow(it) }
                    parent?.let { loadChildren(it) } ?: refreshExplorer()
                }
            }
        }
    }

    // ---- cut / copy / paste / move

    fun cut(entry: FsEntry) {
        fileClipboard = FileClip(entry, parentDirOf(entry), cut = true)
        message("'${entry.name}'을(를) 잘라냈어요. 옮길 폴더를 길게 눌러 '붙여넣기'를 고르세요.")
    }

    fun copy(entry: FsEntry) {
        fileClipboard = FileClip(entry, parentDirOf(entry), cut = false)
        message("'${entry.name}'을(를) 복사했어요. 붙여넣을 폴더를 길게 눌러 '붙여넣기'를 고르세요.")
    }

    /** Pastes the cut or copied entry into [target] (a folder, or the folder a file is in). */
    fun paste(target: FsEntry) {
        val clip = fileClipboard ?: return
        val dir = if (target.isDirectory) target else parentDirOf(target) ?: workspace ?: return
        if (clip.cut) {
            moveEntry(clip.entry, clip.parent, dir)
        } else {
            fileOp("붙여넣을 수 없어요") {
                val name = FileOps.copyName(context, dir, clip.entry.name)
                val copied = FileOps.copy(context, clip.entry, dir, name)
                MediaIndex.update(context, copied)
                withContext(Dispatchers.Main) {
                    expandTo(dir)
                    message("'${copied.name}'(으)로 붙여넣었어요.")
                }
            }
        }
    }

    /** Asks for a folder and moves [entry] there. */
    fun moveTo(entry: FsEntry) {
        val local = entry.localFile
        if (local == null) {
            // Folders reached through the system picker cannot be browsed with the folder chooser.
            cut(entry)
            return
        }
        val start = local.parentFile ?: local
        dialog = IdeDialog.FolderChooser("'${entry.name}'을(를) 옮길 폴더", start) { folder ->
            moveEntry(entry, parentDirOf(entry) ?: local.parentFile?.let { FsEntry.Local(it) }, FsEntry.Local(folder))
        }
    }

    fun moveEntry(entry: FsEntry, sourceParent: FsEntry?, target: FsEntry) {
        fileOp("옮길 수 없어요") {
            flushDocsUnder(entry)
            val moved = FileOps.move(context, entry, sourceParent, target)
            if (moved == entry) {
                message("'${entry.name}'은(는) 이미 그 폴더에 있어요.")
                return@fileOp
            }
            MediaIndex.update(context, entry.localFile, moved.localFile)
            withContext(Dispatchers.Main) {
                if (fileClipboard?.entry == entry) fileClipboard = null
                followMove(entry, moved)
                sourceParent?.let { loadChildren(it) }
                expandTo(target)
                message("'${entry.name}'을(를) ${displayLocation(target)}(으)로 옮겼어요.")
            }
        }
    }

    /** Saves unsaved edits of files at or under [entry] right away, before it is moved or renamed. */
    private suspend fun flushDocsUnder(entry: FsEntry) {
        fun under(d: EditorDocument) = d.key?.let { it == entry.key || it.startsWith(entry.key + "/") } == true
        // Let a save that is already writing finish first, so it cannot recreate the old file afterwards.
        var tries = 0
        while (tries++ < 40 && withContext(Dispatchers.Main) { docs.any { under(it) && it.saving } }) delay(50)
        val affected = withContext(Dispatchers.Main) {
            docs.filter { d -> under(d) && d.dirty && !d.readOnly }
                .onEach { autoSaveJobs.remove(it.id)?.cancel() }
                .map { it to it.text() }
        }
        for ((doc, text) in affected) {
            val e = doc.entry ?: continue
            FileOps.writeBytes(context, e, TextCodec.encode(text, doc.charset, doc.bom, doc.crlf))
            withContext(Dispatchers.Main) { doc.dirty = false }
        }
    }

    /** Points open tabs and the recent lists at [to] after [from] was moved or renamed. */
    private fun followMove(from: FsEntry, to: FsEntry) {
        val fromFile = from.localFile
        val toFile = to.localFile
        for (doc in docs) {
            val e = doc.entry ?: continue
            val newEntry = when {
                e.key == from.key -> to
                fromFile != null && toFile != null && e.localFile?.let { FileOps.isSameOrInside(it, fromFile) } == true ->
                    FsEntry.Local(File(toFile, e.localFile!!.absolutePath.removePrefix(fromFile.absolutePath + "/")))
                else -> null
            } ?: continue
            doc.rename(newEntry)
            doc.editor?.let { EditorFactory.applySettings(context, it, doc, settings) }
        }
        settings.remapKeys { key ->
            when {
                key == from.key -> to.key
                fromFile != null && toFile != null && key.startsWith(from.key + "/") -> to.key + key.removePrefix(from.key)
                else -> key
            }
        }
        if (workspace?.key == from.key) workspace = to
        persistTabs()
    }

    private fun fileOp(errorPrefix: String, block: suspend () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                block()
            } catch (e: Exception) {
                message("$errorPrefix: ${e.message}")
            }
        }
    }

    // ------------------------------------------------------------------ documents

    /** Set once the user picks or opens a tab, so restoring the last session does not override it. */
    private var userSelected = false

    private suspend fun loadDocument(entry: FsEntry): Result<EditorDocument> = withContext(Dispatchers.IO) {
        runCatching {
            val decoded = TextCodec.decode(FileOps.readBytes(context, entry))
            val writable = FileOps.canWrite(context, entry)
            EditorDocument(entry, entry.name, decoded.text, decoded.charset, decoded.bom, decoded.crlf, readOnly = !writable)
        }
    }

    fun openEntry(entry: FsEntry, activate: Boolean = true) {
        if (entry.isDirectory) {
            setWorkspace(entry)
            return
        }
        docs.indexOfFirst { it.key == entry.key }.takeIf { it >= 0 }?.let {
            if (activate) select(it)
            if (runWhenOpened == entry.key) {
                runWhenOpened = null
                runActive()
            }
            return
        }
        viewModelScope.launch {
            loadDocument(entry).onSuccess { doc ->
                val existing = docs.indexOfFirst { it.key == entry.key }
                if (existing >= 0) {
                    if (activate) select(existing)
                } else {
                    docs += doc
                    if (activate || activeIndex < 0) select(docs.lastIndex)
                    settings.pushRecentFile(entry.key)
                    persistTabs()
                    if (doc.readOnly) message("'${entry.name}'은(는) 읽기 전용으로 열렸어요.")
                }
                if (runWhenOpened == entry.key) {
                    runWhenOpened = null
                    runActive()
                }
            }.onFailure { e ->
                message("'${entry.name}'을(를) 열 수 없어요: ${e.message}")
            }
        }
    }

    /** A document chosen with the system file picker or shared from another app. */
    fun openUri(uri: Uri, persistable: Boolean) {
        val local = StorageAccess.localFileFor(context, uri)
        if (local != null && local.isFile) {
            openEntry(FsEntry.Local(local))
            return
        }
        if (persistable) FileOps.takePersistablePermission(context, uri, write = true)
        openEntry(FileOps.singleDocument(context, uri))
    }

    fun openTree(uri: Uri) {
        val local = StorageAccess.localFileFor(context, uri)
        if (local != null && local.isDirectory) {
            setWorkspace(FsEntry.Local(local))
        } else {
            FileOps.takePersistablePermission(context, uri, write = true)
            setWorkspace(FileOps.treeRoot(context, uri))
        }
        explorerOpen = true
    }

    fun openRecent(key: String) {
        viewModelScope.launch {
            val entry = withContext(Dispatchers.IO) { FileOps.fromKey(context, key) }
            if (entry == null) {
                message("더 이상 열 수 없는 항목이에요.")
                settings.recentFiles = settings.recentFiles - key
                settings.recentFolders = settings.recentFolders - key
            } else {
                openEntry(entry)
            }
        }
    }

    private var runWhenOpened: String? = null

    /** Opens [entry] (if needed) and runs it once it is loaded. */
    fun runAfterOpen(entry: FsEntry) {
        val index = docs.indexOfFirst { it.key == entry.key }
        if (index >= 0) {
            select(index)
            runActive()
        } else {
            runWhenOpened = entry.key
            openEntry(entry)
        }
    }

    private var untitledCounter = 0

    fun newUntitled() {
        untitledCounter++
        val doc = EditorDocument(null, "Untitled-$untitledCounter", "")
        docs += doc
        select(docs.lastIndex)
    }

    fun select(index: Int) {
        if (index !in docs.indices) return
        userSelected = true
        activeIndex = index
        findOpen = false
        // Picking a file in the switched layout means the user wants to see the editor.
        if (switchLayout) panelOpen = false
        persistTabs()
    }

    fun requestClose(doc: EditorDocument) {
        if (doc.dirty) {
            dialog = IdeDialog.UnsavedChanges(doc) { closeDocNow(doc) }
        } else {
            closeDocNow(doc)
        }
    }

    fun closeDocNow(doc: EditorDocument) {
        val index = docs.indexOf(doc)
        if (index < 0) return
        autoSaveJobs.remove(doc.id)?.cancel()
        doc.editor?.release()
        doc.editor = null
        docs.removeAt(index)
        activeIndex = when {
            docs.isEmpty() -> -1
            index < activeIndex -> activeIndex - 1
            index == activeIndex -> index.coerceAtMost(docs.lastIndex)
            else -> activeIndex
        }
        persistTabs()
    }

    fun closeOthers(doc: EditorDocument) {
        docs.filter { it !== doc && !it.dirty }.forEach { closeDocNow(it) }
    }

    fun closeAll() {
        docs.filter { !it.dirty }.forEach { closeDocNow(it) }
        if (docs.isNotEmpty()) message("저장하지 않은 탭은 남겨 두었어요.")
    }

    /** Called by the editor on every edit. */
    fun onEdited(doc: EditorDocument) {
        if (!doc.dirty) doc.dirty = true
        if (settings.autoSave && !doc.isUntitled && !doc.readOnly) {
            autoSaveJobs.remove(doc.id)?.cancel()
            autoSaveJobs[doc.id] = viewModelScope.launch {
                delay(AUTO_SAVE_DELAY_MS)
                save(doc, quiet = true)
            }
        }
    }

    fun save(doc: EditorDocument? = activeDoc, quiet: Boolean = false, then: (() -> Unit)? = null) {
        doc ?: return
        val entry = doc.entry
        if (entry == null) {
            saveAs(doc, then)
            return
        }
        if (doc.readOnly) {
            message("읽기 전용 파일이에요. '다른 이름으로 저장'을 사용하세요.")
            return
        }
        autoSaveJobs.remove(doc.id)?.cancel()
        val text = doc.text()
        val version = doc.content.documentVersion
        doc.saving = true
        viewModelScope.launch {
            val error = withContext(Dispatchers.IO) {
                try {
                    val isNew = entry.localFile?.exists() == false
                    FileOps.writeBytes(context, entry, TextCodec.encode(text, doc.charset, doc.bom, doc.crlf))
                    if (isNew) MediaIndex.update(context, entry)
                    null
                } catch (e: Exception) {
                    e
                }
            }
            doc.saving = false
            if (error != null) {
                message("저장하지 못했어요: ${error.message}")
            } else {
                if (doc.content.documentVersion == version) doc.dirty = false
                if (!quiet) message("저장했어요: ${doc.name}")
                then?.invoke()
            }
        }
    }

    fun saveAll() {
        docs.filter { it.dirty && !it.isUntitled && !it.readOnly }.forEach { save(it, quiet = true) }
        message("모두 저장했어요.")
    }

    fun saveAs(doc: EditorDocument? = activeDoc, then: (() -> Unit)? = null) {
        doc ?: return
        val suggested = if (doc.isUntitled) doc.name + ".txt" else doc.name
        val ws = workspace
        if (hasStorageAccess || ws is FsEntry.Local) {
            val start = (doc.entry?.localFile?.parentFile) ?: ws?.localFile ?: Workspace.userDir(Workspace.root(context))
            dialog = IdeDialog.FolderChooser("저장할 폴더 선택", start) { folder ->
                dialog = IdeDialog.NameInput("파일 이름", suggested, "저장") { name ->
                    val target = FsEntry.Local(File(folder, name))
                    val exists = target.file.exists()
                    val doSave = {
                        doc.rename(target)
                        doc.readOnly = false
                        doc.editor?.let { EditorFactory.applySettings(context, it, doc, settings) }
                        save(doc, then = then)
                        settings.pushRecentFile(target.key)
                        persistTabs()
                        refreshExplorer()
                    }
                    if (exists) {
                        dialog = IdeDialog.Confirm("덮어쓰기", "'$name'이(가) 이미 있어요. 덮어쓸까요?", "덮어쓰기", true) { doSave() }
                    } else {
                        doSave()
                    }
                }
            }
        } else {
            actions?.createDocument(suggested) { uri ->
                FileOps.takePersistablePermission(context, uri, write = true)
                doc.rename(FileOps.singleDocument(context, uri))
                doc.readOnly = false
                doc.editor?.let { EditorFactory.applySettings(context, it, doc, settings) }
                save(doc, then = then)
                persistTabs()
            }
        }
    }

    /** Saves dirty files when the app goes to the background (if auto save is on). */
    fun onStop() {
        if (settings.autoSave) docs.filter { it.dirty && !it.isUntitled && !it.readOnly }.forEach { save(it, quiet = true) }
        persistTabs()
    }

    // ------------------------------------------------------------------ run

    fun runActive() {
        val doc = activeDoc ?: return message("실행할 파일을 먼저 여세요.")
        when (doc.language.run) {
            RunKind.None -> {
                message("${doc.language.displayName} 파일은 실행할 수 없어요. C, Java, Kotlin, Python, JavaScript를 실행할 수 있어요.")
                return
            }
            RunKind.HtmlPreview -> {
                if (doc.dirty && !doc.isUntitled && !doc.readOnly) {
                    save(doc, quiet = true) { actions?.openHtmlPreview(doc) }
                } else {
                    actions?.openHtmlPreview(doc)
                }
                return
            }
            else -> {}
        }
        if (doc.isUntitled) {
            saveAs(doc) { runActive() }
            return
        }
        if (doc.language.run == RunKind.Kotlin && doc.name.endsWith(".kts")) {
            message("Kotlin 스크립트(.kts)는 아직 실행할 수 없어요. .kt 파일에 fun main()을 써 주세요.")
            return
        }
        val start = {
            viewModelScope.launch {
                val request = withContext(Dispatchers.IO) { runRequestFor(doc) }
                if (request == null) {
                    message("파일을 준비하지 못했어요.")
                } else {
                    runner.run(request)
                }
            }
        }
        if (doc.dirty && !doc.readOnly) save(doc, quiet = true) { start() } else start()
    }

    /** Programs run in place for real files; SAF documents are copied to a scratch folder first. */
    private fun runRequestFor(doc: EditorDocument): RunRequest? {
        val local = doc.entry?.localFile
        if (local != null) {
            return RunRequest(doc.language.run, local, local.parentFile ?: context.filesDir, doc.name)
        }
        return try {
            val dir = File(context.cacheDir, "run/${doc.id}").apply { deleteRecursively(); mkdirs() }
            val copy = File(dir, doc.name)
            copy.writeText(doc.text())
            RunRequest(doc.language.run, copy, dir, doc.name)
        } catch (e: Exception) {
            null
        }
    }

    // ------------------------------------------------------------------ Python packages

    val installedPackages = mutableStateListOf<app.pocketcode.packages.InstalledPackage>()
    /** Normalized package name to what pip is doing with it ("설치 중", "제거 중"). */
    val packageBusy = mutableStateMapOf<String, String>()

    fun refreshPackages() {
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { app.pocketcode.packages.PyPackages.installed(context) }
            installedPackages.clear()
            installedPackages.addAll(list)
        }
    }

    fun isInstalled(name: String): Boolean {
        val n = app.pocketcode.packages.PyPackages.normalize(name)
        return installedPackages.any { app.pocketcode.packages.PyPackages.normalize(it.name) == n }
    }

    /** pip install (or with [upgrade], install --upgrade); the output goes to a terminal tab. */
    fun installPackage(name: String, upgrade: Boolean = false) {
        pipTask(name, if (upgrade) "업데이트 중" else "설치 중", listOfNotNull("install", if (upgrade) "--upgrade" else null, name)) { ok ->
            if (ok) "'$name'을(를) ${if (upgrade) "업데이트" else "설치"}했어요." else "'$name' 설치에 실패했어요. 터미널에서 내용을 확인하세요."
        }
    }

    fun uninstallPackage(name: String) {
        pipTask(name, "제거 중", listOf("uninstall", "-y", name)) { ok ->
            if (ok) "'$name'을(를) 제거했어요." else "'$name'을(를) 제거하지 못했어요. 터미널에서 내용을 확인하세요."
        }
    }

    private fun pipTask(name: String, label: String, args: List<String>, result: (Boolean) -> String) {
        val key = app.pocketcode.packages.PyPackages.normalize(name)
        if (packageBusy.containsKey(key)) return
        packageBusy[key] = label
        runner.runPip("pip ${args.first()} $name", args, show = false) { code ->
            packageBusy.remove(key)
            refreshPackages()
            message(result(code == 0))
        }
    }

    /** Closes the package view and shows the terminal with pip's output. */
    fun showPipOutput() {
        dialog = null
        panelOpen = true
    }

    // ------------------------------------------------------------------ misc

    fun setLanguage(doc: EditorDocument, language: LanguageId) {
        doc.language = language
        doc.editor?.let { EditorFactory.applySettings(context, it, doc, settings) }
    }

    fun message(text: String) {
        viewModelScope.launch(Dispatchers.Main) {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(text)
        }
    }

    override fun onCleared() {
        for (doc in docs) doc.editor?.release()
        for (tab in runner.tabs) tab.session.finishIfRunning()
        super.onCleared()
    }

    companion object {
        const val AUTO_SAVE_DELAY_MS = 1000L
    }
}
