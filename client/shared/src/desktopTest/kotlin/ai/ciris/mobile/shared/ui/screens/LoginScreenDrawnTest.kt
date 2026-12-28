package ai.ciris.mobile.shared.ui.screens

import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import ai.ciris.mobile.shared.auth.HELD_UNTIL_OWNER
import ai.ciris.mobile.shared.auth.LOGIN_NO_ANSWER
import ai.ciris.mobile.shared.auth.LoginOutcome
import ai.ciris.mobile.shared.auth.LoginProgress
import ai.ciris.mobile.shared.auth.NO_LOCAL_IDENTITY
import ai.ciris.mobile.shared.auth.OwnerSaid
import ai.ciris.mobile.shared.auth.SIGNIN_NOT_LINKED_KEY
import ai.ciris.mobile.shared.localization.Words
import ai.ciris.mobile.shared.models.NewIdentityOutcome
import ai.ciris.mobile.shared.models.OwnerHint
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.ImageComposeScene
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image
import kotlin.math.pow
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * THE SIGN-IN SCREEN AS DRAWN (CSD-081 section 2.1), read through its tags: who owns this device stays beside whatever
 * the last sign-in left, and each outcome is its own line, whole. It used to be one line, cut at 100 characters, that
 * took the owner's place; the form drew neither.
 */
class LoginScreenDrawnTest {
    @BeforeTest fun setup() = FirstRunKit.arm()
    @AfterTest fun tearDown() = FirstRunKit.disarm()

    private val eric = OwnerSaid(OwnerHint(masked_email = "eri***@gmail.com", first_name = "Eric", auth_type = "oauth", oauth_provider = "google"))

    private fun text(tag: String): String? = FirstRunKit.registered[tag]?.text
    private fun drawn(tag: String): Boolean = tag in FirstRunKit.registered
    private fun said(key: String, vararg params: Pair<String, String>): String =
        FirstRunKit.english.getString(key, params.toMap()).also { assertNotEquals(key, it, "no sentence for $key") }

    private val lines = listOf("txt_login_refusal", "txt_login_no_answer", "txt_login_not_linked", "txt_login_reset_failed")

    private fun draw(
        outcome: LoginOutcome? = null,
        owner: OwnerSaid? = eric,
        form: Boolean = false,
        progress: LoginProgress? = null,
        offered: Boolean = true,
        newAccount: NewIdentityOutcome? = null,
        identityRead: Boolean = false,
        identity: String? = null,
        afterSetup: Boolean = false,
        notice: String? = null,
        elsewhere: ai.ciris.mobile.shared.ui.shell.InHand.Elsewhere? = null,
        onGoogleSignIn: () -> Unit = {},
        browser: List<String>? = null,
        onBrowserSignIn: (String) -> Unit = {},
        onChooseDifferentAccount: () -> Unit = {},
        onPrivacyPolicy: () -> Unit = {},
        onResetSetup: () -> Unit = {},
        check: (FirstRunKit.Scene) -> Unit,
    ) {
        FirstRunKit.registered.clear()
        FirstRunKit.Scene(420, 1500, 1f) {
            FirstRunKit.Themed {
                LoginScreen(
                    onGoogleSignIn = onGoogleSignIn, onLocalLogin = {}, onPrivacyPolicy = onPrivacyPolicy,
                    onChooseDifferentAccount = onChooseDifferentAccount, onResetSetup = onResetSetup,
                    progress = progress, outcome = outcome, ownerSaid = owner, showLocalLoginForm = form, isFirstRun = false,
                    googleOAuthAvailable = offered, browserSignIns = browser, onBrowserSignIn = onBrowserSignIn, newIdentityOutcome = newAccount,
                    federationProbed = identityRead, federationIdentityKeyId = identity,
                    justCompletedSetup = afterSetup, setupNoticeKey = notice, elsewhere = elsewhere,
                )
            }
        }.use { scene ->
            scene.frames(30)
            check(scene)
        }
    }

