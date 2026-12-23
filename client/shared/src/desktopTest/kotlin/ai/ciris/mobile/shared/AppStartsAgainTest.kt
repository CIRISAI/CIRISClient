package ai.ciris.mobile.shared

import ai.ciris.mobile.shared.auth.AppStore
import ai.ciris.mobile.shared.auth.PreviousName
import ai.ciris.mobile.shared.auth.KEPT_THROUGH_START_OVER
import ai.ciris.mobile.shared.auth.REMEMBER_TOKEN_KEY
import ai.ciris.mobile.shared.auth.forgetEndedSession
import ai.ciris.mobile.shared.ceg.PersonNames
import ai.ciris.mobile.shared.platform.DebugLogBuffer
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * AFTER START OVER THE APP IS AS IT OPENS (CIRISClient#643): the wizard on its first step, once.
 *
 * On a real node the wizard came back on "You're all set", because its view model had lived on, and finished itself
 * again every second and a half until the app was closed.
 */
class AppStartsAgainTest {
    private val activity = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }

    @BeforeTest fun setup() = Dispatchers.setMain(UnconfinedTestDispatcher())
    private val made = mutableListOf<ViewModel>()
    @AfterTest fun tearDown() {
        ai.ciris.mobile.shared.viewmodels.stopViewModels(made)
        activity.viewModelStore.clear()
        Dispatchers.resetMain()
        PersonNames.forgetAll()
        ScreenResume.held = null
    }

    /** A wizard that, like the real one, keeps the step it reached for as long as it lives. */
    private class Wizard : ViewModel() {
        var finished by mutableStateOf(false)
        val work: CoroutineScope = viewModelScope
        init { viewModelScope.launch { awaitCancellation() } }
    }

    private fun FirstRunKit.Scene.settle() = repeat(4) { Snapshot.sendApplyNotifications(); frames(2) }

    @Test
    fun aFinishedWizardIsNotTheNextSessions() {
        val wizards = mutableListOf<Wizard>()
        val opened = mutableListOf<Boolean>()
        val notices = mutableListOf<String?>()
        lateinit var again: (String?) -> Unit
        lateinit var token: (String?) -> Unit
        var callsLeft = 0
        var held: String? = null
        FirstRunKit.Scene(300, 300, 1f) {
            CompositionLocalProvider(LocalViewModelStoreOwner provides activity) {
                AppSession { session, startAgain ->
                    val w = viewModel { Wizard() }
                    var t by remember { mutableStateOf<String?>(null) }
                    again = startAgain; token = { t = it }; held = t
                    LaunchedEffect(Unit) { made += w; wizards += w; opened += w.finished; notices += session.notice
                        if (session.number == 0) session.endings += { callsLeft++ }
                    }
                }
            }
        }.use { s ->
            s.settle()
            wizards.single().finished = true
            token("sess:before")
            ScreenResume.held = Screen.Interact
            s.settle()
            assertEquals("sess:before", held)

            val old = again
            old("still running")
            s.settle()
            assertEquals(2, wizards.size)
            assertNotSame(wizards[0], wizards[1])
            assertEquals(listOf(false, false), opened, "it opens on its first step")
            assertNull(held, "nothing remembered crosses either")
            assertNull(ScreenResume.held)
            assertEquals(listOf(null, "still running"), notices)
            assertFalse(wizards[0].work.isActive, "the ended session's work is stopped, not only forgotten")
            assertTrue(wizards[1].work.isActive)
            assertEquals(1, callsLeft, "a call still on is left, with its camera and microphone")

            // ONCE. The ended session's screen may call again; that is not another start.
            old(null)
            s.settle()
            assertEquals(2, wizards.size, "started again a second time")
        }
    }

    @Test
    fun anActivityMadeAgainKeepsTheSessionAndItsViewModels() {
        val seen = mutableListOf<Wizard>()
        repeat(2) {
            FirstRunKit.Scene(300, 300, 1f) {
                CompositionLocalProvider(LocalViewModelStoreOwner provides activity) {
                    AppSession { _, _ -> val w = viewModel { Wizard() }; LaunchedEffect(Unit) { made += w; seen += w } }
                }
            }.use { it.settle() }
        }
        assertEquals(2, seen.size)
        assertTrue(seen[0] === seen[1], "a configuration change is not a restart (CIRISClient#476)")
        assertTrue(seen[0].work.isActive)
    }

    @Test
    fun theRealWizardOpensOnItsFirstStepAgain() {
        val steps = mutableListOf<Any>()
        val vms = mutableListOf<ai.ciris.mobile.shared.viewmodels.SetupViewModel>()
        lateinit var again: (String?) -> Unit
        FirstRunKit.Scene(300, 300, 1f) {
            CompositionLocalProvider(LocalViewModelStoreOwner provides activity) {
                AppSession { _, startAgain ->
                    val w = viewModel(key = "setup-false") {
                        ai.ciris.mobile.shared.viewmodels.SetupViewModel(
                            ai.ciris.mobile.shared.ui.screens.noNode(""), signInAlwaysRequired = false, nativeProviderSignIn = false,
                        )
                    }
                    val st by w.state.collectAsState()
                    again = startAgain
                    LaunchedEffect(Unit) { made += w; vms += w; steps += st.step }
                }
            }
        }.use { s ->
            s.settle()
            val last = ai.ciris.mobile.shared.viewmodels.WizardStep.entries.last()
            vms.single().goTo(last)
            assertEquals(last, vms.single().state.value.step, "it stands on its last step")
            again(null)
            s.settle()
            assertEquals(2, vms.size)
            assertEquals(steps[0], steps[1], "Start over opened the wizard where it had ended")
        }
    }

    // ── What this app keeps on the device ────────────────────────────────────

    private class Kept(val m: MutableMap<String, String>) : AppStore {
        override suspend fun get(key: String) = m[key]
        override suspend fun save(key: String, value: String) { m[key] = value }
        override suspend fun clear() = m.clear()
    }

    private fun stored() = Kept(
        (KEPT_THROUGH_START_OVER.associateWith { "look" } + mapOf(
            "access_token" to "t", REMEMBER_TOKEN_KEY to "r", "sign_in_method" to "password", PersonNames.OWN_STORE_KEY to "k\nMe",
            "llm_provider" to "openai", "api_key_openai" to "sk", "local_community_intent" to "yes", "a_key_added_later" to "x",
        )).toMutableMap(),
    )

    @Test
    fun startOverKeepsHowTheAppLooksAndNothingOfThePersonsSession() = runBlocking {
        val s = stored()
        PersonNames.learnOwn("k", "Me")
        forgetEndedSession(s, everything = false)
        // One thing goes along to the next setup: the name that leads back to the same CIRIS ID.
        assertEquals(KEPT_THROUGH_START_OVER.toSet() + PreviousName.NEXT_KEY, s.m.keys)
        assertEquals(PreviousName("Me", leads = true), PreviousName.of(s.m[PreviousName.NEXT_KEY]))
        assertNull(PersonNames.known("k"))
    }

    @Test
    fun eraseEverythingKeepsNothing() = runBlocking {
        val s = stored()
        DebugLogBuffer.add("INFO", "t", "a line of the person's session")
        forgetEndedSession(s, everything = true)
        assertTrue(s.m.isEmpty(), "${s.m.keys}")
        assertTrue(DebugLogBuffer.entries.value.isEmpty())
    }
}
