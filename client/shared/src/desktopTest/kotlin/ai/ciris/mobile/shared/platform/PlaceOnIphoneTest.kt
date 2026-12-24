package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.WordScene
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Where a saved file went, as an iPhone says it (CSD-029 §2.3): a place the person can open, never the path inside the app. */
class PlaceOnIphoneTest {
    private val savedWords = LocalizationHelper.getManager()
    @AfterTest fun wordsBack() = LocalizationHelper.setManager(savedWords)

    @Test
    fun aFolderTheFilesAppListsIsNamedTheWayItListsIt() {
        LocalizationHelper.setManager(FirstRunKit.english)
        assertEquals("Files app › iPhone › CIRIS › ciris-logs.zip", placeOnIphone(true, "iPhone", "CIRIS", "ciris-logs.zip"))
        assertEquals("Files app › iPad › CIRIS › photo (2).jpg", placeOnIphone(true, "iPad", "CIRIS", "photo (2).jpg"))
        // The system's app, not this app's page of the same name.
        LocalizationHelper.setManager(WordScene.wordsIn("de"))
        assertEquals("Dateien-App › iPhone › CIRIS › ciris-logs.zip", placeOnIphone(true, "iPhone", "CIRIS", "ciris-logs.zip"))
    }

    @Test
    fun whereItDoesNotListTheFolderNoSuchPlaceIsPromised() {
        LocalizationHelper.setManager(FirstRunKit.english)
        assertEquals("CIRIS › ciris-logs.zip", placeOnIphone(false, "iPhone", "CIRIS", "ciris-logs.zip"))
    }

    /** iosMain can't run on this machine, so what its two saves answer is read in its source: the words, not the path. */
    @Test
    fun bothSavesOnAnIphoneAnswerInWords() {
        val source = File("src/iosMain/kotlin/ai/ciris/mobile/shared/platform/DebugBundleExport.ios.kt").readText()
        for (save in listOf("saveDebugBundle", "saveFileCopy")) {
            val body = source.substringAfter("actual fun $save(").substringBefore("}.getOrNull()")
            assertTrue("placeInWords(path) else null" in body, save)
            assertFalse(Regex("""\) path else null""").containsMatchIn(body), save)
        }
    }
}
