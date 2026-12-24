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
import androidx.compose.material3.Text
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
import ai.ciris.mobile.shared.ui.nav.NavSurface
import ai.ciris.mobile.shared.ui.screens.graph.CellVizState
import ai.ciris.mobile.shared.ui.theme.CIRISColors
import ai.ciris.mobile.shared.platform.rememberTestableScrollState

/**
 * "Health & Reputation" — the agent's CIRIS Capacity Score, surfaced as a
 * proper card in the new Epistemic Commons nav (2.9.4 promotion: moved out
 * of the InteractScreen badge popup).
 *
 * Data source: `InteractViewModel.cellVizState: StateFlow<CellVizState>`,
 * which already polls `/v1/my-data/capacity?scope=both`. The caller (the
 * app shell) hoists that flow and passes the current value here — no new
 * fetch path. See `graph/CellVizState.kt` for the data model and the
 * §5a TODO in CELL_VIZ_REDESIGN for the local-vs-fleet split rationale.
 *
 * **Anti-Goodhart constraint** (FSD-002 §4.7): capacity scores are an
 * **operator-facing render** only. The agent itself never reads its own
 * capacity. This screen surfaces local + fleet to the user; the underlying
 * StateFlow is similarly excluded from the agent's prompt context.
 *
 * Federation-signed capacity attestations (the full `capacity:*` namespace
 * per FSD-002 §3.5.4 — cohort-conformity, manifold-conformity, distributive
 * access, etc.) ship in a later 2.9.X patch when CIRISLensCore#25 closes.
 * The card pins that as a "Federation attestations" sub-section gated by
 * the substrate issue so users see the architecture even though local+fleet
 * gives them the score number today.
 */
@Composable
fun HealthReputationScreen(
    state: CellVizState,
    onIssueClick: (String) -> Unit = {},
) {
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
            HealthHeader(state)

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

            // Composite score hero
            CompositeScoreHero(state)

            // Five-factor breakdown
            Text(
                text = "Five-factor breakdown",
                color = CIRISColors.TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.0.sp,
                modifier = Modifier.padding(top = 8.dp),
            )
            FactorRow("C", "Core identity", factorReading(state, state.c), "Consistency — no contradictions, identity stable.")
            FactorRow("I_int", "Integrity", factorReading(state, state.iInt), "All traces signed and chain-verified.")
            FactorRow("R", "Resilience", factorReading(state, state.r), "No drift from baseline behavior.")
            FactorRow("I_inc", "Incompleteness awareness", factorReading(state, state.iInc), "Calibrated and defers when unsure.")
            FactorRow("S", "Sustained coherence", factorReading(state, state.s), "Ethical faculties passing; σ-maturity climbing with use.")

            // The σ-maturity explainer (lifted from the old popup)
            CapacityMaturityNote(state)

            // Federation-attestations sub-section (LensCore merged in-tree)
            Spacer(Modifier.height(8.dp))
            FederationAttestationsSection(state = state)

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
                    text = "Read the full spec",
                    color = CIRISColors.AccentCyan,
                    fontSize = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun HealthHeader(state: CellVizState) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = NavSurface.HealthReputation.label,
            color = CIRISColors.TextPrimary,
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        CategoryPill(category = if (state.isPreFetch) "pending" else state.category)
    }
}

