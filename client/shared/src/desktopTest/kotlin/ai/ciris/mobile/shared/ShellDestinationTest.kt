package ai.ciris.mobile.shared

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * THE SCREEN SWITCH, BY DESTINATION (CIRISClient#535): every screen is drawn by exactly one arm, and that arm is in
 * the composable the dispatcher calls for the screen's destination ([destinationOf], CSD-149 §2.7).
 *
 * The switch was one `when` over [Screen], and the compiler held it to drawing every screen. Split into one composable
 * per destination, each `when` ends in `else -> {}`: a screen whose arm sat in another composable than the one its
 * destination calls would be drawn as nothing, and the compiler would not say so. This test says so. It reads
 * CIRISApp.kt, as SignOutReachTest does, because CIRISApp has no Compose harness.
 */
class ShellDestinationTest {

    private fun app(): String {
        val roots = listOf("src/commonMain/kotlin", "shared/src/commonMain/kotlin", "client/shared/src/commonMain/kotlin")
        return roots.map { File(it, "ai/ciris/mobile/shared/CIRISApp.kt") }.firstOrNull { it.exists() }?.readText()
            ?: error("CIRISApp.kt not found from ${File(".").absolutePath}")
    }

    /** One screen of every kind. A kind not here fails [everyKindOfScreenIsChecked] until it is added. */
    private val every: List<Screen> = run {
        val chat = Screen.UserChat(contactKeyId = "k1", communityId = "pair-1", contactLabel = "Ada")
        listOf(
            Screen.MePage(), Screen.MorePage("device"), Screen.Startup, Screen.Login, Screen.Setup,
            Screen.MeshUpgraded(Screen.Setup), Screen.Interact, Screen.Settings, Screen.Billing, Screen.Telemetry,
            Screen.Sessions, Screen.Adapters, Screen.WiseAuthority, Screen.Services, Screen.Audit, Screen.Logs,
            Screen.Transport, Screen.Memory, Screen.GraphMemory, Screen.Config, Screen.Consent, Screen.System,
            Screen.Runtime, Screen.Users, Screen.Trust, Screen.NetworkOps, Screen.NodeSelfStanding, Screen.Storage,
            Screen.Tickets, Screen.Scheduler, Screen.Tools, Screen.EnvironmentInfo, Screen.SkillStudio,
            Screen.DataManagement, Screen.LLMSettings, Screen.VizSettings, Screen.Help, Screen.ServerConnection,
            Screen.ClaimNode, Screen.VerifyAgent, Screen.ManageNodes, Screen.MyDevices, Screen.Notifications, Screen.RemoteNode("k2", null),
            Screen.NotificationsOwn(ai.ciris.mobile.shared.ui.screens.OwnSubject(ai.ciris.mobile.shared.ui.screens.OwnSubject.Kind.PERSON, "p1"), "Ada", Screen.Notifications),
            Screen.OwnedAgents, Screen.AddFederationId, Screen.ManageConsent, Screen.Contacts, Screen.Files(),
            Screen.Notes, chat, Screen.Call(chat), Screen.Delegations, Screen.IdentityManagement, Screen.Accord,
            Screen.TrustRoot,
            Screen.Moderation, Screen.ChildSafety, Screen.HealthReputation, Screen.Constitutional,
            Screen.NetworkIdentity, Screen.NetworkTrustGraph, Screen.NetworkPeers, Screen.NetworkInterfaces,
            Screen.NetworkPaths, Screen.NetworkAnnounces, Screen.NetworkQueue, Screen.NetworkDiagnostics,
            Screen.NetworkContent, Screen.NetworkPeerDetail("k3"), Screen.LayerAgent, Screen.LayerFamily,
            Screen.LayerLocalCommunity, Screen.LayerGlobalCommunities, Screen.LayerAffiliations,
            Screen.CommunityRoster("r1", "Book club"), Screen.AffiliationsRoster("r2", "Choir"), Screen.CommunityChats, Screen.AffiliationsChats,
            Screen.LayerGlobalCommons, Screen.Commons, Screen.HouseholdMembers,
        )
    }

    private fun name(s: Screen): String = s::class.simpleName ?: error("a screen with no class name: $s")

    /** The kinds `sealed class Screen` declares, read from its source. */
    private fun declaredKinds(src: String): Set<String> {
        val start = src.indexOf("internal sealed class Screen {")
        assertTrue(start >= 0, "`internal sealed class Screen {` did not parse: the test is wrong, not the app")
        val end = src.indexOf("\n}\n", start)
        val kinds = Regex("""^ {4}(?:data )?(?:object|class) (\w+)""", RegexOption.MULTILINE)
            .findAll(src.substring(start, end)).map { it.groupValues[1] }.toSet()
        assertTrue(kinds.size > 50, "${kinds.size} kinds of Screen parsed: the test is wrong, not the app")
        return kinds
    }

    /** What the dispatcher calls for each destination, and for none (`null`), by the composable's name. */
    private fun dispatcher(src: String): Map<String, String> {
        val at = src.indexOf("when (destinationOf(currentScreen)) {")
        assertTrue(at >= 0, "the dispatcher `when (destinationOf(currentScreen))` did not parse")
        val body = src.substring(at, src.indexOf("\n            }\n", at))
        val calls = Regex("""^\s+(?:ShellDestination\.(\w+)|(null)) -> (\w+)\(\)$""", RegexOption.MULTILINE)
            .findAll(body).associate { m -> (m.groupValues[1].ifEmpty { m.groupValues[2] }) to m.groupValues[3] }
        assertEquals(ShellDestination.entries.map { it.name }.toSet() + "null", calls.keys,
            "the dispatcher must call one composable per destination, and one for none")
        assertEquals(calls.size, calls.values.toSet().size, "two destinations call one composable: $calls")
        return calls
    }

    /** The screens each arm of [lambda]'s `when (currentScreen)` draws. */
    private fun arms(src: String, lambda: String): List<String> {
        val open = Regex("""\bval $lambda: @Composable \(\) -> Unit = (?:\w+@)?\{\n""").find(src)
            ?: error("`val $lambda: @Composable () -> Unit` did not parse: the test is wrong, not the app")
        val close = src.indexOf("} // close $lambda\n", open.range.last)
        assertTrue(close > 0, "`} // close $lambda` did not parse: the test is wrong, not the app")
        val heads = Regex("""^([ \t]*)((?:(?:is\s+)?Screen\.\w+\s*,\s*)*(?:is\s+)?Screen\.\w+)\s*->""", RegexOption.MULTILINE)
            .findAll(src.substring(open.range.last, close)).toList()
        assertTrue(heads.isNotEmpty(), "$lambda draws no screen")
        val indent = heads.minOf { it.groupValues[1].length }
        return heads.filter { it.groupValues[1].length == indent }
            .flatMap { h -> Regex("""Screen\.(\w+)""").findAll(h.groupValues[2]).map { it.groupValues[1] }.toList() }
    }

    @Test
    fun everyKindOfScreenIsChecked() {
        val listed = every.map(::name)
        assertEquals(listed.size, listed.toSet().size, "a kind listed twice")
        assertEquals(declaredKinds(app()), listed.toSet(), "every kind of Screen, once: add a new kind here, and place it in destinationOf")
    }

    @Test
    fun eachScreenIsDrawnOnceByTheComposableOfItsDestination() {
        val src = app()
        val calls = dispatcher(src)
        val drawnBy: Map<String, List<String>> = calls.values
            .flatMap { lambda -> arms(src, lambda).map { screen -> screen to lambda } }
            .groupBy({ it.first }, { it.second })
        val wrong = every.mapNotNull { s ->
            val want = calls.getValue(destinationOf(s)?.name ?: "null")
            val got = drawnBy[name(s)].orEmpty()
            if (got == listOf(want)) null else "${name(s)}: destination ${destinationOf(s)}, so $want; drawn by $got"
        }
        assertEquals(emptyList(), wrong, "a screen drawn by nothing, twice, or by another destination's composable")
        assertEquals(every.map(::name).toSet(), drawnBy.keys, "an arm draws a screen that is not a kind of Screen")
    }

    @Test
    fun aScreenIsPlacedByItsKindNeverItsFields() {
        // One composable draws every chat, so one chat giving way to another keeps the composable it is drawn in.
        val chats = listOf(
            Screen.UserChat("k1", "pair-1", "Ada"),
            Screen.UserChat("k1", "pair-1", "Ada", from = Screen.Contacts),
            Screen.UserChat(null, "room-1", "Garden club", memberCount = 5, from = Screen.CommunityChats),
            Screen.Call(Screen.UserChat(null, "room-1", "Garden club", memberCount = 5, from = Screen.AffiliationsChats)),
        )
        assertEquals(setOf(ShellDestination.CHATS), chats.map(::destinationOf).toSet())
        val files = listOf("self", "family", "community").map { Screen.Files(it) }
        assertEquals(setOf(ShellDestination.FILES), files.map(::destinationOf).toSet())
    }
}
