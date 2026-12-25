package ai.ciris.mobile.shared.ui.screens

import androidx.compose.material3.TextButton
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow
import ai.ciris.mobile.shared.viewmodels.BootstrapPhase
import ai.ciris.mobile.shared.viewmodels.NodeSwitcherViewModel
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.first
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.ui.primitives.saysChosen
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar

/**
 * Claim-Ownership screen — the last UI piece of the founder flow.
 *
 * The founder reaches a node and becomes its SYSTEM_ADMIN by entering the
 * node's **NodeCode** (`CIRIS-V1-…`, pasted or scanned) and the one-time
 * **claim PIN** from the node's `claim_pin` file (CIRISClient#184). This screen is a
 * pure Compose consumer of the already-built [NodeSwitcherViewModel]: it does
 * NOT reinvent any of the connect/pin/claim logic. On submit it runs
 *
 *   connectByNodeCode(code)  →  (on PINNED)  →  claimAdmin(profile, pin, …)
 *
 * driving the existing `NodeBootstrapState` / `BootstrapPhase` machine. Step
 * progress (DECODING → PINNING → PINNED) and the claim result
 * (claimedRole == SYSTEM_ADMIN) are surfaced straight off the VM state.
 *
 * @param onClaimedAnother re-enters this screen fresh to claim a second node
 *        (founder flow claims node A then node B before consent objects).
 * @param onProceedToConsent navigates to the consent-objects card surface
 *        (the main Interact page) once at least one node is claimed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClaimNodeScreen(
    viewModel: NodeSwitcherViewModel,
    onBack: () -> Unit,
    onClaimedAnother: () -> Unit = {},
    onProceedToConsent: () -> Unit = {},
    /** Opens an address in the system browser (the refusal's documentation link). */
    openBrowser: (String) -> Unit = { ai.ciris.mobile.shared.platform.openUrlInBrowser(it) },
) {
    val bootstrap by viewModel.bootstrap.collectAsState()
    // The person's own age band, read on entry BEFORE anything is typed or sent (CIRISClient#357). A minor band
    // on record draws the refusal in place of the form; until the read has answered, the form is not drawn.
    val claimAge by viewModel.claimAge.collectAsState()
    val cohortScopes by viewModel.cohortScopes.collectAsState()

    var codeInput by remember { mutableStateOf("") }
    var pinInput by remember { mutableStateOf("") }
    var displayNameInput by remember { mutableStateOf("") }
    // CIRISServer v0.4.3: who this node is being added to (self/family/community).
    // Default to "self" but make the founder pick before claiming.
    var cohortScope by remember { mutableStateOf("self") }

    // ASK THE PRECONDITION FIRST. The claim is signed by this device's OWN node
    // (the app does no crypto), so without it running there is nothing to type a
    // NodeCode and a one-time PIN into. Checking on entry means the operator
    // learns that before making a trip to the target node for its PIN file, rather than
    // after -- see docs/FSD-remote-first-run-claim.md A2.
    val signerReady by viewModel.localSignerReady.collectAsState()
    androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.enterClaim() }

    // While the connect-or-claim pipeline is running we disable the button.
    val inFlight = bootstrap.inProgress || bootstrap.claimInProgress
    val pinned = bootstrap.pinnedProfile
    val claimed = bootstrap.isAdminClaimed

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.claim_node_title")) },
                navigationIcon = {
                    if (!LocalIsCompactWindow.current) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testableWithHandler("btn_claim_node_back") { onBack() },
                        ) {
                            Icon(
                                imageVector = CIRISIcons.arrowBack,
                                contentDescription = localizedString("mobile.claim_node_back"),
                            )
                        }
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
        ) {
            Text(
                text = localizedString("mobile.claim_node_heading"),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = localizedString("mobile.claim_node_desc"),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (claimAge == ai.ciris.mobile.shared.viewmodels.ClaimAgeGate.ADULT_REQUIRED) {
                Spacer(Modifier.height(16.dp))
                MinorClaimRefusal(openBrowser)
                return@Column
            }

            if (signerReady == false) {
                Spacer(Modifier.height(16.dp))
                Card(
                    modifier = Modifier.fillMaxWidth().testable("card_claim_no_signer"),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                    ),
                ) {
                    Text(
                        text = localizedString("mobile.claim_node_no_signer"),
                        modifier = Modifier.padding(14.dp),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }

            if (claimAge == ai.ciris.mobile.shared.viewmodels.ClaimAgeGate.UNREAD) return@Column

            Spacer(Modifier.height(20.dp))

            // ── NodeCode field (paste / QR forms; dashed CIRIS-V1-… accepted) ──
            // Each field drives through the same setter a keystroke uses, and
            // refuses /input while a claim is in flight, as the keyboard does.
            rememberTextInputDriver("input_claim_node_code", codeInput, enabled = !inFlight) { codeInput = it }
            OutlinedTextField(
                value = codeInput,
                onValueChange = { codeInput = it },
                label = { Text(localizedString("mobile.claim_node_code_label")) },
                placeholder = { Text("CIRIS-V1-...") },
                singleLine = false,
                enabled = !inFlight,
                modifier = Modifier
                    .fillMaxWidth()
                    .testable("input_claim_node_code", codeInput),
            )

            Spacer(Modifier.height(12.dp))

            // ── Claim PIN field (one-time PIN from the node's claim_pin file) ─────────
            rememberTextInputDriver("input_claim_node_pin", pinInput, enabled = !inFlight, sensitive = true) { pinInput = it }
            OutlinedTextField(
                value = pinInput,
                onValueChange = { pinInput = it },
                label = { Text(localizedString("mobile.claim_node_pin_label")) },
                placeholder = { Text("XXXX-XXXX") },
                singleLine = true,
                enabled = !inFlight,
                modifier = Modifier
                    .fillMaxWidth()
                    .testable("input_claim_node_pin"),
            )

            Spacer(Modifier.height(12.dp))

            // ── Display name bound to the founder's federation identity ────────
            rememberTextInputDriver("input_claim_node_displayname", displayNameInput, enabled = !inFlight) { displayNameInput = it }
            OutlinedTextField(
                value = displayNameInput,
                onValueChange = { displayNameInput = it },
                label = { Text(localizedString("mobile.claim_node_displayname_label")) },
                placeholder = { Text(localizedString("mobile.claim_node_displayname_hint")) },
                singleLine = true,
                enabled = !inFlight,
                modifier = Modifier
                    .fillMaxWidth()
                    .testable("input_claim_node_displayname", displayNameInput),
            )

            Spacer(Modifier.height(16.dp))

            // ── Cohort-scope picker (CIRISServer v0.4.3) ──────────────────────
            // "Part of adding a node is specifying whether you are adding it to
            // yourself, your family, or a community." Required by the node or the
            // claim 400s. The selection rides inside the signed body.
            CohortScopeSelector(
                scopes = cohortScopes,
                selected = cohortScope,
                onSelect = { cohortScope = it },
                enabled = !inFlight && !claimed,
            )

            Spacer(Modifier.height(20.dp))

            // ── Claim button: connectByNodeCode → (PINNED) → claimAdmin ───────
            // One predicate for the button and /click. Off until this device's own node has said that it can sign.
            val filledIn = codeInput.isNotBlank() && pinInput.isNotBlank()
            val canSubmit = !inFlight && signerReady == true && filledIn && !claimed
            var presses by remember { mutableStateOf(0) }
            val submit: () -> Unit = {
                viewModel.clearBootstrap()
                // Step 1: decode → connect → identity-pin. The press is counted
                // once that is under way: below it waits for the PINNED profile
                // and chains the claim then.
                viewModel.connectByNodeCode(codeInput.trim())
                presses++
            }
            Button(
                onClick = submit,
                enabled = canSubmit,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testableClickable("btn_claim_node_submit", enabled = canSubmit) { submit() },
            ) {
                if (inFlight) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Color.White,
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    text = when {
                        bootstrap.claimInProgress -> localizedString("mobile.claim_node_claiming")
                        bootstrap.inProgress -> localizedString("mobile.claim_node_connecting")
                        else -> localizedString("mobile.claim_node_button")
                    },
                )
            }

            // Why Claim is off, where nothing else on the page says it: the card above speaks for a node that isn't
            // running, the button for a claim that is out.
            ai.ciris.mobile.shared.ui.primitives.OffReason("btn_claim_node_submit", off = signerReady == null)
            if (signerReady == true && !filledIn && !inFlight && !claimed) {
                val needs = localizedString("mobile.claim_node_needs_code_and_pin")
                Spacer(Modifier.height(4.dp))
                Text(
                    text = needs,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testable("btn_claim_node_submit__reason", needs),
                )
            }

            // Once the node is identity-pinned, chain the admin claim: once for
            // each press, so it survives recomposition and never double-fires.
            // Not on a change of the phase or the node: a second press at the
            // same node can leave both as they were by the next frame. A node
            // that another page or the last visit left pinned was not pressed
            // here.
            androidx.compose.runtime.LaunchedEffect(presses) {
                if (presses == 0) return@LaunchedEffect
                val now = viewModel.bootstrap.first { !it.inProgress }
                val target = now.pinnedProfile
                if (target != null &&
                    now.phase == BootstrapPhase.PINNED &&
                    !now.isAdminClaimed &&
                    !now.claimInProgress &&
                    now.claimNoAnswer == null &&
                    now.claimError == null
                ) {
                    viewModel.claimAdmin(
                        profile = target,
                        claimPin = pinInput.trim(),
                        cohortScope = cohortScope,
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            // ── Step progress: DECODING → connecting → PINNING → PINNED ───────
            StepProgress(bootstrap.phase, pinned != null, claimed)

            // ── Result / error surfaces ───────────────────────────────────────
            bootstrap.error?.let { err ->
                Spacer(Modifier.height(16.dp))
                ResultCard(
                    title = localizedString("mobile.claim_node_connect_failed"),
                    body = err,
                    success = false,
                )
            }

            if (claimed) {
                Spacer(Modifier.height(16.dp))
                val role = bootstrap.claimedRole.orEmpty()
                val nodeName = pinned?.name ?: pinned?.baseUrl ?: "node"
                ResultCard(
                    title = if (role.equals("SYSTEM_ADMIN", ignoreCase = true)) {
                        localizedString("mobile.claim_node_success_title")
                    } else {
                        localizedString("mobile.claim_node_claimed_title")
                    },
                    body = localizedString("mobile.claim_node_success_body")
                        .replace("{node}", nodeName)
                        .replace("{role}", role),
                    success = true,
                )
                val anchor = bootstrap.claimAnchor
                if (bootstrap.claimAnchorTemplate != null && anchor.kind != ai.ciris.mobile.shared.viewmodels.StepOutcomeKind.DONE) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = localizedString("mobile.setup_step_anchor_approving").replace("{template}", bootstrap.claimAnchorTemplate!!),
                        modifier = Modifier.testable("txt_claim_anchor_approving", text = "approving"),
                    )
                }
                ai.ciris.mobile.shared.ui.components.AnchorDigestReveal(bootstrap.claimAnchorDigest, "txt_claim_anchor_digest_full")
                if (anchor.kind != ai.ciris.mobile.shared.viewmodels.StepOutcomeKind.NONE) {
                    val anchorKind = when {
                        anchor.kind == ai.ciris.mobile.shared.viewmodels.StepOutcomeKind.DONE -> "done"
                        anchor.kind == ai.ciris.mobile.shared.viewmodels.StepOutcomeKind.REFUSED -> "refused"
                        anchor.reasonId == ai.ciris.mobile.shared.viewmodels.ANCHOR_STILL_PENDING -> "still_pending"
                        else -> "failed"
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = (if (anchorKind == "done") {
                            bootstrap.claimAnchorTemplate?.let { localizedString("mobile.setup_step_anchor_done").replace("{template}", it) }
                                ?: localizedString("mobile.setup_step_anchor_done_plain")
                        } else {
                            localizedString("mobile.setup_step_anchor_$anchorKind")
                        }) + (anchor.reasonId?.takeIf { anchorKind != "done" && anchorKind != "still_pending" }?.let { id ->
                            " " + ((ai.ciris.mobile.shared.approvals.ClaimAnchor.reasonKey(id) ?: id).let { k -> localizedString(k) }.takeIf { w -> w != id && w.isNotBlank() && !w.startsWith("mobile.anchor_reason_") } ?: id)
                        } ?: ""),
                        modifier = Modifier.testable("txt_claim_anchor", text = anchorKind),
                    )
                }

                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val claimAnother = {
                        // Claim a second node (A then B). Reset the form +
                        // bootstrap so this screen is fresh for node B.
                        codeInput = ""
                        pinInput = ""
                        viewModel.clearBootstrap()
                        onClaimedAnother()
                    }
                    val toConsent = {
                        viewModel.clearBootstrap()
                        onProceedToConsent()
                    }
                    OutlinedButton(
                        onClick = claimAnother,
                        modifier = Modifier
                            .weight(1f)
                            .testableClickable("btn_claim_node_another") { claimAnother() },
                    ) {
                        Text(localizedString("mobile.claim_node_claim_another"))
                    }
                    Button(
                        onClick = toConsent,
                        modifier = Modifier
                            .weight(1f)
                            .testableClickable("btn_claim_node_to_consent") { toConsent() },
                    ) {
                        Text(localizedString("mobile.claim_node_to_consent"))
                    }
                }
            } else if (bootstrap.claimNoAnswer != null) {
                // No answer is not a no: what this device's own list says about it now (CIRISClient#680), after why there was
                // none where this device said so. A device that is on the list needs no other try.
                val found = bootstrap.claimNoAnswer!!
                val yours = found == ai.ciris.mobile.shared.viewmodels.ClaimAfterNoAnswer.YOURS
                Spacer(Modifier.height(16.dp))
                ResultCard(
                    title = localizedString("mobile.child_safety_no_answer_title"),
                    body = listOfNotNull(bootstrap.claimFailure?.messageKey?.takeIf { !yours }, found.messageKey)
                        .map { localizedString(it) }.joinToString(" "),
                    success = yours,
                    bodyTag = "txt_claim_node_claim_error",
                )
            } else if (bootstrap.claimError != null) {
                Spacer(Modifier.height(16.dp))
                ResultCard(
                    title = localizedString("mobile.claim_node_claim_failed"),
                    // By id where the client owns the sentence (#184), so it
                    // follows a language change; the view model's text otherwise.
                    body = (bootstrap.claimFailure?.messageKey?.let { localizedString(it) } ?: bootstrap.claimError!!) +
                        // After a claim that got no answer, that owner can be the person reading this.
                        if (bootstrap.claimMaybeYours) " " + localizedString("mobile.claim_node_no_answer_not_known") else "",
                    success = false,
                    bodyTag = "txt_claim_node_claim_error",
                )
            }
        }
    }
}

