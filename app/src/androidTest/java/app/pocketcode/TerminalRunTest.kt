package app.pocketcode

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.pocketcode.run.Runtimes
import app.pocketcode.run.java.JavaProcess
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Runs programs the way the Run button does: in a terminal session on a pseudo-terminal. */
@RunWith(AndroidJUnit4::class)
class TerminalRunTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context: Context get() = instrumentation.targetContext
    private val work: File get() = File(context.cacheDir, "termtest").apply { mkdirs() }

    private class Client(val finished: CountDownLatch) : TerminalSessionClient {
        override fun onTextChanged(changedSession: TerminalSession) {}
        override fun onTitleChanged(changedSession: TerminalSession) {}
        override fun onSessionFinished(finishedSession: TerminalSession) = finished.countDown()
        override fun onCopyTextToClipboard(session: TerminalSession, text: String?) {}
        override fun onPasteTextFromClipboard(session: TerminalSession?) {}
        override fun onBell(session: TerminalSession) {}
        override fun onColorsChanged(session: TerminalSession) {}
        override fun onTerminalCursorStateChange(state: Boolean) {}
        override fun setTerminalShellPid(session: TerminalSession, pid: Int) {}
        override fun getTerminalCursorStyle(): Int = 0
        override fun logError(tag: String?, message: String?) {}
        override fun logWarn(tag: String?, message: String?) {}
        override fun logInfo(tag: String?, message: String?) {}
        override fun logDebug(tag: String?, message: String?) {}
        override fun logVerbose(tag: String?, message: String?) {}
        override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) {}
        override fun logStackTrace(tag: String?, e: Exception?) {}
    }

    /** Starts [create]'s session, types [input] and returns the screen text after it ends. */
    private fun runInTerminal(input: String, create: (TerminalSessionClient) -> TerminalSession): String {
        val finished = CountDownLatch(1)
        lateinit var session: TerminalSession
        instrumentation.runOnMainSync {
            session = create(Client(finished))
            session.updateSize(100, 30, 10, 20)
        }
        if (input.isNotEmpty()) {
            Thread.sleep(500)
            val bytes = input.toByteArray()
            instrumentation.runOnMainSync { session.write(bytes, 0, bytes.size) }
        }
        assertTrue("program did not finish", finished.await(180, TimeUnit.SECONDS))
        var text = ""
        instrumentation.runOnMainSync { text = session.emulator.screen.transcriptText }
        return text
    }

    @Test
    fun python_inPty_isInteractive() {
        runBlocking { Runtimes.ensurePython(context) {} }
        val script = File(work, "pty.py")
        script.writeText("import os, sys\nprint('TTY', os.isatty(1), bool(sys.executable))\nprint('GOT', input('name? '))\n")
        val argv = Runtimes.pythonCommand(context, script)
        val text = runInTerminal("파이썬\r") { client ->
            TerminalSession(argv[0], work.absolutePath, argv.toTypedArray(), Runtimes.environment(context), 500, client)
        }
        assertTrue(text, text.contains("TTY True True"))
        assertTrue(text, text.contains("GOT 파이썬"))
    }

    @Test
    fun c_inPty_readsInput() {
        runBlocking { Runtimes.ensureTcc(context) {} }
        val src = File(work, "pty.c")
        src.writeText("#include <stdio.h>\nint main(void){int n; printf(\"n? \"); fflush(stdout); scanf(\"%d\", &n); printf(\"SQ %d\\n\", n*n); return 3;}\n")
        val argv = Runtimes.tccCommand(context, src)
        val text = runInTerminal("12\r") { client ->
            TerminalSession(argv[0], work.absolutePath, argv.toTypedArray(), Runtimes.environment(context), 500, client)
                .also { s -> s.mExitMessageFormatter = TerminalSession.ExitMessageFormatter { code -> "\r\nEXIT=$code\r\n" } }
        }
        assertTrue(text, text.contains("SQ 144"))
        assertTrue(text, text.contains("EXIT=3"))
    }

    @Test
    fun java_runsInSeparateProcessAttachedToPty() {
        runBlocking { Runtimes.ensureJava(context) }
        val dir = File(work, "javarun").apply { deleteRecursively(); mkdirs() }
        val main = File(dir, "Main.java")
        main.writeText(
            """
            import java.util.Scanner;
            public class Main {
                public static void main(String[] args) {
                    Scanner sc = new Scanner(System.in);
                    System.out.print("name? ");
                    String n = sc.nextLine();
                    String pid = "?";
                    try { pid = new java.io.File("/proc/self").getCanonicalFile().getName(); } catch (java.io.IOException e) { }
                    System.out.println("HELLO " + n + " pid=" + pid);
                }
            }
            """.trimIndent(),
        )
        val text = runInTerminal("자바\r") { client ->
            TerminalSession(JavaProcess(context, main, dir, emptyList()), 500, client)
                .also { s -> s.mExitMessageFormatter = TerminalSession.ExitMessageFormatter { code -> "\r\nEXIT=$code\r\n" } }
        }
        assertTrue(text, text.contains("HELLO 자바"))
        assertTrue(text, text.contains("EXIT=0"))
        val pid = Regex("pid=(\\d+)").find(text)?.groupValues?.get(1)?.toInt()
        assertTrue("runner should be another process: $text", pid != null && pid != android.os.Process.myPid())
    }

    @Test
    fun java_systemExit_isReported() {
        runBlocking { Runtimes.ensureJava(context) }
        val dir = File(work, "javaexit").apply { deleteRecursively(); mkdirs() }
        val main = File(dir, "Main.java")
        main.writeText("public class Main { public static void main(String[] a) { System.out.println(\"BYE\"); System.exit(4); } }")
        val text = runInTerminal("") { client ->
            TerminalSession(JavaProcess(context, main, dir, emptyList()), 500, client)
                .also { s -> s.mExitMessageFormatter = TerminalSession.ExitMessageFormatter { code -> "\r\nEXIT=$code\r\n" } }
        }
        assertTrue(text, text.contains("BYE"))
        assertTrue(text, text.contains("EXIT="))
    }
}
