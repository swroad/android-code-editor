import java.net.URI
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

buildscript {
    repositories { mavenCentral() }
    dependencies { classpath("org.ow2.asm:asm-commons:9.8") }
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// ABIs to build. CI's emulator job passes -Ppocket.abis=x86_64 to skip the arm64 native build.
val appAbis = providers.gradleProperty("pocket.abis").orNull
    ?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }
    ?: listOf("arm64-v8a", "x86_64")
val pythonVersion = "3.13"
val ndkVersionUsed = "29.0.14206865"

android {
    namespace = "app.pocketcode"
    compileSdk = 36
    ndkVersion = ndkVersionUsed

    defaultConfig {
        applicationId = "app.pocketcode"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            abiFilters += appAbis
        }
        externalNativeBuild {
            cmake {
                arguments += listOf(
                    "-DPY_RUNTIME_DIR=${layout.buildDirectory.dir("pyruntime").get().asFile.absolutePath}",
                    "-DPY_VERSION=$pythonVersion",
                    "-DANDROID_STL=none",
                )
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
        }
    }

    signingConfigs {
        // A fixed development key so that every build (local or CI) can be installed over the last one.
        // It is not a secret; replace it with your own key before publishing the app anywhere.
        create("dev") {
            storeFile = file("pocketcode-dev.keystore")
            storePassword = "android"
            keyAlias = "pocketcode"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            signingConfig = signingConfigs.getByName("dev")
        }
        release {
            // Code shrinking is off: ECJ and D8 run on the device and rely on reflection.
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("dev")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
        buildConfig = true
        aidl = true
    }

    packaging {
        jniLibs {
            // Native executables (python, tcc, qjs) must exist as real files in nativeLibraryDir.
            useLegacyPackaging = true
        }
        resources {
            // The Kotlin compiler jar carries copies of kotlin-stdlib's builtins metadata and some services.
            pickFirsts += listOf("**/*.kotlin_builtins", "META-INF/*.kotlin_module")
            excludes += listOf(
                "META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA",
                "META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/DEPENDENCIES",
                "META-INF/eclipse.inf", "META-INF/versions/**", "about.html", "about_files/**",
                "plugin.properties", "plugin.xml",
            )
        }
    }

    androidResources {
        // Keep runtime archives uncompressed-friendly; zip files inside assets are already compressed.
        noCompress += listOf("zip", "jar")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// ---------------------------------------------------------------------------------------------
// Bundled runtimes
// ---------------------------------------------------------------------------------------------

val pythonTarget: Configuration by configurations.creating {
    isTransitive = false
    isCanBeConsumed = false
}

dependencies {
    pythonTarget("com.chaquo.python:target:${libs.versions.pythonTarget.get()}:arm64-v8a@zip")
    pythonTarget("com.chaquo.python:target:${libs.versions.pythonTarget.get()}:x86_64@zip")
    pythonTarget("com.chaquo.python:target:${libs.versions.pythonTarget.get()}:stdlib-pyc@zip")
}

fun zipDirectory(dir: File, zip: File, prefix: String = "") {
    zip.parentFile.mkdirs()
    ZipOutputStream(zip.outputStream().buffered()).use { out ->
        dir.walkTopDown().filter { it.isFile }.sortedBy { it.path }.forEach { f ->
            val name = prefix + f.relativeTo(dir).invariantSeparatorsPath
            out.putNextEntry(ZipEntry(name).apply { time = 0L })
            f.inputStream().use { it.copyTo(out) }
            out.closeEntry()
        }
    }
}

/** Unpacks the CPython runtime (built for Android by the Chaquopy project) for packaging and for the native build. */
val preparePythonRuntime by tasks.registering {
    val targets = pythonTarget
    val pyDir = layout.buildDirectory.dir("pyruntime")
    inputs.files(targets)
    outputs.dir(pyDir)
    doLast {
        val root = pyDir.get().asFile
        root.deleteRecursively()
        targets.resolvedConfiguration.resolvedArtifacts.forEach { art ->
            val classifier = art.classifier ?: return@forEach
            val dest = File(root, classifier)
            project.copy {
                from(project.zipTree(art.file))
                into(dest)
            }
        }
    }
}

abstract class GeneratedDirTask : DefaultTask() {
    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty
}

/** jniLibs: libpython3.x.so and the OpenSSL/SQLite libraries it needs. */
val pythonJniLibs by tasks.registering(GeneratedDirTask::class) {
    dependsOn(preparePythonRuntime)
    val pyDir = layout.buildDirectory.dir("pyruntime")
    inputs.dir(pyDir)
    inputs.property("abis", appAbis)
    outputDir.set(layout.buildDirectory.dir("generated/pocket/jniLibs"))
    doLast {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        appAbis.forEach { abi ->
            val src = pyDir.get().dir("$abi/jniLibs/$abi").asFile
            project.copy {
                from(src)
                into(File(out, abi))
            }
        }
    }
}

// pip is not part of the Android Python build; its wheel can run straight from the file
// ("python pip.whl/pip install ...") and installs itself into the user's site-packages.
val pipVersion = "26.3"
val pipSha256 = "f3b60b20ffaadd4415ed7957212a38ac63fa4c5fa375bd0f4a797777940fad13"

val downloadPip by tasks.registering {
    val wheel = layout.buildDirectory.file("pip/pip-$pipVersion-py3-none-any.whl")
    inputs.property("sha256", pipSha256)
    outputs.file(wheel)
    doLast {
        val file = wheel.get().asFile
        fun sha256(f: File) = MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) }
        if (file.exists() && sha256(file) == pipSha256) return@doLast
        file.parentFile.mkdirs()
        val url = URI("https://files.pythonhosted.org/packages/py3/p/pip/pip-$pipVersion-py3-none-any.whl").toURL()
        url.openStream().use { input -> file.outputStream().use { input.copyTo(it) } }
        check(sha256(file) == pipSha256) { "pip wheel checksum mismatch" }
    }
}

// The Kotlin standard library jar (the class path when compiling on the device) and the compiler
// jar (its META-INF/extensions/compiler.xml becomes the compiler's plugin root).
val kotlinStdlibJar by configurations.creating
val kotlinCompilerJar by configurations.creating

/**
 * The Kotlin compiler is written for a desktop JVM. A few of its classes refer to desktop-only
 * Java APIs (java.lang.management for timing, java.awt/javax.swing for IntelliJ's UI-thread
 * checks, java.beans.Introspector, javax.management). Android has none of these, and apps cannot
 * add classes in java.*, so the references are rewritten to small stand-ins in app.pocketcode.kshim.
 */
val relocatedKotlinCompiler = layout.buildDirectory.file("kotlinc/kotlin-compiler-android.jar")
val relocateKotlinCompiler by tasks.registering {
    val input = kotlinCompilerJar
    val output = relocatedKotlinCompiler
    inputs.files(input)
    outputs.file(output)
    doLast {
        val prefixes = listOf(
            "java/lang/management/" to "app/pocketcode/kshim/management/",
            "java/awt/" to "app/pocketcode/kshim/awt/",
            "javax/swing/" to "app/pocketcode/kshim/swing/",
            "java/beans/Introspector" to "app/pocketcode/kshim/beans/Introspector",
            "javax/management/" to "app/pocketcode/kshim/jmx/",
        )
        // Whole classes replaced by Android versions with the same methods.
        val classes = mapOf(
            // IntelliJ's sun.misc.Unsafe wrapper looks up methods Android's Unsafe lacks.
            "org/jetbrains/kotlin/com/intellij/util/containers/Unsafe" to "app/pocketcode/kshim/IntellijUnsafe",
        )
        val remapper = object : org.objectweb.asm.commons.Remapper() {
            override fun map(internalName: String): String {
                classes[internalName]?.let { return it }
                for ((from, to) in prefixes) if (internalName.startsWith(from)) return to + internalName.removePrefix(from)
                return internalName
            }
        }
        val out = output.get().asFile
        out.parentFile.mkdirs()
        ZipFile(input.singleFile).use { zin ->
            ZipOutputStream(out.outputStream().buffered()).use { zout ->
                for (e in zin.entries().asSequence()) {
                    // Replaced classes are left out; the app has its own under the new name.
                    if (e.isDirectory || e.name.removeSuffix(".class") in classes) continue
                    var bytes = zin.getInputStream(e).use { it.readBytes() }
                    if (e.name.endsWith(".class")) {
                        val reader = org.objectweb.asm.ClassReader(bytes)
                        val writer = org.objectweb.asm.ClassWriter(0)
                        reader.accept(org.objectweb.asm.commons.ClassRemapper(writer, remapper), 0)
                        bytes = writer.toByteArray()
                    }
                    zout.putNextEntry(ZipEntry(e.name).apply { time = 0L })
                    zout.write(bytes)
                    zout.closeEntry()
                }
            }
        }
    }
}

/** assets: Python standard library, pip, TinyCC headers/runtime sources, Java boot class path, Kotlin. */
val runtimeAssets by tasks.registering(GeneratedDirTask::class) {
    dependsOn(preparePythonRuntime, downloadPip)
    val stdlibFiles = kotlinStdlibJar
    val compilerFiles = kotlinCompilerJar
    inputs.files(stdlibFiles)
    inputs.files(compilerFiles)
    val pipWheelFile = layout.buildDirectory.file("pip/pip-$pipVersion-py3-none-any.whl")
    inputs.file(pipWheelFile)
    val pyDir = layout.buildDirectory.dir("pyruntime")
    val tccSrc = rootProject.layout.projectDirectory.dir("third_party/tinycc")
    val stubsDir = layout.projectDirectory.dir("stubs")
    val sdkDirProvider = androidComponents.sdkComponents.sdkDirectory
    val compileSdkVersion = android.compileSdk
    inputs.dir(pyDir)
    inputs.dir(tccSrc)
    inputs.dir(stubsDir)
    inputs.property("abis", appAbis)
    outputDir.set(layout.buildDirectory.dir("generated/pocket/assets"))
    doLast {
        val sdkDir = sdkDirProvider.get().asFile
        val out = outputDir.get().asFile
        out.deleteRecursively()
        val runtime = File(out, "runtime")
        runtime.mkdirs()

        // --- Python ---
        val stdlib = pyDir.get().dir("stdlib-pyc").asFile
        zipDirectory(stdlib, File(runtime, "python-stdlib.zip"))
        appAbis.forEach { abi ->
            zipDirectory(pyDir.get().dir("$abi/lib-dynload/$abi").asFile, File(runtime, "python-lib-dynload-$abi.zip"))
        }
        // pip checks the wheel's file name, so keep the standard "name-version-tags.whl" form.
        pipWheelFile.get().asFile.copyTo(File(runtime, "pip-$pipVersion-py3-none-any.whl"), overwrite = true)

        // --- Kotlin: standard library and the compiler's extension descriptors ---
        val kotlinDir = File(runtime, "kotlin").apply { mkdirs() }
        stdlibFiles.singleFile.copyTo(File(kotlinDir, "kotlin-stdlib.jar"), overwrite = true)
        ZipFile(compilerFiles.singleFile).use { zip ->
            zip.entries().asSequence().filter { !it.isDirectory && it.name.startsWith("META-INF/extensions/") }.forEach { e ->
                val dest = File(kotlinDir, "plugin-root/" + e.name)
                dest.parentFile.mkdirs()
                zip.getInputStream(e).use { input -> dest.outputStream().use { input.copyTo(it) } }
            }
        }

        // --- TinyCC: compiler headers, runtime library sources and bionic headers from the NDK ---
        val ndkSysroot = File(sdkDir, "ndk/$ndkVersionUsed/toolchains/llvm/prebuilt").listFiles()!!
            .first().resolve("sysroot/usr/include")
        val tccStage = temporaryDir.resolve("tcc")
        tccStage.deleteRecursively()
        project.copy {
            from(tccSrc.dir("include"))
            into(tccStage.resolve("include"))
        }
        project.copy {
            from(tccSrc.dir("lib")) {
                include("*.c", "*.S")
                exclude("bcheck.c", "bt-exe.c", "bt-dll.c", "tcov.c")
            }
            into(tccStage.resolve("lib-src"))
        }
        val skipTop = setOf(
            // android/ stays: libc headers include android/api-level.h and android/versioning.h.
            "c++", "EGL", "GLES", "GLES2", "GLES3", "KHR", "OMXAL", "SLES", "aaudio", "amidi",
            "camera", "media", "vulkan", "rdma", "scsi", "sound", "drm", "mtd", "misc", "video", "xen",
            "i686-linux-android", "arm-linux-androideabi", "riscv64-linux-android", "jni.h", "libunwind.h",
            "__libunwind_config.h", "unwind.h",
        )
        project.copy {
            from(ndkSysroot) {
                exclude { el -> el.relativePath.segments.firstOrNull() in skipTop }
            }
            into(tccStage.resolve("sysroot/include"))
        }
        zipDirectory(tccStage, File(runtime, "tcc-runtime.zip"))

        // --- Java: java.* and javax.* class stubs from android.jar plus compile-time-only stubs ---
        val androidJar = File(sdkDir, "platforms/android-${compileSdkVersion}/android.jar")
        val stubClasses = temporaryDir.resolve("stub-classes")
        stubClasses.deleteRecursively(); stubClasses.mkdirs()
        val javaHome = System.getProperty("java.home")
        val javac = File(javaHome, "bin/javac").takeIf { it.exists() } ?: File(javaHome, "bin/javac.exe")
        val stubSources = stubsDir.asFile.walkTopDown().filter { it.extension == "java" }.map { it.absolutePath }.toList()
        val javacCmd = listOf(javac.absolutePath, "--release", "17", "--patch-module", "java.base=${stubsDir.asFile}",
            "-d", stubClasses.absolutePath) + stubSources
        val proc = ProcessBuilder(javacCmd).redirectErrorStream(true).start()
        val javacOutput = proc.inputStream.bufferedReader().readText()
        check(proc.waitFor() == 0) { "Compiling the Java boot stubs failed:\n$javacOutput" }
        val bootJar = File(runtime, "java-boot.jar")
        ZipOutputStream(bootJar.outputStream().buffered()).use { zout ->
            val seen = HashSet<String>()
            ZipFile(androidJar).use { zin ->
                zin.entries().asSequence()
                    .filter { !it.isDirectory && it.name.endsWith(".class") && (it.name.startsWith("java/") || it.name.startsWith("javax/")) }
                    .forEach { e ->
                        seen += e.name
                        zout.putNextEntry(ZipEntry(e.name).apply { time = 0L })
                        zin.getInputStream(e).use { it.copyTo(zout) }
                        zout.closeEntry()
                    }
            }
            stubClasses.walkTopDown().filter { it.isFile }.forEach { f ->
                val name = f.relativeTo(stubClasses).invariantSeparatorsPath
                if (seen.add(name)) {
                    zout.putNextEntry(ZipEntry(name).apply { time = 0L })
                    f.inputStream().use { it.copyTo(zout) }
                    zout.closeEntry()
                }
            }
        }
    }
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(runtimeAssets, GeneratedDirTask::outputDir)
        variant.sources.jniLibs?.addGeneratedSourceDirectory(pythonJniLibs, GeneratedDirTask::outputDir)
    }
}

