package ai.ciris.mobile.shared.testing

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * Shared data models for the test automation HTTP server.
 * Used by all platforms (Desktop, iOS, Android).
 */

@Serializable
data class ElementInfo(
    val testTag: String,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val text: String? = null,
    val centerX: Int,
    val centerY: Int,
    /**
     * Whether automation can DRIVE this element, not merely see it.
     *
     * A tag proves visibility and nothing more. Desktop has carried these since
     * 0.5.197; mobile did not, so a harness could read /tree on Android or iOS
     * and have no way to tell a driveable control from a decorative one
     * (CIRISClient#28).
     */
    val canClick: Boolean = false,
    /** Whether a field is listening for /input, rather than merely tagged. */
    val canInput: Boolean = false,
    /**
     * What a text field currently holds, or null for anything that is not one.
     *
     * `/element` carried `text: null` for input fields, so no consumer could
     * confirm that an `/input` had actually landed — the only witness was the
     * app's own validation UI in a screenshot (CIRISClient#31).
     */
    val inputValue: String? = null,
    /**
     * Whether any of this element is ON SCREEN.
     *
     * A composable can be composed and positioned while entirely outside the
     * window: `ModalNavigationDrawer` composes its drawer content always and
     * translates it off screen when closed, so on a phone the whole nav rail
     * (`menu_logout`, `btn_governance_menu`, ...) is registered, has a click
     * handler, and cannot be seen or tapped. `/tree` listed it as present and
     * a harness waited 20s for it (CIRISClient#33). `boundsInWindow()` clips
     * to the window, so a fully off-screen element registers with zero size;
     * that is what this reads.
     */
    val visible: Boolean = true
)

/**
 * ON SCREEN means the window-clipped bounds have area. See [ElementInfo.visible].
 * One function, used by every registry, so "present" and "usable" cannot
 * drift apart per platform.
 */
fun isOnScreen(width: Int, height: Int): Boolean = width > 0 && height > 0

@Serializable
data class HealthResponse(val status: String, val testMode: Boolean)

@Serializable
data class TreeResponse(val screen: String, val elements: List<ElementInfo>, val count: Int)

@Serializable
data class ScreenResponse(val screen: String)

/**
 * The app's own account of the gates a walk-test needs to assert.
 *
 * `/screen` and `/tree` can only tell a harness what is DRAWN, and the two
 * things a client of a federation node must get right are not drawings: which
 * node it is talking to, and whether that node is carrying a brain. Inferring
 * the mode from which widgets happen to be on screen makes the assertion a
 * restatement of the layout -- it goes green for a client that renders agent
 * affordances against a bare node, which is the bug.
 *
 * [clientMode] is `ClientMode.name`, or `"unset"` while the probe is still
 * undetermined -- which is a REAL state, not a missing value: a folded brain
 * that is not answering must leave the gate unset and be retried, never latched
 * (CIRISServer#390). A harness has to be able to see the difference.
 */
@Serializable
data class StateResponse(
    val screen: String,
    val testMode: Boolean,
    val clientMode: String,
    val nodeUrl: String,
    /** The circle and tab the shell stands in — see `TestAutomationState.circle`. */
    val circle: String = "",
    val tab: String = "",
    /** The destination the destinations shell stands on — see `TestAutomationState.destination`. */
    val destination: String = "",
    /**
     * A blocking overlay the host draws OVER the app, outside Compose, so no tag
     * shows it: on iOS "resuming" or "restart_required". Empty when none. A
     * harness clicks straight through one, so it must ask (runs 41901714445 and
     * 40951641548 passed with "Resuming…" over every screen).
     */
    val hostOverlay: String = "",
    /** The test-mode display name the harness set (POST /display-name), or "" when none: see [TestDisplayName]. */
    val displayName: String = "",
    /** The UX variants in force, by full name (`CIRIS_VARIANT_DEMO` -> `on`, else `control`): see [UxVariants]. */
    val variants: Map<String, String> = emptyMap(),
    /**
     * Whether this device runs a model itself (`onDeviceModelOffered`; CSD-083 `device.on_device`). First run then
     * draws "On this device" as its first provider (`opt_setup_agent_provider.on_device`), else a server the person
     * runs (`.local`). Nothing drawn before that step says which, and a run is planned before it, so it must ask.
     */
    val onDeviceModel: Boolean = false,
)

