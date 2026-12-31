package ai.ciris.mobile.shared

import ai.ciris.mobile.shared.models.capability.Capability
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.ui.nav.NavSurface
import ai.ciris.mobile.shared.ui.nav.servesCommons

/**
 * THE FIVE DESTINATIONS OF THE SHELL (CSD-149 §2.2), in the frame's order.
 *
 * Today they decide one thing: which composable draws a screen. `CIRISApp`'s screen switch is one composable per
 * destination and one for the screens no destination holds (CIRISClient#535), because the switch was one method and
 * that method passed the JVM's 64 KB on Android (`mainScreenContent`, d8d2dc84). What is drawn around a screen is
 * the destinations shell's frame, drawn from [destinationOf] (CIRISClient#543), the app's one shell since phase 2 of
 * CIRISClient#547 deleted the grid of circles and tabs.
 */
internal enum class ShellDestination { CHATS, PEOPLE, FILES, ME, MORE }

/**
 * Where CSD-149 §2.7 places [screen]: one of the five destinations, or null for a screen §2.7 keeps out of the map.
 *
 * By the screen's kind, never its fields. One composable draws every chat, so a chat's state is kept as it was when
 * one room's chat gives way to another's.
 *
 * A screen with no row of its own follows the card it opens from (§2.7, "Not in the map"), as [screenToSurface]
 * keeps that card lit: the Network tiles follow their hub, the trust root the Accord,
 * claiming and verifying a node the node list, another device of yours My devices, and a call its room. Null is a
 * screen before the shell (startup, sign-in, first run) and the screens §2.7 gives no row: the self hub, the Local
 * community hub, and adding a federation ID, which has no one card to follow.
 *
 * `testing/gate/nav_map.py` reads the same placements from the card for the shell's plans
 * (`build_destinations`); the two agreed on every screen the card places when this was written.
 */
internal fun destinationOf(screen: Screen): ShellDestination? = when (screen) {
    // Chats: the AI assistant's conversation, notes, the rooms, a chat with a person and its call.
    Screen.Interact, Screen.Notes, Screen.CommunityChats, Screen.AffiliationsChats,
    is Screen.UserChat, is Screen.Call,
    -> ShellDestination.CHATS

    // People: contacts, and each group's page with its members and its moderation.
    Screen.Contacts, Screen.LayerFamily, Screen.LayerGlobalCommunities, Screen.LayerAffiliations,
    Screen.HouseholdMembers, is Screen.CommunityRoster, is Screen.AffiliationsRoster, Screen.Moderation,
    -> ShellDestination.PEOPLE

    is Screen.Files -> ShellDestination.FILES

    // Me: ID and My devices, preferences, age and safety, privacy and consent, who may act for you, Billing,
    // your data.
    Screen.IdentityManagement, Screen.MyDevices, is Screen.RemoteNode, Screen.OwnedAgents,
    Screen.Settings, Screen.VizSettings, Screen.ChildSafety, Screen.ManageConsent, Screen.Consent,
    Screen.Delegations, Screen.Billing, Screen.DataManagement, Screen.Notifications,
    // One person's or one chat's notifications: Me's page by its kind, wherever it was opened from (back returns there).
    is Screen.NotificationsOwn,
    // Me's own rows and an entry's list (CIRISClient#543).
    is Screen.MePage,
    -> ShellDestination.ME

    // More, the agent.
    Screen.LLMSettings, Screen.Adapters, Screen.SkillStudio, Screen.Services, Screen.Telemetry,
    Screen.Runtime, Screen.Sessions, Screen.Tickets, Screen.Scheduler, Screen.Tools,
    // More, this device.
    Screen.Users, Screen.LayerGlobalCommons, Screen.NetworkIdentity, Screen.NetworkTrustGraph,
    Screen.NetworkPeers, Screen.NetworkInterfaces, Screen.NetworkPaths, Screen.NetworkAnnounces,
    Screen.NetworkQueue, Screen.NetworkDiagnostics, Screen.NetworkContent, is Screen.NetworkPeerDetail,
    Screen.Trust, Screen.Storage, Screen.ManageNodes, Screen.ClaimNode, Screen.VerifyAgent,
    Screen.Transport, Screen.NetworkOps, Screen.Config, Screen.Logs, Screen.System, Screen.Memory,
    Screen.GraphMemory, Screen.NodeSelfStanding,
    // More, rules.
    Screen.Accord, Screen.TrustRoot, Screen.Constitutional,
    // More, around you.
    Screen.EnvironmentInfo,
    // More, decisions; the record; help.
    Screen.HealthReputation, Screen.Commons, Screen.WiseAuthority,
    Screen.Audit, Screen.Help,
    // More's own rows and a row's list (CIRISClient#543).
    is Screen.MorePage,
    -> ShellDestination.MORE

    // No destination.
    Screen.Startup, is Screen.MeshUpgraded, Screen.Login, Screen.Setup, Screen.ServerConnection,
    Screen.LayerAgent, Screen.LayerLocalCommunity, Screen.AddFederationId,
    -> null
}

