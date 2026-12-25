package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.models.federation.AccordReadDraw
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import ai.ciris.mobile.shared.models.federation.KillSwitch
import ai.ciris.mobile.shared.models.federation.HaltStanding
import androidx.compose.runtime.CompositionLocalProvider
import ai.ciris.mobile.shared.viewmodels.AccordRead
import ai.ciris.mobile.shared.ui.components.AccordKeyLabelInput
import ai.ciris.mobile.shared.ui.components.LocalAccordKeyLabel
import ai.ciris.mobile.shared.ui.components.LocalAccordRosterReread
import ai.ciris.mobile.shared.ui.components.LocalAccordRosterRead
import ai.ciris.mobile.shared.viewmodels.FamilyHistoryState
import ai.ciris.mobile.shared.ui.components.rowOnlyHistory
import ai.ciris.mobile.shared.ui.components.AttestationHistoryDialog
import ai.ciris.mobile.shared.ui.components.HistoryStep
import ai.ciris.mobile.shared.ui.components.HistoryEntry
import ai.ciris.mobile.shared.ui.components.AttHistory
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.federation.AccordEditionGate
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.federation.AccordFamilyDto
import ai.ciris.mobile.shared.models.federation.AccordHistoryEventDto
import ai.ciris.mobile.shared.models.federation.AccordHolderDto
import ai.ciris.mobile.shared.models.federation.AccordInvocationDto
import ai.ciris.mobile.shared.models.federation.InvocationKind
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.components.AttKind
import ai.ciris.mobile.shared.ui.components.AttOp
import ai.ciris.mobile.shared.ui.components.AttStatus
import ai.ciris.mobile.shared.ui.components.Attestation
import ai.ciris.mobile.shared.ui.components.AttestationCard
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.components.HardwareScrubSheet
import ai.ciris.mobile.shared.ui.components.NewAttestationAction
import ai.ciris.mobile.shared.ui.components.NewAttestationMenu
import ai.ciris.mobile.shared.ui.components.ViewerAuthority
import ai.ciris.mobile.shared.viewmodels.AccordViewModel
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.ciris.mobile.shared.platform.rememberTestableScrollState
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar

/**
 * **The accord** — the HUMANITY_ACCORD constitutional surface (CSD-067): the halt in
 * force, the family and its holders, what waits for another holder's voice, and the
 * accord's history. Every object is an attestation, so every object renders as one
 * [AttestationCard] with one uniform op menu, and `[+ New]` holds the two acts a holder
 * signs here: a drill and a halt. The app holds no keys; the YubiKey touch is consent.
 */

/** Which shared sub-flow is open, if any. */
private sealed interface AccordSheet {
    data object Drill : AccordSheet
    data object Halt : AccordSheet
    data class Details(val att: Attestation) : AccordSheet
    data class History(val att: Attestation) : AccordSheet
}

// The state each section's own tag carries, as CSD-067 section 2.5 names them.

private fun haltState(read: AccordRead, standing: HaltStanding): String = when (read) {
    AccordRead.ASKING -> "loading"
    AccordRead.FAILED -> "error"
    else -> when (standing) {
        HaltStanding.Reading -> "loading"
        HaltStanding.Unknown -> "unknown"
        HaltStanding.NotHalted, HaltStanding.Lapsed -> "empty"
        is HaltStanding.Lone, HaltStanding.Confirmed -> "populated"
    }
}

private fun familyState(family: AccordFamilyDto?, read: AccordRead, edition: NodeEdition): String = when (read) {
    AccordRead.ASKING -> "loading"
    AccordRead.REFUSED -> "refused"
    AccordRead.FAILED, AccordRead.NOT_JUDGED -> "error"
    AccordRead.NOT_ON_NODE -> "not_on_this_node"
    AccordRead.ANSWERED -> when {
        family != null -> "populated"
        edition == NodeEdition.EDITION_1 -> "empty"
        else -> "not_on_this_node"
    }
}

