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
}
