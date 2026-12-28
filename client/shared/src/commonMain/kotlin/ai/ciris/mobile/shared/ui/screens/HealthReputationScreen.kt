package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.ui.theme.CirisTheme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableResting
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.theme.CIRISColors
import ai.ciris.mobile.shared.ui.theme.InstrumentTokens
import ai.ciris.mobile.shared.ui.theme.LocalCirisTokens
import ai.ciris.mobile.shared.platform.rememberTestableScrollState

/**
 * "Health & Reputation" — the agent's CIRIS Capacity Score, surfaced as a
 * proper card in the new Epistemic Commons nav (2.9.4 promotion: moved out
 * of the InteractScreen badge popup).
 *
 * Data source: `InteractViewModel.capacity: StateFlow<CapacityReading>`,
 * which already polls `/v1/my-data/capacity?scope=both`. The caller (the
 * app shell) hoists that flow and passes the current value here — no new
 * fetch path. Every number is the answer's own; where there is no answer
 * there is a dash and the reason, never a number of this app's (CSD-004).
 *
 * **Anti-Goodhart constraint** (FSD-002 §4.7): capacity scores are an
 * **operator-facing render** only. The agent itself never reads its own
 * capacity. This screen surfaces local + fleet to the user; the underlying
 * StateFlow is similarly excluded from the agent's prompt context.
 *
 * Federation-signed capacity attestations (the full `capacity:*` namespace
 * per FSD-002 §3.5.4 — cohort-conformity, manifold-conformity, distributive
 * access, etc.) ship in a later 2.9.X patch when CIRISLensCore#25 closes.
 * No route serves one today, so this page names none.
 */
@Composable
fun HealthReputationScreen(
    reading: CapacityReading,
    /** The probed mode names no AI assistant here. False while the mode is not known: that is not "none". */
    noAssistant: Boolean = false,
    /** Asks for the score again, after a read that gave none: the page has no refresh, and the next timed read can be 15 minutes away. */
    onRetry: () -> Unit,
    onIssueClick: (String) -> Unit = {},
) {
    // The page paints its own dark ground in both appearances, so what it takes from the theme is the dark ground's too.
    CompositionLocalProvider(LocalCirisTokens provides InstrumentTokens) { HealthReputationPage(reading, noAssistant, onRetry) }
}

@Composable
private fun HealthReputationPage(reading: CapacityReading, noAssistant: Boolean, onRetry: () -> Unit) {
    val scroll = rememberTestableScrollState()
    val uriHandler = LocalUriHandler.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CIRISColors.BackgroundDark)
            .testTag("screen_health_reputation"),
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .padding(24.dp)
                .verticalScroll(scroll)
                .align(Alignment.TopCenter),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Title + category pill
            HealthHeader(if (noAssistant) CapacityReading.Idle else reading)

            // CSD-044: CC 4.3 rule 2 says reputation is "relative and positional,
            // never a single global score". This card is placed in three circles
            // and shows the same agent-wide score in each, because no route serves
            // a per-cohort standing yet (CIRISLensCore#25). Say so, rather than let
            // the same number read as this circle's verdict.
            Text(
                text = localizedString("surfaces.health_reputation.not_per_circle"),
                color = CIRISColors.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                modifier = Modifier.testable("txt_capacity_not_per_circle"),
            )

            if (noAssistant) {
                // Nothing is asked and nothing is scored: one line, and no dash that looks like a number on its way (CSD-004).
                Text(
                    text = localizedString("surfaces.health_reputation.no_assistant"),
                    color = CIRISColors.TextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    modifier = Modifier.testable("txt_health_reputation_no_assistant"),
                )
            } else {
                // Composite score hero
                CompositeScoreHero(reading)

                // Five-factor breakdown
                Text(
                    text = localizedString("surfaces.health_reputation.factors"),
                    color = CIRISColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.0.sp,
                    modifier = Modifier.padding(top = 8.dp),
                )
                FactorRow("C", localizedString("surfaces.health_reputation.factor_c"), reading.scored { it.c }, localizedString("surfaces.health_reputation.factor_c_about"))
                FactorRow("I_int", localizedString("surfaces.health_reputation.factor_i_int"), reading.scored { it.iInt }, localizedString("surfaces.health_reputation.factor_i_int_about"))
                FactorRow("R", localizedString("surfaces.health_reputation.factor_r"), reading.scored { it.r }, localizedString("surfaces.health_reputation.factor_r_about"))
                FactorRow("I_inc", localizedString("surfaces.health_reputation.factor_i_inc"), reading.scored { it.iInc }, localizedString("surfaces.health_reputation.factor_i_inc_about"))
                FactorRow("S", localizedString("surfaces.health_reputation.factor_s"), reading.scored { it.s }, localizedString("surfaces.health_reputation.factor_s_about"))
            }

            // The σ-maturity explainer (lifted from the old popup)
            CapacityMaturityNote()

            // Whose numbers these are, or why there are none
            if (!noAssistant) {
                Spacer(Modifier.height(8.dp))
                ReadingSection(reading, onRetry)
            }

            // Spec link
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .testableClickable("btn_capacity_full_spec") {
                        uriHandler.openUri("https://ciris.ai/ciris-scoring/")
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = localizedString("surfaces.health_reputation.spec"),
                    color = CIRISColors.AccentCyan,
                    fontSize = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun HealthHeader(reading: CapacityReading) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = localizedString("nav.surface.health_reputation"),
            color = CIRISColors.TextPrimary,
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        (reading as? CapacityReading.Scored)?.category?.takeIf { it.isNotBlank() }?.let { CategoryPill(it) }
    }
}

