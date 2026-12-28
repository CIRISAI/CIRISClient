package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.platform.HOME_ADDRESS_EXAMPLE
import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.primitives.OffReason
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import ai.ciris.mobile.shared.platform.testableResting
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.viewmodels.ConnectionStatus
import ai.ciris.mobile.shared.viewmodels.NodeSaid
import ai.ciris.mobile.shared.viewmodels.Remembered
import ai.ciris.mobile.shared.viewmodels.ServerConnectionState
import ai.ciris.mobile.shared.viewmodels.ServerConnectionViewModel
import ai.ciris.mobile.shared.viewmodels.ServerOutcome
import ai.ciris.mobile.shared.viewmodels.ServerPress
import ai.ciris.mobile.shared.viewmodels.ServerTrouble
import ai.ciris.mobile.shared.viewmodels.recentConnectionTagSuffix
import ai.ciris.mobile.shared.viewmodels.sameAddress
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar
import ai.ciris.mobile.shared.ui.primitives.OutlinedTextField
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** What an address looks like, for a person who typed something else. */
private const val EXAMPLE_ADDRESS = "http://192.168.1.20:4243"

/**
 * The connection screen (CSD-084): which node this device talks to, and whether it answers.
 *
 * - the node's answer, drawn as it came, or that there was none;
 * - Restart and Stop, where this app runs the node that is set;
 * - another address to connect to, and the addresses this device remembers.
 *
 * One press at a time: while it is under way the others stay drawn, off, with the word for it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerConnectionScreen(
    viewModel: ServerConnectionViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsState()

    DisposableEffect(viewModel) {
        viewModel.enter()
        onDispose { viewModel.leave() }
    }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.server_connection_title")) },
                navigationIcon = {
                    // Suppressed on compact viewports — the global 3-state
                    // overlay button in CIRISApp handles back navigation
                    // there to avoid the prior "back arrow + signet stacked"
                    // bug. Wider viewports (tablet/desktop) keep this arrow.
                    if (!LocalIsCompactWindow.current) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testableWithHandler("btn_server_back") { onBack() }
                        ) {
                            Icon(
                                imageVector = CIRISIcons.arrowBack,
                                contentDescription = localizedString("mobile.common_back")
                            )
                        }
                    } else {
                        // Reserve the global signet/back overlay's footprint so the
                        // TopAppBar title doesn't slide underneath it on compact.
                        Spacer(Modifier.width(56.dp))
                    }
                },
                actions = { HelpLink(color = MaterialTheme.colorScheme.onPrimary) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { paddingValues ->
        LazyColumn(
            // Drivable: `/scroll` reaches this list (check_scroll_reach.py).
            state = rememberTestableLazyListState(name = "server_connection_list"),
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Why the last thing did not go through, and what the last press came to
            item {
                Spacer(modifier = Modifier.height(8.dp))
                state.trouble?.let { TroubleLine(it, onClose = viewModel::closeTrouble) }
                state.outcome?.let { OutcomeLine(it, onClose = viewModel::closeOutcome) }
            }

            item { ConnectionStatusCard(state) }

            if (state.controls) {
                item { LocalNodeCard(state, onRestart = viewModel::restart, onStop = viewModel::stop) }
            } else if (state.localNode) {
                state.closesBy?.let { key ->
                    item {
                        val says = localizedString(key)
                        Text(
                            says,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().testable("txt_server_closes", says),
                        )
                    }
                }
            }

            item {
                RemoteConnectionCard(
                    state = state,
                    onType = viewModel::type,
                    onConnect = viewModel::connect,
                    onDisconnect = viewModel::disconnect
                )
            }

            when (val remembered = state.remembered) {
                Remembered.Reading -> Unit

                Remembered.Unread -> item {
                    val unread = localizedString("mobile.server_recent_unread")
                    Text(
                        text = unread,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp).testable("txt_server_recent_unread", unread),
                    )
                }

                is Remembered.Read -> if (remembered.addresses.isEmpty()) {
                    // Nothing to list is said, not implied by an absent section.
                    item {
                        val none = localizedString("mobile.server_no_recent")
                        Text(
                            text = none,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp).testable("txt_server_no_recent", none),
                        )
                    }
                } else {
                    item {
                        Text(
                            text = localizedString("mobile.server_recent_connections"),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }

                    items(remembered.addresses) { url ->
                        RecentConnectionItem(
                            tagSuffix = recentConnectionTagSuffix(url),
                            url = url,
                            isCurrentUrl = sameAddress(url, state.address),
                            press = state.press,
                            onConnect = { viewModel.connectTo(url) },
                            onRemove = { viewModel.forget(url) }
                        )
                    }
                }
            }

            // Bottom padding
            item {
                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }
}

/** Why a control is off while [press] is under way. */
@Composable
private fun pressWord(press: ServerPress?): String = localizedString((press ?: ServerPress.CONNECTING).word)

