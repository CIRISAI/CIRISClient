package ai.ciris.mobile.shared.ui.screens
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableResting

import ai.ciris.mobile.shared.DeviceAttestationCallback
import ai.ciris.mobile.shared.DeviceAttestationResult
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.viewmodels.CheckVerdict
import ai.ciris.mobile.shared.viewmodels.SoftwareCheck
import ai.ciris.mobile.shared.viewmodels.TrustHeading
import ai.ciris.mobile.shared.viewmodels.TrustLadder
import ai.ciris.mobile.shared.viewmodels.TrustPagePoll
import ai.ciris.mobile.shared.viewmodels.TrustPlatform
import ai.ciris.mobile.shared.viewmodels.VerifyStatusResponse
import ai.ciris.mobile.shared.viewmodels.VerifySources
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import ai.ciris.mobile.shared.ui.theme.SemanticColors
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar

/**
 * Trust Page: whether the software on this device is what was published (CSD-052)
 *
 * This device's own check first, on every install. With an AI assistant, its check beside it, and its level from
 * these 5 (an install without one has no level):
 * - Level 1: Binary Loaded
 * - Level 2: Environment
 * - Level 3: Registry Cross-Validation
 * - Level 4: File Integrity
 * - Level 5: Full Trust (Portal Key + Audit)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrustPage(
    apiClient: CIRISApiClient,
    onNavigateBack: () -> Unit,
    deviceAttestationCallback: DeviceAttestationCallback? = null,
    modifier: Modifier = Modifier
) {
    var verifyStatus by remember { mutableStateOf<VerifyStatusResponse?>(null) }
    var loading by remember { mutableStateOf(true) }
    // Substrate fabric versions (best-effort — never blocks the trust page).
    var fabricVersions by remember {
        mutableStateOf<ai.ciris.mobile.shared.models.FabricVersionsResponse?>(null)
    }

    // With no AI assistant the page draws this device's own check and no level, and never asks the host for the
    // phone's platform check (Play Integrity / App Attest): that is one of the AI assistant's.
    val isNode = apiClient.isNodeMode()

    // Device attestation state (App Attest on iOS, Play Integrity on Android)
    var deviceAttestationResult by remember { mutableStateOf<DeviceAttestationResult?>(null) }
    var deviceAttestationLoading by remember { mutableStateOf(false) }

    val uriHandler = LocalUriHandler.current
    val clipboardManager = LocalClipboardManager.current

    // The page's one reader. It reads now, again while a check is waiting, and when the person asks; it ends with the
    // page. What it draws is always the last answer.
    val poll = remember {
        TrustPagePoll(
            read = { refresh -> withContext(Dispatchers.Default) { apiClient.getVerifyStatus(refresh = refresh) } },
            nodeOnly = { apiClient.isNodeMode() },
            publish = { verifyStatus = it; loading = false },
            modeKnown = { apiClient.isModeKnown() },
        )
    }
    LaunchedEffect(Unit) { poll.run() }
    val ask: (Boolean) -> Unit = { refresh ->
        loading = true
        poll.ask(refresh)
    }

    // Best-effort fetch of substrate fabric versions (does not gate the page).
    LaunchedEffect(Unit) {
        try {
            fabricVersions = apiClient.getFabricVersions()
        } catch (e: Exception) {
            PlatformLogger.d("TrustPage", "Fabric versions unavailable: ${e.message}")
        }
    }

    // Only trigger device attestation if level_pending=true (backend needs it)
    // Otherwise use the cached result from the backend. NEVER on a node: the
    // Play Integrity / App Attest flow is an AGENT/mobile concern; a fabric
    // node attests via its substrate (already reflected in verify-status).
    LaunchedEffect(verifyStatus?.levelPending, deviceAttestationCallback) {
        val needsAttestation = !isNode && verifyStatus?.levelPending == true
        if (needsAttestation && deviceAttestationCallback != null && deviceAttestationResult == null) {
            PlatformLogger.d("TrustPage", " level_pending=true, triggering device attestation...")
            deviceAttestationLoading = true
            deviceAttestationCallback.onDeviceAttestationRequested { result ->
                deviceAttestationResult = result
                deviceAttestationLoading = false
            }
        } else if (verifyStatus != null && !needsAttestation) {
            PlatformLogger.d("TrustPage", " level_pending=false, using cached attestation (level=${verifyStatus?.maxLevel})")
        }
    }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.screen_trust_security")) },
                navigationIcon = {
                    // Suppressed on compact viewports — the global 3-state
                    // overlay button in CIRISApp handles back navigation there to
                    // avoid the "back arrow + signet stacked" bug. Wider viewports
                    // (tablet/desktop) keep this arrow.
                    if (!LocalIsCompactWindow.current) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testableClickable("btn_trust_back") { onNavigateBack() }
                        ) {
                            Icon(CIRISIcons.arrowBack, contentDescription = "Back")
                        }
                    } else {
                        // Reserve the global signet/back overlay's footprint so the
                        // TopAppBar title doesn't slide underneath it on compact.
                        Spacer(Modifier.width(56.dp))
                    }
                },
                actions = {
                    IconButton(
                        onClick = { ask(true) },
                        modifier = Modifier.testableClickable("btn_trust_refresh", enabled = !loading) { ask(true) },
                        enabled = !loading
                    ) {
                        Icon(CIRISIcons.refresh, contentDescription = "Refresh")
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = modifier
                .fillMaxSize()
                .testable("state_trust_ladder", if (loading) "loading" else if (verifyStatus?.loaded == true) "populated" else "error")
                .padding(paddingValues)
                .testableVerticalScroll()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Conditional rendering based on state (no early returns!)
            when {
                loading -> {
                    LoadingCard()
                }
                verifyStatus?.loaded != true -> {
                    ErrorCard(
                        error = verifyStatus?.error ?: "Unknown error",
                        onRetry = { ask(false) }
                    )
                }
                else -> {
                    val status = verifyStatus!!

                    TrustAnswer(
                        status = status,
                        isNode = isNode,
                        deviceAttestationResult = deviceAttestationResult,
                        deviceAttestationLoading = deviceAttestationLoading,
                        onCopyDiagnostics = {
                            clipboardManager.setText(AnnotatedString(status.diagnosticInfo ?: "No diagnostics"))
                        }
                    )

                    // Substrate fabric versions (persist / edge / verify / lenscore / nodecore)
                    fabricVersions?.let { FabricVersionsCard(it) }

                    // Learn more link
                    Text(
                        text = localizedString("mobile.trust_learn_more"),
                        fontSize = 14.sp,
                        color = SemanticColors.Default.info,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier
                            .testableClickable("btn_learn_more") { uriHandler.openUri("https://ciris.ai/trust") }
                            .padding(8.dp)
                    )
                }
            }
        }
    }
}

/** An answered page. This device's software check on every install; the AI assistant's, and its level, where there is one. */
@Composable
internal fun ColumnScope.TrustAnswer(
    status: VerifyStatusResponse,
    isNode: Boolean,
    deviceAttestationResult: DeviceAttestationResult? = null,
    deviceAttestationLoading: Boolean = false,
    onCopyDiagnostics: () -> Unit = {},
) {
    SoftwareCheckCard(
        part = SoftwarePart.DEVICE,
        title = localizedString("nav.instrument.this_node"),
        check = SoftwareCheck.of(status.manifest),
    )
    if (!isNode) {
        SoftwareCheckCard(
            part = SoftwarePart.ASSISTANT,
            title = localizedString("nav.group.agent"),
            check = SoftwareCheck.ofAssistant(status),
        )
        // WE declare the level from the answer's checks; its own max_level is shown in Level Debug only. The host's
        // live device check is threaded in, so level 2 and its card say one thing.
        val ladder = TrustLadder.of(status, deviceAttestationResult, deviceAttestationLoading)
        TrustSummaryCard(status, ladder)
        TierCardsSection(status, ladder, deviceAttestationResult, deviceAttestationLoading, onCopyDiagnostics)
    }
    VersionBadges(status, isNode)
}

/** The colour a verdict is drawn in. Only a failure is red, and only a pass is green. */
private fun CheckVerdict.color(): Color = when (this) {
    CheckVerdict.PASSED -> SemanticColors.Default.success
    CheckVerdict.FAILED -> SemanticColors.Default.error
    CheckVerdict.UNSETTLED, CheckVerdict.NOT_THERE, CheckVerdict.NOT_REPORTED, CheckVerdict.NOT_AVAILABLE -> SemanticColors.Default.inactive
}

private fun CheckVerdict.mark(): String = when (this) {
    CheckVerdict.PASSED -> "✓"
    CheckVerdict.FAILED -> "✗"
    CheckVerdict.UNSETTLED, CheckVerdict.NOT_THERE -> "○"
    CheckVerdict.NOT_REPORTED, CheckVerdict.NOT_AVAILABLE -> "–"
}