/** The category the scoring service named, and only while its reading is held (CSD-004). One this app has no word for is drawn as sent. */
@Composable
private fun CategoryPill(category: String) {
    val (fg, label) = when (category.lowercase()) {
        "high_capacity" -> CIRISColors.SignetTeal to localizedString("surfaces.health_reputation.category_high_capacity")
        "healthy" -> CIRISColors.SignetTeal to localizedString("surfaces.health_reputation.category_healthy")
        "moderate" -> CIRISColors.BusTool to localizedString("surfaces.health_reputation.category_moderate")
        "high_fragility" -> CIRISColors.StatusWarn to localizedString("surfaces.health_reputation.category_high_fragility")
        else -> CIRISColors.TextDim to category
    }
    Box(
        modifier = Modifier
            .testableResting(tag = "chip_health_reputation_category", text = label)
            .clip(RoundedCornerShape(50))
            .background(fg.copy(alpha = 0.15f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
        )
    }
}

@Composable
private fun CompositeScoreHero(reading: CapacityReading) {
    val scored = reading as? CapacityReading.Scored
    val answered = reading as? CapacityReading.Answered
    val composite = reading.scored { it.composite }
    val own = answered?.localScore?.let { scoreWord(it) } ?: NOT_READ
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testable("card_capacity_composite"),
        color = CIRISColors.BackgroundDarker,
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, CirisTheme.tokens.hairline),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column {
                Text(
                    text = localizedString("surfaces.health_reputation.composite"),
                    color = CIRISColors.TextDim,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = composite,
                    color = CIRISColors.TextPrimary,
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.testable("stat_health_reputation_composite", composite),
                )
                Spacer(Modifier.height(2.dp))
                // The AI assistant's own score, as its answer gives it (CSD-044): never a reckoning of this app's.
                Text(
                    text = localizedString("surfaces.health_reputation.own_score", "n", own),
                    color = CIRISColors.TextSecondary,
                    fontSize = 11.sp,
                    modifier = Modifier.testable("stat_health_reputation_local", own),
                )
            }
            // Whose numbers the answer carries, by its own word (`metadata.scope`); without an answer nobody's.
            if (answered != null) {
                val scope = localizedString(
                    if (scored != null) "surfaces.health_reputation.scope_both" else "surfaces.health_reputation.scope_local"
                )
                Surface(
                    color = CIRISColors.SignetTeal.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.testableResting(tag = "chip_health_reputation_provenance", text = scope),
                ) {
                    Text(
                        text = scope,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        color = CIRISColors.SignetTeal,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
            if (scored != null) {
                LinearProgressIndicator(
                    progress = { scored.composite.toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = CIRISColors.AccentCyan,
                    trackColor = CirisTheme.tokens.sunken,
                )
            }
            // FRAGILITY — only when measurably elevated, and only from the
            // reading that sent it: an index from an earlier answer says
            // nothing about one that failed (CSD-004).
            val fragility = scored?.fragilityIndex
            if (fragility != null && fragility > 1.2) {
                Text(
                    text = localizedString("surfaces.health_reputation.fragility", "n", scoreWord(fragility)),
                    color = CIRISColors.StatusWarn,
                    fontSize = 11.sp,
                    modifier = Modifier.testable("txt_fragility_elevated"),
                )
            }
        }
    }
}

@Composable
private fun FactorRow(
    symbol: String,
    title: String,
    /** The factor as sent, or "—" when it was not read. */
    score: String,
    description: String,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testable("factor_row_${symbol.lowercase()}"),
        color = CIRISColors.BackgroundDarker,
        shape = RoundedCornerShape(10.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, CirisTheme.tokens.hairline),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(CirisTheme.tokens.sunken),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = symbol,
                    color = CIRISColors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = CIRISColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = description,
                    color = CIRISColors.TextSecondary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                )
            }
            Text(
                text = score,
                modifier = Modifier.testable("factor_value_${symbol.lowercase()}", score),
                color = if (score != NOT_READ) CIRISColors.AccentCyan else CIRISColors.TextDim,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

@Composable
private fun CapacityMaturityNote() {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testable("card_capacity_maturity"),
        color = CIRISColors.BackgroundDarker.copy(alpha = 0.6f),
        shape = RoundedCornerShape(10.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, CirisTheme.tokens.hairline),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "ℹ",
                color = CIRISColors.AccentCyan,
                fontSize = 14.sp,
            )
            Text(
                text = localizedString("surfaces.health_reputation.maturity"),
                color = CIRISColors.TextDim,
                fontSize = 11.sp,
                lineHeight = 15.sp,
            )
        }
    }
}

