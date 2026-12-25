package ai.ciris.mobile.shared.ui.shell

import ai.ciris.mobile.shared.Screen
import ai.ciris.mobile.shared.ShellDestination
import ai.ciris.mobile.shared.ShellEntry
import ai.ciris.mobile.shared.firstPage
import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.localization.LocalizationResourceLoader
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.nav.LocalInsideShell
import ai.ciris.mobile.shared.ui.nav.NavTags
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.WordScene
import ai.ciris.mobile.shared.ui.primitives.WordScene.Companion.NO_SPACES
import ai.ciris.mobile.shared.ui.theme.Ground
import ai.ciris.mobile.shared.viewmodels.SUPPORTED_LANGUAGES
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * NO TITLE IS CUT. Material's top bar is 64 dp high whatever stands in it: with larger text on a phone it cut a title that
 * needs two lines through both of them, and the line under the title was gone.
 *
 * The titles are read from the pages themselves, so a new page is covered on the day it is written, and are drawn in each of
 * the 29 languages.
 */
@OptIn(ExperimentalMaterial3Api::class)
class TopBarDrawnTest {
    @BeforeTest fun setUp() = FirstRunKit.arm()
    @AfterTest fun tearDown() = FirstRunKit.disarm()

    private val every = SUPPORTED_LANGUAGES.map { it.code }
    private val words = LocalizationManager(CoroutineScope(Dispatchers.Default), SecureStorage(), LocalizationResourceLoader()).also {
        runBlocking { it.initialize(); it.preloadLanguages(every) }
    }

    /** The keys of every title a page gives its bar. */
    private val titles: List<String> = File("src/commonMain/kotlin").walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
        val text = file.readText()
        Regex("""(?:ScreenTopBar|GrowingTopBar)\((?=\s|title)""").findAll(text).flatMap { bar ->
            val start = text.indexOf("title = {", bar.range.last)
            if (start !in bar.range.last..bar.range.last + 400) emptyList()
            else Regex(""""([a-z][a-z0-9_]*(?:\.[a-z0-9_]+)+)"""").findAll(block(text, start)).map { it.groupValues[1] }.filter { it in ENGLISH }.toList()
        }
    }.distinct().sorted().toList()

    /** From the first brace after [from] to the one that closes it. */
    private fun block(text: String, from: Int): String {
        val open = text.indexOf('{', from)
        var depth = 0
        for (at in open until text.length) {
            if (text[at] == '{') depth++
            if (text[at] == '}' && --depth == 0) return text.substring(open, at)
        }
        return ""
    }

    private var textSize by mutableStateOf(1f)

    private fun scene(width: Int, height: Int, content: @Composable () -> Unit) = WordScene(width, height) {
        FirstRunKit.Themed {
            CompositionLocalProvider(LocalLocalization provides words, LocalDensity provides Density(1f, textSize), content = content)
        }
    }

    private fun place(tag: String) = FirstRunKit.registered.getValue(tag)

    /**
     * What is wrong with the line tagged [tag], which has [room] for its words: cut, with an ellipsis, or a word broken that
     * is not wider than that at normal size. Null is nothing.
     */
    private fun WordScene.fault(tag: String, language: String, room: Int): String? {
        val line = laid(tag).single()
        val laid = line.text
        val seen = place(tag)
        // A title whose longest word is wider than its place is drawn smaller; never smaller than at normal size.
        val size = seen.w.toFloat() / laid.size.width
        val broken = line.broken(language, room)
        return when {
            line.cut -> "cut"
            seen.h < laid.size.height * size - 2 -> "${seen.h} of ${laid.size.height * size} px in sight"
            size < 1f / textSize - 0.02f -> "drawn at $size with text at $textSize"
            broken.isNotEmpty() -> "broken: $broken"
            else -> null
        }?.let { "'${laid.layoutInput.text}' ($language, $textSize): $it" }
    }

    private fun WordScene.Laid.broken(language: String, room: Int): List<String> =
        broken().takeIf { language !in NO_SPACES && text.multiParagraph.minIntrinsicWidth / textSize <= room }.orEmpty()

    /** All that is wrong, of every language at once. */
    private fun assertNone(wrong: List<String>, where: String) = assertTrue(wrong.isEmpty(), "$where: ${wrong.size} are wrong: ${wrong.take(40)}")