// JavaCompilerTest compiles against the generated java-boot.jar.
tasks.withType<Test>().configureEach {
    dependsOn(runtimeAssets)
}

// The native build links the Python launcher against libpython, so unpack it first.
tasks.configureEach {
    if (name.startsWith("configureCMake") || name.startsWith("buildCMake") || name.startsWith("generateJsonModel")) {
        dependsOn(preparePythonRuntime)
    }
}

dependencies {
    implementation(project(":terminal-view"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.documentfile)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(platform(libs.sora.bom))
    implementation(libs.sora.editor)
    implementation(libs.sora.language.textmate)

    implementation(libs.ecj)
    implementation(libs.r8)
    // Kotlin programs are compiled on the device with the same compiler version the app uses.
    // The compiler jar is used after relocateKotlinCompiler rewrote its desktop-only references.
    implementation(files(relocatedKotlinCompiler).builtBy(relocateKotlinCompiler))
    implementation("org.jetbrains.kotlin:kotlin-script-runtime:${libs.versions.kotlin.get()}")
    implementation("org.jetbrains.kotlin:kotlin-reflect:${libs.versions.kotlin.get()}")
    implementation("org.jetbrains.kotlin:kotlin-daemon-embeddable:${libs.versions.kotlin.get()}")
    // StAX: the compiler reads its compiler.xml with Aalto, which needs the javax.xml.stream API.
    implementation("javax.xml.stream:stax-api:1.0-2")
    kotlinStdlibJar(libs.kotlin.stdlib) { isTransitive = false }
    kotlinCompilerJar(libs.kotlin.compiler.embeddable) { isTransitive = false }

    coreLibraryDesugaring(libs.desugar.jdk.libs)

    testImplementation(libs.junit)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.junit)
}
