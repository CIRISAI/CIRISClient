package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.ImageComposeScene
import ai.ciris.mobile.shared.ui.primitives.PageThread
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.currentComposer
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The pretend call (CSD-134 §2.8): only test mode has one, it says on the page what it is, and Leave is the app again. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class PretendCallTest {
    @BeforeTest fun arm() = FirstRunKit.arm()
    @AfterTest fun disarm() { load(null, testMode = false); FirstRunKit.disarm() }

    private fun load(value: String?, testMode: Boolean = true): Int? {
        PretendCall.load(if (value == null) emptyMap() else mapOf(PretendCall.PRETEND_ENV to value), testMode)
        return PretendCall.others
    }

    @Test fun onlyTestModeHasOneAndOnlyWhereANumberAsksForIt() {
        assertNull(PretendCall.others, "to begin with there is none")
        assertEquals(34, load("34"))
        assertEquals(0, load(" 0 "))
        for (no in listOf(null, "", "yes", "-1", "3.5", "201", "99999999999")) assertNull(load(no), "asked for `$no`")
        load("34")
        assertNull(load("34", testMode = false), "outside test mode it is not taken, and what was taken is forgotten")
    }

    @Test fun itStandsInPlaceOfTheAppUntilItIsLeft() {
        for ((w, h) in listOf(1200 to 800, 390 to 844)) {
            load("34")
            var root: Any? = null
            val scene = PageThread.run {
                ImageComposeScene(w, h, Density(1f)) {
                    root = currentComposer.applier.current
                    FirstRunKit.Themed { if (!pretendCallDrawn()) Box(Modifier.fillMaxSize().testable("the_app")) }
                }
            }
            var t = 0L
            fun frames(n: Int) = PageThread.run { repeat(n) { scene.render(t).close(); t += 16_000_000L } }
            fun press(tag: String) {
                val b = FirstRunKit.registered.getValue(tag)
                PageThread.run { for (p in listOf(PointerEventType.Press, PointerEventType.Release)) scene.sendPointerEvent(p, Offset(b.x + b.w / 2f, b.y + b.h / 2f)) }
                frames(6)
            }
            fun has(tag: String) = tag in FirstRunKit.registered
            try {
                frames(8)
                assertTrue(drawnNodes(root!!).any { it.reads() == "PREVIEW" }, "a picture of it is never taken for a call that took place")
                assertFalse(has("the_app"))
                assertEquals(w > 600, has("btn_call_share"), "a narrow window has a phone's controls")
                press("btn_call_pin.pretend-001")
                assertTrue(has("txt_call_pinned"), "a tile can be picked: ${FirstRunKit.registered.keys}")
                press("btn_call_leave")
                assertTrue(has("the_app"))
                assertFalse(has("btn_call_leave"))
                assertNull(PretendCall.others)
            } finally { PageThread.run { scene.close() }; FirstRunKit.registered.clear() }
        }
    }
}