    @Composable
    private fun countLine() = localizedString("network.trust_graph.summary", mapOf("count" to "12", "canonical" to "3"))

    @Composable
    private fun Back() = IconButton(onClick = {}, modifier = Modifier.testableWithHandler("back") {}) { Icon(CIRISIcons.arrowBack, "back") }

    /** Every title over a count line, beside a way back and one control, one bar under the other. */
    @Composable
    private fun EveryBar(bar: @Composable (title: @Composable () -> Unit, modifier: Modifier, back: @Composable () -> Unit, actions: @Composable RowScope.() -> Unit) -> Unit) =
        Column(Modifier.fillMaxWidth()) {
            titles.forEach { key ->
                val title = localizedString(key)
                val count = countLine()
                bar(
                    {
                        Column {
                            Text(title, Modifier.testable("title $key", title))
                            Text(count, Modifier.testable("count $key", count), style = MaterialTheme.typography.labelSmall)
                        }
                    },
                    Modifier.testable("bar $key"),
                    { IconButton(onClick = {}, modifier = Modifier.testableWithHandler("back $key") {}) { Icon(CIRISIcons.arrowBack, "back") } },
                    { IconButton(onClick = {}, modifier = Modifier.testableWithHandler("act $key") {}) { Icon(CIRISIcons.refresh, "again") } },
                )
            }
        }

    @Test
    fun everyTitleIsWholeInEveryLanguageAtEveryTextSize() {
        assertTrue(titles.size > 55, "the titles of the pages were not found: $titles")
        for (width in listOf(360, 900)) scene(width, 60_000) { EveryBar { title, modifier, back, actions -> ScreenTopBar(title, modifier, back, actions) } }.use { page ->
            val wrong = mutableListOf<String>()
            for (language in every) for (size in SIZES) {
                words.setTemporaryLanguage(language)
                textSize = size
                page.frames(2)
                wrong += titles.flatMap { key ->
                    val (title, count, bar) = listOf(place("title $key"), place("count $key"), place("bar $key"))
                    val lines = listOfNotNull(page.fault("title $key", language, width - 32), page.fault("count $key", language, width - 32))
                    val controls = listOf("back $key", "act $key").map { place(it) }.flatMap { control ->
                        listOfNotNull(
                            "$control is under 48 dp".takeIf { control.w < 48 || control.h < 48 },
                            "$control is out of the window".takeIf { control.x < 0 || control.x + control.w > width },
                            "the title $title runs into $control".takeIf { title.x < control.x + control.w && control.x < title.x + title.w && title.y < control.y + control.h && control.y < title.y + title.h },
                        )
                    }
                    lines + controls + listOfNotNull("$key ($language, $size) ends under its bar".takeIf { count.y + count.h > bar.y + bar.h || title.y < bar.y })
                }
            }
            assertNone(wrong, "at $width dp")
        }
        // What this test would have said of Material's own bar, with German and Russian words at 1.6.
        scene(360, 20_000) { EveryBar { title, modifier, back, actions -> TopAppBar(title, modifier, back, actions) } }.use { page ->
            textSize = 1.6f
            for (language in listOf("de", "ru")) {
                words.setTemporaryLanguage(language)
                page.frames(3)
                assertTrue(titles.count { page.fault("title $it", language, 328) != null || page.fault("count $it", language, 328) != null } > titles.size / 2)
            }
        }
    }

    /** A title that fits Material's bar is the same picture, so no page changed for a person who has not made the text larger. */
    @Test
    fun aTitleThatFitsLooksAsItDid() {
        fun picture(width: Int, ground: Ground, bar: @Composable () -> Unit): ByteArray =
            FirstRunKit.Scene(width, 64, 1f) { FirstRunKit.Themed(ground, content = bar) }.use { it.frames(3).encodeToData()!!.bytes }
        val actions: @Composable RowScope.() -> Unit = {
            TextButton(onClick = {}) { Text("Filters") }
            IconButton(onClick = {}) { Icon(CIRISIcons.refresh, "again") }
        }
        for (ground in Ground.entries) for (width in listOf(360, 900)) for (back in listOf(true, false)) for (named in listOf("Help", "Sessions", "Datenspeicher")) {
            val way: @Composable () -> Unit = { if (back) Back() }
            assertTrue(
                picture(width, ground) { TopAppBar(title = { Text(named) }, navigationIcon = way, actions = actions) }
                    contentEquals picture(width, ground) { ScreenTopBar(title = { Text(named) }, navigationIcon = way, actions = actions) },
                "$named, $width dp, $ground, back: $back",
            )
        }
    }