/**
 * Tagged elements on the current screen that automation can SEE but not DRIVE.
 *
 * The pre-flight a harness runs before driving a screen, so it fails with a
 * list rather than discovering gaps one flaky control at a time. Desktop has
 * served this since 0.5.197; adding it here puts it on all five platforms,
 * which is what makes it safe to depend on (CIRISClient#28, #30).
 */
@Serializable
data class UndrivableResponse(
    val screen: String,
    val undrivable: List<String>,
    val count: Int
)

@Serializable
data class ClickRequest(val testTag: String)

/** POST /display-name: the name the app shows for its owner in test mode; blank clears it ([TestDisplayName]). */
@Serializable
data class DisplayNameRequest(val name: String = "")

@Serializable
data class InputRequest(val testTag: String, val text: String, val clearFirst: Boolean = true)

@Serializable
data class NavigateRequest(val screen: String)

@Serializable
data class WaitRequest(val testTag: String, val timeoutMs: Int? = 5000)

@Serializable
data class ScreenshotRequest(val path: String, val format: String? = "png")

@Serializable
data class ScrollRequest(
    val testTag: String,
    val direction: String = "down",
    val amount: Int = 300,
    /**
     * WHICH scrollable to move, when the screen has more than one.
     *
     * Without this the dispatcher can only guess — most-recent-that-can-move —
     * and on a screen whose content scrolls, every request went to the content.
     * The nav rail therefore could not be scrolled at all from a detail screen,
     * so a harness could not reach a group header that had scrolled out of
     * view, and the screens under it were unreachable. Null keeps the guess.
     */
    val container: String? = null,
    /**
     * Numbered by [TestAutomationState.requestScroll], never sent: two identical
     * steps are two requests. A StateFlow drops a value EQUAL to the last one its
     * collector saw, so a step posted before a busy UI thread had seen the `null`
     * between them was never delivered, and nothing cleared it.
     */
    @Transient val seq: Long = 0,
)

/** Where the scrollable was, where it ended up, and how far it can go. */
@Serializable
data class ScrollOutcome(val from: Int, val to: Int, val max: Int)

/**
 * `POST /inject-file` — a file handed to the chat paperclip as if picked
 * (CIRISClient#222). The same shape on every platform's server.
 *
 * [target] says which picker it stands in for: [TARGET_CHAT] (the default, and
 * the only one before CIRISClient#395) is the chat paperclip, which takes it at
 * once; [TARGET_FILES] arms the Files screen's add, whose next press takes it
 * in place of the platform picker (CSD-007 `add`).
 */
@Serializable
data class InjectFileRequest(
    val filename: String,
    val mediaType: String,
    val dataBase64: String,
    val sizeBytes: Long,
    val target: String = TARGET_CHAT,
) {
    companion object {
        const val TARGET_CHAT = "chat"
        const val TARGET_FILES = "files"
    }
}

/**
 * `POST /inject-media` — a runner's own clip or recording for this device's
 * camera, microphone or screen share in a call (test mode only). The same shape
 * on every platform's server.
 *
 * [kind] is `camera`, `microphone` or `screen`. Give ONE of [path] (a file the
 * app can read where it is: on a phone, inside its own files) or [bytes]
 * (base64; written into the app's test-media directory, at most
 * [TestAutomationHandler.INJECT_MEDIA_MAX_BYTES]). [clear] forgets a named file
 * for [kind], back to the test pattern or tone. Video is Y4M 4:2:0; audio is
 * s16le mono 48 kHz, raw or WAV. The file is read and checked before the answer:
 * a refusal names its reason, and nothing is supplied.
 */
@Serializable
data class InjectMediaRequest(
    val kind: String,
    val path: String? = null,
    val bytes: String? = null,
    val clear: Boolean = false,
)

@Serializable
data class ActionResponse(
    val success: Boolean,
    val element: String? = null,
    val action: String? = null,
    val coordinates: String? = null,
    val text: String? = null,
    val screen: String? = null,
    val error: String? = null
)

/**
 * Combined action + view request.
 * Performs an action, waits, then returns the updated UI state.
 * Reduces 3 API calls to 1.
 */
@Serializable
data class ActAndViewRequest(
    val action: String,                    // "click", "input", "wait"
    val testTag: String,                   // Target element
    val text: String? = null,              // For input action
    val clearFirst: Boolean = true,        // For input action
    val waitMs: Int = 500,                 // Wait after action before reading tree
    val filterTags: List<String>? = null   // Only return elements matching these patterns (substring match)
)

@Serializable
data class ActAndViewResponse(
    val actionResult: ActionResponse,
    val screen: String,
    val elements: List<ElementInfo>,
    val elementCount: Int
)
