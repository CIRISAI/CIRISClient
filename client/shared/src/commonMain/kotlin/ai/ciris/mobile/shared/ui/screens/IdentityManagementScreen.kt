@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.DirectoryPickerDialog
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableResting
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.primitives.QrCode
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.viewmodels.OwnedNodesRead
import ai.ciris.mobile.shared.viewmodels.ReleaseState
import ai.ciris.mobile.shared.viewmodels.RevokeState
import ai.ciris.mobile.shared.viewmodels.RosterRead
import ai.ciris.mobile.shared.ui.primitives.CardShell
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.viewmodels.IdentityManagementViewModel
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import ai.ciris.mobile.shared.ui.primitives.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.foundation.relocation.bringIntoViewRequester
import kotlinx.coroutines.launch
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
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar

/** The roster's state, as CSD-037 names it: `idle` until an owner is known to ask it for. */
private fun keysState(read: RosterRead, noRows: Boolean): String = when (read) {
    RosterRead.Idle -> "idle"
    RosterRead.Loading -> "loading"
    is RosterRead.Failed -> "error"
    is RosterRead.Read -> if (noRows) "empty" else "populated"
}

/**
 * Why no keys are listed (CSD-037 `load_error`), in the reader's words, or null: the owner could not be read, this
 * device names none (which is not that it has none), or the roster did not come. While a read is out there is nothing
 * to say yet.
 */
@Composable
private fun loadErrorText(loading: Boolean, identityKeyId: String?, owned: OwnedNodesRead?, roster: RosterRead): String? {
    if (loading) return null
    if (roster is RosterRead.Failed) {
        val why = (roster.failure as? ReadFailure.Refused)?.textKey ?: (roster.failure as? ReadFailure.Failed)?.because
        return why?.let { localizedString(it) }
            ?: (localizedString("mobile.state_read_failed") + "\n" + localizedString("mobile.state_read_failed_body"))
    }
    if (identityKeyId != null) return null
    return when (owned) {
        OwnedNodesRead.Read -> localizedString("mobile.identity_no_owner")
        is OwnedNodesRead.Refused -> localizedString("mobile.owned_nodes_read_refused") + "\n" + refusalText(owned.refusal)
        is OwnedNodesRead.Failed ->
            localizedString("mobile.owned_nodes_read_failed") + "\n" + localizedString("mobile.owned_nodes_read_failed_body")
        OwnedNodesRead.Loading, null -> null
    }
}

