package app.pocketcode.run.kotlin

import android.os.Build
import com.android.tools.r8.CompilationMode
import com.android.tools.r8.D8
import com.android.tools.r8.D8Command
import com.android.tools.r8.Diagnostic
import com.android.tools.r8.DiagnosticsHandler
import com.android.tools.r8.OutputMode
import org.eclipse.jdt.internal.compiler.classfmt.ClassFileReader
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSourceLocation
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.jetbrains.kotlin.config.Services
import java.io.File
import java.io.PrintStream

/**
 * Compiles Kotlin on the device with the official compiler (kotlin-compiler-embeddable, the same
 * version the app itself is built with), then D8 turns the class files into a dex file.
 *
 * The compiler is meant for a desktop JVM, so it is told everything it would otherwise look up
 * about its own installation: no JDK (java.* comes from [bootJar]), the standard library jar, and
 * a plugin root holding META-INF/extensions/compiler.xml.
 */
object KotlinCompiler {

    class Result(
        val success: Boolean,
        val dexFile: File? = null,
        val mainClass: String? = null,
        val errorCount: Int = 0,
        val warningCount: Int = 0,
    )

    private const val MAX_SOURCES = 400

    init {
        // Keep the compiler's application environment between runs: the second compile is much faster.
        System.setProperty("kotlin.environment.keepalive", "true")
        System.setProperty("idea.io.use.nio2", "true")
        System.setProperty("java.awt.headless", "true")
    }

    /**
     * @param home runtime/kotlin: kotlin-stdlib.jar and plugin-root/META-INF/extensions/compiler.xml
     * @param bootJar java.* classes used as the class library
     */
    fun compile(
        mainSource: File,
        home: File,
        bootJar: File,
        outDir: File,
        log: PrintStream,
        minApi: Int = Build.VERSION.SDK_INT,
    ): Result {
        val stdlib = File(home, "kotlin-stdlib.jar")
        val classesDir = File(outDir, "classes").apply { deleteRecursively(); mkdirs() }
        val sources = collectSources(mainSource)

        val args = K2JVMCompilerArguments().apply {
            freeArgs = sources.map { it.absolutePath }
            destination = classesDir.absolutePath
            classpath = listOf(bootJar, stdlib).joinToString(File.pathSeparator) { it.absolutePath }
            noJdk = true
            noStdlib = true
            noReflect = true
            kotlinHome = home.absolutePath
            intellijPluginRoot = File(home, "plugin-root").absolutePath
            disableDefaultScriptingPlugin = true
            jvmTarget = "1.8"
            moduleName = "main"
            suppressVersionWarnings = true
            // The fast jar reader memory-maps jars and frees them with JDK internals Android lacks.
            useFastJarFileSystem = false
        }

        var errors = 0
        var warnings = 0
        val collector = object : MessageCollector {
            override fun clear() {}
            override fun hasErrors() = errors > 0

            override fun report(severity: CompilerMessageSeverity, message: String, location: CompilerMessageSourceLocation?) {
                when {
                    severity.isError -> errors++
                    severity == CompilerMessageSeverity.WARNING || severity == CompilerMessageSeverity.STRONG_WARNING -> warnings++
                    else -> return // logging, info, output
                }
                printMessage(log, severity.isError, message, location)
            }
        }
        val exit = K2JVMCompiler().exec(collector, Services.EMPTY, args)
        if (exit != ExitCode.OK || errors > 0) {
            if (errors == 0) log.println(red("컴파일 실패 ($exit)"))
            else log.println(red("컴파일 실패: 오류 ${errors}개" + if (warnings > 0) ", 경고 ${warnings}개" else ""))
            return Result(false, errorCount = maxOf(errors, 1), warningCount = warnings)
        }

        val classFiles = classesDir.walkTopDown().filter { it.isFile && it.extension == "class" }.toList()
        val mainClass = findMainClass(mainSource, classesDir, classFiles)
        if (mainClass == null) {
            log.println(red("실행할 main 함수가 없어요. fun main() { ... } 를 추가해 주세요."))
            return Result(false, errorCount = 1)
        }

        val dexDir = File(outDir, "dex").apply { deleteRecursively(); mkdirs() }
        val builder = D8Command.builder(object : DiagnosticsHandler {
            override fun error(diagnostic: Diagnostic) {
                log.println(red("D8: ${diagnostic.diagnosticMessage}"))
            }

            override fun warning(diagnostic: Diagnostic) {}
            override fun info(diagnostic: Diagnostic) {}
        })
        for (f in classFiles) builder.addProgramFiles(f.toPath())
        builder.addLibraryFiles(bootJar.toPath(), stdlib.toPath())
            .setMinApiLevel(minApi)
            .setMode(CompilationMode.DEBUG)
            .setOutput(dexDir.toPath(), OutputMode.DexIndexed)
        D8.run(builder.build())
        val dex = File(dexDir, "classes.dex")
        if (!dex.exists()) {
            log.println(red("dex 변환에 실패했어요."))
            return Result(false, errorCount = 1)
        }
        return Result(true, dex, mainClass, warningCount = warnings)
    }

    /** The class with main for the file that was run ("hello.kt" -> HelloKt), else any class with main. */
    private fun findMainClass(mainSource: File, classesDir: File, classFiles: List<File>): String? {
        fun className(f: File) = f.relativeTo(classesDir).path.removeSuffix(".class").replace(File.separatorChar, '.')
        val facade = mainSource.nameWithoutExtension.replaceFirstChar { it.uppercaseChar() } + "Kt"
        val withMain = classFiles.filter { hasMain(it.readBytes()) }
        return (withMain.firstOrNull { it.nameWithoutExtension == facade } ?: withMain.firstOrNull())?.let(::className)
    }

    private fun hasMain(bytes: ByteArray): Boolean = try {
        val reader = ClassFileReader(bytes, null)
        reader.methods?.any { m ->
            String(m.selector) == "main" && String(m.methodDescriptor) == "([Ljava/lang/String;)V" &&
                (m.modifiers and 0x0008) != 0
        } ?: false
    } catch (e: Exception) {
        false
    }

    /** The file that was run and the other .kt files in its folder (like the Java runner). */
    private fun collectSources(main: File): List<File> {
        val result = LinkedHashSet<File>()
        result += main.absoluteFile
        main.absoluteFile.parentFile?.listFiles { f -> f.isFile && f.extension == "kt" }
            ?.sortedBy { it.name }
            ?.take(MAX_SOURCES)
            ?.forEach { result += it.absoluteFile }
        return result.toList()
    }

    private fun printMessage(log: PrintStream, error: Boolean, message: String, location: CompilerMessageSourceLocation?) {
        val kind = if (error) red("오류") else yellow("경고")
        if (location == null) {
            log.println("$kind: $message")
            return
        }
        log.println("${File(location.path).name}:${location.line}: $kind: $message")
        val source = location.lineContent
            ?: runCatching { File(location.path).readLines().getOrNull(location.line - 1) }.getOrNull()
        if (source != null && location.column > 0) {
            log.println("    $source")
            log.println("    " + " ".repeat((location.column - 1).coerceAtMost(source.length)) + green("^"))
        }
    }

    private fun red(s: String) = "\u001b[31m$s\u001b[0m"
    private fun yellow(s: String) = "\u001b[33m$s\u001b[0m"
    private fun green(s: String) = "\u001b[32m$s\u001b[0m"
}
