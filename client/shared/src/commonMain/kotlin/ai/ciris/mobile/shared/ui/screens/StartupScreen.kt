package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.ui.primitives.readOr
import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.localization.drawn
import ai.ciris.mobile.shared.localization.currentLanguageInfo
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.viewmodels.SUPPORTED_LANGUAGES
import kotlinx.coroutines.delay
import ai.ciris.mobile.shared.platform.getDeviceDebugInfo
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.components.CIRISSignet
import ai.ciris.mobile.shared.ui.theme.CIRISColors
import ai.ciris.mobile.shared.viewmodels.NodeWait
import ai.ciris.mobile.shared.viewmodels.StartupError
import ai.ciris.mobile.shared.viewmodels.StartupErrorText
import ai.ciris.mobile.shared.viewmodels.StartupPhase
import ai.ciris.mobile.shared.viewmodels.StartupViewModel
import ai.ciris.mobile.shared.viewmodels.localizedText
import ai.ciris.mobile.shared.ui.primitives.CirisButton
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.STEP_READING_WIDTH
import ai.ciris.mobile.shared.ui.primitives.SchoolBand
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.theme.CirisShape
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import androidx.compose.ui.draw.clip
import ai.ciris.mobile.shared.ui.components.DebugLogsBlock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.ciris.mobile.shared.platform.testableVerticalScroll

/**
 * CIRIS startup screen with CIRIS signet, prep lights, and service lights
 * EXACTLY matches android/app/.../MainActivity.kt splash screen
 *
 * Shows:
 * - CIRIS signet logo (100dp, teal #419CA0)
 * - Phase indicator (10 phases: INITIALIZING -> READY)
 * - Elapsed time counter
 * - 6 prep lights for pydantic/native lib setup (12dp)
 * - Prep label showing progress (e.g., "Preparing Environment... 3/6")
 * - 22 service lights (2 rows of 11, 16dp each)
 * - Service count (e.g., "18/22 services online")
 * - Status messages during startup
 * - Error message with retry button (if any)
 *
 * Colors match Android exactly:
 * - Background: 0xFF1a1a2e (dark navy)
 * - Signet tint: 0xFF419CA0 (teal)
 * - Light off: 0xFF2a2a3e (dark gray)
 * - Light on: 0xFF00d4ff (cyan)
 * - Error: 0xFFff4444 (red)
 */