/**
 * **My keys** (the Identity Management surface) — "manage my self + log in as myself on another device"
 * (CIRISServer#76, CEG §5.6.8.8 / §11.7). The client half of the second-occurrence /
 * laptop-loss-resilience feature.
 *
 * Two roles, one page:
 *  1. **Roster** — your self fed-ID + the list of keys (occurrences) bound to it,
 *     each with a revoke control. Your devices (owned nodes) and what releases
 *     them are [MyDevicesScreen]; your agents are [OwnedAgentsScreen]. Adding a second device makes your fed-ID survive
 *     the loss of the first.
 *  2. **Add a device** (on the primary) — paste / scan the NEW device's fedcode, then
 *     enroll it. The node signs the enrollment with your fed-ID.
 *  3. **Log in as yourself on another device** (on the NEW device) — mint a local
 *     fed-ID and show its fedcode (text + QR) for the primary to enroll.
 *
 * The app holds NO keys and performs NO crypto — the LOCAL node signs on your behalf.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IdentityManagementScreen(
    viewModel: IdentityManagementViewModel,
    /**
     * "Add a device" (CSD-094, CIRISServer 0.5.231): the window, the requests
     * and their approval. Required: a card that silently did nothing would be
     * the dead control this screen forbids.
     */
    approveDeviceViewModel: ai.ciris.mobile.shared.viewmodels.ApproveDeviceViewModel,
    /**
     * "Changes to your devices" (CSD-095, CIRISServer#794): the roster's held
     * changes and this device's answers. Required for the same reason.
     */
    selfRosterViewModel: ai.ciris.mobile.shared.viewmodels.SelfRosterViewModel,
    onBack: () -> Unit,
    /**
     * Sign this device out — the SAME callback CIRISApp gives Settings. No
     * default: a sign-out button that
     * does nothing is worse than no button. See [ThisDeviceSignIn].
     */
    onLogout: () -> Unit,
    /** How this device signed in, as the login flow recorded it; null = not recorded. */
    signInMethod: ai.ciris.mobile.shared.models.SignInMethod?,
    /** "Require sign-in every time" (CIRISClient#387), under this device's sign-in; CIRISApp binds it. */
    securityRow: @Composable () -> Unit = {},
    /** The person's federation ID by name, with its copy buttons and rename (CIRISClient#405); CIRISApp binds it. */
    ownIdentity: (@Composable () -> Unit)? = null,
    /** The keys and the devices are the ones of the device in the person's hand (CSD-084 section 2.0). */
    inHand: ai.ciris.mobile.shared.ui.shell.InHand = ai.ciris.mobile.shared.ui.shell.InHand.Connected,
) {
    // The view model lives as long as the app: the page reads when it opens, never what was read at app start.
    LaunchedEffect(Unit) { viewModel.enter() }
    val identityKeyId by viewModel.identityKeyId.collectAsState()
    val ownedNodesRead by viewModel.ownedNodesRead.collectAsState()
    val occurrences by viewModel.occurrences.collectAsState()
    val rosterRead by viewModel.rosterRead.collectAsState()
    val enrolledIdentity by viewModel.enrolledIdentity.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val error by viewModel.error.collectAsState()
    val notice by viewModel.notice.collectAsState()
    val labelling by viewModel.labelling.collectAsState()
    val labelRefusal by viewModel.labelRefusal.collectAsState()
    val labelNoAnswer by viewModel.labelNoAnswer.collectAsState()
    val revoke by viewModel.revoke.collectAsState()
    val sealInHardware by viewModel.sealInHardware.collectAsState()
    val associateRefusal by viewModel.associateRefusal.collectAsState()

    var deviceCode by remember { mutableStateOf("") }
    // The name being typed for the device in [labelling]; reset when the editor moves.
    var labelDraft by remember(labelling) {
        mutableStateOf(occurrences.firstOrNull { it.occurrenceKeyId == labelling }?.label.orEmpty())
    }

    // Portable software identity occurrence + associate-existing-fedID state.
    var portableDir by remember { mutableStateOf("") }
    var showPortablePicker by remember { mutableStateOf(false) }
    var associateDir by remember { mutableStateOf("") }
    var showAssociatePicker by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.identity_title")) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testableClickable("btn_identity_back") { onBack() },
                    ) {
                        Icon(CIRISIcons.arrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { viewModel.refresh() },
                        modifier = Modifier.testableClickable("btn_identity_refresh") { viewModel.refresh() },
                    ) {
                        Icon(CIRISIcons.refresh, contentDescription = "Refresh")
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
                .testableVerticalScroll()
                .testable("state_identity_management_keys", keysState(rosterRead, occurrences.isEmpty())),
        ) {
            Spacer(Modifier.height(8.dp))
            Text(
                localizedString("mobile.identity_subtitle"),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // ── Self fed-ID card ──────────────────────────────────────────────
            Spacer(Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth().testable("identity_self_card"),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(
                        localizedString("mobile.identity_self_title"),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    // The name first, the key's short form under it, the full ID behind Copy (#405, #406).
                    val selfShort = identityKeyId?.let { ai.ciris.mobile.shared.ceg.shortKey(it) }
                    Box(Modifier.testable("identity_self_key_id", selfShort)) {
                        if (ownIdentity != null) {
                            ownIdentity()
                        } else {
                            Text(
                                selfShort ?: localizedString("mobile.identity_self_unresolved"),
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }
            }

            ThisDeviceSignIn(identityKeyId = identityKeyId, reading = loading, signInMethod = signInMethod, there = (inHand as? ai.ciris.mobile.shared.ui.shell.InHand.Elsewhere)?.name, onLogout = onLogout)
            Spacer(Modifier.height(8.dp))
            securityRow()
            if (inHand != ai.ciris.mobile.shared.ui.shell.InHand.Connected) {
                Spacer(Modifier.height(16.dp))
                ai.ciris.mobile.shared.ui.shell.ThisDeviceOnly(inHand)
                return@Column
            }

            // ── Notice / error banners ────────────────────────────────────────
            notice?.let { msg ->
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        msg,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(10.dp).testable("identity_notice"),
                    )
                }
            }
            val notListed = loadErrorText(loading, identityKeyId, ownedNodesRead, rosterRead)
            listOfNotNull(notListed, error).joinToString("\n").takeIf { it.isNotEmpty() }?.let { msg ->
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        msg,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(10.dp).testable("identity_error", msg),
                    )
                }
            }

            // ── Device roster ─────────────────────────────────────────────────
            // An answer with no rows leaves the list out, with its heading: it is a public answer about devices nobody
            // announced, or a node that keeps none, and "no keys" would read as if this device had none.
            val noRows = !loading && rosterRead is RosterRead.Read && occurrences.isEmpty()
            val publicView = (rosterRead as? RosterRead.Read)?.publicView == true
            if (!noRows) {
                Spacer(Modifier.height(16.dp))
                Text(
                    localizedString("mobile.identity_roster_title"),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(8.dp))
                if (publicView) {
                    // Not the person's whole list, and it says so before its rows.
                    val note = localizedString("mobile.identity_roster_public_note")
                    Text(
                        note,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testable("txt_identity_management_public_note", note),
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
            if (loading || rosterRead == RosterRead.Loading) {
                // In place of the rows of an earlier read: they are not what the device says now. `idle` while the
                // owner is being read: nobody's keys have been asked for yet.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.testable(if (rosterRead == RosterRead.Idle) "state_identity_management_keys__idle" else "state_identity_management_keys__loading"),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(localizedString("mobile.common_loading"), fontSize = 12.sp)
                }
            } else if (rosterRead is RosterRead.Failed) {
                // A failed read: never "no keys" under it.
                val unreadable = localizedString("mobile.identity_roster_unreadable")
                Text(
                    unreadable,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testable("state_identity_management_keys__error", unreadable),
                )
            } else if (rosterRead == RosterRead.Idle) {
                // No owner to list keys for: the line above says so, and nothing is claimed here.
            } else if (noRows) {
                Box(Modifier.testable("state_identity_management_keys__empty"))
            } else {
                Column(modifier = Modifier.fillMaxWidth().testable("identity_device_list")) {
                    occurrences.forEach { occ ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .testable("identity_row_${occ.occurrenceKeyId}"),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = deviceClassIcon(occ.deviceClass),
                                    contentDescription = occ.deviceClass,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    // A device is called by its name, or "A device you haven't named yet": its key is
                                    // the mono line under it, never the headline (CIRISClient#406).
                                    // A public answer carries no names, so there a missing one says nothing about the device.
                                    val name = occ.label
                                        ?: localizedString(if (publicView) "mobile.identity_name_not_shown" else "mobile.device_unnamed_title")
                                    Text(
                                        name,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.testable("identity_label_${occ.occurrenceKeyId}", name),
                                    )
                                    Text(
                                        truncMid(occ.occurrenceKeyId),
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (occ.revoked == true) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.errorContainer,
                                                modifier = Modifier.testable("identity_revoked_${occ.occurrenceKeyId}"),
                                            ) {
                                                Text(
                                                    localizedString("mobile.identity_revoked_badge"),
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                                )
                                            }
                                            Spacer(Modifier.width(8.dp))
                                        }
                                        // Listed, but the device never agreed to the binding: not yet the person
                                        // (CC 3.3.6; CSD-037 `key_unagreed`). The key is already the mono line above,
                                        // so the chip carries the words alone.
                                        if (occ.notYetAgreed) {
                                            val unagreed = localizedString("mobile.identity_not_agreed_badge")
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.secondaryContainer,
                                                modifier = Modifier.testable("identity_unagreed_${occ.occurrenceKeyId}", unagreed),
                                            ) {
                                                Text(
                                                    unagreed,
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                                )
                                            }
                                            Spacer(Modifier.width(8.dp))
                                        }
                                        Text(
                                            occ.deviceClass,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.testable("txt_identity_management_key_class.${occ.occurrenceKeyId}", occ.deviceClass),
                                        )
                                        if (occ.hasEncryptionPubkeys) {
                                            val encryption = localizedString("mobile.identity_has_encryption")
                                            Spacer(Modifier.width(8.dp))
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                                modifier = Modifier.testableResting("chip_identity_management_key_encryption.${occ.occurrenceKeyId}", encryption),
                                            ) {
                                                Text(
                                                    encryption,
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                                )
                                            }
                                        }
                                    }
                                    occ.assertedAt?.let {
                                        Text(
                                            it,
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.testable("txt_identity_management_key_since.${occ.occurrenceKeyId}", it),
                                        )
                                    }
                                }
                                // Naming and revoking take the owner's own session, which a public answer says this is not.
                                if (!publicView) {
                                    TextButton(
                                        onClick = { viewModel.startLabel(occ.occurrenceKeyId) },
                                        enabled = !busy,
                                        modifier = Modifier.testableClickable("btn_identity_label_${occ.occurrenceKeyId}", enabled = !busy) {
                                            viewModel.startLabel(occ.occurrenceKeyId)
                                        },
                                    ) {
                                        Text(localizedString("mobile.identity_label_button"))
                                    }
                                }
                                // A revoked device is history: nothing left to revoke.
                                if (occ.revoked != true && !publicView) {
                                    // The handler re-checks what `enabled` gates: testableClickable
                                    // appends an unconditional clickable, and an eviction is signed.
                                    val canRevoke = !busy && revoke !is RevokeState.Working
                                    OutlinedButton(
                                        onClick = { viewModel.askRevoke(occ.occurrenceKeyId) },
                                        enabled = canRevoke,
                                        modifier = Modifier.testableWithHandler("btn_identity_revoke_${occ.occurrenceKeyId}", enabled = canRevoke) {
                                            if (canRevoke) viewModel.askRevoke(occ.occurrenceKeyId)
                                        },
                                    ) {
                                        Text(localizedString("mobile.identity_revoke"))
                                    }
                                }
                            }
                        }
                        if (labelling == occ.occurrenceKeyId) {
                            DeviceLabelEditor(
                                draft = labelDraft,
                                onDraft = { labelDraft = it },
                                busy = busy,
                                refusal = labelRefusal,
                                noAnswer = labelNoAnswer,
                                onSave = { viewModel.saveLabel(labelDraft) },
                                onCancel = { viewModel.cancelLabel() },
                            )
                        }
                    }
                }
            }

            RevokeOutcome(
                state = revoke,
                onForce = { viewModel.askForceRevoke() },
                onRetry = { viewModel.retryRevoke() },
                onDismiss = { viewModel.cancelRevoke() },
            )

            // ── Add a device: approve a NEW device that asks to join (CSD-094) ──
            //
            // The 0.5.231 path: the new device's wizard asks, this device sees
            // the request and its matching code, and approving signs it in as
            // another occurrence of this identity. The card below is the older
            // path for a key a device already made for itself.
            Spacer(Modifier.height(20.dp))
            val rosterInView = androidx.compose.runtime.remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
            val rosterScope = androidx.compose.runtime.rememberCoroutineScope()
            val rosterState by selfRosterViewModel.state.collectAsState()
            ApproveDeviceCard(viewModel = approveDeviceViewModel)

            // ── Changes to your devices: the roster's held changes (CSD-095) ──
            //
            // From two devices, the approval above and the revoke on the roster
            // are PROPOSALS the other devices answer here (CC 3.3.6.3).
            Spacer(Modifier.height(20.dp))
            SelfRosterCard(
                viewModel = selfRosterViewModel,
                labels = occurrences.mapNotNull { o -> o.label?.takeIf { it.isNotBlank() }?.let { o.occurrenceKeyId to it } }.toMap(),
                modifier = Modifier.bringIntoViewRequester(rosterInView),
            )

            // ── Add a device (on the primary) ─────────────────────────────────
            Spacer(Modifier.height(20.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(
                        localizedString("mobile.identity_add_key_title"),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        localizedString("mobile.identity_add_desc"),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    rememberTextInputDriver("input_identity_device_code", deviceCode) { deviceCode = it }
                    OutlinedTextField(
                        value = deviceCode,
                        onValueChange = { deviceCode = it },
                        label = { Text(localizedString("mobile.identity_device_code_label")) },
                        singleLine = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testable("input_identity_device_code"),
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = {
                                viewModel.addDevice(deviceCode)
                                deviceCode = ""
                            },
                            enabled = !busy && deviceCode.isNotBlank(),
                            modifier = Modifier.testableClickable("btn_identity_add_device", enabled = !busy && deviceCode.isNotBlank()) {
                                viewModel.addDevice(deviceCode)
                                deviceCode = ""
                            },
                        ) {
                            Text(localizedString("mobile.identity_add_button"))
                        }
                        Spacer(Modifier.width(8.dp))
                        // QR-scan affordance. Actual camera capture is a platform
                        // stub today (NotSupported) — paste the fedcode above.
                        OutlinedButton(
                            onClick = { /* TODO: platform QR capture; paste fallback above. */ },
                            enabled = false,
                            modifier = Modifier.testableWithHandler("btn_identity_scan_qr", enabled = false) {},
                        ) {
                            Text(localizedString("mobile.identity_scan_qr"))
                        }
                        if (busy) {
                            Spacer(Modifier.width(8.dp))
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        }
                    }
                }
            }

            // ── Log in as yourself on another device (on the NEW device) ──────
            Spacer(Modifier.height(20.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(
                        localizedString("mobile.identity_enroll_title"),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        localizedString("mobile.identity_enroll_desc"),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    val minted = enrolledIdentity
                    if (minted == null) {
                        Button(
                            onClick = { viewModel.enrollThisDevice() },
                            enabled = !busy,
                            modifier = Modifier.testableClickable("btn_identity_enroll_this_device", enabled = !busy) {
                                viewModel.enrollThisDevice()
                            },
                        ) {
                            Text(localizedString("mobile.identity_enroll_button"))
                        }
                    } else {
                        Text(
                            localizedString("mobile.identity_enroll_show"),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        // A real, scannable QR of the fedcode for the primary to scan.
                        // The fedcode text below it stays the paste fallback.
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            QrCode(
                                value = minted.fedcode,
                                contentDescription = localizedString("mobile.identity_enroll_qr_desc"),
                                tag = "identity_enroll_qr",
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                minted.fedcode,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier
                                    .padding(10.dp)
                                    .testable("identity_enroll_fedcode"),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        TextButton(
                            onClick = { viewModel.clearEnrolled() },
                            modifier = Modifier.testableClickable("btn_identity_enroll_dismiss") {
                                viewModel.clearEnrolled()
                            },
                        ) {
                            Text(localizedString("mobile.common_dismiss"))
                        }
                    }
                }
            }

            // ── Create portable software identity occurrence → directory ──────
            Spacer(Modifier.height(20.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth().testable("identity_portable_card"),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(
                        localizedString("mobile.identity_portable_title"),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(4.dp))
                    // The danger sublabel — a software keyset is inherently insecure.
                    Text(
                        localizedString("mobile.identity_portable_danger"),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        localizedString("mobile.identity_portable_desc"),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    rememberTextInputDriver("input_identity_portable_dir", portableDir, enabled = !busy) { portableDir = it }
                    OutlinedTextField(
                        value = portableDir,
                        onValueChange = { portableDir = it },
                        singleLine = true,
                        enabled = !busy,
                        label = { Text(localizedString("mobile.identity_portable_dir_label")) },
                        placeholder = { Text(localizedString("mobile.identity_portable_dir_placeholder")) },
                        trailingIcon = {
                            TextButton(
                                onClick = { if (!busy) showPortablePicker = true },
                                enabled = !busy,
                                modifier = Modifier.testableClickable("btn_identity_portable_browse", enabled = !busy) {
                                    showPortablePicker = true
                                },
                            ) {
                                Text(localizedString("mobile.identity_browse"))
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testable("input_identity_portable_dir"),
                    )
                    DirectoryPickerDialog(
                        show = showPortablePicker,
                        purpose = ai.ciris.mobile.shared.platform.DirectoryPickerPurpose.UsbCustody,
                        onDirectoryPicked = {
                            portableDir = it
                            showPortablePicker = false
                        },
                        onDismiss = { showPortablePicker = false },
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { viewModel.createPortableOccurrence(portableDir) },
                        enabled = !busy && portableDir.isNotBlank(),
                        modifier = Modifier.testableClickable("btn_identity_portable_create", enabled = !busy && portableDir.isNotBlank()) {
                            viewModel.createPortableOccurrence(portableDir)
                        },
                    ) {
                        Text(localizedString("mobile.identity_portable_button"))
                    }
                }
            }

            // ── Associate existing fedID ──────────────────────────────────────
            Spacer(Modifier.height(20.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth().testable("identity_associate_card"),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(
                        localizedString("mobile.identity_associate_title"),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        localizedString("mobile.identity_associate_desc"),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    rememberTextInputDriver("input_identity_associate_dir", associateDir, enabled = !busy) { associateDir = it }
                    OutlinedTextField(
                        value = associateDir,
                        onValueChange = { associateDir = it },
                        singleLine = true,
                        enabled = !busy,
                        label = { Text(localizedString("mobile.identity_associate_dir_label")) },
                        placeholder = { Text(localizedString("mobile.identity_portable_dir_placeholder")) },
                        trailingIcon = {
                            TextButton(
                                onClick = { if (!busy) showAssociatePicker = true },
                                enabled = !busy,
                                modifier = Modifier.testableClickable("btn_identity_associate_browse", enabled = !busy) {
                                    showAssociatePicker = true
                                },
                            ) {
                                Text(localizedString("mobile.identity_browse"))
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testable("input_identity_associate_dir"),
                    )
                    DirectoryPickerDialog(
                        show = showAssociatePicker,
                        purpose = ai.ciris.mobile.shared.platform.DirectoryPickerPurpose.UsbCustody,
                        onDirectoryPicked = {
                            associateDir = it
                            showAssociatePicker = false
                        },
                        onDismiss = { showAssociatePicker = false },
                    )
                    Spacer(Modifier.height(8.dp))
                    // Where this device's key lives. Software is the node's
                    // default; hardware is asked for, and since 0.5.218 a host
                    // without it REFUSES rather than handing back a software key
                    // under a hardware label (CIRISServer#639).
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            localizedString("mobile.identity_associate_seal_hardware"),
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f),
                        )
                        androidx.compose.material3.Switch(
                            checked = sealInHardware,
                            onCheckedChange = { viewModel.setSealInHardware(it) },
                            enabled = !busy,
                            modifier = Modifier.testableClickable("switch_identity_associate_hardware", enabled = !busy) {
                                viewModel.setSealInHardware(!sealInHardware)
                            },
                        )
                    }
                    associateRefusal?.let { r ->
                        Spacer(Modifier.height(6.dp))
                        Text(
                            refusalText(r),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testable("txt_identity_associate_refusal"),
                        )
                        if (r.reasonId == "self.associate.hardware_custody_unavailable") {
                            Spacer(Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = { viewModel.associateFedId(associateDir, softwareCustody = true) },
                                enabled = !busy && associateDir.isNotBlank(),
                                modifier = Modifier.testableClickable("btn_identity_associate_software", enabled = !busy && associateDir.isNotBlank()) {
                                    viewModel.associateFedId(associateDir, softwareCustody = true)
                                },
                            ) {
                                Text(localizedString("mobile.identity_associate_use_software"))
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = { viewModel.associateFedId(sourceDir = associateDir) },
                            enabled = !busy && associateDir.isNotBlank(),
                            modifier = Modifier.testableClickable("btn_identity_associate_dir", enabled = !busy && associateDir.isNotBlank()) {
                                viewModel.associateFedId(sourceDir = associateDir)
                            },
                        ) {
                            Text(localizedString("mobile.identity_associate_dir_button"))
                        }
                        Spacer(Modifier.width(8.dp))
                        // YubiKey-backed association — clearly disabled "coming soon"
                        // until the on-device PKCS#11 read is wired (server 501s today).
                        OutlinedButton(
                            onClick = { /* gated — see mobile.identity_associate_yubikey */ },
                            enabled = false,
                            modifier = Modifier.testableWithHandler("btn_identity_associate_yubikey", enabled = false) {},
                        ) {
                            Text(localizedString("mobile.identity_associate_yubikey"))
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }

    // ── Evict-a-device confirmations ──────────────────────────────────────────
    // The first names the device, what eviction withholds and what it does
    // not undo, and who signs. The second is only reachable after the node
    // refused because the device is the one answering, and says what that
    // costs: this device loses access (`force_self`, 0.5.218).
    when (val r = revoke) {
        is RevokeState.Confirming -> ConfirmSheet(
            title = localizedString("mobile.identity_revoke_confirm"),
            facts = listOf(
                ConfirmFact(localizedString("mobile.identity_revoke_fact_device"), r.occurrenceKeyId, mono = true),
                ConfirmFact(localizedString("mobile.identity_release_fact_effect"), localizedString("mobile.identity_revoke_effect")),
                ConfirmFact(localizedString("mobile.identity_release_fact_signer"), localizedString("mobile.identity_release_signer")),
            ),
            confirmLabel = localizedString("mobile.identity_revoke"),
            onConfirm = { viewModel.confirmRevoke() },
            onDismiss = { viewModel.cancelRevoke() },
            destructive = true,
            tagPrefix = "identity_revoke",
        )
        is RevokeState.ConfirmingForce -> ConfirmSheet(
            title = localizedString("mobile.identity_revoke_force_title"),
            facts = listOf(
                ConfirmFact(localizedString("mobile.identity_revoke_fact_device"), r.occurrenceKeyId, mono = true),
                ConfirmFact(localizedString("mobile.identity_release_fact_effect"), localizedString("mobile.identity_revoke_effect")),
                ConfirmFact(localizedString("mobile.identity_release_fact_session"), localizedString("mobile.identity_revoke_force_session")),
            ),
            confirmLabel = localizedString("mobile.identity_revoke_force_confirm"),
            onConfirm = { viewModel.confirmForceRevoke() },
            onDismiss = { viewModel.cancelRevoke() },
            destructive = true,
            tagPrefix = "identity_revoke_force",
        )
        else -> Unit
    }
}

/**
 * A node refusal in the reader's language: the bundle's text for the node's
 * `reason_id`, else the node's own English, else the status. Never a raw id.
 */
@Composable
internal fun refusalText(r: NodeRefusal): String {
    val id = r.reasonId
    if (id != null) {
        val text = localizedString(id)
        if (text != id && text.isNotBlank()) return text
    }
    return r.detail ?: id ?: localizedString("mobile.identity_refusal_status", "status", r.statusCode.toString())
}

/** The name editor for one device: a field, save, cancel, and the node's refusal by name. */
@Composable
private fun DeviceLabelEditor(
    draft: String,
    onDraft: (String) -> Unit,
    busy: Boolean,
    refusal: NodeRefusal?,
    /** The save got no answer: said as that, never as a refusal. */
    noAnswer: Boolean,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).testable("identity_label_editor"),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            rememberTextInputDriver("input_identity_device_label", draft, enabled = !busy, onValueChange = onDraft)
            OutlinedTextField(
                value = draft,
                onValueChange = onDraft,
                singleLine = true,
                enabled = !busy,
                label = { Text(localizedString("mobile.identity_label_field")) },
                supportingText = { Text(localizedString("mobile.identity_label_hint")) },
                // Clicking focuses it; /input reaches it through its driver above.
                modifier = Modifier.fillMaxWidth().focusRequester(focus)
                    .testableWithHandler("input_identity_device_label", enabled = !busy) { focus.requestFocus() },
            )
            refusal?.let {
                Text(
                    refusalText(it),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testable("identity_label_refusal", it.reasonId),
                )
            }
            if (noAnswer) {
                val unknown = localizedString("mobile.identity_label_not_known")
                Text(unknown, fontSize = 12.sp, modifier = Modifier.testable("txt_identity_management_label_unknown", unknown))
            }
            if (draft.isBlank()) {
                // Why Save is off (L5).
                val needs = localizedString("self.label_empty")
                Text(
                    needs,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testable("btn_identity_label_save__reason", needs),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = onSave,
                    enabled = !busy && draft.isNotBlank(),
                    modifier = Modifier.testableClickable("btn_identity_label_save", enabled = !busy && draft.isNotBlank()) {
                        onSave()
                    },
                ) {
                    Text(localizedString("mobile.identity_label_save"))
                }
                Spacer(Modifier.width(8.dp))
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.testableClickable("btn_identity_label_cancel") { onCancel() },
                ) {
                    Text(localizedString("mobile.common_cancel"))
                }
            }
        }
    }
}

/**
 * What a release came to: done, refused by name, or — for the node you are
 * talking to — why it was refused and the one way on, which leads to a SECOND
 * confirm, never straight to a forced release.
 */
@Composable
internal fun ReleaseOutcome(state: ReleaseState, onForce: () -> Unit, onRetry: () -> Unit, onDismiss: () -> Unit) {
    if (state is ReleaseState.Incomplete) {
        EvictionIncompleteBlock(state.refusal, state.report, tagPrefix = "identity_release", onRetry = onRetry, onDismiss = onDismiss)
        return
    }
    val (text, isError) = when (state) {
        is ReleaseState.Released -> if (state.releasedSelf) {
            localizedString("mobile.identity_released_self") to false
        } else {
            localizedString("mobile.identity_released", "node", truncMid(state.nodeKeyId)) to false
        }
        // CIRISServer#798: the self roster's door held it as a proposal — pending, not an error.
        is ReleaseState.Held -> localizedString("mobile.identity_release_held", "node", truncMid(state.nodeKeyId)) to false
        is ReleaseState.NeedsForce -> localizedString("mobile.identity_release_self_body") to true
        is ReleaseState.Refused -> refusalText(state.refusal) to true
        // No answer is not a refusal and not a failure to ask: it may or may not have happened, and the list is read again.
        is ReleaseState.NoAnswer -> localizedString("mobile.identity_release_no_answer") to false
        is ReleaseState.Working -> localizedString("mobile.common_loading") to false
        else -> return
    }
    Spacer(Modifier.height(8.dp))
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth().testable("identity_release_outcome"),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
            if (state is ReleaseState.NeedsForce) {
                Text(
                    localizedString("mobile.identity_release_self_title"),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Spacer(Modifier.height(4.dp))
            }
            Text(
                text,
                fontSize = 12.sp,
                color = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.testable("identity_release_message", (state as? ReleaseState.Refused)?.refusal?.reasonId),
            )
            if (state !is ReleaseState.Working) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (state is ReleaseState.NeedsForce) {
                        TextButton(
                            onClick = onForce,
                            modifier = Modifier.testableClickable("btn_identity_release_force") { onForce() },
                        ) {
                            Text(localizedString("mobile.identity_release_self_offer"))
                        }
                    }
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testableClickable("btn_identity_release_dismiss") { onDismiss() },
                    ) {
                        Text(localizedString("mobile.common_dismiss"))
                    }
                }
            }
        }
    }
}

/**
 * What evicting a device came to: done (with the history note), refused by
 * name, not known when no answer came, incomplete part by part with Try again, or — for the device you are
 * using — why the node refused and the one way on, which leads to a SECOND
 * confirm saying this device will lose access, never straight to `force_self`.
 */
@Composable
private fun RevokeOutcome(state: RevokeState, onForce: () -> Unit, onRetry: () -> Unit, onDismiss: () -> Unit) {
    val t = CirisTheme.tokens
    when (state) {
        RevokeState.Idle, is RevokeState.Confirming, is RevokeState.ConfirmingForce -> return
        is RevokeState.Incomplete -> {
            EvictionIncompleteBlock(state.refusal, state.report, tagPrefix = "identity_revoke", onRetry = onRetry, onDismiss = onDismiss)
            return
        }
        is RevokeState.Working -> {
            StateBlock(ListState.Loading, tag = "identity_revoke_working", inline = true, modifier = Modifier.padding(vertical = 8.dp))
            return
        }
        else -> Unit
    }
    val (title, body, isError) = when (state) {
        is RevokeState.Revoked -> Triple(
            if (state.releasedSelf) localizedString("mobile.identity_revoked_self")
            else localizedString("mobile.identity_revoked", "device", truncMid(state.occurrenceKeyId)),
            localizedString("mobile.evict_history_note"),
            false,
        )
        // CIRISServer#798 (CC 3.3.6.3): from a roster of two the eviction is a HELD
        // proposal — the device stays in your self until it lands. Held, not done.
        is RevokeState.Held -> Triple(
            localizedString("mobile.identity_revoke_held", "device", truncMid(state.occurrenceKeyId)),
            localizedString("mobile.identity_roster_held_body"),
            false,
        )
        is RevokeState.NeedsForce -> Triple(
            localizedString("mobile.identity_revoke_self_title"),
            localizedString("mobile.identity_revoke_self_body"),
            true,
        )
        is RevokeState.Refused -> Triple(refusalText(state.refusal), null, true)
        // No answer is not a refusal: the key may or may not have been revoked, and the list above is read again.
        is RevokeState.NoAnswer -> Triple(localizedString("mobile.identity_revoke_no_answer"), null, false)
        else -> return
    }
    CardShell(
        modifier = Modifier.padding(vertical = 8.dp),
        tag = "identity_revoke_outcome",
        accent = when {
            isError -> t.danger
            state is RevokeState.Held || state is RevokeState.NoAnswer -> t.mute
            else -> t.ok
        },
    ) {
        Text(
            title,
            style = CirisTheme.type.title,
            color = t.ink,
            modifier = Modifier.testable("identity_revoke_message", (state as? RevokeState.Refused)?.refusal?.reasonId ?: title),
        )
        body?.let {
            Spacer(Modifier.height(4.dp))
            Text(it, style = CirisTheme.type.body, color = t.dim)
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (state is RevokeState.NeedsForce) {
                CirisTextButton(localizedString("mobile.identity_revoke_self_offer"), tag = "btn_identity_revoke_force", onClick = onForce, danger = true)
            }
            CirisTextButton(localizedString("mobile.common_dismiss"), tag = "btn_identity_revoke_dismiss", onClick = onDismiss)
        }
    }
}

/** Map a `device_class` to an icon (phone | laptop | agent). */
private fun deviceClassIcon(deviceClass: String) = when (deviceClass.lowercase()) {
    "phone" -> CIRISIcons.person
    "agent" -> CIRISIcons.agent
    else -> CIRISIcons.identity // laptop / default
}

/** Truncate a long key_id in the middle for compact display. */
internal fun truncMid(s: String, head: Int = 12, tail: Int = 8): String =
    if (s.length <= head + tail + 1) s else "${s.take(head)}…${s.takeLast(tail)}"

/**
 * THIS DEVICE — who it is signed in as, and the way to sign it out.
 *
 * There is no "account" in CIRIS, only identities; signing out is something
 * you do to THIS DEVICE's hold on your identity, so it lives on My keys,
 * which every build offers (Devices & keys is never agent-gated). That keeps
 * CIRISClient#51 closed without the second route onto Settings the "Account"
 * row was. Same `btn_logout` tag Settings carries, so a driver's last click
 * does not change; the logout itself is the caller's — the one CIRISApp
 * already hands Settings — not a second implementation.
 *
 * Self-contained on purpose: one call site in the screen, everything else here.
 */
@Composable
private fun ThisDeviceSignIn(
    identityKeyId: String?,
    /** The owner is being read: who is signed in is not known yet, which is not that this device names nobody. */
    reading: Boolean,
    signInMethod: ai.ciris.mobile.shared.models.SignInMethod?,
    /** The device the app is signed in at, where it isn't this one. */
    there: String?,
    onLogout: () -> Unit,
) {
    // How, only when the login flow recorded it — never the platform's guess. With no known ID that is all there is to say.
    val line = there?.let { name -> ai.ciris.mobile.shared.models.signedInThereLine(identityKeyId?.let(::truncMid), name) }
        ?: identityKeyId?.let { ai.ciris.mobile.shared.models.signedInLine(truncMid(it), signInMethod) }
        ?: ai.ciris.mobile.shared.models.signedInWithoutIdLine(signInMethod)
    Spacer(Modifier.height(12.dp))
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth().testable("identity_this_device"),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Text(
                there ?: localizedString("mobile.identity_this_device_title"),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            val said = if (identityKeyId == null && reading) localizedString("mobile.common_loading") else localizedString(line.key, line.params)
            Text(
                said,
                fontSize = 12.sp,
                modifier = Modifier.testable("identity_signed_in_as", said),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onLogout,
                modifier = Modifier.fillMaxWidth().testableClickable("btn_logout") { onLogout() },
            ) {
                Text(localizedString("mobile.identity_sign_out"))
            }
        }
    }
}

