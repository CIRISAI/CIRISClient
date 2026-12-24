package ai.ciris.mobile.shared.ui.screens.graph

import kotlin.test.Test
import kotlin.test.assertEquals

/** When the chat with the AI assistant draws the cell, and what stands in the way when it does not (CSD-026, CIRISClient#703). */
class CellDrawnTest {

    @Test
    fun itIsDrawnOnlyWhereNothingStandsInTheWay() {
        assertEquals(CellDrawn.YES, CellDrawn.of(capable = true, liveBackground = true, classicChosen = false))
        assertEquals(CellDrawn.CLASSIC_CHOSEN, CellDrawn.of(capable = true, liveBackground = true, classicChosen = true))
        assertEquals(CellDrawn.BACKGROUND_OFF, CellDrawn.of(capable = true, liveBackground = false, classicChosen = false))
        assertEquals(CellDrawn.BACKGROUND_OFF, CellDrawn.of(capable = true, liveBackground = false, classicChosen = true))
    }

    /** Nobody is sent to a switch that would not bring the cell. */
    @Test
    fun aDeviceThatCanNotDrawItSaysThatAndNamesNoSwitch() {
        for (background in listOf(true, false)) for (classic in listOf(true, false)) {
            assertEquals(CellDrawn.NOT_ON_THIS_DEVICE, CellDrawn.of(capable = false, liveBackground = background, classicChosen = classic))
        }
    }
}
