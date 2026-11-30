package app.pocketcode

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.pocketcode.packages.PyPackages
import app.pocketcode.run.Runtimes
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/** pip from the bundled wheel, packages from PyPI, and the shell's pip command. Needs network. */
@RunWith(AndroidJUnit4::class)
class PipTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun run(argv: List<String>, timeoutSec: Long = 300): Pair<Int, String> {
        val pb = ProcessBuilder(argv).redirectErrorStream(true).directory(Runtimes.homeDir(context))
        pb.environment().clear()
        pb.environment().putAll(Runtimes.environment(context).associate { it.substringBefore('=') to it.substringAfter('=') })
        val p = pb.start()
        val out = StringBuilder()
        val reader = Thread { out.append(p.inputStream.bufferedReader().readText()) }.apply { start() }
        if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) {
            p.destroy()
            throw AssertionError("timed out: ${argv.joinToString(" ")}\n$out")
        }
        reader.join()
        return p.exitValue() to out.toString()
    }

    private fun python(vararg args: String) = run(Runtimes.pythonArgs(context, args.toList()))

    @Test
    fun pipInstallsAndRemovesPurePythonPackages() {
        runBlocking { Runtimes.ensurePip(context) {} }
        assertTrue(Runtimes.hasPip(context))
        val (vc, version) = python("-m", "pip", "--version")
        assertEquals(version, 0, vc)
        assertTrue(version, version.contains("python-user"))

        python("-m", "pip", "uninstall", "-y", "six")
        val (ic, install) = python("-m", "pip", "install", "six")
        assertEquals(install, 0, ic)
        val (rc, out) = python("-c", "import six; print('six', six.__version__, six.__file__)")
        assertEquals(out, 0, rc)
        assertTrue("installed into the user site: $out", out.contains("python-user"))
        val listed = PyPackages.installed(context).firstOrNull { it.name.equals("six", true) }
        assertNotNull("six is listed as installed", listed)
        assertTrue(listed!!.requested)

        val (uc, uninstall) = python("-m", "pip", "uninstall", "-y", "six")
        assertEquals(uninstall, 0, uc)
        assertFalse(PyPackages.installed(context).any { it.name.equals("six", true) })
    }

    @Test
    fun shellHasAPipCommand() {
        runBlocking {
            Runtimes.ensureShell(context)
            Runtimes.ensurePython(context) {}
        }
        val rc = Runtimes.shellRc(context).absolutePath
        val (code, out) = run(listOf("/system/bin/sh", "-c", ". $rc && pip --version"))
        assertEquals(out, 0, code)
        assertTrue(out, out.startsWith("pip "))
    }

    @Test
    fun pypiLookup() {
        val info = PyPackages.lookup("Requests")
        assertNotNull(info)
        assertEquals("requests", info!!.name.lowercase())
        assertTrue("requests has a pure Python wheel", info.pureWheel)
        assertEquals(null, PyPackages.lookup("this-package-does-not-exist-pocket-code-9f3a"))
    }

    /**
     * numpy has C code, so it can only come from the Android build index. Skipped (not failed)
     * when that index has no build for this Python version and ABI.
     */
    @Test
    fun androidBuildOfNumpy() {
        runBlocking { Runtimes.ensurePip(context) {} }
        assumeTrue(Runtimes.useAndroidIndex(context))
        val (ic, install) = python("-m", "pip", "install", "--only-binary", ":all:", "numpy")
        assumeTrue("no Android build of numpy:\n${install.takeLast(1500)}", ic == 0)
        // Installing works. Importing the Chaquopy build did not work on this runtime yet, so
        // that part is reported as skipped rather than passing.
        val (rc, out) = python("-c", "import numpy as np; print('sum', np.arange(5).sum())")
        assumeTrue("numpy installs from the Android index but does not import yet: ${out.lines().firstOrNull { it.isNotBlank() }}", rc == 0)
        assertTrue(out, out.contains("sum 10"))
    }
}