@Composable
private fun TroubleLine(trouble: ServerTrouble, onClose: () -> Unit) {
    val text = when (trouble) {
        is ServerTrouble.NoAnswer -> localizedString("mobile.server_no_answer", "address", trouble.address)
        is ServerTrouble.NotThere -> localizedString("mobile.server_not_there", "address", trouble.address)
        ServerTrouble.NotAnAddress -> localizedString("mobile.server_not_an_address", "example", EXAMPLE_ADDRESS)
        is ServerTrouble.TooOld -> localizedString("mobile.device_too_old_for_app", "name", trouble.address)
        is ServerTrouble.Unencrypted -> localizedString("mobile.address_not_encrypted", mapOf("address" to trouble.address, "example" to HOME_ADDRESS_EXAMPLE))
        ServerTrouble.NotSaved -> localizedString("mobile.server_not_saved")
        ServerTrouble.LeftRunning -> localizedString("mobile.server_left_running")
        ServerTrouble.StillRunning -> localizedString("mobile.server_still_running")
        ServerTrouble.NotStarted -> localizedString("mobile.server_start_failed")
    }
    ClosableLine(
        text = text,
        icon = CIRISIcons.close,
        container = MaterialTheme.colorScheme.errorContainer,
        ink = MaterialTheme.colorScheme.onErrorContainer,
        line = Modifier.testable("txt_server_error", text),
        close = Modifier.testableWithHandler("btn_server_error_close") { onClose() },
        onClose = onClose,
    )
}

@Composable
private fun OutcomeLine(outcome: ServerOutcome, onClose: () -> Unit) {
    val text = when (outcome) {
        is ServerOutcome.Connected -> localizedString("mobile.server_connected_to", "address", outcome.address)
        ServerOutcome.Restarted -> localizedString("mobile.server_restarted")
        ServerOutcome.Stopped -> localizedString("mobile.server_stopped")
    }
    ClosableLine(
        text = text,
        icon = CIRISIcons.checkCircle,
        container = Color(0xFFE8F5E9),
        ink = Color(0xFF388E3C),
        line = Modifier.testable("txt_server_outcome", text),
        close = Modifier.testableWithHandler("btn_server_outcome_close") { onClose() },
        onClose = onClose,
    )
}

/** A line that stays until the person closes it. */
@Composable
private fun ClosableLine(
    text: String,
    icon: ImageVector,
    container: Color,
    ink: Color,
    line: Modifier,
    close: Modifier,
    onClose: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = container)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = ink)
            Text(text = text, color = ink, modifier = Modifier.weight(1f).then(line))
            IconButton(onClick = onClose, modifier = close) {
                Icon(
                    imageVector = CIRISIcons.close,
                    contentDescription = localizedString("mobile.common_dismiss"),
                    tint = ink
                )
            }
        }
    }
}

/**
 * The status in one word, what the node says of itself, and which node it is.
 */
