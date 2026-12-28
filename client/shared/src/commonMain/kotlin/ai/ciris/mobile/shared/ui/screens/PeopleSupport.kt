package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.viewmodels.PeopleResult
import ai.ciris.mobile.shared.viewmodels.ContactsRead
import ai.ciris.mobile.shared.platform.messageKey
import ai.ciris.mobile.shared.ceg.Dim
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.models.federation.PeerTrustState
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.Fact
import ai.ciris.mobile.shared.ui.primitives.Receipt
import ai.ciris.mobile.shared.ui.primitives.ReceiptAct
import ai.ciris.mobile.shared.ui.theme.Tone

/**
 * The pure half of the People screen: tag builders, the trust reading, and the
 * receipt a contact row carries. No Compose, so it is tested directly.
 */
object PeopleTags {
    const val LIST = "contacts_list"
    /** This device is still getting the contacts from the person's other device. */
    const val CATCHING_UP = "txt_contacts_catching_up"
    fun look(keyId: String) = "txt_contacts_look.$keyId"
    const val SEARCH = "input_contacts_search"
    const val ADD_CARD = "card_contacts_add"
    const val ADD_KEY = "input_contacts_add_key"
    const val ADD_SUBMIT = "btn_contacts_add_submit"
    /** What the field takes, over it. */
    const val ADD_HINT = "txt_contacts_add_hint"
    /** Beside Add, before it is pressed: the add also sends the person a request (CIRISClient#646). */
    const val ADD_SENDS_REQUEST = "txt_contacts_add_sends_request"
    const val ADD_SUBMIT_REASON = "txt_contacts_add_submit_reason"
    const val ADD_OPEN = "btn_contacts_add_open"
    const val ADD_REFUSAL = "contacts_add_refusal"
    const val ADD_OPEN_CHAT = "btn_contacts_add_open_chat"
    const val ADD_DISMISS = "btn_contacts_add_dismiss"
    const val REFRESH = "btn_contacts_refresh"
    const val BACK = "btn_contacts_back"
    const val ERROR = "contacts_error"
    /** Ask the list again, drawn in the error state of a read that failed (CSD-005 `list_retry`). */
    const val LIST_RETRY = "btn_contacts_list_retry"
    /** An add that got no answer. Never the refusal's tag: no answer is not a no (CSD-005 `add_not_known`). */
    const val ADD_NOT_KNOWN = "txt_contacts_add_not_known"
    /** The add answered `kind: node`: a device's code, not a person's (CSD-005 `add_answered`). */
    const val ADD_DEVICE_CODE = "txt_contacts_add_device_code"
    /** Under the name of a row that is a device and no person (CSD-005 `device`). */
    fun device(keyId: String) = "txt_contacts_device.$keyId"
    const val LOADING = "contacts_loading"
    const val EMPTY = "contacts_empty"
    /** `freshly_emitted: false` — the person was already a contact (CSD-005). */
    const val ADD_ALREADY = "contacts_add_already"
    /** The card's line after a 2xx WITH a `reason_id`: not added, waiting for their key (CIRISClient#188). */
    const val ADD_PENDING = "contacts_add_pending"

    // ── A pending code (CIRISClient#188): its own row, never a contact row ──
    /** The row for a code the node accepted but could not complete; `<id>` is the key it named. */
    fun pending(id: String) = "contacts_pending_$id"
    /** Ask the node again, now: opens the ConfirmSheet of [RETRY_CONFIRM_PREFIX], never asks on its own. */
    fun pendingRetry(id: String) = "btn_contacts_pending_retry_$id"
    /** ConfirmSheet prefix: `btn_contacts_retry_confirm` / `btn_contacts_retry_cancel` (CSD-005 `retry_confirm`). */
    const val RETRY_CONFIRM_PREFIX = "contacts_retry"
    /** Forget the code. Nothing on the node changes — it never wrote a row. */
    fun pendingForget(id: String) = "btn_contacts_pending_forget_$id"
    /** How far adding a contact got, under its name (CSD-005 `x_private:contact_reach`, 0.5.245). */
    fun reach(keyId: String) = "contacts_reach_$keyId"
    /** "Not heard from since {date}" (CSD-005 `x_private:contact_stale`, 0.5.245). */
    fun stale(keyId: String) = "contacts_stale_$keyId"
    /** The row's status line: still asking / stopped / refused by id. */
    fun pendingStatus(id: String) = "contacts_pending_status_$id"
    /** QrScanAction beside [ADD_KEY]; it fills the field and never submits (CSD-005). */
    const val SCAN = "btn_scan_contact_code"

