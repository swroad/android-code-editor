package app.pocketcode

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import app.pocketcode.editor.EditorDocument
import app.pocketcode.files.StorageAccess
import app.pocketcode.preview.HtmlPreviewActivity
import app.pocketcode.ui.IdeScreen

class MainActivity : ComponentActivity(), PlatformActions {

    private val vm: IdeViewModel by viewModels()

    private val openDocument = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.openUri(it, persistable = true) }
    }

    private val openTree = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { vm.openTree(it) }
    }

    private var onDocumentCreated: ((Uri) -> Unit)? = null
    private val createDocument = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val callback = onDocumentCreated
        onDocumentCreated = null
        if (uri != null) callback?.invoke(uri)
    }

    private val legacyStoragePermission =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.refreshStorageAccess() }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        vm.actions = this
        setContent {
            LaunchedEffect(Unit) {
                snapshotFlow { vm.settings.keepScreenOn }.collect { on ->
                    if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
            IdeScreen(vm)
        }
        if (savedInstanceState == null) handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        vm.onStart()
    }

    override fun onResume() {
        super.onResume()
        vm.refreshStorageAccess()
    }

    override fun onStop() {
        vm.onStop()
        super.onStop()
    }

    override fun onDestroy() {
        if (vm.actions === this) vm.actions = null
        super.onDestroy()
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        if (intent.action != Intent.ACTION_VIEW && intent.action != Intent.ACTION_EDIT) return
        val uri = intent.data ?: return
        val persistable = intent.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION != 0
        vm.openUri(uri, persistable)
    }

    // ---------------------------------------------------------------- PlatformActions

    override fun pickFile() {
        openDocument.launch(arrayOf("*/*"))
    }

    override fun pickFolder() {
        if (StorageAccess.hasAllFilesAccess(this)) {
            val start = vm.workspace?.localFile ?: StorageAccess.externalRoot()
            vm.dialog = IdeDialog.FolderChooser("폴더 열기", start) { dir ->
                vm.setWorkspace(app.pocketcode.files.FsEntry.Local(dir))
                vm.explorerOpen = true
            }
        } else {
            openTree.launch(null)
        }
    }

    override fun createDocument(suggestedName: String, onCreated: (Uri) -> Unit) {
        onDocumentCreated = onCreated
        createDocument.launch(suggestedName)
    }

    override fun requestStorageAccess() {
        if (StorageAccess.usesSettingsScreen) {
            try {
                startActivity(StorageAccess.allFilesAccessIntent(this))
            } catch (e: Exception) {
                startActivity(StorageAccess.allFilesAccessFallbackIntent())
            }
        } else {
            legacyStoragePermission.launch(StorageAccess.legacyPermissions)
        }
    }

    override fun openHtmlPreview(doc: EditorDocument) {
        startActivity(HtmlPreviewActivity.intent(this, doc))
    }

    override fun shareText(text: String) {
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
    }

    // ---------------------------------------------------------------- keyboard shortcuts

    /** A touch anywhere but on the code closes the completion list (it is a separate window). */
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
            val editor = vm.activeDoc?.editor as? app.pocketcode.editor.PocketCodeEditor
            (editor?.getComponent(io.github.rosemoe.sora.widget.component.EditorAutoCompletion::class.java) as? app.pocketcode.editor.PocketCompletion)
                ?.onTouchOutsideList(ev)
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (handleVolumeKey(event)) return true
        if (event.action == KeyEvent.ACTION_DOWN && handleShortcut(event)) return true
        return super.dispatchKeyEvent(event)
    }

    /**
     * Volume down/up move the editor cursor forward/back (right/left, repeating while held) whenever
     * an editor is on screen and the terminal does not have the focus. Otherwise the keys change the
     * volume.
     */
    private fun handleVolumeKey(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        if (!vm.settings.volumeKeysMoveCursor || vm.dialog != null || vm.panelMaximized) return false
        val editor = vm.activeDoc?.editor ?: return false
        if (!editor.isShown || currentFocus is com.termux.view.TerminalView) return false
        if (event.action == KeyEvent.ACTION_DOWN) {
            val right = (code == KeyEvent.KEYCODE_VOLUME_DOWN) != vm.settings.volumeKeysReversed
            val arrow = if (right) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
            editor.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, arrow))
            editor.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, arrow))
        }
        // Consume both down and up so the system volume does not change.
        return true
    }

    private fun handleShortcut(e: KeyEvent): Boolean {
        val ctrl = e.isCtrlPressed
        val shift = e.isShiftPressed
        when {
            e.keyCode == KeyEvent.KEYCODE_F5 -> vm.runActive()
            e.keyCode == KeyEvent.KEYCODE_F1 || (ctrl && shift && e.keyCode == KeyEvent.KEYCODE_P) -> vm.dialog = IdeDialog.QuickPick(">")
            ctrl && e.keyCode == KeyEvent.KEYCODE_P -> vm.dialog = IdeDialog.QuickPick("")
            ctrl && e.keyCode == KeyEvent.KEYCODE_S && shift -> vm.saveAs()
            ctrl && e.keyCode == KeyEvent.KEYCODE_S -> vm.save()
            ctrl && e.keyCode == KeyEvent.KEYCODE_N -> vm.newFileIn(null)
            ctrl && e.keyCode == KeyEvent.KEYCODE_O -> pickFile()
            ctrl && e.keyCode == KeyEvent.KEYCODE_F -> { vm.findReplaceOpen = false; vm.findOpen = true }
            ctrl && e.keyCode == KeyEvent.KEYCODE_H -> { vm.findReplaceOpen = true; vm.findOpen = true }
            ctrl && e.keyCode == KeyEvent.KEYCODE_G -> vm.dialog = IdeDialog.GoToLine
            ctrl && e.keyCode == KeyEvent.KEYCODE_W -> vm.activeDoc?.let { vm.requestClose(it) }
            ctrl && e.keyCode == KeyEvent.KEYCODE_B -> vm.explorerOpen = !vm.explorerOpen
            ctrl && e.keyCode == KeyEvent.KEYCODE_GRAVE -> vm.panelOpen = !vm.panelOpen
            ctrl && e.keyCode == KeyEvent.KEYCODE_TAB -> {
                if (vm.docs.isNotEmpty()) vm.select((vm.activeIndex + if (shift) vm.docs.size - 1 else 1) % vm.docs.size)
            }
            ctrl && (e.keyCode == KeyEvent.KEYCODE_EQUALS || e.keyCode == KeyEvent.KEYCODE_PLUS) -> {
                vm.settings.fontSize = (vm.settings.fontSize + 1).coerceAtMost(28f); vm.applyEditorSettings()
            }
            ctrl && e.keyCode == KeyEvent.KEYCODE_MINUS -> {
                vm.settings.fontSize = (vm.settings.fontSize - 1).coerceAtLeast(9f); vm.applyEditorSettings()
            }
            e.keyCode == KeyEvent.KEYCODE_ESCAPE && vm.findOpen -> vm.findOpen = false
            else -> return false
        }
        return true
    }
}
