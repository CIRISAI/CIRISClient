package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.ShapeClass
import ai.ciris.mobile.shared.platform.rememberTestableScrollState
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.components.VerticalScrollbar
import ai.ciris.mobile.shared.viewmodels.PrivacyFigures
import ai.ciris.mobile.shared.viewmodels.PrivacyRead
import ai.ciris.mobile.shared.viewmodels.PrivacyResult
import ai.ciris.mobile.shared.viewmodels.SetupFormState
import ai.ciris.mobile.shared.viewmodels.SetupPrivacyState
import ai.ciris.mobile.shared.viewmodels.SetupViewModel
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The PRIVACY step (CSD-088 §2.2, §2.5, §4): what people watching the network can learn about you, and
 * what each answer costs this device, before it is chosen.
 *
 * Every figure is the node's, for THIS device's class (`shaping.node_class`), formatted here; the
 * sentences are the client's own strings keyed on positions and tokens. Nothing is computed and nothing
 * is drawn from a literal. Selecting writes nothing; Next writes once ([SetupViewModel.keepPrivacyThen]).
 *
 * Tags follow the card's derived grammar (`CSD5.md` §3): `opt_setup_privacy_*` for choices,
 * `btn_setup_privacy_*` for actions, `txt_setup_privacy_*` for lines, `state_setup_privacy_options`
 * (its text is the state: idle, loading, error, populated).
 */
@Composable
internal fun PrivacyStep(
    viewModel: SetupViewModel,
    state: SetupFormState,
    modifier: Modifier = Modifier,
) {
    val p = state.privacy
    // Opens the read, and re-reads when the step is shown again (Back from the next step comes through here too).
    LaunchedEffect(Unit) { viewModel.loadPrivacyOptions() }

    val adult = state.identityPath == ai.ciris.mobile.shared.viewmodels.IdentityPath.NEW &&
        !state.isMinorBand() && state.ageRange.selectedBandToken != null
    val scrollState = rememberTestableScrollState()
    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 4.dp),
        ) {
            Text(
                text = localizedString("mobile.setup_privacy_title"),
                color = SetupColors.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 8.dp).testable("txt_setup_privacy_title"),
            )
            Text(
                text = localizedString("mobile.setup_privacy_intro"),
                color = SetupColors.TextSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                modifier = Modifier.padding(bottom = 16.dp).testable("txt_setup_privacy_intro"),
            )

            val stateName = when (p.read) {
                PrivacyRead.IDLE -> "idle"
                PrivacyRead.LOADING -> "loading"
                PrivacyRead.FAILED -> "error"
                PrivacyRead.OK -> "populated"
            }
            Text(
                text = when (p.read) {
                    PrivacyRead.IDLE, PrivacyRead.LOADING -> localizedString("mobile.setup_privacy_loading")
                    PrivacyRead.FAILED -> localizedString("mobile.setup_privacy_error")
                    PrivacyRead.OK -> ""
                },
                color = SetupColors.TextSecondary,
                fontSize = 14.sp,
                modifier = Modifier.testable("state_setup_privacy_options", stateName),
            )

            when (p.read) {
                PrivacyRead.FAILED -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextButton(
                            onClick = { viewModel.loadPrivacyOptions() },
                            modifier = Modifier.testableClickable("btn_setup_privacy_retry_read") { viewModel.loadPrivacyOptions() },
                        ) { Text(localizedString("mobile.setup_privacy_retry"), color = SetupColors.Primary) }
                    }
                }
                PrivacyRead.OK -> Populated(viewModel, state, p, adult)
                else -> {}
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
        VerticalScrollbar(
            scrollState = scrollState,
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
        )
    }
}