    // ── Share my contact code (CSD-092; the tags are that CSD's contract) ──
    const val CODE_OPEN = "btn_contact_code_open"
    const val CODE_CARD = "card_contact_code"
    const val CODE_TEXT = "text_contact_code"
    const val CODE_QR = "qr_contact_code"
    const val CODE_COPY = "btn_contact_code_copy"
    const val CODE_NODES_ALL = "opt_contact_code_nodes_all"
    const val CODE_NODES_LIST = "opt_contact_code_nodes_list"
    const val CODE_NODES_NONE = "opt_contact_code_nodes_none"
    const val CODE_PRIVATE_NOTE = "text_contact_code_private_note"
    const val CODE_INCLUDED = "text_contact_code_included"
    const val CODE_REFUSAL = "contact_code_refusal"
    const val CODE_UNREACHABLE = "contact_code_unreachable"
    const val CODE_MAKE_REACHABLE = "btn_contact_code_make_reachable"
    const val CODE_LOADING = "contact_code_loading"
    const val CODE_ERROR = "contact_code_error"
    /** Not in CSD-092 (it names no close or status tag); needed to drive the card shut and read the announce. */
    const val CODE_CLOSE = "btn_contact_code_close"
    const val CODE_REACHABLE_STATUS = "text_contact_code_reachable_status"
    fun codeNode(nodeKeyId: String) = "row_contact_code_node_$nodeKeyId"

    fun row(keyId: String) = "contacts_row_$keyId"
    /** The trust chip on the row — Trusted / Untrusted / Blocked / Unknown (CSD-005 `x_private:trust_state`). */
    /** What stands about the open contact's key, in its details. */
    const val KEY_STATE = "txt_contacts_key_state"
    fun rowTrust(keyId: String) = "contacts_row_trust_$keyId"
    fun chat(keyId: String) = "btn_contacts_chat_$keyId"
    /** Where the request to this person stands, and its Try again (CIRISClient#646). */
    fun request(keyId: String) = "txt_contacts_request.$keyId"
    fun requestRetry(keyId: String) = "btn_contacts_request_retry.$keyId"
    /** Cancel a request the node keeps, while nothing of it has left. */
    fun requestCancel(keyId: String) = "btn_contacts_request_cancel.$keyId"
    /** The last Cancel or Try now on their request did not go through: refused, or no answer came. */
    fun requestNotDone(keyId: String) = "txt_contacts_request_not_done.$keyId"
    fun pick(keyId: String) = "btn_contacts_pick_$keyId"
    fun ineligible(keyId: String) = "contacts_chat_ineligible_$keyId"
    /** Under the name of a contact whose keys this node does not hold (CSD-005 `projection_missing`). */
    fun projectionMissing(keyId: String) = "txt_contacts_projection_missing.$keyId"
    /** The hamburger; `ItemRow` derives it from the receipt id, which is the key id. */
    fun receipt(keyId: String) = "btn_receipt_$keyId"
    fun receiptActChat(keyId: String) = "btn_receipt_act_chat_$keyId"
    /** Remove a contact (CSD-005): one step, a way out (CC 4.5.13). [REMOVE_MEANS] says what it does, [RESULT_ADD_AGAIN] is the way back. */
    fun receiptActRemove(keyId: String) = "btn_receipt_act_remove_$keyId"
    fun receiptActBlock(keyId: String) = "btn_receipt_act_block_$keyId"
    fun blocked(keyId: String) = "txt_contacts_blocked.$keyId"
    /** On the receipt, under its acts: what Remove does, said before it is pressed. */
    const val REMOVE_MEANS = "txt_contacts_remove_means"
    /** "Rename" on a contact's receipt (CIRISClient#380); the sheet it opens is [RENAME_PREFIX]. */
    fun receiptActRename(keyId: String) = "btn_receipt_act_rename_$keyId"
    const val RENAME_PREFIX = "contacts_rename"