@Composable
fun StartupScreen(
    viewModel: StartupViewModel,
    modifier: Modifier = Modifier,
    afterSetup: Boolean = false,
) {
    // The pass after the wizard has its own look, until it fails: a failure is drawn, and retried, as a launch's.
    if (afterSetup) {
        val failed by viewModel.errorMessage.collectAsState()
        if (failed == null) {
            AfterSetupHold(viewModel = viewModel, modifier = modifier)
            return
        }
    }
    // A cold start is drawn on navy whatever the ground is, so the bars' icons are light while it is up.
    ai.ciris.mobile.shared.platform.SystemBarIcons(darkGround = true)
    val phase by viewModel.phase.collectAsState()
    val askingOwner by viewModel.askingOwner.collectAsState()
    val servicesOnline by viewModel.servicesOnline.collectAsState()
    val totalServices by viewModel.totalServices.collectAsState()
    val startedServiceSlots by viewModel.startedServiceSlots.collectAsState()
    // The heading and the status line, from ONE value: they read one state (StartupViewModel.line).
    val line by viewModel.line.collectAsState()
    val errorMessage by viewModel.errorMessage.collectAsState()
    val startupError by viewModel.startupError.collectAsState()
    val elapsedSeconds by viewModel.elapsedSeconds.collectAsState()
    val prepStepsCompleted by viewModel.prepStepsCompleted.collectAsState()
    val verifyStepsCompleted by viewModel.verifyStepsCompleted.collectAsState()
    val hasError by viewModel.hasError.collectAsState()
    val consolidatorStatus by viewModel.consolidatorStatus.collectAsState()
    // The node-vs-agent gate. In NODE mode there is no cognitive brain, so the 22
    // agent service lights do not apply — hide that row. AGENT (or not-yet-probed)
    // keeps the current 22-light behavior. Verify/prep/boot steps apply to both.
    val clientMode by viewModel.clientMode.collectAsState()
    // The lights are for a start. Over a backend that was already serving
    // (CIRISClient#459) this launch counted none, so no lights row is drawn:
    // the phase word, the elapsed time and the status line remain.
    val lightsSkipped by viewModel.lightsSkipped.collectAsState()
    val showLights = !lightsSkipped
    val showServiceLights = showLights && clientMode?.isNode != true
    val nodeWait by viewModel.nodeWait.collectAsState()
    val brainWait by viewModel.brainWait.collectAsState()
    // An error that says nothing answered ends when something does, without a press.
    val unanswered = errorMessage != null || nodeWait is NodeWait.TimedOut
    LaunchedEffect(unanswered) {
        val pace = ai.ciris.mobile.shared.platform.PollPace()
        while (unanswered) {
            pace.pause(2_000)
            if (viewModel.retryIfAnswering()) break
        }
    }

    // Language rotation for startup screen when no explicit language selection
    val localization = LocalLocalization.current
    val hasExplicitLanguage = localization?.hasExplicitLanguageSelection.readOr(true)
    var rotationLanguageIndex by remember { mutableStateOf(0) }

    // Get current language info (reactive - updates when language changes)
    val currentLangInfo = currentLanguageInfo()

    // Track if languages are preloaded for rotation
    var languagesPreloaded by remember { mutableStateOf(false) }

    // Preload all languages for smooth rotation on first launch
    LaunchedEffect(Unit) {
        localization?.preloadLanguages(SUPPORTED_LANGUAGES.map { it.code })
        languagesPreloaded = true
    }

    // Rotate through languages every 2.5 seconds while startup is running (a
    // visual effect). It stops the moment startup settles, ERROR included: the
    // failure, Retry and the logs block are read in the user's own language. So is Help, while it lies over this page.
    val helpOpen = LocalHelpOpen.current
    LaunchedEffect(languagesPreloaded, phase, helpOpen) {
        val shouldRotate = languagesPreloaded && !phase.settled && !helpOpen
        if (shouldRotate) {
            while (true) {
                // Each turn re-renders the whole splash in another language: not in the background.
                ai.ciris.mobile.shared.platform.AppVisibility.awaitAwake()
                delay(2500)
                rotationLanguageIndex = (rotationLanguageIndex + 1) % SUPPORTED_LANGUAGES.size
                val nextLang = SUPPORTED_LANGUAGES[rotationLanguageIndex]
                localization?.setTemporaryLanguage(nextLang.code)
            }
        }
    }

    // Back to the user's language once startup settles (ready, setup, or failed)
    LaunchedEffect(phase, helpOpen) {
        if (phase.settled || helpOpen) {
            localization?.resetToPersistedLanguage()
        }
    }

    // Auto-start CIRIS on mount
    LaunchedEffect(Unit) {
        if (phase == StartupPhase.INITIALIZING) {
            viewModel.startCIRIS()
        }
    }

    // Log light animation state changes
    LaunchedEffect(prepStepsCompleted) {
        PlatformLogger.i("StartupScreen", "[LIGHTS] Prep: $prepStepsCompleted/${StartupViewModel.TOTAL_PREP_STEPS}")
    }
    LaunchedEffect(verifyStepsCompleted) {
        PlatformLogger.i("StartupScreen", "[LIGHTS] Verify: $verifyStepsCompleted/${StartupViewModel.TOTAL_VERIFY_STEPS}")
    }
    LaunchedEffect(servicesOnline, startedServiceSlots) {
        PlatformLogger.i("StartupScreen", "[LIGHTS] Services: $servicesOnline/$totalServices, slots=${startedServiceSlots.sorted()}")
    }
    LaunchedEffect(phase) {
        PlatformLogger.i("StartupScreen", "[PHASE] $phase (${phase.displayName})")
    }

    Surface(
        // IN THE TREE, WITH NOTHING TO PRESS. Every other screen has a tagged
        // control, so "/tree is empty" meant "nothing composed". Startup had
        // none, and a harness reading the empty tree reported an app that
        // never rendered while the screenshot showed the lights counting up.
        modifier = modifier.fillMaxSize().testable("screen_startup"),
        color = CIRISColors.BackgroundDark
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .testable("state_startup_runtime", runtimeState(phase, startupError))
                .testableVerticalScroll()
                .padding(24.dp),  // 24dp padding to match Android
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(0.dp, Alignment.CenterVertically)
        ) {
            // CIRIS Signet Logo (100dp like Android)
            CIRISSignet(
                modifier = Modifier
                    .size(100.dp)
                    .padding(bottom = 16.dp),
                tintColor = CIRISColors.SignetTeal
            )

            SetupState(askingOwner, startupError)

            // Phase indicator: the phase the status line below was said under, never a second source.
            val phaseWord = localizedString(line.phase.wordKey)
            Text(
                text = phaseWord,
                fontSize = 12.sp,
                fontWeight = FontWeight.Normal,
                color = when (line.phase) {
                    StartupPhase.FIRST_RUN_SETUP -> CIRISColors.WarningYellow
                    StartupPhase.READY -> CIRISColors.SuccessGreen
                    StartupPhase.ERROR -> CIRISColors.ErrorRed
                    else -> CIRISColors.SignetTeal
                },
                letterSpacing = 0.15.sp,
                modifier = Modifier.padding(bottom = 8.dp).testable("txt_startup_phase", phaseWord)
            )

            // Elapsed time (positioned right after phase like Android)
            Text(
                text = "${elapsedSeconds}.0s",
                fontSize = 10.sp,
                color = CIRISColors.TextDim,
                modifier = Modifier.padding(bottom = 24.dp).testable("txt_startup_elapsed", "${elapsedSeconds}.0s")
            )

            // Each lights row is there once the runtime has reported a step of it: a platform that reports none, or a
            // start that printed none, has no row, and a count nobody made is never drawn (CSD-080 section 2.2, L4).
            // Prep lights row (6 lights for pydantic/native lib setup)
            if (showLights && prepStepsCompleted > 0) {
                PrepLightsRow(
                    prepStepsCompleted = prepStepsCompleted,
                    hasError = hasError,
                    modifier = Modifier.padding(bottom = 8.dp)
                        .testable("stat_startup_prep", "$prepStepsCompleted/${StartupViewModel.TOTAL_PREP_STEPS}")
                )
                Text(
                    text = if (prepStepsCompleted >= StartupViewModel.TOTAL_PREP_STEPS) {
                        localizedString("mobile.startup_environment_ready")
                    } else {
                        localizedString(
                            "mobile.startup_preparing_progress",
                            mapOf(
                                "current" to prepStepsCompleted.toString(),
                                "total" to StartupViewModel.TOTAL_PREP_STEPS.toString()
                            )
                        )
                    },
                    fontSize = 10.sp,
                    color = if (prepStepsCompleted >= StartupViewModel.TOTAL_PREP_STEPS) {
                        CIRISColors.SuccessGreen
                    } else {
                        CIRISColors.TextDim
                    },
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }

            // Show current language indicator during startup (always rotating)
            if (!phase.settled) {
                Text(
                    text = currentLangInfo.nativeName,
                    fontSize = 9.sp,
                    color = CIRISColors.SignetTeal.copy(alpha = 0.7f),
                    modifier = Modifier.padding(top = 2.dp, bottom = 16.dp)
                        .testable("txt_startup_language", currentLangInfo.nativeName)
                )
            }

            // Verify lights row (11 steps: Phase 1 = 5, Phase 2 = 6)
            // Shown between the prep steps and the services
            if (showLights && verifyStepsCompleted > 0) {
                VerifyLightsRow(
                    verifyStepsCompleted = verifyStepsCompleted,
                    hasError = hasError,
                    modifier = Modifier.padding(bottom = 8.dp)
                        .testable("stat_startup_verify", "$verifyStepsCompleted/${StartupViewModel.TOTAL_VERIFY_STEPS}")
                )

                // Verify label
                val verifyText = when {
                    verifyStepsCompleted >= StartupViewModel.TOTAL_VERIFY_STEPS ->
                        localizedString("mobile.startup_attestation_complete")
                    else ->
                        localizedString(
                            "mobile.startup_attestation_progress",
                            mapOf(
                                "current" to verifyStepsCompleted.toString(),
                                "total" to StartupViewModel.TOTAL_VERIFY_STEPS.toString()
                            )
                        )
                }
                Text(
                    text = verifyText,
                    fontSize = 10.sp,
                    color = when {
                        verifyStepsCompleted >= StartupViewModel.TOTAL_VERIFY_STEPS -> CIRISColors.SuccessGreen
                        else -> CIRISColors.TextDim
                    },
                    modifier = Modifier.padding(bottom = 16.dp)
                )
            }

            // Service lights apply ONLY to an AGENT (the 22 cognitive services). A
            // bare NODE has no cognitive brain, so the label + grid are omitted in
            // NODE mode — the verify/prep/boot steps above still apply to a node.
            if (showServiceLights && servicesOnline > 0) {
                // Services label (above the service lights)
                Text(
                    text = localizedString("mobile.startup_services"),
                    fontSize = 10.sp,
                    color = CIRISColors.TextDim,
                    modifier = Modifier.padding(bottom = 4.dp)
                )

                // Service lights grid (one light for each service) - each light = specific service slot
                ServiceLightsGrid(
                    startedServiceSlots = startedServiceSlots,
                    totalServices = totalServices,
                    hasError = hasError,
                    modifier = Modifier.padding(bottom = 32.dp)
                        .testable("stat_startup_services", "$servicesOnline/$totalServices")
                )
            }

            // Status message (main status text like Android) - selectable for debugging
            val statusLine = line.words.drawn()
            SelectionContainer {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = statusLine,
                        fontSize = 14.sp,
                        color = CIRISColors.TextTertiary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(bottom = 8.dp).testable("txt_startup_status", statusLine)
                    )

                    // Current service name (shown during startup, cyan colored).
                    // Agent-only — a bare node has no cognitive service count.
                    if (showServiceLights && servicesOnline > 0 && servicesOnline < totalServices) {
                        Text(
                            text = localizedString(
                                "mobile.startup_services_count",
                                mapOf("online" to servicesOnline.toString(), "total" to totalServices.toString())
                            ),
                            fontSize = 12.sp,
                            color = CIRISColors.AccentCyan
                        )
                    }

                    // Consolidator status indicator
                    consolidatorStatus?.let { status ->
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "📊 $status",
                            fontSize = 10.sp,
                            color = CIRISColors.WarningYellow.copy(alpha = 0.9f)
                        )
                    }
                }
            }

            // Waiting for, or given up on, THIS device's node (CIRISClient#149).
            NodeWaitBlock(nodeWait = nodeWait, onRetry = viewModel::retryNodeWait)
            // Waiting for, or given up on, the gate probe Setup holds on (CIRISClient#149).
            BrainWaitBlock(brainWait = brainWait, onRetry = viewModel::retryBrainProbe)

            // Error section with debug info (appears on error)
            // Retry button is shown FIRST (above the fold), then error details below
            errorMessage?.let { error ->
                Spacer(Modifier.height(16.dp))

                // Why, in the user's language. What the runtime or the device said itself ([error]) is in the logs below.
                val failure = startupError ?: StartupError.Raw(error)
                val explained = failure.localizedText()
                val reason = reasonText(failure, explained)

                // Error title and retry button - always visible above the fold
                explained.titleKey?.let { title ->
                    Text(
                        text = localizedString(title),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = CIRISColors.ErrorRed,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }

                SelectionContainer {
                    Text(
                        text = reason,
                        fontSize = 12.sp,
                        color = CIRISColors.TextSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .padding(bottom = if (explained.hintKey != null) 8.dp else 16.dp)
                            .testable("txt_startup_error_reason", reason),
                    )
                }
                explained.hintKey?.let { hint ->
                    Text(
                        text = localizedString(hint),
                        fontSize = 12.sp,
                        color = CIRISColors.TextSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(bottom = 16.dp).testable("txt_startup_error_hint"),
                    )
                }

                // Retry button - immediately visible
                Button(
                    onClick = { viewModel.retry() },
                    modifier = Modifier.testableClickable("btn_startup_retry") { viewModel.retry() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CIRISColors.SignetTeal
                    )
                ) {
                    Text(localizedString("mobile.startup_retry"), color = Color.White)
                }

                Spacer(Modifier.height(24.dp))

                // Debug info box - scrollable details below the fold
                SelectionContainer {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                color = CIRISColors.ErrorRed.copy(alpha = 0.1f),
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp)
                            )
                            .padding(16.dp),
                        horizontalAlignment = Alignment.Start
                    ) {
                        // Debug info section
                        Text(
                            text = localizedString("mobile.startup_debug_info"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = CIRISColors.TextTertiary,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )

                        // Was a bare getDeviceDebugInfo() line: device string only — no
                        // version, no build, no logs, and no route off the phone, so a user
                        // could read it and then only retype it.
                        //
                        // Now the shared block, so this screen reports the same environment
                        // in the same words as login and interact, and offers both routes out.
                        DebugLogsBlock(
                            extra = buildMap {
                                put("screen", "startup")
                                put("error (full)", error)
                                (failure as? StartupError.Fatal)?.let {
                                    put("fatal code", it.code.code + " " + it.code.params.entries.joinToString(" ") { (k, v) -> "$k=$v" })
                                }
                            },
                            modifier = Modifier.padding(bottom = 12.dp),
                        )

                        // Help text
                        Text(
                            text = localizedString("mobile.startup_report_hint"),
                            fontSize = 10.sp,
                            color = CIRISColors.TextDim,
                            textAlign = TextAlign.Start
                        )
                    }
                }
            }

            HelpLink(modifier = Modifier.padding(top = 16.dp), color = CIRISColors.SignetTeal)
        }
    }
}