@Composable
private fun CategoryPill(category: String) {
    val (bg, fg, label) = when (category.lowercase()) {
        "high_capacity" -> Triple(CIRISColors.SignetTeal.copy(alpha = 0.15f), CIRISColors.SignetTeal, "HIGH CAPACITY")
        "healthy" -> Triple(CIRISColors.SignetTeal.copy(alpha = 0.15f), CIRISColors.SignetTeal, "HEALTHY")
        "moderate" -> Triple(CIRISColors.BusTool.copy(alpha = 0.15f), CIRISColors.BusTool, "MODERATE")
        "high_fragility" -> Triple(CIRISColors.StatusWarn.copy(alpha = 0.15f), CIRISColors.StatusWarn, "HIGH FRAGILITY")
        "pending" -> Triple(CIRISColors.BusTool.copy(alpha = 0.15f), CIRISColors.BusTool, "WARMING UP")
        else -> Triple(CIRISColors.TextDim.copy(alpha = 0.15f), CIRISColors.TextDim, category.uppercase())
    }
    Box(
        modifier = Modifier
            .testableResting(tag = "chip_health_reputation_category", text = label)
            .clip(RoundedCornerShape(50))
            .background(bg)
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
private fun CompositeScoreHero(state: CellVizState) {
    val hasLocal = state.localScore != null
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "COMPOSITE SCORE",
                        color = CIRISColors.TextDim,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (state.isPreFetch) "—" else fmt(state.compositeScore),
                        color = CIRISColors.TextPrimary,
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.testable("stat_health_reputation_composite", if (state.isPreFetch) "—" else fmt(state.compositeScore)),
                    )
                    if (!state.isPreFetch && hasLocal) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            // Fleet only from a federation read; after the local
                            // fallback the composite IS the local score, and
                            // printing it as "Fleet" would claim a read.
                            text = "Local: ${fmt(state.localScore!!)} · Fleet: " +
                                (if (state.federationDataPresent) fmt(state.compositeScore) else "—"),
                            color = CIRISColors.TextSecondary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.testable("stat_health_reputation_local", fmt(state.localScore!!)),
                        )
                    }
                }
                Surface(
                    color = CIRISColors.SignetTeal.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.testableResting(tag = "chip_health_reputation_provenance", text = if (hasLocal) "LOCAL + FLEET" else "FLEET ONLY"),
                ) {
                    Text(
                        text = if (hasLocal) "LOCAL + FLEET" else "FLEET ONLY",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        color = CIRISColors.SignetTeal,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
            if (!state.isPreFetch) {
                LinearProgressIndicator(
                    progress = { state.compositeScore.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = CIRISColors.AccentCyan,
                    trackColor = CirisTheme.tokens.sunken,
                )
            }
            // FRAGILITY — only when measurably elevated, and restored here.
            //
            // The redesigned hero ended at the progress bar and nothing in this
            // file read `fragilityIndex` any more, while the API and
            // InteractViewModel still populate it. That silently removed the
            // only precise elevated-fragility warning on this surface — an
            // unbounded risk signal, dropped by a layout change.
            if (!state.isPreFetch && state.fragilityIndex > 1.2f) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Fragility index: ${fmt2(state.fragilityIndex)}",
                    color = CIRISColors.StatusWarn,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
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
    /** The formatted reading, or null when the factor was not read. */
    score: String?,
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
                text = score ?: "—",
                modifier = Modifier.testable("factor_value_${symbol.lowercase()}", score ?: "—"),
                color = if (score != null) CIRISColors.AccentCyan else CIRISColors.TextDim,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

@Composable
private fun CapacityMaturityNote(state: CellVizState) {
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
                text = "σ-maturity tracks behavioral stability over time. As the agent completes interactions, sustained coherence confidence climbs.",
                color = CIRISColors.TextDim,
                fontSize = 11.sp,
                lineHeight = 15.sp,
            )
        }
    }
}

/** Which state the one capacity read is in (CSD-004). Until an answer or a failure this holds nothing that says whether it was asked. */
private fun readingState(state: CellVizState): String = when {
    state.isPreFetch -> "loading"
    state.federationDataPresent -> "populated"
    else -> "error"
}