/**
 * **A minor band on record: the claim never starts** (Eric 2026-12-11, CIRISClient#357). A refusal, never a
 * failure or a retry: no field, no Claim button, nothing to try again. It says why, in the app's own words
 * (CIRISConstitution has not named this refusal), and keeps the documentation in reach.
 */
@Composable
private fun MinorClaimRefusal(openBrowser: (String) -> Unit) {
    ai.ciris.mobile.shared.ui.primitives.CardShell(tag = "card_claim_node_refused") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val title = localizedString("mobile.adult_steward_refused_title")
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testable("card_claim_node_refused__title", title),
            )
            Text(
                text = localizedString("mobile.claim_node_minor_refused_body"),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ai.ciris.mobile.shared.ui.primitives.CirisTextButton(
                localizedString("mobile.help_documentation"),
                tag = "btn_claim_node_refused_help",
                onClick = { openBrowser(HelpLinks.DOCS) },
            )
        }
    }
}

/**
 * Cohort-scope picker — who this node is being added to.
 *
 * A claim is normally `self`: the node is yours, and announcing it later
 * re-signs it at `federation` (CC 3.2). A group scope is for an unannounced node
 * joining that group. So `self` is the default and the only option shown; the
 * rest of what the node accepts ([scopes], from its `data.cohort_scopes` —
 * CIRISServer#666; the three older nodes accept otherwise) sits behind "More
 * options". The chosen value rides inside the signed claim body's
 * `cohort_scope`.
 */
