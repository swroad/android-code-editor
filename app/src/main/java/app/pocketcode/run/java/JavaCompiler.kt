package app.pocketcode.run.java

import android.os.Build
import com.android.tools.r8.CompilationMode
import com.android.tools.r8.D8
import com.android.tools.r8.D8Command
import com.android.tools.r8.Diagnostic
import com.android.tools.r8.DiagnosticsHandler
import com.android.tools.r8.OutputMode
import com.android.tools.r8.origin.Origin
import org.eclipse.jdt.core.compiler.CategorizedProblem
import org.eclipse.jdt.internal.compiler.ClassFile
import org.eclipse.jdt.internal.compiler.CompilationResult
import org.eclipse.jdt.internal.compiler.Compiler
import org.eclipse.jdt.internal.compiler.DefaultErrorHandlingPolicies
import org.eclipse.jdt.internal.compiler.ICompilerRequestor
import org.eclipse.jdt.internal.compiler.batch.CompilationUnit
import org.eclipse.jdt.internal.compiler.classfmt.ClassFileReader
import org.eclipse.jdt.internal.compiler.env.ICompilationUnit
import org.eclipse.jdt.internal.compiler.impl.CompilerOptions
import org.eclipse.jdt.internal.compiler.problem.DefaultProblemFactory
import java.io.File
import java.io.PrintStream
import java.util.Locale

/**
 * Compiles Java sources on the device: ECJ (Eclipse Compiler for Java) produces class files,
 * D8 converts them to a dex file that Android can load.
 */
object JavaCompiler {

    class Result(
        val success: Boolean,
        val dexFile: File? = null,
        val mainClass: String? = null,
        val errorCount: Int = 0,
        val warningCount: Int = 0,
    )

    private const val MAX_SOURCES = 400
    private val packageRegex = Regex("""^\s*package\s+([\w.]+)\s*;""", RegexOption.MULTILINE)

