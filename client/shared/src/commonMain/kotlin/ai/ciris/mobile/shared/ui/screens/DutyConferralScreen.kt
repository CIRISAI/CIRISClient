package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.CatalogueSource
import ai.ciris.mobile.shared.models.LadderRung
import ai.ciris.mobile.shared.platform.DirectoryPickerDialog
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.components.HolderSignInputs
import ai.ciris.mobile.shared.ui.screens.YubiKeyStatusBanner
import ai.ciris.mobile.shared.viewmodels.DutyConferralViewModel
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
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
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.ui.primitives.saysTicked
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar

/**
 * **Delegate moderation duty** — confer `slash` / `moderate` / `review` on another
 * self, and say in ONE control how far they may pass it on.
 *
 * The two axes of sub-delegation ("may they delegate at all?" and "how many further
 * hops?") are a single dropdown on purpose: they are one decision, and splitting
 * them into a switch plus a number is how a conferral ends up saying "may not
 * delegate, depth 3". Every option is on the menu — nothing is hidden behind an
 * "advanced" toggle, because the operator is choosing how far their own authority
 * travels.
 *
 * The conferral is a co-scrub: [DutyConferralViewModel.propose] mints scrub #1 and
 * the resulting opaque partial needs `quorum_needed` distinct holder scrubs before
 * it takes effect. The app holds NO keys — the LOCAL node opens the holder's
 * YubiKey + USB ML-DSA and signs.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DutyConferralScreen(
    viewModel: DutyConferralViewModel,
    onBack: () -> Unit,
) {
    val subjectKeyId by viewModel.subjectKeyId.collectAsState()
    val duties by viewModel.duties.collectAsState()
    val subDelegation by viewModel.subDelegation.collectAsState()
    val subDelegationDepth by viewModel.subDelegationDepth.collectAsState()
    val holderKeyId by viewModel.holderKeyId.collectAsState()
    val usbPath by viewModel.usbPath.collectAsState()
    val userPin by viewModel.userPin.collectAsState()
    val holders by viewModel.holders.collectAsState()
    val yubiKeyStatus by viewModel.yubiKeyStatus.collectAsState()
    val partial by viewModel.partial.collectAsState()
    val scrubCount by viewModel.scrubCount.collectAsState()
    val quorumNeeded by viewModel.quorumNeeded.collectAsState()
    val adopted by viewModel.adopted.collectAsState()
    val conferred by viewModel.conferred.collectAsState()
    val inProgress by viewModel.inProgress.collectAsState()
    val error by viewModel.error.collectAsState()

    // The conferring authority, read live from the node (never a client constant).
    val sourceFamilyKeyId by viewModel.sourceFamilyKeyId.collectAsState()
    val sourceFamilyName by viewModel.sourceFamilyName.collectAsState()
    val sourceConsensus by viewModel.sourceConsensus.collectAsState()
    val sourceEntrenched by viewModel.sourceEntrenched.collectAsState()
    val sourceSeats by viewModel.sourceSeats.collectAsState()
    val sourceError by viewModel.sourceError.collectAsState()
    val sourceAbsent by viewModel.sourceAbsent.collectAsState()

    // What the node offers: the duty set and the ladder (CIRISClient#108 / #109).
    val dutyMenu by viewModel.dutyMenu.collectAsState()
    val dutySource by viewModel.dutySource.collectAsState()
    val rungs by viewModel.rungs.collectAsState()

    LaunchedEffect(viewModel.edition()) { viewModel.load() }

    var showUsbPicker by remember { mutableStateOf(false) }
    var depthExpanded by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("duty.title")) },
                flowNavigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testableClickable("btn_duty_back") { onBack() },
                    ) {
                        Icon(CIRISIcons.arrowBack, contentDescription = "Back")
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
                .testableVerticalScroll(),
        ) {
            Spacer(Modifier.height(8.dp))
            if (viewModel.pendingOnNode.collectAsState().value) {
                Text(
                    localizedString("duty.pending_on_this_node"),
                    fontSize = 14.sp,
                    modifier = Modifier.testable("txt_duty_pending_on_this_node"),
                )
            }
            Text(
                localizedString("duty.subtitle"),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // ── The error, first and loud ─────────────────────────────────────
            error?.let { msg ->
                Spacer(Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            CIRISIcons.warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        val said = if (msg == DutyConferralViewModel.ERROR_EDITION_UNREAD) localizedString(msg) else msg
                        Text(
                            said,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f).testable("duty_error", said),
                        )
                    }
                }
            }

            // Token readiness FIRST — the ceremony cannot start without it, and
            // finding out from a failed signature wastes both holders' time.
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().testable("duty_yubikey_banner")) {
                Box(Modifier.fillMaxWidth().testable("state_duty_token", yubiKeyProbeState(yubiKeyStatus))) {
                    YubiKeyStatusBanner(yubiKeyStatus) { viewModel.refreshYubiKeyStatus() }
                }
            }

            // ── WHO IS CONFERRING — the source of the authority ────────────────
            //
            // First on the card, before anything the operator fills in, because it
            // is the one fact they cannot change and the one that makes the rest
            // mean anything. Two holders are about to sign a constitutional act;
            // the card must say on whose behalf.
            Spacer(Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth().testable("duty_source_card"),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testable("state_duty_source", sourceState(sourceError, sourceAbsent, sourceFamilyKeyId))
                        .padding(16.dp),
                ) {
                    SectionHeader(CIRISIcons.shield, localizedString("duty.section_source"))
                    when {
                        // Could not ASK is not the same as "no accord" — say which.
                        sourceError != null -> Text(
                            localizedString("duty.source_unreadable", "error", sourceError ?: ""),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testable("duty_source_error"),
                        )
                        // The node answered: there is no accord family. EMPTY, not
                        // error — nothing is broken, so it is not drawn as broken.
                        sourceAbsent -> Text(
                            localizedString("duty.source_absent"),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testable("duty_source_absent"),
                        )
                        sourceFamilyKeyId == null -> Text(
                            localizedString("duty.source_loading"),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testable("duty_source_loading"),
                        )
                        else -> {
                            Text(
                                sourceFamilyName ?: sourceFamilyKeyId.orEmpty(),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.testable("duty_source_name"),
                            )
                            Text(
                                sourceFamilyKeyId.orEmpty(),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testable("duty_source_key_id"),
                            )
                            Spacer(Modifier.height(6.dp))
                            // The accord's own quorum string, verbatim.
                            Text(
                                localizedString(
                                    if (sourceEntrenched) "duty.source_quorum_entrenched"
                                    else "duty.source_quorum",
                                    "quorum",
                                    sourceConsensus.orEmpty(),
                                ),
                                fontSize = 13.sp,
                                modifier = Modifier.testable("duty_source_quorum"),
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                localizedString(
                                    "duty.source_seats",
                                    mapOf(
                                        "count" to sourceSeats.size.toString(),
                                        "seats" to sourceSeats.joinToString(", "),
                                    ),
                                ),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testable("duty_source_seats"),
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                localizedString("duty.source_explainer"),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // ── The conferral ─────────────────────────────────────────────────
            Spacer(Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth().testable("duty_conferral_card"),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    SectionHeader(CIRISIcons.shield, localizedString("duty.section_conferral"))

                    rememberTextInputDriver("input_duty_subject", subjectKeyId, enabled = !inProgress) {
                        viewModel.setSubjectKeyId(it)
                    }
                    OutlinedTextField(
                        value = subjectKeyId,
                        onValueChange = { viewModel.setSubjectKeyId(it) },
                        singleLine = true,
                        enabled = !inProgress,
                        label = { Text(localizedString("duty.subject_label")) },
                        placeholder = { Text(localizedString("duty.subject_placeholder")) },
                        modifier = Modifier.fillMaxWidth().testable("input_duty_subject", subjectKeyId),
                    )

                    // ── DUTIES — a SET, not a choice ──────────────────────────
                    //
                    // persist admits `scope` as an array with set-containment, so
                    // one grant carries as many duties as the accord means to give.
                    // A single-select dropdown here forced one ceremony per duty —
                    // two humans and two YubiKey touches to say something the wire
                    // could always have carried in one row.
                    Spacer(Modifier.height(12.dp))
                    Text(
                        localizedString("duty.verbs_label"),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        localizedString("duty.verbs_help"),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    // The members are the node's (`delegation_scope.moderation`);
                    // a compiled list stands in only when it could not say, and
                    // then the card says so.
                    DutySourceLine(dutySource)
                    dutyMenu.forEach { verb ->
                        val conferrable = viewModel.isConferrable(verb)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .saysTicked(verb in duties)
                                .testableClickable("chk_duty_$verb", enabled = !inProgress && conferrable) {
                                    viewModel.toggleDuty(verb)
                                },
                        ) {
                            Checkbox(
                                checked = verb in duties,
                                onCheckedChange = null, // The row is the button.
                                enabled = !inProgress && conferrable,
                                modifier = Modifier.minimumInteractiveComponentSize().testableWithHandler("chk_duty_box_$verb", enabled = !inProgress && conferrable) {
                                    viewModel.toggleDuty(verb)
                                },
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(dutyLabel(verb), fontSize = 12.sp)
                                if (!conferrable) {
                                    Text(
                                        localizedString("duty.not_conferrable_by_accord"),
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.testable("duty_not_conferrable_$verb"),
                                    )
                                }
                            }
                        }
                    }
                    if (duties.isEmpty()) {
                        Text(
                            localizedString("duty.verbs_none"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testable("duty_verbs_none"),
                        )
                    }

                    // ── What the selection actually unlocks ───────────────────
                    //
                    // The scope names do not say what they DO. This maps the
                    // selection onto the enforcement ladder's own rungs, so the
                    // operator signs knowing which doors open — the difference
                    // between "grant slash" and "grant the authority to de-admit".
                    val tiers = LadderRung.tiersUnlockedBy(rungs, duties)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        localizedString("duty.ladder_label"),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    if (tiers.isEmpty()) {
                        Text(
                            localizedString("duty.ladder_none"),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testable("duty_ladder_none"),
                        )
                    } else {
                        tiers.forEach { tier ->
                            Text(
                                "• " + tierLine(tier, rungs),
                                fontSize = 12.sp,
                                modifier = Modifier.testable("duty_ladder_t$tier"),
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            localizedString("duty.ladder_note"),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    // ── Delegation depth (both axes, one control) ─────────────
                    Spacer(Modifier.height(12.dp))
                    val selected = DEPTH_OPTIONS.firstOrNull {
                        it.subDelegation == subDelegation && it.depth == subDelegationDepth
                    } ?: DEPTH_OPTIONS.first()
                    ExposedDropdownMenuBox(
                        expanded = depthExpanded,
                        onExpandedChange = { depthExpanded = it },
                    ) {
                        OutlinedTextField(
                            value = localizedString(selected.labelKey),
                            onValueChange = {},
                            readOnly = true,
                            enabled = !inProgress,
                            label = { Text(localizedString("duty.depth_label")) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = depthExpanded) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor()
                                .testableClickable("input_duty_depth", enabled = !inProgress) { depthExpanded = !depthExpanded },
                        )
                        ExposedDropdownMenu(
                            expanded = depthExpanded,
                            onDismissRequest = { depthExpanded = false },
                        ) {
                            DEPTH_OPTIONS.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(localizedString(option.labelKey)) },
                                    onClick = {
                                        viewModel.setDelegationDepth(option.subDelegation, option.depth)
                                        depthExpanded = false
                                    },
                                    modifier = Modifier.testableClickable(option.testTag) {
                                        viewModel.setDelegationDepth(option.subDelegation, option.depth)
                                        depthExpanded = false
                                    },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        localizedString("duty.depth_help"),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // ── The signing holder ────────────────────────────────────────────
            Spacer(Modifier.height(16.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth().testable("duty_holder_card"),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    SectionHeader(CIRISIcons.keySecure, localizedString("duty.section_holder"))
                    Text(
                        localizedString("duty.holder_desc"),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    // The SHARED holder inputs every accord ceremony uses:
                    // holder picked from the node's own registry, USB browsed, PIN
                    // masked with a reveal toggle.
                    //
                    // This card hand-rolled a free-text `key_id` box and a bare USB
                    // field, and had NO PIN AT ALL — so every propose reached the
                    // node with `pkcs11: null` and failed at the token
                    // (`accord.duty.holder_custody`). It could not have worked for
                    // anyone. Re-using the component is also what keeps the holder
                    // list honest: it is the node's registry, the same source the
                    // quorum is counted from, not a string the operator remembered.
                    HolderSignInputs(
                        holders = holders,
                        holderKeyId = holderKeyId,
                        onHolder = { viewModel.setHolderKeyId(it) },
                        usbPath = usbPath,
                        onUsb = { viewModel.setUsbPath(it) },
                        pin = userPin,
                        onPin = { viewModel.setUserPin(it) },
                        tagPrefix = "duty",
                        // The one sentence the picker has here: this screen doesn't hand it the roster's read.
                        rosterNoteTag = "txt_duty_holder_none",
                    )
                }
            }

            // ── Propose / cosign ──────────────────────────────────────────────
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { viewModel.propose() },
                    enabled = !inProgress,
                    modifier = Modifier.testableClickable("btn_duty_propose", enabled = !inProgress) { viewModel.propose() },
                ) {
                    Text(localizedString("duty.propose_button"))
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = { viewModel.cosign() },
                    enabled = !inProgress && partial != null,
                    modifier = Modifier.testableClickable("btn_duty_cosign", enabled = !inProgress && partial != null) { viewModel.cosign() },
                ) {
                    Text(localizedString("duty.cosign_button"))
                }
                if (inProgress) {
                    Spacer(Modifier.width(8.dp))
                    CircularProgressIndicator(modifier = Modifier.size(14.dp).testable("txt_duty_progress"), strokeWidth = 2.dp)
                }
            }

            // ── Co-scrub progress ─────────────────────────────────────────────
            Spacer(Modifier.height(16.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (adopted) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                modifier = Modifier.fillMaxWidth().testable("duty_status_card"),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    SectionHeader(CIRISIcons.identityDiamond, localizedString("duty.section_status"))
                    if (partial == null && scrubCount == 0) {
                        Text(
                            localizedString("duty.not_started"),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testable("duty_not_started"),
                        )
                    } else {
                        Text(
                            localizedString(
                                "duty.signatures",
                                mapOf("have" to scrubCount.toString(), "need" to quorumNeeded.toString()),
                            ),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.testable("duty_scrub_count"),
                        )
                        Spacer(Modifier.height(6.dp))
                        if (adopted) {
                            Text(
                                localizedString("duty.adopted"),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.testable("duty_adopted"),
                            )
                            // The node's own one-line read-back of the grant — what
                            // was signed, not what the form implied.
                            conferred?.let { line ->
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    line,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.testable("duty_conferred"),
                                )
                            }
                        } else {
                            Text(
                                localizedString("duty.pending_hint"),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testable("duty_pending"),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Who is conferring, as `state_duty_source` says it: the branches the source card draws by. */