/** The word for a verdict that has no value of its own to draw. */
@Composable
private fun CheckVerdict.word(): String = when (this) {
    CheckVerdict.PASSED -> "Verified"
    CheckVerdict.FAILED -> "Failed"
    CheckVerdict.UNSETTLED, CheckVerdict.NOT_THERE -> "Pending"
    CheckVerdict.NOT_REPORTED -> localizedString("mobile.trust_not_reported")
    CheckVerdict.NOT_AVAILABLE -> localizedString("mobile.trust_not_available")
}

@Composable
private fun TrustSummaryCard(status: VerifyStatusResponse, ladder: TrustLadder) {
    val (bgColor, textColor) = when (ladder.heading) {
        TrustHeading.FULL -> SemanticColors.Default.surfaceSuccess to SemanticColors.Default.onSuccess
        TrustHeading.ASSISTANT -> SemanticColors.Default.surfaceWarning to SemanticColors.Default.onWarning
        TrustHeading.ISSUES -> SemanticColors.Default.surfaceError to SemanticColors.Default.error
        TrustHeading.NOT_STARTED, TrustHeading.NOTHING_WRONG -> Color(0xFFF5F5F5) to SemanticColors.Default.inactive
    }

    Card(
        modifier = Modifier.fillMaxWidth().testable("card_trust_summary"),
        colors = CardDefaults.cardColors(containerColor = bgColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Shield with level - trust diamond icon
            Icon(CIRISIcons.diamond, contentDescription = null, modifier = Modifier.size(48.dp), tint = textColor)

            Text(
                text = localizedString("mobile.trust_level").replace("{level}", ladder.level.toString()),
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = textColor,
                modifier = Modifier.testable("txt_trust_level", ladder.level.toString())
            )

            Text(
                text = localizedString(
                    when (ladder.heading) {
                        TrustHeading.FULL -> "mobile.trust_status_full"
                        TrustHeading.ASSISTANT -> "mobile.trust_status_agent"
                        TrustHeading.NOT_STARTED -> "mobile.trust_status_pending"
                        TrustHeading.ISSUES -> "mobile.trust_status_issues"
                        TrustHeading.NOTHING_WRONG -> "mobile.trust_nothing_wrong"
                    }
                ),
                fontSize = 14.sp,
                color = textColor.copy(alpha = 0.8f),
                textAlign = TextAlign.Center,
                // The not-attempted verdict is its own state (CSD-052), so it
                // carries its own tag; the other verdicts share this line.
                modifier = if (ladder.heading == TrustHeading.NOT_STARTED) Modifier.testable("text_trust_not_attempted")
                else Modifier.testable("txt_trust_verdict", ladder.heading.name.lowercase())
            )

            // What was checked and what was not, by the numbers the cards below carry.
            listOf(
                "mobile.trust_passed" to ladder.passed,
                "mobile.trust_failed_count" to ladder.failed,
                "mobile.trust_not_checked" to ladder.notChecked,
            ).forEach { (key, levels) ->
                if (levels.isNotEmpty()) Text(
                    text = localizedString(key, "count", levels.joinToString(", ") { "L$it" }),
                    fontSize = 12.sp,
                    color = textColor.copy(alpha = 0.8f)
                )
            }

            // Timestamp badge showing when attestation was performed
            status.cachedAt?.let { timestamp ->
                Text(
                    text = localizedString("mobile.trust_last_ran").replace("{time}", formatAttestationTimestamp(timestamp)),
                    fontSize = 11.sp,
                    color = textColor.copy(alpha = 0.6f)
                )
            }

            // Expandable level debug info
            LevelDebugExpansion(status = status, ladder = ladder, textColor = textColor)
        }
    }
}

