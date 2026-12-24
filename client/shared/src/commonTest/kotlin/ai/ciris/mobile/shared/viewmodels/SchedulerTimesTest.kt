package ai.ciris.mobile.shared.viewmodels

import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** When a task runs, said only as far as the expression plainly says it (CSD-012). */
class SchedulerTimesTest {
    private fun words(expression: String) = TaskTime.of(expression, null)

    @Test
    fun a_plain_expression_is_put_into_words() {
        assertEquals(TaskTime.Daily("09:00"), words("0 9 * * *"))
        assertEquals(TaskTime.Daily("23:05"), words(" 5  23 * * * "))
        assertEquals(TaskTime.Weekly(1, "09:00"), words("0 9 * * 1"))
        assertEquals(TaskTime.Weekly(0, "18:30"), words("30 18 * * 0"))
        assertEquals(TaskTime.Weekly(0, "18:30"), words("30 18 * * 7"), "Sunday has two numbers")
        // The form's own ready-made time. It read "Daily at */2:00".
        assertEquals(TaskTime.EveryHours(2), words("0 */2 * * *"))
        assertEquals(TaskTime.EveryMinutes(15), words("*/15 * * * *"))
    }

    @Test
    fun any_other_expression_stays_the_expression() {
        val others = listOf(
            "0 */5 * * *", "*/7 * * * *", // the last wait of the day, or of the hour, is shorter
            "5 */2 * * *", "0 9-17 * * *", "0 9,17 * * *", "0 9 1 * *", "0 9 * 6 *", "0 9 * * 1-5", "0 9 * * MON",
            "0 24 * * *", "60 9 * * *", "0 9 * * 8", "30 0 9 * * *", "@daily", "",
        )
        for (other in others) assertEquals(TaskTime.Cron(other), words(other), "'$other'")
    }

    @Test
    fun a_time_or_none() {
        assertEquals(TaskTime.Once("2026-12-24T09:00:00Z"), TaskTime.of(null, "2026-12-24T09:00:00Z"))
        assertEquals(TaskTime.NotSaid, TaskTime.of(null, null))
    }

    /** 596,524 hours are 68 years: their milliseconds do not fit an Int, and the task was sent with a time in the past. */
    @Test
    fun the_hours_typed_are_the_hours_sent() {
        val now = Instant.parse("2026-12-24T12:00:00Z")
        fun hoursSent(typed: String) = (Instant.parse(timeInHours(typed, now)!!) - now).inWholeHours
        assertEquals("2026-12-25T12:00:00Z", timeInHours("24", now))
        for (typed in listOf("1", "596524", "9".repeat(MAX_HOUR_DIGITS))) assertEquals(typed.toLong(), hoursSent(typed), typed)
        assertNull(timeInHours("", now))
    }

    @Test
    fun nine_in_utc_is_said_on_this_devices_clock() {
        val winter = Instant.parse("2026-12-24T23:30:00Z")
        assertEquals("09:00", nineInUtc(winter, TimeZone.UTC))
        assertEquals("10:00", nineInUtc(winter, TimeZone.of("Europe/Berlin")))
        assertEquals("11:00", nineInUtc(Instant.parse("2026-06-24T00:10:00Z"), TimeZone.of("Europe/Berlin")))
        assertEquals("01:00", nineInUtc(winter, TimeZone.of("America/Los_Angeles")))
        assertEquals("14:30", nineInUtc(winter, TimeZone.of("Asia/Kolkata")))
    }
}
