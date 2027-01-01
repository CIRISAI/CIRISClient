package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.localization.currentLanguageInfo
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.ShapingOptions
import ai.ciris.mobile.shared.ui.primitives.Choice
import ai.ciris.mobile.shared.ui.primitives.ChoiceOption
import ai.ciris.mobile.shared.ui.primitives.ChoiceYesNo
import ai.ciris.mobile.shared.ui.primitives.Disclosure
import ai.ciris.mobile.shared.viewmodels.FREE_TOOL_TITLES
import ai.ciris.mobile.shared.viewmodels.LocalCommunityIntent
import ai.ciris.mobile.shared.viewmodels.PrivacyFigures
import ai.ciris.mobile.shared.viewmodels.PrivacyRead
import ai.ciris.mobile.shared.viewmodels.SetupUiState
import ai.ciris.mobile.shared.viewmodels.TraceAnswers
import ai.ciris.mobile.shared.viewmodels.Visibility
import ai.ciris.mobile.shared.viewmodels.answer
import ai.ciris.mobile.shared.viewmodels.forAPlace
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.components.WhereAreYou
import ai.ciris.mobile.shared.ui.primitives.Text
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Step 3, Private: who can find and reach you, where you are, and whether local communities may know it. Visible is on
 * and recommended (CC 4.5.13; Eric 2026-12-05), and each answer says what it gives and costs. The place is optional, and
 * sharing it is a question of its own that starts unanswered. Under Advanced: hide when I'm active (the node's own choices
 * and its suggestion), helping others connect, and the traces question on a build with no agent step.
 */
@Composable
internal fun PrivateStep(s: SetupUiState, env: SetupEnv) {
    val vm = env.vm
    val c = s.changes
    SetupStep(
        s = s, env = env, tag = SetupTags.STEP_PRIVATE,
        eyebrow = localizedString("mobile.setup_private_eyebrow"),
        title = localizedString("mobile.setup_private_title"),
        lead = localizedString("mobile.setup_private_lead"),
        missing = null,
    ) {
        run {
            Choice(
                tag = SetupTags.VISIBILITY,
                question = localizedString("mobile.setup_private_question"),
                options = listOf(
                    ChoiceOption(
                        "visible", localizedString("mobile.setup_private_visible"), recommended = true,
                        cost = localizedString("mobile.setup_private_visible_cost"),
                    ),
                    ChoiceOption(
                        "only_added", localizedString("mobile.setup_private_only_added"),
                        cost = localizedString("mobile.setup_private_only_added_cost"),
                    ),
                ),
                selected = if (c.visibility == Visibility.VISIBLE) "visible" else "only_added",
                onSelect = { k -> vm.edit { it.copy(visibility = if (k == "visible") Visibility.VISIBLE else Visibility.NOT_VISIBLE) } },
            )
        }
        PlaceQuestion(s, env)
        if (s.build.hasAgent) WhatAPlaceGets(s, env)
        ChoiceYesNo(
            tag = SetupTags.LOCATION,
            question = localizedString("mobile.setup_private_location"),
            value = when (c.privacy.localCommunity) {
                LocalCommunityIntent.YES -> true
                LocalCommunityIntent.NO -> false
                LocalCommunityIntent.UNANSWERED -> null
            },
            onChange = { v ->
                vm.edit { it.copy(privacy = it.privacy.copy(localCommunity = if (v) LocalCommunityIntent.YES else LocalCommunityIntent.NO)) }
            },
            detail = localizedString("mobile.setup_place_kept_here"),
        )
        Disclosure(tag = SetupTags.PRIVATE_ADVANCED, summary = privateSummary(s)) {
            Shaping(s, env)
            val p = s.privacy
            if (p.relayDrawn(s.privacyAdult)) {
                ChoiceYesNo(
                    tag = SetupTags.RELAY,
                    question = localizedString("mobile.setup_privacy_relay_label"),
                    value = !c.privacy.relayOff,
                    onChange = { v -> vm.edit { it.copy(privacy = it.privacy.copy(relayOff = !v)) } },
                    detail = relayDetail(s),
                )
            } else if (p.relayFact(s.privacyAdult)) {
                StepNote(localizedString("mobile.setup_privacy_relay_fact"))
            }
            if (s.tracesOnPrivate && s.reads.traceQuestionOffered) TracesQuestions(s, env, onAgent = false)
        }
    }
}