    /** The grants still active after a removal — named, with why. Never "removed" while it shows. */
    const val REMOVE_REMAINING = "contacts_remove_remaining"
    const val REMOVE_DONE = "contacts_remove_done"
    const val REMOVE_REFUSAL = "contacts_remove_refusal"
    const val REMOVE_DISMISS = "btn_contacts_remove_dismiss"

    // ── An invitation to talk (0.5.218, CIRISServer#706; CSD-005, CSD-091) ──
    /** The row's "wants to talk with you" flag. */
    fun chatInvite(keyId: String) = "contacts_chat_invite_$keyId"
    /** Accept: opens the ConfirmSheet, never answers on its own. */
    fun chatAccept(keyId: String) = "btn_contacts_chat_accept_$keyId"
    /** Decline: one step, a way out (CC 4.5.13). [chatDeclineTold] says beforehand that they are told. */
    fun chatDecline(keyId: String) = "btn_contacts_chat_decline_$keyId"
    fun chatDeclineTold(keyId: String) = "txt_contacts_chat_decline_told.$keyId"
    /** ConfirmSheet prefix: `btn_contacts_chat_accept_confirm` / `btn_contacts_chat_accept_cancel`. */
    const val ACCEPT_CONFIRM_PREFIX = "contacts_chat_accept"
    const val DECLINE_REFUSAL = "contacts_chat_decline_refusal"

    // ── People under the destinations shell (CSD-005 §2, §2.1; CIRISClient#383). The names the card derives. ──
    /** The contacts' own state block under the destinations shell, by the names the card derives (CSD-005 `list`). */
    const val LIST_STATE = "state_contacts_list"
    const val LIST_LOADING = "state_contacts_list__loading"
    const val LIST_ERROR = "state_contacts_list__error"
    const val LIST_REFUSED = "state_contacts_list__refused"
    const val LIST_EMPTY = "state_contacts_list__empty"
    const val LIST_POPULATED = "state_contacts_list__populated"
    /** The Groups section's own state block, one tag per state (CSD-005 `groups`). */
    const val GROUPS_STATE = "state_contacts_groups"
    const val GROUPS_LOADING = "state_contacts_groups__loading"
    const val GROUPS_ERROR = "state_contacts_groups__error"
    const val GROUPS_REFUSED = "state_contacts_groups__refused"
    const val GROUPS_EMPTY = "state_contacts_groups__empty"
    const val GROUPS_POPULATED = "state_contacts_groups__populated"
    /** The section's own Try again, under a groups read that failed or was refused. */
    const val GROUPS_RETRY = "btn_contacts_groups_retry"
    /** A group's row, which opens that group's page (CSD-103); CSD-149 §2.11's tag. */
    fun group(id: String) = "row_contacts_group.$id"
    /** The row's Open, the act the row's press also does. */
    fun groupOpen(id: String) = "btn_contacts_open_group.$id"
    /** The row's circle, as the read serves it. */
    fun groupScope(id: String) = "scope_contacts_group_scope.$id"
    /** Under the section where the notes read got no answer. */
    const val NOTES_UNREAD = "txt_contacts_notes_unread"
    /** The paste sentence drawn in place of the scan control where `camera = none`: the part, and its one sentence. */
    const val SCAN_NONE = "scan_contacts_code_paste"
    const val SCAN_PASTE = "scan_contacts_code_paste__paste"
    /** "New group" at the Groups section's header: it opens CSD-102's founding card, drawn here (CSD-005 `group_new`). */
    const val GROUP_NEW = "btn_contacts_group_new"
    const val FOUNDING = "card_contacts_founding"
    /** The one outcome line (CSD-005 `result`): one tag per act and kind of result, one Close. */
    const val RESULT_ADD_ANSWERED = "txt_contacts_add_answered"
    const val RESULT_ADD_REFUSED = "txt_contacts_add_refusal"
    const val RESULT_REMOVE = "txt_contacts_remove_result"
    const val RESULT_DECLINE = "txt_contacts_chat_decline_refusal"
    const val RESULT_DISMISS = "btn_contacts_result_dismiss"
    /** Under a removal's outcome: the add card again, with their ID in its field where they had one. */
    const val RESULT_ADD_AGAIN = "btn_contacts_add_again"
}

