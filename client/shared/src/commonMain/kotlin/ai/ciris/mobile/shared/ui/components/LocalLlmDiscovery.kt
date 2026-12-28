package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.LocalInferenceCapability
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.answerForLog
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.servedEverywhere
import ai.ciris.mobile.shared.viewmodels.DiscoveredLlmServer
import ai.ciris.mobile.shared.viewmodels.LlmRead
import ai.ciris.mobile.shared.viewmodels.StartLocalServerResult
import ai.ciris.mobile.shared.viewmodels.answer
import ai.ciris.mobile.shared.viewmodels.onDeviceNotYet
import ai.ciris.mobile.shared.viewmodels.stateWord
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "LocalLlmDiscovery"

/**
 * State holder for Local LLM Server Discovery.
 * Can be used by any screen that needs to discover local inference servers.
 *
 * [scope] is the one a search runs in: the page's, so a search goes on while the section it was asked in is closed, and
 * its answer is there when that is opened again.
 */
class LocalLlmDiscoveryState(private val scope: CoroutineScope) {
    /**
     * The search, as far as it has come (CSD-021 `discovery`). Idle until one is asked for: that nothing was found is
     * said of a search that answered with none, and of nothing else.
     */
    var search by mutableStateOf<LlmRead<List<DiscoveredLlmServer>>>(LlmRead.Idle)
        private set
    val isDiscovering: Boolean get() = search == LlmRead.Loading
    val discoveredServers: List<DiscoveredLlmServer> get() = search.answer().orEmpty()
    /** The server that is marked. Nothing is asked of it, or sent to it, for that. */
    var selectedServer by mutableStateOf<DiscoveredLlmServer?>(null)
    /** Why starting a server on this device didn't work; a search's own failure is in [search]. */
    var errorMessage by mutableStateOf<String?>(null)
    // Server start state
    var isStartingServer by mutableStateOf(false)
    var serverStartResult by mutableStateOf<StartLocalServerResult?>(null)
    var serverStartProgress by mutableStateOf<String?>(null)
    // Download confirmation dialog state
    var showDownloadConfirmation by mutableStateOf(false)
    var pendingDownloadSize by mutableStateOf<String?>(null)
    // Model selection dialog state
    var pendingAddServer by mutableStateOf<DiscoveredLlmServer?>(null)
        private set
    var selectedModelForAdd by mutableStateOf<String?>(null)

    /** One search at a time. What the last one found goes as the next one starts, the model picker with it. */
    fun discover(ask: suspend () -> List<DiscoveredLlmServer>) {
        if (isDiscovering) return
        closePicker()
        selectedServer = null
        errorMessage = null
        search = LlmRead.Loading
        scope.launch {
            search = try {
                LlmRead.Ok(ask())
            } catch (e: Exception) {
                if (e is CancellationException && !currentCoroutineContext().isActive) throw e
                PlatformLogger.w(TAG, "The search was not answered: ${errorForLog(e)}")
                LlmRead.Failed(ReadFailure.of(e).servedEverywhere())
            }
        }
    }

    /** A server with several models: which one is asked first, its first one picked as the picker opens. */
    fun openPicker(server: DiscoveredLlmServer) {
        pendingAddServer = server
        selectedModelForAdd = server.models.firstOrNull()
    }

    fun closePicker() {
        pendingAddServer = null
        selectedModelForAdd = null
    }
}

@Composable
fun rememberLocalLlmDiscoveryState(): LocalLlmDiscoveryState {
    val scope = rememberCoroutineScope()
    return remember { LocalLlmDiscoveryState(scope) }
}

/** A model's id as the key of a tag: `/` and `:` are no part of one. */
internal fun modelTagKey(model: String): String = model.replace("/", "_").replace(":", "_")

/**
 * Reusable composable for discovering and selecting local LLM inference servers.
 *
 * @param state The discovery state holder
 * @param apiClient The API client to use for discovery
 * @param onServerSelected Callback when a server is pressed (provides URL and models); a search alone never calls it
 * @param onAddAsProvider Optional callback when "Add as Provider" is clicked (if null, button is hidden)
 * @param addEnabled Whether a server can be added now: false while another write is out
 * @param localInferenceCapability Optional device capability for showing "Start Server" option
 * @param primaryColor Primary theme color for buttons/highlights
 * @param surfaceColor Surface color for cards
 * @param textColor Primary text color
 * @param secondaryTextColor Secondary text color
 * @param modifier Modifier for the container
 */
