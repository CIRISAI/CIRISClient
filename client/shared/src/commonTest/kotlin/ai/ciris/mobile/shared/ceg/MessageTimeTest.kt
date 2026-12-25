package ai.ciris.mobile.shared.ceg

import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A message's time as its row shows it (CSD-091): the local time on the day it is read, the date and the time on
 * any other day, and never the node's instant to the millisecond with its offset, which a clip of a chat showed
 * on every message (2026-12-21, CIRISClient 0.6.18 on a 0.7.5 node).
 */
class MessageTimeTest {
    private val utc = TimeZone.UTC
    private val now = Instant.parse("2026-12-21T09:30:00Z")

    @Test
    fun aMessageOfTodayShowsItsTimeOnly() {
        assertEquals("04:15", messageTime("2026-12-21T04:15:21.657+00:00", now, utc))
    }

    @Test
    fun aMessageOfAnotherDayShowsItsDateAndTime() {
        assertEquals("2026-12-20 23:05", messageTime("2026-12-20T23:05:59Z", now, utc))
    }

    @Test
    fun theTimeIsTheReadersOwn() {
        // 04:15 UTC is 23:15 the evening before in New York: another day there, so the date is shown.
        assertEquals("2026-12-20 23:15", messageTime("2026-12-21T04:15:00Z", now, TimeZone.of("America/New_York")))
    }

    /** A step of the assistant's timeline: several to a minute, so with its seconds, and by the same clock as a message. */
    @Test
    fun aMomentIsSaidToTheSecond() {
        val step = Instant.parse("2026-12-21T15:05:09.870Z")
        assertEquals("15:05:09", momentTime(step, utc))
        assertEquals("00:05:09", momentTime(step, TimeZone.of("Asia/Tokyo")))
    }

    @Test
    fun aValueThatIsNotAnInstantIsShownAsSent() {
        assertEquals("2026-12-19 10:1", messageTime("2026-12-19 10:1", now, utc))
        assertEquals("", messageTime("", now, utc))
    }
}
