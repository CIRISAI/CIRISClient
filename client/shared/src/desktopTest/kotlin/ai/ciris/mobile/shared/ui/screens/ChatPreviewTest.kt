package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.models.chat.ChatItem
import ai.ciris.mobile.shared.models.chat.chatPlaces
import ai.ciris.mobile.shared.ui.glyphs.Glyph
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.ui.theme.ColorTheme
import ai.ciris.mobile.shared.ui.theme.Ground
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The chat's messages drawn to be looked at (CSD-091 §2.5), on a phone and in a window, on both grounds. With
 * `CIRIS_CHAT_PREVIEW=<dir>` each is written there. The people and what they say are made up.
 */
class ChatPreviewTest {
    @BeforeTest fun arm() = FirstRunKit.arm()
    @AfterTest fun disarm() = FirstRunKit.disarm()

    @Composable
    private fun Page(title: String, line: String, field: String, rows: @Composable () -> Unit) {
        val t = CirisTheme.tokens
        Column(Modifier.fillMaxSize().background(t.ground)) {
            Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = t.ink)
                    Text(line, fontSize = 12.sp, color = t.mute)
                }
                Text("Call", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = t.brand)
                Spacer(Modifier.width(20.dp))
                Glyph(GlyphName.MORE, tint = t.dim)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(t.hairline))
            Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.Bottom) { rows() }
            Spacer(Modifier.height(6.dp))
            ChatField(field, "Write a message", canSend = field.isNotEmpty(), off = null, onDraft = {}, onSend = {}, sendSays = "Send", attachSays = "Attach")
        }
    }

    @Composable
    private fun Group() {
        DayLine("Yesterday", "a")
        MessageBubble(MessageLook("1", false, "The tomatoes are ready. Who has time on Saturday?", who = "Ada Berg", circle = "ada", circleName = "Ada Berg", last = false), {})
        MessageBubble(MessageLook("2", false, "I bring crates.", circle = "ada", circleName = "Ada Berg", first = false, time = "18:02"), {})
        MessageBubble(MessageLook("3", true, "I can come at ten.", time = "18:40", also = "Edited"), {})
        NoteLine("Sam started a call", "n")
        DayLine("Today", "b")
        MessageBubble(MessageLook("4", false, "It looks dry until noon. Water before nine and the soil keeps it.", who = "Ada's AI assistant", circle = "ai", circleName = "A", ai = true, time = "08:15"), {})
        MessageBubble(MessageLook("5", false, null, who = "Sam Ito", moderates = "moderator", circle = "sam", circleName = "Sam Ito", instead = "Its author withdrew this message.", last = false), {})
        MessageBubble(MessageLook("6", false, "Here is the plan for the beds.", circle = "sam", circleName = "Sam Ito", first = false, answers = "Who has time on Saturday?", time = "08:21",
            file = FileLook("beds-2027.pdf", "340 KB", GlyphName.FILE, "Open")), {})
        MessageBubble(MessageLook("7", true, "Perfect, see you there.", unsent = "Not sent. This device can't reach the others.", failed = true), {})
    }

    @Composable
    private fun Pair() {
        DayLine("Today", "a")
        MessageBubble(MessageLook("1", false, "Did the node come back up?", last = false), {})
        MessageBubble(MessageLook("2", false, "I restarted it from here and it asked for nothing, so I think the update went through on its own. Tell me if anything looks different on your side, the lists should be the same as before.", first = false, time = "14:02"), {})
        MessageBubble(MessageLook("3", true, "Yes, everything is there.", last = false), {})
        MessageBubble(MessageLook("4", true, null, first = false, file = FileLook("garden.jpg", "2 MB", GlyphName.PHOTO, "Open"), time = "14:05"), {})
        MessageBubble(MessageLook("5", false, null, alarm = "This message's seal doesn't match, so it was not opened.", time = "14:06"), {})
        MessageBubble(MessageLook("6", true, "Strange. Send it again?", time = "14:07"), {})
    }

    @Test
    fun aPhoneAndAWindowOnBothGrounds() {
        val out = System.getenv("CIRIS_CHAT_PREVIEW")?.let { File(it) }
        for (ground in Ground.entries) {
            val name = if (ground == Ground.PAPER) "light" else "dark"
            FirstRunKit.Scene(390, 844, 2f) { CirisTheme(ground, ColorTheme.DEFAULT) { Page("The plot", "4 people: Ada, Sam, Ada's AI assistant and you", "") { Group() } } }.use { s ->
                s.frames(3); assertTrue("card_message_7" in FirstRunKit.registered)
                out?.let { FirstRunKit.writePng(s.last!!, File(it, "phone-$name.png")) }
            }
            FirstRunKit.Scene(900, 640, 1.5f) { CirisTheme(ground, ColorTheme.DEFAULT) { Page("Ada Berg", "You and Ada Berg", "On its way") { Pair() } } }.use { s ->
                s.frames(3); assertTrue("card_message_6" in FirstRunKit.registered)
                out?.let { FirstRunKit.writePng(s.last!!, File(it, "window-$name.png")) }
            }
        }
    }

    @Test
    fun aRunIsOnePersonOnOneDayWithNothingBetween() {
        fun said(key: String, at: String?, who: String?) = ChatItem.Said(key, at?.let { Instant.parse(it) }, who)
        val places = chatPlaces(
            listOf(
                said("a", "2026-12-24T10:00:00Z", "ada"), said("b", "2026-12-24T10:04:00Z", "ada"), said("c", "2026-12-24T10:30:00Z", "ada"),
                said("d", "2026-12-24T10:31:00Z", "sam"), ChatItem.Note("e", Instant.parse("2026-12-24T10:32:00Z")), said("f", "2026-12-24T10:33:00Z", "sam"),
                said("g", "2026-12-24T23:59:00Z", "sam"), said("h", "2026-12-25T00:01:00Z", "sam"), said("i", null, "sam"), said("j", "2026-12-25T00:02:00Z", null), said("k", "2026-12-25T00:03:00Z", null),
            ),
            TimeZone.UTC,
        )
        assertEquals("a1- b-1 c11 d11 e11 f11 g11 h11 i11 j11 k11", places.joinToString(" ") { it.key + (if (it.first) "1" else "-") + (if (it.last) "1" else "-") })
        assertEquals(listOf("a", "h"), places.filter { it.newDay != null }.map { it.key }, "a day is said once, and a message with no time says none")
    }
}