/**
 * The pass after the wizard (CSD-080 §2.2, "After the wizard"), drawn as the wizard's last step carried on: the
 * band at the top of first run, the wizard's own words for the moment Apply is done (`mobile.setup_apply_title_done`,
 * `mobile.setup_apply_done`; Apply leaves the moment it is done, so the wizard itself shows them for a frame at
 * most), and under them the app's loading mark, with the same wait blocks as a launch. The status line joins the
 * mark once the pass has run for [HOLD_LINE_AFTER_MS]: a pass that ends sooner (the usual one, a second or two of
 * checks whose lines are a log's) is not narrated, and a long one (the 240 s rebind of `reconfiguring`) says what it
 * waits for.
 *
 * It is drawn on the person's ground, as the wizard before it and the shell after it are. The navy, the phase word,
 * the elapsed time and the lights are a cold start's: the navy continues the platform's launch window, and the
 * lights count a start this pass is not. The language is the person's: the launch's rotation through the languages is
 * not run here.
 */
@Composable
private fun AfterSetupHold(viewModel: StartupViewModel, modifier: Modifier) {
    val line by viewModel.line.collectAsState()
    val askingOwner by viewModel.askingOwner.collectAsState()
    val nodeWait by viewModel.nodeWait.collectAsState()
    val brainWait by viewModel.brainWait.collectAsState()
    val phase by viewModel.phase.collectAsState()
    val startupError by viewModel.startupError.collectAsState()
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(HOLD_LINE_AFTER_MS)
        slow = true
    }
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(t.ground)
            .testable("screen_startup")
            .testableVerticalScroll(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SetupState(askingOwner, startupError)
        SchoolBand()
        // The step's reading column, at the place StepFlow puts a step's title under the band.
        Column(
            Modifier
                .widthIn(max = STEP_READING_WIDTH)
                .fillMaxWidth()
                .testable("state_startup_runtime", runtimeState(phase, startupError))
                .padding(horizontal = 24.dp)
                .padding(top = 8.dp, bottom = 48.dp),
        ) {
            Text(localizedString("mobile.setup_apply_title_done"), style = type.display, color = t.ink)
            Spacer(Modifier.height(12.dp))
            Text(
                localizedString("mobile.setup_apply_done"),
                style = type.body.copy(fontSize = type.body.fontSize * 1.08f),
                color = t.dim,
            )
            Spacer(Modifier.height(32.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(color = t.brand, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                val status = line.words.drawn()
                if (slow) Text(status, style = type.body, color = t.mute, modifier = Modifier.testable("txt_startup_status", status))
            }
            NodeWaitBlock(nodeWait = nodeWait, onRetry = viewModel::retryNodeWait)
            BrainWaitBlock(brainWait = brainWait, onRetry = viewModel::retryBrainProbe)
            HelpLink(Modifier.padding(top = 16.dp))
        }
    }
}

/**
 * The start as the `state_startup_runtime` tag says it. A cause the AI assistant named is its own refusal. A launch
 * that stops at the question after the start ([SetupState]) has a runtime that is up.
 */
private fun runtimeState(phase: StartupPhase, error: StartupError?): String = when {
    error?.ofSetup == true -> "populated"
    phase == StartupPhase.ERROR -> if (error is StartupError.Fatal) "refused" else "error"
    phase.settled -> "populated"
    phase == StartupPhase.INITIALIZING -> "idle"
    else -> "loading_known"
}

/** How long the pass after the wizard runs before its status line is drawn ([AfterSetupHold]). */
private const val HOLD_LINE_AFTER_MS = 4_000L

/**
 * Whether this device has an owner, as the launch asks it (CSD-080 section 2.2, `setup`): out, unanswered or refused.
 * The words are the status line while it is out and the error block after; like the waits' markers this draws nothing.
 */
@Composable
private fun SetupState(asking: Boolean, error: StartupError?) {
    val stopped = error?.takeIf { it.ofSetup }
    val word = when {
        stopped is StartupError.OwnerRefused -> "refused"
        stopped != null -> "error"
        asking -> "loading"
        else -> return
    }
    Box(Modifier.testable(StartupSetupTags.STATE, word))
    if (word == "refused") Box(Modifier.testable(StartupSetupTags.REFUSED, localizedString(stopped!!.localizedText().key)))
}

/**
 * The reason in the error block, in the language of the moment. A CIRIS that did not come back after a reset is said
 * with the last lines the app kept of it, as they are, or with what to do (CSD-039).
 */
@Composable
private fun reasonText(error: StartupError, words: StartupErrorText): String {
    val reason = localizedString(words.key, words.params)
    val said = (error as? StartupError.NotBackAfterReset)?.said ?: return reason
    return listOfNotNull(
        reason,
        said.tail.takeIf { it.isNotEmpty() }?.let { localizedString("mobile.data_check_not_back_output") + "\n" + it.joinToString("\n") },
        said.hint?.let { localizedString(it) },
        said.detail,
    ).joinToString("\n\n")
}

/** Test tags for the question whether this device has an owner. */
object StartupSetupTags {
    /** Its state, `loading`, `error` or `refused`: there while it is asked and while an error it left is drawn. */
    const val STATE = "state_startup_setup"
    /** There where the device's node refused it, with the reason as its text. */
    const val REFUSED = "state_startup_setup__refused"
}

/** Test tags for the node wait (CIRISClient#149). */
object StartupNodeTags {
    /** The wait's state, `loading` or `error`: there while it waits and once it has given up. */
    const val STATE = "state_startup_node"
    /** While waiting: carries the "Waiting for the node to start" line as text. */
    const val WAITING = "startup_waiting_node"
    /** Past the deadline: the error StateBlock. */
    const val UNREACHABLE = "startup_node_unreachable"
    /** Its Retry. */
    const val RETRY = "btn_startup_node_retry"
}

/** Test tags for the gate-probe wait that Setup holds on (CIRISClient#149). */
object StartupBrainTags {
    /** The wait's state, `loading` or `error`: there while it waits and once it has given up. */
    const val STATE = "state_startup_brain"
    /** While waiting: the visible "checking whether this node has an agent" line. */
    const val WAITING = "startup_waiting_brain"
    /** Past the deadline: the error StateBlock. */
    const val UNREACHABLE = "startup_brain_unreachable"
    /** Its Retry. */
    const val RETRY = "btn_startup_brain_retry"
}

/** The tags one startup wait renders with. */
internal class StartupWaitTags(
    val waiting: String,
    val unreachable: String,
    val retry: String,
    val state: String? = null,
)

/**
 * The node wait on the splash (CIRISClient#149). Its waiting words are already
 * the splash's status line, so the waiting marker only puts them on `/tree`.
 *
 * The strings are resolved here as literal calls, not as keys stored in a
 * table, so `check_localization_sync.py`'s reference-coverage can see them.
 */
@Composable
internal fun NodeWaitBlock(nodeWait: NodeWait, onRetry: () -> Unit) =
    StartupWaitBlock(
        state = nodeWait,
        tags = StartupWaitTags(StartupNodeTags.WAITING, StartupNodeTags.UNREACHABLE, StartupNodeTags.RETRY, StartupNodeTags.STATE),
        drawWaitingLine = false,
        waiting = { s -> localizedString("mobile.startup_waiting_node", mapOf("seconds" to s)) },
        title = { localizedString("mobile.startup_node_unreachable_title") },
        body = { url, s -> localizedString("mobile.startup_node_unreachable_body", mapOf("url" to url, "seconds" to s)) },
        onRetry = onRetry,
    )

/**
 * The gate-probe wait on the splash, which Setup's hold shows (CIRISClient#149).
 * It runs beside the first-run check, which owns the status line, so it draws
 * its own waiting line.
 */
@Composable
internal fun BrainWaitBlock(brainWait: NodeWait, onRetry: () -> Unit) =
    StartupWaitBlock(
        state = brainWait,
        tags = StartupWaitTags(StartupBrainTags.WAITING, StartupBrainTags.UNREACHABLE, StartupBrainTags.RETRY, StartupBrainTags.STATE),
        drawWaitingLine = true,
        waiting = { s -> localizedString("mobile.startup_waiting_brain", mapOf("seconds" to s)) },
        title = { localizedString("mobile.startup_brain_unreachable_title") },
        body = { url, s -> localizedString("mobile.startup_brain_unreachable_body", mapOf("url" to url, "seconds" to s)) },
        onRetry = onRetry,
    )

/**
 * One startup wait on the splash (CIRISClient#149).
 *
 * WAITING is a drivable line that carries the words, so a harness can tell
 * "still waiting for X" apart from a splash that has stopped. TIMED OUT is the
 * locked-spec error state: it names what was asked and, when there is one, the
 * last failure, and it has a Retry. Both sit on a raised card so they read on
 * the splash's dark field whichever ground the theme resolves.
 */
@Composable
internal fun StartupWaitBlock(
    state: NodeWait,
    tags: StartupWaitTags,
    drawWaitingLine: Boolean,
    waiting: @Composable (seconds: String) -> String,
    title: @Composable () -> String,
    body: @Composable (url: String, seconds: String) -> String,
    onRetry: () -> Unit,
) {
    val t = CirisTheme.tokens
    // The state's name for `/tree`; like the waiting marker below, it draws nothing.
    if (tags.state != null && state != NodeWait.Idle) {
        Box(Modifier.testable(tags.state, if (state is NodeWait.TimedOut) "error" else "loading"))
    }
    when (state) {
        NodeWait.Idle -> Unit
        is NodeWait.Waiting -> {
            val line = waiting(state.elapsedSeconds.toString())
            if (drawWaitingLine) {
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier
                        .clip(CirisShape.card)
                        .background(t.raised)
                        .testable(tags.waiting, line)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(line, style = CirisTheme.type.body, color = t.dim, textAlign = TextAlign.Center)
                }
            } else {
                Box(Modifier.testable(tags.waiting, line))
            }
        }
        is NodeWait.TimedOut -> {
            Spacer(Modifier.height(16.dp))
            Box(Modifier.widthIn(max = 480.dp).clip(CirisShape.card).background(t.raised)) {
                StateBlock(
                    ListState.Error(
                        title = title(),
                        body = body(state.nodeUrl, state.waitedSeconds.toString()),
                        detail = if (state.assistantSilent) localizedString("proxy.agent_not_answering") else state.detail,
                    ),
                    tag = tags.unreachable,
                    action = {
                        CirisButton(
                            label = localizedString("mobile.startup_retry"),
                            tag = tags.retry,
                            onClick = onRetry,
                        )
                    },
                )
            }
        }
    }
}

