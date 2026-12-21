package app.pocketcode.run

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.zip.ZipInputStream

/**
 * Unpacks the bundled language runtimes from assets into the app's files directory.
 *
 * Executables themselves are installed by Android into nativeLibraryDir (they are packaged as
 * lib*.so); only data files (standard library, headers, class stubs) are unpacked here.
 */
object Runtimes {
    private const val STAMP = ".installed"
    private val mutex = Mutex()

    const val PYTHON_VERSION = "3.13"

    fun nativeDir(context: Context) = File(context.applicationInfo.nativeLibraryDir)
    fun python(context: Context) = File(nativeDir(context), "libpocket_python.so")
    fun tcc(context: Context) = File(nativeDir(context), "libpocket_tcc.so")
    fun qjs(context: Context) = File(nativeDir(context), "libpocket_qjs.so")

    fun runtimeDir(context: Context) = File(context.filesDir, "runtime")
    fun pythonHome(context: Context) = File(runtimeDir(context), "python")
    fun tccDir(context: Context) = File(runtimeDir(context), "tcc")
    fun javaBootJar(context: Context) = File(runtimeDir(context), "java/java-boot.jar")
    /** kotlin-stdlib.jar and the compiler's plugin root (see KotlinCompiler). */
    fun kotlinHome(context: Context) = File(runtimeDir(context), "kotlin")
    fun jsPrelude(context: Context) = File(runtimeDir(context), "js/pocket-prelude.js")
    fun homeDir(context: Context) = File(context.filesDir, "home").apply { mkdirs() }
    fun tmpDir(context: Context) = File(context.cacheDir, "tmp").apply { mkdirs() }
    fun binDir(context: Context) = File(context.filesDir, "bin")
    fun shellRc(context: Context) = File(runtimeDir(context), "shell/pocketrc.sh")

    /**
     * The bundled pip wheel. Its file name must be a proper wheel name ("pip-VERSION-py3-none-any.whl"),
     * because pip reads the name and version from it when installing.
     */
    const val PIP_WHEEL = "pip-26.3-py3-none-any.whl"
    fun pipWheel(context: Context) = File(pythonHome(context), PIP_WHEEL)

    /**
     * Packages installed with pip go here ("pip install --user"), outside runtime/, so they stay
     * when the app is updated and the runtime unpacked again.
     */
    fun pythonUserBase(context: Context) = File(context.filesDir, "python-user")
    fun userSitePackages(context: Context) = File(pythonUserBase(context), "lib/python$PYTHON_VERSION/site-packages")

    /** Extra package index with Android builds of packages that have C code (numpy and others). */
    const val ANDROID_INDEX = "https://chaquo.com/pypi-13.1"

    fun useAndroidIndex(context: Context): Boolean =
        // Off by default: with the extra index every pip install also looks at Chaquopy's packages.
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("pipAndroidIndex", false)

    /** python [args] with the bundled interpreter. */
    fun pythonArgs(context: Context, args: List<String>): List<String> =
        launcherPrefix(context) + listOf(python(context).absolutePath) + args

    // Command lines. argv[0] must be the absolute path of the executable: CPython derives
    // sys.executable from it, and on Android an empty sys.executable sends stdout to logcat.

    fun pythonCommand(context: Context, script: File, args: List<String> = emptyList()): List<String> =
        launcherPrefix(context) + listOf(python(context).absolutePath, script.absolutePath) + args

    fun tccCommand(context: Context, source: File, args: List<String> = emptyList()): List<String> =
        launcherPrefix(context) +
            listOf(tcc(context).absolutePath, "-B${tccDir(context).absolutePath}", "-bt", "-Wall", "-lm", "-run", source.absolutePath) + args

    fun qjsCommand(context: Context, script: File, args: List<String> = emptyList()): List<String> =
        launcherPrefix(context) + listOf(qjs(context).absolutePath, "--std", "-I", jsPrelude(context).absolutePath, script.absolutePath) + args

    @Volatile
    private var cachedLauncherPrefix: List<String>? = null

    /**
     * Normally empty. If this device refuses to execute files from nativeLibraryDir, programs are
     * started through the dynamic linker instead ("linker64 program args"), which only needs read
     * access to the program. Spawns a process the first time, so call it off the main thread first.
     */
    fun launcherPrefix(context: Context): List<String> {
        cachedLauncherPrefix?.let { return it }
        val prefix = try {
            val p = ProcessBuilder(qjs(context).absolutePath, "-e", "0").redirectErrorStream(true).start()
            p.inputStream.readBytes()
            p.waitFor()
            emptyList()
        } catch (e: IOException) {
            android.util.Log.w("PocketRun", "direct exec refused, using the dynamic linker", e)
            listOf(if (File("/system/bin/linker64").exists()) "/system/bin/linker64" else "/system/bin/linker")
        }
        cachedLauncherPrefix = prefix
        return prefix
    }

