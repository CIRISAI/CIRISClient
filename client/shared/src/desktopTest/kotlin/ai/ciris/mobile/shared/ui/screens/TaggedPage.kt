package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.use
import kotlin.test.assertTrue

/**
 * A real page drawn without a window, read and pressed through the tags a driver sees. The words are not loaded, so a
 * sentence reads as its key; with `words` the page is drawn in English.
 */
internal class TaggedPage private constructor(private val scene: ImageComposeScene) {

    /** What each tag on the page says, null when it says nothing. */
    val tags: Map<String, String?> get() = registered

    operator fun contains(tag: String) = tag in registered

    /**
     * Reads answer on other threads than the scene's: draw until the page has not changed for a while. A page also stands
     * still while an answer is out, so what comes over a socket or after a delay is waited for by [until].
     */
    fun settle() {
        var last = emptyMap<String, String?>()
        var same = 0
        repeat(200) {
            scene.render().close()
            Thread.sleep(20)
            val now = registered.toMap()
            same = if (now == last) same + 1 else 0
            last = now
            // Longer than a control waits before it says why it is off (REFRESH_REASON_AFTER_MS).
            if (same >= 20) return
        }
    }

    /** Draw until [done], however long the machine takes, then until the page stands still. */
    fun until(awaited: String, done: () -> Boolean) {
        val end = System.currentTimeMillis() + 60_000
        while (!done()) {
            assertTrue(System.currentTimeMillis() < end, "$awaited: it didn't come; drawn: ${registered.keys.sorted()}")
            scene.render().close()
            Thread.sleep(20)
        }
        settle()
    }

    fun press(tag: String) {
        assertTrue(TestAutomation.triggerClick(tag), "$tag can't be pressed; drawn: ${registered.keys.sorted()}")
        settle()
    }

    /** Whether a driver finds something to press at [tag]. */
    fun canPress(tag: String) = TestAutomation.hasClickHandler(tag)

    fun type(tag: String, text: String) {
        assertTrue(TestAutomation.hasInputSink(tag), "$tag takes no text; drawn: ${registered.keys.sorted()}")
        TestAutomation.requestTextInput(tag, text, clearFirst = true)
        settle()
    }

    companion object {
        private val registered = mutableMapOf<String, String?>()

        fun <T> of(width: Int = 900, height: Int = 2600, words: Boolean = false, content: @Composable () -> Unit, read: TaggedPage.() -> T): T {
            registered.clear()
            TestAutomation.configure(
                onRegister = { tag, _, _, _, _, text -> registered[tag] = text },
                onUnregister = { registered.remove(it) },
                onSetScreen = {},
                onClear = { registered.clear() },
                isEnabled = { true },
            )
            try {
                val page: @Composable () -> Unit =
                    if (words) ({ CompositionLocalProvider(LocalLocalization provides FirstRunKit.english) { content() } }) else content
                return ImageComposeScene(width = width, height = height) { page() }.use { scene ->
                    TaggedPage(scene).run { settle(); read() }
                }
            } finally {
                registered.clear()
                TestAutomation.configure(onRegister = { _, _, _, _, _, _ -> }, onUnregister = {}, onSetScreen = {}, onClear = {}, isEnabled = { false })
            }
        }
    }
}