/**
 * "Where are you?", optional. With an AI assistant on this device it searches the assistant's own list of cities, and a
 * place counts once it is picked; with none there is no list, and what is typed is kept here.
 */
@Composable
private fun PlaceQuestion(s: SetupUiState, env: SetupEnv) {
    val vm = env.vm
    val place = s.changes.place
    val searches = s.build.hasAgent
    WhereAreYou(
        tag = SetupTags.PLACE,
        value = place.text,
        onValueChange = vm::typePlace,
        finder = vm.placeFinder.takeIf { searches },
        onPick = vm::pickPlace,
        foundTag = SetupTags::placeFound,
        searchLine = { _, line -> Modifier.testable(SetupTags.PLACE_SEARCH, line) },
        hint = localizedString(if (searches) "mobile.setup_private_place_detail" else "mobile.setup_private_place_detail_here"),
        optional = true,
        picked = place.found?.let {
            {
                val line = localizedString("mobile.setup_private_place_picked", mapOf("place" to it.displayName))
                Text(line, style = CirisTheme.type.body, color = CirisTheme.tokens.ok, modifier = Modifier.testable(SetupTags.PLACE_PICKED, line))
            }
        },
    )
}

/**
 * Right under the place: what giving it gets the person (the owner, 2026-12-31: "enabled by default loudly underneath",
 * and "greyed out underneath the location opt in to indicate what the opt in gets you"). Grey words until a place is
 * given, then the tools' own switches, on. They are the switches of Your agent, and an answer here is one there.
 */
@Composable
private fun WhatAPlaceGets(s: SetupUiState, env: SetupEnv) {
    LaunchedEffect(env) { env.sources.freeTools?.let { env.vm.readFreeTools(it) } }
    val tools = s.changes.agent.freeTools?.forAPlace.orEmpty()
    if (tools.isEmpty()) return
    val given = s.changes.place.found != null
    val t = CirisTheme.tokens
    Column(
        Modifier.testable(SetupTags.PLACE_GETS, if (given) "on" else "waiting"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            localizedString("mobile.setup_place_gets_title"),
            style = CirisTheme.type.body.copy(fontWeight = FontWeight.SemiBold),
            color = if (given) t.ink else t.dim,
        )
        StepNote(localizedString(if (given) "mobile.setup_place_gets_after" else "mobile.setup_place_gets_before"))
        tools.forEach { tool ->
            val name = localizedString(FREE_TOOL_TITLES.getValue(tool.id))
            if (given) {
                ChoiceYesNo(
                    tag = SetupTags.placeTool(tool.id),
                    question = name,
                    value = s.changes.agent.isOn(tool),
                    onChange = { v -> env.vm.answerTool(tool.id, v) },
                    detail = toolLine(tool),
                )
            } else {
                Column(Modifier.testable(SetupTags.placeGets(tool.id), name), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(name, style = CirisTheme.type.body.copy(fontWeight = FontWeight.SemiBold), color = t.dim)
                    toolLine(tool)?.let { StepNote(it) }
                }
            }
        }
    }
}