    /** A row gives its last control what is left: with four of them and larger text, the one at the edge was a few pixels wide. */
    @Test
    fun everyControlKeepsItsSizeOnAPhone() {
        val tags = List(4) { "act $it" }
        val controls: @Composable RowScope.() -> Unit = {
            for ((at, tag) in tags.withIndex()) {
                if (at == 0) TextButton(onClick = {}, modifier = Modifier.testableWithHandler(tag) {}) { Text(localizedString("mobile.tickets_hide_filters")) }
                else IconButton(onClick = {}, modifier = Modifier.testableWithHandler(tag) {}) { Icon(CIRISIcons.refresh, "again") }
            }
        }
        words.setTemporaryLanguage("de")
        for (size in SIZES) for (inShell in listOf(false, true)) {
            textSize = size
            scene(360, 640) {
                val slot = rememberShellCardTitleSlot()
                CompositionLocalProvider(LocalInsideShell provides inShell, LocalShellCardTitle provides slot.takeIf { inShell }) {
                    ScreenTopBar({ Text(localizedString("mobile.screen_tickets")) }, Modifier.testable("bar"), { Back() }, controls)
                }
            }.use { page ->
                page.frames(3)
                val bar = place("bar")
                for (tag in tags) {
                    val seen = place(tag)
                    assertTrue(seen.w >= 48 && seen.h >= 48 && seen.x + seen.w <= 360 && seen.y + seen.h <= bar.y + bar.h, "$tag, text at $size, in the shell: $inShell: $seen in $bar")
                }
                assertEquals(tags.size, tags.map { place(it).let { seen -> seen.x to seen.y } }.distinct().size, "no two in one place")
            }
        }
    }

    /** Those of [keys] that need the most room in the person's language: the longest names, and those with the longest words. */
    private fun widest(keys: List<String>): List<String> = keys.map { words.getString(it) }.distinct().let { names ->
        (names.sortedByDescending { it.length }.take(4) + names.sortedByDescending { name -> name.split(' ').maxOf { it.length } }.take(4)).distinct()
    }

    /**
     * In the shell the top bar names the open destination or card, beside the stop: each name of the app's own is there to
     * its last letter, and what a page publishes instead is whole over its count line.
     */
    @Test
    fun theShellNamesWhatIsOpenInWholeWords() {
        val names = (ShellEntry.entries.map { it.labelKey } + ShellEntry.entries.flatMap { it.surfaces }.mapNotNull { it.labelKey } + "mobile.chat_your_agent").distinct()
        assertTrue(names.size > 40, "$names")
        var screen by mutableStateOf<Screen>(Screen.Settings)
        var named by mutableStateOf<String?>(null)
        var published by mutableStateOf<String?>(null)
        // Higher than a phone: some of what pages publish are whole sentences.
        scene(360, 2_000) {
            DestinationsShell(
                screen = screen, hasAgent = true, hostsComposer = false, onBack = {}, onDestination = {}, onStop = {}, onOpen = {}, openedName = named,
            ) {
                published?.let { title ->
                    CompositionLocalProvider(LocalInsideShell provides true) {
                        ScreenTopBar({ Column { Text(title); Text(countLine(), style = MaterialTheme.typography.labelSmall) } })
                    }
                }
            }
        }.use { page ->
            val wrong = mutableListOf<String>()
            for (language in every) for (size in listOf(1f, 1.3f, 2f)) {
                words.setTemporaryLanguage(language)
                textSize = size
                published = null
                named = null
                for (destination in ShellDestination.entries) {
                    screen = firstPage(destination)
                    page.frames(2)
                    val name = words.getString(destinationLabelKey(destination))
                    val line = page.laid().first()
                    assertEquals(name, line.text.layoutInput.text.text, "$destination in $language")
                    if (line.cut || (language !in NO_SPACES && line.broken().isNotEmpty())) wrong += "$destination ($language, $size): $line ${line.broken()}"
                }
                screen = Screen.Settings
                for (name in widest(names)) {
                    named = name
                    page.frames(2)
                    page.fault(SHELL_CARD_TITLE_TAG, language, room = place(NavTags.STOP_TAG).x - 12 - place(SHELL_CARD_TITLE_TAG).x)?.let { wrong += it }
                    assertEquals(listOf(name), page.words(SHELL_CARD_TITLE_TAG))
                }
                for (title in widest(titles)) {
                    published = title
                    page.frames(3)
                    val header = place("shell_card_header")
                    val texts = page.laid(SHELL_CARD_TITLE_TAG)
                    val lines = texts.map { it.text }
                    val seen = place(SHELL_CARD_TITLE_TAG)
                    val drawnAt = seen.w.toFloat() / lines.maxOf { it.size.width }
                    if (lines.size != 2 || texts.any { it.cut } || seen.h < lines.sumOf { it.size.height } * drawnAt - 3 || seen.y + seen.h > header.y + header.h) wrong += "$title, published ($language, $size): $seen in $header"
                    texts[0].broken(language, room = 360 - 12 - seen.x).takeIf { it.isNotEmpty() }?.let { wrong += "$title, published ($language, $size): $it" }
                }
            }
            assertNone(wrong, "in the shell")
        }
    }

