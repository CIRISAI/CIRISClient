package ai.ciris.mobile.shared.platform

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * Data class for pending text input requests.
 */
data class TextInputRequest(
    val testTag: String,
    val text: String,
    val clearFirst: Boolean = true,
    /** Numbered as it is posted: the same text typed twice is two requests (see ScrollRequest.seq). */
    val seq: Long = 0,
)

/**
 * Test automation support for UI element tracking.
 *
 * On desktop with test mode enabled, this tracks element positions
 * for the TestAutomationServer. On other platforms, this is a no-op.
 */
expect object TestAutomation {
    /**
     * Check if test mode is enabled.
     */
    fun isEnabled(): Boolean

    /**
     * Register a UI element for automation.
     * Called when elements are positioned on screen.
     */
    fun registerElement(testTag: String, x: Int, y: Int, width: Int, height: Int, text: String?)

    /**
     * Unregister a UI element.
     * Called when elements leave composition.
     */
    fun unregisterElement(testTag: String)

    /**
     * Update the current screen name.
     */
    fun setCurrentScreen(screen: String)

    /**
     * Clear all registered elements (on screen transition).
     */
    fun clearElements()

    /**
     * Register a click handler for an element.
     * Called by testableClickable modifier.
     */
    fun registerClickHandler(testTag: String, handler: () -> Unit)

    /**
     * Unregister a click handler.
     */
    fun unregisterClickHandler(testTag: String)

    /**
     * Trigger a click on an element (called by test server).
     * Returns true if handler was found and invoked.
     */
    fun triggerClick(testTag: String): Boolean

    /**
     * Does [testTag] have a registered click handler — i.e. can automation
     * actually DRIVE it, rather than guess at its pixels?
     *
     * THE INVARIANT THIS EXISTS TO MAKE CHECKABLE.
     *
     * A tag alone proves an element is VISIBLE, not that it is drivable.
     * `testable()` sets a tag and registers nothing, so `/click` fell back to a
     * blind mouse click at fixed coordinates — which is luck about DPI and
     * window size. It worked on Linux and Windows and missed on macOS five
     * times running, and a miss produced no verdict, no log line, and a
     * screenshot identical to a working screen (CIRISClient#28).
     *
     * That was one of 61 `btn_*` tags with no handler. Point-fixing them does
     * not hold, because nothing made the next one detectable. This makes
     * "tagged but not drivable" a fact the harness can assert on.
     */
    fun hasClickHandler(testTag: String): Boolean

    /**
     * Tags that have declared themselves text-drivable by collecting
     * [textInputRequests].
     *
     * Text entry is consumed per screen by hand, so a field can carry an
     * `input_*` tag with nothing listening — and `/input` answered
     * `success: true` after a fixed delay regardless, reporting text that was
     * never typed. A field registers here when it is listening.
     */
    fun registerInputSink(testTag: String)

    fun unregisterInputSink(testTag: String)

    fun hasInputSink(testTag: String): Boolean

    /**
     * Record what the field currently HOLDS, so `/input` can be verified from
     * outside (CIRISClient#31).
     *
     * `/input` answers on POST, not on apply: it drops a request into a
     * conflating StateFlow and returns success:true before any field has
     * collected it. Three inputs in quick succession can leave the first two
     * applied to nothing while every call reports success — which is what the
     * CIRISAgent gate hit, typing username/password/confirm and then reading
     * "Password is required" from the product's own validation.
     *
     * No consumer could detect that, because `/element` carried `text: null`
     * for input fields: the only witness was a screenshot. A field that reports
     * its value makes "acknowledged but not applied" a single poll instead.
     */
    fun setInputValue(testTag: String, value: String)

    /** What the field holds now, or null if it has never reported. */
    fun inputValue(testTag: String): String?

    /**
     * Flow of pending text input requests.
     * Text fields should observe this and handle requests for their tag.
     */
    val textInputRequests: StateFlow<TextInputRequest?>

    /**
     * Request text input to an element (called by test server).
     */
    fun requestTextInput(testTag: String, text: String, clearFirst: Boolean)

    /**
     * Clear a text input request (called after handling).
     */
    fun clearTextInputRequest()

    /**
     * Flow of pending file injection requests (for test automation).
     * InteractViewModel observes this to add injected files as attachments.
     */
    val fileInjectionRequests: StateFlow<PickedFile?>

    /**
     * Inject a file as an attachment (called by test server).
     */
    fun injectFile(name: String, mediaType: String, dataBase64: String, sizeBytes: Long)

    /**
     * Clear a file injection request (called after handling).
     */
    fun clearFileInjectionRequest()
}