/**
 * WHICH ROWS OF A LIST SHOW A FRAGMENT OF THEIR KEY (CSD-005 §2, CSD-103 §2; the client lead, 2026-12-19). A row
 * shows a name and not a key. The fragment stays only where it is what tells rows apart: the row has no known name
 * ([names] holds null for it), or another row of the same list is titled the same. Compared as a person reads
 * them: trimmed, case ignored. Returns the indexes that keep their fragment.
 */
fun rowsThatShowTheirKey(names: List<String?>): Set<Int> {
    val titled = names.map { it?.trim()?.lowercase()?.takeIf { n -> n.isNotEmpty() } }
    val shared = titled.filterNotNull().groupingBy { it }.eachCount().filterValues { it > 1 }.keys
    return titled.indices.filter { titled[it] == null || titled[it] in shared }.toSet()
}

/** The registry's context key `camera` (draft 7; CIRISConstitution#282, ruling 1): can this device scan a code. */
enum class CameraContext { READY, NONE }

/**
 * The context value for what the platform said BEFORE the screen opened. A camera this app may use, or may ask
 * to use, is [CameraContext.READY]: the scan control is drawn, and the prompt is the person's own press. Access
 * refused, or no camera, is [CameraContext.NONE]: the sentence that says to paste. There is no third value: no
 * loading and no error of it.
 */
fun cameraContextOf(access: ai.ciris.mobile.shared.platform.QrCameraAccess): CameraContext = when (access) {
    ai.ciris.mobile.shared.platform.QrCameraAccess.Granted,
    ai.ciris.mobile.shared.platform.QrCameraAccess.Askable,
    -> CameraContext.READY
    ai.ciris.mobile.shared.platform.QrCameraAccess.Denied,
    is ai.ciris.mobile.shared.platform.QrCameraAccess.Unavailable,
    -> CameraContext.NONE
}

/** The sentence drawn where `camera = none`, as a localization key: why there is nothing to scan with, and to paste. */
fun cameraNoneMessageKey(access: ai.ciris.mobile.shared.platform.QrCameraAccess): String = when (access) {
    is ai.ciris.mobile.shared.platform.QrCameraAccess.Unavailable ->
        ai.ciris.mobile.shared.platform.QrScanState.Unavailable(access.reason).messageKey()
    else -> ai.ciris.mobile.shared.platform.QrScanState.PermissionDenied.messageKey()
} ?: "mobile.qr_scan_unavailable_platform"

/**
 * A run can say which value the context has (`CIRIS_VARIANT_CAMERA=ready|none`, test mode only, through
 * [ai.ciris.mobile.shared.testing.UxVariants]); anything else is what the platform says. So a machine with a camera
 * can show the screen a machine without one draws, and the reverse.
 */
fun settledCameraAccess(
    platform: ai.ciris.mobile.shared.platform.QrCameraAccess,
    forced: String = ai.ciris.mobile.shared.testing.UxVariants.of("CAMERA"),
): ai.ciris.mobile.shared.platform.QrCameraAccess = when (forced) {
    "ready" -> ai.ciris.mobile.shared.platform.QrCameraAccess.Granted
    "none" -> ai.ciris.mobile.shared.platform.QrCameraAccess.Unavailable(ai.ciris.mobile.shared.platform.QrScanUnavailable.NO_CAMERA)
    else -> platform
}