/**
 * The release confirmations, shared by My devices (CSD-133) and Agents you own (CSD-132):
 * the first names the node, what changes, and who signs; the second is only
 * reachable after the node refused because it is the one you are talking to.
 */
@Composable
internal fun NodeReleaseSheets(viewModel: IdentityManagementViewModel, release: ReleaseState) {
    // ── Release confirmations ─────────────────────────────────────────────────
    // The first names the node, what changes, and who signs. The second is only
    // reachable after the node refused because it is the one you are talking
    // to, and names what that costs: this session.
    when (val r = release) {
        is ReleaseState.Confirming -> ConfirmSheet(
            title = localizedString("mobile.identity_release_title"),
            facts = listOf(
                ConfirmFact(localizedString("mobile.identity_release_fact_node"), r.node.keyId, mono = true),
                ConfirmFact(localizedString("mobile.identity_release_fact_effect"), localizedString("mobile.identity_release_effect")),
                ConfirmFact(localizedString("mobile.identity_release_fact_signer"), localizedString("mobile.identity_release_signer")),
            ),
            confirmLabel = localizedString("mobile.identity_release_button"),
            onConfirm = { viewModel.confirmRelease() },
            onDismiss = { viewModel.cancelRelease() },
            destructive = true,
            tagPrefix = "release",
        )
        is ReleaseState.ConfirmingForce -> ConfirmSheet(
            title = localizedString("mobile.identity_release_force_title"),
            facts = listOf(
                ConfirmFact(localizedString("mobile.identity_release_fact_node"), r.node.keyId, mono = true),
                ConfirmFact(localizedString("mobile.identity_release_fact_effect"), localizedString("mobile.identity_release_effect")),
                ConfirmFact(localizedString("mobile.identity_release_fact_session"), localizedString("mobile.identity_release_session_ends")),
            ),
            confirmLabel = localizedString("mobile.identity_release_force_confirm"),
            onConfirm = { viewModel.confirmForceRelease() },
            onDismiss = { viewModel.cancelRelease() },
            destructive = true,
            tagPrefix = "release_force",
        )
        else -> Unit
    }
}
