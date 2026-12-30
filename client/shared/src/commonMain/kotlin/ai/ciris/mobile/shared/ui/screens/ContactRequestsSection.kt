@file:OptIn(ExperimentalLayoutApi::class)

package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.ceg.formatDate
import ai.ciris.mobile.shared.ceg.shortKey
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.federation.ContactRequest
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.models.federation.InboxInvite
import ai.ciris.mobile.shared.ui.components.unprovenTitle
import ai.ciris.mobile.shared.ui.components.unprovenWarning
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.Chip
import ai.ciris.mobile.shared.ui.primitives.ChipKind
import ai.ciris.mobile.shared.ui.primitives.ChipSpec
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.ui.primitives.ItemRow
import ai.ciris.mobile.shared.ui.primitives.RowFlag
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.ui.theme.Tone
import ai.ciris.mobile.shared.ui.theme.tone
import ai.ciris.mobile.shared.viewmodels.ContactRequestNotice
import ai.ciris.mobile.shared.viewmodels.ContactRequestsRead
import ai.ciris.mobile.shared.viewmodels.ContactRequestsViewModel
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.datetime.Instant

/** CSD-109's tags. Pure, so a test can build them. */
object ContactRequestTags {
    /** The section's root: its text is the state of the read, also where the section draws nothing a person sees. */
    const val STATE = "state_contacts_requests"
    const val LIST = "contact_requests_list"
    const val EMPTY = "contact_requests_empty"
    const val LOADING = "contact_requests_loading"
    const val ERROR = "contact_requests_error"
    const val UNSUPPORTED = "contact_requests_unsupported"
    const val NOTICE = "contact_requests_notice"
    const val REFUSAL = "contact_requests_refusal"
    /** An answer that got no usable reply. Never the refusal's tag: no answer is not a no. */
    const val NOT_KNOWN = "txt_contacts_request_not_known"
    /** The one Close under whichever of the three lines is drawn (`request_result_close`). */
    const val RESULT_CLOSE = "btn_contacts_request_result_close"
    /** How many wait, where that is more than the rows drawn (CSD-109 section 2.3). Its text is the sentence. */
    const val COUNT = "txt_contacts_request_count"
    /** More rows of those that wait, and of the ignored ones. */
    const val MORE = "btn_contacts_request_more"
    const val IGNORED_MORE = "btn_contacts_request_ignored_more"
    /** The answers for all of them, on a device that gives them (CSD-109 section 2.3). */
    const val IGNORE_ALL = "btn_contacts_request_ignore_all"
    const val BRING_BACK = "btn_contacts_request_bring_back"
    const val BRING_BACK_HINT = "txt_contacts_request_bring_back_hint"
    /** Who can ask, on this device: the line that says nobody can, and the two presses. */
    const val WHO_NOBODY_NOW = "txt_contacts_request_nobody_now"
    const val WHO_SET_NOBODY = "btn_contacts_request_who_nobody"
    const val WHO_SET_ANYONE = "btn_contacts_request_who_anyone"
    const val IGNORED_TOGGLE = "contact_requests_ignored_toggle"
    const val IGNORED_LIST = "contact_requests_ignored_list"
    const val ACCEPT_CONFIRM_PREFIX = "contact_request_accept"
    const val UNPROVEN_ACCEPT_PREFIX = "contacts_unproven_accept"
    /** An invitation whose sender was not proven: keyed by its proposal, never by the person it names. */
    fun unprovenRow(id: String) = "row_contacts_unproven.$id"
    fun unprovenAccept(id: String) = "btn_contacts_unproven_accept_open.$id"
    /** Decline: one step (CC 4.5.13). [unprovenDeclineTold] says beforehand that whoever invited is told. */
    fun unprovenDecline(id: String) = "btn_contacts_unproven_decline_open.$id"
    fun unprovenDeclineTold(id: String) = "txt_contacts_unproven_decline_told.$id"
    fun row(id: String) = "row_contact_request_$id"
    fun accept(id: String) = "btn_contact_request_accept_$id"
    fun ignore(id: String) = "btn_contact_request_ignore_$id"
    fun block(id: String) = "btn_contact_request_block_$id"
    fun ignoredRow(id: String) = "row_contact_request_ignored_$id"
    fun unignore(id: String) = "btn_contact_request_unignore_$id"
}