/** The destination's name as `/state` and the harness say it (`chats` ... `more`), and its tag (CSD-149 §2.11). */
internal val ShellDestination.id: String get() = name.lowercase()
internal val ShellDestination.tag: String get() = "destination_$id"

/**
 * A row of Me or More (CSD-149 §2.2, §2.11): its tag, its label, and the cards §2.7 places under it, in §2.7's order.
 * [opensOn] is §2.11's "An entry that opens on one card's page": that card's page, with the other cards as rows on it.
 * `testing/test_platform_host.py` holds these against `nav_map.build_destinations`, which reads the same from the card.
 */
internal enum class ShellEntry(
    val destination: ShellDestination,
    val tag: String,
    val labelKey: String,
    val surfaces: List<NavSurface>,
    val opensOn: NavSurface? = null,
    /**
     * The cards drawn only where an AI assistant is attached: they call routes only the agent serves (§2.11, rule 3).
     * Null is every card of the entry (More's agent row).
     */
    val agentOnly: Set<NavSurface>? = emptySet(),
    /** Its page draws something besides the rows (who is blocked, on Privacy), so it is opened also where it holds one card. */
    val pageOfItsOwn: Boolean = false,
    /**
     * The feature word a device names when it serves this entry's routes (`features` of the conformance answer). Where it
     * is not named the entry is no row: a row that opens onto nothing is not drawn (CSD-155 section 2). Never a version.
     */
    val feature: String? = null,
) {
    ME_ID(ShellDestination.ME, "nav_me_id", "nav.surface.identity_management", listOf(NavSurface.IdentityManagement)),
    ME_DEVICES(ShellDestination.ME, "nav_me_devices", "nav.surface.my_devices", listOf(NavSurface.MyDevices, NavSurface.OwnedAgents), opensOn = NavSurface.MyDevices),
    ME_NOTIFICATIONS(ShellDestination.ME, "nav_me_notifications", "nav.surface.notifications", listOf(NavSurface.Notifications), feature = Capability.SELF_NOTIFICATIONS),
    // "sign-in and lock" (nav_me_sign_in): §2.7 places no card under it, so it is not drawn (the client lead, 2026-12-19).
    ME_SAFETY(ShellDestination.ME, "nav_me_safety", "nav.tab.safety", listOf(NavSurface.ChildSafety)),
    ME_PRIVACY(ShellDestination.ME, "nav_me_privacy", "mobile.chat_reason_privacy", listOf(NavSurface.ManageConsent, NavSurface.Consent), agentOnly = setOf(NavSurface.Consent), pageOfItsOwn = true),
    ME_DATA(ShellDestination.ME, "nav_me_data", "nav.surface.data", listOf(NavSurface.Data)),
    ME_DELEGATIONS(ShellDestination.ME, "nav_me_delegations", "nav.surface.delegations", listOf(NavSurface.Delegations)),
    ME_BILLING(ShellDestination.ME, "nav_me_billing", "nav.surface.billing", listOf(NavSurface.Billing)),
    ME_PREFERENCES(ShellDestination.ME, "nav_me_preferences", "mobile.settings_preferences", listOf(NavSurface.AgentSettings, NavSurface.ClientInterface), agentOnly = setOf(NavSurface.ClientInterface)),
    /** Where the person is and what is around them (CSD-002, CIRISClient#757): the first row, and one press opens the page. */
    MORE_AROUND(ShellDestination.MORE, "nav_more_around", "mobile.around_title", listOf(NavSurface.EnvironmentGraph)),
    MORE_AGENT(
        ShellDestination.MORE, "nav_more_agent", "nav.instrument.this_agent",
        listOf(NavSurface.LLMSettings, NavSurface.Adapters, NavSurface.Services, NavSurface.Telemetry, NavSurface.Runtime, NavSurface.Sessions, NavSurface.Tickets, NavSurface.Scheduler, NavSurface.Tools, NavSurface.Skills),
        agentOnly = null,
    ),
    MORE_DEVICE(
        ShellDestination.MORE, "nav_more_device", "nav.instrument.this_node",
        listOf(
            NavSurface.Users, NavSurface.LayerGlobalCommons, NavSurface.Trust, NavSurface.Storage, NavSurface.Nodes, NavSurface.Transport, NavSurface.NetworkOps, NavSurface.Config,
            NavSurface.Logs, NavSurface.System, NavSurface.Memory, NavSurface.GraphMemory, NavSurface.NodeSelf,
        ),
    ),
    MORE_RULES(ShellDestination.MORE, "nav_more_rules", "nav.tab.rules", listOf(NavSurface.Accord, NavSurface.Constitutional)),
    MORE_DECISIONS(ShellDestination.MORE, "nav_more_decisions", "nav.tab.decisions", listOf(NavSurface.HealthReputation, NavSurface.Commons, NavSurface.WiseAuthority), agentOnly = setOf(NavSurface.WiseAuthority)),
    MORE_RECORD(ShellDestination.MORE, "nav_more_record", "nav.tab.record", listOf(NavSurface.Audit)),
    MORE_HELP(ShellDestination.MORE, "nav_more_help", "nav.instrument.help", listOf(NavSurface.Help));

    /** The entry's id in [Screen.MePage] and [Screen.MorePage]: its tag without `nav_me_` / `nav_more_`. */
    val id: String get() = tag.substringAfter("nav_${destination.id}_")

    /**
     * Its cards on this build: an agent-only card only where an AI assistant is attached (§2.11, rule 3), and Commons only
     * on a device of an [edition] that serves its routes (CSD-070 §3).
     */
    fun cards(hasAgent: Boolean, edition: NodeEdition = NodeEdition.UNKNOWN): List<NavSurface> =
        surfaces.filter { (hasAgent || !isAgentOnly(it)) && (it != NavSurface.Commons || servesCommons(edition)) }

    /** Is [surface] drawn here only where an AI assistant is attached? */
    fun isAgentOnly(surface: NavSurface): Boolean = surface in surfaces && (agentOnly == null || surface in agentOnly)

    companion object {
        /**
         * The entries drawn on this build, in order: an entry that holds no card on it is not drawn, and neither is one
         * whose [feature] this device does not name ([serves]).
         */
        fun of(destination: ShellDestination, hasAgent: Boolean, serves: (String) -> Boolean = { true }): List<ShellEntry> =
            entries.filter { it.destination == destination && it.cards(hasAgent).isNotEmpty() && (it.feature == null || serves(it.feature)) }

        fun byId(destination: ShellDestination, id: String?): ShellEntry? =
            entries.firstOrNull { it.destination == destination && it.id == id }

        /** The entry that holds [surface], or null for a surface no Me entry or More row holds. */
        fun holding(surface: NavSurface): ShellEntry? = entries.firstOrNull { surface in it.surfaces }
    }
}

