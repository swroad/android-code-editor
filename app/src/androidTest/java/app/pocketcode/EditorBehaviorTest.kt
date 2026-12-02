package app.pocketcode

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.KeyEvent
import android.view.MotionEvent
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/** Typing behavior and colors of the code editor. */
@RunWith(AndroidJUnit4::class)
class EditorBehaviorTest {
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

    private fun laidOut(e: CodeEditor, w: Int, h: Int) = onMain {
        e.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        e.layout(0, 0, w, h)
    }

    @Test
    fun commentsAreGray() {
        val e = newEditor("t.py", "# a comment here\nx = 1\n")
        onMain { e.setTextSize(24f) }
        laidOut(e, 800, 300)
        Thread.sleep(500)
        val bmp = onMain { Bitmap.createBitmap(800, 300, Bitmap.Config.ARGB_8888).also { e.draw(Canvas(it)) } }
        val left = onMain { e.measureTextRegionOffset() }.toInt()
        val top = onMain { e.getRowTop(0) }
        val bottom = onMain { e.getRowBottom(0) }
        fun near(c: Int, rgb: Int) = abs(Color.red(c) - Color.red(rgb)) + abs(Color.green(c) - Color.green(rgb)) + abs(Color.blue(c) - Color.blue(rgb)) < 30
        var gray = 0
        var green = 0
        for (x in left until 800) for (y in top until bottom) {
            val c = bmp.getPixel(x, y)
            if (near(c, 0x8C8C8C)) gray++
            if (near(c, 0x6A9955)) green++
        }
        assertTrue("no gray comment pixels", gray > 20)
        assertEquals("comment still drawn in VS Code green", 0, green)
    }

    /**
     * A mostly vertical swipe whose finger wobbles sideways must scroll the whole way down, also
     * when the code is scrolled all the way left (Sora picked the direction per move event).
     */
    @Test
    fun verticalSwipesDoNotCatchAtTheLeftEdge() {
        val e = newEditor("long.py", (1..300).joinToString("\n") { "value_$it = $it  # a fairly long line so the code can scroll sideways too" })
        // Touch handling talks to the parent view, so the editor needs one.
        onMain { android.widget.FrameLayout(context).addView(e) }
        laidOut(e, 700, 1000)
        assertEquals(0, onMain { e.offsetX })
        val start = android.os.SystemClock.uptimeMillis()
        var x = 350f
        var y = 900f
        fun send(action: Int, t: Long) = onMain {
            val ev = MotionEvent.obtain(start, start + t, action, x, y, 0)
            e.dispatchTouchEvent(ev)
            ev.recycle()
            e.computeScroll()
        }
        send(MotionEvent.ACTION_DOWN, 0)
        // 50 small steps up; every step also wobbles sideways by more than it moves down.
        for (i in 1..50) {
            x += if (i % 2 == 1) 12f else -10f
            y -= 8f
            send(MotionEvent.ACTION_MOVE, i * 8L)
        }
        send(MotionEvent.ACTION_UP, 51 * 8L)
        onMain { e.computeScroll() }
        val offsetY = onMain { e.offsetY }
        assertTrue("vertical scroll caught: moved $offsetY px of ~400", offsetY >= 300)
        assertEquals("a vertical swipe scrolled sideways", 0, onMain { e.offsetX })
    }

    private fun CodeEditor.pressEnter() = onMain {
        dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
        dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
    }

    @Test
    fun enterIndentsBlocks() {
        val py = newEditor("t.py")
        py.type("if x > 0:")
        py.pressEnter()
        py.type("y = 1")
        py.pressEnter()
        py.type("while True:")
        py.pressEnter()
        py.type("break")
        py.pressEnter()
        py.type("else")
        py.type(":")
        // Typing "else:" leaves the line where it is (no automatic dedent, as in VS Code).
        assertEquals("if x > 0:\n    y = 1\n    while True:\n        break\n    else:", py.content())
        py.pressEnter()
        assertEquals("if x > 0:\n    y = 1\n    while True:\n        break\n    else:\n        ", py.content())

        // Backspace in the indentation removes a whole level at a time.
        py.type("x")
        onMain { py.deleteText() }
        onMain { py.deleteText() }
        assertEquals("if x > 0:\n    y = 1\n    while True:\n        break\n    else:\n    ", py.content())
        onMain { py.deleteText() }
        assertEquals("if x > 0:\n    y = 1\n    while True:\n        break\n    else:\n", py.content())

        val c = newEditor("t.c")
        c.type("struct point ")
        c.type("{")
        assertEquals("struct point {}", c.content())
        c.pressEnter()
        c.type("int x;")
        assertEquals("Enter between braces puts } on its own line", "struct point {\n    int x;\n}", c.content())
    }