/** The one state the Groups section is in (CSD-005 §2.1, the `groups` StateBlock). */
enum class GroupsSectionState { IDLE, LOADING, ERROR, REFUSED, EMPTY, POPULATED }

/**
 * The groups read as a visit draws it. People asks its groups as it opens, and that ask drops the last answer; until
 * this visit has asked ([asked]), whatever the app still holds (an answer from an earlier visit, or none) is not this
 * visit's, and the section draws loading rather than an old list or a section with nothing in it. Once asked, the
 * read is drawn as it is: NotAsked after that is the model's idle again (a node change, a sign-out).
 */
fun visitShows(read: ai.ciris.mobile.shared.viewmodels.GroupsRead, asked: Boolean): ai.ciris.mobile.shared.viewmodels.GroupsRead =
    if (asked) read else ai.ciris.mobile.shared.viewmodels.GroupsRead.Loading

fun groupsSectionState(read: ai.ciris.mobile.shared.viewmodels.GroupsRead): GroupsSectionState = when (read) {
    ai.ciris.mobile.shared.viewmodels.GroupsRead.NotAsked -> GroupsSectionState.IDLE
    ai.ciris.mobile.shared.viewmodels.GroupsRead.Loading -> GroupsSectionState.LOADING
    is ai.ciris.mobile.shared.viewmodels.GroupsRead.Failed -> GroupsSectionState.ERROR
    is ai.ciris.mobile.shared.viewmodels.GroupsRead.Refused -> GroupsSectionState.REFUSED
    is ai.ciris.mobile.shared.viewmodels.GroupsRead.Listed ->
        if (read.groups.isEmpty()) GroupsSectionState.EMPTY else GroupsSectionState.POPULATED
}

/**
 * The outcome line's tag for [result] (CSD-005 §2.1): each act's line under its own name, and no answer to an add
 * never under the refusal's.
 */
fun outcomeTag(result: ai.ciris.mobile.shared.viewmodels.PeopleResult): String? = when (result) {
    ai.ciris.mobile.shared.viewmodels.PeopleResult.NONE -> null
    ai.ciris.mobile.shared.viewmodels.PeopleResult.ADDED -> PeopleTags.RESULT_ADD_ANSWERED
    ai.ciris.mobile.shared.viewmodels.PeopleResult.DEVICE_CODE -> PeopleTags.ADD_DEVICE_CODE
    ai.ciris.mobile.shared.viewmodels.PeopleResult.ADD_REFUSED -> PeopleTags.RESULT_ADD_REFUSED
    ai.ciris.mobile.shared.viewmodels.PeopleResult.ADD_FAILED -> PeopleTags.ADD_NOT_KNOWN
    ai.ciris.mobile.shared.viewmodels.PeopleResult.REMOVED,
    ai.ciris.mobile.shared.viewmodels.PeopleResult.REMOVE_REFUSED,
    ai.ciris.mobile.shared.viewmodels.PeopleResult.REMOVE_FAILED,
    -> PeopleTags.RESULT_REMOVE
    ai.ciris.mobile.shared.viewmodels.PeopleResult.DECLINE_REFUSED,
    ai.ciris.mobile.shared.viewmodels.PeopleResult.DECLINE_FAILED,
    -> PeopleTags.RESULT_DECLINE
}