/**
 * Row of 6 prep lights for pydantic/native lib setup
 * Matches android/app/.../MainActivity.kt prep lights
 */
@Composable
private fun PrepLightsRow(
    prepStepsCompleted: Int,
    hasError: Boolean,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        repeat(StartupViewModel.TOTAL_PREP_STEPS) { index ->
            PrepLight(
                isOn = (index + 1) <= prepStepsCompleted,
                hasError = hasError && (index + 1) <= prepStepsCompleted
            )
        }
    }
}

/**
 * Verify lights row (11 lights for CIRISVerify attestation)
 * Phase 1: 5 steps (parallel manifest fetch + validation)
 * Phase 2: 6 steps (sequential integrity checks)
 *
 * Visual grouping: [5 lights] | [6 lights] with small gap
 */
@Composable
private fun VerifyLightsRow(
    verifyStepsCompleted: Int,
    hasError: Boolean,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Phase 1 lights (5 steps)
        repeat(5) { index ->
            VerifyLight(
                isOn = (index + 1) <= verifyStepsCompleted,
                hasError = hasError && (index + 1) <= verifyStepsCompleted
            )
        }

        // Small separator between phases
        Spacer(modifier = Modifier.width(8.dp))

        // Phase 2 lights (6 steps, offset by 5)
        repeat(6) { index ->
            val stepNum = 5 + index + 1
            VerifyLight(
                isOn = stepNum <= verifyStepsCompleted,
                hasError = hasError && stepNum <= verifyStepsCompleted
            )
        }
    }
}

