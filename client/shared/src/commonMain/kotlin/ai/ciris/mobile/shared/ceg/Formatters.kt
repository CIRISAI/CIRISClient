package ai.ciris.mobile.shared.ceg

import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.ui.nav.CohortScope
import ai.ciris.mobile.shared.ui.theme.Tone
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * FORMATTERS — from a dimension and a value to what a person reads.
 *
 * Pure Kotlin, no Color: a formatted value names a [Tone] and the theme
 * resolves it. Polarity is a visual rule enforced HERE, not in each card:
 * a violation marker refuses a non-negative score and a positive-only accrual
 * refuses a negative one, and the refusal renders as an error, never as a
 * flattering number.
 */
sealed interface Formatted {
    data class Text(val text: String, val mono: Boolean = false, val tone: Tone = Tone.INK) : Formatted
    /** The value contradicts the family's polarity. Rendered as an error, never coerced. */
    data class Refused(val reason: String) : Formatted
}

/** `abcd1234…wxyz` — the mono short form of a key id; the full id is always a tap away. */
fun shortKey(keyId: String, head: Int = 8, tail: Int = 4): String =
    keyBody(keyId).let { if (it.length <= head + tail + 1) it else it.take(head) + "…" + it.takeLast(tail) }

/**
 * A key id without its scheme. On 0.6 every key id is
 * `urn:ietf:params:oauth:ckt:sha-256:<43 characters>`, so the first characters
 * of the whole id are the same for everyone: a short form is cut from the part
 * after the last colon. A 0.5 id has no colon and is returned as it is.
 */
fun keyBody(keyId: String): String = if (keyId.startsWith("urn:")) keyId.substringAfterLast(':') else keyId

/** The head of a key id as a stand-in name where the person has given none: `AbCdEf123456…`. */
fun keyLabel(keyId: String, head: Int = 12): String = keyBody(keyId).let { if (it.length <= head) it else it.take(head) + "…" }

/**
 * WHAT A PERSON IS CALLED ON SCREEN (CIRISClient#373) — one rule, one place.
 *
 * The name they were saved under, else their fedID, else the head of their key
 * as a last resort. A URN or a thumbprint is an audit fact and belongs behind a
 * details tap; in a header, a sender label or a People row it reads as noise.
 *
 * The names come from the contacts list, which is the one source: whoever
 * loads it calls [PersonNames.learn], and every screen reads [personName].
 */
object PersonNames {
    private val names = androidx.compose.runtime.mutableStateMapOf<String, String>()

    /** Replace what is known from a fresh contacts list. */
    fun learn(known: Map<String, String>) {
        names.keys.retainAll(known.keys)
        names.putAll(known)
    }

    /**
     * The owner's OWN federation ID and the name they gave it at setup. Kept
     * apart from the contacts' names, which a fresh contacts list replaces.
     * A 0.6 node holds no readable name for a person, so this device keeps
     * the one its owner typed. A blank or URN-shaped name is not a name.
     */
    private val own = androidx.compose.runtime.mutableStateMapOf<String, String>()

    fun learnOwn(keyId: String, name: String) {
        val n = name.trim()
        if (keyId.isBlank() || n.isEmpty() || n.startsWith("urn:")) return
        own[keyId] = n
    }

    /** `keyId\nname`, the form [learnOwn]'s pair is stored in; null when it is not one. */
    fun ownStored(keyId: String, name: String): String = keyId + "\n" + name.trim()

    fun learnOwnStored(stored: String?) {
        val parts = stored?.split("\n", limit = 2) ?: return
        if (parts.size == 2) learnOwn(parts[0], parts[1])
    }

    internal fun of(keyId: String): String? = own[keyId] ?: names[keyId]

    /** The name this device holds for its owner's own ID, if any. */
    fun ownOf(keyId: String): String? = own[keyId]

    const val OWN_STORE_KEY = "own_fed_id_name"
}

/**
 * A name the node gave that may be a key id in disguise (`root:urn:ietf:…`):
 * the person's known name if it is one, else the short head. A plain name is
 * returned as it is.
 */
fun friendlyName(raw: String): String {
    val i = raw.indexOf("urn:")
    if (i < 0) return raw
    return personName(raw.substring(i))
}

/** The name to show for [keyId]: saved name or fedID if known, else [keyLabel]. */
fun personName(keyId: String): String = PersonNames.of(keyId) ?: keyLabel(keyId)

/**
 * The 7→5 fold documented on [CohortScope]: a wire `cohort_scope` to the circle that shows it.
 *
 * CC rc5's seven tokens are `self / family / community / affiliations /
 * species / biosphere / federation` (CC 2.x table). `biosphere` is the living
 * community and is what producers emit; `planet` is read too, as the
 * colloquial alias CC 4.1 uses, so an older producer still lands somewhere.
 * A canonical token that resolves to null is a receipt with no circle, so
 * every one of the seven must resolve.
 */