/** The act the line answers, as a localization key: the line names it (CIRISConstitution#282, ruling 2). */
fun outcomeActKey(result: ai.ciris.mobile.shared.viewmodels.PeopleResult): String? = when (result) {
    ai.ciris.mobile.shared.viewmodels.PeopleResult.NONE -> null
    ai.ciris.mobile.shared.viewmodels.PeopleResult.ADDED,
    ai.ciris.mobile.shared.viewmodels.PeopleResult.DEVICE_CODE,
    ai.ciris.mobile.shared.viewmodels.PeopleResult.ADD_REFUSED,
    ai.ciris.mobile.shared.viewmodels.PeopleResult.ADD_FAILED,
    -> "mobile.contacts_add_open"
    ai.ciris.mobile.shared.viewmodels.PeopleResult.REMOVED,
    ai.ciris.mobile.shared.viewmodels.PeopleResult.REMOVE_REFUSED,
    ai.ciris.mobile.shared.viewmodels.PeopleResult.REMOVE_FAILED,
    -> "mobile.people_result_remove"
    ai.ciris.mobile.shared.viewmodels.PeopleResult.DECLINE_REFUSED,
    ai.ciris.mobile.shared.viewmodels.PeopleResult.DECLINE_FAILED,
    -> "mobile.people_result_decline"
}

/** How a trust state reads: a glyph and a tone. Never a colour. */
fun PeerTrustState.reading(): Pair<GlyphName, Tone> = when (this) {
    PeerTrustState.TRUSTED -> GlyphName.CHECK to Tone.OK
    PeerTrustState.UNKNOWN -> GlyphName.QUESTION to Tone.MUTE
    PeerTrustState.UNTRUSTED -> GlyphName.WARNING to Tone.DIM
    PeerTrustState.BLOCKED -> GlyphName.STOP to Tone.DANGER
}

/** `consent:replication:v1` — the one dimension a contact row is (CIRISApiClient.listContacts). */
const val CONTACT_GRANT_DIMENSION = "consent:replication:v1"
const val CONTACT_GRANT_CC = "CC 3.3.7"

/**
 * The receipt a contact row carries. A contact IS a `consent:replication:v1`
 * grant, and since ciris-server 0.5.213 each `/v1/contacts` row carries that
 * grant's envelope as `grant` (CIRISServer#616). Every fact is read off it:
 *
 * - who it is about — `subject_key_ids`
 * - who sent it — `attesting_key_id`, which since 0.5.211 is the PERSON who
 *   consented (the owner's federation identity), NOT this node; [attesterGloss]
 *   says so under the key, because "who sent it" alone reads as "the node"
 * - who can see it — `cohort_scope`, whose circle the sheet names
 * - what it is — `dimension`
 * - the rule it follows — `consent_prefixes`
 * - which of my agents it is for — `for_key_id`
 *
 * An older node sends no `grant`. Then only the subject (the row's key) is
 * wire; the dimension stays [Fact.ByRule] because a contact IS a
 * `consent:replication:v1` grant (CC 3.3.7, and the route serves nothing
 * else); and the attester, the scope and the rule are [Fact.NotSent]. The
 * attester USED to be fixed as "this node", but consent moved to the person at
 * 0.5.211; the scope USED to be fixed as "federation", but the grant's
 * `cohort_scope` is the consent AUDIENCE the person chose (`peer.rs`:
 * `audience … unwrap_or(FEDERATION)`) — so a grant-less row cannot say either,
 * and the receipt must not guess. A member the grant does carry but leaves
 * empty is likewise [Fact.NotSent].
 */
/** What pressing a contact's row, or its chat chip, does (CSD-005). One answer for both, so they cannot differ. */
enum class ContactPress { OPEN_CHAT, ACCEPT_INVITATION, NOTHING }

/**
 * A row with an invitation waiting opens the accept sheet, because opening the chat
 * would accept it; a device's row has no one to chat with; every other row opens the chat.
 */
fun contactPress(invited: Boolean, deviceOnly: Boolean): ContactPress = when {
    deviceOnly -> ContactPress.NOTHING
    invited -> ContactPress.ACCEPT_INVITATION
    else -> ContactPress.OPEN_CHAT
}

/**
 * Does removing a contact sign a withdrawal of consent? Only a 0.5 node (edition 1)
 * does. On 0.6 the node deletes its own records and signs nothing, and while the
 * edition is unread the sheet fails closed: it names neither the consent nor the signer.
 */
