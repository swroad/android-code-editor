package app.pocketcode

import app.pocketcode.editor.LanguageId
import app.pocketcode.files.Workspace
import app.pocketcode.ui.Codicon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.nio.file.Files

class WorkspaceLogicTest {
    @Test
    fun remapFollowsMovedFilesAndFolders() {
        val p = Workspace.Prepared(
            File("/root"),
            mapOf(
                "/data/files/workspace" to "/sd/Documents/PocketCode/workspace",
                "/data/files/workspace/hello.py" to "/sd/Documents/PocketCode/examples/hello.py",
                "/data/files/workspace/lib" to "/sd/Documents/PocketCode/workspace/lib (2)",
            ),
        )
        assertEquals("/sd/Documents/PocketCode/examples/hello.py", p.remap("/data/files/workspace/hello.py"))
        assertEquals("/sd/Documents/PocketCode/workspace/mine.py", p.remap("/data/files/workspace/mine.py"))
        assertEquals("/sd/Documents/PocketCode/workspace/lib (2)/a.c", p.remap("/data/files/workspace/lib/a.c"))
        assertEquals("/sd/Documents/PocketCode/workspace", p.remap("/data/files/workspace"))
        // Only whole path segments match.
        assertEquals("/data/files/workspace2/x", p.remap("/data/files/workspace2/x"))
        assertEquals("/elsewhere/a.py", p.remap("/elsewhere/a.py"))
    }

    @Test
    fun uniqueFileAddsANumber() {
        val dir = Files.createTempDirectory("ws").toFile()
        File(dir, "a.py").writeText("1")
        assertEquals("a (2).py", Workspace.uniqueFile(dir, "a.py").name)
        File(dir, "a (2).py").writeText("2")
        assertEquals("a (3).py", Workspace.uniqueFile(dir, "a.py").name)
        assertEquals("Makefile (2)", run { File(dir, "Makefile").writeText(""); Workspace.uniqueFile(dir, "Makefile").name })
        dir.deleteRecursively()
    }

    @Test
    fun fileIcons() {
        assertEquals("C", LanguageId.iconFor("main.c").label)
        assertEquals("C", LanguageId.iconFor("util.h").label)
        assertEquals("JS", LanguageId.iconFor("script.js").label)
        assertEquals("JS", LanguageId.iconFor("mod.mjs").label)
        assertEquals("J", LanguageId.iconFor("Main.java").label)
        // HTML takes the document-with-brackets icon C used to have.
        val html = LanguageId.iconFor("index.html")
        assertNull(html.label)
        assertEquals(Codicon.FILE_CODE, html.glyph)
        assertNull(LanguageId.iconFor("hello.py").label)
        assertEquals(Codicon.PYTHON, LanguageId.iconFor("hello.py").glyph)
    }
}
