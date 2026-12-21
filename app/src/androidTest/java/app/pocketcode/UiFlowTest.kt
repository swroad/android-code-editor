package app.pocketcode

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.pocketcode.ui.theme.VsThemeId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Drives the real workbench: open a sample, run it from the editor, answer its prompt. */
@RunWith(AndroidJUnit4::class)
class UiFlowTest {
    /** The first start asks where to store files; tests use the default location. */
    @org.junit.Before
    fun skipFirstStartQuestion() {
        PocketApp.instance.settings.baseFolderChosen = true
    }

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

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
            Thread.sleep(200)
        }
        throw AssertionError("timed out waiting for: $what")
    }

    private fun transcript(vm: IdeViewModel): String =
        onMain { vm.runner.activeTab?.session?.emulator?.screen?.transcriptText ?: "" }

    private fun runSample(vm: IdeViewModel, name: String) {
        // The examples folder is unfolded when the app's own folder opens.
        waitUntil("sample $name in the explorer") { onMain { vm.children.values.flatten().any { it.name == name } } }
        val entry = onMain { vm.children.values.flatten().first { it.name == name } }
        onMain { vm.openEntry(entry) }
        waitUntil("editor for $name") { onMain { vm.activeDoc?.name == name && vm.activeDoc?.editor != null } }
        onMain { vm.runActive() }
    }

    @Test
    fun runPythonSampleFromEditor() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: IdeViewModel
            scenario.onActivity { vm = ViewModelProvider(it)[IdeViewModel::class.java] }
            runSample(vm, "hello.py")
            waitUntil("python prompt", 120_000) { transcript(vm).contains("이름을 입력하세요") }
            onMain { vm.runner.sendText("Claude\r") }
            waitUntil("python greeting", 30_000) { transcript(vm).contains("안녕하세요, Claude님!") }
            waitUntil("python exit") { onMain { vm.runner.activeTab?.running == false } }
            assertTrue(transcript(vm), transcript(vm).contains("종료 코드 0"))
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
        }
    }

    @Test
    fun runJavaAndCAndJsSamples() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: IdeViewModel
            scenario.onActivity { vm = ViewModelProvider(it)[IdeViewModel::class.java] }

            runSample(vm, "hello.c")
            waitUntil("C prompt", 120_000) { transcript(vm).contains("두 정수를 입력하세요") }
            onMain { vm.runner.sendText("20 22\r") }
            waitUntil("C result", 30_000) { transcript(vm).contains("20 + 22 = 42") }

            runSample(vm, "hello.js")
            waitUntil("JS prompt", 60_000) { transcript(vm).contains("이름을 입력하세요") }
            onMain { vm.runner.sendText("JS\r") }
            waitUntil("JS result", 30_000) { transcript(vm).contains("1부터 5까지의 합: 15") }

            runSample(vm, "Main.java")
            waitUntil("Java prompt", 180_000) { transcript(vm).contains("학생 수를 입력하세요") }
            onMain { vm.runner.sendText("2\rKim 90\rLee 70\r") }
            waitUntil("Java result", 60_000) { transcript(vm).contains("평균 이상: Kim") }
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
        }
    }

    @Test
    fun runKotlinSample() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: IdeViewModel
            scenario.onActivity { vm = ViewModelProvider(it)[IdeViewModel::class.java] }
            runSample(vm, "hello.kt")
            // The first Kotlin compile loads the whole compiler.
            waitUntil("Kotlin prompt", 300_000) {
                transcript(vm).contains("이름을 입력하세요") || transcript(vm).contains("컴파일 실패") || transcript(vm).contains("오류")
            }
            assertTrue(transcript(vm).replace("\n", " | "), transcript(vm).contains("이름을 입력하세요"))
            onMain { vm.runner.sendText("Kim\r") }
            waitUntil("Kotlin result", 30_000) { transcript(vm).contains("평균 이상: Kim, Park") }
            assertTrue(transcript(vm), transcript(vm).contains("안녕하세요, Kim님!"))
        }
    }

    @Test
    fun shellTerminalAndThemesWork() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: IdeViewModel
            scenario.onActivity { vm = ViewModelProvider(it)[IdeViewModel::class.java] }
            onMain { vm.runner.newShell() }
            waitUntil("shell started", 30_000) { onMain { vm.runner.activeTab?.session?.emulator != null } }
            onMain { vm.runner.sendText("echo SHELL_\$((6*7))\r") }
            waitUntil("shell output", 30_000) { transcript(vm).contains("SHELL_42") }
            for (theme in VsThemeId.entries) {
                onMain { vm.setTheme(theme) }
                Thread.sleep(300)
            }
            onMain { vm.setTheme(VsThemeId.DarkModern) }
            Thread.sleep(500)
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
        }
    }
}
