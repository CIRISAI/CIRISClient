package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.brokeBecause
import ai.ciris.mobile.shared.api.refusedBecause
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.components.AnnounceDecisionCard
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import ai.ciris.mobile.shared.viewmodels.FedIdAdd
import ai.ciris.mobile.shared.viewmodels.FederationIdentitySetupState
import ai.ciris.mobile.shared.viewmodels.NodeSwitcherViewModel
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import ai.ciris.mobile.shared.ui.primitives.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar
import kotlinx.coroutines.flow.first

/**
 * **Add Federation ID (catch-up flow)** — the guided path for an EXISTING logged-in
 * user whose node is owned the legacy way (a password/OAuth ROOT WA with NO fed-ID).
 *
 * These users must NOT redo account creation. They take the session-authed
 * `POST /v1/self/upgrade-owner` path (mint fed-ID + re-root the node on it, login
 * preserved) — NOT the first-run `claim-remote` path (which needs a one-time console
 * PIN that no longer exists on an already-claimed node). The whole flow is driven by
 * [NodeSwitcherViewModel.upgradeToFedId].
 *
 * Steps (single scrolling screen):
 *  1. A UNIQUE, non-generic fed-ID label (same validation as the first-run wizard —
 *     [FederationIdentitySetupState.REJECTED_GENERIC_LABELS] — to avoid the
 *     `ciris-client-user` identity collision). This names + keys the "one canonical
 *     you".
 *  2. The SAME first-class announce decision as first-run ([AnnounceDecisionCard]),
 *     WITHOUT the trace opt-in: that write is the Data card's (CSD-039), read back
 *     there, and this screen points at it rather than issuing a second write it
 *     cannot read back (CSD-086 §3).
 *  3. Confirm — three facts, two buttons (CC: re-rooting the node on a new
 *     fed-ID signs an owner binding) — then run the upgrade (mint → re-root →
 *     optional announce). On success the screen leaves via [onDone] and [FedIdResultSheet]
 *     says so, or Manage Nodes; what did not land is said here ([FedIdAdd]).
 *
 * A device that already HAS a fed-ID ([NodeSwitcherViewModel.ownerHasFedId] true)
 * is told so and offered no form: a second mint would collide.
 *
 * The app performs NO crypto — the local node mints + signs everything.
 */
/**
 * Localized string with a hardcoded fallback for keys not yet in the manifest.
 * [localizedString] returns the KEY itself when a key is absent (not ""), so a
 * plain `.ifEmpty {}` wouldn't fall back — treat "blank OR equals the key" as
 * missing and render [fallback]. Lets this screen ship before en.json is updated.
 */
