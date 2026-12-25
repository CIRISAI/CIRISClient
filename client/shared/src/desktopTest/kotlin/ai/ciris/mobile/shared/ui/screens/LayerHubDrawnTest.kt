package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.Screen
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ClientMembershipInvites
import ai.ciris.mobile.shared.ceg.PersonNames
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.nav.CohortScope
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.PageOnNode.Companion.english
import ai.ciris.mobile.shared.ui.screens.commons.LayerHubScreen
import ai.ciris.mobile.shared.ui.shell.DestinationsShell
import ai.ciris.mobile.shared.ui.shell.SHELL_CARD_TITLE_TAG
import ai.ciris.mobile.shared.viewmodels.CommunitiesViewModel
import ai.ciris.mobile.shared.viewmodels.GroupNode
import ai.ciris.mobile.shared.viewmodels.InvitationsViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * **The layer hub** (CSD-050): what each of its hubs draws, without and with an AI assistant. The page asks nothing
 * itself, so its card declares no case and no test here names one; and no press of the app opens it, so it is drawn here
 * the way the arms of CIRISApp.kt would draw it.
 */
class LayerHubDrawnTest {
    private val made = mutableListOf<ViewModel>()
    private var savedWords = LocalizationHelper.getManager()

    @BeforeTest fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        savedWords = LocalizationHelper.getManager()
        LocalizationHelper.setManager(FirstRunKit.english)
        PersonNames.forgetAll()
        FirstRunKit.arm()
    }

    @AfterTest fun tearDown() {
        FirstRunKit.disarm()
        stopViewModels(made)
        PersonNames.forgetAll()
        LocalizationHelper.setManager(savedWords)
        Dispatchers.resetMain()
    }

    private val left = mutableListOf<String>()

    /** The hub of [scope] as its arm draws it; [HOUSEHOLD] stands for the household panel, which is CSD-100's. */
    private fun onHub(scope: CohortScope, hasAgent: Boolean, test: PageOnNode.() -> Unit) = PageOnNode {
        LayerHubScreen(
            scope = scope,
            hasAgent = hasAgent,
            onOpenEnvironment = if (scope == CohortScope.LOCAL_COMMUNITY) ({ left += "environment" }) else null,
            onOpenDelegations = if (scope == CohortScope.FAMILY) ({ left += "delegations" }) else null,
            familyContent = if (scope == CohortScope.FAMILY) ({ Text(HOUSEHOLD, Modifier.testable(HOUSEHOLD)) }) else null,
        )
    }.use { page ->
        page.until("the hub is drawn") { page.drawn(PAGE) }
        page.test()
    }

    @Test
    fun justMeNamesTheThreeThingsItIsToHoldAndSaysOfEachThatItIsntThereYet() {
        val notYet = english("mobile.chat_moderation_not_on_this_node")
        assertEquals("This isn't available on this device yet.", notYet)
        for (hasAgent in listOf(false, true)) onHub(CohortScope.AGENT, hasAgent) {
            assertEquals(listOf(IDENTITIES, POLICIES, TRUST, PAGE, NAME).sorted(), tags())
            assertEquals("Just me", text(NAME))
            // The whole page: nothing of an AI assistant, whose hub this once was, and nothing described that isn't drawn.
            assertEquals(listOf("Just me", "Identities", notYet, "Trust", notYet, "Trust policies", notYet), words())
            assertEquals(listOf("Identities", notYet), words(IDENTITIES))
            assertEquals(listOf("Trust", notYet), words(TRUST))
            assertEquals(listOf("Trust policies", notYet), words(POLICIES))
            assertTrue(tags().none { pressable(it) }, "there is nothing to press")
        }
    }

    @Test
    fun familyIsTheHouseholdAndUnderItTheWayToWhoActsForThePerson() {
        for (hasAgent in listOf(false, true)) onHub(CohortScope.FAMILY, hasAgent) {
            assertEquals(listOf(PAGE, NAME, HOUSEHOLD, DELEGATIONS, OPEN_DELEGATIONS).sorted(), tags())
            assertEquals("Family", text(NAME))
            assertEquals(
                listOf("Family", HOUSEHOLD, "Delegation", english("mobile.delegations_subtitle"), english("nav.surface.delegations")),
                words(),
                "the name with no line under it, the household, then the card",
            )
            left.clear()
            press(OPEN_DELEGATIONS)
            assertEquals(listOf("delegations"), left)
        }
    }

    @Test
    fun localCommunitySaysWhatItIsAndThatItIsntThereYet() = onHub(CohortScope.LOCAL_COMMUNITY, hasAgent = false) {
        val notYet = english("mobile.local_community_not_available") + " " + english("mobile.local_community_chats_in_communities")
        assertEquals(listOf(PAGE, NAME, EXPLAINER, NOT_AVAILABLE).sorted(), tags())
        assertEquals("Local community", text(NAME))
        assertEquals(listOf("Local community", english("commons.layer.local_community.subtitle"), english("mobile.local_community_body"), notYet), words())
        assertEquals(notYet, text(NOT_AVAILABLE))
        assertTrue(tags().none { pressable(it) }, "there is nothing to press")
    }

    /** The Environment page belongs to an AI assistant, so its card is there only with one. */
    @Test
    fun withAnAssistantLocalCommunityAlsoOpensTheEnvironment() = onHub(CohortScope.LOCAL_COMMUNITY, hasAgent = true) {
        assertEquals(listOf(PAGE, NAME, EXPLAINER, NOT_AVAILABLE, ENVIRONMENT, OPEN_ENVIRONMENT).sorted(), tags())
        // What the card says of that page is what its items are sorted into, and not another thing of the same name.
        val title = english("commons.federation.environment_graph.title")
        assertEquals(listOf(title, "Want · Need · Have · Can Borrow · Can Barter", title), words(ENVIRONMENT))
        press(OPEN_ENVIRONMENT)
        assertEquals(listOf("environment"), left)
    }

    /** The app's top bar stands over the page and names it as well: with the name the page says, and not a second one above it. */
    @Test
    fun theTopBarOverTheHubOfACircleSaysTheCirclesNameToo() {
        val hubs = listOf(
            Triple(Screen.LayerAgent, CohortScope.AGENT, "Just me"),
            Triple(Screen.LayerFamily, CohortScope.FAMILY, "Family"),
            Triple(Screen.LayerLocalCommunity, CohortScope.LOCAL_COMMUNITY, "Local community"),
        )
        for ((screen, scope, name) in hubs) PageOnNode {
            DestinationsShell(screen, hasAgent = false, hostsComposer = false, onBack = null, onDestination = {}, onStop = null, onOpen = {}) {
                LayerHubScreen(scope)
            }
        }.use { page ->
            page.until("the hub is drawn") { page.drawn(PAGE) }
            assertEquals(name, page.text(NAME))
            assertEquals(listOf(name), page.words(SHELL_CARD_TITLE_TAG), "the top bar over $name")
        }
    }

    /** Both arms, the communities' and the affiliations': the group section, and under it no second list with nobody in it. */
    @Test
    fun communitiesAndAffiliationsIsTheGroupSectionAndNothingOfThePagesOwn() {
        for (tier in listOf("community", "affiliations")) for (hasAgent in listOf(false, true)) GroupNode().use { node ->
            val api = CIRISApiClient(node.url)
            val groups = CommunitiesViewModel(api, tier) { node.url }.also { made += it }
            val mine = InvitationsViewModel(ClientMembershipInvites(api, node.url)).also { made += it }
            PageOnNode {
                LayerHubScreen(CohortScope.GLOBAL_COMMUNITIES, hasAgent, communities = groups, onOpenModeration = {}, invitations = mine)
            }.use { page ->
                page.until("the group section is drawn") { page.text(CommunityTags.ROOMS_STATE) in listOf("populated", "empty") }
                page.settled(node)
                val own = listOf(IDENTITIES, TRUST, POLICIES, EXPLAINER, NOT_AVAILABLE, ENVIRONMENT, OPEN_ENVIRONMENT, DELEGATIONS, OPEN_DELEGATIONS)
                assertEquals(emptyList(), own.filter { page.drawn(it) }, "$tier: ${page.tags()}")
                assertTrue(page.drawn(PAGE))
                assertEquals(listOf("Communities and affiliations", english("commons.layer.global_communities.subtitle")), page.words().take(2))
                assertEquals("Communities and affiliations", page.text(NAME))
            }
        }
    }

    private companion object {
        const val PAGE = "card_layer_hub_page"
        const val NAME = "txt_layer_hub_scope"
        const val IDENTITIES = "card_layer_hub_identities"
        const val TRUST = "card_layer_hub_trust"
        const val POLICIES = "card_layer_hub_policies"
        const val EXPLAINER = "card_layer_hub_local_community"
        const val NOT_AVAILABLE = "txt_layer_hub_not_available"
        const val ENVIRONMENT = "card_local_community_environment"
        const val OPEN_ENVIRONMENT = "btn_open_environment"
        const val DELEGATIONS = "card_layer_hub_delegations"
        const val OPEN_DELEGATIONS = "btn_layer_hub_open_delegations"
        const val HOUSEHOLD = "the household panel"
    }
}