    /** A sign-in at another device names it, and offers what that one answers to an app that isn't on it (CSD-084 section 2.0). */
    @Test
    fun atAnotherDeviceItsNameAndThePasswordAloneAreOffered() {
        var back = 0
        draw(elsewhere = ai.ciris.mobile.shared.ui.shell.InHand.Elsewhere("Study") { back++ }) {
            assertTrue(TestAutomation.triggerClick("btn_login_this_device")); assertEquals(1, back, "a silent device is no dead end")
            assertEquals("Sign in to Study", FirstRunKit.registered["txt_login_device"]?.text)
            assertFalse(drawn("btn_google_signin") || drawn("btn_apple_signin") || drawn("txt_google_unavailable"))
            assertTrue(drawn("btn_local_login"))
        }
        draw { assertFalse(drawn("txt_login_device")); assertTrue(drawn("btn_google_signin")) }
    }

    /**
     * The page is about another device, and Erase everything erases the one in the person's hand: it stood in the footer under
     * "Sign in to http://192…", and in the card of a refusal. At home it is where it was.
     */
    @Test
    fun atAnotherDeviceNothingIsAboutTheOneInThePersonsHand() {
        val study = ai.ciris.mobile.shared.ui.shell.InHand.Elsewhere("Study") {}
        val outcomes = listOf(
            null, LoginOutcome.Refused(Words(NO_LOCAL_IDENTITY), NO_LOCAL_IDENTITY), LoginOutcome.Refused(Words("auth.login.invalid_credentials"), "auth.login.invalid_credentials"),
            LoginOutcome.NoAnswer(), LoginOutcome.NotLinked, LoginOutcome.ResetFailed(Words("mobile.login_erase_all_still_running", mapOf("address" to "x"))),
        )
        val ofThisOne = listOf("btn_login_reset_device", "btn_reset_setup", "txt_login_start_over_hint", "card_observer_blocked", "txt_login_signin_outcome", "btn_federation_create", "txt_owner_hint")
        for (outcome in outcomes) for (form in listOf(true, false)) for (owner in listOf(null, OwnerSaid(null), OwnerSaid(OwnerHint(first_name = "Ada")))) {
            var erased = 0
            draw(outcome, owner = owner, form = form, elsewhere = study, newAccount = NewIdentityOutcome("refused"), identityRead = true, onResetSetup = { erased++ }) {
                val at = "$outcome, form=$form, $owner"
                assertEquals(emptyList(), ofThisOne.filter(::drawn), at)
                for (erase in listOf("btn_login_reset_device", "btn_reset_setup")) TestAutomation.triggerClick(erase)
                assertFalse(drawn("sheet_login_reset"), at); assertEquals(0, erased, at)
                assertEquals(if (owner?.hint == null) "Sign in with an account on that device." else "That device belongs to Ada.", text("txt_login_device_whom"), at)
                assertTrue(drawn("btn_login_this_device"), at)
            }
        }
        draw(newAccount = NewIdentityOutcome("refused"), identityRead = true) {
            assertEquals(listOf("btn_reset_setup", "card_observer_blocked"), ofThisOne.filterNot(::drawn), "at home, before a refusal")
            assertFalse(drawn("txt_login_device_whom"))
        }
        draw(outcomes[1]) { assertTrue(drawn("btn_reset_setup") && drawn("btn_login_reset_device"), "at home, after one") }
        // What the language and the hosted services are for is said of this device's own AI assistant.
        for ((where, there) in listOf(null to true, study to false)) ai.ciris.mobile.shared.ui.primitives.WordScene(420, 1500) {
            FirstRunKit.Themed { LoginScreen(onGoogleSignIn = {}, onLocalLogin = {}, onPrivacyPolicy = {}, isFirstRun = false, elsewhere = where) }
        }.use { page ->
            page.frames(30)
            for (key in listOf("mobile.language_selector_hint", "mobile.login_ciris_hosted_info")) {
                val begins = said(key).substringBefore("{").take(20)
                assertEquals(there, page.words().any { it.startsWith(begins) }, "$key, ${where?.name}")
            }
        }
    }

