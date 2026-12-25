package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.localization.inARow
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.chat.ChatItem
import ai.ciris.mobile.shared.models.chat.chatPlaces
import ai.ciris.mobile.shared.ui.glyphs.Glyph
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.ui.theme.ColorTheme
import ai.ciris.mobile.shared.ui.theme.Ground
import ai.ciris.mobile.shared.ui.theme.TINT_APART
import ai.ciris.mobile.shared.ui.theme.colourDistance
import ai.ciris.mobile.shared.ui.theme.ownMessageGround
import ai.ciris.mobile.shared.ui.theme.warningGround
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone

/**
 * The chat's messages drawn to be looked at (CSD-091 §2.5), on a phone and in a window, on both grounds. With
 * `CIRIS_CHAT_PREVIEW=<dir>` each is written there. The people and what they say are made up.
 */
class ChatPreviewTest {
    @BeforeTest fun arm() = FirstRunKit.arm()
    @AfterTest fun disarm() = FirstRunKit.disarm()

    /** What each picture shows of a page: its top, its rows, its field. */
    @Composable
    private fun Page(title: String, line: List<String>, field: String, rows: @Composable () -> Unit) {
        val t = CirisTheme.tokens
        Column(Modifier.fillMaxSize().background(t.ground)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = t.ink)
                    WhoLine(line, "txt_chat_roster")
                }
                Spacer(Modifier.width(12.dp))
                Glyph(GlyphName.ANSWER, size = grown(18.dp), tint = t.brand)
                Spacer(Modifier.width(6.dp))
                Text(said("mobile.chat_call"), fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, color = t.brand)
                Spacer(Modifier.width(20.dp))
                Glyph(GlyphName.MORE, size = grown(22.dp), tint = t.dim)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(t.hairline))
            Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.Bottom) { rows() }
            Spacer(Modifier.height(6.dp))
            Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                ChatField(field, said("mobile.chat_input_hint"), canSend = field.isNotEmpty(), off = null, onDraft = {}, onSend = {}, sendSays = said("mobile.chat_send"), attachSays = said("mobile.chat_attach"))
            }
        }
    }

    @Composable
    private fun said(key: String, vararg with: Pair<String, String>) = localizedString(key, with.toMap())

    @Composable
    private fun word(key: String) = Text(said(key), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = CirisTheme.tokens.brand, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))

    private val act = listOf(MessageAct("mi_chat_reply_x", "Reply") {})

    @Composable
    private fun Row(m: MessageLook, under: (@Composable () -> Unit)? = null) = MessageBubble(m, act, under = under)

    @Composable
    private fun Group() {
        DayLine(said("mobile.chat_yesterday"), "a")
        Row(MessageLook("1", false, "The tomatoes are ready. Who has time on Saturday?", who = "Ada Berg", circle = "ada", circleName = "Ada Berg", last = false))
        Row(MessageLook("2", false, "I bring crates.", circle = "ada", circleName = "Ada Berg", first = false, time = "18:02"))
        Row(MessageLook("3", true, "I can come at ten.", also = said("mobile.chat_edited") + " 18:41"))
        NoteLine(said("mobile.call_notice", "who" to "Sam Ito"), "n")
        DayLine(said("mobile.chat_today"), "b")
        Row(MessageLook("4", false, "It looks dry until noon. Water before nine and the soil keeps it.", who = "Ada's AI assistant", ai = true, time = "08:15"))
        Row(MessageLook("5", false, null, who = "Sam Ito", moderates = said("mobile.chat_moderator_badge"), circle = "sam", circleName = "Sam Ito", instead = said("mobile.chat_unopened_withdrawn"), last = false))
        Row(MessageLook("6", false, "Here is the plan for the beds.", circle = "sam", circleName = "Sam Ito", first = false, answers = "Who has time on Saturday?", time = "08:21",
            file = FileLook("beds-2027.pdf", "340 KB", GlyphName.FILE, said("mobile.files_open"))))
        Row(MessageLook("7", true, "Perfect, see you there.", time = "08:30"))
    }

    @Composable
    private fun Two() {
        DayLine(said("mobile.chat_today"), "a")
        Row(MessageLook("1", false, "Did you get home well?", last = false))
        Row(MessageLook("2", false, "The rain only began when I was on the stairs, so I was lucky. Your scarf is still here, I put it by the door. Tell me when you pass by, or I bring it on Saturday.", first = false, time = "14:02"))
        Row(MessageLook("3", true, "Yes, and dry. Saturday is fine.", last = false))
        Row(MessageLook("4", true, null, first = false, file = FileLook("garden.jpg", "2 MB", GlyphName.PHOTO, said("mobile.files_open")), time = "14:05"))
        Row(MessageLook("5", false, null, alarm = said("mobile.chat_unopened_seal_mismatch"), time = "14:06"))
        Row(MessageLook("6", true, "That one didn't open here. Send it again?", time = "14:07"))
    }

    /** On its way, not sent, a picture that came, one that is coming, a flagged one, and the line about members not known yet. */
    @Composable
    private fun States() {
        val t = CirisTheme.tokens
        Text(said("mobile.block_members_unknown"), fontSize = 12.sp, lineHeight = 16.sp, color = t.dim, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
        DayLine(said("mobile.chat_today"), "a")
        Row(MessageLook("1", false, "The beds this morning.", who = "Ada Berg", circle = "ada", circleName = "Ada Berg", picture = PictureLook("beds.jpg", 1.5f, garden), last = false))
        Row(MessageLook("2", false, null, circle = "ada", circleName = "Ada Berg", first = false, picture = PictureLook("shed.jpg", 2.2f, null, said("mobile.state_loading")), time = "09:12"))
        Row(MessageLook("3", false, null, who = "Sam Ito", circle = "sam", circleName = "Sam Ito", instead = said("mobile.moderation_held_flag", "class" to "potentially harmful"), time = "09:20")) { word("mobile.moderation_reveal") }
        Row(MessageLook("4", true, "Nobody was there, I left the crates by the gate.", unsent = said("mobile.chat_sending")))
        Row(MessageLook("5", true, "Is Saturday still on?", unsent = said("mobile.chat_not_sent") + ". " + said("mobile.chat_no_answer"), failed = true)) {
            Row { word("mobile.common_try_again"); Text(said("mobile.common_remove"), fontSize = 14.sp, color = t.dim, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) }
        }
    }

    @Composable
    private fun Arabic() {
        DayLine(said("mobile.chat_today"), "a")
        Row(MessageLook("1", false, "الطماطم جاهزة. من لديه وقت يوم السبت؟", who = "ليلى حداد", circle = "ada", circleName = "ليلى حداد", last = false))
        Row(MessageLook("2", false, "سأحضر الصناديق.", circle = "ada", circleName = "ليلى حداد", first = false, time = "09:02"))
        Row(MessageLook("3", true, "يمكنني المجيء في العاشرة.", also = said("mobile.chat_edited") + " 09:06"))
        Row(MessageLook("4", false, "سيبقى الجو جافًا حتى الظهر.", who = "مساعد الذكاء الاصطناعي", ai = true, time = "09:10"))
        Row(MessageLook("5", false, "هذه خطة الأحواض.", who = "سامي", moderates = said("mobile.chat_moderator_badge"), circle = "sam", circleName = "سامي", answers = "من لديه وقت يوم السبت؟", time = "09:21",
            file = FileLook("beds-2027.pdf", "340 KB", GlyphName.FILE, said("mobile.files_open"))))
        Row(MessageLook("6", true, "رائع، أراكم هناك.", unsent = said("mobile.chat_sending")))
    }

    /** A made-up picture: a sky and beds. */
    private val garden by lazy {
        ImageBitmap(300, 200).also { b ->
            Canvas(b).apply {
                drawRect(0f, 0f, 300f, 200f, Paint().apply { color = Color(0xFFBFD7E6) })
                drawRect(0f, 90f, 300f, 200f, Paint().apply { color = Color(0xFF6E8F4E) })
                for (n in 0..3) drawRect(20f + n * 70, 120f, 65f + n * 70, 190f, Paint().apply { color = Color(0xFF5A4632) })
            }
        }
    }

    private val words = mutableMapOf<String, LocalizationManager>()
    private fun wordsIn(lang: String) = if (lang == "en") FirstRunKit.english else words.getOrPut(lang) { CallPageRig.language(lang) }

    private fun draw(name: String, w: Int, h: Int, density: Float, last: String, ground: Ground, lang: String = "en", font: Float = 1f, page: @Composable () -> Unit) {
        val out = System.getenv("CIRIS_CHAT_PREVIEW")?.let { File(it) }
        FirstRunKit.Scene(w, h, density, font) {
            CompositionLocalProvider(LocalLocalization provides wordsIn(lang), LocalLayoutDirection provides if (lang == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr) {
                CirisTheme(ground, ColorTheme.DEFAULT, content = page)
            }
        }.use { s ->
            s.frames(8)
            assertTrue("card_menu_$last" in FirstRunKit.registered, "$name: ${FirstRunKit.registered.keys}")
            out?.let { FirstRunKit.writePng(s.last!!, File(it, "$name.png")) }
        }
    }

    private val who = listOf("3 people and Ada's AI assistant · Ada Berg, Sam Ito", "3 people and Ada's AI assistant", "4 members")

    @Test
    fun aPhoneAndAWindowOnBothGrounds() {
        for (ground in Ground.entries) {
            val name = if (ground == Ground.PAPER) "light" else "dark"
            draw("phone-$name", 390, 860, 2f, "7", ground) { Page("The plot", who, "") { Group() } }
            draw("window-$name", 900, 640, 1.5f, "6", ground) { Page("Ada Berg", listOf("You and Ada Berg"), "On its way") { Two() } }
            draw("states-$name", 390, 1060, 2f, "5", ground) { Page("The plot", who, "") { States() } }
        }
        draw("arabic", 390, 844, 2f, "6", Ground.PAPER, "ar") { Page("الحديقة", listOf("3 أعضاء · ${inARow(listOf("ليلى حداد", "سامي"), "ar")}", "3 أعضاء"), "") { Arabic() } }
        draw("large-text", 390, 1840, 2f, "7", Ground.PAPER, font = 2f) { Page("The plot", who, "") { Group() } }
    }

    /** The names go before the line is cut, and the numbers stay. */
    @Test
    fun aLineThatDoesNotFitLosesTheNamesAndNotItsEnd() {
        for ((w, line) in listOf(600 to who[0], 220 to who[1], 90 to who[2])) {
            FirstRunKit.Scene(w, 60, 1f) { CirisTheme(Ground.PAPER, ColorTheme.DEFAULT) { WhoLine(who, "txt_chat_roster") } }.use { s ->
                s.frames(6); assertEquals(line, FirstRunKit.registered["txt_chat_roster"]?.text, "at $w")
            }
        }
    }

    @Test
    fun aFilesNameBreaksBeforeItsEndingAndIsCutBeforeThat() {
        fun on(name: String, most: Int) = nameOnTwoLines(name) { it.length <= most }
        assertEquals("beds-2027.pdf", on("beds-2027.pdf", 13))
        assertEquals("beds-2027\n.pdf", on("beds-2027.pdf", 12))
        assertEquals("beds-\n2027.pdf", on("beds-2027.pdf", 8))
        assertEquals("bedsofth\nemay.pdf", on("bedsofthemay.pdf", 8), "no place to break: anywhere but in the ending")
        assertEquals("minutes of the meet\n…g on Saturday.docx", on("minutes of the meeting on Saturday.docx", 19))
        assertEquals("a name with\nno ending".replace("with\n", "with \n"), on("a name with no ending", 14))
        for (most in 5..30) for (name in listOf("beds-2027.pdf", "🌱🌱🌱🌱🌱🌱🌱🌱🌱.png", "a_b-c d.jpeg", "nothing")) {
            val lines = on(name, most).split("\n")
            assertTrue(lines.size <= 2 && lines.last().endsWith(name.substringAfterLast('.', "g")), "$name at $most: $lines")
            for (l in lines) assertEquals(l, l.encodeToByteArray().decodeToString(), "never half of a character that takes two units")
        }
    }

    /** A file's ending says what it is: it is there at any text size, on a small phone too. */
    @Test
    fun aFilesEndingIsThereAtAnyTextSize() {
        for (font in listOf(1f, 1.3f, 2f)) for (name in listOf("beds-2027.pdf", "minutes of the meeting on the last Saturday of October, corrected.docx")) {
            FirstRunKit.Scene(360, 640, 2f, font) {
                CirisTheme(Ground.PAPER, ColorTheme.DEFAULT) {
                    MessageBubble(MessageLook("1", false, null, who = "Sam", circle = "sam", circleName = "Sam", file = FileLook(name, "340 KB", GlyphName.FILE, "Open")))
                }
            }.use { s ->
                s.frames(4)
                val shown = FirstRunKit.registered["txt_chat_file_name.1"]?.text.orEmpty()
                assertTrue(shown.endsWith(name.takeLast(5)) && shown.first() == name.first(), "at $font: $shown")
                if (name.length < 20) assertEquals(name, shown, "at $font")
            }
        }
    }

    @Test
    fun namesStandInARowAsTheLanguageWritesThem() {
        val two = listOf("A", "B")
        assertEquals(listOf("A, B", "A، B", "A، B", "A、B", "A፣ B"), listOf("en", "ar", "ur", "zh", "am").map { inARow(two, it) })
        assertEquals("A", inARow(listOf("A"), "ar"))
    }

    /** One's own message never looks like one that failed, whatever the theme. */
    @Test
    fun oneSOwnMessageIsNeverTheColourOfAWarning() {
        for (ground in Ground.entries) for (theme in ColorTheme.entries) {
            val t = ground.tokens
            val own = t.ownMessageGround(theme.primary)
            assertTrue(colourDistance(own, t.warningGround()) >= TINT_APART, "$theme on $ground: ${colourDistance(own, t.warningGround())}")
            assertTrue(colourDistance(own, t.ground) >= 0.02f, "$theme on $ground can't be told from the page")
            val (light, dark) = listOf(own.luminance(), t.ink.luminance()).let { maxOf(it[0], it[1]) to minOf(it[0], it[1]) }
            assertTrue((light + 0.05f) / (dark + 0.05f) >= 7f, "$theme on $ground: the words don't read")
        }
        // The red theme is why the rule is there: its own tint would be taken for one.
        for (ground in Ground.entries) {
            val t = ground.tokens
            assertTrue(colourDistance(ColorTheme.SCARLET.primary.copy(alpha = 0.16f).compositeOver(t.sunken), t.warningGround()) < TINT_APART)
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