    /** Environment for programs started from the editor (KEY=value strings). */
    fun environment(context: Context): Array<String> {
        val env = LinkedHashMap(System.getenv())
        val native = nativeDir(context).absolutePath
        env["HOME"] = homeDir(context).absolutePath
        env["TMPDIR"] = tmpDir(context).absolutePath
        env["TERM"] = "xterm-256color"
        env["COLORTERM"] = "truecolor"
        env["LANG"] = "en_US.UTF-8"
        env["PATH"] = listOf(binDir(context).absolutePath, File(pythonUserBase(context), "bin").absolutePath, "/system/bin", "/system/xbin", env["PATH"])
            .filterNot { it.isNullOrEmpty() }.joinToString(":")
        env["LD_LIBRARY_PATH"] = native
        env["PYTHONHOME"] = pythonHome(context).absolutePath
        env["PYTHONPYCACHEPREFIX"] = File(context.cacheDir, "pycache").absolutePath
        env["PYTHONIOENCODING"] = "utf-8"
        env["PYTHONUTF8"] = "1"
        caBundle(context).takeIf { it.exists() }?.let {
            env["SSL_CERT_FILE"] = it.absolutePath
            env["PIP_CERT"] = it.absolutePath
        }
        // pip: install into the user site, no update nagging, cache in the app's cache folder.
        env["PYTHONUSERBASE"] = pythonUserBase(context).absolutePath
        env["PIP_USER"] = "1"
        env["PIP_DISABLE_PIP_VERSION_CHECK"] = "1"
        env["PIP_NO_WARN_SCRIPT_LOCATION"] = "1"
        env["PIP_CACHE_DIR"] = File(context.cacheDir, "pip").absolutePath
        env["PIP_ROOT_USER_ACTION"] = "ignore"
        if (useAndroidIndex(context)) env["PIP_EXTRA_INDEX_URL"] = ANDROID_INDEX
        env["POCKET_NATIVE_DIR"] = native
        return env.map { (k, v) -> "$k=$v" }.toTypedArray()
    }

    /** ABI of the installed native libraries ("arm64-v8a" or "x86_64"). */
    fun abi(context: Context): String {
        val dir = nativeDir(context).name
        return when {
            dir.contains("x86_64") -> "x86_64"
            dir.contains("arm64") -> "arm64-v8a"
            else -> Build.SUPPORTED_ABIS.firstOrNull { it == "arm64-v8a" || it == "x86_64" } ?: "arm64-v8a"
        }
    }

    private fun versionKey(context: Context): String {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        @Suppress("DEPRECATION")
        val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        return "$code-${info.lastUpdateTime}"
    }

    private fun isCurrent(context: Context, dir: File) =
        File(dir, STAMP).let { it.exists() && it.readText() == versionKey(context) }

    private fun markCurrent(context: Context, dir: File) = File(dir, STAMP).writeText(versionKey(context))

    suspend fun ensurePython(context: Context, log: (String) -> Unit) = withContext(Dispatchers.IO) {
        launcherPrefix(context)
        mutex.withLock {
            val home = pythonHome(context)
            if (isCurrent(context, home)) return@withLock
            log("Python $PYTHON_VERSION 표준 라이브러리를 준비하는 중... (처음 한 번만)")
            home.deleteRecursively()
            val lib = File(home, "lib")
            val versioned = File(lib, "python$PYTHON_VERSION")
            File(versioned, "site-packages").mkdirs()
            copyAsset(context, "runtime/python-stdlib.zip", File(lib, "python${PYTHON_VERSION.replace(".", "")}.zip"))
            val dynload = File(versioned, "lib-dynload")
            unzipAsset(context, "runtime/python-lib-dynload-${abi(context)}.zip", dynload)
            // Newer Android versions may require loaded native code to be read-only.
            dynload.listFiles()?.forEach { it.setReadOnly() }
            writeCaBundle(caBundle(context))
            copyAsset(context, "runtime/$PIP_WHEEL", pipWheel(context))
            markCurrent(context, home)
        }
    }

    /** PEM bundle of the system's trusted CAs, for OpenSSL (Python's ssl module). */
    fun caBundle(context: Context) = File(pythonHome(context), "cacert.pem")