    private fun WordScene.Laid.endsInAnEllipsisAfter(lines: Int) = cut && text.lineCount == lines && text.layoutInput.overflow == TextOverflow.Ellipsis

    /** A name a person gave can be of any length: it ends in an ellipsis after whole lines, and the stop keeps its place. */
    @Test
    fun aGroupsOwnLongNameEndsInAnEllipsis() {
        val name = "Everybody who helped to carry the piano up to the fourth floor of the old school in Bernau last summer, their " +
            "children, the neighbours who kept the street free, and the man who tuned it afterwards although he had never before " +
            "seen a school without a lift"
        var open by mutableStateOf<Pair<Screen, String?>>(Screen.MePage() to null)
        for (size in SIZES) {
            textSize = size
            open = Screen.MePage() to null
            scene(360, 700) {
                DestinationsShell(screen = open.first, hasAgent = false, hostsComposer = false, onBack = {}, onDestination = {}, onStop = {}, onOpen = {}, openedName = open.second) {}
            }.use { page ->
                page.frames(3)
                val stop = place(NavTags.STOP_TAG)
                assertTrue(stop.w >= 32 && stop.x + stop.w <= 360, "the stop: $stop")
                open = Screen.Settings to "Choir"
                page.frames(3)
                assertEquals(1, page.laid(SHELL_CARD_TITLE_TAG).single().text.lineCount)
                assertEquals(stop, place(NavTags.STOP_TAG), "the stop beside a short name, text at $size")
                open = Screen.Settings to name
                page.frames(3)
                val line = page.laid(SHELL_CARD_TITLE_TAG).single()
                assertTrue(line.endsInAnEllipsisAfter(6), "text at $size: ${line.text.lineCount} lines")
                assertTrue(place(SHELL_CARD_TITLE_TAG).h >= line.text.size.height - 1, "all its lines are in sight at $size")
                assertEquals(stop, place(NavTags.STOP_TAG), "the stop beside a long name, text at $size")
            }
        }
        val room = "A room whose name nobody has ever read to its end, because it goes on and on and on and on and on"
        textSize = 2f
        scene(360, 700) { ScreenTopBar({ Text(room, Modifier.testable("room", room), maxLines = 2, overflow = TextOverflow.Ellipsis) }, Modifier.testable("bar"), { Back() }) }.use { page ->
            page.frames(3)
            val line = page.laid("room").single()
            assertTrue(line.endsInAnEllipsisAfter(2))
            assertTrue(place("room").h >= line.text.size.height - 1 && place("room").let { it.y + it.h } <= place("bar").let { it.y + it.h })
        }
    }

    private companion object {
        val SIZES = listOf(1f, 1.3f, 1.6f, 2f)
        val ENGLISH: Set<String> = Json.parseToJsonElement(File("src/desktopMain/resources/localization/en.json").readText()).let { root ->
            buildSet {
                fun walk(at: String, node: JsonElement) {
                    if (node is JsonObject) node.forEach { (key, value) -> walk(if (at.isEmpty()) key else "$at.$key", value) } else add(at)
                }
                walk("", root)
            }
        }
    }
}
