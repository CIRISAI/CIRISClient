package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.localization.LocalizationResourceLoader
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.ImageComposeScene
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlin.test.assertTrue
import kotlin.test.fail

/** A page that stays on the screen while a test reads it, types into it and presses it, by the tags a driver has. In English unless told. */
internal class PageOnScreen(words: LocalizationManager = FirstRunKit.english, content: @Composable () -> Unit) : AutoCloseable {
    private val texts = mutableMapOf<String, String?>()
    private val scene: ImageComposeScene
    private var clock = 0L

    init {
        TestAutomation.configure(
            onRegister = { tag, _, _, _, _, text -> texts[tag] = text },
            onUnregister = { texts.remove(it) },
            onSetScreen = {},
            onClear = { texts.clear() },
            isEnabled = { true },
        )
        // Tall, so that nothing of a long page is left out for being below the fold.
        scene = ImageComposeScene(width = 900, height = 3000, density = Density(1f)) {
            FirstRunKit.Themed { CompositionLocalProvider(LocalLocalization provides words, content = content) }
        }
        settle()
    }

    /** One second on the page's own clock: what opens is open, and a reason that waits a moment is said. */
    fun settle() = repeat(10) {
        scene.render(clock).close()
        clock += 100_000_000L
    }

    val tags: Set<String> get() = texts.keys.toSet()

    operator fun contains(tag: String): Boolean = tag in texts

    /** What [tag] says; a test fails when it is not drawn. */
    operator fun get(tag: String): String? = if (tag in texts) texts[tag] else fail("$tag is not drawn: ${tags.sorted()}")

    fun canPress(tag: String): Boolean = tag in texts && TestAutomation.hasClickHandler(tag)

    fun press(tag: String) {
        assertTrue(TestAutomation.triggerClick(tag), "$tag cannot be pressed: ${tags.sorted()}")
        settle()
    }

    fun type(tag: String, text: String) {
        assertTrue(TestAutomation.hasInputSink(tag), "$tag cannot be typed into: ${tags.sorted()}")
        TestAutomation.requestTextInput(tag, text, clearFirst = true)
        settle()
    }

    /** For what comes after a real wait. */
    fun await(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (true) {
            settle()
            if (condition()) return
            if (System.currentTimeMillis() > end) fail("timed out waiting for: $what; drawn: ${tags.sorted()}")
            Thread.sleep(10)
        }
    }

    override fun close() {
        scene.close()
        FirstRunKit.disarm()
    }

    companion object {
        /** Tells a word of the bundle from English that is written in the code. */
        val german: LocalizationManager by lazy {
            LocalizationManager(CoroutineScope(Dispatchers.Default), SecureStorage(), LocalizationResourceLoader()).also {
                runBlocking {
                    it.initialize()
                    it.preloadLanguages(listOf("de"))
                }
                it.setTemporaryLanguage("de")
            }
        }
    }
}