/** The versions the answer names: the AI assistant's where there is one, and CIRISVerify's when it is sent. */
@Composable
private fun VersionBadges(status: VerifyStatusResponse, isNode: Boolean) {
    val badges = trustVersionBadges(status, isNode)
    if (badges.isEmpty()) return
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        badges.forEach { (key, version) ->
            Surface(shape = RoundedCornerShape(4.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                Text(
                    text = localizedString(key, "version", version),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

/** `version` is the device's own release, so it is never drawn as CIRISVerify's: with no `verify_version`, no badge. */
internal fun trustVersionBadges(status: VerifyStatusResponse, isNode: Boolean): List<Pair<String, String>> = listOfNotNull(
    status.agentVersion?.takeIf { !isNode }?.let { "mobile.trust_agent_ver" to it },
    status.verifyVersion?.let { "mobile.trust_verify_ver" to it },
)

/**
 * Expandable debug info showing level calculation details
 */
@Composable
private fun LevelDebugExpansion(status: VerifyStatusResponse, ladder: TrustLadder, textColor: Color) {
    var expanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Tap to expand
        Row(
            modifier = Modifier
                .clickable { expanded = !expanded }
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                if (expanded) CIRISIcons.arrowDown else CIRISIcons.arrowRight,
                contentDescription = null,
                modifier = Modifier.size(10.dp),
                tint = textColor.copy(alpha = 0.6f)
            )
            Text(
                text = localizedString("mobile.trust_level_debug"),
                fontSize = 10.sp,
                color = textColor.copy(alpha = 0.6f)
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Surface(
                color = Color.White.copy(alpha = 0.5f),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.padding(top = 8.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Description text explaining attestation levels
                    Text(
                        text = localizedString("mobile.trust_level_explain"),
                        fontSize = 9.sp,
                        color = textColor.copy(alpha = 0.7f),
                        modifier = Modifier.padding(bottom = 4.dp)
                    )

                    Divider(color = textColor.copy(alpha = 0.2f), modifier = Modifier.padding(bottom = 4.dp))

                    val hosts = VerifySources.of(status)
                    val l3 = if (hosts.checked != null) {
                        "${hosts.verified}/${hosts.checked} hosts verified, ${hosts.unreachable} unreachable" +
                            if (hosts.disagree) ", DISAGREE" else ""
                    } else "${hosts.verified}/3"
                    val details = listOf(
                        "binary=${status.binarySelfCheck}, func=${status.functionSelfCheck}",
                        "env=${status.envOk}, device=${status.playIntegrityOk}, hw=${status.hardwareBacked}, type=${status.hardwareType?.take(10)}",
                        l3,
                        "module=${status.moduleIntegrityOk}, file=${status.fileIntegrityOk}",
                        "audit=${status.auditOk}, key=${status.registryKeyStatus?.take(10)}",
                    )
                    ladder.tiers.forEachIndexed { i, verdict -> LevelDebugRow("L${i + 1}", verdict, details[i]) }

                    Divider(color = textColor.copy(alpha = 0.2f), modifier = Modifier.padding(vertical = 4.dp))

                    // Calculated vs reported. `status.maxLevel` is the answer's own number, shown for diagnostics
                    // only: it must NOT drive an error color.
                    Text(
                        text = localizedString("mobile.trust_calc_debug")
                            .replace("{calc}", ladder.level.toString())
                            .replace("{api}", status.maxLevel.toString())
                            .replace("{pending}", status.levelPending.toString()),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = textColor
                    )
                }
            }
        }
    }
}

@Composable
private fun LevelDebugRow(level: String, verdict: CheckVerdict, details: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = verdict.mark(), fontSize = 10.sp, color = verdict.color())
            Text(text = level, fontSize = 10.sp, fontWeight = FontWeight.Medium)
        }
        Text(
            text = details,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
            color = SemanticColors.Default.inactive
        )
    }
}

/** An ISO 8601 UTC time for display, to the second. Anything else is drawn as it was sent. */
internal fun formatAttestationTimestamp(timestamp: String): String {
    if ("T" !in timestamp) return timestamp
    val time = timestamp.substringAfter("T").substringBefore("+").substringBefore("-").substringBefore(".").removeSuffix("Z")
    return "${timestamp.substringBefore("T")} $time UTC"
}

@Composable
private fun TierCardsSection(
    status: VerifyStatusResponse,
    ladder: TrustLadder,
    deviceAttestationResult: DeviceAttestationResult?,
    deviceAttestationLoading: Boolean,
    onCopyDiagnostics: () -> Unit
) {
    var expandedTier by remember { mutableStateOf<Int?>(null) }

    @Composable
    fun Tier(level: Int, title: String, info: String, partial: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
        val verdict = ladder.tiers[level - 1]
        ExpandableTierCard(
            level = level,
            title = title,
            verdict = verdict,
            // A level that was not reported, or cannot be checked here, has no counts to draw: it says so.
            checksInfo = if (verdict == CheckVerdict.NOT_REPORTED || verdict == CheckVerdict.NOT_AVAILABLE) verdict.word() else info,
            expanded = expandedTier == level,
            onToggle = { expandedTier = if (expandedTier == level) null else level },
            partial = partial,
            content = content
        )
    }

    Column(
        modifier = Modifier.testable("trust_tiers"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // The device's key is held by hardware when: hardware_backed=true AND key_storage_mode is HW/SE/Keychain
        val hasHardwareStorage = status.hardwareBacked && (
            status.keyStorageMode?.contains("HW", ignoreCase = true) == true ||
            status.keyStorageMode?.contains("Secure Enclave", ignoreCase = true) == true ||
            status.keyStorageMode?.contains("Keychain", ignoreCase = true) == true ||
            status.keyStorageMode?.contains("Keystore", ignoreCase = true) == true ||
            status.keyStorageMode?.contains("TPM", ignoreCase = true) == true
        )
        // Yellow for a software-held key, and for a failed function check the self-check outranks.
        Tier(1, "Binary Loaded", buildL1ChecksInfo(status, ladder), partial = !hasHardwareStorage || ladder.functions == CheckVerdict.FAILED) {
            L1Content(status, ladder)
        }
        val softwareKey = !status.hardwareBacked || status.hardwareType?.contains("Software", ignoreCase = true) == true
        Tier(2, "Environment", buildL2ChecksInfo(status, ladder), partial = softwareKey) {
            L2Content(status, ladder, deviceAttestationResult, deviceAttestationLoading)
        }
        Tier(3, "Registry Network", buildL3ChecksInfo(status, ladder)) { L3Content(status, ladder) }
        Tier(
            4,
            localizedString("mobile.trust_tier_l4_title"),
            if (ladder.code == CheckVerdict.UNSETTLED) localizedString("mobile.trust_check_incomplete") else buildL4ChecksInfo(status),
        ) { L4Content(status, ladder) }
        Tier(5, "Registry & Audit", "Key: ${ladder.registryKey.mark()} Audit: ${ladder.audit.mark()}") {
            L5Content(status, ladder, onCopyDiagnostics)
        }

        // Verify Log (expandable)
        DiagnosticsLogCard(
            diagnostics = status.diagnosticInfo,
            onCopy = onCopyDiagnostics
        )
    }
}

private fun buildL1ChecksInfo(status: VerifyStatusResponse, ladder: TrustLadder): String {
    val binLabel = if (status.targetTriple?.contains("apple-ios") == true) "__TEXT" else "Binary"
    return "$binLabel: ${ladder.binary.mark()} Func: ${ladder.functions.mark()}"
}

private fun buildL2ChecksInfo(status: VerifyStatusResponse, ladder: TrustLadder): String {
    val isIos = status.platformOs?.lowercase() in listOf("ios", "ipados") ||
        status.hardwareType?.contains("Ios", ignoreCase = true) == true
    val isAndroid = status.platformOs?.lowercase() == "android" ||
        status.hardwareType?.contains("Android", ignoreCase = true) == true
    val hwOk = status.hardwareBacked && status.hardwareType?.contains("Software", ignoreCase = true) != true
    val attestLabel = when {
        isIos -> "Attest"
        isAndroid -> "Play"
        else -> "Device"
    }
    return "Env: ${ladder.environment.mark()} HW: ${if (hwOk) "✓" else "○"} $attestLabel: ${ladder.device.mark()}"
}

private fun buildL3ChecksInfo(status: VerifyStatusResponse, ladder: TrustLadder): String {
    val hosts = VerifySources.of(status)
    val of = if (hosts.checked != null) "${hosts.checked} hosts" else "3 sources"
    return "${hosts.verified}/$of -${ladder.hosts.mark()}"
}

/** A check with no value of its own: its verdict is the value. */
@Composable
private fun DetailRow(label: String, verdict: CheckVerdict, value: String? = null) {
    val said = value?.takeIf { verdict != CheckVerdict.NOT_REPORTED } ?: verdict.word()
    DetailRow(
        label = label,
        value = said,
        ok = verdict == CheckVerdict.PASSED,
        neutral = verdict != CheckVerdict.FAILED,
    )
}

/**
 * Substrate fabric versions — each in-process cdylib crate's runtime version +
 * (pending) registry-hash trust status. Lights up the embedded-version /
 * hash-match columns as the upstream embed + registry work ships; until then
 * each component shows "pending".
 */
@Composable
private fun FabricVersionsCard(fabric: ai.ciris.mobile.shared.models.FabricVersionsResponse) {
    Card(
        modifier = Modifier.fillMaxWidth().testable("trust_fabric_card"),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = localizedString("mobile.trust_fabric_title"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            fabric.components.forEach { c ->
                Row(
                    modifier = Modifier.fillMaxWidth().testable("fabric_row_${c.name}"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = c.name.replaceFirstChar { it.uppercase() },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = if (c.loaded) (c.runtimeVersion ?: "—") else localizedString("mobile.trust_fabric_not_loaded"),
                            style = MaterialTheme.typography.bodySmall,
                            color = SemanticColors.Default.inactive,
                        )
                    }
                    // Registry hash / trust status chip
                    val (label, color) = when (c.registryHashStatus) {
                        "verified" -> localizedString("mobile.trust_fabric_verified") to SemanticColors.Default.success
                        "mismatch" -> localizedString("mobile.trust_fabric_mismatch") to SemanticColors.Default.error
                        "unavailable" -> localizedString("mobile.trust_fabric_not_loaded") to SemanticColors.Default.inactive
                        else -> localizedString("mobile.trust_fabric_pending") to SemanticColors.Default.inactive
                    }
                    Text(text = label, style = MaterialTheme.typography.bodySmall, color = color)
                }
            }
            Text(
                text = localizedString("mobile.trust_fabric_note"),
                style = MaterialTheme.typography.bodySmall,
                color = SemanticColors.Default.inactive,
            )
        }
    }
}

@Composable
private fun LoadingCard() {
    Card(
        modifier = Modifier.fillMaxWidth().testable("trust_loading"),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFF5F5F5))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CircularProgressIndicator(color = SemanticColors.Default.success)
            Text(localizedString("mobile.trust_running"), color = SemanticColors.Default.inactive)
        }
    }
}

@Composable
private fun ErrorCard(error: String, onRetry: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().testable("state_trust_ladder__error"),
        colors = CardDefaults.cardColors(containerColor = SemanticColors.Default.surfaceError)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = localizedString("mobile.trust_failed"),
                fontWeight = FontWeight.Bold,
                color = SemanticColors.Default.error
            )
            Text(
                text = error,
                fontSize = 14.sp,
                color = SemanticColors.Default.onError
            )
            Button(
                onClick = onRetry,
                modifier = Modifier.testableClickable("btn_trust_retry") { onRetry() },
                colors = ButtonDefaults.buttonColors(containerColor = SemanticColors.Default.error)
            ) {
                Text(localizedString("mobile.common_retry"))
            }
        }
    }
}

@Composable
private fun ExpandableTierCard(
    level: Int,
    title: String,
    verdict: CheckVerdict,
    checksInfo: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    partial: Boolean = false,  // Yellow/warning state (e.g., software-backed keystore)
    content: @Composable ColumnScope.() -> Unit
) {
    val levelColor = when {
        verdict == CheckVerdict.PASSED && partial -> SemanticColors.Default.warning
        else -> verdict.color()
    }

    Card(
        modifier = Modifier.fillMaxWidth().testable("row_trust_tier.$level"),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column {
            // Header (always visible)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testableClickable("item_tier_$level") { onToggle() }
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Level badge
                    Text(
                        text = "L$level",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier
                            .testableResting("chip_trust_tier_verdict.$level", verdict.name.lowercase())
                            .background(levelColor, RoundedCornerShape(4.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                    Column {
                        Text(
                            text = title,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )
                        Text(
                            text = checksInfo,
                            fontSize = 11.sp,
                            color = Color(0xFF6B7280)
                        )
                    }
                }
                // Expand icon
                Icon(
                    if (expanded) CIRISIcons.arrowDown else CIRISIcons.arrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(12.dp),
                    tint = Color(0xFF9CA3AF)
                )
            }

            // Expanded content
            if (expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testable("txt_trust_tier_detail.$level")
                        .background(Color(0xFFF9FAFB))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = content
                )
            }
        }
    }
}

