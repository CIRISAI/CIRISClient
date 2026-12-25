package ai.ciris.mobile.shared.ui.screens.federation

import ai.ciris.mobile.shared.models.federation.AccordReadDraw
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import ai.ciris.mobile.shared.ui.screens.rosterTimeText
import ai.ciris.mobile.shared.viewmodels.AccordRead
import ai.ciris.mobile.shared.ui.theme.CirisTheme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.federation.AccordFamilyDto
import ai.ciris.mobile.shared.models.federation.AccordHaltStatusResponse
import ai.ciris.mobile.shared.models.federation.AccordHolderDto
import ai.ciris.mobile.shared.models.federation.AccordEditionGate
import ai.ciris.mobile.shared.models.federation.HaltArmed
import ai.ciris.mobile.shared.models.federation.HaltStanding
import ai.ciris.mobile.shared.models.federation.KillSwitch
import ai.ciris.mobile.shared.models.federation.KillSwitchReading
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.platform.rememberTestableScrollState
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableResting
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.nav.NavSurface
import ai.ciris.mobile.shared.ui.theme.CIRISColors
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar

/**
 * "Constitutional" — accord-holder identity + reserved-prefix attestations.
 *
 * Per FSD-002 §4.1, `accord:*` is the one constitutional asymmetry: only
 * `identity_type=accord_holder` may emit those attestations, and the
 * federation directory authoritatively lists current holders.
 *
 * CIRISRegistry#23 has shipped. This screen provides direct visibility into
 * the HUMANITY_ACCORD 2-of-3 kill-switch family, holder roster, and authority.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConstitutionalScreen(
    family: AccordFamilyDto? = null,
    holders: List<AccordHolderDto> = emptyList(),
    /** m as the node serves it; null = the node has not said. Never defaulted to 2. */
    holderThreshold: Int? = null,
    haltStatus: AccordHaltStatusResponse? = null,
    isLoading: Boolean = false,
    /** How the family read went; an unread family is never drawn as "not configured". */
    familyRead: AccordRead = AccordRead.ASKING,
    /** How the roster read went; an unread roster is never drawn as "none". */
    rosterRead: AccordRead = AccordRead.ASKING,
    onRefresh: () -> Unit = {},
    /** Ask for the halt-status once more, quietly ([ArmedLines]). */
    onReadArmedAgain: () -> kotlinx.coroutines.Job? = { null },
    onOpenAccordCeremony: () -> Unit = {},
    onOpenProvisionHolder: () -> Unit = {},
    onIssueClick: (String) -> Unit = {},
    /** Which mesh the node is on; the in-app 0.5.x ceremonies are offered only on edition 1. */
    nodeEdition: NodeEdition = NodeEdition.UNKNOWN,
) {
    val scroll = rememberTestableScrollState()

    LaunchedEffect(Unit) {
        onRefresh()
    }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("commons.federation.constitutional.title")) },
                actions = {
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.testableWithHandler("btn_constitutional_refresh") { onRefresh() },
                    ) {
                        Icon(
                            imageVector = CIRISIcons.refresh,
                            contentDescription = localizedString("mobile.common_refresh"),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CIRISColors.BackgroundDark)
                .padding(padding)
                .testable("screen_constitutional"),
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 24.dp)
                    .verticalScroll(scroll)
                    .align(Alignment.TopCenter),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                // Header / Hero
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testable("card_constitutional_overview"),
                    color = CIRISColors.BackgroundDarker,
                    shape = RoundedCornerShape(12.dp),
                    border = ButtonDefaults.outlinedButtonBorder,
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(CIRISColors.SignetTeal.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = CIRISIcons.instructions,
                                contentDescription = null,
                                tint = CIRISColors.SignetTeal,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.testable("state_constitutional_family", constitutionalFamilyState(family != null, familyRead, nodeEdition)),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = localizedString("commons.federation.constitutional.title"),
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = CIRISColors.TextPrimary,
                                )
                                Spacer(Modifier.width(8.dp))
                                Surface(
                                    color = if (family != null) CIRISColors.SignetTeal.copy(alpha = 0.18f) else CirisTheme.tokens.sunken,
                                    shape = RoundedCornerShape(4.dp),
                                    modifier = Modifier.testableResting("chip_constitutional_family"),
                                ) {
                                    Text(
                                        text = localizedString(AccordReadDraw.familyChipKey(family != null, familyRead, nodeEdition)),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (family != null) CIRISColors.SignetTeal else CIRISColors.TextDim,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = localizedString("commons.federation.constitutional.description"),
                                fontSize = 12.sp,
                                color = CIRISColors.TextSecondary,
                            )
                        }
                    }
                }

                // Kill-Switch & Roster Card
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testable("card_accord_killswitch"),
                    color = CIRISColors.BackgroundDarker,
                    shape = RoundedCornerShape(12.dp),
                    border = ButtonDefaults.outlinedButtonBorder,
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = localizedString("mobile.constitutional_killswitch_heading"),
                            color = CIRISColors.TextDim,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.0.sp,
                        )
                        // TWO FACTS (CSD-003 §2.1a): whether a halt is in force (standing)
                        // and whether a halt would reach this node at all (armed). Not
                        // halted is never drawn as "disarmed".
                        val reading = KillSwitch.read(haltStatus, isLoading)
                        val (standingKey, standingTag, standingColor) = when (val st = reading.standing) {
                            HaltStanding.Reading -> Triple(localizedString("mobile.constitutional_killswitch_loading"), KillSwitchTags.LOADING, CIRISColors.TextDim)
                            HaltStanding.Unknown -> Triple(localizedString("mobile.constitutional_killswitch_unknown"), KillSwitchTags.UNKNOWN, CIRISColors.TextDim)
                            HaltStanding.NotHalted -> Triple(localizedString("mobile.constitutional_halt_not_halted"), KillSwitchTags.NOT_HALTED, CIRISColors.SignetTeal)
                            HaltStanding.Lapsed -> Triple(localizedString("mobile.constitutional_halt_lapsed"), KillSwitchTags.LAPSED, CIRISColors.TextSecondary)
                            is HaltStanding.Lone, HaltStanding.Confirmed -> {
                                // The invocation of the halt in force, never the disk latch's `record`.
                                val head = (haltStatus?.halt?.get("invocation_id") as? JsonPrimitive)
                                    ?.takeIf { it.isString }?.contentOrNull?.let { id ->
                                    localizedString("mobile.constitutional_halt_active_invocation", "id", id)
                                } ?: localizedString("mobile.constitutional_halt_active")
                                val tail = when (st) {
                                    is HaltStanding.Lone -> st.lapsesAt?.let {
                                        localizedString("mobile.constitutional_halt_lone_lapses", "time", rosterTimeText(it))
                                    } ?: localizedString("mobile.constitutional_halt_lone")
                                    else -> localizedString("mobile.constitutional_halt_confirmed")
                                }
                                Triple("$head\n$tail", KillSwitchTags.HALTED, CIRISColors.StatusWarn)
                            }
                        }
                        Surface(
                            color = if (standingTag == KillSwitchTags.HALTED) CIRISColors.StatusWarn.copy(alpha = 0.18f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                                .testable("state_constitutional_standing", haltStandingState(reading.standing, answered = haltStatus != null)),
                        ) {
                            Text(
                                text = standingKey,
                                color = standingColor,
                                fontSize = 12.sp,
                                fontWeight = if (standingTag == KillSwitchTags.HALTED) FontWeight.Bold else FontWeight.Normal,
                                fontFamily = if (standingTag == KillSwitchTags.HALTED) FontFamily.Default else FontFamily.Monospace,
                                modifier = Modifier
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                    .testable(standingTag, standingKey),
                            )
                        }
                        ArmedLines(reading, onReadAgain = onReadArmedAgain)
                        Text(
                            // The live threshold when the node has told us one,
                            // the design's shape when it has not. A fixed
                            // "2-of-3" printed over a family with a different
                            // threshold is a statement about the constitution
                            // that the constitution does not make.
                            text = if (holders.isNotEmpty() && holderThreshold != null) {
                                localizedString(
                                    "mobile.constitutional_family_desc_threshold",
                                    mapOf("m" to holderThreshold.toString(), "n" to holders.size.toString()),
                                )
                            } else {
                                localizedString("mobile.constitutional_family_desc")
                            },
                            color = CIRISColors.TextSecondary,
                            fontSize = 13.sp,
                        )
                        AccordEditionGate.noteKey(nodeEdition)?.let { key ->
                            Text(
                                text = localizedString(key),
                                color = CIRISColors.TextSecondary,
                                fontSize = 12.sp,
                                modifier = Modifier.testable("note_constitutional_edition"),
                            )
                        }
                        if (AccordEditionGate.offersInAppCeremony(nodeEdition)) Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Button(
                                onClick = onOpenAccordCeremony,
                                modifier = Modifier
                                    .weight(1f)
                                    .testableWithHandler("btn_open_accord_ceremony") { onOpenAccordCeremony() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                ),
                            ) {
                                Text(
                                    text = localizedString("nav.surface.accord_ceremony"),
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            OutlinedButton(
                                onClick = onOpenProvisionHolder,
                                modifier = Modifier
                                    .weight(1f)
                                    .testableWithHandler("btn_open_provision_holder") { onOpenProvisionHolder() },
                            ) {
                                Text(
                                    text = localizedString("nav.surface.provision_accord_holder"),
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }

                // Reserved Prefix Authority Card
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testable("card_accord_holders"),
                    color = CIRISColors.BackgroundDarker,
                    shape = RoundedCornerShape(12.dp),
                    border = ButtonDefaults.outlinedButtonBorder,
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = localizedString("mobile.constitutional_reserved_heading"),
                            color = CIRISColors.TextDim,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.0.sp,
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                                .testable("state_constitutional_roster", holdersLineState(holders.isNotEmpty(), rosterRead)),
                        ) {
                            // The threshold is the node's (`GET /v1/accord-holders`
                            // `threshold`), printed only beside a real roster.
                            val holdersLine = if (holders.isNotEmpty() && holderThreshold != null) {
                                localizedString(
                                    "mobile.constitutional_holders_count",
                                    mapOf("m" to holderThreshold.toString(), "n" to holders.size.toString()),
                                )
                            } else if (holders.isNotEmpty()) {
                                localizedString(
                                    "mobile.constitutional_holders_count_m_unknown",
                                    mapOf("n" to holders.size.toString()),
                                )
                            } else {
                                localizedString(AccordReadDraw.holdersLineKey(rosterRead, nodeEdition))
                            }
                            Text(
                                text = holdersLine,
                                color = CIRISColors.TextPrimary,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                    .testable("txt_constitutional_threshold", holdersLine)
                                    .then(
                                        if (holders.isNotEmpty() && holderThreshold == null) Modifier.testable(
                                            "txt_constitutional_threshold_unknown",
                                            localizedString("mobile.constitutional_holders_count_m_unknown", "n", holders.size.toString()),
                                        ) else Modifier,
                                    ),
                            )
                        }
                        Text(
                            text = localizedString("mobile.constitutional_reserved_desc"),
                            color = CIRISColors.TextSecondary,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
        }
    }
}

/** The state the family's block is in, as CSD-003 §2.4 names it: the cells of [AccordReadDraw.familyChipKey]. */
private fun constitutionalFamilyState(present: Boolean, read: AccordRead, edition: NodeEdition): String = when {
    present -> "populated"
    read == AccordRead.ASKING -> "loading"
    read == AccordRead.FAILED -> "error"
    read == AccordRead.REFUSED || read == AccordRead.NOT_JUDGED -> "refused"
    read == AccordRead.ANSWERED && edition == NodeEdition.EDITION_1 -> "empty"
    else -> "not_on_this_node"
}

/** The state the halt's block is in: `unknown` is a node that cannot read its own latch, `error` no answer. */
private fun haltStandingState(standing: HaltStanding, answered: Boolean): String = when (standing) {
    HaltStanding.Reading -> "loading"
    HaltStanding.Unknown -> if (answered) "unknown" else "error"
    HaltStanding.NotHalted -> "empty"
    HaltStanding.Lapsed -> "lapsed"
    is HaltStanding.Lone, HaltStanding.Confirmed -> "populated"
}

/** The state the holders' block is in. A node that has not judged its holders yet answered no, with its reason. */
private fun holdersLineState(listed: Boolean, read: AccordRead): String = when {
    listed -> "populated"
    read == AccordRead.ASKING -> "loading"
    read == AccordRead.FAILED -> "error"
    read == AccordRead.REFUSED || read == AccordRead.NOT_JUDGED -> "refused"
    read == AccordRead.NOT_ON_NODE -> "not_on_this_node"
    else -> "empty"
}

/**
 * The kill switch's standing line takes one of these tags, chosen at run time
 * (CSD-003 §2.1a). They are named here, not inline, so the tag checkers that
 * read literal tags (testing/test_csd_state_tags.py) can see every one.
 */
internal object KillSwitchTags {
    const val LOADING = "txt_killswitch_loading"
    const val UNKNOWN = "txt_killswitch_unknown"
    const val NOT_HALTED = "txt_killswitch_not_halted"
    const val LAPSED = "txt_killswitch_lapsed"
    const val HALTED = "txt_killswitch_halted"
    const val ARMED = "txt_killswitch_armed"
    const val NOT_ARMED = "txt_killswitch_not_armed"
    /** `armed: null`: being asked again, and then said. */
    const val ARMED_READING = "txt_constitutional_armed_reading"
    const val ARMED_UNREAD = "txt_constitutional_armed_unread"
    const val ARMED_HOLDERS = "txt_constitutional_armed_holders"
    /** The armed line of a device that does not say. */
    const val ARMED_UNKNOWN = "txt_killswitch_armed_unknown"
}

/**
 * Whether a holder's halt would be obeyed here, in one line, and how many holders can give one (CSD-003 §2.1a).
 *
 * A device that has just started may not have found its holders yet: it says `null`, or none. It counts again after five
 * seconds, so the page asks again after six and then once a minute while it is open. Until the first of these is back,
 * `null` is a read that is still out; after it, the line says that it could not be read.
 */
@Composable
internal fun ArmedLines(reading: KillSwitchReading, soonMs: Long = ARMED_SOON_MS, againMs: Long = ARMED_AGAIN_MS, onReadAgain: () -> kotlinx.coroutines.Job?) {
    var askedAgain by remember { mutableStateOf(false) }
    val unsettled = reading.armed == HaltArmed.UNREAD || reading.armed == HaltArmed.NOT_ARMED
    LaunchedEffect(unsettled) {
        askedAgain = false
        if (!unsettled) return@LaunchedEffect
        delay(soonMs)
        onReadAgain()?.join()
        askedAgain = true
        val pace = ai.ciris.mobile.shared.platform.PollPace()
        while (true) {
            pace.pause(againMs)
            onReadAgain()?.join()
        }
    }
    val said = localizedString(
        when (reading.armed) {
            HaltArmed.ARMED -> "mobile.constitutional_armed_yes"
            HaltArmed.NOT_ARMED -> "mobile.constitutional_armed_no"
            HaltArmed.UNREAD -> if (askedAgain) "mobile.constitutional_armed_unread" else "mobile.state_loading"
            HaltArmed.UNKNOWN -> "mobile.constitutional_armed_unknown"
        },
    )
    Text(
        text = said,
        color = CIRISColors.TextSecondary,
        fontSize = 12.sp,
        modifier = Modifier.testable(
            when (reading.armed) {
                HaltArmed.ARMED -> KillSwitchTags.ARMED
                HaltArmed.NOT_ARMED -> KillSwitchTags.NOT_ARMED
                HaltArmed.UNREAD -> if (askedAgain) KillSwitchTags.ARMED_UNREAD else KillSwitchTags.ARMED_READING
                HaltArmed.UNKNOWN -> KillSwitchTags.ARMED_UNKNOWN
            },
            said,
        ),
    )
    reading.holders?.let { n ->
        val who = localizedString("mobile.constitutional_armed_holders", "count", n.toString())
        Text(
            text = who,
            color = CIRISColors.TextSecondary,
            fontSize = 12.sp,
            modifier = Modifier.testable(KillSwitchTags.ARMED_HOLDERS, who),
        )
    }
}

/** When a device that found no holders yet is asked again: once soon, then at this pace. */
internal const val ARMED_SOON_MS = 6_000L
internal const val ARMED_AGAIN_MS = 60_000L
