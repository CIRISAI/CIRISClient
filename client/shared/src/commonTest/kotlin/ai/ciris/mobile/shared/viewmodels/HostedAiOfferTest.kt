package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.OwnerHint
import ai.ciris.mobile.shared.models.SigninState
import ai.ciris.mobile.shared.models.SimpleResponse
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * CIRISClient#389: hosted AI is offered only to an owner who signed in with Google or Apple, and
 * each platform offers only the providers it may (Apple on iOS and macOS, Google everywhere except iOS).
 */
class HostedAiOfferTest {
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    @Test
    fun appleIsForIosAndMacosAndGoogleIsForEverythingButIos() {
        assertEquals(setOf("apple"), signInProvidersOn(SignInPlatform.IOS))
        assertEquals(setOf("apple", "google"), signInProvidersOn(SignInPlatform.MACOS))
        for (p in listOf(SignInPlatform.ANDROID, SignInPlatform.DESKTOP_OTHER, SignInPlatform.WEB)) {
            assertEquals(setOf("google"), signInProvidersOn(p), p.name)
        }
    }

    // csd-case: CSD-083 signin_read=ok
    @Test
    fun aNodeThatListsAppleInWebHoldDoesNotPutAppleOnLinuxWindowsOrTheWeb() {
        fun offered(webHold: List<String>, platform: SignInPlatform): String? = SetupUiState(
            build = SetupBuild(
                hasAgent = true, signInAlwaysRequired = true, nativeProviderSignIn = false,
                signInProviders = signInProvidersOn(platform),
            ),
            reads = SetupReads(signin = SigninState(webHold = webHold)),
        ).webHoldProvider

        assertEquals("google", offered(listOf("apple", "google"), SignInPlatform.DESKTOP_OTHER))
        assertNull(offered(listOf("apple"), SignInPlatform.DESKTOP_OTHER))
        assertNull(offered(listOf("apple"), SignInPlatform.WEB))
        // A Mac may offer Apple, and does only when the node lists it: nothing is offered from the matrix alone.
        assertEquals("apple", offered(listOf("apple", "google"), SignInPlatform.MACOS))
        assertEquals("google", offered(listOf("google"), SignInPlatform.MACOS))
        assertNull(offered(emptyList(), SignInPlatform.MACOS))
    }

    @Test
    fun onlyAnOwnerWhoSignsInWithAProviderIsOfferedHostedAi() {
        assertEquals(HostedAiOffer.OFFERED, hostedAiOfferFor(OwnerHint(auth_type = "oauth", oauth_provider = "google")))
        assertEquals(HostedAiOffer.OFFERED, hostedAiOfferFor(OwnerHint(auth_type = "oauth", oauth_provider = "Apple")))
        assertEquals(HostedAiOffer.LOCAL_OWNER, hostedAiOfferFor(OwnerHint(auth_type = "password", oauth_provider = null)))
        assertEquals(HostedAiOffer.LOCAL_OWNER, hostedAiOfferFor(OwnerHint(oauth_provider = "discord")))
        // A read that failed is not a local owner: nothing is offered and nothing is said.
        assertEquals(HostedAiOffer.UNKNOWN, hostedAiOfferFor(null))
    }

    /** Signing in with a provider is an account link, not the app's lock (#387). */
    @Test
    fun aProviderSignInDoesNotTurnOnRequireSignInEveryTime() {
        val phone = SetupBuild(hasAgent = true, signInAlwaysRequired = false, nativeProviderSignIn = true)
        val withProvider = SetupChanges(signIn = SignInChoice.Provider("google", "id-token", "sub", "a@example.com", "Ada"))
        assertEquals(true, hostedAiOffered(withProvider))
        assertEquals(false, requireSignInEffective(phone, withProvider))
        assertEquals(false, hostedAiOffered(SetupChanges(signIn = SignInChoice.Local())))
    }

    private fun settings(hint: suspend () -> OwnerHint?, sent: MutableList<String>) = LLMSettingsViewModel(
        CIRISApiClient("http://127.0.0.1:9", "tok"),
        ownerHint = hint,
        enableHosted = { sent += "enable"; SimpleResponse(success = false, message = "test") },
    ).also { made += it }

    @Test
    fun aLocalLoginOwnerCannotTurnHostedAiOnFromSettings() = runTest {
        val sent = mutableListOf<String>()
        val vm = settings({ OwnerHint(auth_type = "password") }, sent)
        vm.readHostedAiOffer()
        assertEquals(HostedAiOffer.LOCAL_OWNER, vm.hostedAiOffer.value)
        vm.enableCirisServices()
        assertEquals(emptyList(), sent, "nothing is sent for an owner who signs in locally")
    }

    @Test
    fun aProviderOwnerCanAndAnUnreadOwnerIsNotAssumedEither() = runTest {
        val sent = mutableListOf<String>()
        val unread = settings({ error("no answer") }, sent)
        unread.readHostedAiOffer()
        assertEquals(HostedAiOffer.UNKNOWN, unread.hostedAiOffer.value)
        unread.enableCirisServices()
        assertEquals(emptyList(), sent)

        val google = settings({ OwnerHint(auth_type = "oauth", oauth_provider = "google") }, sent)
        google.readHostedAiOffer()
        assertEquals(HostedAiOffer.OFFERED, google.hostedAiOffer.value)
        google.enableCirisServices()
        assertEquals(listOf("enable"), sent)
    }

    /** The node's order says nothing, a platform's rule narrows it, and the owner's own way stands first. */
    @Test
    fun theSignInsThatAreDrawn() {
        val mac = signInProvidersOn(SignInPlatform.MACOS); val pc = signInProvidersOn(SignInPlatform.DESKTOP_OTHER)
        assertEquals(listOf("apple", "google"), signInsToOffer(listOf("google", "Apple", "discord"), mac))
        assertEquals(listOf("google", "apple"), signInsToOffer(listOf("apple", "google"), mac, owner = "Google"))
        assertEquals(listOf("apple", "google"), signInsToOffer(listOf("apple", "google"), mac, owner = null))
        assertEquals(listOf("google"), signInsToOffer(listOf("apple", "google"), pc, owner = "apple"))
        assertEquals(emptyList(), signInsToOffer(null, mac))
    }

    /** `web_login` is the node's word; an older one says it with `web_hold`; one that says neither is not one that offers none. */
    @Test
    fun whatTheNodeCanCompleteIsReadInOnePlace() {
        assertEquals(listOf("apple"), SigninState(webLogin = listOf("apple"), webHold = listOf("google")).browserLogins)
        assertEquals(emptyList(), SigninState(webLogin = emptyList(), webHold = listOf("google")).browserLogins)
        assertEquals(listOf("google"), SigninState(webHold = listOf("google")).browserLogins)
        assertEquals(null, SigninState().browserLogins)
    }
}
