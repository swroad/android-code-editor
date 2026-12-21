package app.pocketcode.run

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.pocketcode.editor.RunKind
import app.pocketcode.run.java.JavaProcess
import app.pocketcode.ui.theme.VsColors
import com.termux.terminal.TerminalColors
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import com.termux.view.TerminalView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import java.util.Properties
import java.util.concurrent.atomic.AtomicLong

/**
 * A terminal tab in the panel: a program started with the Run button, an interactive shell, or
 * a task such as "pip install".
 */
class TerminalTab(val title: String, val kind: Kind, val session: TerminalSession) {
    enum class Kind { Run, Shell, Task }

    val id: Long = ids.incrementAndGet()
    var running by mutableStateOf(true)
    val startedAt: Long = SystemClock.elapsedRealtime()

    companion object {
        private val ids = AtomicLong()
    }
}

class RunRequest(
    val kind: RunKind,
    val file: File,
    val workDir: File,
    val displayName: String,
    val args: List<String> = emptyList(),
)

/** Starts programs in terminal sessions and keeps track of the panel's terminal tabs. */
class RunController(private val context: Context, private val scope: CoroutineScope) {

    val tabs = mutableStateListOf<TerminalTab>()
    var activeTab by mutableStateOf<TerminalTab?>(null)
        private set

    /** Shown in the panel while a runtime is being unpacked on first use. */
    var preparing by mutableStateOf<String?>(null)
        private set

    /** Set by the terminal view while it is on screen. */
    var view: TerminalView? = null
        set(value) {
            field = value
            activeTab?.let { value?.attachSession(it.session) }
        }

    /** Called when output should become visible (opens the panel). */
    var onShowPanel: () -> Unit = {}

    val isRunning: Boolean get() = activeTab?.let { it.running && it.kind == TerminalTab.Kind.Run } == true

    fun select(tab: TerminalTab) {
        activeTab = tab
        view?.attachSession(tab.session)
        view?.onScreenUpdated()
    }

    fun close(tab: TerminalTab) {
        tab.session.finishIfRunning()
        tabs.remove(tab)
        if (activeTab === tab) {
            activeTab = tabs.lastOrNull()
            activeTab?.let { view?.attachSession(it.session) }
        }
    }

    fun stop() {
        activeTab?.takeIf { it.running }?.session?.finishIfRunning()
    }

    /** Sends Ctrl+C to the foreground program. */
    fun interrupt() {
        val tab = activeTab ?: return
        if (tab.session.isExternalProcess) tab.session.finishIfRunning() else tab.session.write(byteArrayOf(3), 0, 1)
    }

    /** Types [text] into the terminal (used by the input bar, which handles Korean IME input well). */
    fun sendText(text: String) {
        val session = activeTab?.session ?: return
        if (!session.isRunning) return
        val bytes = text.toByteArray(Charsets.UTF_8)
        session.write(bytes, 0, bytes.size)
    }

    fun clear() {
        val tab = activeTab ?: return
        tab.session.emulator?.let {
            // ESC c resets the terminal; then redraw.
            val reset = "\u001bc".toByteArray()
            it.append(reset, reset.size)
            view?.onScreenUpdated()
        }
    }

    fun applyColors(colors: VsColors) {
        val props = Properties()
        props["foreground"] = hex(colors.terminalFg.toArgbInt())
        props["background"] = hex(colors.terminalBg.toArgbInt())
        props["cursor"] = hex(colors.terminalCursor.toArgbInt())
        colors.terminalAnsi.forEachIndexed { i, c -> props["color$i"] = hex(c.toArgbInt()) }
        TerminalColors.COLOR_SCHEME.updateWith(props)
        for (tab in tabs) tab.session.emulator?.mColors?.reset()
        view?.invalidate()
    }

    fun run(request: RunRequest) {
        onShowPanel()
        scope.launch {
            try {
                when (request.kind) {
                    RunKind.Python -> Runtimes.ensurePython(context) { preparing = it }
                    RunKind.C -> Runtimes.ensureTcc(context) { preparing = it }
                    RunKind.JavaScript -> Runtimes.ensureJavaScript(context)
                    RunKind.Java -> Runtimes.ensureJava(context)
                    RunKind.Kotlin -> Runtimes.ensureKotlin(context)
                    else -> return@launch
                }
            } catch (e: Exception) {
                Log.e(TAG, "runtime setup failed", e)
                preparing = null
                startSession(request.displayName, TerminalTab.Kind.Run, messageSession("\u001b[31m실행 환경을 준비하지 못했어요:\n${e.message}\u001b[0m\n"), null)
                return@launch
            }
            preparing = null
            val session = when (request.kind) {
                RunKind.Java -> TerminalSession(JavaProcess(context, request.file, request.workDir, request.args), TRANSCRIPT_ROWS, sessionClient)
                RunKind.Kotlin -> TerminalSession(JavaProcess(context, request.file, request.workDir, request.args, kotlin = true), TRANSCRIPT_ROWS, sessionClient)
                else -> {
                    val (exe, args) = command(request)
                    TerminalSession(exe, request.workDir.absolutePath, args.toTypedArray(), environment(), TRANSCRIPT_ROWS, sessionClient)
                }
            }
            val header = "\u001b[90m▶ ${describe(request)}\u001b[0m\r\n"
            startSession(request.displayName, TerminalTab.Kind.Run, session, header)
        }
    }