    /**
     * @param mainSource the file the user asked to run
     * @param bootJar java.* class stubs used as the class library
     * @param outDir where classes.dex is written
     * @param log receives human readable diagnostics (with ANSI colors)
     */
    fun compile(
        mainSource: File,
        bootJar: File,
        outDir: File,
        log: PrintStream,
        minApi: Int = Build.VERSION.SDK_INT,
    ): Result {
        val mainText = mainSource.readText()
        val pkg = packageRegex.find(stripComments(mainText))?.groupValues?.get(1)
        val sourceRoot = sourceRootFor(mainSource, pkg)
        val sources = collectSources(sourceRoot, mainSource)

        val options = CompilerOptions(
            mapOf(
                CompilerOptions.OPTION_Compliance to "17",
                CompilerOptions.OPTION_Source to "17",
                CompilerOptions.OPTION_TargetPlatform to "17",
                CompilerOptions.OPTION_Encoding to "UTF-8",
                CompilerOptions.OPTION_LineNumberAttribute to CompilerOptions.GENERATE,
                CompilerOptions.OPTION_SourceFileAttribute to CompilerOptions.GENERATE,
                CompilerOptions.OPTION_LocalVariableAttribute to CompilerOptions.GENERATE,
                CompilerOptions.OPTION_ReportUnclosedCloseable to CompilerOptions.IGNORE,
                CompilerOptions.OPTION_ReportPotentiallyUnclosedCloseable to CompilerOptions.IGNORE,
                CompilerOptions.OPTION_ReportMissingSerialVersion to CompilerOptions.IGNORE,
                CompilerOptions.OPTION_ReportRawTypeReference to CompilerOptions.IGNORE,
                CompilerOptions.OPTION_ReportUncheckedTypeOperation to CompilerOptions.IGNORE,
                CompilerOptions.OPTION_ReportDeprecation to CompilerOptions.IGNORE,
            ),
        )

        val classFiles = LinkedHashMap<String, ByteArray>()
        var errors = 0
        var warnings = 0
        val requestor = ICompilerRequestor { result: CompilationResult ->
            result.problems?.let { problems ->
                for (p in problems.sortedBy { it.sourceLineNumber }) {
                    if (p.isError) errors++ else if (p.isWarning) warnings++ else continue
                    printProblem(log, p)
                }
            }
            for (cf: ClassFile in result.classFiles) {
                classFiles[String(cf.fileName()).replace('/', '.')] = cf.bytes
            }
        }

        val sourcePackages = sources.mapNotNull { f ->
            packageRegex.find(stripComments(f.readText()))?.groupValues?.get(1)?.replace('.', '/')
        }
        val environment = BootJarEnvironment(bootJar, sourcePackages)
        try {
            val units: Array<ICompilationUnit> = sources.map { f ->
                CompilationUnit(f.readText().toCharArray(), f.absolutePath, "UTF-8")
            }.toTypedArray()
            val compiler = Compiler(
                environment,
                DefaultErrorHandlingPolicies.proceedWithAllProblems(),
                options,
                requestor,
                DefaultProblemFactory(Locale.ENGLISH),
            )
            compiler.compile(units)
        } finally {
            environment.close()
        }

        if (errors > 0) {
            log.println(red("컴파일 실패: 오류 ${errors}개" + if (warnings > 0) ", 경고 ${warnings}개" else ""))
            return Result(false, errorCount = errors, warningCount = warnings)
        }

        val simpleName = mainSource.nameWithoutExtension
        val preferred = if (pkg != null) "$pkg.$simpleName" else simpleName
        val mainClass = if (preferred in classFiles && hasMain(classFiles.getValue(preferred))) {
            preferred
        } else {
            classFiles.entries.firstOrNull { hasMain(it.value) }?.key
        }
        if (mainClass == null) {
            log.println(red("실행할 main 메서드가 없어요. public static void main(String[] args) 를 추가해 주세요."))
            return Result(false, errorCount = 1)
        }

        outDir.deleteRecursively()
        outDir.mkdirs()
        val builder = D8Command.builder(object : DiagnosticsHandler {
            override fun error(diagnostic: Diagnostic) {
                log.println(red("D8: ${diagnostic.diagnosticMessage}"))
            }

            override fun warning(diagnostic: Diagnostic) {}
            override fun info(diagnostic: Diagnostic) {}
        })
        for (bytes in classFiles.values) builder.addClassProgramData(bytes, Origin.unknown())
        builder.addLibraryFiles(bootJar.toPath())
            .setMinApiLevel(minApi)
            .setMode(CompilationMode.DEBUG)
            .setOutput(outDir.toPath(), OutputMode.DexIndexed)
        D8.run(builder.build())
        val dex = File(outDir, "classes.dex")
        if (!dex.exists()) {
            log.println(red("dex 변환에 실패했어요."))
            return Result(false, errorCount = 1)
        }
        return Result(true, dex, mainClass, warningCount = warnings)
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

    private fun sourceRootFor(file: File, pkg: String?): File {
        var dir = file.absoluteFile.parentFile ?: return File(".")
        if (pkg.isNullOrEmpty()) return dir
        val parts = pkg.split('.')
        for (part in parts.reversed()) {
            if (dir.name != part) return file.absoluteFile.parentFile!!
            dir = dir.parentFile ?: return file.absoluteFile.parentFile!!
        }
        return dir
    }

    /** All .java files under the source root (same folder for files without a package). */
    private fun collectSources(root: File, main: File): List<File> {
        val result = LinkedHashSet<File>()
        result += main.absoluteFile
        root.walkTopDown()
            .onEnter { d -> d == root || !d.name.startsWith(".") }
            .filter { it.isFile && it.extension == "java" }
            .take(MAX_SOURCES)
            .forEach { result += it.absoluteFile }
        return result.toList()
    }

    private fun stripComments(text: String): String =
        text.replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), " ").replace(Regex("""//[^\n]*"""), "")

    private fun printProblem(log: PrintStream, p: CategorizedProblem) {
        val file = File(String(p.originatingFileName)).name
        val kind = if (p.isError) red("오류") else yellow("경고")
        log.println("$file:${p.sourceLineNumber}: $kind: ${p.message}")
        val source = try {
            File(String(p.originatingFileName)).readLines().getOrNull(p.sourceLineNumber - 1)
        } catch (e: Exception) {
            null
        }
        if (source != null) {
            log.println("    ${source.replace('\t', ' ')}")
            val lineStart = lineStartOffset(File(String(p.originatingFileName)), p.sourceLineNumber)
            if (lineStart >= 0) {
                val col = (p.sourceStart - lineStart).coerceAtLeast(0)
                val len = (p.sourceEnd - p.sourceStart + 1).coerceIn(1, maxOf(1, source.length - col))
                log.println("    " + " ".repeat(col.coerceAtMost(source.length)) + (if (p.isError) red("^".repeat(len)) else yellow("^".repeat(len))))
            }
        }
    }

    private fun lineStartOffset(file: File, line: Int): Int {
        return try {
            val text = file.readText()
            var offset = 0
            var current = 1
            while (current < line) {
                val next = text.indexOf('\n', offset)
                if (next < 0) return -1
                offset = next + 1
                current++
            }
            offset
        } catch (e: Exception) {
            -1
        }
    }

    private fun red(s: String) = "\u001b[31m$s\u001b[0m"
    private fun yellow(s: String) = "\u001b[33m$s\u001b[0m"
}