/**
 * Who a request row names: the requester's own label, marked as theirs, or
 * "Someone" — never a name this client invented (CSD-109 §2).
 */
@Composable
internal fun requestTitle(r: ContactRequest): String {
    val label = r.requesterLabel?.takeIf { it.isNotBlank() }
    return if (label != null) localizedString("mobile.contact_requests_title_named", "label", label)
    else localizedString("mobile.contact_requests_title_someone")
}

private fun dateOf(iso: String?): String? = iso?.let { runCatching { formatDate(Instant.parse(it)) }.getOrNull() }

/** The node's sentence for a refusal, by id; its English when the bundle has none. */
@Composable
private fun refusalText(reasonId: String?, detail: String?): String =
    ai.ciris.mobile.shared.ui.components.reasonSentence(reasonId) ?: detail.orEmpty()

/**
 * People's visit to its requests (CSD-109): a new one each time the screen opens, read while it is on screen, because the
 * node has no push for requests, with the two sheets that stand in front of a yes. The screen draws this and not the
 * section, which is an item of a lazy list: scrolled off, that item is put away, and its reads and sheets with it.
 */
@Composable
fun ContactRequestsVisit(viewModel: ContactRequestsViewModel) {
    DisposableEffect(viewModel) {
        viewModel.startPolling()
        onDispose { viewModel.stopPolling() }
    }
    val confirming by viewModel.confirming.collectAsState()
    val askingUnproven by viewModel.askingUnproven.collectAsState()
    askingUnproven?.let { invite -> UnprovenConfirm(invite, viewModel) }
    confirming?.let { req ->
        val who = requestTitle(req)
        ConfirmSheet(
            title = localizedString("mobile.contact_requests_accept_title"),
            facts = listOf(
                ConfirmFact(localizedString("mobile.contact_requests_fact_who"), ai.ciris.mobile.shared.ceg.personFact(who, req.requesterKeyId)),
                ConfirmFact(
                    localizedString("mobile.contact_requests_fact_what"),
                    // The accept also sends them a request to chat: said before it is confirmed, in the add's words.
                    localizedString("mobile.contact_requests_fact_what_value") + " " + localizedString("mobile.contacts_add_sends_request"),
                ),
                ConfirmFact(
                    localizedString("mobile.contact_requests_fact_means"),
                    localizedString("mobile.contact_requests_fact_means_value"),
                ),
            ),
            confirmLabel = localizedString("mobile.contact_requests_accept"),
            onConfirm = { viewModel.confirmAccept() },
            onDismiss = { viewModel.cancelConfirm() },
            tagPrefix = ContactRequestTags.ACCEPT_CONFIRM_PREFIX,
        )
    }
}

/** Is there anything for [ContactRequestsWaiting] to draw: someone who waits, or what the last answer came to? */
@Composable
internal fun requestsWaitHere(viewModel: ContactRequestsViewModel, letIn: Set<String>? = null): Boolean {
    val read by viewModel.read.collectAsState()
    val unproven by viewModel.unproven.collectAsState()
    val notice by viewModel.notice.collectAsState()
    val refusal by viewModel.refusal.collectAsState()
    val notKnown by viewModel.notKnown.collectAsState()
    return (read as? ContactRequestsRead.Loaded)?.requests.orEmpty().any { letIn == null || it.grantAttestationId in letIn } || unproven.any { letIn == null || it.proposalId in letIn } || notice != null || refusal != null || notKnown
}

/** The two parts as one, where the page has them in one place (a picker's grid). */
@Composable
fun ContactRequestsSection(viewModel: ContactRequestsViewModel, above: Any? = null) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        if (requestsWaitHere(viewModel)) ContactRequestsWaiting(viewModel, above)
        ContactRequestsRest(viewModel)
    }
}