    fun newShell() {
        onShowPanel()
        scope.launch {
            try {
                Runtimes.ensureShell(context)
                // python and pip in the shell need the standard library unpacked.
                Runtimes.ensurePython(context) { preparing = it }
            } catch (e: Exception) {
                Log.w(TAG, "shell setup", e)
            }
            preparing = null
            val env = environment().toMutableList()
            env += "ENV=${Runtimes.shellRc(context).absolutePath}"
            val home = Runtimes.homeDir(context)
            val session = TerminalSession("/system/bin/sh", home.absolutePath, arrayOf("-sh", "-i"), env.toTypedArray(), TRANSCRIPT_ROWS, sessionClient)
            startSession("셸", TerminalTab.Kind.Shell, session, "\u001b[90mPocket Code 셸 · python, pip, tcc, qjs 명령을 쓸 수 있어요.\u001b[0m\r\n")
        }
    }

    private val finishCallbacks = HashMap<TerminalSession, (Int) -> Unit>()

    /**
     * Runs "python -m pip [args]" in its own terminal tab (installing pip first if needed) and
     * calls [onFinished] with the exit code on the main thread. [show] opens the panel.
     */
    fun runPip(title: String, args: List<String>, show: Boolean, onFinished: (Int) -> Unit) {
        if (show) onShowPanel()
        scope.launch {
            try {
                Runtimes.ensurePip(context) { preparing = it }
            } catch (e: Exception) {
                Log.e(TAG, "pip setup failed", e)
                preparing = null
                startSession(title, TerminalTab.Kind.Task, messageSession("\u001b[31m${e.message}\u001b[0m\n"), null)
                onFinished(1)
                return@launch
            }
            preparing = null
            val argv = Runtimes.pythonArgs(context, listOf("-m", "pip") + args)
            val session = TerminalSession(argv[0], Runtimes.homeDir(context).absolutePath, argv.toTypedArray(), environment(), TRANSCRIPT_ROWS, sessionClient)
            finishCallbacks[session] = onFinished
            startSession(title, TerminalTab.Kind.Task, session, "\u001b[90m▶ pip ${args.joinToString(" ")}\u001b[0m\r\n")
        }
    }

    private fun startSession(title: String, kind: TerminalTab.Kind, session: TerminalSession, header: String?) {
        // A new run replaces the previous run tab, like VS Code reusing its task terminal.
        if (kind == TerminalTab.Kind.Run) {
            tabs.filter { it.kind == TerminalTab.Kind.Run }.forEach {
                it.session.finishIfRunning()
                tabs.remove(it)
            }
        }
        // Finished tasks make room for the next one; running ones are kept.
        if (kind == TerminalTab.Kind.Task) tabs.removeAll { it.kind == TerminalTab.Kind.Task && !it.running }
        val tab = TerminalTab(title, kind, session)
        pendingHeaders[session] = header
        session.mExitMessageFormatter = TerminalSession.ExitMessageFormatter { code -> exitMessage(tab, code) }
        tabs += tab
        select(tab)
    }

    private val pendingHeaders = HashMap<TerminalSession, String?>()

    private fun exitMessage(tab: TerminalTab, code: Int): String {
        val seconds = (SystemClock.elapsedRealtime() - tab.startedAt) / 1000.0
        val time = String.format(Locale.US, "%.2f초", seconds)
        val text = when {
            code == Int.MIN_VALUE -> "System.exit()로 종료됨"
            code == -9 || code == -15 -> "중지됨"
            code < 0 -> "신호 ${-code}(으)로 종료됨" + signalName(-code)
            else -> "종료 코드 $code"
        }
        val color = if (code == 0 || code == Int.MIN_VALUE) "90" else "31"
        return "\r\n\u001b[${color}m[$text · $time]\u001b[0m\r\n"
    }

    private fun signalName(sig: Int) = when (sig) {
        11 -> " (Segmentation fault: 잘못된 메모리 접근)"
        6 -> " (Abort)"
        8 -> " (Floating point exception)"
        2 -> " (Ctrl+C)"
        else -> ""
    }

