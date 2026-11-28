package app.pocketcode

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.KeyEvent
import android.view.View
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.pocketcode.editor.EditorDocument
import app.pocketcode.editor.EditorFactory
import app.pocketcode.editor.PocketCodeEditor
import app.pocketcode.editor.TextMate
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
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

    /**
     * The bracket pair next to the cursor gets a box behind it, but the bracket glyphs themselves
     * must look the same as without the highlight (Sora drew them again in bold on top).
     */
    @Test
    fun matchingBracketsAreNotDrawnBold() {
        val e = newEditor("t.py", "x = (1)\n") as PocketCodeEditor
        val w = 800
        val h = 300
        onMain {
            e.setTextSize(28f) // big glyphs, so the inside of the box has plenty of pixels to compare
            e.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            e.layout(0, 0, w, h)
            e.isCursorAnimationEnabled = false
            e.setCursorBlinkPeriod(0) // keep the cursor the same in both pictures
            e.setSelection(0, 5) // right after "("
        }
        val deadline = System.currentTimeMillis() + 10_000
        while (onMain { e.foundBracketPair() } == null && System.currentTimeMillis() < deadline) Thread.sleep(100)
        val pair = onMain { e.foundBracketPair() }
        assertNotNull("no bracket pair found next to the cursor", pair)

        fun render(highlight: Boolean): Bitmap = onMain {
            e.props.highlightMatchingDelimiters = highlight
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            e.draw(Canvas(bmp))
            bmp
        }
        val plain = render(false)
        val marked = render(true)
        onMain { e.props.highlightMatchingDelimiters = true }

        // Box around the "(" glyph: from its left edge to the next character, the first row.
        val layout = onMain { e.layout }
        val left = onMain { e.measureTextRegionOffset() - e.offsetX + layout.getCharLayoutOffset(0, 4)[1] }.toInt()
        val right = onMain { e.measureTextRegionOffset() - e.offsetX + layout.getCharLayoutOffset(0, 5)[1] }.toInt()
        val top = onMain { e.getRowTop(0) - e.offsetY }
        val bottom = onMain { e.getRowBottom(0) - e.offsetY }
        // Only the inside of the box: its border is drawn in a light gray (#888888) and would count as ink.
        val inset = kotlin.math.ceil(onMain { e.dpUnit }).toInt() + 1
        fun inkPixels(b: Bitmap): Int {
            var n = 0
            for (x in left + inset until right - inset) for (y in top + inset until bottom - inset) {
                val c = b.getPixel(x, y)
                // Light pixels are the glyph; the dark theme's background and the box stay dark.
                if (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c) > 110) n++
            }
            return n
        }
        val before = inkPixels(plain)
        val after = inkPixels(marked)
        assertTrue("bracket glyph not found ($before px)", before > 5)
        assertTrue("highlighted bracket is drawn thicker: $before px plain, $after px highlighted", after <= before * 1.1 + 2)
        var changed = 0
        for (x in left until right) for (y in top until bottom) if (plain.getPixel(x, y) != marked.getPixel(x, y)) changed++
        assertTrue("the matching bracket is not marked at all", changed > 0)
    }

    @Test
    fun volumeKeysMoveTheCursor() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: IdeViewModel
            lateinit var activity: MainActivity
            scenario.onActivity { activity = it; vm = ViewModelProvider(it)[IdeViewModel::class.java] }
            val deadline = System.currentTimeMillis() + 20_000
            while (onMain { vm.children.values.flatten().none { it.name == "hello.py" } } && System.currentTimeMillis() < deadline) Thread.sleep(200)
            val entry = onMain { vm.children.values.flatten().first { it.name == "hello.py" } }
            onMain { vm.openEntry(entry) }
            while (onMain { vm.activeDoc?.editor?.isShown } != true && System.currentTimeMillis() < deadline) Thread.sleep(200)
            val editor = onMain { vm.activeDoc!!.editor!! }
            onMain { vm.settings.volumeKeysMoveCursor = true; vm.settings.volumeKeysReversed = false; editor.setSelection(0, 0) }
            fun press(code: Int) = onMain {
                activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)) &&
                    activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
            }
            // Volume down moves forward (right), volume up moves back (left).
            assertTrue(press(KeyEvent.KEYCODE_VOLUME_DOWN))
            assertTrue(press(KeyEvent.KEYCODE_VOLUME_DOWN))
            assertEquals(2, onMain { editor.cursor.leftColumn })
            assertTrue(press(KeyEvent.KEYCODE_VOLUME_UP))
            assertEquals(1, onMain { editor.cursor.leftColumn })
        }
    }
}