    /**
     * Android names its CA files with OpenSSL's old subject hash, which OpenSSL no longer looks
     * up, so SSL_CERT_DIR cannot point at them. Concatenate them into one file instead.
     */
    private fun writeCaBundle(target: File) {
        val dirs = listOf("/apex/com.android.conscrypt/cacerts", "/system/etc/security/cacerts")
        val dir = dirs.map { File(it) }.firstOrNull { it.isDirectory && !it.list().isNullOrEmpty() } ?: return
        try {
            target.bufferedWriter().use { out ->
                for (f in dir.listFiles().orEmpty().sortedBy { it.name }) {
                    val text = try { f.readText() } catch (e: Exception) { continue }
                    val start = text.indexOf("-----BEGIN CERTIFICATE-----")
                    val end = text.indexOf("-----END CERTIFICATE-----")
                    if (start < 0 || end < 0) continue
                    out.write(text, start, end + "-----END CERTIFICATE-----".length - start)
                    out.write("\n")
                }
            }
        } catch (e: Exception) {
            target.delete()
        }
    }

    /** True once pip is installed in the user site (see [ensurePip]). */
    fun hasPip(context: Context) = File(userSitePackages(context), "pip/__init__.py").exists()

    /**
     * Installs pip from the bundled wheel into the user site on first use, so "python -m pip"
     * works everywhere (shell, programs, the package view). Later pip upgrades stay there.
     */
    suspend fun ensurePip(context: Context, log: (String) -> Unit) = withContext(Dispatchers.IO) {
        ensurePython(context, log)
        mutex.withLock {
            if (hasPip(context)) return@withLock
            log("pip을 설치하는 중... (처음 한 번만)")
            val wheel = pipWheel(context).absolutePath
            // The wheel is a zip on PYTHONPATH, so "python -m pip" imports pip from it.
            val cmd = pythonArgs(context, listOf("-m", "pip", "install", "--user", "--no-index", "--no-deps", "--no-compile", wheel))
            val p = ProcessBuilder(cmd).redirectErrorStream(true).apply {
                environment().clear()
                environment().putAll(environment(context).associate { it.substringBefore('=') to it.substringAfter('=') })
                environment()["PYTHONPATH"] = wheel
            }.start()
            val out = p.inputStream.bufferedReader().readText()
            if (p.waitFor() != 0 || !hasPip(context)) throw IOException("pip을 설치하지 못했어요:\n$out")
        }
    }

    suspend fun ensureJavaScript(context: Context) = withContext(Dispatchers.IO) {
        launcherPrefix(context)
        mutex.withLock {
            val prelude = jsPrelude(context)
            val dir = prelude.parentFile!!
            if (isCurrent(context, dir)) return@withLock
            dir.mkdirs()
            copyAsset(context, "runtime/pocket-prelude.js", prelude)
            markCurrent(context, dir)
        }
    }