private fun buildL4ChecksInfo(status: VerifyStatusResponse): String {
    // v0.9.7+: Use unified module_integrity summary when available
    val summary = status.moduleIntegritySummary
    if (summary != null) {
        val totalManifest = summary["total_manifest"] ?: 0
        val verified = summary["verified"] ?: 0
        val failed = summary["failed"] ?: 0
        // Use mobileExcludedCount (server-only files like discord, gui_static)
        val mobileExcluded = status.mobileExcludedCount ?: 0
        val expected = totalManifest - mobileExcluded

        return if (failed > 0) {
            "$verified/$expected -$failed failed"
        } else {
            "$verified/$expected files"
        }
    }

    // Legacy fallback
    val perFile = status.perFileResults ?: emptyMap()
    val manifestTotal = perFile.size.takeIf { it > 0 } ?: (status.filesChecked ?: 0)
    val mobileExcluded = status.mobileExcludedCount ?: 0
    val totalExpected = manifestTotal - mobileExcluded

    // Mobile excluded set for filtering
    val mobileExcludedSet = (status.mobileExcludedList ?: emptyList()).toSet()

    // Filesystem verified files (excluding mobile-excluded)
    val filesystemVerified = perFile.filterValues { it == "passed" }.keys.count { it !in mobileExcludedSet }

    // Chaquopy verified = Python files in manifest marked "missing" (verified via hash, not filesystem)
    val chaquopyCovered = perFile.filterValues { it == "missing" }.keys.count { path ->
        (path.endsWith(".py") || path.endsWith(".pyi")) && path !in mobileExcludedSet
    }

    // Total verified = filesystem (filtered) + Chaquopy
    val totalVerified = filesystemVerified + chaquopyCovered
    val failed = status.filesFailed ?: 0

    return if (failed > 0) {
        "$totalVerified/$totalExpected -$failed failed"
    } else {
        "$totalVerified/$totalExpected files"
    }
}

// L1 Content: Binary & Self-Verification
@Composable
private fun L1Content(status: VerifyStatusResponse, ladder: TrustLadder) {
    // Explanation dropdown
    ExplanationDropdown(
        title = "What is Binary Verification?",
        whatItDoes = "Checks that the CIRISVerify security library loaded correctly. Computes a hash of the native binary and validates that critical security functions exist.",
        whyItMatters = "Helps detect tampering with the security library itself. If the verification code is modified, other checks may not be reliable.",
        howItWorks = "The library computes a SHA-256 hash of its own binary at runtime and compares it against the expected hash from the CIRIS Registry. Also checks that exported functions like signing haven't been replaced."
    )

    Spacer(modifier = Modifier.height(8.dp))

    // Identity Key - check for hardware-backed storage
    // Ed25519 signing key is wrapped (encrypted) by HW key if: hardware_backed=true AND key_storage_mode contains "HW"
    val hasHardwareStorage = status.hardwareBacked &&
        status.keyStorageMode?.contains("HW", ignoreCase = true) == true
    val isSoftwareOnly = !hasHardwareStorage
    val keyIconText = when {
        isSoftwareOnly -> null  // Use iconVector instead
        status.hardwareBacked -> "[K]"  // Hardware-backed
        else -> "[k]"  // Unknown/software
    }
    val keyIconVector = if (isSoftwareOnly) CIRISIcons.warning else null
    val storageMode = status.keyStorageMode ?: (if (status.hardwareBacked) "Hardware-backed" else "Software")
    val displayValue = if (isSoftwareOnly) {
        "$storageMode (Software-Only)"
    } else {
        storageMode
    }
    DetailRow(
        icon = keyIconText,
        iconVector = keyIconVector,
        label = "Identity Key (Ed25519)",
        value = displayValue,
        ok = !isSoftwareOnly,
        pending = isSoftwareOnly  // Yellow/warning for software-only
    )
    if (hasHardwareStorage) {
        DetailSubtext("✓ Ed25519 key wrapped by hardware-stored AES key")
    } else if (isSoftwareOnly) {
        DetailSubtext("[!] No hardware security module - keys protected by OS only")
    }
    status.ed25519Fingerprint?.let {
        DetailSubtext("Fingerprint: ${it.take(20)}...")
    }

    // Target
    val target = status.targetTriple ?: "${status.platformArch ?: "?"}-${status.platformOs?.lowercase() ?: "?"}"
    DetailRow(icon = "[P]", label = "Registry Target", value = target, ok = true)

    // Binary self-check (iOS: __TEXT segment hash; other platforms: full binary hash)
    val isIosPlatform = status.targetTriple?.contains("apple-ios") == true
    DetailRow(if (isIosPlatform) "__TEXT Segment" else "Binary Hash", ladder.binary)
    status.binaryHash?.let { DetailSubtext("Hash: ${it.take(20)}...") }

    // Function Integrity (exported symbol verification)
    DetailRow("Function Integrity", ladder.functions)
    if (status.functionsChecked != null && status.functionsChecked > 0) {
        DetailSubtext("${status.functionsPassed ?: 0}/${status.functionsChecked} functions passed")
    }
    // Show failed functions if available
    val failedFuncs = status.functionsFailedList ?: emptyList()
    if (failedFuncs.isNotEmpty()) {
        Text(
            text = localizedString("mobile.trust_failed_functions"),
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = Color(0xFFDC2626),
            modifier = Modifier.padding(start = 8.dp, top = 4.dp)
        )
        failedFuncs.take(5).forEach { func ->
            Text(
                text = "  -$func",
                fontSize = 9.sp,
                color = Color(0xFFEF4444),
                modifier = Modifier.padding(start = 12.dp)
            )
        }
        if (failedFuncs.size > 5) {
            Text(
                text = "  ... and ${failedFuncs.size - 5} more",
                fontSize = 9.sp,
                color = Color(0xFFEF4444),
                modifier = Modifier.padding(start = 12.dp)
            )
        }
    }
}

// L2 Content: Environment & Device Attestation
@Composable
private fun L2Content(
    status: VerifyStatusResponse,
    ladder: TrustLadder,
    deviceResult: DeviceAttestationResult?,
    loading: Boolean
) {
    val isIos = status.platformOs?.lowercase() in listOf("ios", "ipados")
    // Check for TPM platform (Linux/Windows desktop)
    val isTpm = status.hardwareType?.contains("TPM", ignoreCase = true) == true ||
        status.attestationProofHardwareType?.contains("TPM", ignoreCase = true) == true

    // Explanation dropdown - platform-specific content
    val (whatItDoes, whyItMatters, howItWorks) = when {
        isTpm -> Triple(
            "Verifies TPM 2.0 hardware security module presence and generates PCR quotes for platform state attestation.",
            "TPM provides hardware-rooted trust. PCR quotes cryptographically prove the system boot state hasn't been tampered with.",
            "The TPM generates signed quotes of Platform Configuration Registers (PCRs) using its Attestation Key. The Endorsement Key certificate chains to the manufacturer."
        )
        isIos -> Triple(
            "Checks for iOS Secure Enclave and uses Apple App Attest to assess device and app integrity.",
            "Secure Enclave makes key extraction harder. App Attest helps detect modified apps, jailbroken devices, or unofficial installs.",
            "App Attest uses the Secure Enclave to generate attestations verified by Apple. Signing keys are stored in hardware-backed storage."
        )
        else -> Triple(
            "Checks for Android StrongBox/TEE and uses Google Play Integrity to assess device and app integrity.",
            "Hardware security modules make key extraction harder. Play Integrity helps detect modified apps, rooted devices, or unofficial installs.",
            "Play Integrity contacts Google's servers to check device integrity and app authenticity. Signing keys are stored in hardware-backed storage when available."
        )
    }
    ExplanationDropdown(
        title = "What is Environment Verification?",
        whatItDoes = whatItDoes,
        whyItMatters = whyItMatters,
        howItWorks = howItWorks
    )

    Spacer(modifier = Modifier.height(8.dp))

    // Platform
    DetailRow(
        icon = if (isTpm) "[PC]" else "[M]",
        label = "Platform",
        value = "${status.platformOs ?: "?"} -${status.platformArch ?: "?"}",
        ok = true
    )

    DetailRow("Environment", ladder.environment)

    // Hardware Security Module - TPM, Secure Enclave, or Android Keystore
    val isIosPlatform = status.platformOs?.lowercase() in listOf("ios", "ipados") ||
        status.hardwareType?.contains("Ios", ignoreCase = true) == true
    val isMacPlatform = status.platformOs?.lowercase() in listOf("darwin", "macos") ||
        status.hardwareType?.contains("MacOs", ignoreCase = true) == true
    val isAppleSE = isIosPlatform || isMacPlatform
    val hasHwEncryption = status.hardwareBacked && (
        status.keyStorageMode?.contains("HW", ignoreCase = true) == true ||
        status.keyStorageMode?.contains("Secure Enclave", ignoreCase = true) == true ||
        status.keyStorageMode?.contains("Keychain", ignoreCase = true) == true ||
        status.keyStorageMode?.contains("Keystore", ignoreCase = true) == true ||
        status.keyStorageMode?.contains("TPM", ignoreCase = true) == true
    )
    val keystoreLabel = when {
        isTpm -> "TPM 2.0"
        isAppleSE -> "Secure Enclave"
        else -> "Hardware Keystore"
    }
    val keystoreValue = when {
        isTpm && status.hardwareBacked -> status.hardwareType?.replace("_", " ") ?: "TPM Hardware"
        hasHwEncryption -> status.keyStorageMode ?: "Hardware-backed"
        isAppleSE && status.hardwareBacked -> "Apple SE (ECIES)"
        status.hardwareBacked -> "Hardware-backed (${status.keyStorageMode ?: "unknown"})"
        else -> "Software fallback"
    }
    DetailRow(
        label = keystoreLabel,
        value = keystoreValue,
        ok = status.hardwareBacked && (hasHwEncryption || isTpm || isAppleSE),
        pending = status.hardwareBacked && !hasHwEncryption && !isTpm && !isAppleSE
    )

    // Device/Platform Attestation: TPM Quote (desktop), App Attest (iOS), or Play Integrity (Android)
    if (isTpm) {
        // TPM attestation - PCR quote generated, but NOT verified against manufacturer revocations
        // Full remote attestation would require checking EK cert against TPM manufacturer CRLs
        DetailRow(
            label = "TPM Attestation",
            value = if (status.hardwareBacked) "PCR Quote Available" else "Not available",
            ok = status.hardwareBacked,
            pending = status.hardwareBacked  // Yellow: quote exists but not remotely verified
        )
        if (status.hardwareBacked) {
            DetailSubtext("-AK-signed PCR quote generated")
            DetailSubtext("-EK certificate retrieved")
            DetailSubtext("-Remote verification: not implemented")
        }
    } else if (TrustPlatform.of(status) == TrustPlatform.DESKTOP) {
        // No platform check exists for a desktop, so there is nothing to have failed.
        DetailRow("Device", ladder.device)
    } else {
        // Mobile attestation: App Attest (iOS) / Play Integrity (Android)
        val attestLabel = if (isIosPlatform) "App Attest" else "Play Integrity"
        if (loading) {
            DetailRow(label = attestLabel, value = "Checking...", ok = false, pending = true)
        } else {
            when (deviceResult) {
                is DeviceAttestationResult.Success -> {
                    DetailRow(
                        label = attestLabel,
                        value = if (deviceResult.verified) deviceResult.verdict else "Failed",
                        ok = deviceResult.verified
                    )
                    if (deviceResult.meetsStrongIntegrity) DetailSubtext("-Strong integrity")
                    if (deviceResult.meetsDeviceIntegrity) DetailSubtext("-Device integrity")
                    if (deviceResult.meetsBasicIntegrity) DetailSubtext("-Basic integrity")
                }
                is DeviceAttestationResult.Error -> {
                    DetailRow(label = attestLabel, value = "Error", ok = false)
                    DetailSubtext(deviceResult.message.take(80))
                }
                is DeviceAttestationResult.NotSupported -> {
                    DetailRow(label = attestLabel, value = "Not supported", ok = false, pending = true)
                }
                null -> {
                    DetailRow(attestLabel, ladder.device)
                }
            }
        }
    }
}