@Composable
private fun ConnectionStatusCard(state: ServerConnectionState) {
    val status = state.status
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = when (status) {
                        ConnectionStatus.CONNECTED_LOCAL,
                        ConnectionStatus.CONNECTED_REMOTE -> CIRISIcons.checkCircle
                        ConnectionStatus.CONNECTING -> CIRISIcons.refresh
                        else -> CIRISIcons.close
                    },
                    contentDescription = null,
                    tint = getStatusColor(status),
                    modifier = Modifier.size(28.dp)
                )
                Text(
                    text = localizedString("mobile.server_connection_title"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // Status indicator: turning while a press or the first read is out
            Row(
                modifier = Modifier.testable("state_server_status", state.statusState),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (state.press != null || state.said == NodeSaid.Asked) {
                    CircularProgressIndicator(
                        color = getStatusColor(ConnectionStatus.CONNECTING),
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(12.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .background(getStatusColor(status), CircleShape)
                    )
                }
                Text(
                    text = localizedString(state.statusWord),
                    color = getStatusColor(status),
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.testable("txt_server_status", status.name)
                )
            }

            // What it says of itself, and its AI assistant's state, as they came
            (state.said as? NodeSaid.Answered)?.let { said ->
                SaidChip("CIRIS", said.word, Modifier.testableResting("chip_server_health", said.word))
                said.assistant?.let {
                    SaidChip(localizedString("mobile.setup_review_assistant"), it, Modifier.testableResting("chip_server_assistant", it))
                }
            }

            if (state.remembered is Remembered.Read) AddressAndPlace(state)
        }
    }
}

/** [said] in the words it came in, and who said it. */
@Composable
private fun SaidChip(who: String, said: String, chip: Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(text = who, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Surface(
            shape = RoundedCornerShape(4.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f),
            modifier = chip
        ) {
            Text(
                text = said,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun AddressAndPlace(state: ServerConnectionState) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = CIRISIcons.play,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = state.address,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testable("txt_server_url", state.address)
        )
    }

    // Connection type badge
    val place = if (state.local) localizedString("mobile.interact_local")
                else localizedString("mobile.interact_remote")
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = if (state.local) Color(0xFF10B981).copy(alpha = 0.15f)
               else MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
        modifier = Modifier.testableResting("chip_server_place", place)
    ) {
        Text(
            text = place,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = if (state.local) Color(0xFF10B981) else MaterialTheme.colorScheme.primary
        )
    }
}

/**
 * Restart and Stop, for the node this app runs on this device.
 */