fun removalWithdrawsConsent(edition: NodeEdition): Boolean = edition == NodeEdition.EDITION_1

/**
 * Does a grant-less contact row's receipt name the `consent:replication:v1` rule?
 * Only on edition 1, where a contact IS that grant. On 0.6 a contact is a local
 * entry signed by no one, and an unread edition does not claim a consent either.
 */
fun receiptNamesConsentRule(edition: NodeEdition): Boolean = edition == NodeEdition.EDITION_1

fun contactReceipt(
    contact: Contact,
    attesterGloss: String,
    openChatLabel: String,
    scopeNote: String,
    onOpenChat: () -> Unit,
    /** Remove (withdraw consent); null leaves the act off, e.g. while a removal runs. */
    removeLabel: String? = null,
    onRemove: (() -> Unit)? = null,
    /** Rename (the owner's own label for this person, server 0.6.7+); null leaves the act off. */
    renameLabel: String? = null,
    onRename: (() -> Unit)? = null,
    /** Block, or unblock, this person (CSD-152): opens the panel. Null leaves the act off: a device that serves no block, or a contact that is a device. */
    blockLabel: String? = null,
    onBlock: (() -> Unit)? = null,
    /** The node's edition: a grant-less row names the consent rule on edition 1 only. */
    edition: NodeEdition = NodeEdition.EDITION_1,
    /** What a contact kept on this node only IS (`mobile.receipt_contact_local`), drawn when [edition] is not 1. */
    localDimension: String = "",
): Receipt {
    val g = contact.grant
    fun wire(v: String?, gloss: String? = null): Fact =
        v?.takeIf { it.isNotBlank() }?.let { Fact.Wire(it, gloss) } ?: Fact.NotSent
    return Receipt(
        id = contact.keyId,
        subject = if (g == null) Fact.Wire(contact.keyId)
        else wire(g.subjectKeyIds.filter { it.isNotBlank() }.joinToString(", ")),
        attester = when {
            g == null || g == ai.ciris.mobile.shared.models.federation.ContactGrant() -> Fact.NotSent
            // A consent somebody gave is signed by them: one that names nobody is not in order.
            else -> wire(g.attestingKeyId, attesterGloss).takeIf { it != Fact.NotSent } ?: Fact.Missing
        },
        scope = if (g == null) Fact.NotSent else wire(g.cohortScope),
        dimension = Dim.consentKind,
        dimensionValue = if (g != null) wire(g.dimension)
        else if (receiptNamesConsentRule(edition)) Fact.ByRule(CONTACT_GRANT_DIMENSION, CONTACT_GRANT_CC)
        else if (localDimension.isNotBlank()) Fact.InOurWords(localDimension) else Fact.NotSent,
        rule = if (g == null) Fact.NotSent else wire(g.consentPrefixes.filter { it.isNotBlank() }.joinToString(", ")),
        forAgent = if (g == null) null else wire(g.forKeyId),
        acts = buildList {
            // A device's row has no one to chat with ([contactPress]), so its receipt offers no chat either.
            if (!contact.deviceOnly) add(ReceiptAct(openChatLabel, PeopleTags.receiptActChat(contact.keyId), onAct = onOpenChat))
            if (renameLabel != null && onRename != null) {
                add(ReceiptAct(renameLabel, PeopleTags.receiptActRename(contact.keyId), onAct = onRename))
            }
            if (removeLabel != null && onRemove != null) {
                add(ReceiptAct(removeLabel, PeopleTags.receiptActRemove(contact.keyId), onAct = onRemove))
            }
            if (blockLabel != null && onBlock != null && !contact.deviceOnly) {
                add(ReceiptAct(blockLabel, PeopleTags.receiptActBlock(contact.keyId), onAct = onBlock))
            }
        },
        scopeNote = scopeNote,
    )
}

/** The one state the People list is in (CSD-005 §2.1, the `list` StateBlock). */
enum class PeopleListState { IDLE, LOADING, ERROR, REFUSED, EMPTY, POPULATED }