// L3 Content: Registry Cross-Validation
@Composable
private fun L3Content(status: VerifyStatusResponse, ladder: TrustLadder) {
    // Explanation dropdown
    ExplanationDropdown(
        title = "What is Registry Cross-Validation?",
        whatItDoes = "Contacts the CIRIS Registry through 3 independent channels (DNS US, DNS EU, and direct HTTPS) to check that your Steward Key and file hashes are registered.",
        whyItMatters = "Multiple sources reduce single points of failure. If one channel is compromised or unavailable, discrepancies may be detected. At least 2 of 3 sources must agree.",
        howItWorks = "Your Ed25519 public key fingerprint is queried via DNS TXT records in US and EU regions, plus a direct HTTPS API call. Matching responses indicate consistent registry data."
    )

    Spacer(modifier = Modifier.height(8.dp))

    val hosts = VerifySources.of(status)
    if (hosts.checked != null) {
        // Verify 21+: one row per trust-root host, as verify reports it.
        DetailRow(label = "Cross-Validation", value = trustHostsLine(hosts), ok = hosts.rootAgreed)
        status.sources.forEach { host ->
            DetailRow(
                label = host.endpoint.substringAfter("://").substringBefore('/'),
                value = localizedString(
                    when {
                        host.verified -> "mobile.trust_host_verified"
                        !host.reachable -> "mobile.trust_host_unreachable"
                        else -> "mobile.trust_host_not_verified"
                    }
                ),
                ok = host.verified,
                // Unreachable is not a failure (Eric, 2026-11-06).
                pending = !host.reachable,
            )
        }
        TrustHostsNotes(hosts)
        return
    }

    if (status.sourcesAgreeing == null || status.attestationNotRunYet) {
        DetailRow("Cross-Validation", ladder.hosts)
        return
    }

    // Registry uses 3 sources: DNS US, DNS EU, HTTPS
    val sources = 3
    val agreement = status.sourcesAgreeing ?: 0
    val isPartial = agreement == 2  // 2/3 is partial but passing

    DetailRow(
        label = "Cross-Validation",
        value = "$agreement/$sources sources agree",
        ok = agreement >= 2,  // 2/3 is passing threshold
        pending = isPartial
    )

    // Show individual source status
    DetailRow(
        label = "DNS (US)",
        value = if (status.dnsUsOk == true) "✓ Reachable" else "✗ Timeout",
        ok = status.dnsUsOk == true
    )
    DetailRow(
        label = "DNS (EU)",
        value = if (status.dnsEuOk == true) "✓ Reachable" else "✗ Timeout",
        ok = status.dnsEuOk == true
    )
    DetailRow(
        label = "HTTPS",
        value = if (status.httpsUsOk == true) "✓ Reachable" else "✗ Failed",
        ok = status.httpsUsOk == true
    )

    DetailRow(
        label = "Registry Status",
        value = when {
            agreement >= 3 -> "All sources agree"
            agreement >= 2 -> "Majority agree ($agreement/3)"
            agreement >= 1 -> "Insufficient ($agreement/3)"
            else -> "Validation pending"
        },
        ok = agreement >= 2,  // 2/3 is passing threshold
        pending = isPartial
    )
}