/** The roster, the invocations and the history; a refusal has a failure's sentence and is its own state. */
private fun rowsState(read: AccordRead, none: Boolean): String = when (read) {
    AccordRead.ASKING -> "loading"
    AccordRead.FAILED -> "error"
    AccordRead.REFUSED -> "refused"
    AccordRead.NOT_ON_NODE -> "not_on_this_node"
    AccordRead.NOT_JUDGED -> "unknown"
    AccordRead.ANSWERED -> if (none) "empty" else "populated"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccordScreen(
    viewModel: AccordViewModel,
    onBack: () -> Unit,
    /** Open this node's trust root (`TrustRootScreen`) — the node's side of this root. */
    onOpenTrustRoot: () -> Unit = {},
    /**
     * Which mesh the node is on (`/v1/federation/conformance` → `edition`): a drill and a
     * halt have a body of their own on each, see [AccordEditionGate]. No default: a caller
     * that does not know must say so.
     */
    nodeEdition: NodeEdition,
) {
    val family by viewModel.family.collectAsState()
    val holders by viewModel.holders.collectAsState()
    val invocations by viewModel.invocations.collectAsState()
    val haltStatus by viewModel.haltStatus.collectAsState()
    val haltRead by viewModel.haltRead.collectAsState()
    val haltOutcomeUnknown by viewModel.haltOutcomeUnknown.collectAsState()
    val heldBackKey by viewModel.heldBackKey.collectAsState()
    val familyRead by viewModel.familyRead.collectAsState()
    val rosterRead by viewModel.rosterRead.collectAsState()
    val pendingRead by viewModel.pendingRead.collectAsState()
    val history by viewModel.history.collectAsState()
    val historyRead by viewModel.historyRead.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val error by viewModel.error.collectAsState()
    val notice by viewModel.notice.collectAsState()

    val viewer = ViewerAuthority(isHolder = holders.isNotEmpty())

    var sheet by remember { mutableStateOf<AccordSheet?>(null) }
    var newMenu by remember { mutableStateOf(false) }
    val scrollState = rememberTestableScrollState()

    // Each time the page opens. The first load can also run before the edition is known and reads
    // the 0.5.x roster route then; this one reads the 0.6 one.
    LaunchedEffect(nodeEdition) {
        if (nodeEdition == NodeEdition.EDITION_2) viewModel.refresh()
    }

    // The two acts a holder signs. While the outcome of a halt is unknown neither is offered again, and the menu
    // says why. A halt is grave, so styled destructive: one holder's hardware signature takes effect, and a strict
    // majority of the holders then confirms it or resumes it.
    val notNow = heldBackKey.takeIf { haltOutcomeUnknown }
    val newActions: List<NewAttestationAction> = if (!AccordEditionGate.offersDrillAndHalt(nodeEdition)) emptyList() else listOf(
        NewAttestationAction("drill", "mobile.accord_new_drill", offBecauseKey = notNow) {
            sheet = AccordSheet.Drill
        },
        NewAttestationAction("halt", "mobile.accord_new_halt", offBecauseKey = notNow, destructive = true) {
            sheet = AccordSheet.Halt
        },
    )

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.accord_title")) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testableClickable("btn_accord_back") { onBack() },
                    ) {
                        Icon(CIRISIcons.arrowBack, contentDescription = localizedString("mobile.common_back"))
                    }
                },
                actions = {
                    if (newActions.isNotEmpty()) Box {
                        IconButton(
                            onClick = { newMenu = true },
                            modifier = Modifier.testableClickable("btn_accord_new") { newMenu = true },
                        ) {
                            Icon(CIRISIcons.add, contentDescription = localizedString("mobile.accord_new"))
                        }
                        NewAttestationMenu(
                            expanded = newMenu,
                            onDismiss = { newMenu = false },
                            actions = newActions,
                        )
                    }
                },
            )
        },
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .padding(horizontal = 16.dp)
                .verticalScroll(scrollState),
        ) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = localizedString("mobile.accord_subtitle"),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // ── Messages ─────────────────────────────────────────────────────
            AccordEditionGate.noteKey(nodeEdition)?.let { key ->
                Text(
                    text = localizedString(key),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 6.dp).testable("note_accord_edition"),
                )
            }
            notice?.let { msg -> Banner(msg, error = false, tag = "accord_notice") }
            error?.let { msg -> Banner(msg, error = true, tag = "accord_error") }
            // The first load waits for the node like startup does (#149/#151):
            // a waiting line, then an error with Retry — never a lone "connection refused".
            val nodeWait by viewModel.nodeWait.collectAsState()
            StartupWaitBlock(
                state = nodeWait,
                tags = StartupWaitTags("accord_waiting_node", "accord_node_unreachable", "btn_accord_node_retry"),
                drawWaitingLine = true,
                waiting = { s -> localizedString("mobile.accord_waiting_node", mapOf("seconds" to s)) },
                title = { localizedString("mobile.accord_node_unreachable_title") },
                body = { url, s -> localizedString("mobile.accord_node_unreachable_body", mapOf("url" to url, "seconds" to s)) },
                onRetry = { viewModel.retryFirstLoad() },
            )

            // ── ACTIVE-HALT banner (§3.5). NOTE: kept screen-local (top of the
            //    Trust Root), not truly app-global — wiring a sticky banner above the
            //    nav host is a separate refactor. It is the most prominent thing here
            //    when the kill-switch is latched. Read-only; the app never clears it.
            //    One state per read: a halt read that failed is drawn as "could not
            //    read", never as the last answer and never as nothing.
            val haltStanding = if (haltRead == AccordRead.FAILED) HaltStanding.Unknown
            else KillSwitch.read(haltStatus, haltRead == AccordRead.ASKING).standing
            Column(Modifier.fillMaxWidth().testable("state_accord_halt", haltState(haltRead, haltStanding))) {
            when (haltStanding) {
                HaltStanding.Reading -> Text(
                    localizedString("mobile.constitutional_killswitch_loading"),
                    fontSize = 12.sp,
                    modifier = Modifier.testable("txt_accord_halt_loading"),
                )
                HaltStanding.Unknown -> Banner(
                    localizedString("mobile.constitutional_killswitch_unknown"),
                    error = true,
                    tag = "txt_accord_halt_unknown",
                )
                HaltStanding.NotHalted, HaltStanding.Lapsed -> Text(
                    localizedString("mobile.constitutional_halt_not_halted"),
                    fontSize = 12.sp,
                    modifier = Modifier.testable("txt_accord_halt_clear"),
                )
                is HaltStanding.Lone, HaltStanding.Confirmed -> HaltBanner(haltStatus?.halt, haltStanding)
            }
            }

            // ── §1 The accord (family + holder roster) ───────────────────────
            SectionHeader(localizedString("mobile.accord_section_accord"), loading)
            val fam = family
            val familyAbsentKey = if (fam == null) AccordReadDraw.familyAbsentKey(familyRead, nodeEdition) else null
            Column(Modifier.fillMaxWidth().testable("state_accord_family", familyState(fam, familyRead, nodeEdition))) {
            if (familyAbsentKey == "mobile.accord_family_empty") {
                // "No accord here" — its own tag, because on a kill switch it is the
                // opposite fact from "could not read the accord" (`accord_error`).
                Text(
                    localizedString(familyAbsentKey),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testable("txt_accord_family_empty"),
                )
            } else if (familyAbsentKey != null) {
                if (familyRead == AccordRead.NOT_ON_NODE || familyRead == AccordRead.ANSWERED) {
                    SectionNote(familyAbsentKey, Modifier.testable("txt_accord_family_not_on_node"))
                } else {
                    SectionNote(familyAbsentKey, Modifier.testable("txt_accord_family_error"))
                }
            } else if (fam != null) {
                val famAtt = familyAttestation(fam)
                AttestationCard(
                    att = famAtt,
                    viewer = viewer,
                    onOp = { op -> handleOp(op, famAtt) { sheet = it } },
                ) {
                    Text(
                        fam.familyName,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            }
            val rosterNoteKey = AccordReadDraw.sectionNoteKey(rosterRead)
            Column(Modifier.fillMaxWidth().testable("state_accord_holders", rowsState(rosterRead, holders.isEmpty()))) {
            if (rosterNoteKey != null) {
                if (rosterRead == AccordRead.NOT_ON_NODE) {
                    SectionNote(rosterNoteKey, Modifier.testable("txt_accord_holders_not_on_node"))
                } else if (rosterRead == AccordRead.NOT_JUDGED) {
                    SectionNote(rosterNoteKey, Modifier.testable("txt_accord_holders_not_judged"))
                } else {
                    SectionNote(rosterNoteKey, Modifier.testable("txt_accord_holders_error"))
                }
            } else if (rosterRead == AccordRead.ANSWERED && holders.isEmpty()) {
                Text(
                    localizedString(AccordReadDraw.rosterEmptyKey(nodeEdition)),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp).testable("txt_accord_holders_empty"),
                )
            } else {
                holders.forEach { h ->
                    val att = holderAttestation(h)
                    Box(Modifier.fillMaxWidth().testable("row_accord_holder.${h.keyId}", h.keyId)) {
                        AttestationCard(att = att, viewer = viewer, onOp = { op -> handleOp(op, att) { sheet = it } })
                    }
                }
            }
            }

            // ── §1b This node's trust in the root + the family's versions ─────
            //    The accord family IS the default trust root; whether THIS node
            //    trusts it (and the re-root levers) is the detail behind this row.
            AccordTrustRootEntry(onOpen = onOpenTrustRoot)
            val familyHistory by viewModel.familyHistory.collectAsState()
            LaunchedEffect(Unit) { viewModel.loadFamilyHistory() }
            AccordFamilyHistorySection(familyHistory)

            // ── §2 Pending co-signs (invocations: halt / drill / notify) ─────
            SectionHeader(localizedString("mobile.accord_section_pending"), pendingRead == AccordRead.ASKING)
            val pendingNoteKey = AccordReadDraw.sectionNoteKey(pendingRead)
            // What waits for another holder; a 0.7.7 device answers with the acts that wait for nobody too, and the
            // history below draws those.
            val waiting = invocations.filter { AccordReadDraw.waitsForVoices(it, nodeEdition) }
            Column(Modifier.fillMaxWidth().testable("state_accord_pending", rowsState(pendingRead, waiting.isEmpty()))) {
            if (pendingNoteKey != null) {
                if (pendingRead == AccordRead.NOT_ON_NODE) {
                    SectionNote(pendingNoteKey, Modifier.testable("txt_accord_pending_not_on_node"))
                } else {
                    SectionNote(pendingNoteKey, Modifier.testable("txt_accord_pending_error"))
                }
            } else if (pendingRead == AccordRead.ANSWERED && waiting.isEmpty()) {
                Text(
                    localizedString("mobile.accord_pending_empty"),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testable("txt_accord_pending_empty"),
                )
            } else {
                waiting.forEach { inv ->
                    val att = invocationAttestation(inv)
                    Box(Modifier.fillMaxWidth().testable("row_accord_invocation.${inv.invocationId}", att.badge)) {
                    AttestationCard(att = att, viewer = viewer, onOp = { op -> handleOp(op, att) { sheet = it } }) {
                        InvocationBindingNote(inv)
                    }
                    }
                }
            }
            }

            // ── §3 History: every row the device lists ───────────────────────
            SectionHeader(localizedString("mobile.accord_section_history"), historyRead == AccordRead.ASKING)
            AccordHistorySection(history, historyRead, invocations, viewer) { sheet = it }

            Spacer(Modifier.height(24.dp))
        }
    }

    // ── Shared sub-flows ─────────────────────────────────────────────────────
    val keyLabel by viewModel.holderKeyLabel.collectAsState()
    val keyLabelInput = if (nodeEdition == NodeEdition.EDITION_2) {
        AccordKeyLabelInput(keyLabel) { viewModel.setHolderKeyLabel(it) }
    } else {
        null
    }
    CompositionLocalProvider(
        LocalAccordRosterRead provides rosterRead,
        LocalAccordKeyLabel provides keyLabelInput,
        LocalAccordRosterReread provides { viewModel.rereadRoster() },
    ) {
    when (val s = sheet) {
        null -> Unit
        is AccordSheet.Drill -> DrillSheet(viewModel, holders, busy, nodeEdition) { sheet = null }
        is AccordSheet.Halt -> HaltSheet(viewModel, holders, busy) { sheet = null }
        is AccordSheet.Details -> AttestationDetailsDialog(s.att) { sheet = null }
        is AccordSheet.History -> AccordHistoryDialog(viewModel, s.att) { sheet = null }
    }
    }
}

