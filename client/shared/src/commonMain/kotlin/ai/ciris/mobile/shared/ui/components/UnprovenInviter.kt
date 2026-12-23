package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.ceg.PersonNames
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.federation.InboxInvite
import androidx.compose.runtime.Composable

/**
 * Whom an unproven invitation says it is from: `claims_to_be` and nothing else. It is always a key (an identity
 * reference), looked up by the key alone: this person's own name for whoever has it, and null for any other value.
 */
fun claimedName(invite: InboxInvite): String? = invite.claimsToBe?.trim()?.takeIf { it.isNotEmpty() }?.let { PersonNames.known(it) }

/**
 * Whom an invitation whose sender was not proven says it is from: "Someone who says they are {who}" (CIRISClient#646), and
 * null where this device knows no name for the claim. Never the contact's name alone, never their key, picture or row, and
 * never "Someone you haven't named yet": that is what a real contact with no name is called.
 */
@Composable
fun unprovenInviter(invite: InboxInvite): String? =
    claimedName(invite)?.let { localizedString("mobile.invite_unproven_who", "who", it) }

/**
 * What such an invitation is titled: whom it says it is from, else "Someone wants to connect", which names nobody.
 * [unprovenWarning] goes with it wherever the person is asked to answer.
 */
@Composable
fun unprovenTitle(invite: InboxInvite): String = unprovenInviter(invite) ?: localizedString("mobile.contact_requests_title_someone")

@Composable
fun unprovenWarning(): String = localizedString("mobile.invite_unproven_cannot_tell")