@Composable
private fun LocalNodeCard(
    state: ServerConnectionState,
    onRestart: () -> Unit,
    onStop: () -> Unit
) {
    val free = state.press == null
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = CIRISIcons.refresh,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = localizedString("mobile.server_local_controls"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Text(
                text = localizedString("mobile.server_local_desc"),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Button(
                        onClick = onRestart,
                        enabled = free,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testableWithHandler("btn_restart_server", enabled = free) { onRestart() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Icon(
                            imageVector = CIRISIcons.refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(localizedString("mobile.server_restart_button"))
                    }
                    OffReason("btn_restart_server", off = !free, reason = pressWord(state.press))
                }

                if (state.canBeStopped) {
                    Column(modifier = Modifier.weight(1f)) {
                        OutlinedButton(
                            onClick = onStop,
                            enabled = free,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testableWithHandler("btn_stop_server", enabled = free) { onStop() }
                        ) {
                            Icon(
                                imageVector = CIRISIcons.close,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(localizedString("mobile.server_stop_button"))
                        }
                        OffReason("btn_stop_server", off = !free, reason = pressWord(state.press))
                    }
                }
            }
        }
    }
}

/**
 * Another address to connect to, and the way back to this device's own.
 */
@Composable
private fun RemoteConnectionCard(
    state: ServerConnectionState,
    onType: (String) -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit
) {
    val free = state.press == null
    val typed = state.typed.isNotBlank()
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = CIRISIcons.play,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = localizedString("mobile.server_remote_connection"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Text(
                text = localizedString("mobile.server_remote_desc"),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // URL input field
            // The field's input sink: /input on input_server_url had nothing
            // listening, so no gate could type into the screen whose only job
            // is taking a URL (CSD-084 §5, CIRISClient#30's defect class).
            rememberTextInputDriver("input_server_url", state.typed, onValueChange = onType)
            OutlinedTextField(
                value = state.typed,
                onValueChange = onType,
                modifier = Modifier
                    .fillMaxWidth()
                    .testable("input_server_url", state.typed),
                label = { Text(localizedString("mobile.server_url_label")) },
                placeholder = { Text(localizedString("mobile.server_url_placeholder")) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Go
                ),
                keyboardActions = KeyboardActions(
                    // Enter does what Connect does, and nothing while Connect is off or not there.
                    onGo = { if (free && typed) onConnect() }
                ),
                leadingIcon = {
                    Icon(CIRISIcons.play, contentDescription = null)
                }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (typed) {
                    Column(modifier = Modifier.weight(1f)) {
                        Button(
                            onClick = onConnect,
                            enabled = free,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testableWithHandler("btn_connect", enabled = free) { onConnect() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary
                            )
                        ) {
                            Icon(
                                imageVector = CIRISIcons.play,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(localizedString("mobile.server_connect_button"))
                        }
                        OffReason("btn_connect", off = !free, reason = pressWord(state.press))
                    }
                }

                // Another device's node is the one set
                if (state.remembered is Remembered.Read && !state.local) {
                    Column(modifier = Modifier.weight(1f)) {
                        OutlinedButton(
                            onClick = onDisconnect,
                            enabled = free,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testableWithHandler("btn_disconnect", enabled = free) { onDisconnect() }
                        ) {
                            Icon(
                                imageVector = CIRISIcons.close,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(localizedString("mobile.server_disconnect_button"))
                        }
                        OffReason("btn_disconnect", off = !free, reason = pressWord(state.press))
                    }
                }
            }
        }
    }
}

/**
 * Recent connection list item.
 */
@Composable
private fun RecentConnectionItem(
    tagSuffix: String,
    url: String,
    isCurrentUrl: Boolean,
    press: ServerPress?,
    onConnect: () -> Unit,
    onRemove: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth().testable("row_server_recent_$tagSuffix", url),
        colors = CardDefaults.cardColors(
            containerColor = if (isCurrentUrl)
                MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                else MaterialTheme.colorScheme.surface
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = CIRISIcons.play,
                contentDescription = null,
                tint = if (isCurrentUrl) MaterialTheme.colorScheme.primary
                       else MaterialTheme.colorScheme.onSurfaceVariant
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = url,
                    fontSize = 13.sp,
                    color = if (isCurrentUrl) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface
                )
                if (!isCurrentUrl) OffReason("btn_connect_recent_$tagSuffix", off = press != null, reason = pressWord(press))
            }

            if (isCurrentUrl) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = Color(0xFF10B981).copy(alpha = 0.15f)
                ) {
                    Text(
                        text = localizedString("mobile.server_current"),
                        modifier = Modifier.testableResting("chip_server_current.$tagSuffix", localizedString("mobile.server_current"))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        fontSize = 11.sp,
                        color = Color(0xFF10B981)
                    )
                }
            } else {
                IconButton(
                    onClick = onConnect,
                    enabled = press == null,
                    modifier = Modifier.testableWithHandler("btn_connect_recent_$tagSuffix", enabled = press == null) { onConnect() }
                ) {
                    Icon(
                        imageVector = CIRISIcons.play,
                        contentDescription = localizedString("mobile.server_connect_button"),
                        tint = if (press == null) MaterialTheme.colorScheme.primary else LocalContentColor.current
                    )
                }
            }

            IconButton(
                onClick = onRemove,
                modifier = Modifier.testableWithHandler("btn_remove_recent_$tagSuffix") { onRemove() }
            ) {
                Icon(
                    imageVector = CIRISIcons.close,
                    contentDescription = localizedString("mobile.common_remove"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Get color for connection status.
 */
@Composable
private fun getStatusColor(status: ConnectionStatus): Color {
    return when (status) {
        ConnectionStatus.CONNECTED_LOCAL -> Color(0xFF10B981) // Green
        ConnectionStatus.CONNECTED_REMOTE -> Color(0xFF3B82F6) // Blue
        ConnectionStatus.CONNECTING -> Color(0xFFF59E0B) // Amber
        ConnectionStatus.DISCONNECTED -> Color(0xFFEF4444) // Red
        ConnectionStatus.ERROR -> Color(0xFFEF4444) // Red
    }
}
