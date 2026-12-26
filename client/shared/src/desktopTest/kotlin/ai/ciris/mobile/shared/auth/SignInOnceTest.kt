package ai.ciris.mobile.shared.auth

import ai.ciris.mobile.shared.NativeSignInResult
import ai.ciris.mobile.shared.models.SignInMethod
import ai.ciris.mobile.shared.platform.Platform
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * SIGN IN ONCE, ON A PHONE (CIRISClient#386, #387, #388).
 *
 * The person signs in at first run; later launches open without asking unless
 * "Require sign-in every time" is on. A session that ends with no silent path
 * opens a sheet over the app, not a bare Login. Desktop, web and a remote node
 * keep sign-in exactly as it was.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SignInOnceTest {

    private class MapStore(val map: MutableMap<String, String> = mutableMapOf()) : SignInLockStore {
        override suspend fun read(key: String): String? = map[key]
        override suspend fun write(key: String, value: String) {
            map[key] = value
        }
    }

    private class FakeClock(var ms: Long = 1_000_000L) {
        val now: () -> Long = { ms }
    }

    private suspend fun phoneLock(
        store: MapStore = MapStore(mutableMapOf(SignInLock.KEY to "false")),
        clock: FakeClock = FakeClock(),
        firstRun: Boolean = false,
        platform: Platform = Platform.ANDROID,
    ): SignInLock = SignInLock(store, platform, nodeIsLocal = true, now = clock.now).also { it.load(firstRun) }

    private val session = "sess:wa-root-1:nonce.mac"

    // ── Launch ────────────────────────────────────────────────────────────────

    @Test
    fun a_phone_with_a_good_kept_session_opens_without_login() = runTest {
        for (platform in listOf(Platform.ANDROID, Platform.IOS)) {
            val lock = phoneLock(platform = platform).state.value
            val tried = sessionToTry(lock, liveSession = null, storedSession = session)
            assertEquals(session, tried, "$platform: the kept session is opened at launch")
            assertEquals(LaunchRoute.HOME, launchRoute(lock, tried, needsSignIn = false), "$platform: no Login")
        }
    }

    /** A computer that may not sign in once: its node elsewhere, or its kept session readable by another account. */
    private fun fixedDesktop(store: SignInLockStore, clock: FakeClock = FakeClock()) =
        SignInLock(store, Platform.DESKTOP, nodeIsLocal = true, now = clock.now, storeIsPrivate = false)

    @Test
    fun web_and_a_shared_computer_keep_sign_in_as_it_was() = runTest {
        for (platform in listOf(Platform.DESKTOP, Platform.WEB)) {
            val store = MapStore(mutableMapOf(SignInLock.KEY to "false"))
            val lock = (if (platform == Platform.DESKTOP) fixedDesktop(store) else SignInLock(store, platform))
                .also { it.load(isFirstRun = false) }.state.value
            assertTrue(lock.required, "$platform: shown as on")
            assertFalse(lock.changeable, "$platform: and not changeable")
            assertNull(sessionToTry(lock, liveSession = null, storedSession = session), "$platform: a fresh launch signs in")
            assertEquals(LaunchRoute.LOGIN, launchRoute(lock, null, needsSignIn = false))
            // A session that ends mid-run still goes to Login, not the sheet.
            assertEquals(SessionEndedDoor.LOGIN, sessionEndedDoor(lock))
            assertEquals(LaunchRoute.LOGIN, launchRoute(lock, session, needsSignIn = true))
        }
        val desktop = fixedDesktop(MapStore()).also { it.load(false) }
        assertEquals(SignInLockFixedReason.DESKTOP, desktop.state.value.fixedReason)
        assertEquals("mobile.signin_lock_fixed_shared_computer", desktop.state.value.fixedReason?.key)
    }

    // ── A computer whose node is on it (CIRISClient#407) ─────────────────────

    @Test
    fun a_computer_with_its_own_node_and_a_private_store_signs_in_once_like_a_phone() = runTest {
        // New install: off by default, kept, and the kept session opens at launch.
        val store = MapStore()
        val lock = SignInLock(store, Platform.DESKTOP, nodeIsLocal = true, storeIsPrivate = true).also { it.load(isFirstRun = true) }
        val s = lock.state.value
        assertTrue(s.changeable, "a computer whose node is on it may turn it off")
        assertFalse(s.required, "off by default for a new install")
        assertEquals("false", store.map[SignInLock.KEY], "stored, so the next launch is not taken for an old install")
        assertEquals(session, sessionToTry(s, liveSession = null, storedSession = session))
        assertEquals(LaunchRoute.HOME, launchRoute(s, session, needsSignIn = false))
        assertEquals(SessionEndedDoor.SHEET, sessionEndedDoor(s))
        assertEquals("mobile.signin_lock_desc_desktop", signInLockDescKey(Platform.DESKTOP), "the row says who else could open it")
    }

    @Test
    fun a_computer_installed_before_407_keeps_sign_in_every_time_until_turned_off_with_one_sign_in() = runTest {
        for (method in listOf(SignInMethod.PASSWORD, SignInMethod.GOOGLE, null)) {
            val store = MapStore(method?.let { mutableMapOf(SignInMethod.STORAGE_KEY to it.stored) } ?: mutableMapOf())
            val clock = FakeClock()
            val lock = SignInLock(store, Platform.DESKTOP, nodeIsLocal = true, now = clock.now, storeIsPrivate = true)
                .also { it.load(isFirstRun = false) }
            assertTrue(lock.state.value.required, "$method: a computer never opened without asking before")
            assertEquals("true", store.map[SignInLock.KEY])
            assertNull(sessionToTry(lock.state.value, null, session), "$method: a fresh launch still signs in")
            assertEquals(TurnOffAnswer.NEEDS_SIGN_IN, lock.requestTurnOff(), "$method: off takes one sign-in")
            lock.onInteractiveSignIn()
            assertFalse(lock.state.value.required, "$method: off after the sign-in")
            assertEquals("false", store.map[SignInLock.KEY])
        }
    }

    @Test
    fun a_computer_on_a_node_elsewhere_stays_fixed_on() = runTest {
        val lock = SignInLock(MapStore(mutableMapOf(SignInLock.KEY to "false")), Platform.DESKTOP, nodeIsLocal = false, storeIsPrivate = true)
            .also { it.load(false) }
        assertEquals(SignInLockFixedReason.REMOTE_NODE, lock.state.value.fixedReason)
        assertTrue(lock.state.value.required)
        assertNull(sessionToTry(lock.state.value, null, session))
        // And a switch to its own node opens the choice.
        lock.setNodeIsLocal(true)
        assertTrue(lock.state.value.changeable)
        lock.setNodeIsLocal(false)
        assertEquals(SignInLockFixedReason.REMOTE_NODE, lock.state.value.fixedReason)
    }

    @Test
    fun a_phone_pointed_at_a_node_on_another_machine_keeps_sign_in_as_it_was() = runTest {
        val lock = phoneLock()
        lock.setNodeIsLocal(false)
        val s = lock.state.value
        assertEquals(SignInLockFixedReason.REMOTE_NODE, s.fixedReason)
        assertTrue(s.required)
        assertNull(sessionToTry(s, null, session))
        assertEquals(SessionEndedDoor.LOGIN, sessionEndedDoor(s))
    }

    @Test
    fun a_session_this_process_already_holds_is_kept_everywhere() = runTest {
        val desktop = fixedDesktop(MapStore()).also { it.load(false) }.state.value
        assertEquals(session, sessionToTry(desktop, liveSession = session, storedSession = null))
    }

    @Test
    fun nothing_is_opened_before_the_setting_is_read() {
        val unread = SignInLock(MapStore(mutableMapOf(SignInLock.KEY to "false")), Platform.ANDROID).state.value
        assertFalse(unread.loaded)
        assertNull(sessionToTry(unread, null, session))
    }

    @Test
    fun no_kept_session_is_login() = runTest {
        val lock = phoneLock().state.value
        assertEquals(LaunchRoute.LOGIN, launchRoute(lock, sessionToTry(lock, null, null), needsSignIn = false))
    }

    // ── A 401 ─────────────────────────────────────────────────────────────────

    @Test
    fun a_401_with_a_working_silent_path_shows_nothing() = runTest {
        val tm = TokenManager(backgroundScope)
        tm.setSilentSignInCallback { SilentSignInResult.Success("eyJ.a.b", provider = "google") }
        tm.checkAndRefreshToken(session)
        tm.on401Error()
        runCurrent()
        assertFalse(tm.needsInteractiveLogin.value)
        assertNull(tm.sessionEndReason.value)
    }

    @Test
    fun a_401_for_a_session_since_replaced_is_not_believed() = runTest {
        val tm = TokenManager(backgroundScope)
        var silentAsked = false
        tm.setSilentSignInCallback { silentAsked = true; SilentSignInResult.NeedsInteractiveLogin(4) }
        tm.setSessionCheck { true }
        tm.on401Error()
        runCurrent()
        assertFalse(tm.needsInteractiveLogin.value, "the node says the session held now is live")
        assertFalse(silentAsked, "so nothing is renewed and nobody is asked")
    }

    @Test
    fun a_401_with_no_silent_path_opens_the_sheet_on_a_phone_not_login() = runTest {
        val tm = TokenManager(backgroundScope)
        tm.setSilentSignInCallback { SilentSignInResult.NeedsInteractiveLogin(4) }
        tm.setSessionCheck { false }
        tm.checkAndRefreshToken(session)
        tm.on401Error()
        runCurrent()
        assertTrue(tm.needsInteractiveLogin.value)
        assertEquals(SessionEndReason.NODE_ENDED, tm.sessionEndReason.value)

        val lock = phoneLock().state.value
        assertEquals(SessionEndedDoor.SHEET, sessionEndedDoor(lock))
        assertEquals(LaunchRoute.HOME_WITH_SIGN_IN_SHEET, launchRoute(lock, session, needsSignIn = true))
        assertEquals(SignInSheetReason.SESSION_ENDED, sheetReasonFor(tm.sessionEndReason.value))
    }

    @Test
    fun the_sheet_stays_a_sheet_with_the_lock_on() = runTest {
        val lock = phoneLock(store = MapStore(mutableMapOf(SignInLock.KEY to "true"))).state.value
        assertEquals(SessionEndedDoor.SHEET, sessionEndedDoor(lock))
    }

    @Test
    fun an_apple_id_that_removed_the_app_says_so() = runTest {
        val tm = TokenManager(backgroundScope)
        tm.setSilentSignInCallback {
            silentResultFromNative(NativeSignInResult.Error("4: $APPLE_ID_REMOVED"))
        }
        tm.on401Error()
        runCurrent()
        assertTrue(tm.needsInteractiveLogin.value)
        assertEquals(SessionEndReason.PROVIDER_REMOVED, tm.sessionEndReason.value)
        assertEquals(SignInSheetReason.PROVIDER_REMOVED, sheetReasonFor(tm.sessionEndReason.value))

        // A fresh sign-in retires both the flag and the reason.
        tm.clearInteractiveLoginNeeded()
        assertNull(tm.sessionEndReason.value)
    }

    @Test
    fun the_native_silent_answers_map_as_before() {
        assertEquals(
            SilentSignInResult.NeedsInteractiveLogin(4),
            silentResultFromNative(NativeSignInResult.Error("4: SIGN_IN_REQUIRED")),
        )
        assertEquals(SilentSignInResult.NeedsInteractiveLogin(12500), silentResultFromNative(NativeSignInResult.Cancelled))
        assertEquals(SilentSignInResult.Error("7: network"), silentResultFromNative(NativeSignInResult.Error("7: network")))
        val ok = silentResultFromNative(NativeSignInResult.Success("tok", "u", "e@x", null, "apple"))
        assertEquals(SilentSignInResult.Success("tok", "e@x", "apple"), ok)
    }

    @Test
    fun a_stale_billing_credential_never_becomes_a_sign_in() = runTest {
        val tm = TokenManager(backgroundScope)
        tm.setSilentSignInCallback { SilentSignInResult.NeedsInteractiveLogin(4) }
        tm.setSessionCheck { false }
        tm.onBillingCredentialRejected()
        runCurrent()
        assertTrue(tm.billingCredentialStale.value)
        assertFalse(tm.needsInteractiveLogin.value, "billing staleness is a credits state, never the sheet")
        assertNull(tm.sessionEndReason.value)
    }

    @Test
    fun an_already_exchanged_token_is_not_exchanged_again() = runTest {
        val tm = TokenManager(backgroundScope)
        var exchanges = 0
        tm.setOnTokenRefreshed { _, _ -> exchanges++ }
        tm.handleNewToken("eyJ.a.b", "apple", exchange = false)
        assertEquals(0, exchanges)
        tm.handleNewToken("eyJ.a.b", "apple")
        assertEquals(1, exchanges)
    }

    @Test
    fun a_password_owner_has_no_provider_silent_path() {
        assertFalse(providerSilentPathApplies(SignInMethod.PASSWORD))
        assertTrue(providerSilentPathApplies(SignInMethod.GOOGLE))
        assertTrue(providerSilentPathApplies(null))
    }

    // ── The sheet offers the way the person signed in ─────────────────────────

    @Test
    fun the_sheet_offers_the_first_run_way_in() {
        assertEquals(SignInSheetOffer(SignInMethod.APPLE, false, false), signInSheetOffer(SignInMethod.APPLE, SignInMethod.APPLE))
        assertEquals(SignInSheetOffer(SignInMethod.GOOGLE, false, false), signInSheetOffer(SignInMethod.GOOGLE, SignInMethod.GOOGLE))
        assertEquals(SignInSheetOffer(null, true, false), signInSheetOffer(SignInMethod.PASSWORD, SignInMethod.GOOGLE))
        assertEquals(SignInSheetOffer(SignInMethod.APPLE, true, false), signInSheetOffer(null, SignInMethod.APPLE))
        // A Google owner on a build with no Google control: Login has the browser door.
        assertEquals(SignInSheetOffer(null, false, true), signInSheetOffer(SignInMethod.GOOGLE, SignInMethod.APPLE))
    }

    // ── The setting ───────────────────────────────────────────────────────────

    @Test
    fun the_lock_on_shows_login_at_every_cold_start() = runTest {
        val lock = phoneLock(store = MapStore(mutableMapOf(SignInLock.KEY to "true"))).state.value
        assertTrue(lock.required && lock.changeable)
        val tried = sessionToTry(lock, liveSession = null, storedSession = session)
        assertNull(tried)
        assertEquals(LaunchRoute.LOGIN, launchRoute(lock, tried, needsSignIn = false))
    }

    @Test
    fun the_lock_on_shows_login_after_five_minutes_in_the_background() = runTest {
        val clock = FakeClock()
        val lock = phoneLock(store = MapStore(mutableMapOf(SignInLock.KEY to "true")), clock = clock)

        lock.onBackground()
        clock.ms += SignInLock.BACKGROUND_GRACE_MS
        assertFalse(lock.onForeground(), "exactly five minutes is not more than five")

        lock.onBackground()
        clock.ms += SignInLock.BACKGROUND_GRACE_MS + 1
        assertTrue(lock.onForeground(), "past five minutes: Login")

        assertFalse(lock.onForeground(), "a return with no departure is nothing")
    }

    @Test
    fun the_lock_off_never_shows_login_on_return() = runTest {
        val clock = FakeClock()
        val lock = phoneLock(clock = clock)
        lock.onBackground()
        clock.ms += 24L * 60 * 60 * 1000
        assertFalse(lock.onForeground())
    }

    /**
     * The setting is this device's, and it locks the app wherever it stands: connected to another device, where a sign-in at
     * every start is fixed on for everybody, that one's chats opened after any time away. Off at home, nobody is asked anew.
     */
    @Test
    fun the_setting_at_home_locks_the_app_at_another_device_too() = runTest {
        for (platform in listOf(Platform.IOS, Platform.ANDROID, Platform.DESKTOP)) for (on in listOf(true, false)) for (local in listOf(true, false)) for (minutes in listOf(4, 6)) {
            val clock = FakeClock()
            val lock = phoneLock(store = MapStore(mutableMapOf(SignInLock.KEY to "$on")), clock = clock, platform = platform)
            lock.setNodeIsLocal(local)
            lock.onBackground(); clock.ms += minutes * 60_000L
            val at = "$platform, on=$on, at home=$local, $minutes minutes"
            assertEquals(on && minutes == 6, lock.onForeground(), at)
            // A session kept for the way back is over at another device in any case: a sign-in is required there at every start.
            assertEquals((on || !local) && minutes == 6, lock.wasAwayLong, at)
            assertFalse(lock.onForeground(), "$at: a return with no departure is nothing"); assertFalse(lock.wasAwayLong, at)
        }
        // Web and a computer whose store others can read are as they were, wherever they stand.
        for (local in listOf(true, false)) {
            val clock = FakeClock()
            for (lock in listOf(fixedDesktop(MapStore(mutableMapOf(SignInLock.KEY to "true")), clock), SignInLock(MapStore(mutableMapOf(SignInLock.KEY to "true")), Platform.WEB, now = clock.now))) {
                lock.load(isFirstRun = false); lock.setNodeIsLocal(local)
                lock.onBackground(); clock.ms += 6 * 60_000L
                assertFalse(lock.onForeground(), "at home=$local")
            }
        }
    }

    @Test
    fun a_fixed_computer_never_locks_on_return() = runTest {
        val clock = FakeClock()
        val lock = fixedDesktop(MapStore(), clock).also { it.load(false) }
        lock.onBackground()
        clock.ms += 60L * 60 * 1000
        assertFalse(lock.onForeground(), "desktop sign-in is unchanged: no new lock")
    }

    @Test
    fun a_new_install_defaults_off_and_keeps_that_answer() = runTest {
        val store = MapStore()
        val lock = phoneLock(store = store, firstRun = true)
        assertFalse(lock.state.value.required)
        assertEquals("false", store.map[SignInLock.KEY], "stored, so the next launch is not taken for an old install")

        // The next launch: the node is owned now, the method is password — the stored answer stands.
        store.map[SignInMethod.STORAGE_KEY] = "password"
        val next = phoneLock(store = store, firstRun = false)
        assertFalse(next.state.value.required)
    }

    @Test
    fun an_existing_password_install_migrates_to_on() = runTest {
        val store = MapStore(mutableMapOf(SignInMethod.STORAGE_KEY to "password"))
        val lock = phoneLock(store = store, firstRun = false)
        assertTrue(lock.state.value.required, "updating never makes anything weaker")
        assertEquals("true", store.map[SignInLock.KEY])
    }

    @Test
    fun an_existing_install_whose_sign_in_was_never_recorded_migrates_to_off() = runTest {
        // Eric, 2026-12-10: reverses the conservative default (it was ON).
        val store = MapStore()
        assertFalse(phoneLock(store = store, firstRun = false).state.value.required)
        assertEquals("false", store.map[SignInLock.KEY], "stored, so the answer does not change at the next launch")
    }

    @Test
    fun an_existing_provider_install_migrates_to_off() = runTest {
        for (m in listOf("google", "apple")) {
            val store = MapStore(mutableMapOf(SignInMethod.STORAGE_KEY to m))
            assertFalse(phoneLock(store = store, firstRun = false).state.value.required, m)
        }
    }

    @Test
    fun turning_it_off_takes_one_sign_in() = runTest {
        val store = MapStore(mutableMapOf(SignInLock.KEY to "true"))
        val lock = phoneLock(store = store)

        assertEquals(TurnOffAnswer.NEEDS_SIGN_IN, lock.requestTurnOff())
        assertTrue(lock.state.value.turnOffPending)
        assertTrue(lock.state.value.required, "still on until the sign-in")

        lock.onInteractiveSignIn()
        assertFalse(lock.state.value.required)
        assertFalse(lock.state.value.turnOffPending)
        assertEquals("false", store.map[SignInLock.KEY])
    }

    @Test
    fun a_cancelled_turn_off_leaves_it_on() = runTest {
        val lock = phoneLock(store = MapStore(mutableMapOf(SignInLock.KEY to "true")))
        lock.requestTurnOff()
        lock.cancelTurnOff()
        lock.onInteractiveSignIn()
        assertTrue(lock.state.value.required, "a later sign-in does not finish a cancelled request")
    }

    @Test
    fun a_sign_in_minutes_ago_is_enough_to_turn_it_off() = runTest {
        val clock = FakeClock()
        val lock = phoneLock(store = MapStore(mutableMapOf(SignInLock.KEY to "true")), clock = clock)
        lock.onInteractiveSignIn()
        clock.ms += 60_000
        assertEquals(TurnOffAnswer.DONE, lock.requestTurnOff())
        assertFalse(lock.state.value.required)
    }

    @Test
    fun turning_it_on_needs_nothing_and_desktop_cannot_turn_it_off() = runTest {
        val lock = phoneLock()
        lock.turnOn()
        assertTrue(lock.state.value.required)

        val desktop = fixedDesktop(MapStore()).also { it.load(false) }
        assertEquals(TurnOffAnswer.NOT_CHANGEABLE, desktop.requestTurnOff())
        desktop.chooseAtFirstRun(false)
        assertTrue(desktop.state.value.required)
    }

    @Test
    fun the_wizard_chooses_at_first_run() = runTest {
        val store = MapStore()
        val lock = phoneLock(store = store, firstRun = true)
        lock.chooseAtFirstRun(true)
        assertTrue(lock.state.value.required)
        assertEquals("true", store.map[SignInLock.KEY])
    }

    // ── Keeping the node session alive ────────────────────────────────────────

    @Test
    fun a_live_session_is_renewed_when_due_and_only_then() = runTest {
        val clock = FakeClock()
        var asked = 0
        val renewal = SessionRenewal(refresh = { asked++; SessionRefreshAnswer.Renewed("sess:wa:new.mac") }, now = clock.now)

        assertEquals("sess:wa:new.mac", renewal.renewIfDue(session), "launch: renewed")
        assertNull(renewal.renewIfDue("sess:wa:new.mac"), "not again within the interval")
        clock.ms += SessionRenewal.RENEW_EVERY_MS
        assertEquals("sess:wa:new.mac", renewal.renewIfDue("sess:wa:new.mac"))
        assertEquals(2, asked)

        renewal.onFreshSession()
        assertNull(renewal.renewIfDue(session), "a session minted by a sign-in just now is not renewed")
    }

    @Test
    fun only_node_sessions_are_renewed_and_a_refusal_changes_nothing() = runTest {
        var asked = 0
        val refused = SessionRenewal(refresh = { asked++; SessionRefreshAnswer.Refused })
        assertNull(refused.renewIfDue("eyJhbGciOiJSUzI1NiJ9.e30.sig"))
        assertNull(refused.renewIfDue(null))
        assertEquals(0, asked)
        assertNull(refused.renewIfDue(session))
        assertNull(refused.renewIfDue(session), "a refusal does not start the interval")
        assertEquals(2, asked)

        var notServedAsks = 0
        val old = SessionRenewal(refresh = { notServedAsks++; SessionRefreshAnswer.NotServed })
        old.renewIfDue(session)
        old.renewIfDue(session)
        assertEquals(1, notServedAsks, "a node without refresh is asked once")
    }

    @Test
    fun refresh_and_liveness_answers_classify() {
        assertEquals(SessionRefreshAnswer.Renewed("sess:x"), sessionRefreshAnswer(200, "sess:x"))
        assertEquals(SessionRefreshAnswer.Unanswered, sessionRefreshAnswer(200, null))
        assertEquals(SessionRefreshAnswer.Refused, sessionRefreshAnswer(401, null))
        assertEquals(SessionRefreshAnswer.NotServed, sessionRefreshAnswer(404, null))
        assertEquals(SessionRefreshAnswer.Unanswered, sessionRefreshAnswer(503, null))
        assertEquals(true, sessionLivenessFromStatus(200))
        assertEquals(false, sessionLivenessFromStatus(401))
        assertNull(sessionLivenessFromStatus(500))
    }
}