/**
 * Who waits to be answered, at the very top of People (CSD-109; Eric, 2026-12-26: "at the top of the contact screen, not the bottom"),
 * with what the last answer came to. The page draws it only where [requestsWaitHere]. What reads them, and the sheets its presses
 * open, are [ContactRequestsVisit]'s. [above] is what the page draws over it: when that changes, these rows have moved
 * ([rowsStand]). [letIn]: the ids drawn now, all where null. [onDrawn]: these stand before the person's eyes.
 */
@Composable
internal fun ContactRequestsWaiting(viewModel: ContactRequestsViewModel, above: Any? = null, letIn: Set<String>? = null, onDrawn: () -> Unit = {}) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val read by viewModel.read.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val notice by viewModel.notice.collectAsState()
    val refusal by viewModel.refusal.collectAsState()
    val notKnown by viewModel.notKnown.collectAsState()
    val forAll by viewModel.forAll.collectAsState()
    val allUnproven by viewModel.unproven.collectAsState()
    val heldUnproven = allUnproven.filter { letIn == null || it.proposalId in letIn }
    val loaded = read as? ContactRequestsRead.Loaded
    val held = loaded?.requests.orEmpty().filter { letIn == null || it.grantAttestationId in letIn }
    // A few rows, whatever the number that waits: the rest is said as a number (CSD-109 section 2.3). Whoever is no
    // contact can send either kind in any number, so the invitations and the requests share the rows.
    val shown by viewModel.shown.collectAsState()
    val unproven = heldUnproven.take(shown)
    val requests = held.take(shown - unproven.size)
    val total = heldUnproven.size + maxOf(loaded?.total ?: 0, held.size)
    val drawn = unproven.size + requests.size
    LaunchedEffect(requests.map { it.grantAttestationId }, unproven.map { it.proposalId }) { onDrawn() }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        notice?.let { n ->
            val text = when (n) {
                ContactRequestNotice.ACCEPTED -> localizedString("mobile.contact_requests_accepted")
                ContactRequestNotice.ACCEPT_PENDING -> localizedString("mobile.contact_requests_accept_pending")
                ContactRequestNotice.IGNORED -> localizedString("mobile.contact_requests_ignored_notice")
                ContactRequestNotice.UNIGNORED -> localizedString("mobile.contact_requests_unignored_notice")
                ContactRequestNotice.UNPROVEN_ACCEPTED -> localizedString("mobile.invites_notice_accepted")
                ContactRequestNotice.UNPROVEN_DECLINED -> localizedString("mobile.invites_notice_declined")
                ContactRequestNotice.IGNORED_ALL -> localizedString("mobile.contact_requests_ignored_all_notice", "count", forAll.toString())
                ContactRequestNotice.BROUGHT_BACK -> localizedString("mobile.contact_requests_brought_back_notice", "count", forAll.toString())
            }
            Text(text, style = type.body, color = t.tone(Tone.DIM), modifier = Modifier.testable(ContactRequestTags.NOTICE, text))
        }
        if (notKnown) {
            val text = localizedString("mobile.invites_no_answer")
            Text(text, style = type.body, color = t.danger, modifier = Modifier.testable(ContactRequestTags.NOT_KNOWN, text))
        }
        refusal?.let { r ->
            val text = refusalText(r.reasonId, r.detail).ifBlank { localizedString(ContactRequestsViewModel.NOT_MADE) }
            Text(text, style = type.body, color = t.danger, modifier = Modifier.testable(ContactRequestTags.REFUSAL, text))
        }
        if (notice != null || notKnown || refusal != null) {
            CirisTextButton(localizedString("common_close"), tag = ContactRequestTags.RESULT_CLOSE, onClick = viewModel::clearMessages)
        }

        if (total > drawn) {
            val many = localizedString("mobile.contact_requests_many", mapOf("count" to total.toString(), "shown" to drawn.toString()))
            Text(many, style = type.label, color = t.tone(Tone.DIM), modifier = Modifier.testable(ContactRequestTags.COUNT, many))
            // Beside the number, and only there: a few requests are answered one at a time.
            if (loaded?.answersForAll == true && held.firstOrNull()?.cursor != null) {
                CirisTextButton(localizedString("mobile.contact_requests_ignore_all"), tag = ContactRequestTags.IGNORE_ALL, enabled = !busy, onClick = viewModel::ignoreAll)
            }
        }
        val stand = rowsStand(above, notice, notKnown, refusal, unproven.map { it.proposalId })
        unproven.forEach { inv -> UnprovenRow(inv, busy, stand, viewModel) }
        if (requests.isNotEmpty()) Column(
            modifier = Modifier.fillMaxWidth().testable(ContactRequestTags.LIST),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // The number above says it where there are more than these.
            if (total <= drawn) Text(localizedString("mobile.contact_requests_heading"), style = type.label, color = t.tone(Tone.DIM))
            requests.forEach { req -> RequestRow(req, busy, viewModel) }
        }
        if (heldUnproven.size + held.size > drawn || (loaded?.answersForAll == true && total > drawn && drawn < ContactRequestsViewModel.KEEP)) {
            CirisTextButton(localizedString("mobile.contact_requests_more"), tag = ContactRequestTags.MORE, onClick = viewModel::showMore)
        }
    }
}

