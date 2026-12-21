package app.pocketcode.run.java

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.Process
import app.pocketcode.run.Pty
import dalvik.system.InMemoryDexClassLoader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.PrintStream
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Modifier
import java.nio.ByteBuffer

/**
 * Runs a compiled Java program. Lives in its own process (":javarun") which is killed after each
 * run, so System.exit(), crashes and leftover threads cannot affect the editor.
 */
class JavaRunService : Service() {

    private val binder = object : IJavaRunner.Stub() {
        override fun getPid(): Int = Process.myPid()

        override fun run(
            tty: ParcelFileDescriptor, dexPath: String, mainClass: String, args: Array<String>,
            workDir: String, appClasses: Boolean, callback: IJavaRunCallback,
        ) {
            val worker = Thread(null, { execute(tty, dexPath, mainClass, args, workDir, appClasses, callback) }, "main", 128L * 1024 * 1024)
            worker.start()
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    private fun execute(
        tty: ParcelFileDescriptor, dexPath: String, mainClass: String, args: Array<String>,
        workDir: String, appClasses: Boolean, callback: IJavaRunCallback,
    ) {
        val fd = tty.fileDescriptor
        val out = PrintStream(FileOutputStream(fd), true, "UTF-8")
        System.setOut(out)
        System.setErr(out)
        System.setIn(FileInputStream(fd))
        if (workDir.isNotEmpty()) {
            Pty.chdir(workDir)
            System.setProperty("user.dir", workDir)
        }

        var reported = false
        fun report(code: Int) {
            if (reported) return
            reported = true
            out.flush()
            try {
                callback.onExit(code)
            } catch (_: Exception) {
            }
        }
        // System.exit() runs shutdown hooks; its status code is not available here.
        Runtime.getRuntime().addShutdownHook(Thread { report(Int.MIN_VALUE) })

        val threadsBefore = Thread.getAllStackTraces().keys
        var code = 0
        try {
            // Java programs see only the platform; Kotlin programs also need kotlin-stdlib, which the app has.
            val parent = if (appClasses) JavaRunService::class.java.classLoader else JavaRunService::class.java.classLoader?.parent
            val loader = InMemoryDexClassLoader(ByteBuffer.wrap(File(dexPath).readBytes()), parent)
            val cls = loader.loadClass(mainClass)
            val main = cls.getMethod("main", Array<String>::class.java)
            if (!Modifier.isStatic(main.modifiers)) {
                out.println("오류: $mainClass.main 메서드는 static이어야 해요.")
                code = 1
            } else {
                main.isAccessible = true
                main.invoke(null, args)
            }
        } catch (e: InvocationTargetException) {
            printUserException(out, e.targetException ?: e)
            code = 1
        } catch (e: ClassNotFoundException) {
            out.println("오류: 메인 클래스 $mainClass 를 찾을 수 없어요.")
            code = 1
        } catch (e: NoSuchMethodException) {
            out.println("오류: $mainClass 클래스에 public static void main(String[] args) 메서드가 없어요.")
            code = 1
        } catch (e: Throwable) {
            printUserException(out, e)
            code = 1
        }

        // Like the JVM, wait for non-daemon threads the program started.
        if (code == 0) {
            for (t in Thread.getAllStackTraces().keys) {
                if (t !in threadsBefore && t !== Thread.currentThread() && !t.isDaemon) {
                    try {
                        t.join()
                    } catch (_: InterruptedException) {
                    }
                }
            }
        }
        report(code)
        tty.close()
        Handler(Looper.getMainLooper()).postDelayed({ Process.killProcess(Process.myPid()) }, 300)
    }

    /** Prints a stack trace the way `java` does, without the frames of this runner. */
    private fun printUserException(out: PrintStream, e: Throwable) {
        out.print("Exception in thread \"main\" ")
        var current: Throwable? = e
        var first = true
        val seen = HashSet<Throwable>()
        while (current != null && seen.add(current)) {
            if (!first) out.print("Caused by: ")
            out.println(current.toString())
            for (frame in current.stackTrace) {
                val cn = frame.className
                if (cn.startsWith("java.lang.reflect.") || cn.startsWith("app.pocketcode.") || cn.startsWith("jdk.internal.reflect.") ||
                    cn.startsWith("dalvik.system.") || cn.startsWith("java.lang.Thread")
                ) break
                out.println("\tat $frame")
            }
            first = false
            current = current.cause
        }
    }
}