fun cohortScopeOf(wire: String): CohortScope? = when (wire.trim().lowercase()) {
    "self" -> CohortScope.AGENT
    "family" -> CohortScope.FAMILY
    "community", "affiliations" -> CohortScope.GLOBAL_COMMUNITIES
    "species", "biosphere", "planet", "federation" -> CohortScope.GLOBAL_COMMONS
    else -> null
}

/** `2026-03-14` — the plain date a receipt or a row shows. */
fun formatDate(instant: Instant, zone: TimeZone = TimeZone.currentSystemDefault()): String {
    val d = instant.toLocalDateTime(zone).date
    return d.toString()
}

/** The plain label for a dimension: its gloss key when glossed, else the registry description, else the prefix. */
fun Dimension.plainLabel(l: LocalizationManager?, binds: Map<String, String> = emptyMap()): String {
    val fromKey = labelKey?.let { l?.getString(it) }
    if (fromKey != null && fromKey != labelKey) return fromKey
    if (description.isNotBlank()) return description
    return bind(binds)
}

/** What the renderer says about a wire score. */
fun Renderer.format(score: Double?, l: LocalizationManager?, segmentTail: String? = null): Formatted {
    fun t(key: String, fallback: String): String = l?.getString(key)?.takeIf { it != key } ?: fallback
    return when (this) {
        Renderer.VIOLATION_MARKER -> when {
            score == null -> Formatted.Refused("no score")
            score >= 0.0 -> Formatted.Refused("a violation marker cannot be non-negative ($score)")
            score <= -1.0 -> Formatted.Text(t("ceg.renderer.violation", "Crossed a line"), tone = Tone.DANGER)
            else -> Formatted.Text(t("ceg.renderer.partial_violation", "Partly crossed a line"), tone = Tone.DANGER)
        }
        Renderer.POSITIVE_ONLY_ACCRUAL -> when {
            score == null -> Formatted.Refused("no count")
            score < 0.0 -> Formatted.Refused("a positive-only accrual cannot be negative ($score)")
            else -> Formatted.Text(trimNumber(score), mono = true, tone = Tone.INK)
        }
        Renderer.BOOLEAN_VIA_SCORE -> when {
            score == null -> Formatted.Text(t("ceg.renderer.indeterminate", "Indeterminate"), tone = Tone.DIM)
            score > 0.0 -> Formatted.Text(t("ceg.renderer.verified", "Verified"), tone = Tone.OK)
            score < 0.0 -> Formatted.Text(t("ceg.renderer.not_verified", "Not verified"), tone = Tone.DANGER)
            else -> Formatted.Text(t("ceg.renderer.indeterminate", "Indeterminate"), tone = Tone.DIM)
        }
        Renderer.SIGNED_SCORE -> when {
            score == null -> Formatted.Refused("no score")
            score > 0.0 -> Formatted.Text("+" + trimNumber(score), mono = true, tone = Tone.OK)
            score < 0.0 -> Formatted.Text(trimNumber(score), mono = true, tone = Tone.DANGER)
            else -> Formatted.Text("0", mono = true, tone = Tone.DIM)
        }
        Renderer.CONSENT_LEAF -> when (segmentTail?.lowercase()) {
            "granted" -> Formatted.Text(t("ceg.renderer.granted", "Granted"), mono = true, tone = Tone.OK)
            "revoked" -> Formatted.Text(t("ceg.renderer.revoked", "Revoked"), mono = true, tone = Tone.DANGER)
            "expired" -> Formatted.Text(t("ceg.renderer.expired", "Expired"), mono = true, tone = Tone.DIM)
            null -> Formatted.Refused("a consent leaf needs its leaf")
            else -> Formatted.Text(segmentTail, mono = true)
        }
        Renderer.ENUMERATED_CHIP, Renderer.STATE_PILL ->
            if (segmentTail.isNullOrBlank()) Formatted.Refused("an enumerated value needs its segment")
            else Formatted.Text(segmentTail, mono = true)
        Renderer.CONFIG_RECORD -> Formatted.Text(
            listOfNotNull(segmentTail, t("ceg.renderer.self_report", "Self-report")).joinToString(" · "),
            mono = true, tone = Tone.DIM,
        )
        Renderer.CONTENT_REFERENCE, Renderer.RELATION_EDGE, Renderer.SETTLEMENT_RECEIPT ->
            Formatted.Text(segmentTail ?: score?.let(::trimNumber) ?: "", mono = true)
    }
}

private fun trimNumber(v: Double): String {
    val s = v.toString()
    return if (s.endsWith(".0")) s.dropLast(2) else s
}