// L4 Content: Code Integrity
//
// v0.9.7+: Uses unified module_integrity when available (cross-validation of disk/agent/registry)
// Fallback: Legacy deconfliction logic for older CIRISVerify versions
//
// Deconfliction logic (legacy):
// 1. EXPECTED (denominator) = Registry Manifest - Mobile Exclusions
// 2. VERIFIED (numerator) = Filesystem verified + Chaquopy verified (by full path)
// 3. MISSING = Files in expected but not verified by either source
// 4. FAILED = Checksum mismatches reported by CIRISVerify
//
@Composable
private fun L4Content(status: VerifyStatusResponse, ladder: TrustLadder) {
    // v0.9.7+: Check if unified module_integrity is available
    val summary = status.moduleIntegritySummary
    if (summary != null) {
        L4ContentUnified(status, summary, ladder)
        return
    }

    // Explanation dropdown (legacy mode)
    ExplanationDropdown(
        title = "What is Code Integrity?",
        whatItDoes = "Compares file hashes against the official CIRIS Registry manifest. Checks Python code, configuration files, and dependencies.",
        whyItMatters = "Helps detect if files have been modified, added, or removed since the official release. Can reveal code injection, backdoors, or unauthorized modifications.",
        howItWorks = "Files are verified through up to 3 sources: (1) Disk - files extracted to filesystem, (2) Agent Cache - Python files loaded by Chaquopy at startup but kept in memory, not on disk, (3) Registry manifest. A file passes if ANY local source matches the registry."
    )

    Spacer(modifier = Modifier.height(8.dp))

    // Legacy fallback for older CIRISVerify versions
    val perFile = status.perFileResults ?: emptyMap()

    // === SOURCE 1: Registry Manifest ===
    val manifestTotal = perFile.size.takeIf { it > 0 } ?: (status.filesChecked ?: 0)
    val mobileExcludedCount = status.mobileExcludedCount ?: 0

    // EXPECTED = Manifest - Mobile Exclusions (denominator)
    val totalExpected = manifestTotal - mobileExcludedCount

    // === SOURCE 2: Chaquopy Hash Verified (Python files) ===
    // These are Python files validated via startup hash, not on filesystem
    val chaquopyVerifiedCount = status.pythonModulesPassed ?: 0

    // === SOURCE 3: Filesystem Verified ===
    // Files physically on disk that passed CIRISVerify check
    val filesystemVerified = perFile.filterValues { it == "passed" }.keys.toList()
    val filesystemVerifiedCount = filesystemVerified.size

    // === MOBILE EXCLUSIONS (from backend) ===
    val mobileExcludedList = status.mobileExcludedList ?: emptyList()
    val mobileExcludedSet = mobileExcludedList.toSet()
    fun isExcluded(path: String) = path in mobileExcludedSet

    // === DECONFLICTED VERIFIED (numerator) ===
    // Python files in manifest that are "missing" from filesystem = covered by chaquopy
    // But exclude mobile-excluded paths from the count
    val missingInManifest = perFile.filterValues { it == "missing" }.keys
    val pythonFilesInManifest = missingInManifest.filter { path ->
        (path.endsWith(".py") || path.endsWith(".pyi")) && !isExcluded(path)
    }
    val chaquopyCoveredFromManifest = pythonFilesInManifest.size

    // Filesystem verified (also exclude mobile-excluded)
    val filesystemVerifiedFiltered = filesystemVerified.filter { !isExcluded(it) }
    val filesystemVerifiedFilteredCount = filesystemVerifiedFiltered.size

    // Total verified = Filesystem (filtered) + Chaquopy (Python files verified via hash)
    val totalVerified = filesystemVerifiedFilteredCount + chaquopyCoveredFromManifest

    // === ACTUALLY UNVERIFIED ===
    // Files in manifest (not excluded) that are NOT verified by either source
    // = Backend's missing count MINUS the Python files we verified via Chaquopy
    val backendMissingCount = status.filesMissingCount ?: 0
    val actuallyUnverifiedCount = maxOf(0, backendMissingCount - chaquopyCoveredFromManifest)

    // Unverified list = non-Python files that are missing (Python files are covered by Chaquopy)
    val actuallyUnverifiedList = status.filesMissingList?.filter { path ->
        !path.endsWith(".py") && !path.endsWith(".pyi")
    } ?: missingInManifest.filter { path ->
        !path.endsWith(".py") && !path.endsWith(".pyi")
    }.toList()

    // === FAILED CHECKSUMS ===
    val failedFiles = perFile.filterValues { it == "failed" }.keys.toList()
    val failedCount = failedFiles.size

    // === UNREADABLE ===
    val unreadableFiles = perFile.filterValues { it == "unreadable" }.keys.toList()

    // === DISPLAY ===
    // Summary header
    DetailRow("Code Integrity", ladder.code)

    // Nothing was compared, so there is nothing to count.
    if (manifestTotal == 0) return

    // Main count: Verified / Expected
    DetailSubtext("$totalVerified / $totalExpected verified")

    // Diagnostic breakdown
    Spacer(modifier = Modifier.height(4.dp))
    DetailSubtext("  Manifest: $manifestTotal | Excluded: $mobileExcludedCount | Expected: $totalExpected")
    DetailSubtext("  Filesystem: $filesystemVerifiedCount | Chaquopy (manifest): $chaquopyCoveredFromManifest")
    DetailSubtext("  Missing Python in manifest: ${pythonFilesInManifest.size}")
    val nonPythonMissing = missingInManifest.filter { !it.endsWith(".py") && !it.endsWith(".pyi") }
    DetailSubtext("  Missing non-Python: ${nonPythonMissing.size}")

    // Breakdown
    Spacer(modifier = Modifier.height(8.dp))

    // Collapsible state
    var filesystemExpanded by remember { mutableStateOf(false) }
    var chaquopyExpanded by remember { mutableStateOf(false) }
    var missingExpanded by remember { mutableStateOf(false) }
    var excludedExpanded by remember { mutableStateOf(false) }
    var failedExpanded by remember { mutableStateOf(false) }
    var unexpectedExpanded by remember { mutableStateOf(false) }

    // 1. Filesystem Verified (non-Python files on disk)
    if (filesystemVerifiedCount > 0) {
        CollapsibleFileSection(
            title = "Filesystem Verified",
            count = filesystemVerifiedCount,
            files = filesystemVerified.take(50),
            expanded = filesystemExpanded,
            onToggle = { filesystemExpanded = !filesystemExpanded },
            titleColor = Color(0xFF059669),
            fileColor = Color(0xFF10B981)
        )
    }

    // 2. Chaquopy Hash Verified (Python files from manifest)
    if (chaquopyCoveredFromManifest > 0) {
        CollapsibleFileSection(
            title = "Chaquopy Hash Verified",
            count = chaquopyCoveredFromManifest,
            files = pythonFilesInManifest.take(50),
            expanded = chaquopyExpanded,
            onToggle = { chaquopyExpanded = !chaquopyExpanded },
            titleColor = Color(0xFF059669),
            fileColor = Color(0xFF10B981)
        )
    }

    // Show extra Python modules not in manifest (info only)
    // These are Python modules in chaquopy bundle but not in registry manifest
    // (stdlib, dependencies, etc.)
    val extraChaquopyModules = chaquopyVerifiedCount - chaquopyCoveredFromManifest
    if (extraChaquopyModules > 0) {
        DetailSubtext("  + $extraChaquopyModules extra modules (stdlib/deps, not in manifest)")
    }

    // 3. Actually Unverified (not verified by either filesystem or Chaquopy)
    if (actuallyUnverifiedCount > 0) {
        CollapsibleFileSection(
            title = "Unverified",
            count = actuallyUnverifiedCount,
            files = actuallyUnverifiedList.take(50),
            expanded = missingExpanded,
            onToggle = { missingExpanded = !missingExpanded },
            titleColor = Color(0xFFDC2626),
            fileColor = Color(0xFFEF4444)
        )
    }

    // 4. Failed Checksums (file exists but hash mismatch)
    if (failedCount > 0) {
        CollapsibleFileSection(
            title = "Checksum Mismatch",
            count = failedCount,
            files = failedFiles.take(50),
            expanded = failedExpanded,
            onToggle = { failedExpanded = !failedExpanded },
            titleColor = Color(0xFFDC2626),
            fileColor = Color(0xFFEF4444)
        )
    }

    // 5. Unreadable files
    var unreadableExpanded by remember { mutableStateOf(false) }
    if (unreadableFiles.isNotEmpty()) {
        CollapsibleFileSection(
            title = "Unreadable",
            count = unreadableFiles.size,
            files = unreadableFiles.take(50),
            expanded = unreadableExpanded,
            onToggle = { unreadableExpanded = !unreadableExpanded },
            titleColor = Color(0xFFDC2626),
            fileColor = Color(0xFFEF4444)
        )
    }

    // 6. Mobile Excluded (info - not counted in expected)
    val mobileExcluded = status.mobileExcludedList ?: emptyList()
    if (mobileExcludedCount > 0) {
        CollapsibleFileSection(
            title = "Mobile Excluded",
            count = mobileExcludedCount,
            files = mobileExcluded.take(50),
            expanded = excludedExpanded,
            onToggle = { excludedExpanded = !excludedExpanded },
            titleColor = Color(0xFF6B7280),
            fileColor = Color(0xFF9CA3AF)
        )
    }

    // 7. Unexpected Files (on device but not in manifest)
    val unexpectedFiles = status.filesUnexpectedList ?: emptyList()
    if (unexpectedFiles.isNotEmpty()) {
        CollapsibleFileSection(
            title = "Unexpected Files",
            count = unexpectedFiles.size,
            files = unexpectedFiles.take(50),
            expanded = unexpectedExpanded,
            onToggle = { unexpectedExpanded = !unexpectedExpanded },
            titleColor = Color(0xFFB45309),
            fileColor = Color(0xFF92400E)
        )
    }
}