    /** Green and pink stood on this page's violet-blue at less than 2 to 1. */
    @Test
    fun theFootersLinksCanBeRead() = draw { scene ->
        val image = scene.frames()
        for (tag in listOf("btn_privacy_policy", "btn_debug_logs_toggle").filter(::drawn)) {
            val ratio = contrast(image, FirstRunKit.registered.getValue(tag))
            println("[measured] $tag $ratio"); assertTrue(ratio >= 3.0, "$tag: $ratio to 1")
        }
    }

    // ── What the last sign-in left ──────────────────────────────────────────

    // csd-case: CSD-081 result=refused
    // csd-case: CSD-081 result=refused:auth.login.invalid_credentials
    // csd-case: CSD-081 result=refused:auth.login.ambiguous_name
    // csd-case: CSD-081 result=refused:auth.login.account_inactive
    // csd-case: CSD-081 result=refused:auth.login.no_password_set
    @Test
    fun eachRefusalIsItsOwnSentenceBesideWhoOwnsTheDevice() {
        for (id in listOf("invalid_credentials", "ambiguous_name", "account_inactive", "no_password_set").map { "auth.login.$it" }) {
            for (form in listOf(true, false)) draw(LoginOutcome.Refused(Words(id), id), form = form) {
                assertEquals(said(id), text("txt_login_refusal"), "$id, form=$form")
                assertEquals(listOf("txt_login_refusal"), lines.filter(::drawn), "one outcome, one line")
                assertEquals(said("mobile.login_owner", "owner" to "Eric (eri***@gmail.com)"), text("txt_owner_hint"), "$id, form=$form")
                assertFalse(drawn("card_observer_blocked"), id)
            }
        }
    }

    // csd-case: CSD-081 result=failed
    // csd-case: CSD-081 result=not_linked
    // csd-case: CSD-081 result=reset_failed
    @Test
    fun whatIsNoRefusalIsNotDrawnAsOne() {
        val still = Words("mobile.login_erase_all_still_running", mapOf("address" to "http://127.0.0.1:4243"))
        val outcomes = listOf(
            Triple(LoginOutcome.NoAnswer(), "txt_login_no_answer", said(LOGIN_NO_ANSWER)),
            Triple(LoginOutcome.NoAnswer(Words("auth.login.store_unavailable")), "txt_login_no_answer", said("auth.login.store_unavailable")),
            Triple(LoginOutcome.NotLinked, "txt_login_not_linked", said(SIGNIN_NOT_LINKED_KEY)),
            Triple(LoginOutcome.ResetFailed(still), "txt_login_reset_failed", said("mobile.login_erase_all_still_running", "address" to "http://127.0.0.1:4243")),
        )
        for ((outcome, tag, sentence) in outcomes) for (form in listOf(true, false)) draw(outcome, form = form) {
            assertEquals(sentence, text(tag), "$outcome, form=$form")
            assertEquals(listOf(tag), lines.filter(::drawn), "$outcome")
            assertTrue(drawn("txt_owner_hint"), "$outcome, form=$form")
        }
        assertTrue(said(SIGNIN_NOT_LINKED_KEY).length > 100, "the sentence that was cut before it said what to do")
    }

