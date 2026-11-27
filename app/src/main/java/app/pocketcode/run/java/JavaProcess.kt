package app.pocketcode.run.java

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.Process
import app.pocketcode.run.Pty
import app.pocketcode.run.Runtimes
import com.termux.terminal.TerminalSession
import java.io.File
import java.io.FileOutputStream
import java.io.PrintStream
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread

/**
 * A Java program shown in the terminal: compiled in this process, then run by [JavaRunService]
 * in its own process with the slave side of a pseudo-terminal as stdin/stdout/stderr.
 */
class JavaProcess(
    private val context: Context,
    private val source: File,
    private val workDir: File,
    private val args: List<String>,
) : TerminalSession.ExternalProcess {

    private val finished = CountDownLatch(1)
    @Volatile private var exitCode = 0
    @Volatile private var runnerPid = 0
    @Volatile private var killed = false
    @Volatile private var connection: ServiceConnection? = null
    private val main = Handler(Looper.getMainLooper())

    override fun start(columns: Int, rows: Int, cellWidthPixels: Int, cellHeightPixels: Int): Int {
        val fds = Pty.openPty(rows, columns)
        val master = fds[0]
        val tty = ParcelFileDescriptor.adoptFd(fds[1])
        thread(name = "JavaCompile") { compileAndRun(tty) }
        return master
    }

    private fun compileAndRun(tty: ParcelFileDescriptor) {
        val log = PrintStream(FileOutputStream(tty.fileDescriptor), true, "UTF-8")
        try {
            log.println("\u001b[90m컴파일하는 중...\u001b[0m")
            val outDir = File(context.cacheDir, "java-build/" + Integer.toHexString(source.absolutePath.hashCode()))
            val result = JavaCompiler.compile(source, Runtimes.javaBootJar(context), outDir, log)
            if (!result.success || killed) {
                finish(if (killed) -9 else 1, tty)
                return
            }
            // Erase the "compiling" line.
            log.print("\u001b[1A\u001b[2K")
            log.flush()
            launch(tty, result.dexFile!!, result.mainClass!!)
        } catch (t: Throwable) {
            log.println("\u001b[31m컴파일러 오류: $t\u001b[0m")
            finish(1, tty)
        }
    }

    private fun launch(tty: ParcelFileDescriptor, dex: File, mainClass: String) {
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) {
                val runner = IJavaRunner.Stub.asInterface(service)
                try {
                    runnerPid = runner.pid
                    service.linkToDeath({ finish(if (killed) -9 else Int.MIN_VALUE, null) }, 0)
                    runner.run(tty, dex.absolutePath, mainClass, args.toTypedArray(), workDir.absolutePath,
                        object : IJavaRunCallback.Stub() {
                            override fun onExit(code: Int) = finish(code, null)
                        })
                } catch (e: Exception) {
                    finish(1, null)
                } finally {
                    tty.close() // The runner process has its own copy now.
                }
            }

            override fun onServiceDisconnected(name: ComponentName) {
                finish(if (killed) -9 else Int.MIN_VALUE, null)
            }
        }
        connection = conn
        val intent = Intent(context, JavaRunService::class.java)
        main.post {
            if (killed || !context.bindService(intent, conn, Context.BIND_AUTO_CREATE)) {
                tty.close()
                finish(if (killed) -9 else 1, null)
            }
        }
    }

    @Synchronized
    private fun finish(code: Int, tty: ParcelFileDescriptor?) {
        if (finished.count == 0L) return
        exitCode = code
        try {
            tty?.close()
        } catch (_: Exception) {
        }
        connection?.let { c ->
            connection = null
            main.post {
                try {
                    context.unbindService(c)
                } catch (_: Exception) {
                }
            }
        }
        finished.countDown()
    }

    override fun waitFor(): Int {
        finished.await()
        return exitCode
    }

    override fun kill() {
        killed = true
        val pid = runnerPid
        finish(-9, null)
        if (pid > 0) Process.killProcess(pid)
    }
}
