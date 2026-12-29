package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.models.CommunicationAdapter
import ai.ciris.mobile.shared.models.SetupOptions
import ai.ciris.mobile.shared.models.SigninState
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.theme.Ground
import ai.ciris.mobile.shared.viewmodels.FakeCIRISApiClientForBilling
import ai.ciris.mobile.shared.viewmodels.OwnerSession
import ai.ciris.mobile.shared.viewmodels.RecordingAddDevice
import ai.ciris.mobile.shared.viewmodels.RecordingOptions
import ai.ciris.mobile.shared.viewmodels.RecordingSetupNode
import ai.ciris.mobile.shared.viewmodels.SetupViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import kotlinx.serialization.json.Json

/**
 * The real wizard over a node that records every call (the logic tests' [RecordingSetupNode]), for the
 * screen tests and the preview. [provider] is a stand-in for the platform's native control: pressing it
 * holds a provider sign-in the way `CIRISApp`'s does, and sends nothing.
 */
internal class SetupRig(
    hasAgent: Boolean = true,
    nativeProvider: Boolean = true,
    signInAlwaysRequired: Boolean = false,
    itemTimeoutMs: Long = 5_000,
    val node: RecordingSetupNode = RecordingSetupNode(),
    /** The router question's read and write (CSD-150); null is a build that cannot make them. */
    readRouter: (suspend () -> ai.ciris.mobile.shared.models.PortMapping)? = null,
    writeRouter: (suspend (Boolean) -> ai.ciris.mobile.shared.models.PortMapping)? = null,
    /** The name from before a Start over; null is a setup with none. */
    before: ai.ciris.mobile.shared.auth.PreviousNameStore? = null,
    /** Whose sign-ins may be offered. A test of a Mac's page names it, or it is true on a Mac alone. */
    on: ai.ciris.mobile.shared.viewmodels.SignInPlatform = currentSignInPlatform(),
    /** What the AI assistant's city list finds for a text. */
    cities: (String) -> List<ai.ciris.mobile.shared.api.LocationResultData> = { emptyList() },
    /** What the AI assistant answers about its free tools; by itself, that it names none. */
    freeTools: suspend () -> ai.ciris.mobile.shared.viewmodels.FreeToolList = { ai.ciris.mobile.shared.viewmodels.toolsOfAnAssistantThatNamesNone() },
) : AutoCloseable {
    val options = RecordingOptions(SetupOptions.fromBody(Json.parseToJsonElement(OPTIONS)))
    val join = RecordingAddDevice()
    val kept = mutableMapOf<String, String>()
    /** Every address the wizard asked the browser to open (no browser is opened in a test). */
    val opened = mutableListOf<String>()
    var finished: OwnerSession? = null
    var finishedCalls = 0

    val vm = SetupViewModel(
        FakeCIRISApiClientForBilling(cities = cities),
        hasAgent = hasAgent,
        nodeOverride = node,
        addDeviceApiOverride = join,
        setupOptionsOverride = options,
        deviceStore = { k, v -> kept[k] = v },
        previousNameStore = before,
        signInAlwaysRequired = signInAlwaysRequired,
        nativeProviderSignIn = nativeProvider,
        addDevicePollMs = 5,
        itemTimeoutMs = itemTimeoutMs,
        ownerStandingAskMs = 1,
        ownerStandingMaxAskMs = 2,
        ownerStandingWindowMs = 6,
        heldPollMs = 5,
        signInProviders = ai.ciris.mobile.shared.viewmodels.signInProvidersOn(on),
    )

    val provider: ProviderSignIn? = if (!nativeProvider) null else ProviderSignIn("google", nativeApple = false) { done ->
        vm.holdProviderSignIn("google", "id-token", "sub-1", "ada@example.com", "Ada Lovelace")
        done(ProviderSignInResult.Held)
    }

    val sources = SetupSources(
        adapters = {
            listOf(
                CommunicationAdapter("api", "REST API", "Always on"),
                CommunicationAdapter("discord", "Discord", "Chat on Discord"),
                CommunicationAdapter("home_assistant", "Home Assistant", "Your home", enabled_by_default = true),
            )
        },
        freeTools = freeTools,
        portMapping = readRouter,
        putPortMapping = writeRouter,
    )

    init {
        node.signin = { SigninState(claimed = false, providers = listOf("google")) }
        // No request to add this device is live on this node (the fake's default resumes one).
        join.statusAnswer = { ai.ciris.mobile.shared.models.federation.AddDeviceProgress(state = "idle") }
    }

    fun scene(w: Int = 390, h: Int = 844, density: Float = 2f, ground: Ground = Ground.PAPER) =
        FirstRunKit.Scene(w, h, density) {
            FirstRunKit.Themed(ground) {
                SetupWizard(
                    viewModel = vm,
                    sources = sources,
                    onFinished = { finished = it; finishedCalls++ },
                    providerSignIn = provider,
                    claimPin = { "PIN-1234" },
                    openBrowser = { opened += it; true },
                )
            }
        }

    override fun close() {
        vm.resetState()
        stopViewModels(listOf(vm))
    }

    companion object {
        const val OPTIONS = """{"announce":{"default":true},"anonymous":{"available":false,"refusal_token":"onion_tier_unavailable_floor","relays_per_layer":[0,0,0]},"relay":{"can_opt_out":true,"default":{"off":true,"offering":true,"shaped_only":true},"is_fact":false},"shaping":{"classes":[],"default_position":"off","files_max_bytes":{},"link_count":8,"node_class":"home","positions":["off","offering","shaped_only"]}}"""
    }
}