private fun sourceState(error: String?, absent: Boolean, familyKeyId: String?): String = when {
    error != null -> "error"
    absent -> "empty"
    familyKeyId == null -> "loading"
    else -> "populated"
}

/**
 * A duty's sentence: this app's own where it ships one, and the wire token in
 * a generic sentence where it does not. A member the node serves and this app
 * has never heard of is still offered, never dropped (CIRISClient#108).
 */
@Composable
private fun dutyLabel(verb: String): String {
    val key = "duty.verb_$verb"
    val resolved = localizedString(key)
    return if (resolved != key) resolved else localizedString("duty.verb_unknown", "duty", verb)
}

/**
 * One tier of the "what this unlocks" read-out. The tier's bundle sentence
 * where there is one; otherwise the node's own op tokens for that tier.
 */
@Composable
private fun tierLine(tier: Int, rungs: List<LadderRung>): String {
    val key = "duty.ladder_t$tier"
    val resolved = localizedString(key)
    if (resolved != key) return resolved
    val ops = rungs.filter { it.tier == tier }.joinToString(" / ") { it.op }
    return localizedString("duty.ladder_tier_generic", mapOf("tier" to tier.toString(), "ops" to ops))
}

/** Where the duty menu came from, said only when it is NOT the node's own set. */
@Composable
private fun DutySourceLine(source: CatalogueSource) {
    val text = when (source) {
        is CatalogueSource.NotOnThisNode -> localizedString("duty.vocabulary_not_on_this_node")
        is CatalogueSource.Unreadable -> localizedString("duty.vocabulary_unreadable", "detail", source.detail ?: "")
        CatalogueSource.Node, CatalogueSource.NotLoaded -> return
    }
    Text(
        text,
        fontSize = 11.sp,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(vertical = 4.dp).testable("duty_vocabulary_fallback"),
    )
}

/**
 * One delegation-depth choice — the (sub_delegation, depth) PAIR the node wants,
 * never two independently-settable controls. `depth = null` with sub-delegation on
 * means "bounded only by the global rail (5)".
 */
private data class DepthOption(
    val labelKey: String,
    val subDelegation: Boolean,
    val depth: Int?,
    val testTag: String,
)

/** Every option, always on the menu — nothing hidden behind "advanced". */
private val DEPTH_OPTIONS = listOf(
    DepthOption("duty.depth_leaf", false, null, "menu_duty_depth_leaf"),
    DepthOption("duty.depth_1", true, 1, "menu_duty_depth_1"),
    DepthOption("duty.depth_2", true, 2, "menu_duty_depth_2"),
    DepthOption("duty.depth_3", true, 3, "menu_duty_depth_3"),
    DepthOption("duty.depth_4", true, 4, "menu_duty_depth_4"),
    DepthOption("duty.depth_5", true, 5, "menu_duty_depth_5"),
    DepthOption("duty.depth_unbounded", true, null, "menu_duty_depth_unbounded"),
)