@Composable
fun LocalLlmServerDiscovery(
    state: LocalLlmDiscoveryState,
    apiClient: CIRISApiClient,
    onServerSelected: (server: DiscoveredLlmServer) -> Unit = {},
    onAddAsProvider: ((server: DiscoveredLlmServer, selectedModel: String?) -> Unit)? = null,
    addEnabled: Boolean = true,
    localInferenceCapability: LocalInferenceCapability? = null,
    primaryColor: Color = MaterialTheme.colorScheme.primary,
    surfaceColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    secondaryTextColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()

    // Asked for by a press only, so a permission to look at the network is asked for in context
    fun discoverServers() = state.discover {
        PlatformLogger.i(TAG, "Starting local LLM server discovery...")
        apiClient.discoverLocalLlmServers(
            timeoutSeconds = 5.0f,
            includeLocalhost = true
        )
    }

    fun startLocalServer(confirmDownload: Boolean = false) {
        if (state.isStartingServer) return

        state.isStartingServer = true
        state.serverStartResult = null
        state.serverStartProgress = if (confirmDownload) "Downloading model..." else "Starting local inference server..."
        state.errorMessage = null

        coroutineScope.launch(Dispatchers.Default) {
            try {
                PlatformLogger.i(TAG, "Starting local LLM server (confirmDownload=$confirmDownload)...")

                val result = apiClient.startLocalLlmServer(
                    serverType = "llama_cpp",
                    model = "gemma-4-e2b",
                    port = 8080,
                    confirmDownload = confirmDownload
                )

                withContext(Dispatchers.Main) {
                    state.serverStartResult = result
                    state.isStartingServer = false

                    // Handle download confirmation required
                    if (result.requiresDownload && !confirmDownload) {
                        state.serverStartProgress = null
                        state.pendingDownloadSize = result.downloadSize
                        state.showDownloadConfirmation = true
                        PlatformLogger.i(TAG, "Model download required: ${result.downloadSize}")
                        return@withContext
                    }

                    if (result.success) {
                        state.serverStartProgress = "Server started! Loading model (this may take ${result.estimatedReadySeconds}s)..."
                        PlatformLogger.i(TAG, "Server started successfully, waiting for readiness...")

                        // Wait for the server to be ready, then re-discover
                        coroutineScope.launch(Dispatchers.Default) {
                            // Wait for estimated ready time (in chunks so we can update UI)
                            val waitSeconds = result.estimatedReadySeconds.coerceIn(10, 120)
                            repeat(waitSeconds / 5) {
                                delay(5000)
                                withContext(Dispatchers.Main) {
                                    val remaining = waitSeconds - ((it + 1) * 5)
                                    state.serverStartProgress = "Loading model (~${remaining}s remaining)..."
                                }
                            }

                            // Re-discover to find the new server
                            withContext(Dispatchers.Main) {
                                state.serverStartProgress = null
                                discoverServers()
                            }
                        }
                    } else {
                        state.serverStartProgress = null
                        state.errorMessage = result.message
                        PlatformLogger.e(TAG, "Failed to start server: ${answerForLog(result.message)}")
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    state.isStartingServer = false
                    state.serverStartProgress = null
                    state.errorMessage = "Failed to start server: ${e.message}"
                    PlatformLogger.e(TAG, "Server start failed: ${errorForLog(e)}")
                }
            }
        }
    }

    // Handler for when user confirms model download
    fun confirmModelDownload() {
        state.showDownloadConfirmation = false
        state.pendingDownloadSize = null
        startLocalServer(confirmDownload = true)
    }

    // Handler for when user cancels model download
    fun cancelModelDownload() {
        state.showDownloadConfirmation = false
        state.pendingDownloadSize = null
    }

    // Download confirmation dialog
    if (state.showDownloadConfirmation) {
        AlertDialog(
            onDismissRequest = { cancelModelDownload() },
            title = { Text("Download Model?") },
            text = {
                Column {
                    Text("The AI model needs to be downloaded before local inference can start.")
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Download size: ${state.pendingDownloadSize ?: "Unknown"}",
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Make sure you have enough storage space and a stable connection.",
                        style = MaterialTheme.typography.bodySmall,
                        color = secondaryTextColor
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { confirmModelDownload() },
                    colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                ) {
                    Text("Download")
                }
            },
            dismissButton = {
                TextButton(onClick = { cancelModelDownload() }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Model selection dialog (when server has multiple models)
    state.pendingAddServer?.let { server ->
        ServerModelPicker(
            server = server,
            picked = state.selectedModelForAdd,
            enabled = addEnabled && state.selectedModelForAdd != null,
            primaryColor = primaryColor,
            textColor = textColor,
            secondaryTextColor = secondaryTextColor,
            onPick = { state.selectedModelForAdd = it },
            onAdd = {
                val model = state.selectedModelForAdd
                state.closePicker()
                onAddAsProvider?.invoke(server, model)
            },
            onCancel = { state.closePicker() }
        )
    }

    val search = state.search
    Column(
        modifier = modifier.testable("state_llm_settings_discovery_state", search.stateWord()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Explanation text - only show if no servers discovered yet
        if (state.discoveredServers.isEmpty() && !state.isDiscovering) {
            Text(
                text = localizedString("mobile.llm_server_search_about"),
                style = MaterialTheme.typography.bodySmall,
                color = secondaryTextColor,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }

        DiscoverButton(
            searching = state.isDiscovering,
            enabled = !state.isDiscovering && !state.isStartingServer,
            color = primaryColor,
            onClick = { discoverServers() }
        )

        // Error message
        state.errorMessage?.let { error ->
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        // No answer to the search is not "none found"
        if (search is LlmRead.Failed) {
            StateBlock(ListState.Error(title = askFailedText(search.failure)), tag = "state_llm_settings_discovery_state__error", inline = true)
        }

        // Discovered servers list
        if (state.discoveredServers.isNotEmpty()) {
            Text(
                text = localizedString("mobile.llm_settings_local_detected", "count", state.discoveredServers.size.toString()),
                style = MaterialTheme.typography.labelMedium,
                color = secondaryTextColor
            )

            state.discoveredServers.forEach { server ->
                ServerRow(
                    server = server,
                    marked = state.selectedServer?.id == server.id,
                    primaryColor = primaryColor,
                    surfaceColor = surfaceColor,
                    textColor = textColor,
                    secondaryTextColor = secondaryTextColor,
                    onSelect = {
                        state.selectedServer = server
                        onServerSelected(server)
                    }
                ) {
                    if (onAddAsProvider != null) {
                        AddServerButton(
                            server = server,
                            pickerOpen = state.pendingAddServer != null,
                            enabled = addEnabled,
                            color = primaryColor,
                            onAdd = { onAddAsProvider(server, server.models.firstOrNull()) },
                            onPickModel = { state.openPicker(server) }
                        )
                    }
                }
            }
        } else if (search == LlmRead.Idle || search is LlmRead.Ok) {
            // Said of a search that answered, never before one (CSD-021 `discovery_state`)
            if (search is LlmRead.Ok) {
                StateBlock(ListState.Empty(localizedString("mobile.settings_no_servers_found")), tag = "state_llm_settings_discovery_state__empty", inline = true)
            }
            // No servers found - show "Start Local Server" option if device is capable
            val isCapable = localInferenceCapability?.isReady == true
            // Starting a model on this device is closed while ON_DEVICE_INFERENCE_ENABLED is false (the owner's
            // ruling of 2026-12-13): a capable device draws the reason in place of the start card.
            val startOpen = isCapable && onDeviceNotYet() == null

            if (startOpen && !state.isStartingServer && state.serverStartProgress == null) {
                // Show start server card
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testableClickable("card_start_local_server") { startLocalServer() },
                    colors = CardDefaults.cardColors(
                        containerColor = primaryColor.copy(alpha = 0.1f)
                    ),
                    border = BorderStroke(1.dp, primaryColor.copy(alpha = 0.3f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = CIRISIcons.play,
                                contentDescription = null,
                                tint = primaryColor,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Start Local Inference",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = textColor
                                )
                                Text(
                                    text = "Your device can run local AI inference",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = secondaryTextColor
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        Text(
                            text = "No LLM server detected, but this device has enough resources to run one. " +
                                    "Click below to start a local llama.cpp server with Gemma 4. " +
                                    "This may take 30-60 seconds to load the model.",
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryTextColor,
                            fontSize = 12.sp
                        )

                        Spacer(Modifier.height(8.dp))

                        // Performance warning
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.3f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(8.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = CIRISIcons.info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Local inference may be slow on some devices. Performance depends on device capabilities and model size.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = secondaryTextColor,
                                    fontSize = 11.sp
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        Button(
                            onClick = { startLocalServer() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testableClickable("btn_start_local_server") { startLocalServer() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = primaryColor
                            )
                        ) {
                            Icon(
                                imageVector = CIRISIcons.play,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Start Local Server")
                        }
                    }
                }
            } else if (state.isStartingServer || state.serverStartProgress != null) {
                // Show starting progress
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = surfaceColor
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(32.dp),
                            strokeWidth = 3.dp,
                            color = primaryColor
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = state.serverStartProgress ?: "Starting server...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = textColor
                        )
                        Text(
                            text = "Please wait while the model loads",
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryTextColor
                        )
                    }
                }
            } else if (isCapable) {
                OnDeviceNotYetNote(tag = "txt_llm_settings_on_device_start")
            }
        }
    }
}

/** Discover Servers, off while the search is out, and then with the reason under it. */
@Composable
private fun DiscoverButton(searching: Boolean, enabled: Boolean, color: Color, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .testableWithHandler("btn_llm_settings_discover", enabled = enabled) { onClick() },
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = color
        )
    ) {
        if (searching) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = color
            )
        } else {
            Icon(
                imageVector = CIRISIcons.refresh,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(localizedString("mobile.llm_discover_servers"))
    }
    if (searching) {
        val reason = localizedString("mobile.llm_discovering")
        Text(
            text = reason,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testable("btn_llm_settings_discover__reason", reason)
        )
    }
}

/** One server that was found: its name, its address, the models it lists, and [add] under them. */
@Composable
private fun ServerRow(
    server: DiscoveredLlmServer,
    marked: Boolean,
    primaryColor: Color,
    surfaceColor: Color,
    textColor: Color,
    secondaryTextColor: Color,
    onSelect: () -> Unit,
    add: @Composable () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testableClickable("btn_llm_settings_select_server.${server.id}") { onSelect() }
            .testable("row_llm_settings_server.${server.id}", server.label),
        colors = CardDefaults.cardColors(
            containerColor = if (marked) primaryColor.copy(alpha = 0.15f) else surfaceColor
        ),
        border = if (marked) BorderStroke(2.dp, primaryColor) else null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = server.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = textColor
                    )
                    Text(
                        text = server.url,
                        style = MaterialTheme.typography.bodySmall,
                        color = secondaryTextColor.copy(alpha = 0.7f)
                    )
                    if (server.models.isNotEmpty()) {
                        val more = server.models.size - 2
                        Text(
                            text = server.models.take(2).joinToString() + if (more > 0) " +$more" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryTextColor.copy(alpha = 0.7f)
                        )
                    }
                }
                // Server type badge
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        text = server.serverType.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            add()
        }
    }
}

/** Add as Provider: at once for a server with one model or none, and through the picker for one with several. */
@Composable
private fun AddServerButton(
    server: DiscoveredLlmServer,
    pickerOpen: Boolean,
    enabled: Boolean,
    color: Color,
    onAdd: () -> Unit,
    onPickModel: () -> Unit
) {
    val several = server.models.size > 1
    if (several && pickerOpen) return
    val onClick = if (several) onPickModel else onAdd
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = if (several) {
            Modifier.fillMaxWidth().testableWithHandler("btn_llm_settings_add_server_pick.${server.id}", enabled = enabled) { onClick() }
        } else {
            Modifier.fillMaxWidth().testableWithHandler("btn_llm_settings_add_server.${server.id}", enabled = enabled) { onClick() }
        },
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = color
        ),
        border = BorderStroke(1.dp, color.copy(alpha = 0.5f))
    ) {
        Text(localizedString("mobile.llm_add_as_provider"))
    }
}

