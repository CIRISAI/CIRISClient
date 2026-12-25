package ai.ciris.mobile.shared

import ai.ciris.mobile.shared.ui.nav.FLOW_ONLY_SURFACES
import ai.ciris.mobile.shared.ui.nav.NavSurface
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * THE ONE SHELL'S PLACEMENTS, PINNED (CSD-149 §2.7, §2.8; CIRISClient#547 phase 2).
 *
 * The grid of circles and tabs is gone, and with it `CirclesNavTest`. What it held that is still true of the app is
 * held here, against the destinations shell: every surface is reached from one destination, or is a flow, or is one of
 * the placements §2.8 and the card's gaps leave without a row; the node build is a subset of the agent build
 * (CIRISServer#479: a person on a bare node is never offered a door onto a wall); and a bare node can sign out.
 */
class ShellPlacementTest {

    private val allSurfaces: List<NavSurface> = listOf(
        NavSurface.Interact, NavSurface.Sessions, NavSurface.Tickets, NavSurface.Scheduler, NavSurface.Tools,
        NavSurface.Services, NavSurface.Logs, NavSurface.Transport, NavSurface.Telemetry, NavSurface.GraphMemory,
        NavSurface.Memory, NavSurface.WiseAuthority, NavSurface.LLMSettings, NavSurface.System, NavSurface.Runtime,
        NavSurface.Config, NavSurface.Skills, NavSurface.AgentSettings, NavSurface.HealthReputation,
        NavSurface.Users, NavSurface.Adapters, NavSurface.NetworkOps, NavSurface.Storage, NavSurface.Audit,
        NavSurface.Consent, NavSurface.Data, NavSurface.Trust, NavSurface.Nodes, NavSurface.ManageConsent,
        NavSurface.Contacts, NavSurface.Delegations, NavSurface.IdentityManagement, NavSurface.MyDevices,
        NavSurface.OwnedAgents, NavSurface.Accord, NavSurface.ProvisionAccordHolder, NavSurface.AccordCeremony,
        NavSurface.Moderation, NavSurface.ChildSafety, NavSurface.Billing, NavSurface.LayerAgent,
        NavSurface.EnvironmentGraph, NavSurface.Constitutional, NavSurface.Commons, NavSurface.LayerFamily,
        NavSurface.LayerLocalCommunity, NavSurface.LayerGlobalCommunities, NavSurface.LayerAffiliations,
        NavSurface.LayerGlobalCommons, NavSurface.ClientInterface, NavSurface.Help, NavSurface.Files, NavSurface.Notes,
        NavSurface.HouseholdMembers, NavSurface.NodeSelf, NavSurface.CommunityRoster, NavSurface.AffiliationsRoster,
        NavSurface.CommunityChats, NavSurface.AffiliationsChats,
    )

    /** Each destination's own lists (§2.2, §2.11 rule 2): the first page, and what a row of it opens. */
    private val onAList: Set<NavSurface> = setOf(
        // Chats: the one list, and the conversations its rows open (the AI assistant's, notes to self).
        NavSurface.CommunityChats, NavSurface.Interact, NavSurface.Notes,
        // People: contacts, and a group's page from a group's row, with its Moderation.
        NavSurface.Contacts, NavSurface.CommunityRoster, NavSurface.AffiliationsRoster, NavSurface.Moderation,
        // Files.
        NavSurface.Files,
    )

    /**
     * Reached by no press of the shell, each for a stated reason. The self hub and the Local community hub: §2.8, no
     * row. The household's page and its members: CSD-103 gap `households-on-this-page` (a 0.6 node lists and founds no
     * household). The community and affiliation hubs and the affiliations' rooms list: the group's one page (CSD-103,
     * carrying CSD-102's detail) and the one Chats list (CSD-110) hold what they held. A screen leaving this set is
     * welcome; a screen joining it is a surface the shell stopped reaching, and must be said in CSD-149 first.
     */
    private val noRow: Set<NavSurface> = setOf(
        NavSurface.LayerAgent, NavSurface.LayerLocalCommunity,
        NavSurface.LayerFamily, NavSurface.HouseholdMembers,
        NavSurface.LayerGlobalCommunities, NavSurface.LayerAffiliations, NavSurface.AffiliationsChats,
    )

    @Test
    fun everySurfaceIsReachedOnceOrIsAFlowOrIsSaidToHaveNoRow() {
        val held = ShellEntry.entries.flatMap { it.surfaces }
        assertEquals(held.size, held.toSet().size, "a surface is held by two entries: ${held.groupBy { it }.filter { it.value.size > 1 }.keys.map { it.id }}")
        for (s in allSurfaces) {
            val ways = listOf(s in held, s in onAList, s in noRow, s.id in FLOW_ONLY_SURFACES).count { it }
            assertEquals(1, ways, "${s.id}: reached $ways ways (held by an entry, on a list, said to have no row, a flow)")
        }
    }

    @Test
    fun aBareNodeCanSignOutThroughMyIdentity() {
        assertEquals(listOf(NavSurface.IdentityManagement), ShellEntry.ME_ID.cards(hasAgent = false))
        assertTrue(ShellEntry.ME_ID in ShellEntry.of(ShellDestination.ME, hasAgent = false))
        // Preferences (language, ground, sign out) are every build's.
        assertTrue(NavSurface.AgentSettings in ShellEntry.ME_PREFERENCES.cards(hasAgent = false))
    }

    @Test
    fun thereIsNoAccountSurface() {
        assertFalse(ShellEntry.entries.any { e -> e.surfaces.any { it.id == "account" } }, "an Account row is back: CIRIS has identities, not accounts")
        assertFalse("account" in FLOW_ONLY_SURFACES)
    }

    /** The agent's row is the brain and goes with it (CC 4.4.3.4.3); this device keeps every row on a bare node. */
    @Test
    fun theAgentsRowGoesWithTheAgentAndThisDeviceKeepsEveryRow() {
        assertTrue(ShellEntry.MORE_AGENT.cards(hasAgent = false).isEmpty())
        assertFalse(ShellEntry.MORE_AGENT in ShellEntry.of(ShellDestination.MORE, hasAgent = false), "an empty agent row is offered to a bare node")
        assertTrue(ShellEntry.MORE_AGENT in ShellEntry.of(ShellDestination.MORE, hasAgent = true))
        assertEquals(ShellEntry.MORE_DEVICE.surfaces, ShellEntry.MORE_DEVICE.cards(hasAgent = false), "this device hides something the node itself serves")
    }

    @Test
    fun theAgentOnlyFlagsFollowTheRoutes() {
        for (s in listOf(NavSurface.Adapters, NavSurface.Services, NavSurface.Runtime, NavSurface.Telemetry)) {
            assertTrue(ShellEntry.MORE_AGENT.isAgentOnly(s), "${s.id}: every route it calls is the agent's")
        }
        assertTrue(ShellEntry.MORE_DECISIONS.isAgentOnly(NavSurface.WiseAuthority), "wise-authority: /v1/wa/* is the agent's alone")
        assertTrue(ShellEntry.ME_PREFERENCES.isAgentOnly(NavSurface.ClientInterface), "client-interface tunes Interact's cell")
        assertFalse(ShellEntry.MORE_DEVICE.isAgentOnly(NavSurface.Memory), "memory: the node serves /v1/memory/stats|timeline|query")
        assertFalse(ShellEntry.MORE_DEVICE.isAgentOnly(NavSurface.GraphMemory), "graph-memory: same store as memory")
    }

    /** The node build is a subset of the agent build, entry by entry. */
    @Test
    fun theNodeBuildIsASubsetOfTheAgentBuild() {
        for (e in ShellEntry.entries) {
            assertTrue(e.cards(hasAgent = true).containsAll(e.cards(hasAgent = false)), "${e.tag}: the node build offers what the agent build does not")
        }
    }
}
