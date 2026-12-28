package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.AddDeviceOwnerApi
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.federation.*
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.WordScene
import ai.ciris.mobile.shared.ui.screens.federation.NetworkPeerDetailScreen
import ai.ciris.mobile.shared.viewmodels.AddDevicePhase
import ai.ciris.mobile.shared.viewmodels.AddDeviceSetupState
import ai.ciris.mobile.shared.viewmodels.ApproveDeviceViewModel
import ai.ciris.mobile.shared.viewmodels.NetworkPeerDetailViewModel
import ai.ciris.mobile.shared.viewmodels.PeerSidebandApi
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * A number two people or two devices compare stands there in one order, whichever way the page reads: 0.8.0 showed
 * "482 915" as "915 482" on a device set to Arabic, Persian or Urdu. Read from the picture.
 */
class ComparedNumbersTest {
    private val made = mutableListOf<ViewModel>()

    @BeforeTest fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined); FirstRunKit.arm() }
    @AfterTest fun tearDown() { stopViewModels(made); FirstRunKit.disarm(); Dispatchers.resetMain() }

    /** The columns of ink of [text] in [tag], as it is drawn on a page that reads [reads]. */
    private fun drawn(tag: String, text: String, reads: LayoutDirection, page: @Composable () -> Unit): List<Int> =
        WordScene(420, 2400, inFull = true) { CompositionLocalProvider(LocalLayoutDirection provides reads) { FirstRunKit.Themed(content = page) } }.use { s ->
            FirstRunKit.registered.clear()
            s.until(tag) { tag in FirstRunKit.registered }
            s.ink(s.laid(tag).first { it.text.layoutInput.text.text == text }.place)
        }

    private fun apart(a: List<Int>, b: List<Int>): Int = (0 until maxOf(a.size, b.size)).sumOf { abs((a.getOrNull(it) ?: 0) - (b.getOrNull(it) ?: 0)) }

    /** [right] is drawn on a page from the right as it is on one from the left, and not as [swapped] is there. */
    private fun oneOrder(tag: String, right: String, swapped: String, page: @Composable (String) -> Unit) {
        val here = drawn(tag, right, LayoutDirection.Ltr) { page(right) }
        val other = drawn(tag, swapped, LayoutDirection.Ltr) { page(swapped) }
        val there = drawn(tag, right, LayoutDirection.Rtl) { page(right) }
        val (toRight, toSwapped) = apart(there, here) to apart(there, other)
        assertTrue(apart(here, other) * 6 > here.sum(), "$tag: the two orders look alike, so nothing is told here (${apart(here, other)} apart, ${here.sum()} of ink)")
        assertTrue(toRight * 4 < toSwapped, "$tag: '$right' stands there as '$swapped' on a page from the right ($toRight apart from the one, $toSwapped from the other)")
    }

    private fun String.digits() = filter { it.isDigit() }

    @Test
    fun theNumberOnTheDeviceThatAsksToBeAdded() {
        fun state(code: String = "482915", words: String = "amber otter") = AddDeviceSetupState(phase = AddDevicePhase.REQUESTED, matchCode = code, matchWords = words.split(" "))
        oneOrder(AddDeviceTags.MATCH_CODE, "482 915", "915 482") { AddThisDeviceSection(state(code = it.digits()), "", {}, {}, {}) }
        oneOrder(AddDeviceTags.MATCH_WORDS, "amber otter", "otter amber") { AddThisDeviceSection(state(words = it), "", {}, {}, {}) }
    }

    @Test
    fun theNumberOnTheDeviceThatApproves() {
        class Owner(private val code: String) : AddDeviceOwnerApi {
            override suspend fun open(seconds: Long?) = OpenAddDeviceResponse(open = true, windowSecs = 600, code = "code", qrPayload = "qr")
            override suspend fun list() = AddDeviceList(open = true, windowSecsLeft = 500, requests = listOf(AddDeviceRow(link = 7, digits = code, words = listOf("amber", "otter"), shownSecsAgo = 20)))
            override suspend fun close() = error("not asked")
            override suspend fun confirm(link: Long) = error("not asked")
            override suspend fun deny(link: Long) = error("not asked")
            override suspend fun ageOnRecord(): String? = "adult"
        }
        val of = mutableMapOf<String, ApproveDeviceViewModel>()
        oneOrder(AddDeviceTags.requestCode("7"), "482 915", "915 482") { ApproveDeviceCard(viewModel = of.getOrPut(it) { ApproveDeviceViewModel(Owner(it.digits())).also { m -> made += m } }) }
    }

    @Test
    fun theSafetyNumberOfAPerson() {
        val key = "sam-0aeb"
        class Device(private val code: String) : PeerSidebandApi {
            private val peer = LocalPeerState(keyId = key, pubkeyEd25519Base64 = "AA==", canonical = false, trust = PeerTrustState.TRUSTED, refused = false, firstSeen = Instant.fromEpochSeconds(0))
            override suspend fun getFederationPeer(keyId: String) = FederationPeerDetailResponse(peer = peer)
            override suspend fun getFederationPeerSAS(keyId: String) = FederationPeerSASResponse(words = listOf("amber", "otter"), digits = code, keyId = key)
            override suspend fun setFederationPeerSASVerified(keyId: String, verified: Boolean) = error("not asked")
            override suspend fun setFederationPeerTrust(keyId: String, trust: PeerTrustState) = error("not asked")
            override suspend fun setFederationPeerAppearance(keyId: String, appearance: PeerAppearance) = error("not asked")
        }
        val none = CIRISApiClient(baseUrl = "http://127.0.0.1:1")
        val of = mutableMapOf<String, NetworkPeerDetailViewModel>()
        oneOrder("text_sas_digits", "482 915", "915 482") { NetworkPeerDetailScreen(none, key, of.getOrPut(it) { NetworkPeerDetailViewModel(none, key, Device(it.digits())).also { m -> made += m } }) }
    }
}
