package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.RefusedText
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.runBlocking
import java.util.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * **What the record draws** (CSD-071, CIRISClient#726, #700): one state, in words; a count only of what was listed; the
 * next page under the rows, whatever came of it; the hash chain only beside what this read found of it; and every word
 * in the reader's language, the time by their own clock.
 */
class AuditDrawnTest {

    private val zone = TimeZone.getDefault()

    @BeforeTest fun arm() { FirstRunKit.arm(); TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo")) }

    @AfterTest fun disarm() { TimeZone.setDefault(zone); en.setTemporaryLanguage("en"); FirstRunKit.disarm() }

    private val pressed = mutableListOf<String>()
    private val en get() = FirstRunKit.english

    /** What the page is given; a test changes it while the page is drawn. */
    private lateinit var given: MutableState<AuditScreenState>

    private fun entry(id: String, outcome: String = "success") = AuditEntryData(
        id = id, action = "AuditEventType.HANDLER_ACTION_SPEAK", actor = "agent", timestamp = "2026-09-04T11:02:19+00:00", outcome = outcome,
        context = listOf(AuditContextLine("audit_description", "Said hello"), AuditContextLine("audit_parameters", "\n  channel: api")),
    )
    private val listed = AuditScreenState(entries = listOf(entry("a"), entry("b", "failure")), listed = true, totalEntries = 2)
    private val more = listed.copy(hasMore = true, totalEntries = 250)

    /** Draws until [tag] is there: Refresh says why a moment after the read went out, by the clock and not by frames. */
    private fun FirstRunKit.Scene.until(tag: String) {
        var n = 0
        while (tag !in FirstRunKit.registered) { check(n++ < 300) { "$tag was never drawn" }; frames(1); Thread.sleep(10) }
    }

    private fun FirstRunKit.Scene.press(tag: String) { TestAutomation.triggerClick(tag); frames(4) }

    /** The page's tags and their texts; [act] presses, and what it did stands in [pressed]. */
    private fun draw(state: AuditScreenState, width: Int = 500, fontScale: Float = 1f, act: FirstRunKit.Scene.() -> Unit = {}): Map<String, String?> {
        FirstRunKit.registered.clear()
        given = mutableStateOf(state)
        return FirstRunKit.Scene(width, 1000, 1f, fontScale) {
            FirstRunKit.Themed {
                AuditScreen(
                    auditState = given.value, onRefresh = { pressed += "refresh" }, onLoadMore = { pressed += "more" },
                    onFilterChange = { pressed += "$it" },
                )
            }
        }.use { scene ->
            scene.frames(8)
            scene.act()
            // Read before the scene closes: closing it unregisters every element.
            FirstRunKit.registered.mapValues { it.value.text }
        }
    }

    @Test
    fun theListIsInOneStateAndDrawsOnlyThat() {
        for ((word, state) in listOf(
            "idle" to AuditScreenState(),
            "loading" to AuditScreenState(isLoading = true),
            "error" to AuditScreenState(readFailure = ReadFailure.Failed("Connection refused")),
            "refused" to AuditScreenState(readFailure = ReadFailure.Refused(RefusedText.STOPPED)),
            "not_on_this_node" to AuditScreenState(readFailure = ReadFailure.NotOnThisNode()),
            "empty" to AuditScreenState(listed = true),
            "populated" to listed,
        )) {
            val drawn = draw(state)
            assertEquals(word, drawn["state_audit_list"])
            for ((block, tag) in listOf(
                "loading" to "spinner_audit", "empty" to "audit_empty", "error" to "audit_error", "refused" to "state_audit_list__refused",
                "not_on_this_node" to "audit_not_on_this_node", "populated" to "row_audit_entry.a", "populated" to "state_audit_next_page",
            )) assertEquals(word == block, tag in drawn, "$tag while the list is $word")
            assertEquals(word == "empty" || word == "populated", "stat_audit_showing" in drawn, "a count of nothing read, while $word")
        }
    }

    @Test
    fun thatNothingHappenedIsNoDoingOfTheReaders() {
        assertEquals("Nothing has happened here yet.", draw(AuditScreenState(listed = true))["audit_empty"])
        for (filter in listOf(AuditFilter(severity = "error"), AuditFilter(outcome = "failure")))
            assertEquals("No audit entries found", draw(AuditScreenState(listed = true, filter = filter))["audit_empty"])
    }

    @Test
    fun theNextPageStandsUnderTheRowsAndTakesNoneAway() {
        for ((word, state) in listOf(
            "idle" to more,
            "loading" to more.copy(nextLoading = true),
            "error" to more.copy(nextFailure = ReadFailure.Failed("boom")),
            "refused" to more.copy(nextFailure = ReadFailure.Refused(RefusedText.TOO_MANY_REQUESTS)),
            "not_on_this_node" to more.copy(nextFailure = ReadFailure.NotOnThisNode()),
            "populated" to more.copy(nextListed = true),
        )) {
            val drawn = draw(state) {
                val block = FirstRunKit.registered["state_audit_next_page__$word"]
                if (block != null) assertTrue(block.y > FirstRunKit.registered.getValue("row_audit_entry.b").y, "$word stands under the rows")
            }
            assertEquals(word, drawn["state_audit_next_page"])
            assertEquals("populated", drawn["state_audit_list"], "the rows are still what was listed, while the next page is $word")
            assertTrue("row_audit_entry.a" in drawn && "row_audit_entry.b" in drawn, word)
            assertEquals("Showing 2 entries" to "of 250 total", drawn["stat_audit_showing"] to drawn["stat_audit_total"], word)
            for (block in listOf("loading", "error", "refused", "not_on_this_node"))
                assertEquals(block == word, "state_audit_next_page__$block" in drawn, "$block while the next page is $word")
            assertFalse("audit_error" in drawn || "state_audit_list__refused" in drawn || "audit_not_on_this_node" in drawn, word)
            assertEquals(word != "loading", "btn_audit_load_more" in drawn, "Load More while the next page is $word")
            when (word) {
                "error" -> assertEquals(en.getString("audit_next_page_failed"), drawn["state_audit_next_page__error"], "a sentence, and not what was thrown")
                "refused" -> assertEquals(en.getString(RefusedText.TOO_MANY_REQUESTS), drawn["state_audit_next_page__refused"])
            }
        }
        val all = draw(listed)
        assertFalse("stat_audit_total" in all || "btn_audit_load_more" in all, "every entry is drawn")
        draw(more.copy(nextFailure = ReadFailure.Failed("boom"))) { press("btn_audit_load_more") }
        assertEquals(listOf("more"), pressed)
    }

    @Test
    fun refreshIsOffWhileAReadIsOutAndSaysSo() {
        for (state in listOf(AuditScreenState(isLoading = true), more.copy(nextLoading = true))) {
            val drawn = draw(state) { until("btn_audit_refresh__reason"); press("btn_audit_refresh") }
            assertEquals(en.getString("mobile.state_loading"), drawn["btn_audit_refresh__reason"])
        }
        assertEquals(emptyList(), pressed)
        draw(listed) { press("btn_audit_refresh") }
        assertEquals(listOf("refresh"), pressed)
    }

    @Test
    fun theChainIsDrawnBesideWhatThisReadFoundOfItOrNotAtAll() {
        val chained = entry("a").copy(hashChain = "e3b0c44298fc1c149afbf4c8996fb924", signature = "c2lnbmF0dXJl", storageSources = listOf("graph"))
        for (integrity in AuditIntegrity.values()) {
            val drawn = draw(listed.copy(entries = listOf(chained.copy(integrity = integrity)))) { press("btn_audit_toggle.a") }
            val said = auditIntegrityKey(integrity)?.let { en.getString(it) }
            assertEquals(said, drawn["txt_audit_integrity_a"], "$integrity")
            assertEquals("e3b0c44298fc1c149afbf4c8...".takeIf { said != null }, drawn["txt_audit_hash_chain.a"], "$integrity")
            assertTrue("txt_audit_details.a" in drawn, "$integrity: the row is open all the same")
        }
    }

    @Test
    fun aRowThatWasOpenIsClosedOnceTheRecordWasReadAgain() {
        val drawn = draw(listed) {
            press("btn_audit_toggle.a")
            assertTrue("txt_audit_details.a" in FirstRunKit.registered)
            given.value = AuditScreenState(isLoading = true); frames(4)
            given.value = listed; frames(4)
        }
        assertTrue("row_audit_entry.a" in drawn)
        assertFalse("txt_audit_details.a" in drawn)
    }

    @Test
    fun theWordsAreInTheReadersLanguageAndTheTimeByTheirClock() {
        runBlocking { en.preloadLanguages(listOf("de")) }
        en.setTemporaryLanguage("de")
        val drawn = draw(more) { press("btn_audit_toggle.a") }
        assertEquals("von insgesamt 250", drawn["stat_audit_total"])
        assertEquals("Erfolgreich" to "Fehlgeschlagen", drawn["chip_audit_entry_outcome.a"] to drawn["chip_audit_entry_outcome.b"])
        assertEquals("Beschreibung: Said hello\nParameter:\n  channel: api", drawn["txt_audit_details.a"])
        assertEquals("2026-09-04 20:02", drawn["txt_audit_when.a"], "11:02 on the wire's clock")
    }

    /** The total was left what the first count did not take of the line, and stood in it two letters to a line. */
    @Test
    fun onAPhoneWithLargeTextTheTotalGoesUnderTheFirstCount() {
        runBlocking { en.preloadLanguages(listOf("de")) }
        en.setTemporaryLanguage("de")
        draw(more, width = 360, fontScale = 1.6f) {
            val (showing, total) = listOf("showing", "total").map { FirstRunKit.registered.getValue("stat_audit_$it") }
            assertTrue(total.h <= showing.h, "$showing, $total")
        }
    }

    /** Side by side they were squeezed on a phone, one letter to a line. */
    @Test
    fun onAPhoneTheChipsOfAFilterWrap() {
        runBlocking { en.preloadLanguages(listOf("de")) }
        en.setTemporaryLanguage("de")
        draw(listed, width = 360) {
            press("btn_audit_toggle_filters")
            for (chip in listOf("severity_warning", "severity_error", "outcome_success", "outcome_failure")) {
                val box = FirstRunKit.registered.getValue("btn_filter_$chip")
                assertTrue(box.h < 60, "$chip: $box")
            }
        }
    }
}