/** "Hide when I'm active": the node's positions for this device, its suggestion marked. Nothing is drawn as an answer the node did not send. */
@Composable
private fun Shaping(s: SetupUiState, env: SetupEnv) {
    val p = s.privacy
    when (p.read) {
        PrivacyRead.IDLE, PrivacyRead.LOADING -> StepNote(localizedString("mobile.setup_privacy_loading"))
        PrivacyRead.FAILED -> Column {
            StepNote(localizedString("mobile.setup_privacy_error"))
            SecondaryLink(localizedString("mobile.common_try_again"), SetupTags.PRIVACY_RETRY) { env.vm.loadPrivacyOptions() }
        }
        PrivacyRead.OK -> {
            val shaping = p.options?.shaping ?: return
            val known = shaping.positions.filter { it in SHAPING_POSITIONS }
            if (known.isEmpty()) return
            Choice(
                tag = SetupTags.SHAPING,
                question = localizedString("mobile.setup_private_shaping"),
                options = known.map { pos ->
                    ChoiceOption(
                        key = pos,
                        label = localizedString("mobile.setup_privacy_${pos}_label"),
                        cost = positionCost(pos, shaping),
                        recommended = pos == shaping.defaultPosition,
                    )
                },
                selected = p.shapingPosition,
                onSelect = { k -> env.vm.edit { it.copy(privacy = it.privacy.copy(shapingPick = k)) } },
                help = listOfNotNull(
                    localizedString("mobile.setup_privacy_figures_for_device").takeIf { shaping.thisDevice != null },
                    localizedString("mobile.direct_connect_next_start"),
                ).joinToString(" "),
            )
        }
    }
}

/** The positions this client has words for (`GET /v1/setup/options` `shaping.positions`). */
private val SHAPING_POSITIONS = setOf("off", "offering", "shaped_only")

/**
 * What a position gives, and what it costs on this device in the node's own figures (CSD-088 §2.2, CIRISClient#698): how
 * long a message waits, how fast it moves, and the data it uses each month whether the person writes or not. A figure
 * the node did not send leaves its sentence out. On a phone the one choice covers both networks, so the figures for
 * mobile data stand under it.
 */
@Composable
private fun positionCost(pos: String, shaping: ShapingOptions): String {
    val gives = localizedString("mobile.setup_privacy_${pos}_gives")
    val costs = localizedString("mobile.setup_privacy_${pos}_costs")
    // A key with no number is "no limit"; zero is "no files".
    val files = shaping.filesMaxBytes[pos]?.let { limit ->
        if (limit <= 0L) localizedString("mobile.setup_privacy_files_none")
        else localizedString("mobile.setup_privacy_files_up_to", mapOf("limit" to dataFigure(limit)))
    }
    if (pos == "off") return listOfNotNull(gives, costs, files).joinToString(" ")
    val here = PrivacyFigures.of(shaping.thisDevice)
    val figures = listOfNotNull(
        here.latencySeconds?.let { localizedString("mobile.setup_privacy_fig_wait", mapOf("time" to timeFigure(it))) },
        here.bytesPerSecond?.let { localizedString("mobile.setup_privacy_fig_speed", mapOf("speed" to speedFigure(it))) },
        here.monthlyBytes?.let { localizedString("mobile.setup_privacy_fig_data", mapOf("data" to dataFigure(it))) },
    )
    val mobile = PrivacyFigures.of(shaping.mobileData.takeIf { shaping.isPhone })
    val onMobileData = mobile.latencySeconds?.let { wait ->
        mobile.monthlyBytes?.let { data ->
            localizedString("mobile.setup_privacy_phone_both", mapOf("time" to timeFigure(wait), "data" to dataFigure(data)))
        }
    }
    return listOfNotNull(gives, (figures + costs + listOfNotNull(files)).joinToString(" "), onMobileData).joinToString("\n")
}

/** "Help others connect", with whom and what it reaches as the node says it. A word of the node's without a sentence here adds none. */
@Composable
private fun relayDetail(s: SetupUiState): String {
    val relay = s.privacy.options?.relay
    val reach = when (relay?.reach?.get(if (s.changes.visibility == Visibility.VISIBLE) "announced" else "unannounced")) {
        "all" -> localizedString("mobile.setup_privacy_relay_reach_all")
        "contacts_only" -> localizedString("mobile.setup_privacy_relay_reach_contacts")
        else -> null
    }
    return listOfNotNull(
        localizedString("mobile.setup_privacy_relay_gives"),
        reach,
        localizedString("mobile.setup_privacy_relay_carries_rows").takeIf { relay?.carries?.get(s.privacy.shapingPosition ?: "") == "rows_and_tier_packets" },
        localizedString("mobile.setup_privacy_relay_costs"),
        localizedString("mobile.setup_privacy_relay_phone").takeIf { relay?.phoneWifiChargingOnly == true },
        localizedString("mobile.setup_privacy_relay_off_cost").takeIf { s.changes.privacy.relayOff },
        localizedString("mobile.direct_connect_next_start"),
    ).joinToString(" ")
}