    /** The sentence that says why nobody is signed in stood in light red on violet-blue, at 1.3 to 1. Text is read at 4.5. */
    @Test
    fun whatTheLastSignInLeftCanBeRead() {
        val still = Words("mobile.login_erase_all_still_running", mapOf("address" to "http://127.0.0.1:4243"))
        val refused = LoginOutcome.Refused(Words("auth.login.account_inactive"), "auth.login.account_inactive")
        for (outcome in listOf(refused, LoginOutcome.NoAnswer(), LoginOutcome.NotLinked, LoginOutcome.ResetFailed(still))) {
            for (form in listOf(true, false)) draw(outcome, form = form) { scene ->
                val tag = lines.single(::drawn)
                val ratio = contrast(scene.frames(), FirstRunKit.registered.getValue(tag))
                assertTrue(ratio >= 4.5, "$tag, form=$form: $ratio to 1")
            }
        }
    }

    /** How far the text in [box] stands out from the ground it is on, as WCAG counts it: the ground is most of what is there. */
    private fun contrast(image: Image, box: FirstRunKit.Box): Double {
        val drawn = pixels(image, box)
        val ground = light(drawn.groupingBy { it }.eachCount().maxBy { it.value }.key)
        return drawn.toSet().maxOf { (maxOf(light(it), ground) + 0.05) / (minOf(light(it), ground) + 0.05) }
    }

    private fun pixels(image: Image, box: FirstRunKit.Box): List<Int> = Bitmap.makeFromImage(image).use { b ->
        (box.y until box.y + box.h).flatMap { y -> (box.x until box.x + box.w).map { x -> b.getColor(x, y) } }
    }