/**
 * The page a destination opens on (CSD-149 §2.11, rule 2): the card's list on Chats, People and Files, the rows on Me
 * and More. Pressing the open destination again comes back here; nothing restores the last screen under it, because
 * the plans start every press of a destination here (the client lead, 2026-12-19).
 */
internal fun firstPage(destination: ShellDestination): Screen = when (destination) {
    ShellDestination.CHATS -> Screen.CommunityChats
    ShellDestination.PEOPLE -> Screen.Contacts
    ShellDestination.FILES -> Screen.Files()
    ShellDestination.ME -> Screen.MePage()
    ShellDestination.MORE -> Screen.MorePage()
}

/** The destination's own page for an entry: [Screen.MePage] or [Screen.MorePage] with that entry, or none. */
internal fun entryPage(entry: ShellEntry?, destination: ShellDestination): Screen =
    if (destination == ShellDestination.ME) Screen.MePage(entry?.id) else Screen.MorePage(entry?.id)

/**
 * What pressing [entry] opens (§2.11, rule 3): the page it opens on, where it has one; its one card; else the list of
 * its cards.
 */
internal fun openEntry(entry: ShellEntry, hasAgent: Boolean): Screen {
    entry.opensOn?.let { return surfaceToScreen(it) }
    val cards = entry.cards(hasAgent)
    return if (cards.size == 1 && !entry.pageOfItsOwn) surfaceToScreen(cards[0]) else entryPage(entry, entry.destination)
}