// ── Op routing ───────────────────────────────────────────────────────────────

/** A row of this page is read, and its history looked at. Nothing is signed from its menu, so no other act stands in it. */
private val NOT_ON_A_ROW: Set<AttOp> = AttOp.values().toSet() - AttOp.ViewDetails - AttOp.History

/** What a press on a row, or in its menu, opens. */
private fun handleOp(op: AttOp, att: Attestation, open: (AccordSheet) -> Unit) {
    // History is the row's lifecycle, never its details (CIRISClient desktop
    // test, 2026-10-29: "view history just toggles details").
    open(if (op == AttOp.History) AccordSheet.History(att) else AccordSheet.Details(att))
}

// ── DTO → Attestation mappers ─────────────────────────────────────────────────

@Composable
private fun familyAttestation(fam: AccordFamilyDto): Attestation = Attestation(
    id = fam.familyKeyId,
    kind = AttKind.AccordFamily,
    status = if (fam.entrenched) AttStatus.Entrenched else AttStatus.Active,
    badge = localizedString("mobile.accord_badge_accord"),
    dimension = fam.consensusProtocol,
    hiddenOps = NOT_ON_A_ROW,
)

@Composable
private fun holderAttestation(h: AccordHolderDto): Attestation = Attestation(
    id = h.keyId,
    kind = AttKind.Holder,
    status = AttStatus.Active,
    badge = localizedString("mobile.accord_badge_holder"),
    threshold = 1,
    dimension = localizedString("mobile.accord_holder_attested"),
    hiddenOps = NOT_ON_A_ROW,
)

