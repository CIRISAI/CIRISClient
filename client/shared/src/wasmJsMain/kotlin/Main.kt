import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.CanvasBasedWindow
import ai.ciris.mobile.shared.CIRISApp
import ai.ciris.mobile.shared.platform.openedByHomeAssistant
import ai.ciris.mobile.shared.platform.pageDevice
import ai.ciris.mobile.shared.platform.platformLog
import kotlinx.browser.window

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    // Note: Loading overlay is hidden by timeout in index.html
    // Compose-ready event would require WASM-specific JS interop

    val isHAMode = openedByHomeAssistant(window.location.host, window.location.pathname, window.location.search)

    CanvasBasedWindow(
        canvasElementId = "ComposeTarget",
        title = "CIRIS Agent"
    ) {
        CIRISApp(
            accessToken = "",
            // NODE VENDOR DRIFT #17 (restored after the 2.9.28 re-vendor
            // reworded it): in the browser both surfaces are reached through
            // the same origin (the HA ingress / static host proxies them), so
            // brain and node share one base URL rather than the :8080 / :4243
            // split.
            apiBaseUrl = firstDevice,
            nodeBaseUrl = firstDevice,
            googleSignInCallback = null,
            isHAAddonMode = isHAMode
        )
    }
}

/** The device that served this page; what a link may add to that is [pageDevice]'s to say. Asked once. */
private val firstDevice: String by lazy {
    val page = pageDevice(window.location.protocol, window.location.host, window.location.search)
    if (page.leftAlone) platformLog("Main", "[WARN] the page's address names another device (api): left alone")
    page.address
}
