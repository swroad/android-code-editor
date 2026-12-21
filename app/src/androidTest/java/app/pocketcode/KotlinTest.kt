package app.pocketcode

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.pocketcode.run.Runtimes
import app.pocketcode.run.kotlin.KotlinCompiler
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream

/** The Kotlin compiler running on the device. */
@RunWith(AndroidJUnit4::class)
class KotlinTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    /** Runs [block] on a thread with a big stack, like the app does; failures come back with their stack trace. */
    private fun <T> onCompilerThread(block: () -> T): T {
        var result: Result<T>? = null
        val t = Thread(null, { result = runCatching(block) }, "compile", 256L * 1024 * 1024)
        t.start()
        t.join()
        return result!!.getOrElse { e ->
            // One line, so the CI log shows all of it.
            throw AssertionError("compiler crashed: " + e.stackTraceToString().lines().take(60).joinToString(" | "))
        }
    }

    private fun compile(name: String, code: String): Pair<KotlinCompiler.Result, String> {
        runBlocking { Runtimes.ensureKotlin(context) }
        val dir = File(context.cacheDir, "kotlin-test").apply { deleteRecursively(); mkdirs() }
        val src = File(dir, name).apply { writeText(code) }
        val bytes = ByteArrayOutputStream()
        val log = PrintStream(bytes, true, "UTF-8")
        val result = onCompilerThread {
            KotlinCompiler.compile(src, Runtimes.kotlinHome(context), Runtimes.javaBootJar(context), File(dir, "out"), log)
        }
        return result to bytes.toString("UTF-8")
    }

    @Test
    fun compilesHelloWorld() {
        val start = System.currentTimeMillis()
        val (result, log) = compile("hello.kt", "fun main() {\n    val xs = listOf(1, 2, 3)\n    println(\"sum \" + xs.sum())\n}\n")
        assertTrue("compile failed: " + log.lines().joinToString(" | "), result.success)
        assertEquals("HelloKt", result.mainClass)
        assertTrue(result.dexFile!!.length() > 0)
        val first = System.currentTimeMillis() - start

        // The second compile reuses the warm compiler.
        val start2 = System.currentTimeMillis()
        val (again, log2) = compile("other.kt", "data class P(val x: Int)\nfun main() { println(P(4)) }\n")
        assertTrue("second compile failed: " + log2.lines().joinToString(" | "), again.success)
        android.util.Log.i("KotlinTest", "first compile ${first} ms, second ${System.currentTimeMillis() - start2} ms")
    }

    @Test
    fun reportsErrorsWithLineNumbers() {
        val (result, log) = compile("bad.kt", "fun main() {\n    val x: Int = \"text\"\n}\n")
        assertTrue(!result.success)
        assertTrue("error with file and line: $log", log.contains("bad.kt:2:"))
    }
}