/** Seconds, or minutes from two on, in the form the person's language has for that number. */
@Composable
private fun timeFigure(seconds: Double): String {
    val language = currentLanguageInfo().code
    if (seconds >= 120) return localizedString("mobile.setup_privacy_unit_minutes", mapOf("n" to figure(seconds / 60, language)))
    val one = when (language) {
        "fr", "pt" -> seconds < 2
        "ru" -> seconds == 1.0 || seconds % 1.0 != 0.0
        else -> seconds == 1.0
    }
    // Ukrainian and Arabic have a form of their own for a few: 0,5 and 4 секунди, 4 ثوانٍ.
    val few = when (language) {
        "uk" -> seconds % 1.0 != 0.0 || seconds in 2.0..4.0
        "ar" -> seconds in 3.0..10.0
        else -> false
    }
    val unit = when {
        one -> "mobile.setup_privacy_unit_second"
        few -> "mobile.setup_privacy_unit_seconds_few"
        else -> "mobile.setup_privacy_unit_seconds"
    }
    return localizedString(unit, mapOf("n" to figure(seconds, language)))
}

@Composable
private fun speedFigure(bytesPerSecond: Long): String =
    localizedString("mobile.setup_privacy_unit_bytes_per_s", mapOf("n" to bytesPerSecond.toString()))

@Composable
private fun dataFigure(bytes: Long): String {
    val (n, gb) = PrivacyFigures.data(bytes)
    return localizedString(if (gb) "mobile.setup_privacy_unit_gb" else "mobile.setup_privacy_unit_mb", mapOf("n" to decimalMark(n, currentLanguageInfo().code)))
}

private fun figure(d: Double, language: String): String = decimalMark(PrivacyFigures.number(d), language)

/** The languages that write 0,5 and not 0.5. */
private val DECIMAL_COMMA = setOf("de", "es", "fr", "id", "it", "pt", "ru", "tr", "uk", "vi")

private fun decimalMark(n: String, language: String): String = if (language in DECIMAL_COMMA) n.replace('.', ',') else n

@Composable
private fun privateSummary(s: SetupUiState): String? {
    val pos = s.privacy.shapingPosition?.takeIf { it in SHAPING_POSITIONS }
    return pos?.let { localizedString("mobile.setup_private_summary_shaping", mapOf("choice" to localizedString("mobile.setup_privacy_${it}_label"))) }
}

/**
 * "Share its traces?" starts unanswered. On the agent step, or under Private's Advanced where there is no agent step.
 * "Be scored" is asked only after a yes, and only where there is an agent: a device without one refuses every grant.
 */
@Composable
internal fun TracesQuestions(s: SetupUiState, env: SetupEnv, onAgent: Boolean) {
    val t = s.changes.traces
    ChoiceYesNo(
        tag = if (onAgent) SetupTags.AGENT_TRACES else SetupTags.PRIVATE_TRACES,
        question = localizedString("mobile.setup_traces_question"),
        value = t.share,
        onChange = { v -> env.vm.edit { it.copy(traces = TraceAnswers(share = v, beScored = if (v) it.traces.beScored else null)) } },
        detail = localizedString("mobile.setup_traces_detail"),
    )
    if (onAgent && t.share == true) {
        ChoiceYesNo(
            tag = SetupTags.AGENT_SCORED,
            question = localizedString("mobile.setup_traces_scored"),
            value = t.beScored,
            onChange = { v -> env.vm.edit { it.copy(traces = it.traces.copy(beScored = v)) } },
            detail = localizedString("mobile.setup_traces_scored_detail"),
        )
    }
}
