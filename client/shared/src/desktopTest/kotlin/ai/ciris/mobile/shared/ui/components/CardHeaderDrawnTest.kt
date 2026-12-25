package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.localization.LocalizationResourceLoader
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.WordScene
import ai.ciris.mobile.shared.ui.primitives.WordScene.Companion.NO_SPACES
import ai.ciris.mobile.shared.viewmodels.SUPPORTED_LANGUAGES
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Icon
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The header of a card of the skill studio (CSD-015): its sign, its name, and the arrow that opens it. The signs were not
 * drawn before, and a long name took the whole row: on a phone, with larger text, the arrow had no width at all.
 */
class CardHeaderDrawnTest {
    @BeforeTest fun setUp() = FirstRunKit.arm()
    @AfterTest fun tearDown() = FirstRunKit.disarm()

    @Test
    fun theArrowKeepsItsRoomBesideEveryNameOnAPhone() {
        val names = listOf("card_identity", "card_tools", "req_env", "req_bins", "card_instruct").map { "mobile.skill_$it" }
        val words = LocalizationManager(CoroutineScope(Dispatchers.Default), SecureStorage(), LocalizationResourceLoader()).also {
            runBlocking { it.initialize(); it.preloadLanguages(SUPPORTED_LANGUAGES.map { language -> language.code }) }
        }
        var textSize by mutableStateOf(1f)
        WordScene(328, 2400) {
            FirstRunKit.Themed {
                CompositionLocalProvider(LocalLocalization provides words, LocalDensity provides Density(1f, textSize)) {
                    Column {
                        for (name in names) ExpandableCardHeader(
                            icon = { Icon(CIRISIcons.build, contentDescription = null) }, title = localizedString(name), count = 12,
                            isExpanded = false, onToggle = {}, modifier = Modifier.testable(name),
                        )
                    }
                }
            }
        }.use { page ->
            for (language in SUPPORTED_LANGUAGES.map { it.code }) for (size in listOf(1f, 1.3f, 1.6f, 2f)) {
                words.setTemporaryLanguage(language)
                textSize = size
                page.frames(3)
                val wrong = names.map { page.laid(it).single() }.filter { name ->
                    // The padding and the sign on the left, the arrow and the padding on the right.
                    name.place.left < 16 + 24 + 8 || name.place.right > 328 - 16 - 24 || (language !in NO_SPACES && size <= 1.3f && name.broken().isNotEmpty())
                }
                assertEquals(emptyList(), wrong.map { "$it ${it.broken()}" }, "$language, text at $size")
            }
        }
    }
}
