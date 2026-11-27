package app.pocketcode

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.pocketcode.run.Runtimes
import app.pocketcode.run.java.JavaCompiler
import dalvik.system.InMemoryDexClassLoader
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit

/**
 * Runs small programs with each bundled runtime on a real Android system.
 * These are the checks that cannot be done on the build machine.
 */
@RunWith(AndroidJUnit4::class)
class RuntimeSmokeTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val work: File get() = File(context.cacheDir, "smoke").apply { mkdirs() }

    private class Output(val code: Int, val text: String)

    private fun exec(cmd: List<String>, stdin: String = "", dir: File = work): Output {
        val env = Runtimes.environment(context).associate { it.substringBefore('=') to it.substringAfter('=') }
        val pb = ProcessBuilder(cmd).directory(dir).redirectErrorStream(true)
        pb.environment().clear()
        pb.environment().putAll(env)
        val p = pb.start()
        p.outputStream.use { it.write(stdin.toByteArray()) }
        val out = p.inputStream.bufferedReader().readText()
        assertTrue("timed out: $cmd", p.waitFor(120, TimeUnit.SECONDS))
        return Output(p.exitValue(), out)
    }

    @Test
    fun python_runsWithStandardLibrary() = runBlocking {
        Runtimes.ensurePython(context) {}
        val script = File(work, "t.py")
        script.writeText(
            """
            import sys, json, math, re, random, datetime, decimal, sqlite3, collections, hashlib, ssl, zlib, ctypes
            name = input("name? ")
            print("PY_OK", sys.version_info[:2], math.sqrt(16), json.dumps({"k": name}, ensure_ascii=False))
            con = sqlite3.connect(":memory:"); con.execute("create table t(x)"); print("SQL", con.execute("select 1+1").fetchone()[0])
            print("EXE", bool(sys.executable))
            """.trimIndent(),
        )
        val out = exec(listOf(Runtimes.python(context).absolutePath, script.absolutePath), "홍길동\n")
        assertEquals(out.text, 0, out.code)
        assertTrue(out.text, out.text.contains("PY_OK (3, 13) 4.0 {\"k\": \"홍길동\"}"))
        assertTrue(out.text, out.text.contains("SQL 2"))
        assertTrue(out.text, out.text.contains("EXE True"))
    }

    @Test
    fun python_reportsExceptions() = runBlocking {
        Runtimes.ensurePython(context) {}
        val out = exec(listOf(Runtimes.python(context).absolutePath, "-c", "1/0"))
        assertEquals(1, out.code)
        assertTrue(out.text, out.text.contains("ZeroDivisionError"))
    }

    @Test
    fun c_compilesAndRunsWithTcc() = runBlocking {
        Runtimes.ensureTcc(context) {}
        val src = File(work, "t.c")
        src.writeText(
            """
            #include <stdio.h>
            #include <stdlib.h>
            #include <string.h>
            #include <math.h>
            int cmp(const void *a, const void *b) { return *(const int *)a - *(const int *)b; }
            int main(void) {
                int a, b; char name[32];
                if (scanf("%d %d %31s", &a, &b, name) != 3) return 2;
                int v[] = {5, 3, 9, 1};
                qsort(v, 4, sizeof v[0], cmp);
                char *s = malloc(64);
                snprintf(s, 64, "%s:%d", name, a + b);
                printf("C_OK %s %d %.3f %ld\n", s, v[0], sqrt(2.0), (long) strlen(name));
                free(s);
                return 0;
            }
            """.trimIndent(),
        )
        val out = exec(
            listOf(Runtimes.tcc(context).absolutePath, "-B${Runtimes.tccDir(context).absolutePath}", "-bt", "-Wall", "-lm", "-run", src.absolutePath),
            "2 40 kim\n",
        )
        assertEquals(out.text, 0, out.code)
        assertTrue(out.text, out.text.contains("C_OK kim:42 1 1.414 3"))
    }

    @Test
    fun c_reportsRuntimeErrors() = runBlocking {
        Runtimes.ensureTcc(context) {}
        val src = File(work, "crash.c")
        src.writeText("#include <stdio.h>\nint main(void) { int *p = 0; *p = 1; return 0; }\n")
        val out = exec(listOf(Runtimes.tcc(context).absolutePath, "-B${Runtimes.tccDir(context).absolutePath}", "-bt", "-run", src.absolutePath))
        assertTrue("exit ${out.code}: ${out.text}", out.code != 0)
    }

    @Test
    fun javascript_runsWithQuickJs() = runBlocking {
        Runtimes.ensureJavaScript(context)
        val src = File(work, "t.js")
        src.writeText(
            """
            const name = prompt("name? ");
            const arr = [3, 1, 2].sort((a, b) => a - b);
            class A { #x = 1; get x() { return this.#x; } }
            console.log("JS_OK", name, arr.join(","), new A().x, JSON.stringify({a: 1}), typeof process);
            """.trimIndent(),
        )
        val out = exec(listOf(Runtimes.qjs(context).absolutePath, "--std", "-I", Runtimes.jsPrelude(context).absolutePath, src.absolutePath), "lee\n")
        assertEquals(out.text, 0, out.code)
        assertTrue(out.text, out.text.contains("JS_OK lee 1,2,3 1 {\"a\":1} object"))
    }

    @Test
    fun java_compilesWithEcjAndD8AndRuns() = runBlocking {
        Runtimes.ensureJava(context)
        val dir = File(work, "javaproj").apply { deleteRecursively(); mkdirs() }
        File(dir, "Helper.java").writeText("public class Helper { static String greet(String n) { return \"Hello, \" + n; } }")
        val main = File(dir, "Main.java")
        main.writeText(
            """
            import java.util.*;
            import java.util.stream.*;
            public class Main {
                record P(int x, int y) {}
                sealed interface S permits C {}
                record C(double r) implements S {}
                public static void main(String[] args) {
                    Scanner sc = new Scanner(System.in);
                    String name = sc.nextLine();
                    var list = List.of(3, 1, 2).stream().sorted().map(i -> "n" + i).collect(Collectors.joining(","));
                    String block = ""${'"'}
                        text""${'"'};
                    S s = new C(2);
                    double area = s instanceof C c ? c.r() * c.r() : 0;
                    int day = 3;
                    String kind = switch (day) { case 1, 7 -> "weekend"; default -> "weekday"; };
                    System.out.println("JAVA_OK " + Helper.greet(name) + " " + list + " " + new P(1, 2) + " " + block.strip() + " " + area + " " + kind);
                }
            }
            """.trimIndent(),
        )
        val log = ByteArrayOutputStream()
        val result = JavaCompiler.compile(main, Runtimes.javaBootJar(context), File(dir, "out"), PrintStream(log, true, "UTF-8"))
        assertTrue(log.toString("UTF-8"), result.success)
        assertEquals("Main", result.mainClass)

        val loader = InMemoryDexClassLoader(ByteBuffer.wrap(result.dexFile!!.readBytes()), javaClass.classLoader)
        val out = ByteArrayOutputStream()
        val oldOut = System.out
        val oldIn = System.`in`
        try {
            System.setOut(PrintStream(out, true, "UTF-8"))
            System.setIn("Park\n".byteInputStream())
            loader.loadClass("Main").getMethod("main", Array<String>::class.java).invoke(null, arrayOf<String>())
        } finally {
            System.setOut(oldOut)
            System.setIn(oldIn)
        }
        val text = out.toString("UTF-8")
        assertTrue(text, text.contains("JAVA_OK Hello, Park n1,n2,n3 P[x=1, y=2] text 4.0 weekday"))
    }

    @Test
    fun java_reportsCompileErrors() = runBlocking {
        Runtimes.ensureJava(context)
        val dir = File(work, "javabad").apply { deleteRecursively(); mkdirs() }
        val main = File(dir, "Main.java")
        main.writeText("public class Main { public static void main(String[] a) { int x = \"str\"; } }")
        val log = ByteArrayOutputStream()
        val result = JavaCompiler.compile(main, Runtimes.javaBootJar(context), File(dir, "out"), PrintStream(log, true, "UTF-8"))
        val text = log.toString("UTF-8")
        assertTrue(text, !result.success)
        assertTrue(text, text.contains("Main.java:1"))
    }
}