// v0.9.7+: Unified Module Integrity Display
// Uses pre-calculated cross-validation from CIRISVerify
@Composable
private fun L4ContentUnified(status: VerifyStatusResponse, summary: Map<String, Int>, ladder: TrustLadder) {
    // Explanation dropdown
    ExplanationDropdown(
        title = "What is Code Integrity?",
        whatItDoes = "Compares file hashes against the official CIRIS Registry manifest. Checks Python code, configuration files, and dependencies.",
        whyItMatters = "Helps detect if files have been modified, added, or removed since the official release. Can reveal code injection, backdoors, or unauthorized modifications.",
        howItWorks = "Files are verified through up to 3 sources: (1) Disk - files extracted to filesystem, (2) Agent Cache - Python files loaded by Chaquopy at startup but kept in memory, not on disk, (3) Registry manifest. A file passes if ANY local source matches the registry."
    )

    Spacer(modifier = Modifier.height(8.dp))

    val totalManifest = summary["total_manifest"] ?: 0
    val verified = summary["verified"] ?: 0
    val failed = summary["failed"] ?: 0
    val missing = summary["missing"] ?: 0
    val excluded = summary["excluded"] ?: 0
    val crossValidated = summary["cross_validated"] ?: 0

    // Mobile excluded comes from status (files like discord, cli adapters not on mobile)
    val mobileExcluded = status.mobileExcludedCount ?: 0

    // Expected = manifest - mobile excluded (not general excluded which is 0)
    val expected = totalManifest - mobileExcluded
    // Remainder = files in manifest, not excluded, but not verified or failed
    val remainder = expected - verified - failed

    // Summary header
    DetailRow("Code Integrity", ladder.code)

    // Main count: Verified / Expected (excluding mobile-excluded files)
    DetailSubtext("$verified / $expected verified")

    // Diagnostic breakdown
    Spacer(modifier = Modifier.height(4.dp))
    DetailSubtext("  Manifest: $totalManifest | Mobile Excluded: $mobileExcluded | Expected: $expected")
    DetailSubtext("  Cross-validated: $crossValidated (disk = agent = registry)")
    if (failed > 0) {
        DetailSubtext("  Failed: $failed (hash mismatch)")
    }
    if (remainder > 0) {
        DetailSubtext("  Not found: $remainder (in manifest but not on device)")
    }

    // Collapsible state
    var crossValidatedExpanded by remember { mutableStateOf(false) }
    var filesystemExpanded by remember { mutableStateOf(false) }
    var agentExpanded by remember { mutableStateOf(false) }
    var diskAgentMismatchExpanded by remember { mutableStateOf(false) }
    var registryMismatchExpanded by remember { mutableStateOf(false) }
    var notOnDeviceExpanded by remember { mutableStateOf(false) }
    var unexpectedExpanded by remember { mutableStateOf(false) }
    var excludedExpanded by remember { mutableStateOf(false) }

    Spacer(modifier = Modifier.height(8.dp))

    // 1. Cross-validated (STRONGEST: disk == agent == registry)
    val crossValidatedFiles = status.crossValidatedFiles ?: emptyList()
    if (crossValidatedFiles.isNotEmpty() || crossValidated > 0) {
        CollapsibleFileSection(
            title = "✓ Fully Verified (disk = agent = registry)",
            count = crossValidated,
            files = crossValidatedFiles.take(50),
            expanded = crossValidatedExpanded,
            onToggle = { crossValidatedExpanded = !crossValidatedExpanded },
            titleColor = Color(0xFF047857),
            fileColor = Color(0xFF059669)
        )
    }

    // 2. Filesystem Verified (disk == registry, no agent hash provided)
    val filesystemVerifiedFiles = status.filesystemVerifiedFiles ?: emptyList()
    val filesystemVerifiedCount = verified - crossValidated
    if (filesystemVerifiedFiles.isNotEmpty() || filesystemVerifiedCount > 0) {
        CollapsibleFileSection(
            title = "✓ Disk Matches Registry (no agent hash)",
            count = filesystemVerifiedCount,
            files = filesystemVerifiedFiles.take(50),
            expanded = filesystemExpanded,
            onToggle = { filesystemExpanded = !filesystemExpanded },
            titleColor = Color(0xFF059669),
            fileColor = Color(0xFF10B981)
        )
    }

    // 3. Agent/Chaquopy Verified (agent == registry, not on disk)
    val agentVerifiedFiles = status.agentVerifiedFiles ?: emptyList()
    val agentVerifiedCount = summary["agent_only_verified"] ?: agentVerifiedFiles.size
    if (agentVerifiedFiles.isNotEmpty() || agentVerifiedCount > 0) {
        CollapsibleFileSection(
            title = "✓ Agent Hash Matches Registry (not on disk)",
            count = agentVerifiedCount,
            files = agentVerifiedFiles.take(50),
            expanded = agentExpanded,
            onToggle = { agentExpanded = !agentExpanded },
            titleColor = Color(0xFF059669),
            fileColor = Color(0xFF10B981)
        )
    }

    // 4. DISK/AGENT MISMATCH - RED FLAG for tampering!
    val diskAgentMismatch = status.diskAgentMismatch ?: emptyMap()
    if (diskAgentMismatch.isNotEmpty()) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testableClickable("item_disk_agent_mismatch") { diskAgentMismatchExpanded = !diskAgentMismatchExpanded }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (diskAgentMismatchExpanded) "▼" else "▶",
                    fontSize = 10.sp,
                    color = Color(0xFFDC2626)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "[!] TAMPERING: Disk != Agent Hash (${diskAgentMismatch.size}):",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFDC2626)
                )
            }
            if (diskAgentMismatchExpanded) {
                diskAgentMismatch.keys.take(20).forEach { path ->
                    Text(
                        text = "    -$path",
                        fontSize = 10.sp,
                        color = Color(0xFFEF4444),
                        fontFamily = FontFamily.Monospace
                    )
                }
                DetailSubtext("    (File changed after startup - possible tampering)")
            }
        }
    }

    // 5. Registry Mismatch (hash doesn't match official registry)
    val registryMismatch = status.registryMismatchFiles ?: emptyMap()
    if (registryMismatch.isNotEmpty()) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testableClickable("item_registry_mismatch") { registryMismatchExpanded = !registryMismatchExpanded }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (registryMismatchExpanded) "▼" else "▶",
                    fontSize = 10.sp,
                    color = Color(0xFFDC2626)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "✗ Hash ≠ Registry (modified files) (${registryMismatch.size}):",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFDC2626)
                )
            }
            if (registryMismatchExpanded) {
                registryMismatch.keys.take(20).forEach { path ->
                    Text(
                        text = "    -$path",
                        fontSize = 10.sp,
                        color = Color(0xFFEF4444),
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }

    // 6. In Manifest but Not on Device (files expected but missing)
    val filesMissingList = status.filesMissingList ?: emptyList()
    if (remainder > 0 || filesMissingList.isNotEmpty()) {
        CollapsibleFileSection(
            title = "? In Manifest but Not on Device",
            count = remainder,
            files = filesMissingList.take(50),
            expanded = notOnDeviceExpanded,
            onToggle = { notOnDeviceExpanded = !notOnDeviceExpanded },
            titleColor = Color(0xFFD97706),  // Orange/amber
            fileColor = Color(0xFFF59E0B)
        )
    }

    // 7. On Device but Not in Manifest (unexpected files)
    val filesUnexpectedList = status.filesUnexpectedList ?: emptyList()
    if (filesUnexpectedList.isNotEmpty()) {
        CollapsibleFileSection(
            title = "? On Device but Not in Manifest",
            count = filesUnexpectedList.size,
            files = filesUnexpectedList.take(50),
            expanded = unexpectedExpanded,
            onToggle = { unexpectedExpanded = !unexpectedExpanded },
            titleColor = Color(0xFFD97706),  // Orange/amber
            fileColor = Color(0xFFF59E0B)
        )
    }

    // 8. Mobile Excluded (server-only files not bundled in APK)
    val mobileExcludedCount = status.mobileExcludedCount ?: excluded
    val mobileExcludedList = status.mobileExcludedList ?: emptyList()
    if (mobileExcludedCount > 0) {
        CollapsibleFileSection(
            title = "— Server-Only (not bundled in mobile)",
            count = mobileExcludedCount,
            files = mobileExcludedList.take(50),
            expanded = excludedExpanded,
            onToggle = { excludedExpanded = !excludedExpanded },
            titleColor = Color(0xFF6B7280),
            fileColor = Color(0xFF9CA3AF)
        )
    }
}

@Composable
private fun CollapsibleFileSection(
    title: String,
    count: Int,
    files: List<String>,
    expanded: Boolean,
    onToggle: () -> Unit,
    titleColor: Color,
    fileColor: Color,
    testTag: String? = null
) {
    // Generate a test tag from title if not provided
    val tag = testTag ?: "item_file_section_${title.lowercase().replace(Regex("[^a-z0-9]+"), "_").take(30)}"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testableClickable(tag) { onToggle() }
            .padding(start = 8.dp, top = 6.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (expanded) "▼" else "▶",
            fontSize = 10.sp,
            color = titleColor
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = "$title ($count):",
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = titleColor
        )
    }

    if (expanded && files.isNotEmpty()) {
        files.forEach { file ->
            Text(
                text = "  -$file",
                fontSize = 9.sp,
                color = fileColor,
                modifier = Modifier.padding(start = 20.dp)
            )
        }
        if (count > files.size) {
            Text(
                text = "  ... and ${count - files.size} more (not fetched)",
                fontSize = 9.sp,
                color = fileColor.copy(alpha = 0.7f),
                modifier = Modifier.padding(start = 20.dp)
            )
        }
    }
}

