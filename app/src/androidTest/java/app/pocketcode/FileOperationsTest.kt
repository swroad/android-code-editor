package app.pocketcode

import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.pocketcode.files.FileOps
import app.pocketcode.files.FsEntry
import app.pocketcode.files.StorageAccess
import app.pocketcode.files.Workspace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException

/** Creating, moving and copying files, and the Documents/PocketCode layout. */
@RunWith(AndroidJUnit4::class)
class FileOperationsTest {
    /** The first start asks where to store files; tests use the default location. */
    @org.junit.Before
    fun skipFirstStartQuestion() {
        PocketApp.instance.settings.baseFolderChosen = true
    }

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    private fun <T> onMain(block: () -> T): T {
        var result: T? = null
        instrumentation.runOnMainSync { result = block() }
        @Suppress("UNCHECKED_CAST")
        return result as T
    }

    private fun waitUntil(what: String, timeoutMs: Long = 20_000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (condition()) return
            Thread.sleep(100)
        }
        throw AssertionError("timed out waiting for: $what")
    }

    @Test
    fun moveAndCopyFilesAndFolders() {
        val base = File(context.cacheDir, "fileops-test").apply { deleteRecursively(); mkdirs() }
        val src = File(base, "src").apply { mkdirs() }
        val dst = File(base, "dst").apply { mkdirs() }
        File(src, "a.py").writeText("print(1)")
        File(src, "pkg").mkdirs()
        File(src, "pkg/m.py").writeText("x = 1")

        val moved = FileOps.move(context, FsEntry.Local(File(src, "a.py")), FsEntry.Local(src), FsEntry.Local(dst))
        assertEquals(File(dst, "a.py"), moved.localFile)
        assertEquals("print(1)", File(dst, "a.py").readText())
        assertFalse(File(src, "a.py").exists())

        // Moving to the folder it is already in changes nothing.
        assertEquals(moved, FileOps.move(context, moved, FsEntry.Local(dst), FsEntry.Local(dst)))

        // A folder cannot go inside itself, and existing files are not overwritten.
        assertThrows(IOException::class.java) {
            FileOps.move(context, FsEntry.Local(File(src, "pkg")), FsEntry.Local(src), FsEntry.Local(File(src, "pkg")))
        }
        File(src, "a.py").writeText("other")
        assertThrows(IOException::class.java) {
            FileOps.move(context, FsEntry.Local(File(src, "a.py")), FsEntry.Local(src), FsEntry.Local(dst))
        }
        assertEquals("print(1)", File(dst, "a.py").readText())

        // Whole folders move and copy.
        val pkg = FileOps.move(context, FsEntry.Local(File(src, "pkg")), FsEntry.Local(src), FsEntry.Local(dst))
        assertEquals("x = 1", File(pkg.localFile, "m.py").readText())
        assertEquals("a - 복사본.py", FileOps.copyName(context, FsEntry.Local(dst), "a.py"))
        val copy = FileOps.copy(context, pkg, FsEntry.Local(src), "pkg")
        assertEquals("x = 1", File(copy.localFile, "m.py").readText())
        assertTrue(File(dst, "pkg/m.py").exists())
        base.deleteRecursively()
    }

    @Test
    fun relocateMovesTheWholeFolder() {
        val settings = PocketApp.instance.settings
        val base = File(context.cacheDir, "relocate-test").apply { deleteRecursively(); mkdirs() }
        val old = File(base, "a/PocketCode")
        File(old, "examples").mkdirs()
        File(old, "examples/hello.py").writeText("example")
        File(old, "workspace/sub").mkdirs()
        File(old, "workspace/sub/m.py").writeText("mine")
        File(old, "notes.txt").writeText("notes")

        val new = Workspace.rootIn(File(base, "b"))
        assertEquals(File(base, "b/PocketCode"), new)
        assertEquals("a folder already called PocketCode is used as it is", old, Workspace.rootIn(old))

        val prepared = Workspace.relocate(context, settings, old, new)
        assertEquals("example", File(new, "examples/hello.py").readText())
        assertEquals("mine", File(new, "workspace/sub/m.py").readText())
        assertEquals("notes", File(new, "notes.txt").readText())
        assertFalse("the old folder is gone", old.exists())
        assertEquals(File(new, "workspace/sub/m.py").absolutePath, prepared.remap(File(old, "workspace/sub/m.py").absolutePath))
        assertEquals(new.absolutePath, prepared.remap(old.absolutePath))

        // A new place inside the current folder would move the folder into itself.
        assertThrows(IllegalArgumentException::class.java) {
            Workspace.relocate(context, settings, new, File(new, "inner/PocketCode"))
        }
        base.deleteRecursively()
    }

    @Test
    fun oldInternalWorkspaceMovesIntoTheNewLayout() {
        // CI runs without "all files access", so the root is the app-internal fallback.
        assumeFalse(StorageAccess.hasAllFilesAccess(context))
        val settings = PocketApp.instance.settings
        val legacy = Workspace.legacyInternal(context).apply { mkdirs() }
        context.assets.open("samples/hello.py").use { input -> File(legacy, "hello.py").outputStream().use { input.copyTo(it) } }
        File(legacy, "mine.py").writeText("print('mine')")
        File(legacy, "lib").mkdirs()
        File(legacy, "lib/util.c").writeText("int x;")

        val prepared = Workspace.prepare(context, settings)
        val root = Workspace.internalRoot(context)
        assertEquals(root, prepared.root)
        assertTrue(File(root, "examples/hello.py").isFile)
        assertEquals("print('mine')", File(root, "workspace/mine.py").readText())
        assertEquals("int x;", File(root, "workspace/lib/util.c").readText())
        assertFalse("the old folder is gone", legacy.exists())
        assertEquals(File(root, "workspace/mine.py").absolutePath, prepared.remap(File(legacy, "mine.py").absolutePath))
        assertEquals(File(root, "examples/hello.py").absolutePath, prepared.remap(File(legacy, "hello.py").absolutePath))
        File(root, "workspace/mine.py").delete()
        File(root, "workspace/lib").deleteRecursively()
    }

    @Test
    fun newFileGoesIntoWorkspaceAndMovedTabsFollow() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: IdeViewModel
            scenario.onActivity { vm = ViewModelProvider(it)[IdeViewModel::class.java] }
            waitUntil("workspace") { onMain { vm.workspace?.let { vm.children[it.key] } != null } }
            val root = Workspace.root(context)
            onMain { vm.openDefaultWorkspace() }
            waitUntil("default workspace") { onMain { vm.workspace?.localFile?.absolutePath == root.absolutePath } }
            val userDir = Workspace.userDir(root)
            File(userDir, "made-here.py").delete()
            File(userDir, "sub").deleteRecursively()

            // "New file" without a folder picked creates the file in PocketCode/workspace right away.
            onMain { vm.newFileIn(null) }
            val dialog = onMain { vm.dialog } as IdeDialog.NameInput
            assertTrue(dialog.message.orEmpty(), dialog.message.orEmpty().endsWith("PocketCode/workspace"))
            onMain { vm.dialog = null; dialog.onConfirm("made-here.py") }
            val created = File(userDir, "made-here.py")
            waitUntil("file on disk and open") { created.isFile && onMain { vm.activeDoc?.entry?.localFile == created } }
            waitUntil("file in the explorer") {
                onMain { vm.children[FsEntry.Local(userDir).key].orEmpty().any { it.name == "made-here.py" } }
            }

            // Type something, then move it into a sub folder: the edit is saved and the tab follows.
            val doc = onMain { vm.activeDoc!! }
            waitUntil("editor") { onMain { doc.editor != null } }
            onMain { doc.editor!!.commitText("print('moved')") }
            File(userDir, "sub").mkdirs()
            onMain { vm.moveEntry(FsEntry.Local(created), FsEntry.Local(userDir), FsEntry.Local(File(userDir, "sub"))) }
            val target = File(userDir, "sub/made-here.py")
            waitUntil("moved") { target.isFile && !created.exists() }
            waitUntil("tab follows") { onMain { doc.entry?.localFile == target } }
            assertEquals("print('moved')", target.readText())
            assertTrue(onMain { vm.settings.openTabs.contains(FsEntry.Local(target).key) })

            onMain { vm.closeDocNow(doc) }
            File(userDir, "sub").deleteRecursively()
        }
    }
}
