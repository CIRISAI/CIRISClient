package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.models.SetupOptions
import ai.ciris.mobile.shared.models.SetupOptionsBody
import ai.ciris.mobile.shared.models.ShapeClass
import ai.ciris.mobile.shared.platform.SecureStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The Private step's view of the node's options (CSD-088 §2.5). The step reads `GET /v1/setup/options` and
 * draws what the node serves for THIS device's class. It writes nothing: the answers live in
 * [SetupChanges.privacy] and are sent once, at Apply ([ApplyItem.PRIVACY]).
 */
enum class PrivacyRead { IDLE, LOADING, OK, FAILED }

/** A refusal the node explained: drawn by [reasonId], with its [field]; [text] is only the English fallback. */
data class PrivacyRefusal(
    val reasonId: String?,
    val field: String?,
    val text: String?,
    val relaysPerLayer: List<Long> = emptyList(),
)

data class SetupPrivacyState(
    val read: PrivacyRead = PrivacyRead.IDLE,
    val options: SetupOptions? = null,
    /** The person's pick; null = the node's `default_position` stands (preselected, its cost on screen). */
    val shapingPick: String? = null,
    /** "Help others connect" turned off. Starts false: on, from the node's `relay.default`. */
    val relayOff: Boolean = false,
    /** Anonymous selected. Never preselected; only an available tier takes the pick. */
    val anonymousPick: Boolean = false,
    /** The person tapped the anonymous line while the node refuses it: the refusal is drawn, nothing is selected. */
    val anonymousAsked: Boolean = false,
) {
    /** The position in force: the pick, else the node's default. Null = nothing preselected (two networks that differ). */
    val shapingPosition: String? get() = shapingPick ?: options?.shaping?.defaultPosition

    /** Helping is drawn as a control only for an adult, where the node lets it be turned off, and not under anonymous. */
    fun relayDrawn(adult: Boolean): Boolean =
        adult && read == PrivacyRead.OK && options?.relay?.canOptOut == true && !anonymousPick

    /** Helping as a fact (a serve seat): a line, no control. */
    fun relayFact(adult: Boolean): Boolean =
        adult && read == PrivacyRead.OK && options?.relay?.isFact == true && !anonymousPick

    /** The anonymous line is a real option only where the node says the tier is available. */
    fun anonymousSelectable(adult: Boolean): Boolean =
        adult && read == PrivacyRead.OK && options?.anonymous?.available == true

    /** The anonymous line is drawn for an adult whenever the node answered; below the floor a tap draws the refusal. */
    fun anonymousDrawn(adult: Boolean): Boolean =
        adult && read == PrivacyRead.OK && options?.anonymous != null

    /**
     * What is sent, or null when nothing can be: the node's answer has no position to preselect and the person
     * has not picked one. A member whose control was not drawn is the node's own default (CSD-088 §2.5: four
     * writes, one route, because a value the person was not shown is not one they chose).
     */
    fun bodyFor(announce: Boolean, adult: Boolean): SetupOptionsBody? {
        if (read != PrivacyRead.OK) return null
        val position = shapingPosition ?: return null
        val relay = when {
            relayDrawn(adult) -> !relayOff
            // anonymous selected, a serve seat, a minor: the node's default at this position, else on.
            else -> options?.relay?.defaultByPosition?.get(position) ?: true
        }
        return SetupOptionsBody(
            announce = announce,
            shaping = position,
            relay = relay,
            anonymous = anonymousPick && anonymousSelectable(adult),
        )
    }
}

/**
 * Figures for one position, from the node's row for this device's class. Null where the node served none
 * (a missing member is never drawn as zero). Pure: the screen only puts them in words.
 */
data class PrivacyFigures(
    val latencySeconds: Double?,
    val bytesPerSecond: Long?,
    val monthlyBytes: Long?,
    val file1MbSeconds: Double?,
) {
    companion object {
        fun of(row: ShapeClass?): PrivacyFigures = PrivacyFigures(
            latencySeconds = row?.meanLatencyMs?.let { it / 1000.0 },
            bytesPerSecond = row?.bytesPerSecond,
            monthlyBytes = row?.monthlyCoverBytes,
            file1MbSeconds = row?.file1MbMs?.let { it / 1000.0 },
        )

        /** One decimal at most, none when whole: 0.5, 4, 150. */
        fun number(d: Double): String {
            val tenths = kotlin.math.round(d * 10).toLong()
            return if (tenths % 10 == 0L) (tenths / 10).toString() else "${tenths / 10}.${tenths % 10}"
        }

        /** Decimal units (the node's counts are bytes): GB from a billion, else MB. Returns the number and which unit. */
        fun data(bytes: Long): Pair<String, Boolean> =
            if (bytes >= 1_000_000_000L) number(bytes / 1e9) to true else number(bytes / 1e6) to false
    }
}

/**
 * The person's answer to "Local communities tied to where you are", asked on JOIN. An INTENT: kept on this
 * device only, sent nowhere. It is not the answer to any location grant and never stands in for one.
 */
enum class LocalCommunityIntent { UNANSWERED, YES, NO }

/** The device-only holder of [LocalCommunityIntent] over [SecureStorage] (key `local_community_intent`; absent = unanswered). */
class LocalCommunityIntentStore(
    private val read: suspend () -> String? = { null },
    private val write: suspend (String) -> Unit = {},
) {
    private val _intent = MutableStateFlow(LocalCommunityIntent.UNANSWERED)
    val intent: StateFlow<LocalCommunityIntent> = _intent.asStateFlow()

    suspend fun load() {
        _intent.value = decode(read())
    }

    suspend fun set(value: LocalCommunityIntent) {
        _intent.value = value
        write(encode(value))
    }

    companion object {
        const val STORAGE_KEY = "local_community_intent"
        fun stored(storage: SecureStorage) = LocalCommunityIntentStore(
            read = { storage.get(STORAGE_KEY).getOrNull() },
            write = { storage.save(STORAGE_KEY, it) },
        )
        fun encode(v: LocalCommunityIntent): String = when (v) {
            LocalCommunityIntent.YES -> "yes"
            LocalCommunityIntent.NO -> "no"
            LocalCommunityIntent.UNANSWERED -> ""
        }
        fun decode(raw: String?): LocalCommunityIntent = when (raw?.trim()) {
            "yes" -> LocalCommunityIntent.YES
            "no" -> LocalCommunityIntent.NO
            else -> LocalCommunityIntent.UNANSWERED
        }
    }
}