// L5 Content: Registry & Audit
@Composable
private fun L5Content(status: VerifyStatusResponse, ladder: TrustLadder, onCopyDiagnostics: () -> Unit) {
    // Explanation dropdown
    ExplanationDropdown(
        title = "What is Registry & Audit?",
        whatItDoes = "Checks that YOUR cryptographic identity (Steward Key) is registered and active in the CIRIS Registry, and that security events are being logged to an audit trail.",
        whyItMatters = "The Steward Key identifies YOU as the human operator who purchased this agent through the Portal. This is your identity, not the agent's. The audit trail helps reveal tampering by logging attestation events.",
        howItWorks = "Your Ed25519 Steward Key is registered at purchase. The registry checks if it's active and not revoked. Attestation events are signed with your Steward Key and logged."
    )

    Spacer(modifier = Modifier.height(8.dp))

    // Registry Key
    val keyStatus = status.registryKeyStatus.orEmpty()
    DetailRow(
        label = "Registry Key",
        verdict = ladder.registryKey,
        value = keyStatus.replaceFirstChar { it.uppercase() }.takeIf { it.isNotEmpty() }
    )

    // Show full fingerprint when registry key check fails or for debugging
    status.ed25519Fingerprint?.let { fingerprint ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, top = 4.dp, bottom = 4.dp)
                .background(Color(0x10000000), shape = androidx.compose.foundation.shape.RoundedCornerShape(4.dp))
                .padding(8.dp)
        ) {
            Text(
                text = "Ed25519 Fingerprint (SHA-256):",
                fontSize = 10.sp,
                color = Color.Gray,
                fontWeight = FontWeight.Medium
            )
            SelectionContainer {
                Text(
                    text = fingerprint,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                    color = ladder.registryKey.color(),
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Text(
                text = "This hash is checked against registry.ciris.ai",
                fontSize = 8.sp,
                color = Color.Gray,
                fontStyle = FontStyle.Italic,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }

    // Show hint when at L4 and registry key not found - user can upgrade to L5.
    // Use OUR declared level (TrustLadder), not verify's removed maxLevel claim.
    if (ladder.level == 4 && keyStatus.contains("not_found", ignoreCase = true)) {
        Text(
            text = localizedString("mobile.trust_ai_setup_hint"),
            fontSize = 10.sp,
            color = Color(0xFF2563EB),
            fontStyle = FontStyle.Italic,
            modifier = Modifier.padding(start = 18.dp, top = 2.dp, bottom = 4.dp)
        )
    }

    // Audit Trail
    DetailRow("Audit Trail", ladder.audit)

    // Copy diagnostics button
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        horizontalArrangement = Arrangement.End
    ) {
        Text(
            text = localizedString("mobile.trust_copy_diagnostics"),
            fontSize = 11.sp,
            color = Color(0xFF2563EB),
            modifier = Modifier
                .testableClickable("btn_l5_copy_diagnostics") { onCopyDiagnostics() }
                .padding(4.dp)
        )
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
    ok: Boolean,
    pending: Boolean = false,
    /** Not a pass and not a failure: not reported, or not available here. */
    neutral: Boolean = false,
    icon: String? = null,
    iconVector: ImageVector? = null
) {
    val color = when {
        ok -> SemanticColors.Default.success
        pending -> SemanticColors.Default.warning
        neutral -> SemanticColors.Default.inactive
        else -> SemanticColors.Default.error
    }
    val statusIcon = when {
        ok -> CIRISIcons.check
        pending || neutral -> CIRISIcons.circle
        else -> CIRISIcons.xmark
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            when {
                iconVector != null -> Icon(iconVector, contentDescription = null, modifier = Modifier.size(12.dp), tint = Color(0xFF4B5563))
                icon != null -> Text(text = icon, fontSize = 12.sp, color = Color(0xFF4B5563))
            }
            Text(text = label, fontSize = 12.sp, color = Color(0xFF4B5563))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(statusIcon, contentDescription = null, modifier = Modifier.size(11.dp), tint = color)
            Text(
                text = value,
                fontSize = 11.sp,
                color = color,
                fontFamily = if (value.length > 20) FontFamily.Monospace else FontFamily.Default
            )
        }
    }
}

@Composable
private fun DetailSubtext(text: String) {
    Text(
        text = text,
        fontSize = 10.sp,
        fontFamily = FontFamily.Monospace,
        color = Color(0xFF9CA3AF),
        modifier = Modifier.padding(start = 18.dp)
    )
}

/**
 * Expandable explanation dropdown for each attestation tier.
 * Shows "[i] What is this?" header that expands to show detailed explanation.
 */
@Composable
private fun ExplanationDropdown(
    title: String,
    whatItDoes: String,
    whyItMatters: String,
    howItWorks: String
) {
    var expanded by remember { mutableStateOf(false) }
    // Generate a test tag from title
    val tag = "item_explanation_${title.lowercase().replace(Regex("[^a-z0-9]+"), "_").take(30)}"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
    ) {
        // Header row - clickable to expand
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testableClickable(tag) { expanded = !expanded }
                .background(Color(0xFFF0F9FF), RoundedCornerShape(6.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(CIRISIcons.info, contentDescription = null, modifier = Modifier.size(12.dp), tint = Color(0xFF0369A1))
                Text(
                    text = title,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFF0369A1)
                )
            }
            Text(
                text = if (expanded) "▼" else "▶",
                fontSize = 10.sp,
                color = Color(0xFF0369A1)
            )
        }

        // Expanded content
        if (expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFF0F9FF).copy(alpha = 0.5f), RoundedCornerShape(bottomStart = 6.dp, bottomEnd = 6.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // What it does
                Column {
                    Text(
                        text = localizedString("mobile.trust_what_checks"),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF1E40AF)
                    )
                    Text(
                        text = whatItDoes,
                        fontSize = 10.sp,
                        color = Color(0xFF374151),
                        lineHeight = 14.sp
                    )
                }

                // Why it matters
                Column {
                    Text(
                        text = localizedString("mobile.trust_why_matters"),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF1E40AF)
                    )
                    Text(
                        text = whyItMatters,
                        fontSize = 10.sp,
                        color = Color(0xFF374151),
                        lineHeight = 14.sp
                    )
                }

                // How it works
                Column {
                    Text(
                        text = localizedString("mobile.trust_how_works"),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF1E40AF)
                    )
                    Text(
                        text = howItWorks,
                        fontSize = 10.sp,
                        color = Color(0xFF374151),
                        lineHeight = 14.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun DiagnosticsLogCard(
    diagnostics: String?,
    onCopy: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Card(modifier = Modifier.fillMaxWidth().testable("card_trust_log")) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testableClickable("item_diagnostics_log") { expanded = !expanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(if (expanded) CIRISIcons.arrowDown else CIRISIcons.play, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(
                        text = "Verify Log",
                        fontWeight = FontWeight.Medium
                    )
                }
                TextButton(
                    onClick = onCopy,
                    modifier = Modifier.testableClickable("btn_copy_diagnostics", enabled = !diagnostics.isNullOrEmpty()) { onCopy() },
                    enabled = !diagnostics.isNullOrEmpty()
                ) {
                    Text(localizedString("mobile.common_copy"))
                }
            }

            if (expanded) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    color = Color(0xFF1F2937),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.testable("txt_trust_log_text")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                    ) {
                        // Check for null, empty, or literal "null" string
                        val hasContent = !diagnostics.isNullOrEmpty() && diagnostics != "null"
                        if (!hasContent) {
                            Text(
                                text = localizedString("mobile.trust_not_reported"),
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFF9CA3AF)
                            )
                        } else {
                            // Split into lines and display with proper formatting
                            diagnostics!!.lines().forEach { line ->
                                val color = when {
                                    line.startsWith("===") -> Color(0xFF60A5FA) // Section headers
                                    line.contains("PASS") || line.contains("✓") -> Color(0xFF34D399)
                                    line.contains("FAIL") || line.contains("✗") -> Color(0xFFF87171)
                                    line.contains("WARN") || line.contains("○") -> Color(0xFFFBBF24)
                                    line.contains(":") -> Color(0xFFE5E7EB) // Key-value lines
                                    else -> Color(0xFF9CA3AF)
                                }
                                Text(
                                    text = line,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = color
                                )
                            }
                        }
                    }
                }
                Text(
                    text = localizedString("mobile.trust_log_desc"),
                    fontSize = 10.sp,
                    color = Color(0xFF9CA3AF),
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}


/** "1 of 3 trust-root hosts verified": the count, never "fully trusted" (Eric, 2026-11-06). */
@Composable
private fun trustHostsLine(hosts: VerifySources): String = localizedString(
    "mobile.trust_hosts_verified",
    mapOf("verified" to hosts.verified.toString(), "checked" to (hosts.checked ?: 0).toString()),
)

/** The unreachable count, and equivocation, which always reads as serious. */
@Composable
private fun TrustHostsNotes(hosts: VerifySources) {
    if (hosts.unreachable > 0) {
        Text(
            localizedString("mobile.trust_hosts_unreachable", "count", hosts.unreachable.toString()),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testable("txt_trust_hosts_unreachable", hosts.unreachable.toString()),
        )
    }
    if (hosts.disagree) {
        Text(
            localizedString("mobile.trust_hosts_disagree"),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testable("txt_trust_hosts_disagree"),
        )
    }
}
