package ai.ciris.mobile.shared.localization

import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.viewmodels.SUPPORTED_LANGUAGES
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.util.prefs.Preferences
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Whoever has chosen no language reads the one the device is set to (CSD-080 section 2.5). */
class DeviceLanguageTest {
    private val home = Files.createTempDirectory("device-language").toFile()
    private val kept = Preferences.userRoot().node("ai.ciris.test.device.language")
    private val storage = SecureStorage(home, home) { kept }

    @AfterTest fun gone() { kept.removeNode(); home.deleteRecursively() }

    @Test
    fun the_first_language_of_the_device_that_the_app_speaks() {
        for ((wanted, reads) in listOf(
            listOf("de") to "de", listOf("de-AT") to "de", listOf("pt_BR") to "pt", listOf("PT-br") to "pt",
            listOf("zh-Hans-CN") to "zh", listOf("zh-Hant-TW") to "zh", listOf("cmn-Hans") to "zh",
            listOf("in-ID") to "id", listOf("id") to "id", listOf("sw-KE") to "sw", listOf("pa-Arab-PK") to "pa",
            // One the app doesn't speak is passed over for the next; the order is the person's.
            listOf("nl-NL", "fr-BE", "de") to "fr", listOf("iw", "ar-EG") to "ar", listOf("en-GB", "de") to "en",
            listOf("nl", "sv") to "en", listOf("", "x") to "en", emptyList<String>() to "en",
            // A code that begins like another is another.
            listOf("den") to "en", listOf("fil", "hi") to "hi",
        )) assertEquals(reads, languageFor(wanted), wanted.toString())
        for (l in SUPPORTED_LANGUAGES) assertEquals(l.code, languageFor(listOf(l.code)))
        assertTrue(deviceLanguages().isNotEmpty())
    }

    @Test
    fun it_is_nobodys_choice_and_a_choice_always_wins() = runBlocking<Unit> {
        var device = listOf("de-AT")
        fun words() = LocalizationManager(CoroutineScope(Dispatchers.Default), storage, LocalizationResourceLoader()) { device }
        val first = words().also { it.initialize() }
        assertEquals("de", first.currentLanguage.value); assertEquals("de", first.currentLanguageInfo.value.code)
        assertEquals("Zurück", first.getString("mobile.common_back"))
        assertFalse(first.hasExplicitLanguageSelection.value)
        assertNull(storage.get("ciris_language").getOrNull(), "nothing is saved by it")

        device = listOf("fr"); assertEquals("fr", words().also { it.initialize() }.currentLanguage.value, "the device was set to another")
        storage.save("ciris_language", "ja").getOrThrow()
        val chosen = words().also { it.initialize() }
        assertEquals("ja", chosen.currentLanguage.value); assertTrue(chosen.hasExplicitLanguageSelection.value)
        // What a release before wrote and this one doesn't speak is no language to read in.
        storage.save("ciris_language", "tlh").getOrThrow()
        assertEquals("fr", words().also { it.initialize() }.currentLanguage.value)
    }
}
