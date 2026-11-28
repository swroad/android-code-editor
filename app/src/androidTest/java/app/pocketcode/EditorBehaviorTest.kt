package app.pocketcode

import android.view.KeyEvent
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.pocketcode.editor.EditorDocument
import app.pocketcode.editor.EditorFactory
import app.pocketcode.editor.TextMate
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Typing behavior and colors of the code editor. */
@RunWith(AndroidJUnit4::class)
class EditorBehaviorTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    private fun <T> onMain(block: () -> T): T {
        var result: T? = null
        instrumentation.runOnMainSync { result = block() }
        @Suppress("UNCHECKED_CAST")
        return result as T
    }

    private fun newEditor(fileName: String, text: String = ""): CodeEditor {
        TextMate.loadTheme(context, "dark_modern", true)
        val editor = onMain {
            TextMate.setTheme("dark_modern")
            val doc = EditorDocument(null, fileName, text)
            EditorFactory.create(context, doc, PocketApp.instance.settings) {}
        }
        Thread.sleep(800) // let the TextMate analyzer produce spans
        return editor
    }

    private fun CodeEditor.type(s: String) = onMain { commitText(s) }
    private fun CodeEditor.content() = onMain { text.toString() }
    private fun CodeEditor.column() = onMain { cursor.leftColumn }

    @Test
    fun bracketsAndQuotesCloseThemselves() {
        val e = newEditor("t.py")
        e.type("(")
        assertEquals("()", e.content())
        assertEquals(1, e.column())
        e.type("x")
        e.type(")")
        assertEquals("typing ) before ) moves over it", "(x)", e.content())
        assertEquals(3, e.column())
        e.type(" ")
        e.type("[")
        assertEquals("(x) []", e.content())
        onMain { e.deleteText() }
        assertEquals("backspace in an empty pair deletes both", "(x) ", e.content())
        e.type("\"")
        assertEquals("(x) \"\"", e.content())
        e.type("a")
        e.type("\"")
        assertEquals("(x) \"a\"", e.content())
    }

    @Test
    fun bracesCloseInCAndJava() {
        for (name in listOf("t.c", "Main.java", "t.js")) {
            val e = newEditor(name)
            e.type("{")
            assertEquals(name, "{}", e.content())
            e.type("'")
            assertEquals(name, "{''}", e.content())
        }
    }

    @Test
    fun matchingBracketsUseTheTextColorInDarkThemes() {
        val e = newEditor("t.py", "print(1)")
        val scheme = e.colorScheme
        val fg = scheme.getColor(EditorColorScheme.HIGHLIGHTED_DELIMITERS_FOREGROUND)
        assertEquals(scheme.getColor(EditorColorScheme.TEXT_NORMAL), fg)
        val luminance = (((fg shr 16) and 0xFF) + ((fg shr 8) and 0xFF) + (fg and 0xFF)) / 3
        assertTrue("bracket color is too dark: ${Integer.toHexString(fg)}", luminance > 128)
        assertNotEquals(0xdd000000.toInt(), fg)
    }

    @Test
    fun volumeKeysMoveTheCursor() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: IdeViewModel
            lateinit var activity: MainActivity
            scenario.onActivity { activity = it; vm = ViewModelProvider(it)[IdeViewModel::class.java] }
            val deadline = System.currentTimeMillis() + 20_000
            while (onMain { vm.workspace?.let { vm.children[it.key] } } == null && System.currentTimeMillis() < deadline) Thread.sleep(200)
            val entry = onMain { vm.children[vm.workspace!!.key]!!.first { it.name == "hello.py" } }
            onMain { vm.openEntry(entry) }
            while (onMain { vm.activeDoc?.editor?.isShown } != true && System.currentTimeMillis() < deadline) Thread.sleep(200)
            val editor = onMain { vm.activeDoc!!.editor!! }
            onMain { vm.settings.volumeKeysMoveCursor = true; vm.settings.volumeKeysReversed = false; editor.setSelection(0, 0) }
            fun press(code: Int) = onMain {
                activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)) &&
                    activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
            }
            assertTrue(press(KeyEvent.KEYCODE_VOLUME_UP))
            assertTrue(press(KeyEvent.KEYCODE_VOLUME_UP))
            assertEquals(2, onMain { editor.cursor.leftColumn })
            assertTrue(press(KeyEvent.KEYCODE_VOLUME_DOWN))
            assertEquals(1, onMain { editor.cursor.leftColumn })
        }
    }
}