/**
 * Single verify light indicator (same size as prep lights)
 */
@Composable
private fun VerifyLight(
    isOn: Boolean,
    hasError: Boolean,
    modifier: Modifier = Modifier
) {
    val targetColor = when {
        hasError -> CIRISColors.ErrorRed
        isOn -> CIRISColors.AccentCyan
        else -> CIRISColors.LightOff
    }

    val animatedColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = 200, easing = LinearEasing),
        label = "verifyLightColor"
    )

    Box(
        modifier = modifier
            .size(10.dp)
            .background(
                color = animatedColor,
                shape = CircleShape
            )
    )
}

/**
 * Single prep light indicator (smaller than service lights)
 */
@Composable
private fun PrepLight(
    isOn: Boolean,
    hasError: Boolean,
    modifier: Modifier = Modifier
) {
    val targetColor = when {
        hasError -> CIRISColors.ErrorRed
        isOn -> CIRISColors.LightOn
        else -> CIRISColors.LightOff
    }

    val animatedColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(
            durationMillis = 200,
            easing = LinearEasing
        ),
        label = "PrepLightColor"
    )

    Box(
        modifier = modifier
            .size(12.dp)  // Smaller than service lights (12dp vs 16dp)
            .background(
                color = animatedColor,
                shape = CircleShape
            )
    )
}

