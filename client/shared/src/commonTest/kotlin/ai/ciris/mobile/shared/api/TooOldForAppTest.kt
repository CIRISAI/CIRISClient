package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.models.ClientMode
import ai.ciris.mobile.shared.models.capability.NodeCapabilities
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.platform.NodeRoutes.Gate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Which device stands in the app's way, and from which one there has to be a way out. */
class TooOldForAppTest {
    private val old = NodeCapabilities(emptySet(), edition = NodeEdition.EDITION_1)
    private val today = NodeCapabilities(emptySet(), edition = NodeEdition.EDITION_2)
    private val unread = NodeCapabilities.UNREACHABLE

    private val here = "http://127.0.0.1:4243"
    private val cabin = "http://192.168.1.20:4243"

    @Test
    fun onlyTheCirisOnThisDeviceCannotBeLeft() {
        for (own in listOf(here, "http://localhost:4243", "http://[::1]:4243")) {
            assertEquals(DeviceTooOld(DeviceAt(own, old), canBeLeft = false), tooOldFor(DeviceAt(own, old), Gate.NODE_TOO_OLD, null, own = true))
        }
        assertEquals(DeviceTooOld(DeviceAt(cabin, old), canBeLeft = true), tooOldFor(DeviceAt(cabin, old), Gate.NODE_TOO_OLD, null, own = false))
        // Another port of this computer: a second CIRIS, or a tunnel to another machine. Nobody is locked out there.
        for (second in listOf("http://127.0.0.1:6261", "http://localhost:6261", "http://[::1]:6261")) {
            assertEquals(true, tooOldFor(DeviceAt(second, today), Gate.NODE_TOO_OLD, null, own = false)?.canBeLeft, second)
        }
        // In a browser the app has no CIRIS of its own: what it had is unchanged.
        assertEquals(false, tooOldFor(DeviceAt(here, old), Gate.NODE_TOO_OLD, null, own = true)?.canBeLeft)
        assertEquals(true, tooOldFor(DeviceAt(cabin, old), Gate.NODE_TOO_OLD, null, own = true)?.canBeLeft)
        // Too old for its AI assistant only: another device can be left then, too.
        assertEquals(DeviceTooOld(DeviceAt(cabin, today), canBeLeft = true), tooOldFor(DeviceAt(cabin, today), Gate.NODE_TOO_OLD, null, own = true))
    }

    @Test
    fun theDeviceServerConnectionWentToCanAlwaysBeLeft() {
        for (gate in listOf(Gate.OPEN, Gate.NOT_READ)) {
            assertEquals(DeviceTooOld(DeviceAt(cabin, old), canBeLeft = true), tooOldFor(DeviceAt(here, today), gate, DeviceAt(cabin, old), own = true))
        }
        // A second CIRIS on this computer is not the one the app runs on.
        val second = DeviceAt("http://127.0.0.1:4343", old)
        assertEquals(DeviceTooOld(second, canBeLeft = true), tooOldFor(DeviceAt(here, today), Gate.OPEN, second, own = true))
    }

    /** Leaving the other one would open an app whose own CIRIS is too old: that is what is said. */
    @Test
    fun theDeviceInUseComesFirst() {
        assertEquals(
            DeviceTooOld(DeviceAt(here, old), canBeLeft = false),
            tooOldFor(DeviceAt(here, old), Gate.NODE_TOO_OLD, DeviceAt(cabin, old), own = true),
        )
    }

    @Test
    fun aDeviceThatWasNotReadOrIsOfTodayStandsInNobodysWay() {
        for (elsewhere in listOf(null, DeviceAt(cabin, unread), DeviceAt(cabin, today), DeviceAt(cabin, today.copy(edition = NodeEdition.UNKNOWN)))) {
            assertNull(tooOldFor(DeviceAt(here, unread), Gate.NOT_READ, elsewhere, own = true), "$elsewhere")
            assertNull(tooOldFor(DeviceAt(here, today), Gate.OPEN, elsewhere, own = true), "$elsewhere")
        }
    }

    /**
     * The start finds an AI assistant on this device. A device that was switched to and has none forwards nothing, and says
     * so: with the first one's assistant counted it was refused, for as long as the app ran.
     */
    @Test
    fun theAssistantOfThisDeviceIsNotTheOtherOnes() {
        assertTrue(hasAssistant(mode = null, foundHere = true, another = false), "before the gate's own answer")
        assertTrue(hasAssistant(mode = ClientMode.NODE, foundHere = true, another = false))
        assertTrue(hasAssistant(mode = ClientMode.AGENT, foundHere = false, another = false))
        assertFalse(hasAssistant(mode = null, foundHere = false, another = false))

        assertFalse(hasAssistant(mode = null, foundHere = true, another = true), "not asked yet: nothing is known of it")
        assertFalse(hasAssistant(mode = ClientMode.NODE, foundHere = true, another = true))
        assertTrue(hasAssistant(mode = ClientMode.AGENT, foundHere = false, another = true))
    }
}