@Composable
private fun FederationAttestationsSection(state: CellVizState) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(CIRISColors.BackgroundDarker.copy(alpha = 0.5f))
            .border(1.dp, CirisTheme.tokens.hairline, RoundedCornerShape(10.dp))
            .padding(14.dp)
            .testable("card_federation_capacity_attestations")
            .testable("state_health_reputation_reading", readingState(state)),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Federation attestations",
                color = CIRISColors.TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            if (state.isPreFetch) {
                Surface(
                    color = CIRISColors.BusTool.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(4.dp),
                ) {
                    Text(
                        text = "WARMING UP",
                        color = CIRISColors.BusTool,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.0.sp,
                        modifier = Modifier
                            .testable("federation_capacity_warming_up")
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            } else if (!state.federationDataPresent) {
                // THE FETCH FINISHED; IT DID NOT SUCCEED. refreshCapacity()
                // clears isPreFetch in its catch branch too, after computing a
                // local score from service health — so keying LIVE on
                // `!isPreFetch` announced federation detectors precisely when
                // the federation call had failed.
                Surface(
                    color = CIRISColors.BusTool.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(4.dp),
                ) {
                    Text(
                        text = "LOCAL ONLY",
                        color = CIRISColors.BusTool,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.0.sp,
                        modifier = Modifier
                            .testable("federation_capacity_local_only")
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            } else {
                Surface(
                    color = CIRISColors.SignetTeal.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(4.dp),
                ) {
                    Text(
                        text = "LIVE",
                        color = CIRISColors.SignetTeal,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.0.sp,
                        modifier = Modifier
                            .testable("federation_capacity_live")
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
        Text(
            text = when {
                state.isPreFetch ->
                    "Node capacity detectors warming up. Sustained coherence and manifold conformity readings will appear once initial metrics settle."
                !state.federationDataPresent ->
                    "Federation capacity standing is UNAVAILABLE — /v1/my-data/capacity did not answer, so the score above is a local " +
                        "service-health estimate. Manifold conformity and distributive access detectors are not reporting."
                else ->
                    "Active federation capacity standing (capacity:sustained_coherence:v1). Coherence ratchet, manifold conformity, and distributive access detectors running in node core."
            },
            color = CIRISColors.TextDim,
            fontSize = 11.sp,
            lineHeight = 16.sp,
        )
    }
}

/**
 * One factor as drawn: its value only when the five factors were READ from the
 * federation, otherwise null ("—").
 *
 * Before a fetch [CellVizState] holds DEFAULT (1.0 everywhere), and after a
 * failed or local-only fetch the factors are still those defaults. The hero
 * already drew "—" pre-fetch while five rows drew 1.00 under it — the screen
 * asserted `min(1,1,1,1,1) = —` (CSD-044). A factor nobody measured is not 1.00.
 */
internal fun factorReading(state: CellVizState, score: Float): String? =
    if (state.isPreFetch || !state.federationDataPresent) null else fmt(score)

// Integer-math formatter — String.format is JVM-only in commonMain.
private fun fmt(v: Float): String {
    val hundredths = (v.coerceIn(0f, 1f) * 100f + 0.5f).toInt()
    val whole = hundredths / 100
    val frac = hundredths % 100
    val fracStr = if (frac < 10) "0$frac" else "$frac"
    return "$whole.$fracStr"
}

// Same formatter for unbounded values like fragility (capped at 9.99 for display).
private fun fmt2(v: Float): String {
    val capped = v.coerceIn(0f, 9.99f)
    val hundredths = (capped * 100f + 0.5f).toInt()
    val whole = hundredths / 100
    val frac = hundredths % 100
    val fracStr = if (frac < 10) "0$frac" else "$frac"
    return "$whole.$fracStr"
}

/**
 * Deprecated overload — kept as the no-arg path for callers wired up before
 * the state-hoisted version landed. Renders a Coming Soon placeholder; new
 * callers should use the [state]-taking overload above.
 *
 * Once the CIRISApp.kt rewire wires every callsite through the state-hoisted
 * shape, delete this overload.
 */
/**
 * Deprecated overload — kept as the no-arg path for callers wired up before
 * the state-hoisted version landed. Renders the live card with default state.
 */
@Deprecated(
    message = "Use the overload that takes CellVizState — the score now ships as a real card.",
    replaceWith = ReplaceWith("HealthReputationScreen(state, onIssueClick)"),
)
@Composable
fun HealthReputationScreen(onIssueClick: (String) -> Unit = {}) {
    HealthReputationScreen(
        state = CellVizState(),
        onIssueClick = onIssueClick,
    )
}