@Composable
private fun invocationAttestation(inv: AccordInvocationDto): Attestation = Attestation(
    id = inv.invocationId,
    kind = AttKind.Invocation,
    status = if (inv.quorumMet) AttStatus.Active else AttStatus.Pending,
    badge = invocationBadge(inv.invocationKind),
    styleKey = inv.invocationKind,
    signed = inv.validSigners.size,
    threshold = inv.quorumThreshold,
    dimension = "accord:invocation",
    // The mesh gossips these partials to every announced device (src/accord.rs).
    arrivedViaGossip = !inv.quorumMet,
    hiddenOps = NOT_ON_A_ROW,
)

/**
 * A row of the accord's history. A halt, a drill and a notice are one holder's act, so a holder's signature is the whole
 * count and anyone else's is none. A voice for confirming or ending a halt takes its count from [counted], the same row on
 * the invocations read, and says "1 of ?" where that gave none. A halt that isn't in force keeps its badge, never its alarm.
 */
@Composable
private fun historyAttestation(ev: AccordHistoryEventDto, counted: AccordInvocationDto?): Attestation {
    val kind = InvocationKind.fromWire(ev.invocationKind)
    val voice = kind == InvocationKind.LIFECYCLE_ACTIVE || kind == InvocationKind.LIFECYCLE_CONFIRMED
    val met = if (voice) counted?.quorumMet == true else ev.signerHolder
    val at = ev.assertedAt?.let { rosterTimeText(it) }
    return Attestation(
        id = ev.rowId,
        kind = AttKind.Invocation,
        status = when {
            ev.withdrawn == true -> AttStatus.Withdrawn
            met -> AttStatus.Active
            else -> AttStatus.Pending
        },
        badge = invocationBadge(ev.invocationKind),
        styleKey = ev.invocationKind,
        attesterKeyId = ev.signer,
        timestamp = at,
        // When it was signed is what a person looks for in a history; the row's hash is in the details the card opens.
        headline = at,
        signed = counted?.takeIf { voice }?.validSigners?.size ?: if (ev.signerHolder) 1 else 0,
        threshold = if (voice) counted?.quorumThreshold ?: 0 else 1,
        hiddenOps = NOT_ON_A_ROW,
        over = kind == InvocationKind.CONSTITUTIONAL && ev.inForceHere != true,
    )
}

