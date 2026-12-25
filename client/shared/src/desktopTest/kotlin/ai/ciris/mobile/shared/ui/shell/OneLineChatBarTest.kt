package ai.ciris.mobile.shared.ui.shell

import ai.ciris.mobile.shared.Screen
import ai.ciris.mobile.shared.ui.nav.LocalInsideShell
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.theme.LayoutBand
import ai.ciris.mobile.shared.ui.theme.LocalLayoutBand
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue

/** An open chat on a phone has one line at the top: back, its name, its controls and the stop (CSD-149 §2.1). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class OneLineChatBarTest {
    private val drawn get() = FirstRunKit.registered

    @BeforeTest fun setUp() { Dispatchers.setMain(ai.ciris.mobile.shared.ui.primitives.PageThread); FirstRunKit.arm() }
    @AfterTest fun tearDown() { FirstRunKit.disarm(); Dispatchers.resetMain() }

    private fun chat(width: Int, band: LayoutBand, font: Float = 1f, oneLine: Boolean = true, read: () -> Unit) {
        FirstRunKit.registered.clear()
        FirstRunKit.Scene(width, 800, 1f, font) {
            FirstRunKit.Themed {
                CompositionLocalProvider(LocalLayoutBand provides band) {
                    DestinationsShell(
                        screen = Screen.UserChat(null, "room-1", "Garden"), hasAgent = false, hostsComposer = true, onBack = {}, onDestination = {}, onStop = {}, onOpen = {},
                    ) {
                        CompositionLocalProvider(LocalInsideShell provides true) {
                            ScreenTopBar(
                                oneLine = oneLine,
                                title = { Column { Text("A long name for the garden behind the school", maxLines = 2, overflow = TextOverflow.Ellipsis); Text("3 members") } },
                                actions = { CirisTextButton("C", tag = "call", onClick = {}); CirisTextButton("…", tag = "more", onClick = {}) },
                            )
                        }
                    }
                }
            }
        }.use { it.frames(6); read() }
    }

    private fun middle(tag: String) = drawn[tag]!!.let { it.y + it.h / 2 }

    @Test
    fun onAPhoneItIsOneLineAndEverythingHasItsRoom() {
        for ((width, font) in listOf(360 to 1f, 360 to 1.3f, 412 to 1f)) chat(width, LayoutBand.PHONE, font) {
            val line = listOf("btn_nav_back", "shell_card_title", "call", "more", "btn_stop_everything")
            assertTrue(line.all { it in drawn }, "$width $font: ${drawn.keys}")
            assertTrue(line.map(::middle).let { it.max() - it.min() } <= 6, "$width $font: one line: ${line.map { drawn[it] }}")
            line.zipWithNext { a, b -> assertTrue(drawn[a]!!.x + drawn[a]!!.w <= drawn[b]!!.x + 1, "$width $font: $a runs into $b: ${drawn[a]} ${drawn[b]}") }
            assertTrue(drawn["shell_card_title"]!!.w >= width / 4, "$width $font: the name keeps a place: ${drawn["shell_card_title"]}")
            assertTrue(drawn["btn_stop_everything"]!!.let { it.x + it.w } <= width, "$width $font: the stop is on the window")
        }
    }

    /** What isn't a chat, and any page on a wide window, keeps the lines it had. */
    @Test
    fun aWideWindowAndAnyOtherPageKeepTheirLines() {
        for ((width, band, one) in listOf(Triple(1200, LayoutBand.RAIL, true), Triple(412, LayoutBand.PHONE, false))) chat(width, band, oneLine = one) {
            assertTrue(middle("btn_nav_back") > drawn["btn_stop_everything"]!!.let { it.y + it.h / 2 } + 10, "$width: the back arrow is under the stop's line: ${drawn["btn_nav_back"]} ${drawn["btn_stop_everything"]}")
        }
    }
}