/** What stays above the contacts: the state of the read, why it failed, and whom the person ignored. Draws nothing on a node without the route. */
@Composable
internal fun ContactRequestsRest(viewModel: ContactRequestsViewModel) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val read by viewModel.read.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val ignoredShown by viewModel.ignoredShown.collectAsState()
    // The model's, not this row's: the section is one row of the page's lazy list, and a row that is scrolled out of
    // sight forgets the rest. A device that sends a page at a time is asked for the ignored ones only while they are open.
    val showIgnored by viewModel.ignoredOpen.collectAsState()
    val who by viewModel.who.collectAsState()
    Column(
        modifier = Modifier.fillMaxWidth().testable(ContactRequestTags.STATE, contactRequestsState(read)),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when (val r = read) {
            ContactRequestsRead.NotAsked, ContactRequestsRead.Loading ->
                Box(Modifier.height(0.dp).testable(ContactRequestTags.LOADING))
            ContactRequestsRead.NotOnThisNode ->
                Box(Modifier.height(0.dp).testable(ContactRequestTags.UNSUPPORTED))
            is ContactRequestsRead.Failed -> {
                val text = localizedString("mobile.contact_requests_error", "why", refusalText(r.refusal?.reasonId, r.detail)).trim()
                Text(text, style = type.body, color = t.danger, modifier = Modifier.testable(ContactRequestTags.ERROR, text))
            }
            is ContactRequestsRead.Loaded -> {
                if (r.requests.isEmpty()) {
                    Box(Modifier.height(0.dp).testable(ContactRequestTags.EMPTY))
                }
                // Who can ask, on this device. Nobody: said wherever the page is drawn, with the way back, so that an
                // empty list is not read as nobody having asked. Anybody: the press is offered once somebody has asked.
                if (who == ai.ciris.mobile.shared.models.federation.WhoMayAsk.NOBODY) {
                    val text = localizedString("mobile.contact_requests_who_nobody_now")
                    Text(text, style = type.body, color = t.tone(Tone.DIM), modifier = Modifier.testable(ContactRequestTags.WHO_NOBODY_NOW, text))
                    CirisTextButton(localizedString("mobile.contact_requests_who_anyone_set"), tag = ContactRequestTags.WHO_SET_ANYONE, enabled = !busy, onClick = {
                        viewModel.setWhoMayAsk(ai.ciris.mobile.shared.models.federation.WhoMayAsk.ANYONE)
                    })
                } else if (who == ai.ciris.mobile.shared.models.federation.WhoMayAsk.ANYONE && (r.total > 0 || r.ignoredTotal > 0)) {
                    CirisTextButton(localizedString("mobile.contact_requests_who_nobody_set"), tag = ContactRequestTags.WHO_SET_NOBODY, enabled = !busy, onClick = {
                        viewModel.setWhoMayAsk(ai.ciris.mobile.shared.models.federation.WhoMayAsk.NOBODY)
                    })
                }
                if (r.ignoredTotal > 0) {
                    CirisTextButton(
                        if (showIgnored) localizedString("mobile.contact_requests_ignored_hide")
                        else localizedString("mobile.contact_requests_ignored_show", "count", r.ignoredTotal.toString()),
                        tag = ContactRequestTags.IGNORED_TOGGLE,
                        onClick = { viewModel.openIgnored(!showIgnored) },
                    )
                    if (showIgnored) {
                        Column(
                            modifier = Modifier.fillMaxWidth().testable(ContactRequestTags.IGNORED_LIST),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (r.answersForAll) {
                                val hint = localizedString("mobile.contact_requests_bring_back_hint")
                                Text(hint, style = type.body, color = t.tone(Tone.DIM), modifier = Modifier.testable(ContactRequestTags.BRING_BACK_HINT, hint))
                                CirisTextButton(localizedString("mobile.contact_requests_bring_back"), tag = ContactRequestTags.BRING_BACK, enabled = !busy, onClick = viewModel::bringBack)
                            }
                            r.ignored.take(ignoredShown).forEach { req -> IgnoredRow(req, busy, viewModel) }
                            if (r.ignored.size > ignoredShown || (r.answersForAll && r.ignoredTotal > ignoredShown && ignoredShown < ContactRequestsViewModel.KEEP)) {
                                CirisTextButton(localizedString("mobile.contact_requests_more"), tag = ContactRequestTags.IGNORED_MORE, onClick = viewModel::showMoreIgnored)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** What the requests' read came to, in one word (CSD-109). */
private fun contactRequestsState(read: ContactRequestsRead): String = when (read) {
    ContactRequestsRead.NotAsked -> "idle"
    ContactRequestsRead.Loading -> "loading"
    ContactRequestsRead.NotOnThisNode -> "not_on_this_node"
    is ContactRequestsRead.Failed -> if (read.refusal != null) "refused" else "error"
    is ContactRequestsRead.Loaded -> if (read.requests.isEmpty()) "empty" else "populated"
}

/** How long rows have to stand as they are before one of them takes a Decline. */
private const val DECLINE_AFTER_MS = 700L

/**
 * An answered invitation goes and the next one stands where it stood, and a line that comes above the rows moves them all.
 * A second press meant for the first would decline that one for good, so for a moment after one of [moves] has changed this
 * is false, and none of the rows takes a Decline.
 */
@Composable
internal fun rowsStand(vararg moves: Any?): Boolean {
    var stand by remember(*moves) { mutableStateOf(false) }
    LaunchedEffect(*moves) {
        delay(DECLINE_AFTER_MS)
        stand = true
    }
    return stand
}

/**
 * An invitation to talk from someone this node could not prove. Its glyph is an invitation's, not a person's; it draws
 * no key and no trust chip, so nothing on it reads as the contact it names. [declines]: it has stood long enough for a Decline.
 */
@Composable
private fun UnprovenRow(inv: InboxInvite, busy: Boolean, declines: Boolean, viewModel: ContactRequestsViewModel) {
    ItemRow(
        glyph = GlyphName.INVITE,
        title = unprovenTitle(inv),
        titleLines = 2,
        secondary = localizedString("mobile.contacts_chat_invited"),
        flags = listOf(
            RowFlag(unprovenWarning(inv)),
            // Said before the press: Decline takes one step, and the one who invited is told of it.
            RowFlag(localizedString("mobile.invite_decline_tells"), tag = ContactRequestTags.unprovenDeclineTold(inv.proposalId), tone = Tone.DIM),
        ),
        controls = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip(ChipSpec(
                    label = localizedString("mobile.contacts_chat_accept"),
                    tag = ContactRequestTags.unprovenAccept(inv.proposalId),
                    kind = ChipKind.CHOICE,
                    tone = Tone.DIM,
                    onClick = { if (!busy) viewModel.requestUnproven(inv) },
                ))
                Chip(ChipSpec(
                    label = localizedString("mobile.contacts_chat_decline"),
                    tag = ContactRequestTags.unprovenDecline(inv.proposalId),
                    kind = ChipKind.CHOICE,
                    tone = Tone.DIM,
                    onClick = if (declines) ({ if (!busy) viewModel.declineUnproven(inv) }) else null,
                ))
            }
        },
        tag = ContactRequestTags.unprovenRow(inv.proposalId),
        onClick = null,
    )
}

/**
 * The yes's own confirm: who it says it is and that this device can't tell, what the yes does, and who signs. What
 * accepting does is said of the room and of this person's own key, and never of whoever invited.
 */
@Composable
private fun UnprovenConfirm(invite: InboxInvite, viewModel: ContactRequestsViewModel) {
    ConfirmSheet(
        title = unprovenTitle(invite),
        facts = listOf(
            ConfirmFact(localizedString("mobile.contacts_chat_invite_fact_from"), "${unprovenTitle(invite)}. ${unprovenWarning(invite)}"),
            ConfirmFact(localizedString("mobile.invites_confirm_means"), localizedString("mobile.invites_accept_means_community")),
            ConfirmFact(localizedString("mobile.contacts_chat_invite_fact_signs"), localizedString("mobile.contacts_chat_accept_signs_value")),
        ),
        confirmLabel = localizedString("mobile.contacts_chat_accept"),
        onConfirm = { viewModel.confirmUnproven() },
        onDismiss = { viewModel.cancelUnproven() },
        tagPrefix = ContactRequestTags.UNPROVEN_ACCEPT_PREFIX,
    )
}

@Composable
private fun RequestRow(req: ContactRequest, busy: Boolean, viewModel: ContactRequestsViewModel) {
    val id = req.grantAttestationId
    val asked = dateOf(req.requestedAt)
    val blocking = ai.ciris.mobile.shared.ui.components.blockingOffered()
    ItemRow(
        glyph = GlyphName.INVITE,
        title = requestTitle(req),
        // A sentence: at large text on a phone one line ended before it said what they want.
        titleLines = 2,
        meta = shortKey(req.requesterKeyId, head = 8, tail = 0),
        secondary = asked?.let { localizedString("mobile.contact_requests_asked", "date", it) } ?: "",
        controls = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip(ChipSpec(
                    label = localizedString("mobile.contact_requests_accept"),
                    tag = ContactRequestTags.accept(id),
                    kind = ChipKind.CHOICE,
                    tone = Tone.BRAND,
                    onClick = { if (!busy) viewModel.requestAccept(req) },
                ))
                // Only where the entry offers it: a server before 0.7.7 has nowhere to keep an ignore, and its entry says none.
                if (req.ignore != null) {
                    Chip(ChipSpec(
                        label = localizedString("mobile.contact_requests_ignore"),
                        tag = ContactRequestTags.ignore(id),
                        kind = ChipKind.CHOICE,
                        tone = Tone.DIM,
                        onClick = { if (!busy) viewModel.ignore(req) },
                    ))
                }
                // The way to stop somebody for good. It opens the panel, which says what that means, and sends nothing.
                if (blocking != null) {
                    Chip(ChipSpec(
                        label = localizedString("mobile.block_menu"),
                        tag = ContactRequestTags.block(id),
                        kind = ChipKind.CHOICE,
                        tone = Tone.MUTE,
                        onClick = { if (!busy) blocking.ask(req.requesterKeyId, req.requesterLabel) },
                    ))
                }
            }
        },
        tag = ContactRequestTags.row(id),
        onClick = null,
    )
}

@Composable
private fun IgnoredRow(req: ContactRequest, busy: Boolean, viewModel: ContactRequestsViewModel) {
    val id = req.grantAttestationId
    ItemRow(
        glyph = GlyphName.PERSON,
        title = requestTitle(req),
        meta = shortKey(req.requesterKeyId, head = 8, tail = 0),
        secondary = localizedString("mobile.contact_requests_ignored_secondary"),
        trailing = {
            Chip(ChipSpec(
                label = localizedString("mobile.contact_requests_unignore"),
                tag = ContactRequestTags.unignore(id),
                kind = ChipKind.CHOICE,
                tone = Tone.BRAND,
                onClick = { if (!busy) viewModel.unignore(req) },
            ))
        },
        tag = ContactRequestTags.ignoredRow(id),
        onClick = null,
    )
}