/**
 * ONE IMPLEMENTATION, NOT THREE (CIRISClient#33).
 *
 * These were `expect` with four `actual`s, and every one of them was pure
 * Compose over `TestAutomationState` — which is already common. Nothing in them
 * was ever platform-specific, and the cost of pretending otherwise was three
 * defects in one month, each a copy missing a fix another copy already had:
 *
 *   #32  `testableClickable` kept the FIRST composition's onClick on Android
 *        and iOS, because their DisposableEffect was keyed on the tag alone.
 *        Desktop had fixed it with `rememberUpdatedState`. A programmatic click
 *        replayed a closure captured before the user typed, so Test Connection
 *        ran with an empty api key while the field visibly held one — and real
 *        mouse clicks were immune, which is why it survived manual testing.
 *
 *   #30  iOS's plain `testable()` registered on layout and never unregistered,
 *        so `/tree` described a screen that was not on screen. The fix for #32
 *        went into the two clickable variants here and not this one: one rule,
 *        four copies, a fix landing in two of the three that needed it.
 *
 * A gate finds these one platform and one release at a time. A single
 * implementation means the next fix is the last one.
 *
 * WHY THIS IS SAFE ON EVERY TARGET
 *
 * The only platform-specific thing is `TestAutomation.isEnabled()`, which stays
 * an `expect`. wasmJs returns `false` unconditionally — it serves no automation
 * server — so the common body no-ops there exactly as its hand-written actual
 * did, rather than registering elements nothing can read.
 *
 * ONE DELIBERATE BEHAVIOUR CHANGE: desktop measured with
 * `positionInWindow() + size`, Android and iOS with `boundsInWindow()`. They
 * agree for a fully visible element and differ for a clipped one, where
 * `boundsInWindow` reports the rect actually ON SCREEN. That is the more
 * correct answer for a click target — an unclipped rect can put a coordinate
 * outside the window for a partially scrolled row — and it is what two of the
 * three already did. Desktop's `/mouse-click` is the only consumer of these
 * coordinates, and `e2e-desktop` exercises it on every push.
 */
/** The size an element was last measured at, read when it is asked to come into view. */
private class Measured { var size: IntSize = IntSize.Zero }

/**
 * Room kept around an element brought into view: its label above a field, and the "More below" fade at the foot of
 * a step (72 dp, `StepFlow`), so a field is not revealed under it.
 */
private val REVEAL_MARGIN = 96.dp

/**
 * Answer the automation's request to bring [tag] into view ([TestAutomationState.revealRequests]): its scroll
 * containers move it, with [REVEAL_MARGIN] around it, and the request is cleared once they have, which is what the
 * action waits on. In test mode only; an element already in view does not move.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.revealOnRequest(tag: String): Modifier {
    val requester = remember { BringIntoViewRequester() }
    val measured = remember { Measured() }
    val margin = with(LocalDensity.current) { REVEAL_MARGIN.toPx() }
    DisposableEffect(tag) {
        ai.ciris.mobile.shared.testing.TestAutomationState.registerRevealer(tag)
        onDispose { ai.ciris.mobile.shared.testing.TestAutomationState.unregisterRevealer(tag) }
    }
    LaunchedEffect(tag, margin) {
        ai.ciris.mobile.shared.testing.TestAutomationState.revealRequests.collect { request ->
            if (request == null || request.testTag != tag) return@collect
            try {
                val size = measured.size
                requester.bringIntoView(Rect(0f, -margin, size.width.toFloat(), size.height + margin))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {
                // A reveal is how the action looks, not whether it happens: the action goes ahead either way.
            } finally {
                ai.ciris.mobile.shared.testing.TestAutomationState.clearRevealRequest(request)
            }
        }
    }
    return this.bringIntoViewRequester(requester).onSizeChanged { measured.size = it }
}

private fun Modifier.trackPosition(tag: String, text: String?): Modifier =
    this.onGloballyPositioned { coords ->
        val bounds = coords.boundsInWindow()
        TestAutomation.registerElement(
            tag,
            bounds.left.toInt(), bounds.top.toInt(),
            bounds.width.toInt(), bounds.height.toInt(),
            text,
        )
    }

/**
 * Track an element's position for automation. Tag only when test mode is off.
 *
 * Registered on composition and UNREGISTERED ON DISPOSE. Without the disposal an
 * entry outlives the composable that owned it and `/tree` reports a control that
 * is not on screen — worse than a missing entry, because nothing can tell a
 * ghost from a live control (#30).
 */
