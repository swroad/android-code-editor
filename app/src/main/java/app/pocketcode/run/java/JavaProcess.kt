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
 * A Java or Kotlin program shown in the terminal: compiled in this process, then run by
 * [JavaRunService] in its own process with the slave side of a pseudo-terminal as
 * stdin/stdout/stderr.
 */
class JavaProcess(
    private val context: Context,
    private val source: File,
    private val workDir: File,
    private val args: List<String>,
    private val kotlin: Boolean = false,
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
        // The Kotlin compiler recurses deeply; give it a big stack.
        Thread(null, { compileAndRun(tty) }, "Compile", 256L * 1024 * 1024).start()
        return master
    }

    private fun compileAndRun(tty: ParcelFileDescriptor) {
        val log = PrintStream(FileOutputStream(tty.fileDescriptor), true, "UTF-8")
        try {
            log.println("\u001b[90m컴파일하는 중...${if (kotlin && !warm) " (Kotlin 컴파일러를 처음 불러오는 중이라 시간이 좀 걸려요)" else ""}\u001b[0m")
            val outDir = File(context.cacheDir, (if (kotlin) "kotlin-build/" else "java-build/") + Integer.toHexString(source.absolutePath.hashCode()))
            val (ok, dex, mainClass) = if (kotlin) {
                val r = app.pocketcode.run.kotlin.KotlinCompiler.compile(source, Runtimes.kotlinHome(context), Runtimes.javaBootJar(context), outDir, log)
                warm = true
                Triple(r.success, r.dexFile, r.mainClass)
            } else {
                val r = JavaCompiler.compile(source, Runtimes.javaBootJar(context), outDir, log)
                Triple(r.success, r.dexFile, r.mainClass)
            }
            if (!ok || killed) {
                finish(if (killed) -9 else 1, tty)
                return
            }
            // Erase the "compiling" line.
            log.print("\u001b[1A\u001b[2K")
            log.flush()
            launch(tty, dex!!, mainClass!!)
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
                    runner.run(tty, dex.absolutePath, mainClass, args.toTypedArray(), workDir.absolutePath, kotlin,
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

    companion object {
        /** True once the Kotlin compiler has run in this process (later compiles are faster). */
        @Volatile private var warm = false
    }

    override fun kill() {
        killed = true
        val pid = runnerPid
        finish(-9, null)
        if (pid > 0) Process.killProcess(pid)
    }
}
