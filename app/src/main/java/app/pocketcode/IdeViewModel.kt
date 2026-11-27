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
import app.pocketcode.files.Samples
import app.pocketcode.files.StorageAccess
import app.pocketcode.files.TextCodec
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

    /** VS Code's quick pick: files by name, or commands when the text starts with ">". */
    data class QuickPick(val initial: String = "") : IdeDialog()

    /** Pick a folder on shared storage (real paths) for Open Folder or Save As. */
    data class FolderChooser(val title: String, val start: File, val onChosen: (File) -> Unit) : IdeDialog()
}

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

    // Panel
    var panelOpen by mutableStateOf(false)
    var panelFraction by mutableStateOf(0.42f)
    var panelMaximized by mutableStateOf(false)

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
                withContext(Dispatchers.Default) { TextMate.loadTheme(app, theme.id, theme.dark) }
                TextMate.setTheme(theme.id)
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
        }
    }

    fun refreshStorageAccess() {
        val had = hasStorageAccess
        hasStorageAccess = StorageAccess.hasAllFilesAccess(context)
        if (hasStorageAccess && !had) {
            val ws = StorageAccess.defaultWorkspace(context)
            viewModelScope.launch(Dispatchers.IO) { ws.mkdirs() }
            if (workspace == null || workspace?.localFile?.startsWith(context.filesDir) == true) {
                installSamplesAndOpen(ws)
            }
        }
    }

    private fun restoreSession() {
        // Read the saved tabs before anything can overwrite them.
        val tabs = settings.openTabs
        val wantedActive = settings.activeTab
        viewModelScope.launch {
            val rootKey = settings.workspaceRoot
            val root = if (rootKey.isNotEmpty()) withContext(Dispatchers.IO) { FileOps.fromKey(context, rootKey) } else null
            if (root != null && root.isDirectory) {
                setWorkspace(root, remember = false)
            } else {
                installSamplesAndOpen(StorageAccess.defaultWorkspace(context))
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
        }
    }

    private fun installSamplesAndOpen(dir: File) {
        viewModelScope.launch {
            val first = !settings.samplesCreated
            withContext(Dispatchers.IO) {
                dir.mkdirs()
                if (first || dir.list().isNullOrEmpty()) Samples.install(context, dir)
            }
            settings.samplesCreated = true
            setWorkspace(FsEntry.Local(dir))
        }
    }

    private fun persistTabs() {
        settings.openTabs = docs.mapNotNull { it.key }
        settings.activeTab = activeIndex.coerceAtLeast(0)
    }

    // ------------------------------------------------------------------ theme & settings

    fun setTheme(theme: VsThemeId) {
        settings.themeId = theme.id
        colors = VsColors.load(context, theme)
        runner.applyColors(colors)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.Default) { TextMate.loadTheme(context, theme.id, theme.dark) }
                if (settings.themeId == theme.id) TextMate.setTheme(theme.id)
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
        if (remember) {
            settings.workspaceRoot = entry.key
            settings.pushRecentFolder(entry.key)
        }
    }

    fun openDefaultWorkspace() {
        setWorkspace(FsEntry.Local(StorageAccess.defaultWorkspace(context).apply { mkdirs() }))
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

    fun newFileIn(dir: FsEntry?) {
        val target = dir ?: workspace ?: return newUntitled()
        dialog = IdeDialog.NameInput("새 파일", "", "만들기") { name ->
            fileOp("파일을 만들 수 없어요") {
                val created = FileOps.createFile(context, target, name)
                withContext(Dispatchers.Main) {
                    expanded[target.key] = true
                    loadChildren(target)
                    openEntry(created)
                }
            }
        }
    }

    fun newFolderIn(dir: FsEntry?) {
        val target = dir ?: workspace ?: return
        dialog = IdeDialog.NameInput("새 폴더", "", "만들기") { name ->
            fileOp("폴더를 만들 수 없어요") {
                FileOps.createDirectory(context, target, name)
                withContext(Dispatchers.Main) {
                    expanded[target.key] = true
                    loadChildren(target)
                }
            }
        }
    }

    fun rename(entry: FsEntry) {
        dialog = IdeDialog.NameInput("이름 바꾸기", entry.name, "바꾸기") { name ->
            if (name == entry.name) return@NameInput
            fileOp("이름을 바꿀 수 없어요") {
                val renamed = FileOps.rename(context, entry, name)
                withContext(Dispatchers.Main) {
                    docs.firstOrNull { it.key == entry.key }?.let { doc ->
                        doc.rename(renamed)
                        doc.editor?.let { EditorFactory.applySettings(context, it, doc, settings) }
                    }
                    parentDirOf(entry)?.let { loadChildren(it) } ?: refreshExplorer()
                    persistTabs()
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
                withContext(Dispatchers.Main) {
                    docs.filter { it.key == entry.key || (it.key?.startsWith(entry.key + "/") == true) }
                        .forEach { closeDocNow(it) }
                    parent?.let { loadChildren(it) } ?: refreshExplorer()
                }
            }
        }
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
                    FileOps.writeBytes(context, entry, TextCodec.encode(text, doc.charset, doc.bom, doc.crlf))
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
            val start = (doc.entry?.localFile?.parentFile) ?: ws?.localFile ?: StorageAccess.defaultWorkspace(context)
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
                message("${doc.language.displayName} 파일은 실행할 수 없어요. C, Java, Python, JavaScript를 실행할 수 있어요.")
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
