package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.viewmodels.PinProblem
import ai.ciris.mobile.shared.platform.util.NodeCodeCodec
import ai.ciris.mobile.shared.platform.util.DecodedNodeCode
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.Declares
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.PageThread
import ai.ciris.mobile.shared.viewmodels.DevicePagesWire
import ai.ciris.mobile.shared.viewmodels.InteractViewModel
import ai.ciris.mobile.shared.viewmodels.NodeSwitcherViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The device menu on the AI assistant's page (CSD-010 §3, CSD-035): a switch pressed there is answered there. */
@OptIn(ExperimentalCoroutinesApi::class)
class NodeSwitcherPillTest {
    private val made = mutableListOf<ViewModel>()
    private val here = DevicePagesWire()
    private val boat = DevicePagesWire()
    private val savedNodeUrl = CIRISApiClient.LOCAL_NODE_URL
    private val savedWords = LocalizationHelper.getManager()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(PageThread)
        LocalizationHelper.setManager(FirstRunKit.english)
        CIRISApiClient.setLocalNodeUrl(here.url)
    }

    @AfterTest
    fun tearDown() {
        stopViewModels(made)
        here.close()
        boat.close()
        CIRISApiClient.setLocalNodeUrl(savedNodeUrl)
        LocalizationHelper.setManager(savedWords)
        Dispatchers.resetMain()
    }

    private fun SkillsScene.until(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!condition()) {
            assertTrue(System.currentTimeMillis() < end, "not in 20 s: $what. On the page: ${words()}")
            frames(2)
            Thread.sleep(10)
        }
        frames(6)
    }

    @Test
    fun aSwitchToADeviceThatIsTooOldIsSaidUnderTheMenuItWasPressedIn() {
        boat.answers[Declares.ROUTE] = 200 to Declares.OLD
        val client = here.client()
        val nodes = NodeSwitcherViewModel(client).also { made += it }
        val chat = InteractViewModel(client).also { made += it }
        runBlocking { nodes.reload() }
        nodes.saveProfile("Boat", boat.url)
        val said = "CIRIS on Boat is too old for this app. Update CIRIS there, then try again."

        SkillsScene(420, 900) { FirstRunKit.Themed { InteractScreen(chat, onNavigateBack = {}, nodeSwitcherViewModel = nodes) } }.use { page ->
            // What the Devices page was told is not said here.
            nodes.switchTo(nodes.profiles.value.last().copy(baseUrl = ""))
            page.until("the menu's button") { "This device" in page.words() }
            assertFalse(page.words().any { "Boat" in it }, "${page.words()}")

            page.tapOn("This device")
            page.until("the devices") { "Boat" in page.words() }
            page.tapOn("Boat")
            page.until("why it did not go through") { said in page.words() }
            assertEquals(here.url, client.baseUrl.trimEnd('/'))
            assertTrue("This device" in page.words(), "still the one in use: ${page.words()}")
        }
    }

    /** A list or a code can name any address: `http://` over the internet is refused before anything is asked of it. */
    @Test
    fun neitherTheListNorACodeLeadsToAnUnencryptedAddressOverTheInternet() {
        val client = here.client()
        val nodes = NodeSwitcherViewModel(client).also { made += it }
        val far = "http://192.0.2.7:4243"
        val said = "$far would send everything unencrypted over the internet, so the app doesn't connect to it. Use an address that begins with https://. For a device at home, use its number, such as http://192.168.1.20:4243."
        nodes.saveProfile("Boat", far)
        nodes.switchTo(nodes.profiles.value.last())
        assertEquals(said, nodes.error.value)
        assertEquals(here.url, client.baseUrl.trimEnd('/'))
        assertEquals(false, nodes.isSwitching.value, "nothing was asked")

        nodes.connectByNodeCode(NodeCodeCodec.encode(DecodedNodeCode("boat", "A".repeat(43) + "=", transportHint = far)))
        val end = System.nanoTime() + 5_000_000_000L
        while (nodes.bootstrap.value.inProgress && System.nanoTime() < end) Thread.sleep(10)
        assertEquals(PinProblem.UNENCRYPTED to said, nodes.bootstrap.value.run { pinProblem to error })
    }
}
