package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.localizedString
import androidx.compose.runtime.Composable
import kotlin.math.abs
import kotlin.math.roundToLong

/*
 * How a figure the AI assistant sent is written on Telemetry and on System, and one the device sent of itself on System:
 * in the person's language, with its unit from the bundle, and as an em dash where it was not sent. Never a 0 nobody
 * measured (CSD/5 L4).
 */

/** The bundle's word for a cognitive state, or null for one this app has no word for. */
internal fun cognitiveStateKey(state: String): String? = when (state.uppercase()) {
    "WORK" -> "mobile.interact_state_work"
    "PLAY" -> "mobile.interact_state_play"
    "SOLITUDE" -> "mobile.interact_state_solitude"
    "DREAM" -> "mobile.interact_state_dream"
    "WAKEUP" -> "mobile.interact_state_wakeup"
    "SHUTDOWN" -> "mobile.interact_state_shutdown"
    else -> null
}

/** A cognitive state; one this app doesn't know as it was sent, and "—" where none was read. */
@Composable
internal fun cognitiveStateWord(state: String?): String =
    if (state.isNullOrBlank()) NOT_READ else cognitiveStateKey(state)?.let { localizedString(it) } ?: state

/** A count. */
internal fun countWord(count: Number?): String = count?.toString() ?: NOT_READ

/** [value] rounded to [decimals] places: 0.018 is 0.02 and not 0.01, and a small one is never written "2.0E-4". */
internal fun decimalWord(value: Double, decimals: Int): String {
    val unit = (1..decimals).fold(1L) { acc, _ -> acc * 10 }
    val parts = (value * unit).roundToLong()
    val digits = "${abs(parts) / unit}.${(abs(parts) % unit).toString().padStart(decimals, '0')}"
    return if (parts < 0) "-$digits" else digits
}

/** A share of a hundred. */
@Composable
internal fun percentWord(percent: Int?): String =
    if (percent == null) NOT_READ else localizedString("mobile.unit_percent", mapOf("n" to percent.toString()))

/** An amount of memory, in megabytes. */
@Composable
internal fun megabytesWord(mb: Double?): String =
    if (mb == null) NOT_READ else localizedString("mobile.setup_privacy_unit_mb", mapOf("n" to mb.roundToLong().toString()))

/** An amount of disk, in megabytes below one gigabyte and in gigabytes with one decimal from there on. */
@Composable
internal fun diskWord(mb: Double?): String =
    if (mb == null || mb < 1024.0) megabytesWord(mb)
    else localizedString("mobile.setup_privacy_unit_gb", mapOf("n" to decimalWord(mb / 1024.0, 1)))

/**
 * What a file or a disk holds, from the bytes the device counted: megabytes, from a thousand on gigabytes with one decimal.
 * By thousands, as the device counts: a limit somebody set to 5 GB is 5 GB here too. A little is not written as 0 MB.
 */
@Composable
internal fun storedWord(bytes: Long): String = when {
    bytes in 1 until 1_000_000 -> localizedString("operator_ui.under_one_mb")
    bytes < 1_000_000_000 -> megabytesWord(bytes / 1_000_000.0)
    else -> localizedString("mobile.setup_privacy_unit_gb", mapOf("n" to decimalWord(bytes / 1_000_000_000.0, 1)))
}

/** [n], as it is to be read, with the unit of the bundle's [key]. */
@Composable
internal fun unitWord(key: String, n: String?): String = if (n == null) NOT_READ else localizedString(key, mapOf("n" to n))

/** How long something has run: days and hours, hours and minutes, or minutes. */
@Composable
internal fun durationWord(seconds: Double?): String {
    if (seconds == null || seconds < 0) return NOT_READ
    val minutes = (seconds / 60).toLong()
    val hours = minutes / 60
    val days = hours / 24
    return when {
        days > 0 -> localizedString("mobile.unit_days_hours", mapOf("d" to days.toString(), "h" to (hours % 24).toString()))
        hours > 0 -> localizedString("mobile.unit_hours_minutes", mapOf("h" to hours.toString(), "m" to (minutes % 60).toString()))
        else -> localizedString("mobile.unit_minutes", mapOf("m" to minutes.toString()))
    }
}