/**
 * Grid of service lights, eleven to a row: one for each of the services the runtime said it starts (22 for an AI
 * assistant today)
 * Each light represents a specific service SLOT (1-22)
 * Lights turn on based on which slots have started, not sequentially
 */
@Composable
private fun ServiceLightsGrid(
    startedServiceSlots: Set<Int>,
    totalServices: Int,
    hasError: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        (1..totalServices).chunked(11).forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { slot ->
                    ServiceLight(
                        isOn = slot in startedServiceSlots,
                        hasError = hasError && slot in startedServiceSlots
                    )
                }
            }
        }
    }
}

/**
 * Single service light indicator
 * Matches android/app/.../MainActivity.kt light animation
 */
@Composable
private fun ServiceLight(
    isOn: Boolean,
    hasError: Boolean,
    modifier: Modifier = Modifier
) {
    val targetColor = when {
        hasError -> CIRISColors.ErrorRed
        isOn -> CIRISColors.LightOn
        else -> CIRISColors.LightOff
    }

    val animatedColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(
            durationMillis = 200,
            easing = LinearEasing
        ),
        label = "ServiceLightColor"
    )

    Box(
        modifier = modifier
            .size(16.dp)  // 16dp for service lights (matches Android)
            .background(
                color = animatedColor,
                shape = CircleShape
            )
    )
}
