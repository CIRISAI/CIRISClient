package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.localization.LocalizationResourceLoader
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlin.test.assertTrue
import kotlin.test.fail

/** A page that stays up while a test reads it, types into it and presses it, by the tags a driver has; in English unless [words] are others. */
internal class DrawnPage(words: LocalizationManager = FirstRunKit.english, content: @Composable () -> Unit) : AutoCloseable {
    /** What is drawn now: each tag with the text it carries. */
    val drawn = mutableMapOf<String, String?>()
    private val places = mutableMapOf<String, FirstRunKit.Box>()
    private val scene: ImageComposeScene
    private var at = 0L

    init {
        TestAutomation.configure(
            onRegister = { tag, x, y, w, h, text ->
                drawn[tag] = text
                places[tag] = FirstRunKit.Box(x, y, w, h, text)
            },
            onUnregister = { drawn.remove(it) },
            onSetScreen = {},
            onClear = { drawn.clear() },
            isEnabled = { true },
        )
        scene = ImageComposeScene(width = 900, height = 2400, density = Density(1f)) {
            FirstRunKit.Themed { CompositionLocalProvider(LocalLocalization provides words, content = content) }
        }
        frames()
    }

    /** A second on the page's own clock: what opens is open. */
    fun frames() = repeat(10) {
        scene.render(at).close()
        at += 100_000_000L
    }

    fun has(tag: String): Boolean = tag in drawn

    fun text(tag: String): String = drawn[tag] ?: fail("$tag is not drawn, or says nothing: ${drawn.keys.sorted()}")

    /** Whether [tag] is drawn within [outer]: a line behind an open form carries the same tag as one in it. */
    fun isInside(tag: String, outer: String): Boolean {
        val (x, y, w, h) = places.getValue(tag)
        val (left, top, width, height) = places.getValue(outer)
        return x >= left && y >= top && x + w <= left + width && y + h <= top + height
    }

    fun canPress(tag: String): Boolean = has(tag) && TestAutomation.hasClickHandler(tag)

    fun press(tag: String) {
        assertTrue(TestAutomation.triggerClick(tag), "$tag cannot be pressed; drawn: ${drawn.keys.sorted()}")
        frames()
    }

    fun type(tag: String, text: String) {
        assertTrue(TestAutomation.hasInputSink(tag), "$tag cannot be typed into; drawn: ${drawn.keys.sorted()}")
        TestAutomation.requestTextInput(tag, text, clearFirst = true)
        frames()
    }

    /** For what comes after a real wait. */
    fun until(tag: String) {
        val end = System.currentTimeMillis() + 10_000
        while (!has(tag)) {
            if (System.currentTimeMillis() > end) fail("$tag never came; drawn: ${drawn.keys.sorted()}")
            Thread.sleep(20)
            frames()
        }
    }

    override fun close() {
        scene.close()
        FirstRunKit.disarm()
    }

    companion object {
        /** For what an English test can't tell: whether a word comes from the bundle or is English typed into the code. */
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
