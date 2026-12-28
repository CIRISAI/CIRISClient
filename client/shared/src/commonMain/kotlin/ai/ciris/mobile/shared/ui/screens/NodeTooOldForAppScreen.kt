package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.DeviceAt
import ai.ciris.mobile.shared.api.askedElsewhere
import ai.ciris.mobile.shared.api.tooOldFor
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.CLIENT_VERSION
import ai.ciris.mobile.shared.platform.HOME_ADDRESS_EXAMPLE
import ai.ciris.mobile.shared.platform.NodeRoutes
import ai.ciris.mobile.shared.platform.PlatformBackHandler
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.rememberTestableScrollState
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.viewmodels.NodeSwitcherViewModel
import ai.ciris.mobile.shared.viewmodels.ServerConnectionViewModel
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * The app refuses, rather than half-working ([NodeRoutes.gate]): on every install a node of the 0.5 line, which names no
 * `edition`, and on an install with an AI assistant also one that does not forward the assistant's routes
 * (`node:forwards-agent-routes`; CIRISServer#1041; server 0.7.4). It is said here, and nothing else is drawn. The
 * versions go to the log, not the sentence. It asks nothing and writes nothing.
 *
 * The CIRIS on this device is updated here, and the app cannot do without it: no way on. [elsewhere] is the name or the
 * address of another device the app was moved to, and that one can be left: [onHome] leads back to this device, where there is a CIRIS
 * of the app's own, and the other button opens Server Connection.
 */
@Composable
fun NodeTooOldForAppScreen(
    modifier: Modifier = Modifier,
    elsewhere: String? = null,
    /** Another reason than its age: the kept address is `http://` and not at home, so nothing was sent there. */
    unencrypted: String? = null,
    onHome: (() -> Unit)? = null,
    onConnection: () -> Unit = {},
) {
    val text = if (unencrypted != null) localizedString("mobile.address_not_encrypted", mapOf("address" to unencrypted, "example" to HOME_ADDRESS_EXAMPLE))
        else if (elsewhere == null) localizedString("mobile.node_too_old_for_app")
        else localizedString("mobile.device_too_old_for_app", "name", elsewhere)
    Surface(modifier.fillMaxSize().testable("screen_node_too_old_for_app")) {
        Column(
            // Large text in a small window is higher than the window: it scrolls, clear of the system's own bars.
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                .verticalScroll(rememberTestableScrollState(name = "node_too_old_for_app")),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(24.dp)
                    .testable("txt_node_too_old_for_app", text),
            )
            if (elsewhere != null && onHome != null) {
                Button(
                    onClick = onHome,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp).testableWithHandler("btn_node_too_old_home") { onHome() },
                ) { Text(localizedString("mobile.this_device_only_back"), textAlign = TextAlign.Center) }
            }
            if (elsewhere != null || unencrypted != null) {
                Button(
                    onClick = onConnection,
                    modifier = Modifier.padding(horizontal = 24.dp)
                        .testableWithHandler("btn_node_too_old_connection") { onConnection() },
                ) { Text(localizedString("mobile.device_too_old_connect"), textAlign = TextAlign.Center) }
            }
            HelpLink()
        }
    }
}

/**
 * Draws [NodeTooOldForAppScreen] while a device stands in the app's way, and answers whether it did: the app then draws
 * nothing else. It is the device [inUse], by its [gate], or the one Server Connection moved the app to ([askedElsewhere]).
 *
 * "Back to this device" goes there at once and keeps it for the next start. The other button opens Server Connection in the page's place, and the app stays closed until the person leaves it.
 * [onLeft] then says whether the device in use was the one left: the one the app was moved to has taken its place
 * ([NodeSwitcherViewModel.movedTo]). The device still set is asked again when [again] changes.
 */
@Composable
fun turnedAway(
    client: CIRISApiClient,
    inUse: DeviceAt,
    gate: NodeRoutes.Gate,
    again: Int,
    nodes: NodeSwitcherViewModel,
    connection: ServerConnectionViewModel,
    deviceVersion: String?,
    onLeft: (inUse: Boolean) -> Unit,
): Boolean {
    val elsewhere = askedElsewhere(client, inUse.address, again)
    val old = tooOldFor(inUse, gate, elsewhere, own = !connection.awayFromOwn(inUse.address))
    var connecting by remember { mutableStateOf(false) }
    // The way back could not be kept on this device: Server Connection has the words for it.
    var goingHome by remember { mutableStateOf(false) }
    val way by connection.state.collectAsState()
    LaunchedEffect(goingHome, way.press, way.trouble) {
        if (goingHome && way.press == null) { goingHome = false; if (way.trouble != null) connecting = true }
    }
    LaunchedEffect(old, deviceVersion) {
        if (old != null) {
            PlatformLogger.w(
                "CIRISApp",
                "[node-too-old] ${if (old.device.address == inUse.address) "the device in use" else "another device"} ${NodeRoutes.refusal(old.device.caps)}: " +
                    "node on this device v${deviceVersion ?: "unknown"}, app v$CLIENT_VERSION",
            )
        }
    }
    val refused by connection.tellRefused.collectAsState()
    if (old == null && refused == null && !connecting) return false
    // Read here, so that a name that comes later than this page takes the address's place.
    val known by nodes.profiles.collectAsState()
    val close = {
        connecting = false
        connection.toldRefused()
        val movedTo = elsewhere?.address?.takeIf { old?.canBeLeft == true && old.device == inUse }
        movedTo?.let(nodes::movedTo)
        onLeft(movedTo != null)
    }
    HelpDoor(deviceVersion) {
        if (connecting) {
            PlatformBackHandler { close() }
            ServerConnectionScreen(viewModel = connection, onBack = close)
        } else {
            NodeTooOldForAppScreen(
                elsewhere = old?.takeIf { it.canBeLeft }?.let { left -> remember(known, left.device.address) { nodes.nameAt(left.device.address) } },
                unencrypted = refused.takeIf { old == null },
                onHome = connection.ownAddress?.let { { connection.disconnect(); goingHome = true } },
                onConnection = { connecting = true },
            )
        }
    }
    return true
}
