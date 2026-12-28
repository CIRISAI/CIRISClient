package ai.ciris.mobile.shared.ui.screens.commons

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.rememberTestableScrollState
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.nav.CohortScope
import ai.ciris.mobile.shared.ui.primitives.circleName
import ai.ciris.mobile.shared.ui.theme.CIRISColors

/**
 * The hub of four circles (CSD-050): Just me, Family, Local community and
 * Communities and affiliations. Everyone's is NOT this screen — it is the
 * transport hub (CSD-051).
 *
 * The page asks nothing itself. What a circle's hub reads is that circle's own
 * group, and only that:
 *
 * - **Family** — the household (CSD-100, [familyContent]): `GET /v1/families`
 *   and the acts that change it, at the node URL.
 * - **Communities and affiliations** — the community section (CSD-102,
 *   [communities]): `GET /v1/communities` at that tier and the acts that change
 *   a room, at the node URL.
 * - **Local community** — nothing: it says what the circle is and that it is
 *   not available yet (CSD-102 section 1).
 * - **Just me** — nothing. No route lists identities at a cohort scope
 *   (CIRISServer#662) and no registry family names a trust policy
 *   (CIRISConstitution#109), so each of its three sections says that it isn't
 *   available yet. They are drawn ONLY where the circle has no group of its own
 *   to show; a hub with real rows never sits them under its data.
 */
@Composable
fun LayerHubScreen(
    scope: CohortScope,
    hasAgent: Boolean = false,
    onOpenEnvironment: (() -> Unit)? = null,
    onOpenDelegations: (() -> Unit)? = null,
    onIssueClick: (String) -> Unit = {},
    /**
     * Households (CSD-100): the Family hub's own content — the household you
     * are in, how it decides, and the acts that change it. When present it
     * comes first and replaces the three sections that hold no rows, which
     * name data this hub never fetched (CSD-050 §1).
     */
    familyContent: (@Composable () -> Unit)? = null,
    // Communities and affiliations (CSD-102): the circle's own rooms, their
    // rules, roles and pending changes. Its two arms pass their tier's view
    // model; every other circle passes null.
    communities: ai.ciris.mobile.shared.viewmodels.CommunitiesViewModel? = null,
    onOpenModeration: ((communityId: String) -> Unit)? = null,
    /** The invitee's inbox (CSD-106), drawn with the circle's communities. */
    invitations: ai.ciris.mobile.shared.viewmodels.InvitationsViewModel? = null,
) {
    val scrollState = rememberTestableScrollState()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testable("card_layer_hub_page"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            LayerHeader(scope = scope, icon = scopeIcon(scope))

            // ── Households (CSD-100): the Family hub IS the household ──
            if (scope == CohortScope.FAMILY && familyContent != null) {
                familyContent()
                if (onOpenDelegations != null) FamilyDelegationsCard(onOpenDelegations = onOpenDelegations)
                return@Column
            }

            // ── Local community: what it is, and that it is not available yet (CSD-102 section 1).
            // No founding, no rooms, no People or Chats: chat is in Communities. ──
            if (scope == CohortScope.LOCAL_COMMUNITY) {
                LocalCommunityExplainer()
                if (hasAgent && onOpenEnvironment != null) LocalCommunityEnvironmentCard(onOpenEnvironment = onOpenEnvironment)
                return@Column
            }

            // ── Scope-specific feature cards ──
            if (scope == CohortScope.FAMILY && onOpenDelegations != null) {
                FamilyDelegationsCard(onOpenDelegations = onOpenDelegations)
            }

            // ── Communities and affiliations (CSD-102) — the community itself,
            // on the hub that already stands for this circle, not a card beside it.
            // Like the household, it replaces the three sections that hold no rows:
            // they name rows this hub never fetched (CSD-050 §1), and under the
            // real roster they read as a second, empty list.
            if (communities != null) {
                ai.ciris.mobile.shared.ui.screens.CommunityGovernanceSection(
                    viewModel = communities,
                    onOpenModeration = onOpenModeration,
                    invitations = invitations,
                )
                return@Column
            }

            LayerSection(
                testTag = "card_layer_hub_identities",
                icon = CIRISIcons.person,
                titleKey = "commons.layer.section.identities",
                descriptionKey = NOT_ON_THIS_DEVICE,
                onIssueClick = onIssueClick,
            )

            LayerSection(
                testTag = "card_layer_hub_trust",
                icon = CIRISIcons.shield,
                titleKey = "commons.layer.section.trust",
                descriptionKey = NOT_ON_THIS_DEVICE,
                onIssueClick = onIssueClick,
            )

            LayerSection(
                testTag = "card_layer_hub_policies",
                icon = CIRISIcons.lock,
                titleKey = "commons.layer.section.policies",
                descriptionKey = NOT_ON_THIS_DEVICE,
                onIssueClick = onIssueClick,
            )
        }
    }
}