@Composable
private fun invocationBadge(kind: String): String =
    localizedString(invocationBadgeKey(InvocationKind.fromWire(kind)), "kind", kind)

/**
 * The badge key per kind — exhaustive, so a fifth kind is a compile error here
 * rather than a silent `notify` (CC 4.2.1.2 forbids a resumption read as one).
 */
internal fun invocationBadgeKey(kind: InvocationKind): String = when (kind) {
    InvocationKind.CONSTITUTIONAL -> "mobile.accord_kind_constitutional"
    InvocationKind.NOTIFY -> "mobile.accord_kind_notify"
    InvocationKind.DRILL -> "mobile.accord_kind_drill"
    InvocationKind.LIFECYCLE_ACTIVE -> "mobile.accord_kind_reactivated"
    InvocationKind.LIFECYCLE_CONFIRMED -> "mobile.accord_kind_confirmed"
    InvocationKind.UNKNOWN -> "mobile.accord_kind_unknown"
}

// ── Sheets (each wraps an existing VM method) ─────────────────────────────────

/**
 * One half of the quorum as the SERVER rendered it — `?` when the node hasn't said
 * (0 = UNKNOWN). NEVER a guessed number: this tells a person how many holders have to
 * sign, and a wrong guess is worse than an honest "?".
 */
private fun quorumPart(value: Int?): String =
    value?.takeIf { it > 0 }?.toString() ?: "?"