/**
 * Which state the list draws, from what the node said ([read]), whether a read is out
 * ([loading]) and whether there is a row to draw ([hasRows]: a contact or a held code).
 *
 * A read that is out is [PeopleListState.LOADING], also over rows the app still holds: the last
 * list is not drawn as the answer to a new ask (CSD/5 L3). The list's own quiet reads
 * ([ai.ciris.mobile.shared.viewmodels.ContactsViewModel.poll], and the one after a removal or a
 * new name) set no [loading] and keep them.
 * A failed read is [PeopleListState.ERROR] and a refusal [PeopleListState.REFUSED]; neither
 * is ever [PeopleListState.EMPTY], which needs an answer. A bare 404 is a failed read
 * ([ContactsRead.Failed]). Rows are drawn only where the state is [PeopleListState.POPULATED].
 */
fun peopleListState(read: ContactsRead, loading: Boolean, hasRows: Boolean): PeopleListState = when {
    loading -> PeopleListState.LOADING
    read is ContactsRead.Failed -> PeopleListState.ERROR
    read is ContactsRead.Refused -> PeopleListState.REFUSED
    read == ContactsRead.NotAsked -> PeopleListState.IDLE
    hasRows -> PeopleListState.POPULATED
    else -> PeopleListState.EMPTY
}

/**
 * Whether the add card is drawn (CSD-005 `add_card`): the person opened it, or the node
 * ANSWERED an empty list (the one list with exactly one useful next move), or the last
 * add's line is still showing. A read that failed, was refused or is still out never
 * opens it: nothing is known about the list then.
 */
fun addCardShown(open: Boolean, state: PeopleListState, searching: Boolean, addLineShowing: Boolean): Boolean =
    open || (state == PeopleListState.EMPTY && !searching) || addLineShowing

/**
 * Whether an add's [result] scrolls People's list to the add card (CSD-005 `add_card`): a refusal or no answer, while
 * the card is drawn, is one the person answers by changing the code in its field, and the outcome line that says it
 * arrives above the list and pushes the card down. An added contact closes the card, so it scrolls nothing.
 */
fun keepAddCardInView(result: PeopleResult, addCardShown: Boolean): Boolean =
    addCardShown && (result == PeopleResult.ADD_REFUSED || result == PeopleResult.ADD_FAILED || result == PeopleResult.DEVICE_CODE)

/**
 * The add card's place in People's list (PeopleDestinationBody): who wants to connect, where somebody does, the Groups section, the contacts' title, then the
 * contacts' own state block where [state] draws one, then the card.
 */
fun addCardIndex(state: PeopleListState, requestsWait: Boolean = false): Int = (if (requestsWait) 1 else 0) + when (state) {
    PeopleListState.IDLE, PeopleListState.POPULATED -> 2
    PeopleListState.ERROR, PeopleListState.REFUSED, PeopleListState.LOADING, PeopleListState.EMPTY -> 3
}

/** What the last add left on the card (CSD-005 `add_result`). */
enum class AddResult { NONE, ANSWERED, REFUSED, FAILED }

/**
 * One value for the card's line. No answer ([notKnown]) is [AddResult.FAILED] and is
 * never read as a refusal, whatever else is set.
 */
fun addResultOf(notKnown: Boolean, refused: Boolean, answered: Boolean): AddResult = when {
    notKnown -> AddResult.FAILED
    refused -> AddResult.REFUSED
    answered -> AddResult.ANSWERED
    else -> AddResult.NONE
}

/**
 * The words under a group's row on People: the bundle key and its `{count}`, or null
 * where the node sent no count. One person reads "1 person", as Chats says it
 * (`ChatPeople.One`); never "1 people".
 */
fun groupPeopleLine(count: Int): Pair<String, String?>? = when {
    count <= 0 -> null
    count == 1 -> "mobile.community_chat_room_one" to null
    else -> "households.members_count" to count.toString()
}