    private fun light(colour: Int): Double {
        fun part(shift: Int): Double = ((colour shr shift and 0xFF) / 255.0).let { if (it <= 0.03928) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * part(16) + 0.7152 * part(8) + 0.0722 * part(0)
    }

    /** A reason this app has no sentence for is said in the node's own words. */
    @Test
    fun theNodesOwnWordsStandWhereThereIsNoSentence() =
        draw(LoginOutcome.Refused(null, "auth.login.some_new_reason", own = "Accounts of this kind sign in with a key.")) {
            assertEquals("Accounts of this kind sign in with a key.", text("txt_login_refusal"))
        }

    // ── The one refusal with a way out ──────────────────────────────────────

    // csd-case: CSD-081 result=provider_refused
    @Test
    fun theWrongAccountNamesTheOwnerAndHasTwoWaysOut() {
        val refused = LoginOutcome.Refused(Words(NO_LOCAL_IDENTITY), NO_LOCAL_IDENTITY)
        var chosen = 0
        var erased = 0
        draw(refused, onChooseDifferentAccount = { chosen++ }, onResetSetup = { erased++ }) { scene ->
            assertTrue(drawn("card_observer_blocked"))
            assertEquals(said(NO_LOCAL_IDENTITY), text("txt_login_refusal"), "why, over the ways out")
            assertFalse(drawn("txt_owner_hint"), "the card names the owner itself")
            assertTrue(TestAutomation.triggerClick("btn_choose_different_account"))
            assertEquals(1, chosen)
            assertTrue(TestAutomation.triggerClick("btn_reset_setup"))
            scene.frames(60)
            assertTrue(drawn("sheet_login_reset"), "it asks first")
            assertEquals(0, erased)
            assertTrue(TestAutomation.triggerClick("btn_reset_device_confirm"))
            assertEquals(1, erased)
        }
        // Over the form there is no card, so the owner is named by the line; and a card is drawn where nobody is named too.
        draw(refused, form = true) {
            assertFalse(drawn("card_observer_blocked"))
            assertTrue(drawn("txt_owner_hint"))
            assertEquals(said(NO_LOCAL_IDENTITY), text("txt_login_refusal"))
        }
        for (owner in listOf(null, OwnerSaid(null))) draw(refused, owner = owner) { assertTrue(drawn("card_observer_blocked"), "$owner") }
    }

    @Test
    fun anotherProvidersRefusalHasNoCard() {
        for (id in listOf("auth.oauth.native_token_invalid", HELD_UNTIL_OWNER)) draw(LoginOutcome.Refused(Words(id), id)) {
            assertEquals(said(id), text("txt_login_refusal"))
            assertFalse(drawn("card_observer_blocked"), id)
            assertTrue(drawn("txt_owner_hint"), id)
        }
    }

    // ── Who owns this device ────────────────────────────────────────────────

    // csd-case: CSD-081 hint=ok
    @Test
    fun theOwnerLineSaysWhatTheNodeSaid() {
        val owners = listOf(
            OwnerHint(masked_email = "eri***@gmail.com") to said("mobile.login_owner", "owner" to "eri***@gmail.com"),
            OwnerHint(first_name = "Ada") to said("mobile.login_owner", "owner" to "Ada"),
            // It answered and names nobody: a node with no owner on record, or a caller it tells only how to sign in.
            OwnerHint(auth_type = "password") to said("mobile.login_owner_unnamed"),
            null to said("mobile.login_owner_unnamed"),
        )
        for ((hint, line) in owners) for (form in listOf(true, false)) draw(owner = OwnerSaid(hint), form = form) {
            assertEquals(line, text("txt_owner_hint"), "$hint, form=$form")
        }
    }

    // csd-case: CSD-081 hint=failed
    @Test
    fun aNodeThatDidNotAnswerNamesNobody() = draw(owner = null) {
        assertFalse(drawn("txt_owner_hint"), "${text("txt_owner_hint")}")
        assertTrue(drawn("btn_google_signin") && drawn("btn_local_login"), "and the ways to sign in are there")
    }

    // ── What the screen offers ──────────────────────────────────────────────

    // csd-case: CSD-081 providers=ok
    @Test
    fun aProviderTheNodeDoesNotOfferIsOffAndSaysSo() {
        var pressed = 0
        draw(offered = false, onGoogleSignIn = { pressed++ }) {
            assertTrue(drawn("txt_google_unavailable"))
            TestAutomation.triggerClick("btn_google_signin")
            assertEquals(0, pressed)
        }
        draw(offered = true, onGoogleSignIn = { pressed++ }) {
            assertFalse(drawn("txt_google_unavailable"))
            assertTrue(TestAutomation.triggerClick("btn_google_signin"))
            assertEquals(1, pressed)
        }
    }

    /** On a computer: a button for each sign-in its node can complete, one size, each its own act; and none that could only end in an error. */
    @Test
    fun aComputerDrawsEachSignInItsNodeCanCompleteAndNoOther() {
        val pressed = mutableListOf<String>()
        draw(browser = listOf("apple", "google"), offered = false, onBrowserSignIn = { pressed += it }) {
            val (apple, google) = listOf("btn_apple_signin", "btn_google_signin").map { FirstRunKit.registered.getValue(it) }
            assertEquals(apple.w to apple.h, google.w to google.h, "one is larger than the other")
            assertTrue(apple.y + apple.h <= google.y, "Apple's stands first")
            assertFalse(drawn("txt_google_unavailable"))
            assertTrue(TestAutomation.triggerClick("btn_apple_signin") && TestAutomation.triggerClick("btn_google_signin"))
            assertEquals(listOf("apple", "google"), pressed)
        }
        draw(browser = listOf("google", "apple")) { assertTrue(FirstRunKit.registered.getValue("btn_google_signin").y < FirstRunKit.registered.getValue("btn_apple_signin").y, "the owner's own way isn't first") }
        draw(browser = listOf("google")) { assertTrue(drawn("btn_google_signin")); assertFalse(drawn("btn_apple_signin")) }
        draw(browser = emptyList()) {
            assertFalse(drawn("btn_google_signin") || drawn("btn_apple_signin") || drawn("txt_google_unavailable"))
            assertTrue(drawn("btn_local_login"))
        }
    }

    /**
     * Apple's own words stand on its button, on the page itself: macOS draws them a moment after the page is there. The pages with
     * two, one and no provider are written where CIRIS_CHAT_PREVIEW names a folder.
     */
    @Test
    fun applesButtonHasItsWordsOnThePage() {
        val drawsApple = ai.ciris.mobile.shared.platform.isMacDesktop() && kotlinx.coroutines.runBlocking { ai.ciris.mobile.shared.platform.appleButtonIsDrawn() }
        for ((name, list) in listOf("two" to listOf("apple", "google"), "owner-google" to listOf("google", "apple"), "one" to listOf("google"), "none" to emptyList()))
            draw(browser = list, owner = OwnerSaid(OwnerHint(first_name = "Ada", oauth_provider = "google")), newAccount = NewIdentityOutcome("refused")) { s ->
                if (drawsApple && "apple" in list) {
                    val at = FirstRunKit.registered.getValue("btn_apple_signin")
                    fun written() = s.frames(2).toComposeImageBitmap().toPixelMap().let { seen -> (at.x + at.w / 5 until at.x + at.w * 4 / 5).any { seen[it, at.y + at.h / 2].red < 0.5f } }
                    var n = 0
                    while (!written()) { check(n++ < 300) { "$name: Apple's button stays empty" }; Thread.sleep(10) }
                }
                System.getenv("CIRIS_CHAT_PREVIEW")?.let { FirstRunKit.writePng(s.frames(1), java.io.File(it, "login-$name.png")) }
            }
    }

    // csd-case: CSD-081 signin=ok
    @Test
    fun whatANewAccountWouldGetIsSaidBeforeATryAndNotOverItsOutcome() {
        val refused = NewIdentityOutcome("refused")
        draw(newAccount = refused) { assertTrue(drawn("txt_login_signin_outcome")) }
        draw(LoginOutcome.NoAnswer(), newAccount = refused) { assertFalse(drawn("txt_login_signin_outcome")) }
        draw(form = true, newAccount = refused) { assertFalse(drawn("txt_login_signin_outcome")) }
    }

    // csd-case: CSD-081 signin=failed
    @Test
    fun aNodeThatDidNotSayWhatANewAccountWouldGetIsNotQuoted() =
        draw(newAccount = null) { assertFalse(drawn("txt_login_signin_outcome")) }

    // csd-case: CSD-081 federation=ok
    // csd-case: CSD-081 federation=failed
    @Test
    fun anIdentityIsOfferedOnlyWhereTheDeviceSaidThatItHasNone() {
        for (form in listOf(true, false)) {
            draw(form = form, identityRead = true) { assertTrue(drawn("btn_federation_create"), "form=$form") }
            draw(form = form, identityRead = true, identity = "key-1") { assertFalse(drawn("btn_federation_create"), "form=$form") }
            draw(form = form) { assertFalse(drawn("btn_federation_create"), "form=$form: nobody answered") }
        }
    }

    @Test
    fun aSignInThatIsOutDrawsItsProgressAndNothingToPress() {
        val words = Words("mobile.status_signing_in", mapOf("provider" to "Google"))
        for (withPassword in listOf(true, false)) for (form in listOf(true, false)) draw(progress = LoginProgress(withPassword, words), form = form) {
            val (its, other) = if (withPassword) "txt_login_signing_in" to "txt_login_waiting" else "txt_login_waiting" to "txt_login_signing_in"
            assertEquals(said("mobile.status_signing_in", "provider" to "Google"), text(its))
            assertFalse(drawn(other))
            for (control in listOf("btn_google_signin", "btn_local_login", "input_username", "btn_login_submit", "btn_login_reset_device", "txt_owner_hint")) {
                assertFalse(drawn(control), "$control under a sign-in that is out")
            }
        }
    }

    /** An erase drew nothing while it ran. The status badge stays under a sign-in; from its page CIRIS could be started in the home that goes. */
    @Test
    fun anEraseThatRunsIsSaidAndLeavesNothingToPress() {
        val badge = "btn_server_status"
        draw { assertTrue(drawn(badge) && !drawn("txt_login_erasing")) }
        draw(progress = LoginProgress(false, Words("mobile.status_signing_in", mapOf("provider" to "Google")))) { assertTrue(drawn(badge)) }
        val erase = LoginProgress(false, Words("mobile.data_erasing_all"), erasing = true)
        for (form in listOf(true, false)) draw(progress = erase, form = form, identityRead = true) {
            assertEquals("Erasing…", text("txt_login_erasing"))
            val rest = FirstRunKit.registered.keys.filter { it.startsWith("btn_") || it.startsWith("input_") || it.startsWith("txt_login_") }
            assertEquals(listOf("txt_login_erasing"), rest, "form=$form")
        }
    }

    /** Where no browser opens, the line is the address to open by hand. One that can't be selected would have to be typed. */
    @OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
    @Test
    fun theAddressToOpenByHandCanBeSelected() {
        val address = Words("auth.browser_signin.no_browser", mapOf("url" to "http://127.0.0.1:4243/v1/auth/oauth/google/login"))
        FirstRunKit.registered.clear()
        ImageComposeScene(420, 900, Density(1f)) {
            FirstRunKit.Themed {
                LoginScreen(onGoogleSignIn = {}, onLocalLogin = {}, onPrivacyPolicy = {}, progress = LoginProgress(false, address), isFirstRun = false)
            }
        }.use { scene ->
            var t = 0L
            fun drawnIn(box: FirstRunKit.Box?, frames: Int): List<Int> {
                repeat(frames - 1) { scene.render(t).close(); t += 16_000_000L }
                return scene.render(t).use { image -> box?.let { pixels(image, it) }.orEmpty() }.also { t += 16_000_000L }
            }
            drawnIn(null, 30)
            val box = FirstRunKit.registered.getValue("txt_login_waiting")
            val before = drawnIn(box, 1)
            assertEquals(before, drawnIn(box, 5), "nothing else changes there")
            scene.sendPointerEvent(PointerEventType.Press, Offset(box.x + 4f, box.y + 24f))
            scene.sendPointerEvent(PointerEventType.Move, Offset(box.x + box.w / 2f, box.y + box.h - 12f))
            scene.sendPointerEvent(PointerEventType.Release, Offset(box.x + box.w / 2f, box.y + box.h - 12f))
            assertNotEquals(before, drawnIn(box, 5), "a mouse drawn over the address selects nothing")
        }
    }

    @Test
    fun aFinishedSetupIsSaidOnlyOnTheVisitItOpened() {
        draw { assertFalse(drawn("banner_setup_complete_relogin")) }
        draw(afterSetup = true) { assertEquals(said("mobile.login_setup_complete_relogin"), text("banner_setup_complete_relogin")) }
        draw(notice = "mobile.login_setup_complete_relogin") { assertTrue(drawn("banner_setup_complete_relogin")) }
    }

    @Test
    fun thePrivacyPolicyIsAPressAndTheReasonUnderLoginIsNamed() {
        var opened = 0
        draw(onPrivacyPolicy = { opened++ }) {
            assertTrue(TestAutomation.triggerClick("btn_privacy_policy"))
            assertEquals(1, opened)
        }
        draw(form = true) { assertEquals(said("mobile.login_credentials_hint"), text("btn_login_submit__reason")) }
    }

    /** A line of the bundle, so that it turns with the language: the page keeps the key and not the sentence. */
    @Test
    fun theOwnerLineIsMadeOfWhatTheNodeSentAndNothingElse() {
        assertNull(ownerNamed(null))
        assertNull(ownerNamed(OwnerHint(first_name = "  ", masked_email = "")))
        assertEquals("Eric (eri***@gmail.com)", ownerNamed(eric.hint))
        assertEquals(Words("mobile.login_owner_unnamed"), ownerLine(OwnerSaid(null)))
    }
}