@Composable
private fun CohortScopeSelector(
    scopes: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    enabled: Boolean,
) {
    var advanced by remember { mutableStateOf(false) }
    val showAll = advanced || selected != "self"
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = localizedString("mobile.claim_node_cohort_label"),
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(6.dp))
        scopes.filter { it == "self" || showAll }.forEach { value ->
            val isSel = value == selected
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp)
                    .saysChosen(isSel)
                    .testableClickable("radio_cohort_$value", enabled = enabled) {
                        onSelect(value)
                    },
            ) {
                RadioButton(
                    selected = isSel,
                    onClick = null, // The row is the button.
                    modifier = Modifier.minimumInteractiveComponentSize(),
                    enabled = enabled,
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = cohortLabel(value),
                    fontSize = 14.sp,
                    color = if (enabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
        if (scopes.size > 1 && selected == "self") {
            TextButton(
                onClick = { advanced = !advanced },
                enabled = enabled,
                modifier = Modifier.testableClickable("btn_cohort_advanced", enabled = enabled) { advanced = !advanced },
            ) {
                Text(localizedString(if (advanced) "mobile.claim_node_cohort_fewer" else "mobile.claim_node_cohort_more"))
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = localizedString(if (showAll) "mobile.claim_node_cohort_advanced_note" else "mobile.claim_node_cohort_note"),
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A scope's label; one this client does not know is shown as the node named it. */
@Composable
private fun cohortLabel(scope: String): String = when (scope) {
    "self", "family", "community", "affiliations", "species", "biosphere", "federation" ->
        localizedString("mobile.claim_node_cohort_$scope")
    else -> scope
}

/** Compact ordered step list reflecting the bootstrap phase + claim. */
@Composable
private fun StepProgress(
    phase: BootstrapPhase,
    pinned: Boolean,
    claimed: Boolean,
) {
    // Ordinal of the highest reached step (0..4).
    val reached = when {
        claimed -> 4
        pinned || phase == BootstrapPhase.PINNED -> 3
        phase == BootstrapPhase.PINNING -> 2
        phase == BootstrapPhase.DECODING -> 1
        phase == BootstrapPhase.NEED_URL -> 1
        else -> 0
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            StepRow(localizedString("mobile.claim_node_step_decode"), reached >= 1)
            StepRow(localizedString("mobile.claim_node_step_connect"), reached >= 2)
            StepRow(localizedString("mobile.claim_node_step_pin"), reached >= 3)
            StepRow(localizedString("mobile.claim_node_step_claim"), reached >= 4)
        }
    }
}

@Composable
private fun StepRow(label: String, done: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(vertical = 2.dp),
    ) {
        Text(
            text = if (done) "✓" else "•",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = if (done) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.width(20.dp),
        )
        Text(
            text = label,
            fontSize = 12.sp,
            color = if (done) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

@Composable
private fun ResultCard(title: String, body: String, success: Boolean, bodyTag: String? = null) {
    val accent = if (success) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
    Surface(
        color = accent.copy(alpha = 0.10f),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = accent,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = body,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = if (bodyTag != null) Modifier.testable(bodyTag, body) else Modifier,
            )
        }
    }
}