@Composable
private fun l10nOr(key: String, fallback: String): String {
    val v = localizedString(key)
    return if (v.isBlank() || v == key) fallback else v
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddFederationIdScreen(
    viewModel: NodeSwitcherViewModel,
    onBack: () -> Unit,
    /** Navigate away after a successful upgrade (typically back to Manage Nodes). */
    onDone: () -> Unit,
) {
    val add by viewModel.fedIdAdd.collectAsState()
    val inProgress = add == FedIdAdd.Running
    val ownerHasFedId by viewModel.ownerHasFedId.collectAsState()

    var label by remember { mutableStateOf("") }
    var announce by remember { mutableStateOf(false) }
    // The confirm is open: three facts before anything is made or signed.
    var confirming by remember { mutableStateOf(false) }

    // Label validation mirrors the first-run wizard: a name is REQUIRED and must not
    // be a generic default (those collide identities across devices).
    val labelTrimmed = label.trim()
    val labelIsGeneric = labelTrimmed.lowercase() in
        FederationIdentitySetupState.REJECTED_GENERIC_LABELS
    val labelHasError = labelTrimmed.isEmpty() || labelIsGeneric
    val alreadyHasFedId = ownerHasFedId == true
    val canConfirm = !labelHasError && !inProgress && !alreadyHasFedId

    // Each visit starts with nothing said, and leaves when all that was asked for went through.
    val leave by rememberUpdatedState(onDone)
    LaunchedEffect(Unit) {
        viewModel.enterAddFedId()
        viewModel.fedIdAdd.first { it is FedIdAdd.Done }
        leave()
    }
    // What this page said goes with it. What it could not say any more, [FedIdResultSheet] says over the next one. Read here,
    // with the page: by the time the effect runs a quick answer can be there that no frame has drawn yet.
    val drawn = add
    DisposableEffect(drawn) {
        onDispose { if (drawn is FedIdAdd.NotAdded || drawn is FedIdAdd.NotAnnounced) viewModel.fedIdAddSaid(drawn) }
    }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = {
                    Text(l10nOr("mobile.add_fedid_title", "Add Federation ID"))
                },
                // The shell has no back for this page, which is under no destination: it returns to where it was
                // called from, so its own is drawn everywhere.
                flowNavigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testableClickable("btn_add_fedid_back") { onBack() },
                    ) {
                        Icon(
                            imageVector = CIRISIcons.arrowBack,
                            contentDescription = localizedString("mobile.common_back"),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .testableVerticalScroll(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // ── The ID is added and the announce did not land ────────────────
            (add as? FedIdAdd.NotAnnounced)?.let { NotAnnounced(it.refusal) }
            // No answer came to the ID, the list names one now, and the announce
            // that was to follow was never sent.
            if (alreadyHasFedId && (add as? FedIdAdd.NotAdded)?.announceNotSent == true) {
                Said("txt_fedid_notice", neverSentText(), refused = false)
            }

            // ── The EMPTY state: nothing to add ──────────────────────────────
            // Login hides the door when a fed-ID exists; the ManageNodes entry
            // and the catch-up effect do not, and a form here would mint a
            // second identity for a device that has one (CSD-086 §2).
            // Not while this page's own ID is being added: the list says so before the chain has ended.
            if (alreadyHasFedId && !inProgress) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().testable("txt_fedid_absent"),
                ) {
                    Text(
                        text = localizedString("mobile.add_fedid_already"),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp),
                    )
                }
                return@Column
            }

            Text(
                text = l10nOr(
                    "mobile.add_fedid_intro",
                    "You're signed in already — this adds a federation ID to your existing " +
                        "account without re-creating it. Your login is preserved.",
                ),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // ── Step 1: unique, non-generic fed-ID label ─────────────────────
            Text(
                text = l10nOr("mobile.add_fedid_label_heading", "Name your federation ID"),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            rememberTextInputDriver("input_fed_label", label, enabled = !inProgress) { label = it }
            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                label = {
                    Text(localizedString("mobile.setup_fedid_label").ifEmpty { "Federation ID name" })
                },
                placeholder = {
                    Text(
                        localizedString("mobile.setup_fedid_label_hint")
                            .ifEmpty { "e.g. firstname-lastname-v1" }
                    )
                },
                singleLine = true,
                isError = labelHasError,
                enabled = !inProgress,
                modifier = Modifier
                    .fillMaxWidth()
                    .testable("input_fed_label"),
            )
            Text(
                text = when {
                    labelTrimmed.isEmpty() ->
                        localizedString("mobile.setup_fedid_label_required")
                            .ifEmpty { "A unique name is required." }
                    labelIsGeneric ->
                        localizedString("mobile.setup_fedid_label_generic")
                            .ifEmpty { "That name is too generic — choose a unique one." }
                    else ->
                        localizedString("mobile.setup_fedid_label_ok").ifEmpty { "Looks good." }
                },
                color = if (labelHasError) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                },
                fontSize = 12.sp,
            )

            // ── Step 2: the first-class announce decision (reused) ───────────
            // No trace opt-in here: that write belongs to the Data card, where
            // it is read back. Announcing is what makes it possible at all.
            AnnounceDecisionCard(
                announce = announce,
                onAnnounceChange = { on -> announce = on },
                traceOptIn = false,
                onTraceOptInChange = {},
                showTraceOptIn = false,
                costTestTag = "txt_fedid_join_cost",
                // What is signed is the answer the confirm stated.
                enabled = !inProgress,
            )
            Text(
                text = localizedString("mobile.add_fedid_traces_elsewhere", mapOf("me" to localizedString("nav.destination.me"), "data" to localizedString("nav.surface.data"))),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testable("txt_fedid_traces_elsewhere"),
            )

            // ── The ID was not added, or it isn't known; the button is re-armed ──
            (add as? FedIdAdd.NotAdded)?.let { a ->
                if (a.refusal != null) Said("txt_fedid_error", refusedText(a.refusal), refused = true)
                else Said("txt_fedid_unknown", notKnownText(listRead = ownerHasFedId != null, a.announceNotSent), refused = false)
            }

            // ── Step 3: confirm ──────────────────────────────────────────────
            // The button opens the three-fact confirm; while it is greyed the
            // keyboard cannot start it and a /click is refused.
            val onReview = { if (canConfirm) confirming = true }
            Button(
                onClick = onReview,
                enabled = canConfirm,
                modifier = Modifier
                    .fillMaxWidth()
                    .testableClickable("btn_add_fedid_confirm", enabled = canConfirm) { onReview() },
            ) {
                if (inProgress) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp).testable("txt_fedid_progress"),
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(l10nOr("mobile.add_fedid_confirm", "Add Federation ID"))
            }
        }
    }

    if (confirming) {
        ConfirmSheet(
            title = localizedString("mobile.add_fedid_sheet_title"),
            facts = listOf(
                ConfirmFact(localizedString("mobile.add_fedid_fact_who"), labelTrimmed, mono = true),
                ConfirmFact(
                    localizedString("mobile.add_fedid_fact_changes"),
                    localizedString(
                        if (announce) "mobile.add_fedid_change_announced" else "mobile.add_fedid_change_private",
                    ),
                ),
                ConfirmFact(
                    localizedString("mobile.add_fedid_fact_signs"),
                    localizedString("mobile.add_fedid_fact_signs_value"),
                ),
            ),
            confirmLabel = l10nOr("mobile.add_fedid_confirm", "Add Federation ID"),
            onConfirm = {
                confirming = false
                if (canConfirm) viewModel.upgradeToFedId(label = labelTrimmed, announce = announce)
            },
            onDismiss = { confirming = false },
            tagPrefix = "fedid",
            note = if (announce) localizedString("mobile.announce_take_back") else null,
        )
    }
}

