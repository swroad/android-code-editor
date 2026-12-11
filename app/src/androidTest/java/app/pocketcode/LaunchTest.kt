package app.pocketcode

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The app starts, shows the workbench and survives a few seconds of initialization. */
@RunWith(AndroidJUnit4::class)
class LaunchTest {
    /** The first start asks where to store files; tests use the default location. */
    @org.junit.Before
    fun skipFirstStartQuestion() {
        PocketApp.instance.settings.baseFolderChosen = true
    }

    @Test
    fun mainActivityStarts() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            Thread.sleep(4000)
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
            scenario.onActivity { activity ->
                val vm = androidx.lifecycle.ViewModelProvider(activity)[IdeViewModel::class.java]
                // The sample workspace is opened on first launch.
                assertEquals(true, vm.workspace != null)
            }
        }
    }

    @Test
    fun firstStartAsksWhereToStoreFiles() {
        PocketApp.instance.settings.baseFolderChosen = false
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var vm: IdeViewModel
                scenario.onActivity { vm = androidx.lifecycle.ViewModelProvider(it)[IdeViewModel::class.java] }
                val end = System.currentTimeMillis() + 20_000
                var asked = false
                while (!asked && System.currentTimeMillis() < end) {
                    Thread.sleep(200)
                    scenario.onActivity { asked = vm.dialog == IdeDialog.BaseFolder }
                }
                assertEquals("the folder question is shown on the first start", true, asked)
                scenario.onActivity { vm.dismissBaseFolderPrompt() }
            }
        } finally {
            PocketApp.instance.settings.baseFolderChosen = true
        }
    }

    @Test
    fun fileIconsComeFromVsCodesSetiTheme() {
        val java = app.pocketcode.ui.SetiIcons.iconFor("Main.java", dark = true)!!
        assertEquals(true, java.seti)
        assertEquals(0xE050, java.glyph.code)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFCC3E44), java.color)
        assertEquals(0xE07B, app.pocketcode.ui.SetiIcons.iconFor("hello.py", dark = true)!!.glyph.code)
        assertEquals(0xE00C, app.pocketcode.ui.SetiIcons.iconFor("hello.c", dark = true)!!.glyph.code)
        assertEquals(0xE051, app.pocketcode.ui.SetiIcons.iconFor("hello.js", dark = true)!!.glyph.code)
        // Unknown files get the default file icon.
        assertEquals(0xE023, app.pocketcode.ui.SetiIcons.iconFor("notes.unknownext", dark = true)!!.glyph.code)
    }
}