/**
 * Where back goes in the destinations shell, once the screen's own back map (`legacyBack`) has said nothing: from an
 * entry's list to its destination's rows; from a card to the page it was opened from; from any other screen of a
 * destination to its first page. Null on a first page, and on a screen no destination holds.
 */
internal fun destinationsBack(screen: Screen, hasAgent: Boolean): Screen? {
    val destination = destinationOf(screen) ?: return null
    if (screen == firstPage(destination)) return null
    // Every circle's files are Files' first page: the cohort switch moves between them, back does not (CSD-007).
    if (screen is Screen.Files) return null
    if (screen is Screen.MePage || screen is Screen.MorePage) return firstPage(destination)
    val surface = screenToSurface(screen) ?: return firstPage(destination)
    val entry = ShellEntry.holding(surface)?.takeIf { it.destination == destination } ?: return firstPage(destination)
    // The entry opened this very card: back is the destination's rows. Else the card was a row on the page the entry
    // opened (its list, or the page it opens on), and back is that page.
    val opened = openEntry(entry, hasAgent)
    return if (opened == screen) firstPage(destination) else opened
}

/**
 * Where back goes from the connection screen, by its arrow and by the system's alike (CSD-084): to where a person can
 * act. Without a session that is Login, whose chip opened it; with one, [home], never the AI assistant's conversation.
 */
internal fun serverConnectionBack(hasSession: Boolean, home: Screen): Screen = if (hasSession) home else Screen.Login

/**
 * The page a person opened Interface from (CSD-026). Two doors lead there, its row on Me › Preferences and the
 * Visualization card on Settings, and back goes through the one that was used. Held by the process, as the route itself
 * is ([ScreenResume]): a recreated screen goes back there too.
 */
internal object InterfaceDoor {
    var from: Screen? = null
        private set

    /** Told every screen shown. Interface itself opened nothing, nor did the Startup every composition begins on. */
    fun shown(screen: Screen) {
        if (screen != Screen.VizSettings && screen != Screen.Startup) from = screen
    }
}

/**
 * Where back goes from Interface, by the shell's arrow and by the system's alike (CSD-026): to Settings where its card
 * opened the page, else to the page the shell draws its row on ([destinationsBack]).
 */
internal fun interfaceBack(openedFrom: Screen?, hasAgent: Boolean): Screen =
    if (openedFrom == Screen.Settings) Screen.Settings
    else destinationsBack(Screen.VizSettings, hasAgent) ?: firstPage(ShellDestination.ME)

/**
 * The rows [screen] draws as its last when it is the page an entry opens on (§2.11, "An entry that opens on one card's
 * page"): the entry's other cards on this build, each reached by its row's tag (`NavTags.navTag`). Empty elsewhere.
 */
internal fun pageRows(screen: Screen, hasAgent: Boolean): List<NavSurface> {
    val surface = screenToSurface(screen) ?: return emptyList()
    val entry = ShellEntry.entries.firstOrNull { it.opensOn == surface } ?: return emptyList()
    return entry.cards(hasAgent).filter { it != surface }
}

/**
 * The AI assistant's item on the bar and the rail (CSD-149 §2.2): drawn after the five destinations where an AI assistant
 * is attached, it opens the assistant's conversation (CSD-010). That conversation is still placed in Chats (§2.7), so
 * this is a door to it and not a sixth destination: `/state` reads `chats` on it, and the plans reach it from Chats.
 */
internal const val ASSISTANT_TAG = "destination_assistant"