@Composable
private fun LayerHeader(scope: CohortScope, icon: ImageVector) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .background(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            val name = circleName(scope)
            Text(
                text = name,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.testable("txt_layer_hub_scope", name),
            )
            scopeSubtitleKey(scope)?.let { subtitleKey ->
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = localizedString(subtitleKey),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                )
            }
        }
    }
}

@Composable
private fun LocalCommunityEnvironmentCard(onOpenEnvironment: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testable("card_local_community_environment"),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        tonalElevation = 2.dp,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = CIRISIcons.snapshot,
                    contentDescription = null,
                    tint = CIRISColors.AccentCyan,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = localizedString("commons.federation.environment_graph.title"),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            // The five kinds the items on that page are sorted into (CSD-002).
            Text(
                text = listOf(
                    localizedString("mobile.env_cat_want"),
                    localizedString("mobile.env_cat_need"),
                    localizedString("mobile.env_cat_have"),
                    localizedString("mobile.env_cat_can_borrow"),
                    localizedString("mobile.env_cat_can_barter"),
                ).joinToString(" · "),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
            )
            Button(
                onClick = onOpenEnvironment,
                modifier = Modifier
                    .fillMaxWidth()
                    .testableWithHandler("btn_open_environment") { onOpenEnvironment() },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                ),
            ) {
                Icon(
                    imageVector = CIRISIcons.snapshot,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = localizedString("commons.federation.environment_graph.title"),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun FamilyDelegationsCard(onOpenDelegations: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testable("card_layer_hub_delegations"),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        tonalElevation = 2.dp,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = CIRISIcons.send,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = localizedString("commons.federation.delegation.title"),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = localizedString("mobile.delegations_subtitle"),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
            )
            Button(
                onClick = onOpenDelegations,
                modifier = Modifier
                    .fillMaxWidth()
                    .testableWithHandler("btn_layer_hub_open_delegations") { onOpenDelegations() },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                ),
            ) {
                Icon(
                    imageVector = CIRISIcons.keySecure,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = localizedString("nav.surface.delegations"),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun LayerSection(
    testTag: String,
    icon: ImageVector,
    titleKey: String,
    descriptionKey: String,
    onIssueClick: (String) -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testable(testTag),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        tonalElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = localizedString(titleKey),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = localizedString(descriptionKey),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
            )
        }
    }
}





// ─── Per-scope metadata ──────────────────────────────────────────────────────

private fun scopeIcon(scope: CohortScope): ImageVector = when (scope) {
    CohortScope.AGENT -> CIRISIcons.person
    CohortScope.FAMILY -> CIRISIcons.home
    CohortScope.LOCAL_COMMUNITY -> CIRISIcons.location
    CohortScope.GLOBAL_COMMUNITIES -> CIRISIcons.shield
    CohortScope.GLOBAL_COMMONS -> CIRISIcons.globe
}


/**
 * What the circle is, in a line under its name. Null for Just me and Family: their lines tell of an AI assistant and its
 * copies, and the two circles are the person's own and the household's.
 */
private fun scopeSubtitleKey(scope: CohortScope): String? = when (scope) {
    CohortScope.AGENT, CohortScope.FAMILY -> null
    else -> "commons.layer.${scope.id.replace('-', '_')}.subtitle"
}

/** "This isn't available on this device yet.": the app's sentence for what no route of the device answers. */
private const val NOT_ON_THIS_DEVICE = "mobile.chat_moderation_not_on_this_node"

/**
 * What Local community is, that it is not available yet, and where chat is. The
 * sharing state belongs to the node, which serves nothing place-bound on 0.6
 * (CIRISServer e06b8e71), so there is nothing to enable here: an offer would be
 * a dead control. The wizard's held intent (CSD-102 section 1) is shown here
 * when that store lands.
 */
@Composable
private fun LocalCommunityExplainer() {
    Column(
        modifier = Modifier.testable("card_layer_hub_local_community"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(localizedString("mobile.local_community_body"), style = MaterialTheme.typography.bodyMedium)
        // One line, one tag: "coming soon" and where chat is.
        val notYet = localizedString("mobile.local_community_not_available") + " " +
            localizedString("mobile.local_community_chats_in_communities")
        Text(
            notYet,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testable("txt_layer_hub_not_available", notYet),
        )
    }
}