    @Test
    fun minimapScrollsTheEditor() {
        val e = newEditor("long.py", (1..600).joinToString("\n") { "line_$it = $it" }) as PocketCodeEditor
        val frame = onMain {
            android.widget.FrameLayout(context).apply {
                addView(e)
                addView(app.pocketcode.editor.MinimapView(context, e), android.widget.FrameLayout.LayoutParams(150, 900, android.view.Gravity.END))
            }
        }
        onMain {
            frame.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY))
            frame.layout(0, 0, 800, 900)
        }
        val map = onMain { frame.getChildAt(1) }
        assertTrue("the map is as tall as the editor for a long file", onMain { map.height } == 900)
        fun touch(action: Int, y: Float) = onMain {
            val ev = MotionEvent.obtain(0, 0, action, 75f, y, 0)
            map.dispatchTouchEvent(ev)
            ev.recycle()
        }
        touch(MotionEvent.ACTION_DOWN, 890f)
        touch(MotionEvent.ACTION_UP, 890f)
        val bottom = onMain { e.offsetY }
        assertTrue("tapping the bottom of the map goes near the end: $bottom of ${onMain { e.scrollMaxY }}", bottom > onMain { e.scrollMaxY } * 0.8)
        touch(MotionEvent.ACTION_DOWN, 5f)
        touch(MotionEvent.ACTION_MOVE, 3f)
        touch(MotionEvent.ACTION_UP, 3f)
        assertTrue("dragging to the top goes back up", onMain { e.offsetY } < onMain { e.scrollMaxY } * 0.1)
    }

    /** Holding Backspace: the keyboard starts asking to delete whole words; only one character goes. */
    @Test
    fun heldBackspaceDeletesOneCharacterAtATime() {
        val e = newEditor("t.py", "print('hello world')")
        val ic = onMain {
            e.setSelection(0, 18) // right after the "d" of "world"
            e.onCreateInputConnection(android.view.inputmethod.EditorInfo())!!
        }
        onMain { ic.deleteSurroundingText(1, 0) }
        assertEquals("print('hello worl')", e.content())
        // Gboard speeding up: "delete the previous 5 characters" right after a delete.
        onMain { ic.deleteSurroundingText(5, 0) }
        assertEquals("print('hello wor')", e.content())
        onMain { ic.deleteSurroundingText(4, 0) }
        assertEquals("print('hello wo')", e.content())
    }

    @Test
    fun stickyScrollIsOffByDefault() {
        val e = newEditor("t.py", "def f():\n    if True:\n        pass\n")
        assertFalse("enclosing block lines stay pinned at the top while scrolling", onMain { e.props.stickyScroll })
    }

    /**
     * A thumb swipe often starts sideways. At the left edge such a swipe must still scroll down:
     * locking it to sideways lost the whole swipe.
     */
    @Test
    fun swipesThatStartSidewaysStillScrollDown() {
        val e = newEditor("long2.py", (1..300).joinToString("\n") { "value_$it = $it  # a fairly long line so the code can scroll sideways too" })
        onMain { android.widget.FrameLayout(context).addView(e) }
        laidOut(e, 700, 1000)
        var total = 0
        repeat(3) { swipe ->
            val start = android.os.SystemClock.uptimeMillis()
            var x = 300f
            var y = 900f
            fun send(action: Int, t: Long) = onMain {
                val ev = MotionEvent.obtain(start, start + t, action, x, y, 0)
                e.dispatchTouchEvent(ev)
                ev.recycle()
                e.computeScroll()
            }
            val before = onMain { e.offsetY }
            send(MotionEvent.ACTION_DOWN, 0)
            // First a clearly sideways (rightward) bit, then up like a thumb arc.
            for (i in 1..4) { x += 12f; y -= 2f; send(MotionEvent.ACTION_MOVE, i * 8L) }
            for (i in 5..40) { x += 1f; y -= 10f; send(MotionEvent.ACTION_MOVE, i * 8L) }
            send(MotionEvent.ACTION_UP, 41 * 8L)
            onMain { e.scroller.forceFinished(true) }
            val moved = onMain { e.offsetY } - before
            assertTrue("swipe ${swipe + 1} did not scroll down (moved $moved px)", moved >= 250)
            total += moved
        }
        assertEquals("a swipe starting sideways at the left edge scrolled sideways", 0, onMain { e.offsetX })
        assertTrue(total > 750)
    }

    /**
     * At the left or right edge only up/down moves, except a swipe towards the free side, which
     * scrolls sideways.
     */
    @Test
    fun edgesOnlyAllowSidewaysTowardsTheFreeSide() {
        val e = newEditor("wide.py", (1..200).joinToString("\n") { "value_$it = $it  # " + "a long comment that runs far to the right ".repeat(4) })
        onMain { android.widget.FrameLayout(context).addView(e) }
        laidOut(e, 700, 1000)
        /** A mostly sideways swipe: [dx] per step, a little up/down wobble. */
        fun swipe(dx: Float) {
            val start = android.os.SystemClock.uptimeMillis()
            var x = 350f
            var y = 500f
            fun send(action: Int, t: Long) = onMain {
                val ev = MotionEvent.obtain(start, start + t, action, x, y, 0)
                e.dispatchTouchEvent(ev)
                ev.recycle()
                e.computeScroll()
            }
            send(MotionEvent.ACTION_DOWN, 0)
            for (i in 1..20) { x += dx; y += if (i % 2 == 0) 3f else -3f; send(MotionEvent.ACTION_MOVE, i * 8L) }
            send(MotionEvent.ACTION_UP, 21 * 8L)
            onMain { e.scroller.forceFinished(true) }
        }
        val maxX = onMain { e.scrollMaxX }
        assertTrue("lines are wider than the screen", maxX > 100)

        // Left edge: pushing further right does nothing sideways; pulling left scrolls.
        swipe(+12f)
        assertEquals(0, onMain { e.offsetX })
        swipe(-12f)
        val moved = onMain { e.offsetX }
        assertTrue("a swipe towards the free side scrolls sideways ($moved px)", moved > 100)

        // Right edge: the same the other way round.
        onMain { e.scroller.startScroll(e.offsetX, e.offsetY, maxX - e.offsetX, 0, 0); e.scroller.abortAnimation() }
        swipe(-12f)
        assertEquals(maxX, onMain { e.offsetX })
        swipe(+12f)
        assertTrue("a swipe away from the right edge scrolls back", onMain { e.offsetX } < maxX - 100)
    }

    @Test
    fun completionIsSmallAndClosesWhenTheCursorMoves() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: IdeViewModel
            lateinit var activity: MainActivity
            scenario.onActivity { activity = it; vm = ViewModelProvider(it)[IdeViewModel::class.java] }
            val deadline = System.currentTimeMillis() + 20_000
            // A scratch file: typing into a sample would change it for the other tests, and
            // Sora offers no completion inside comments (the samples start with one).
            val file = java.io.File(context.cacheDir, "completion-test.py").apply { writeText("x = 1\n") }
            onMain { vm.openEntry(app.pocketcode.files.FsEntry.Local(file)) }
            while (onMain { vm.activeDoc?.name == file.name && vm.activeDoc?.editor?.isShown == true } != true && System.currentTimeMillis() < deadline) Thread.sleep(200)
            val editor = onMain { vm.activeDoc!!.editor!! as PocketCodeEditor }
            val completion = onMain {
                editor.getComponent(io.github.rosemoe.sora.widget.component.EditorAutoCompletion::class.java) as app.pocketcode.editor.PocketCompletion
            }
            Thread.sleep(800) // let the highlighter produce spans
            onMain {
                editor.setSelection(1, 0)
                editor.commitText("pri")
            }
            val until = System.currentTimeMillis() + 10_000
            while (onMain { !completion.isShowing } && System.currentTimeMillis() < until) Thread.sleep(100)
            assertTrue("the completion list did not open", onMain { completion.isShowing })
            val rowHeight = onMain { editor.rowHeight }
            val height = onMain { completion.height }
            assertTrue("list is at most 5 rows of about a line each: $height px, row $rowHeight px", height <= rowHeight * 1.15 * 5 + 2 || height <= 28 * onMain { editor.dpUnit } * 5 + 2)
            assertTrue("list is narrower than the editor", onMain { completion.width < editor.width })

            // Moving the cursor (volume key) closes it.
            onMain { vm.settings.volumeKeysMoveCursor = true }
            onMain {
                activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP))
                activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_VOLUME_UP))
            }
            Thread.sleep(300)
            assertFalse("moving the cursor closes the list", onMain { completion.isShowing })
            onMain { vm.activeDoc?.let { vm.closeDocNow(it) } }
            file.delete()
        }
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