fun Modifier.testable(tag: String, text: String? = null): Modifier = composed {
    if (!TestAutomation.isEnabled()) return@composed this.testTag(tag)
    DisposableEffect(tag) {
        onDispose { TestAutomation.unregisterElement(tag) }
    }
    this.testTag(tag).revealOnRequest(tag).trackPosition(tag, text)
}

/**
 * Track an element that only SHOWS something, though its name starts like a control's: a status chip, a verdict badge.
 *
 * `chip_…` names what a person presses, so `/undrivable` and `check_ui_drivable.py` ask each of them for a press. A
 * chip that only shows has none to give, and its tag was left off the screen, or kept in a constant the check does
 * not read, to get past the question. This registers the element as [testable] does and marks it as shown only
 * ([RestingElements]): the route leaves it out, and the check asks nothing of this name. Never for something a person
 * can press: that one needs [testableWithHandler] or [testableClickable].
 */
fun Modifier.testableResting(tag: String, text: String? = null): Modifier = composed {
    if (!TestAutomation.isEnabled()) return@composed this.testTag(tag)
    DisposableEffect(tag) {
        RestingElements.mark(tag, resting = true)
        onDispose {
            RestingElements.mark(tag, resting = false)
            TestAutomation.unregisterElement(tag)
        }
    }
    this.testTag(tag).revealOnRequest(tag).trackPosition(tag, text)
}

/** The elements composed right now that only show something ([testableResting]), for `/undrivable` on every platform. */
object RestingElements {
    private val tags = MutableStateFlow<Set<String>>(emptySet())

    fun mark(tag: String, resting: Boolean) =
        tags.update { if (resting) it + tag else it - tag }

    fun isResting(tag: String): Boolean = tag in tags.value
}

/**
 * Register [tag]'s programmatic click handler only while the control is
 * [enabled]; a disabled control has none.
 *
 * With no handler `/tree` reports `canClick: false` — which is what a disabled
 * control IS — and `/click` answers that it is disabled ([DisabledControls]). The handler used to
 * be registered unconditionally, so `/click btn_next` ran the wizard's final
 * step while Next was greyed out for a step already in flight (CIRISClient#69):
 * a robot could do what no person could.
 */
internal fun bindClickHandler(tag: String, enabled: Boolean, handler: () -> Unit) {
    if (enabled) TestAutomation.registerClickHandler(tag, handler)
    else TestAutomation.unregisterClickHandler(tag)
    DisabledControls.mark(tag, disabled = !enabled)
}

/** The control is gone (or its `enabled` is about to change): no handler, and no longer "disabled". */
internal fun releaseClickHandler(tag: String) {
    TestAutomation.unregisterClickHandler(tag)
    DisabledControls.mark(tag, disabled = false)
}

/**
 * The controls composed right now with `enabled = false` — so `/click` can say
 * "disabled" instead of "no click handler", on every platform, in one sentence.
 *
 * iOS, run 36733112700: a disabled Provision submit answered `/click` with 404
 * "No click handler", which reads as a wiring defect, while desktop fell back
 * to a coordinate click on the greyed-out button and answered success. Three
 * platforms, two answers, neither of them "disabled". A disabled control is
 * a known state of a known control, and the answer now names it (HTTP 409,
 * `action = "click-refused"`).
 */
object DisabledControls {
    /** The `action` a refused click reports; the servers map it to HTTP 409. */
    const val REFUSED_ACTION = "click-refused"

    private val tags = MutableStateFlow<Set<String>>(emptySet())

