package ai.ciris.mobile.shared.ui.screens

import ai.ciris.api.models.APIRole
import ai.ciris.api.models.UserDetail
import ai.ciris.api.models.UserSummary
import ai.ciris.api.models.WARole
import ai.ciris.mobile.shared.api.RefusedText
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.UsersFilter
import ai.ciris.mobile.shared.viewmodels.UsersPagination
import ai.ciris.mobile.shared.viewmodels.UsersScreenState
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** **What Users draws** (CSD-043, CIRISClient#710): one state, in words, and of an account what the card lets a row say. */
class UsersDrawnTest {

    private val zone = java.util.TimeZone.getDefault()

    @BeforeTest fun arm() { FirstRunKit.arm(); java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Asia/Tokyo")) }

    @AfterTest fun disarm() { java.util.TimeZone.setDefault(zone); en.setTemporaryLanguage("en"); FirstRunKit.disarm() }

    private val pressed = mutableListOf<String>()
    private val en get() = FirstRunKit.english

    private val ada = UserSummary(
        userId = "ada", username = "Ada", authType = "oauth", apiRole = APIRole.SYSTEM_ADMIN, createdAt = Instant.parse("2026-09-24T19:03:00Z"),
        waRole = WARole.AUTHORITY, waId = "wa-1", oauthEmail = "ada@example.org",
    )
    private val bob = UserSummary(
        userId = "bob", username = "Bob", authType = "certificate", apiRole = APIRole.OBSERVER, createdAt = Instant.parse("2026-09-24T19:03:00Z"),
        oauthEmail = "bob@example.org",
    )
    private val adaInFull = UserDetail(
        userId = "ada", username = "Ada", authType = "oauth", apiRole = APIRole.OBSERVER, createdAt = Instant.parse("2026-09-24T19:03:00Z"),
        permissions = listOf("users.read"), waRole = WARole.ROOT, waId = "wa-1", oauthEmail = "ada@example.org",
    )
    private val listed = UsersScreenState(users = listOf(ada, bob), asked = true, pagination = UsersPagination(1, 20, 1, 2))

    /** Draws until [tag] is there: Refresh says why a moment after the read went out, by the clock and not by frames. */
    private fun FirstRunKit.Scene.until(tag: String) {
        var n = 0
        while (tag !in FirstRunKit.registered) { check(n++ < 300) { "$tag was never drawn" }; frames(1); Thread.sleep(10) }
    }

    /** The page's tags and their texts; [act] presses, and what it did stands in [pressed]. */
    private fun draw(state: UsersScreenState, width: Int = 500, fontScale: Float = 1f, act: FirstRunKit.Scene.() -> Unit = {}): Map<String, String?> {
        FirstRunKit.registered.clear()
        return FirstRunKit.Scene(width, 1000, 1f, fontScale) {
            FirstRunKit.Themed {
                UsersScreen(
                    state = state, onRefresh = { pressed += "refresh" }, onQueryChange = { pressed += "edit $it" }, onSearch = { pressed += "search $it" },
                    onFilterChange = { pressed += "$it" }, onSelectUser = { pressed += "open $it" }, onClearSelection = { pressed += "close" },
                    onNextPage = { pressed += "next" }, onPreviousPage = { pressed += "previous" },
                )
            }
        }.use { scene ->
            scene.frames(if (state.openedId != null) 120 else 8)
            scene.act()
            FirstRunKit.registered.mapValues { it.value.text }
        }
    }

    @Test
    fun theListIsInOneStateAndDrawsOnlyThat() {
        val asked = UsersScreenState(asked = true)
        for ((word, state) in listOf(
            "idle" to UsersScreenState(),
            "loading" to asked.copy(isLoading = true),
            "error" to asked.copy(failure = ReadFailure.Failed("Connection refused")),
            "refused" to asked.copy(failure = ReadFailure.Refused("mobile.users_not_allowed")),
            "not_on_this_node" to asked.copy(failure = ReadFailure.NotOnThisNode()),
            "empty" to asked,
            "populated" to listed,
        )) {
            val drawn = draw(state)
            assertEquals(word, drawn["state_users_list"])
            assertEquals(word == "loading", "users_loading" in drawn, word)
            assertEquals(word == "empty", "users_empty" in drawn, word)
            assertEquals(word == "populated", "stat_users_total" in drawn, word)
            assertEquals(word == "populated", "row_users_user.ada" in drawn, word)
        }
        assertEquals(en.getString("mobile.users_not_allowed"), draw(asked.copy(failure = ReadFailure.Refused("mobile.users_not_allowed")))["state_users_list__refused"])
        assertTrue(draw(asked.copy(failure = ReadFailure.Failed("x")))["state_users_list__error"].orEmpty().startsWith(en.getString("mobile.state_read_failed")))
    }

    @Test
    fun aRowSaysHowAnAccountSignsInAndWhatItMayDoInWords() {
        val drawn = draw(listed)
        assertEquals("2 users", drawn["stat_users_total"])
        assertEquals("Page 1 of 1", drawn["txt_users_page_position"])
        assertEquals("LINKED ACCOUNT", drawn["chip_users_user_auth_type.ada"])
        assertEquals("SYSTEM ADMINISTRATOR", drawn["chip_users_user_api_role.ada"])
        assertEquals("WA:AUTHORITY", drawn["chip_users_user_wa_role.ada"])
        assertEquals("CERTIFICATE", drawn["chip_users_user_auth_type.bob"])
        assertFalse("chip_users_user_api_role.bob" in drawn, "no role is drawn as no role")
        assertEquals("1 user", draw(listed.copy(users = listOf(bob), pagination = UsersPagination(1, 20, 1, 1)))["stat_users_total"])
        draw(listed) { TestAutomation.triggerClick("btn_users_open.bob"); frames(2) }
        assertEquals(listOf("open bob"), pressed)
    }

    /** A row says a name, a role and whether the account is active. An address and a linked account's name are nobody's to read there. */
    @Test
    fun aRowNamesAnAccountAndShowsNoAddress() {
        val drawn = draw(listed.copy(users = listOf(
            ada.copy(oauthName = "Ada at her provider", oauthPicture = "https://example.org/ada.png"),
            bob.copy(userId = "wa-2026-09-24-7F3A9C11", username = null),
            bob.copy(userId = "blank", username = " "),
            bob.copy(userId = "address", username = "bob@example.org"),
        )))
        assertEquals("Ada", drawn["txt_users_user_name.ada"])
        assertFalse("txt_users_user_id.ada" in drawn)
        for (id in listOf("wa-2026-09-24-7F3A9C11", "blank", "address")) assertEquals("No name", drawn["txt_users_user_name.$id"], id)
        assertEquals("wa-2026-…9C11", drawn["txt_users_user_id.wa-2026-09-24-7F3A9C11"])
        assertFalse(drawn.values.any { it.orEmpty().let { said -> "@" in said || "provider" in said || "png" in said } }, "$drawn")
    }

    /** Side by side they were squeezed on a phone: the last chip had no width left, and made the row a page high. */
    @Test
    fun onAPhoneTheChipsOfARowWrap() {
        draw(listed, width = 360) {
            for (chip in listOf("auth_type", "api_role", "wa_role")) {
                val box = FirstRunKit.registered.getValue("chip_users_user_$chip.ada")
                assertTrue(box.w > 40 && box.h < 30, "$chip: $box")
            }
            val row = FirstRunKit.registered.getValue("row_users_user.ada")
            assertTrue(row.h < 140, "$row")
        }
    }

    /** The page's number was left what the count did not take of the line: it touched it, in two lines. */
    @Test
    fun onAPhoneWithLargeTextThePageNumberGoesUnderTheCount() {
        runBlocking { en.preloadLanguages(listOf("ru")) }
        en.setTemporaryLanguage("ru")
        draw(listed.copy(pagination = UsersPagination(1, 20, 12, 231)), width = 360, fontScale = 1.6f) {
            val (count, page) = listOf("stat_users_total", "txt_users_page_position").map { FirstRunKit.registered.getValue(it) }
            assertTrue(page.h <= count.h && page.y >= count.y + count.h, "$count, $page")
        }
    }

    /** The ID was left what its label did not take of the line, and stood in it a few letters to a line. */
    @Test
    fun onAPhoneWithLargeTextAnIdGoesUnderItsLabel() {
        runBlocking { en.preloadLanguages(listOf("de")) }
        en.setTemporaryLanguage("de")
        val open = listed.copy(openedId = "ada", selectedUser = adaInFull.copy(waId = "wa-2026-09-24-7F3A9C"))
        draw(open, width = 360, fontScale = 1.6f) {
            val (short, id) = listOf("status", "wa_id").map { FirstRunKit.registered.getValue("txt_users_detail_$it") }
            assertTrue(id.h <= 2 * short.h, "$short, $id")
        }
    }

    @Test
    fun theFiltersOfferNoObserverAndAskByTheirOwnNames() {
        val drawn = draw(listed) {
            TestAutomation.triggerClick("btn_users_filters"); frames(4)
            TestAutomation.triggerClick("opt_users_api_role_filter.service_account")
            TestAutomation.triggerClick("opt_users_auth_type_filter.api_key")
            TestAutomation.triggerClick("opt_users_status_filter.inactive")
            frames(2)
        }
        assertTrue("opt_users_api_role_filter.all" in drawn && "opt_users_api_role_filter.admin" in drawn)
        assertFalse("opt_users_api_role_filter.observer" in drawn)
        assertEquals(
            listOf(UsersFilter(apiRole = APIRole.SERVICE_ACCOUNT), UsersFilter(authType = "api_key"), UsersFilter(isActive = false)).map { "$it" },
            pressed,
        )
    }

    @Test
    fun anArrowAtItsEndSaysWhichPageThisIsAndRefreshSaysItIsReading() {
        val first = draw(listed.copy(pagination = UsersPagination(1, 20, 3, 41))) {
            TestAutomation.triggerClick("btn_users_previous_page"); TestAutomation.triggerClick("btn_users_next_page"); frames(2)
        }
        assertEquals("Page 1 of 3", first["btn_users_previous_page__reason"])
        assertFalse("btn_users_next_page__reason" in first)
        val last = draw(listed.copy(pagination = UsersPagination(3, 20, 3, 41)))
        assertEquals("Page 3 of 3", last["btn_users_next_page__reason"])
        assertFalse("btn_users_next_page" in draw(listed), "one page has no arrows")

        val reading = draw(UsersScreenState(asked = true, isLoading = true)) { until("btn_users_refresh__reason"); TestAutomation.triggerClick("btn_users_refresh"); frames(2) }
        assertEquals(en.getString("mobile.common_loading"), reading["btn_users_refresh__reason"])
        assertEquals(listOf("next"), pressed)
    }

    /** The clear empties the box and asks once; editing asks nothing. */
    @Test
    fun editingTheTextAsksNothingAndItsClearAsksOnce() {
        draw(listed) {
            TestAutomation.requestTextInput("input_users_search", "bo", clearFirst = true); frames(4)
            TestAutomation.triggerClick("btn_users_search_clear"); frames(2)
        }
        assertEquals(listOf("edit bo", "edit ", "search "), pressed)
    }

    @Test
    fun theSheetIsOpenFromThePressAndSaysWhatItsReadCameTo() {
        val open = listed.copy(openedId = "ada")
        for ((word, state) in listOf(
            "loading" to open,
            "error" to open.copy(detailFailure = ReadFailure.Failed("x")),
            "refused" to open.copy(detailFailure = ReadFailure.Refused(RefusedText.STOPPED)),
            "gone" to open.copy(detailFailure = ReadFailure.NotOnThisNode()),
            "populated" to open.copy(selectedUser = adaInFull),
        )) {
            val drawn = draw(state)
            assertEquals(word, drawn["state_users_detail"])
            assertTrue("btn_users_details_close" in drawn, word)
            assertEquals(word == "populated", "txt_users_detail_id" in drawn, word)
            when (word) {
                "gone" -> assertEquals(en.getString("mobile.users_gone"), drawn["state_users_detail__gone"])
                "refused" -> assertEquals(en.getString(RefusedText.STOPPED), drawn["state_users_detail__refused"])
                "populated" -> {
                    assertEquals("2026-09-25 04:03", drawn["txt_users_detail_created"], "this device's clock, not the wire's")
                    assertEquals("ada@example.org", drawn["txt_users_detail_email"])
                    assertEquals("No role", drawn["txt_users_detail_api_role"])
                    assertEquals("Root", drawn["txt_users_detail_wa_role"])
                    assertEquals("wa-1", drawn["txt_users_detail_wa_id"])
                }
            }
        }
    }
}
