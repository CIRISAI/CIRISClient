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

    /**
     * Names a room's own row gave for its members (`members[].display_name`, server 0.6.7), by room key and
     * by person. Kept apart from the contacts' names: a fresh contacts list replaces those, and a room member
     * need not be a contact. A contact's name wins over these.
     */
    private val roomNames = androidx.compose.runtime.mutableStateMapOf<String, String>()

    fun learnRoomMembers(known: Map<String, String>) {
        for ((k, v) in known) if (k.isNotBlank() && v.isNotBlank() && !v.startsWith("urn:")) roomNames[k] = v
    }

    /** Forget everything a session taught (sign-out): the next person must not read this one's names. */
    fun forgetRoomMembers() = roomNames.clear()

    /** Forget every name, the owner's own included: Start over and Erase everything. */
    fun forgetAll() {
        names.clear()
        own.clear()
        roomNames.clear()
    }

    /**
     * What is DRAWN for [keyId]. The owner's own name goes through the test-mode display override
     * ([ai.ciris.mobile.shared.testing.TestDisplayName], a marketing scene's name), which outside test mode is the
     * name itself. [ownOf], which is what reaches the node (OwnNameSync), never does.
     */
    internal fun of(keyId: String): String? =
        own[keyId]?.let { ai.ciris.mobile.shared.testing.TestDisplayName.shown(it) } ?: names[keyId] ?: roomNames[keyId]

    /** The name this device knows for [keyId] (the owner's own, or a contact's), or null: never a key. */
    fun known(keyId: String): String? = of(keyId)

    /** The name this device holds for its owner's own ID, if any. */
    fun ownOf(keyId: String): String? = own[keyId]

    /** The owner's own name, whatever their ID is, where exactly one is known. */
    fun anyOwn(): String? = own.values.singleOrNull()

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

/** [friendlyName], or null where it would be the stated fallback: for a line that can simply leave the name out. */
fun friendlyNameOrNull(raw: String): String? {
    val i = raw.indexOf("urn:")
    return if (i < 0) raw else PersonNames.of(raw.substring(i))
}

/**
 * The name to show for [keyId]: the saved or served name if known, else the stated fallback
 * "someone you haven't named yet" (CIRISClient#406). Never the key: a key id, a urn or a row
 * hash goes only in a details or copy affordance, so a sentence built from this reads as a person.
 */
fun personName(keyId: String): String = PersonNames.of(keyId) ?: unnamedPerson()

/**
 * WHO A CONFIRM IS ABOUT (CIRISClient#414): the person's name, or "Someone you haven't named yet", then the
 * head of their key. A confirm's first fact was the whole urn. The head stays because it is what tells two
 * people with one name apart on the sheet that acts on one of them; the whole key is behind the row's receipt.
 */
fun personFact(name: String?, keyId: String): String {
    val who = name?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("urn:") } ?: unnamedPersonTitle()
    val head = keyBody(keyId).take(12)
    return if (head.isEmpty()) who else "$who · $head…"
}

/**
 * The detail to draw under [title], or null when it would say the same thing again (CIRISClient#414: a
 * truncated contact code read "didn't come through whole" twice, the bundle's line and then the node's own
 * English for the same reason id). Compared on letters and digits, so punctuation and case do not hide a repeat.
 */
fun distinctDetail(title: String, detail: String?): String? {
    val d = detail?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    fun bare(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
    val a = bare(title)
    val b = bare(d)
    if (b.isEmpty() || a == b || (a.isNotEmpty() && (a.contains(b) || b.contains(a)))) return null
    return d
}

/** "someone you haven't named yet", for the middle of a sentence ("You and {who}", "written by {who}"). */
fun unnamedPerson(): String = stated("mobile.person_unnamed", "someone you haven't named yet")

/** "Someone you haven't named yet", standing alone (a chat's title, a row's title). */
fun unnamedPersonTitle(): String = stated("mobile.person_unnamed_title", "Someone you haven't named yet")

/** A bundle line read outside composition; the English when no bundle is loaded (tests, early start). */
private fun stated(key: String, english: String): String =
    ai.ciris.mobile.shared.localization.LocalizationHelper.getString(key).takeIf { it != key && it.isNotBlank() } ?: english

/**
 * WHAT A DEVICE IS CALLED (CIRISClient#406): the label its owner gave it, for this person's own
 * devices only, learned wherever a roster of them is read (My devices, the self roster, the
 * contact code's device list). "attested by" names a device by this ("your laptop"), never by key.
 */
object DeviceNames {
    private val labels = androidx.compose.runtime.mutableStateMapOf<String, String>()

    fun learn(keyId: String, label: String?) {
        val l = label?.trim()
        if (keyId.isBlank() || l.isNullOrEmpty() || l.startsWith("urn:")) return
        labels[keyId] = l
    }

    /** The label of one of this person's own devices, or null. */
    fun of(keyId: String): String? = labels[keyId]
}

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

/**
 * When a message was written, as its row shows it and its copy writes it (CSD-091): the local time, `14:05`, on
 * the day it is read, and `2026-03-14 14:05` on any other day. The node sends the instant with its offset and to
 * the millisecond (`2026-12-21T04:15:21.657+00:00`): a record, not something to read in a conversation, and it
 * stays in the details the message opens. A value that does not parse as an instant is shown as it was sent.
 */
fun messageTime(
    asserted: String,
    now: Instant = kotlinx.datetime.Clock.System.now(),
    zone: TimeZone = TimeZone.currentSystemDefault(),
): String {
    val at = runCatching { Instant.parse(asserted.trim()) }.getOrNull() ?: return asserted
    val local = at.toLocalDateTime(zone)
    val hm = "${local.hour.toString().padStart(2, '0')}:${local.minute.toString().padStart(2, '0')}"
    return if (local.date == now.toLocalDateTime(zone).date) hm else "${local.date} $hm"
}

/** A moment to the second, local time, `14:05:09`: the steps of one answer lie seconds apart (the timeline of CSD-010). */
fun momentTime(at: Instant, zone: TimeZone = TimeZone.currentSystemDefault()): String {
    val local = at.toLocalDateTime(zone)
    return listOf(local.hour, local.minute, local.second).joinToString(":") { it.toString().padStart(2, '0') }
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

/** [asserted] (`2026-12-25T10:05:00Z`) as day and time where the person is: `2026-12-25 11:05`. What can't be read as a time stands as it came. */
fun timeHere(asserted: String, zone: TimeZone = TimeZone.currentSystemDefault()): String = runCatching {
    val t = Instant.parse(asserted.trim()).toLocalDateTime(zone)
    "${t.date} ${t.hour.toString().padStart(2, '0')}:${t.minute.toString().padStart(2, '0')}"
}.getOrElse { asserted.take(16).replace('T', ' ') }