/** What the last confirm came to, when not all of it landed. */
@Composable
private fun Said(tag: String, text: String, refused: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        color = if (refused) scheme.errorContainer else scheme.surfaceVariant,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth().testable(tag, text),
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            color = if (refused) scheme.onErrorContainer else scheme.onSurfaceVariant,
            modifier = Modifier.padding(10.dp),
        )
    }
}

/** No answer came to the ID. The list was read again since: it names none, or it couldn't be read. Then what was left undone. */
@Composable
private fun notKnownText(listRead: Boolean, announceNotSent: Boolean): String = listOfNotNull(
    "mobile.add_fedid_no_answer",
    if (listRead) "mobile.add_fedid_no_answer_none" else "mobile.add_fedid_no_answer_unread",
    "mobile.add_fedid_announce_not_sent".takeIf { announceNotSent },
).map { localizedString(it) }.joinToString(" ")

/** Where to see whether this device is announced, and to try again. */
@Composable
private fun announceLater(): String = localizedString(
    "mobile.add_fedid_announce_later",
    mapOf("people" to localizedString("nav.tab.people"), "share" to localizedString("mobile.contact_code_open")),
)

/** The ID is there, and the announcement that was to follow was never sent. */
@Composable
private fun neverSentText(): String = localizedString("mobile.add_fedid_announce_not_sent") + " " + announceLater()

/** The ID is there; whether this device is announced is refused or not known. Then where to see it, and to try again. */
@Composable
private fun NotAnnounced(refusal: NodeRefusal?) =
    Said(if (refusal != null) "txt_fedid_notice" else "txt_fedid_notice_unknown", notAnnouncedText(refusal), refused = false)

@Composable
private fun notAnnouncedText(refusal: NodeRefusal?): String = listOf(
    localizedString("mobile.add_fedid_added"),
    if (refusal != null) reachRefusal(refusal.reasonId) else localizedString("mobile.add_fedid_announce_no_answer"),
    announceLater(),
).joinToString(" ")

/** What the last confirm came to, in this page's own sentences, for a person who has left it. Null while there is nothing to say. */
@Composable
internal fun fedIdAddText(add: FedIdAdd, ownerHasFedId: Boolean?): String? = when (add) {
    FedIdAdd.Idle, FedIdAdd.Running -> null
    is FedIdAdd.Done -> add.words.map { localizedString(it) }.joinToString(" ")
    is FedIdAdd.NotAnnounced -> notAnnouncedText(add.refusal)
    is FedIdAdd.NotAdded -> when {
        add.refusal != null -> refusedText(add.refusal)
        ownerHasFedId != true -> notKnownText(listRead = ownerHasFedId != null, add.announceNotSent)
        add.announceNotSent -> localizedString("mobile.add_fedid_already") + " " + neverSentText()
        else -> localizedString("mobile.add_fedid_already")
    }
}

/** Why the ID was not added: the sentence for the device's reason, else what its status says. Never its own English. */
@Composable
private fun refusedText(refusal: NodeRefusal): String = localizedString(
    refusedBecause(refusal, carriedSession = false) ?: brokeBecause(refusal) ?: "mobile.setup_apply_refused",
)