/**
 * Which state the one capacity read is in, and what that means (CSD-004's `reading`): what the answer is and nothing more.
 * It says nothing about detectors, because no answer of this route does.
 */
@Composable
private fun ReadingSection(reading: CapacityReading, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(CIRISColors.BackgroundDarker.copy(alpha = 0.5f))
            .border(1.dp, CirisTheme.tokens.hairline, RoundedCornerShape(10.dp))
            .padding(14.dp)
            .testable("card_federation_capacity_attestations")
            .testable("state_health_reputation_reading", reading.stateWord()),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = localizedString("surfaces.health_reputation.source"),
            color = CIRISColors.TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
        when (reading) {
            CapacityReading.Idle -> Unit
            CapacityReading.Loading ->
                StateBlock(ListState.Loading, tag = "state_health_reputation_reading__loading", inline = true)
            is CapacityReading.NotRead -> ReadFailureBlock(
                // Without the exception's own words: they are English, and a time-out's name the route.
                failure = (reading.failure as? ReadFailure.Failed)?.copy(detail = null) ?: reading.failure,
                tagPrefix = "federation_capacity",
                refusedTag = "state_health_reputation_reading__refused",
                inline = true,
                action = { CirisTextButton(localizedString("mobile.common_try_again"), tag = "btn_health_reputation_retry", onClick = onRetry) },
            )
            is CapacityReading.OwnScoreOnly ->
                ReadingLine(localizedString("surfaces.health_reputation.unknown"), "state_health_reputation_reading__unknown")
            is CapacityReading.Scored ->
                ReadingLine(localizedString("surfaces.health_reputation.populated", "template", reading.template ?: NOT_READ), "federation_capacity_live")
        }
    }
}

@Composable
private fun ReadingLine(text: String, tag: String) {
    Text(
        text = text,
        color = CIRISColors.TextDim,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        modifier = Modifier.testable(tag, text),
    )
}
