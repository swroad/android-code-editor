package app.pocketcode

import app.pocketcode.run.java.JavaCompiler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.nio.file.Files

/** Runs the on-device Java pipeline (ECJ, then D8) on the build machine's JVM. */
class JavaCompilerTest {
    private val bootJar = File("build/generated/pocket/assets/runtime/java-boot.jar")

    private fun project(vararg files: Pair<String, String>): File {
        val dir = Files.createTempDirectory("javac").toFile()
        for ((path, text) in files) File(dir, path).apply { parentFile.mkdirs(); writeText(text) }
        return dir
    }

    @Test
    fun compilesJava17ProjectToDex() {
        assertTrue("run :app:runtimeAssets first", bootJar.exists())
        val dir = project(
            "Helper.java" to "public class Helper { static String greet(String n) { return \"Hello, \" + n; } }",
            "Main.java" to """
                import java.util.*;
                import java.util.stream.*;
                public class Main {
                    record P(int x, int y) {}
                    sealed interface S permits C {}
                    record C(double r) implements S {}
                    public static void main(String[] args) {
                        var list = List.of(3, 1, 2).stream().sorted().map(i -> "n" + i).collect(Collectors.joining(","));
                        S s = new C(2);
                        double area = s instanceof C c ? c.r() * c.r() : 0;
                        String kind = switch (args.length) { case 0 -> "none"; default -> "some"; };
                        System.out.println(Helper.greet("x") + list + new P(1, 2) + area + kind);
                    }
                }
            """.trimIndent(),
        )
        val log = ByteArrayOutputStream()
        val result = JavaCompiler.compile(File(dir, "Main.java"), bootJar, File(dir, "out"), PrintStream(log, true), minApi = 26)
        assertTrue(log.toString(), result.success)
        assertEquals("Main", result.mainClass)
        assertTrue(result.dexFile!!.length() > 1000)
    }

    @Test
    fun compilesPackagedSources() {
        val dir = project(
            "com/example/util/Text.java" to "package com.example.util; public class Text { public static String up(String s) { return s.toUpperCase(); } }",
            "com/example/App.java" to "package com.example; import com.example.util.Text; public class App { public static void main(String[] a) { System.out.println(Text.up(\"ok\") + com.example.util.Text.up(\"!\")); } }",
        )
        val log = ByteArrayOutputStream()
        val result = JavaCompiler.compile(File(dir, "com/example/App.java"), bootJar, File(dir, "out"), PrintStream(log, true), minApi = 26)
        assertTrue(log.toString(), result.success)
        assertEquals("com.example.App", result.mainClass)
    }

    @Test
    fun reportsErrorsWithLineNumbers() {
        val dir = project("Main.java" to "public class Main {\n  public static void main(String[] a) {\n    int x = \"str\";\n  }\n}\n")
        val log = ByteArrayOutputStream()
        val result = JavaCompiler.compile(File(dir, "Main.java"), bootJar, File(dir, "out"), PrintStream(log, true), minApi = 26)
        val text = log.toString()
        assertFalse(text, result.success)
        assertTrue(text, text.contains("Main.java:3"))
        assertTrue(text, text.contains("Type mismatch"))
    }
}