@Composable
private fun DrillSheet(
    viewModel: AccordViewModel,
    holders: List<AccordHolderDto>,
    busy: Boolean,
    nodeEdition: NodeEdition,
    onDismiss: () -> Unit,
) {
    var drillId by remember { mutableStateOf("") }
    // A 0.6 node mints the drill's id; only the earlier mesh asks the holder for one.
    val asksForId = nodeEdition == NodeEdition.EDITION_1
    HardwareScrubSheet(
        title = localizedString("mobile.accord_new_drill"),
        subtitle = localizedString("mobile.accord_drill_desc"),
        holders = holders,
        busy = busy,
        submitLabel = localizedString("mobile.accord_start_drill"),
        submitBusyLabel = localizedString("mobile.accord_start_drill"),
        tagPrefix = "drill",
        rosterNoteTag = "txt_accord_holder_roster_note",
        extraReady = !asksForId || drillId.isNotBlank(),
        extras = {
          if (asksForId) {
            OutlinedTextField(
                value = drillId,
                onValueChange = { drillId = it },
                singleLine = true,
                label = { Text(localizedString("mobile.accord_drill_id_label")) },
                modifier = Modifier.fillMaxWidth().testable("input_accord_drill_id"),
            )
          }
        },
        onSubmit = { holderKeyId, usbPath, pin, modulePath ->
            viewModel.initiateDrill(drillId, holderKeyId, usbPath, pin, modulePath)
            onDismiss()
        },
        onDismiss = onDismiss,
    )
}

@Composable
private fun HaltSheet(
    viewModel: AccordViewModel,
    holders: List<AccordHolderDto>,
    busy: Boolean,
    onDismiss: () -> Unit,
) {
    // RAISE a CONSTITUTIONAL halt. This holder's single signature takes effect; a strict
    // majority of the holders then confirms it or resumes it.
    HardwareScrubSheet(
        title = localizedString("mobile.accord_new_halt"),
        subtitle = localizedString("mobile.accord_halt_raise_desc"),
        holders = holders,
        busy = busy,
        submitLabel = localizedString("mobile.accord_raise_halt"),
        submitBusyLabel = localizedString("mobile.accord_raise_halt"),
        tagPrefix = "halt",
        rosterNoteTag = "txt_accord_holder_roster_note",
        onSubmit = { holderKeyId, usbPath, pin, modulePath ->
            viewModel.initiateHalt(holderKeyId, usbPath, pin, modulePath)
            onDismiss()
        },
        onDismiss = onDismiss,
    )
}

// ── Small shared pieces ───────────────────────────────────────────────────────

@Composable
private fun ColumnScope.SectionHeader(title: String, loading: Boolean) {
    Spacer(Modifier.height(20.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (loading) {
            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
        }
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun ColumnScope.Banner(msg: String, error: Boolean, tag: String) {
    Spacer(Modifier.height(8.dp))
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (error) MaterialTheme.colorScheme.errorContainer
        else MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            msg,
            fontSize = 12.sp,
            color = if (error) MaterialTheme.colorScheme.onErrorContainer
            else MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(10.dp).testable(tag, msg),
        )
    }
}

/** One sentence under a section header, in the muted style, with its own tag. */
@Composable
private fun ColumnScope.SectionNote(key: String, tagged: Modifier) {
    Text(
        localizedString(key),
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp).then(tagged),
    )
}

/**
 * The halt in force. It is drawn from the `halt` object alone (the invocation, when it
 * was received, who signed when the node says) and from its [standing]: lone, with the
 * time it lapses when the node gave one, or confirmed by a strict majority. The disk
 * latch's `record` is not read here: it can name another, older halt.
 */
