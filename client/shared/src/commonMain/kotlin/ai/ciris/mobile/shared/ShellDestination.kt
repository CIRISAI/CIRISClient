package ai.ciris.mobile.shared

/**
 * THE FIVE DESTINATIONS OF THE SHELL (CSD-149 §2.2), in the frame's order.
 *
 * Today they decide one thing: which composable draws a screen. `CIRISApp`'s screen switch is one composable per
 * destination and one for the screens no destination holds (CIRISClient#535), because the switch was one method and
 * that method passed the JVM's 64 KB on Android (`mainScreenContent`, d8d2dc84). What is drawn around a screen is
 * still today's grid (`CirclesNav.kt`), and nothing here changes it. The destinations shell, CIRISClient#543, draws its
 * frame from [destinationOf], behind `CIRIS_VARIANT_SHELL=destinations`.
 */
internal enum class ShellDestination { CHATS, PEOPLE, FILES, ME, MORE }

/**
 * Where CSD-149 §2.7 places [screen]: one of the five destinations, or null for a screen §2.7 keeps out of the map.
 *
 * By the screen's kind, never its fields. One composable draws every chat, so a chat's state is kept as it was when
 * one room's chat gives way to another's.
 *
 * A screen with no row of its own follows the card it opens from (§2.7, "Not in the map"), as [screenToSurface]
 * keeps that card lit: the Network tiles follow their hub, the trust root, duty conferral and the ceremony the Accord,
 * claiming and verifying a node the node list, another device of yours Your devices, and a call its room. Null is a
 * screen before the shell (startup, sign-in, first run), today's grid's own pages (a circle's tab, an instrument), and
 * the screens §2.7 gives no row: the self hub, the Local community hub, and adding a federation ID, which has no one
 * card to follow.
 *
 * `testing/gate/nav_map.py` reads the same placements from the card for arm B's plans
 * (`build_destinations`); the two agreed on every screen the card places when this was written.
 */
internal fun destinationOf(screen: Screen): ShellDestination? = when (screen) {
    // Chats: the AI assistant's conversation, notes, the rooms, a chat with a person and its call.
    Screen.Interact, Screen.Notes, Screen.CommunityChats, Screen.AffiliationsChats,
    is Screen.UserChat, is Screen.Call,
    -> ShellDestination.CHATS

    // People: contacts, and each group's page with its members and its moderation.
    Screen.Contacts, Screen.LayerFamily, Screen.LayerGlobalCommunities, Screen.LayerAffiliations,
    Screen.HouseholdMembers, Screen.CommunityRoster, Screen.AffiliationsRoster, Screen.Moderation,
    -> ShellDestination.PEOPLE

    is Screen.Files -> ShellDestination.FILES

    // Me: ID and Your devices, preferences, age and safety, privacy and consent, who may act for you, Billing,
    // your data.
    Screen.IdentityManagement, Screen.MyDevices, is Screen.RemoteNode, Screen.OwnedAgents,
    Screen.Settings, Screen.VizSettings, Screen.ChildSafety, Screen.ManageConsent, Screen.Consent,
    Screen.Delegations, Screen.Billing, Screen.DataManagement,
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
    Screen.Accord, Screen.TrustRoot, Screen.DutyConferral, Screen.AccordCeremony,
    Screen.ProvisionAccordHolder, Screen.Constitutional,
    // More, decisions; the record; help.
    Screen.HealthReputation, Screen.EnvironmentInfo, Screen.Commons, Screen.WiseAuthority,
    Screen.Audit, Screen.Help,
    -> ShellDestination.MORE

    // No destination.
    Screen.Startup, is Screen.MeshUpgraded, Screen.Login, Screen.Setup, Screen.ServerConnection,
    is Screen.CircleTab, is Screen.Instrument,
    Screen.LayerAgent, Screen.LayerLocalCommunity, Screen.AddFederationId,
    -> null
}