@Composable
private fun Populated(viewModel: SetupViewModel, state: SetupFormState, p: SetupPrivacyState, adult: Boolean) {
    val options = p.options ?: return
    val shaping = options.shaping
    val figures = PrivacyFigures.of(shaping?.thisDevice)

    // ── Who can tell when you are active ──────────────────────────────────
    if (shaping != null) {
        PrivacySectionTitle(localizedString("mobile.setup_privacy_shaping_title"))
        Note(localizedString("mobile.setup_privacy_figures_for_device"), "txt_setup_privacy_figures_for_device")
        if (p.shapingPosition == null) {
            // Two networks whose defaults differ: nothing is preselected and Next waits for a pick.
            Note(localizedString("mobile.setup_privacy_choose_one"), "txt_setup_privacy_shaping_default_split")
        }
        for (position in shaping.positions) {
            if (position !in KNOWN_POSITIONS) continue // a word this client has no words for is not drawn as a guess
            PositionOption(
                position = position,
                selected = p.shapingPosition == position,
                isDefault = shaping.defaultPosition == position,
                onPick = { viewModel.setPrivacyShaping(position) },
            ) {
                Cost(localizedString("mobile.setup_privacy_${position}_gives"), gives = true)
                when (position) {
                    "off" -> Cost(localizedString("mobile.setup_privacy_off_costs"))
                    else -> {
                        figures.latencySeconds?.let {
                            Cost(localizedString("mobile.setup_privacy_fig_wait", "time", unitSeconds(it)))
                        }
                        figures.bytesPerSecond?.let {
                            Cost(localizedString("mobile.setup_privacy_fig_speed", "speed",
                                localizedString("mobile.setup_privacy_unit_bytes_per_s", "n", it.toString())))
                        }
                        figures.monthlyBytes?.let {
                            Cost(localizedString("mobile.setup_privacy_fig_data", "data", unitData(it)))
                        }
                        if (position == "offering") {
                            Cost(localizedString("mobile.setup_privacy_offering_costs"))
                        } else {
                            Cost(localizedString("mobile.setup_privacy_shaped_only_costs"))
                        }
                    }
                }
                // The files line of every position is the node's `files_max_bytes` for it, never a literal:
                // 0 = no files at all in this mode, a number = files up to it, null = no shaped-link bound (nothing to say).
                if (shaping.filesMaxBytes.containsKey(position)) {
                    val limit = shaping.filesMaxBytes[position]
                    when {
                        limit == null -> {}
                        limit <= 0L -> Cost(localizedString("mobile.setup_privacy_files_none"))
                        else -> Cost(localizedString("mobile.setup_privacy_files_up_to", "limit", unitData(limit)))
                    }
                }
            }
        }
        if (shaping.isPhone) {
            // One position covers both networks until the separate controls are built (CSD-088 gap
            // `phone-networks-not-drawn`): say what the mobile-data row costs.
            shaping.mobileData?.let { row -> PhoneBoth(row) }
        }
    }

    // ── Help others connect ───────────────────────────────────────────────
    val relay = options.relay
    if (relay != null && adult && !p.anonymousPick) {
        PrivacySectionTitle(localizedString("mobile.setup_privacy_relay_title"))
        if (relay.isFact) {
            Note(localizedString("mobile.setup_privacy_relay_fact"), "txt_setup_privacy_relay_fact")
        } else if (relay.canOptOut) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = SetupColors.GrayLight,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = localizedString("mobile.setup_privacy_relay_label"),
                            color = SetupColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = !p.relayOff,
                            onCheckedChange = { viewModel.setPrivacyRelayOff(!it) },
                            modifier = Modifier.testableClickable("opt_setup_privacy_relay") { viewModel.setPrivacyRelayOff(!p.relayOff) },
                        )
                    }
                    Cost(localizedString("mobile.setup_privacy_relay_gives"), gives = true)
                    Cost(localizedString("mobile.setup_privacy_relay_costs"))
                    if (p.relayOff) Cost(localizedString("mobile.setup_privacy_relay_off_cost"))
                }
            }
        }
        // What it reaches, for the announce answer given on the previous step: the node serves both, the
        // client draws the one that applies and never infers it.
        val reach = relay.reach[if (state.announcesThisDevice()) "announced" else "unannounced"]
        when (reach) {
            "all" -> Note(localizedString("mobile.setup_privacy_relay_reach_all"), "txt_setup_privacy_relay_reach")
            "contacts_only" -> Note(localizedString("mobile.setup_privacy_relay_reach_contacts"), "txt_setup_privacy_relay_reach")
            else -> {}
        }
        if (relay.carries[p.shapingPosition ?: ""] == "rows_and_tier_packets") {
            Note(localizedString("mobile.setup_privacy_relay_carries_rows"), "txt_setup_privacy_relay_carries")
        }
        if (relay.phoneWifiChargingOnly) {
            Note(localizedString("mobile.setup_privacy_relay_phone"), "txt_setup_privacy_relay_phone")
        }
    }

    // ── Anonymous ─────────────────────────────────────────────────────────
    val anon = options.anonymous
    if (anon != null && adult) {
        PrivacySectionTitle(localizedString("mobile.setup_privacy_anon_title"))
        val selectable = anon.available
        AnonymousRow(
            selected = p.anonymousPick,
            selectable = selectable,
            onTap = { viewModel.tapAnonymous() },
        )
        Note(localizedString("mobile.setup_privacy_anon_warning"), "txt_setup_privacy_anon_warning")
        if (p.anonymousAsked && !selectable) {
            // Refused by name, from the GET: nothing was sent and nothing is selected.
            val (key, tag) = when (anon.refusalToken) {
                "onion_tier_unavailable_floor" -> "onion_tier_unavailable_floor" to "txt_setup_privacy_anon_floor"
                "onion_tier_unavailable_liveness" -> "onion_tier_unavailable_liveness" to "txt_setup_privacy_anon_liveness"
                else -> "mobile.setup_privacy_anon_unavailable_other" to "txt_setup_privacy_anon_other"
            }
            Refusal(localizedString(key).takeUnless { it == key } ?: anon.text.orEmpty(), tag)
            val counts = anon.relaysPerLayer
            if (counts.size == 3 && anon.minRelaysPerLayer != null) {
                Note(
                    localizedString(
                        "mobile.setup_privacy_anon_counts",
                        mapOf(
                            "first" to counts[0].toString(), "second" to counts[1].toString(),
                            "third" to counts[2].toString(), "min" to anon.minRelaysPerLayer.toString(),
                        ),
                    ),
                    "txt_setup_privacy_anon_counts",
                )
            }
        }
    }

    // ── When it takes effect, and what the last Next said ─────────────────
    Spacer(modifier = Modifier.height(8.dp))
    Note(localizedString("mobile.setup_privacy_next_start"), "txt_setup_privacy_next_time")
    val refusal = p.refusal
    if (p.result == PrivacyResult.REFUSED && refusal != null) {
        val id = refusal.reasonId
        val tag = when (id) {
            "setup_anonymous_requires_unannounced" -> "txt_setup_privacy_refused_unannounced"
            "onion_tier_unavailable_floor" -> "txt_setup_privacy_refused_floor"
            "onion_tier_unavailable_liveness" -> "txt_setup_privacy_refused_liveness"
            "setup_seat_must_relay" -> "txt_setup_privacy_refused_seat"
            else -> "txt_setup_privacy_refused_other"
        }
        val own = id?.let { localizedString(it).takeUnless { s -> s == it } }
        Refusal(own ?: refusal.text ?: localizedString("mobile.setup_privacy_refused_generic"), tag)
        if (id == "setup_anonymous_requires_unannounced") {
            TextButton(
                onClick = { viewModel.previousStep() },
                modifier = Modifier.testableClickable("btn_setup_privacy_back_to_join") { viewModel.previousStep() },
            ) { Text(localizedString("mobile.setup_privacy_back_to_join"), color = SetupColors.Primary) }
        }
    }
    if (p.result == PrivacyResult.FAILED) {
        Refusal(localizedString("mobile.setup_privacy_not_known"), "txt_setup_privacy_not_known")
    }
}