    /** A session that only prints [text] and ends. */
    private fun messageSession(text: String): TerminalSession {
        val process = object : TerminalSession.ExternalProcess {
            override fun start(columns: Int, rows: Int, cellWidthPixels: Int, cellHeightPixels: Int): Int {
                val fds = Pty.openPty(rows, columns)
                val pfd = android.os.ParcelFileDescriptor.adoptFd(fds[1])
                java.io.FileOutputStream(pfd.fileDescriptor).use { it.write(text.replace("\n", "\r\n").toByteArray()) }
                pfd.close()
                return fds[0]
            }

            override fun waitFor(): Int = 1
            override fun kill() {}
        }
        return TerminalSession(process, TRANSCRIPT_ROWS, sessionClient)
    }

    private fun command(request: RunRequest): Pair<String, List<String>> {
        val argv = when (request.kind) {
            RunKind.Python -> Runtimes.pythonCommand(context, request.file, request.args)
            RunKind.C -> Runtimes.tccCommand(context, request.file, request.args)
            RunKind.JavaScript -> Runtimes.qjsCommand(context, request.file, request.args)
            else -> error("not a terminal program: ${request.kind}")
        }
        return argv[0] to argv
    }

    private fun describe(request: RunRequest): String {
        val name = request.file.name
        return when (request.kind) {
            RunKind.Python -> "python3 $name"
            RunKind.C -> "tcc -run $name"
            RunKind.JavaScript -> "qjs $name"
            RunKind.Java -> "java $name"
            RunKind.Kotlin -> "kotlinc $name"
            else -> name
        } + "   \u001b[2m(${request.workDir.absolutePath})"
    }

    private fun environment(): Array<String> = Runtimes.environment(context)

    val sessionClient: TerminalSessionClient = object : TerminalSessionClient {
        override fun onTextChanged(changedSession: TerminalSession) {
            if (activeTab?.session === changedSession) view?.onScreenUpdated()
        }

        override fun onTitleChanged(changedSession: TerminalSession) {}

        override fun onSessionFinished(finishedSession: TerminalSession) {
            tabs.firstOrNull { it.session === finishedSession }?.running = false
            finishCallbacks.remove(finishedSession)?.let { callback ->
                val code = finishedSession.exitStatus
                android.os.Handler(android.os.Looper.getMainLooper()).post { callback(code) }
            }
            if (activeTab?.session === finishedSession) view?.onScreenUpdated()
        }

        override fun onCopyTextToClipboard(session: TerminalSession, text: String?) {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("terminal", text ?: ""))
        }

        override fun onPasteTextFromClipboard(session: TerminalSession?) {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val text = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString() ?: return
            session?.emulator?.paste(text)
        }

        override fun onBell(session: TerminalSession) {}
        override fun onColorsChanged(session: TerminalSession) {
            view?.invalidate()
        }

        override fun onTerminalCursorStateChange(state: Boolean) {}

        override fun setTerminalShellPid(session: TerminalSession, pid: Int) {
            val header = pendingHeaders.remove(session) ?: return
            val bytes = header.toByteArray(Charsets.UTF_8)
            session.emulator?.append(bytes, bytes.size)
        }

        override fun getTerminalCursorStyle(): Int = TerminalEmulator.TERMINAL_CURSOR_STYLE_BAR

        override fun logError(tag: String?, message: String?) { Log.e(tag ?: TAG, message ?: "") }
        override fun logWarn(tag: String?, message: String?) { Log.w(tag ?: TAG, message ?: "") }
        override fun logInfo(tag: String?, message: String?) { Log.i(tag ?: TAG, message ?: "") }
        override fun logDebug(tag: String?, message: String?) { Log.d(tag ?: TAG, message ?: "") }
        override fun logVerbose(tag: String?, message: String?) { Log.v(tag ?: TAG, message ?: "") }
        override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) { Log.e(tag ?: TAG, message, e) }
        override fun logStackTrace(tag: String?, e: Exception?) { Log.e(tag ?: TAG, "", e) }
    }

    companion object {
        private const val TAG = "PocketRun"
        private const val TRANSCRIPT_ROWS = 4000

        private fun hex(argb: Int) = String.format("#%06x", argb and 0xFFFFFF)
    }
}

private fun androidx.compose.ui.graphics.Color.toArgbInt(): Int {
    val a = (alpha * 255).toInt()
    val r = (red * 255).toInt()
    val g = (green * 255).toInt()
    val b = (blue * 255).toInt()
    return (a shl 24) or (r shl 16) or (g shl 8) or b
}
