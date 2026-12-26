package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.backend.Ownership
import ai.ciris.mobile.shared.backend.ownershipOf
import ai.ciris.mobile.shared.models.ClientMode
import ai.ciris.mobile.shared.models.capability.NodeCapabilities
import ai.ciris.mobile.shared.platform.NodeRoutes
import ai.ciris.mobile.shared.viewmodels.sameAddress
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/** A device the app asks, and what it declared: [NodeCapabilities.UNREACHABLE] until it has answered. */
data class DeviceAt(val address: String, val caps: NodeCapabilities)

/** What is known of a device after one more [read]. A read that fails takes it back from no device that it is too old. */
fun knownAfter(read: NodeCapabilities, before: NodeCapabilities): NodeCapabilities =
    if (read.unreachable && NodeRoutes.servesOldEdition(before)) before else read

/**
 * Whether the device in use has an AI assistant, for [NodeRoutes.gate]: by its own [mode], and on this device also by what
 * the start found ([foundHere]). That says nothing of [another] device: one without an assistant needs to forward nothing,
 * and would be refused for good.
 */
fun hasAssistant(mode: ClientMode?, foundHere: Boolean, another: Boolean): Boolean =
    mode?.isAgent == true || (foundHere && !another)

/**
 * A device the app turns away ([NodeRoutes.gate]). [canBeLeft] is false for the app's own CIRIS alone, at the address the
 * app starts it at: the app cannot do without it, so it is updated here. From any other the app has to have a way out, from
 * one at another port of this computer too: that can be a second CIRIS, or a tunnel to another machine.
 */
data class DeviceTooOld(val device: DeviceAt, val canBeLeft: Boolean)

/**
 * What stands in the app's way: the device [inUse], by its [gate], or the one the client asks instead of it
 * ([askedElsewhere]). [own]: the device in use is the app's own CIRIS, or the app has none.
 */
fun tooOldFor(inUse: DeviceAt, gate: NodeRoutes.Gate, elsewhere: DeviceAt?, own: Boolean): DeviceTooOld? = when {
    gate == NodeRoutes.Gate.NODE_TOO_OLD -> DeviceTooOld(
        inUse, canBeLeft = ownershipOf(inUse.address) != Ownership.OURS || !own,
    )
    elsewhere != null && NodeRoutes.servesOldEdition(elsewhere.caps) -> DeviceTooOld(elsewhere, canBeLeft = true)
    else -> null
}

/**
 * The device [client] asks where that is another than the one [inUse], with what it declared; null where they are one.
 *
 * The app takes the device in use from its start or from the Devices page. Server Connection moves the client alone, and
 * the address it kept moves it again at every start, so that device is asked here as the one in use is asked in CIRISApp:
 * until it answers, and anew when [again] changes.
 */
@Composable
fun askedElsewhere(client: CIRISApiClient, inUse: String, again: Int): DeviceAt? {
    val address by client.address.collectAsState()
    if (sameAddress(address, inUse)) return null
    var caps by remember(address) { mutableStateOf(NodeCapabilities.UNREACHABLE) }
    LaunchedEffect(address, again) {
        NodeReprobe.untilAnswered<NodeCapabilities>(
            answered = { !it.unreachable },
            onResult = { caps = knownAfter(it, caps) },
        ) { client.getNodeCapabilities(address) }
    }
    return DeviceAt(address, caps)
}