    fun mark(tag: String, disabled: Boolean) =
        tags.update { if (disabled) it + tag else it - tag }

    fun isDisabled(tag: String): Boolean = tag in tags.value

    fun refusal(tag: String): String =
        "$tag is disabled: it refuses /click, as it refuses a press, until the screen enables it"
}

/**
 * Track an element AND register a programmatic click handler, plus `clickable`.
 *
 * `rememberUpdatedState` is the whole of #32: the DisposableEffect is keyed on
 * the tag so it runs once, and without the indirection the handler it registered
 * would keep calling the FIRST composition's lambda forever.
 *
 * [enabled] must be the same value the control's own `enabled` has (a Button's
 * `enabled = …`): false removes both the `clickable` and the automation handler,
 * so neither a pointer nor `/click` can press what the screen has disabled. The
 * handler follows [enabled] in its own effect; the element's registration does
 * not, because re-registering a position on every toggle would drop it from
 * `/tree` until the next layout.
 */
fun Modifier.testableClickable(
    tag: String,
    text: String? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier = composed {
    if (!TestAutomation.isEnabled()) return@composed this.testTag(tag).clickable(enabled = enabled) { onClick() }
    val currentOnClick by rememberUpdatedState(onClick)
    DisposableEffect(tag) {
        onDispose {
            releaseClickHandler(tag)
            TestAutomation.unregisterElement(tag)
        }
    }
    DisposableEffect(tag, enabled) {
        bindClickHandler(tag, enabled) { currentOnClick() }
        onDispose { releaseClickHandler(tag) }
    }
    this.testTag(tag).clickable(enabled = enabled) { onClick() }.revealOnRequest(tag).trackPosition(tag, text)
}

/**
 * Track an element and register a handler WITHOUT adding `clickable`.
 *
 * For components that already handle their own clicks (Button, DropdownMenuItem)
 * — adding another `clickable` would give them two. Pass the component's
 * `enabled`, so a disabled one is disabled to `/click` too.
 */
fun Modifier.testableWithHandler(
    tag: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier = composed {
    if (!TestAutomation.isEnabled()) return@composed this.testTag(tag)
    val currentOnClick by rememberUpdatedState(onClick)
    DisposableEffect(tag) {
        onDispose {
            releaseClickHandler(tag)
            TestAutomation.unregisterElement(tag)
        }
    }
    // [enabled] is the component's own `enabled`, bound as in
    // [testableClickable]. A guard INSIDE the handler (`{ if (enabled) … }`)
    // answered /click with success while doing nothing: iOS, run 36733112700,
    // csd_005 clicked Add in the frame before the typed key enabled it, and
    // nothing was sent and nothing said so.
    DisposableEffect(tag, enabled) {
        bindClickHandler(tag, enabled) { currentOnClick() }
        onDispose { releaseClickHandler(tag) }
    }
    this.testTag(tag).revealOnRequest(tag).trackPosition(tag, null)
}

/**
 * Track an element, register a programmatic click handler, and add
 * `combinedClickable` — a tap AND a long-press on ONE gesture node.
 *
 * `ItemRow` needs both: tap opens the item, long-press opens its receipt.
 * Stacking `combinedClickable` on top of [testableClickable]'s `clickable`
 * would put two gesture detectors on the same node racing for the press, so
 * this is its own variant. The long-press is NOT automation-drivable (there is
 * no `/long-press`), which is exactly why the receipt also has its own tagged
 * button — see `ui/primitives/ItemRow.kt`.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.testableCombinedClickable(
    tag: String,
    text: String? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    if (!TestAutomation.isEnabled()) {
        return@composed this.testTag(tag).combinedClickable(onLongClick = onLongClick) { onClick() }
    }
    val currentOnClick by rememberUpdatedState(onClick)
    DisposableEffect(tag) {
        TestAutomation.registerClickHandler(tag) { currentOnClick() }
        onDispose {
            TestAutomation.unregisterClickHandler(tag)
            TestAutomation.unregisterElement(tag)
        }
    }
    this.testTag(tag).combinedClickable(onLongClick = onLongClick) { onClick() }.revealOnRequest(tag).trackPosition(tag, text)
}
