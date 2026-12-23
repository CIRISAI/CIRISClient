package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.ceg.PersonNames
import ai.ciris.mobile.shared.ceg.unnamedPersonTitle
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.federation.InboxInvite
import androidx.compose.runtime.Composable

/**
 * Whom an unproven invitation says it is from: `claims_to_be` and nothing else. The name this device knows for that
 * key, or the claim itself where it is a name and not a key; null where it makes none.
 */
fun claimedName(invite: InboxInvite): String? {
    val claim = invite.claimsToBe?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return PersonNames.known(claim) ?: claim.takeIf { !it.startsWith("urn:") && it.length < 32 }
}

/**
 * What an invitation whose sender was not proven is called: "Someone who says they are {who}" (CIRISClient#646), and
 * with no claim "Someone you haven't named yet". Never the contact's name alone, never their key, picture or row.
 * [unprovenWarning] goes with it wherever the person is asked to answer.
 */
@Composable
fun unprovenInviter(invite: InboxInvite): String =
    claimedName(invite)?.let { localizedString("mobile.invite_unproven_who", "who", it) } ?: unnamedPersonTitle()

@Composable
fun unprovenWarning(): String = localizedString("mobile.invite_unproven_cannot_tell")