/** Which of a server's models is used, one row for each it lists. */
@Composable
private fun ServerModelPicker(
    server: DiscoveredLlmServer,
    picked: String?,
    enabled: Boolean,
    primaryColor: Color,
    textColor: Color,
    secondaryTextColor: Color,
    onPick: (String) -> Unit,
    onAdd: () -> Unit,
    onCancel: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCancel,
        modifier = Modifier.testable("card_llm_settings_server_picker", server.label),
        title = { Text(localizedString("mobile.settings_select_model")) },
        text = {
            Column(modifier = Modifier.testableVerticalScroll(name = "card_llm_settings_server_picker")) {
                Text(
                    text = server.label,
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(12.dp))
                server.models.forEach { model ->
                    val isSelected = picked == model
                    val key = modelTagKey(model)
                    Surface(
                        selected = isSelected,
                        onClick = { onPick(model) },
                        shape = RoundedCornerShape(8.dp),
                        color = if (isSelected) primaryColor.copy(alpha = 0.15f) else Color.Transparent,
                        border = if (isSelected) BorderStroke(2.dp, primaryColor) else BorderStroke(1.dp, secondaryTextColor.copy(alpha = 0.3f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .testableWithHandler("opt_llm_settings_server_model.$key") { onPick(model) }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = null, // The row is the button.
                                modifier = Modifier.minimumInteractiveComponentSize(),
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = primaryColor
                                )
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = model,
                                style = MaterialTheme.typography.bodyMedium,
                                color = textColor
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onAdd,
                modifier = Modifier.testableWithHandler("btn_llm_settings_picker_add", enabled = enabled) { onAdd() },
                enabled = enabled,
                colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
            ) {
                Text(localizedString("mobile.llm_add_provider"))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onCancel,
                modifier = Modifier.testableWithHandler("btn_llm_settings_picker_cancel") { onCancel() }
            ) {
                Text(localizedString("mobile.common_cancel"))
            }
        }
    )
}