@Composable
private fun ColumnScope.HaltBanner(halt: JsonObject?, standing: HaltStanding) {
    fun text(member: String): String? =
        (halt?.get(member) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
    val signers = (halt?.get("valid_signers") as? JsonArray)
        ?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.contentOrNull }
        .orEmpty()
    Spacer(Modifier.height(12.dp))
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.error),
        modifier = Modifier.fillMaxWidth().testable("accord_halt_banner"),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    CIRISIcons.shield,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    localizedString("mobile.accord_halt_active_title"),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                localizedString("mobile.accord_halt_active_desc"),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Spacer(Modifier.height(8.dp))
            val stands = when (standing) {
                is HaltStanding.Lone -> standing.lapsesAt?.let {
                    localizedString("mobile.constitutional_halt_lone_lapses", "time", rosterTimeText(it))
                } ?: localizedString("mobile.constitutional_halt_lone")
                else -> localizedString("mobile.constitutional_halt_confirmed")
            }
            Text(
                stands,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.testable("txt_accord_halt_standing", stands),
            )
            text("invocation_id")?.let { id ->
                Spacer(Modifier.height(8.dp))
                Text(
                    localizedString("mobile.accord_halt_invocation").replace("{id}", id),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            text("received_at")?.let { at ->
                Text(
                    localizedString("mobile.accord_halt_latched_at").replace("{when}", rosterTimeText(at)),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            if (signers.isNotEmpty()) {
                Text(
                    localizedString("mobile.accord_halt_signers")
                        .replace("{signers}", signers.joinToString(", ")),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    }
}

/** The one kind-specific slot for an invocation: its binding note, or how far a voice is from its count. */
@Composable
private fun ColumnScope.InvocationBindingNote(inv: AccordInvocationDto) {
    val kind = InvocationKind.fromWire(inv.invocationKind)
    val text = if (!inv.quorumMet && (kind == InvocationKind.LIFECYCLE_ACTIVE || kind == InvocationKind.LIFECYCLE_CONFIRMED)) {
        voicesWaitingText(inv)
    } else {
        localizedString(invocationBindingKey(kind), "kind", inv.invocationKind)
    }
    Text(
        text,
        fontSize = 11.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testable("txt_invocation_binding_${inv.invocationId}", text),
    )
}

/**
 * A voice for confirming or ending a halt that is still short of its count. The kind's own sentence says what the counted
 * statement does ("the halt is ENDED"); until enough holders have signed it has done nothing, and that is what is said.
 */
@Composable
private fun voicesWaitingText(inv: AccordInvocationDto): String = localizedString(
    "mobile.accord_voice_waiting",
    mapOf("signed" to inv.validSigners.size.toString(), "threshold" to quorumPart(inv.quorumThreshold)),
)

/**
 * The binding sentence per kind — exhaustive like [invocationBadgeKey], so a
 * resumption (the halt's opposite) or an unknown kind never inherits notify's
 * sentence by falling through an `else` (CC 4.2.1.2).
 */
internal fun invocationBindingKey(kind: InvocationKind): String = when (kind) {
    InvocationKind.CONSTITUTIONAL -> "mobile.accord_binding_constitutional"
    InvocationKind.DRILL -> "mobile.accord_binding_drill"
    InvocationKind.NOTIFY -> "mobile.accord_binding_notify"
    InvocationKind.LIFECYCLE_ACTIVE -> "mobile.accord_binding_reactivated"
    InvocationKind.LIFECYCLE_CONFIRMED -> "mobile.accord_binding_confirmed"
    InvocationKind.UNKNOWN -> "mobile.accord_binding_unknown"
}

/**
 * The accord's history on a device that lists it (`GET /v1/accord/events`, `accord:history` since 0.7.7), newest first.
 * A device that would not or could not list it says so, and one without the route says that it isn't available yet.
 */
@Composable
private fun ColumnScope.AccordHistorySection(
    rows: List<AccordHistoryEventDto>,
    read: AccordRead,
    /** The invocations read, for the count of a voice that waits for others. */
    counts: List<AccordInvocationDto>,
    viewer: ViewerAuthority,
    open: (AccordSheet) -> Unit,
) = Column(Modifier.fillMaxWidth().testable("state_accord_history", rowsState(read, rows.isEmpty()))) {
    val note = AccordReadDraw.historyNoteKey(read)
    if (note != null) {
        if (read == AccordRead.NOT_ON_NODE) {
            SectionNote(note, Modifier.testable("txt_accord_history_not_here"))
        } else {
            SectionNote(note, Modifier.testable("txt_accord_history_error"))
        }
    } else if (read == AccordRead.ANSWERED && rows.isEmpty()) {
        SectionNote("mobile.accord_history_none_here", Modifier.testable("txt_accord_history_empty"))
    } else {
        rows.forEach { ev ->
            val counted = counts.firstOrNull { it.invocationId == ev.rowId }
            val att = historyAttestation(ev, counted)
            val standing = historyStandingText(ev, counted)
            Box(Modifier.fillMaxWidth().testable("row_accord_history_row.${ev.rowId}", att.badge)) {
                AttestationCard(
                    att = att,
                    viewer = viewer,
                    onOp = { op -> handleOp(op, att, open) },
                    inlineSlot = standing?.let { said ->
                        {
                            Text(
                                said,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testable("txt_accord_history_standing.${ev.rowId}", said),
                            )
                        }
                    },
                )
            }
        }
    }
}

/**
 * Where a row of the history stands, or null where there is nothing to add to its badge. A halt: in force or not, said as
 * this device's own reading and never as a fact about every device (CC 3.3.4). A voice short of its count: that it
 * changes nothing yet.
 */
@Composable
private fun historyStandingText(ev: AccordHistoryEventDto, counted: AccordInvocationDto?): String? =
    when (InvocationKind.fromWire(ev.invocationKind)) {
        InvocationKind.CONSTITUTIONAL -> ev.inForceHere?.let {
            localizedString(if (it) "mobile.accord_history_halt_in_force" else "mobile.accord_history_halt_not_in_force")
        }
        InvocationKind.LIFECYCLE_ACTIVE, InvocationKind.LIFECYCLE_CONFIRMED ->
            counted?.takeIf { !it.quorumMet }?.let { voicesWaitingText(it) }
        InvocationKind.DRILL, InvocationKind.NOTIFY, InvocationKind.UNKNOWN -> null
    }

/** The uniform View-details / History sheet folded into every card's `⋮`. */
@Composable
private fun AttestationDetailsDialog(att: Attestation, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(localizedString("mobile.accord_op_view_details")) },
        text = {
            Column(modifier = Modifier.testable("accord_details_${att.id}")) {
                DetailRow(localizedString("mobile.accord_detail_id"), att.id)
                DetailRow(localizedString("mobile.accord_detail_kind"), att.badge)
                DetailRow(localizedString("mobile.accord_detail_status"), localizedString(statusWordKey(att.status)))
                att.dimension?.let { DetailRow(localizedString("mobile.accord_detail_dimension"), it) }
                att.attesterKeyId?.let { DetailRow(localizedString("mobile.accord_detail_attester"), it) }
                att.timestamp?.let { DetailRow(localizedString("mobile.accord_detail_when"), it) }
                if (att.threshold != null) {
                    DetailRow(
                        localizedString("mobile.accord_detail_quorum"),
                        "${att.signed ?: 0} / ${quorumPart(att.threshold)}",
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testableClickable("btn_details_close_${att.id}") { onDismiss() },
            ) { Text(localizedString("mobile.accord_scrub_cancel")) }
        },
    )
}

private fun statusWordKey(status: AttStatus): String = when (status) {
    AttStatus.Active -> "mobile.manage_nodes_active"
    AttStatus.Pending -> "mobile.interact_outcome_pending"
    AttStatus.Entrenched -> "mobile.accord_badge_entrenched"
    AttStatus.Withdrawn -> "mobile.accord_badge_withdrawn"
    AttStatus.Superseded -> "mobile.accord_badge_superseded"
    AttStatus.Recanted -> "mobile.accord_badge_recanted"
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(96.dp),
        )
        Text(
            value,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * One Accord row's lifecycle. The accord family has a real version chain
 * (`GET /v1/accord/family/history`); any other row shows what it records about
 * itself, marked incomplete.
 */
@Composable
private fun AccordHistoryDialog(viewModel: AccordViewModel, att: Attestation, onDismiss: () -> Unit) {
    val title = localizedString("mobile.accord_op_history")
    when (att.kind) {
        AttKind.AccordFamily -> {
            LaunchedEffect(Unit) { viewModel.loadFamilyHistory() }
            val fam by viewModel.familyHistory.collectAsState()
            val history = when (val f = fam) {
                FamilyHistoryState.Loading -> AttHistory.Loading
                is FamilyHistoryState.Failed -> AttHistory.Failed(
                    when (val x = f.failure) {
                        is ai.ciris.mobile.shared.models.federation.TrustRootFailure.Refused -> x.reasonId ?: x.detail ?: "refused"
                        is ai.ciris.mobile.shared.models.federation.TrustRootFailure.LoopbackOnly -> x.reasonId ?: "loopback only"
                        ai.ciris.mobile.shared.models.federation.TrustRootFailure.NotOnThisNode -> "not on this node"
                        is ai.ciris.mobile.shared.models.federation.TrustRootFailure.Failed -> x.detail ?: "failed"
                    },
                )
                is FamilyHistoryState.Loaded -> AttHistory.Loaded(
                    f.versions.sortedBy { it.version }.map { v ->
                        HistoryEntry(
                            attestationId = "",
                            step = HistoryStep.Version,
                            version = v.version,
                            at = v.foundedAt,
                            note = listOfNotNull(
                                v.consensusProtocol,
                                localizedString("mobile.att_history_members", mapOf("n" to v.members.size.toString())),
                                v.supersededAt?.let { localizedString("mobile.att_history_superseded_at", mapOf("at" to it)) },
                            ).joinToString(" · "),
                        )
                    },
                    complete = true,
                )
            }
            AttestationHistoryDialog(title, history, onDismiss)
        }
        else -> AttestationHistoryDialog(title, rowOnlyHistory(att), onDismiss)
    }
}