    suspend fun ensureJava(context: Context) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val jar = javaBootJar(context)
            val dir = jar.parentFile!!
            if (isCurrent(context, dir)) return@withLock
            dir.deleteRecursively()
            dir.mkdirs()
            copyAsset(context, "runtime/java-boot.jar", jar)
            markCurrent(context, dir)
        }
    }

    suspend fun ensureKotlin(context: Context) = withContext(Dispatchers.IO) {
        ensureJava(context)
        mutex.withLock {
            val dir = kotlinHome(context)
            if (isCurrent(context, dir)) return@withLock
            dir.deleteRecursively()
            dir.mkdirs()
            copyAsset(context, "runtime/kotlin/kotlin-stdlib.jar", File(dir, "kotlin-stdlib.jar"))
            copyAssetDir(context, "runtime/kotlin/plugin-root", File(dir, "plugin-root"))
            markCurrent(context, dir)
        }
    }

    private fun copyAssetDir(context: Context, asset: String, dest: File) {
        val children = context.assets.list(asset).orEmpty()
        if (children.isEmpty()) {
            copyAsset(context, asset, dest)
            return
        }
        dest.mkdirs()
        for (child in children) copyAssetDir(context, "$asset/$child", File(dest, child))
    }

    /**
     * Unpacks headers and builds TinyCC's runtime library (libtcc1.a) with TinyCC itself, the same
     * way TinyCC's own build does.
     */
    suspend fun ensureTcc(context: Context, log: (String) -> Unit) = withContext(Dispatchers.IO) {
        launcherPrefix(context)
        mutex.withLock {
            val dir = tccDir(context)
            if (isCurrent(context, dir)) return@withLock
            log("C 컴파일러(TinyCC)를 준비하는 중... (처음 한 번만)")
            dir.deleteRecursively()
            dir.mkdirs()
            unzipAsset(context, "runtime/tcc-runtime.zip", dir)

            val src = File(dir, "lib-src")
            val obj = File(dir, "obj").apply { mkdirs() }
            val libtcc1Sources = when (abi(context)) {
                "x86_64" -> listOf("libtcc1.c", "stdatomic.c", "atomic.S", "builtin.c", "alloca.S", "alloca-bt.S", "va_list.c", "dsohandle.c")
                else -> listOf("lib-arm64.c", "stdatomic.c", "atomic.S", "builtin.c", "alloca.S", "alloca-bt.S", "armflush.c", "dsohandle.c")
            }
            val separate = listOf("runmain.c", "bt-log.c")
            val tcc = tcc(context).absolutePath
            fun tccRun(vararg args: String) {
                val cmd = launcherPrefix(context) + listOf(tcc, "-B${dir.absolutePath}") + args
                val p = ProcessBuilder(cmd).directory(dir).redirectErrorStream(true).start()
                val out = p.inputStream.bufferedReader().readText()
                if (p.waitFor() != 0) throw IOException("TinyCC 준비 실패: ${args.joinToString(" ")}\n$out")
            }
            for (f in libtcc1Sources + separate) {
                tccRun("-c", File(src, f).absolutePath, "-o", File(obj, f.substringBeforeLast('.') + ".o").absolutePath)
            }
            tccRun("-ar", "rcs", File(dir, "libtcc1.a").absolutePath,
                *libtcc1Sources.map { File(obj, it.substringBeforeLast('.') + ".o").absolutePath }.toTypedArray())
            for (f in separate) {
                val name = f.substringBeforeLast('.') + ".o"
                File(obj, name).copyTo(File(dir, name), overwrite = true)
            }
            // Android has no separate libpthread/librt; empty archives satisfy -pthread and -lrt.
            tccRun("-ar", "rcs", File(dir, "libpthread.a").absolutePath)
            tccRun("-ar", "rcs", File(dir, "librt.a").absolutePath)
            markCurrent(context, dir)
        }
    }

    /** A bin directory with short names for the bundled tools, used by the shell terminal. */
    suspend fun ensureShell(context: Context) = withContext(Dispatchers.IO) {
        val pre = launcherPrefix(context).joinToString("") { "\"$it\" " }
        mutex.withLock {
            val bin = binDir(context)
            val rc = shellRc(context)
            if (isCurrent(context, bin) && rc.exists()) return@withLock
            bin.deleteRecursively()
            bin.mkdirs()
            for ((name, target) in listOf("python" to python(context), "python3" to python(context), "qjs" to qjs(context))) {
                try {
                    android.system.Os.symlink(target.absolutePath, File(bin, name).absolutePath)
                } catch (e: Exception) {
                    // The shell functions in pocketrc.sh still work without the links.
                }
            }
            rc.parentFile?.mkdirs()
            rc.writeText(
                """
                # Pocket Code shell setup
                tcc() { $pre"${tcc(context).absolutePath}" -B"${tccDir(context).absolutePath}" "${'$'}@"; }
                cc() { tcc "${'$'}@"; }
                python() { $pre"${python(context).absolutePath}" "${'$'}@"; }
                python3() { $pre"${python(context).absolutePath}" "${'$'}@"; }
                pip() {
                  [ -f "${userSitePackages(context).absolutePath}/pip/__init__.py" ] ||
                    PYTHONPATH="${pipWheel(context).absolutePath}" python -m pip install -q --user --no-index --no-deps --no-compile "${pipWheel(context).absolutePath}" ||
                    return 1
                  python -m pip "${'$'}@"
                }
                pip3() { pip "${'$'}@"; }
                qjs() { $pre"${qjs(context).absolutePath}" --std "${'$'}@"; }
                node() { qjs "${'$'}@"; }
                PS1='${'$'}PWD ${'$'} '
                """.trimIndent() + "\n",
            )
            markCurrent(context, bin)
        }
    }

    private fun copyAsset(context: Context, asset: String, dest: File) {
        dest.parentFile?.mkdirs()
        context.assets.open(asset).use { input -> dest.outputStream().use { input.copyTo(it) } }
    }

    private fun unzipAsset(context: Context, asset: String, destDir: File) {
        destDir.mkdirs()
        val root = destDir.canonicalPath
        ZipInputStream(context.assets.open(asset).buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val out = File(destDir, entry.name)
                if (!out.canonicalPath.startsWith(root)) throw IOException("Bad zip entry ${entry.name}")
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { zip.copyTo(it) }
                }
            }
        }
    }
}