private val KNOWN_POSITIONS = setOf("off", "offering", "shaped_only")

@Composable
private fun PrivacySectionTitle(text: String) {
    Text(
        text = text,
        color = SetupColors.TextPrimary,
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun Note(text: String, tag: String) {
    Text(
        text = text,
        color = SetupColors.TextSecondary,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        modifier = Modifier.padding(vertical = 4.dp).testable(tag),
    )
}

@Composable
private fun Refusal(text: String, tag: String) {
    Text(
        text = text,
        color = SetupColors.ErrorText,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        modifier = Modifier.padding(vertical = 4.dp).testable(tag),
    )
}

/** One benefit or cost line of an option: stated on the option itself, before it is chosen. */
@Composable
private fun Cost(text: String, gives: Boolean = false) {
    Text(
        text = (if (gives) "+ " else "− ") + text,
        color = if (gives) SetupColors.SuccessText else SetupColors.TextSecondary,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun PositionOption(
    position: String,
    selected: Boolean,
    isDefault: Boolean,
    onPick: () -> Unit,
    lines: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) SetupColors.InfoLight else SetupColors.GrayLight,
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.testableClickable("opt_setup_privacy_shaping.$position") { onPick() },
            ) {
                RadioButton(selected = selected, onClick = null)
                Spacer(modifier = Modifier.padding(horizontal = 6.dp))
                Column {
                    Text(
                        text = localizedString("mobile.setup_privacy_${position}_label"),
                        color = SetupColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (isDefault) {
                        Text(
                            text = localizedString("mobile.setup_privacy_suggested"),
                            color = SetupColors.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
            lines()
        }
    }
}

@Composable
private fun AnonymousRow(selected: Boolean, selectable: Boolean, onTap: () -> Unit) {
    // One row either way: a real option where the tier is up, and a tap that shows the node's refusal where it is not.
    val tag = if (selectable) "opt_setup_privacy_anonymous" else "btn_setup_privacy_anon_try"
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) SetupColors.InfoLight else SetupColors.GrayLight,
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.testableClickable(tag) { onTap() },
            ) {
                RadioButton(selected = selected, onClick = null)
                Spacer(modifier = Modifier.padding(horizontal = 6.dp))
                Text(
                    text = localizedString("mobile.setup_privacy_anon_label"),
                    color = SetupColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Cost(localizedString("mobile.setup_privacy_anon_gives"), gives = true)
            Cost(localizedString("mobile.setup_privacy_anon_costs"))
        }
    }
}

@Composable
private fun PhoneBoth(row: ShapeClass) {
    val f = PrivacyFigures.of(row)
    val time = f.latencySeconds?.let { unitSeconds(it) }
    val data = f.monthlyBytes?.let { unitData(it) }
    if (time != null && data != null) {
        Note(
            localizedString("mobile.setup_privacy_phone_both", mapOf("time" to time, "data" to data)),
            "txt_setup_privacy_phone_networks",
        )
    }
}

@Composable
private fun unitSeconds(seconds: Double): String =
    if (seconds >= 120.0) {
        localizedString("mobile.setup_privacy_unit_minutes", "n", PrivacyFigures.number(seconds / 60.0))
    } else {
        localizedString("mobile.setup_privacy_unit_seconds", "n", PrivacyFigures.number(seconds))
    }

@Composable
private fun unitData(bytes: Long): String {
    val (n, gb) = PrivacyFigures.data(bytes)
    return localizedString(if (gb) "mobile.setup_privacy_unit_gb" else "mobile.setup_privacy_unit_mb", "n", n)
}
