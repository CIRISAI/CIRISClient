package ai.ciris.mobile.shared.platform

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import ai.ciris.mobile.shared.testing.TestAutomationState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collectLatest

/**
 * A SCROLLABLE SCREEN THAT AUTOMATION CAN ACTUALLY SCROLL.
 *
 * `/scroll` posted to a StateFlow that NOTHING IN THE TREE COLLECTED, on any
 * platform, and answered `success: true` regardless (CIRISClient#33). Nobody
 * noticed while `/click` and `/input` still drove off-screen elements through
 * a coordinate fallback; when 0.5.206 correctly made them refuse, a harness
 * recovering by scrolling was told the scroll worked and then met the same
 * refusal — which reads as a broken app rather than a missing feature.
 *
 * This is the missing half. Use it wherever a screen scrolls:
 *
 *     Modifier.testableVerticalScroll()                     // was: verticalScroll(rememberScrollState())
 *     val s = rememberTestableScrollState(); Modifier.verticalScroll(s)   // when the state is needed (a scrollbar)
 *
 * ONE IMPLEMENTATION, NOT A PER-PLATFORM COPY (CIRISClient#33). Registration
 * and dispatch are common code, so a screen cannot be scrollable on desktop
 * and inert on Android — which is exactly how Android ended up without the
 * `/scroll` route at all while the shared handler existed.
 *
 * Outside test mode this is `rememberScrollState()` and nothing else: no
 * registration, no collector, no cost.
 */
@Composable
fun rememberTestableScrollState(initial: Int = 0, name: String? = null): ScrollState {
    val state = rememberScrollState(initial)
    if (!TestAutomation.isEnabled()) return state

    // The token identifies THIS scrollable among any that are composed. The
    // most recent one owns the dispatch, so a scrollable dialog over a
    // scrollable screen scrolls the dialog — what a person would expect, and
    // what stops two collectors racing on one request.
    val token = remember(name) { TestAutomationState.registerScrollable(name) }
    DisposableEffect(token) {
        onDispose { TestAutomationState.unregisterScrollable(token) }
    }

    // Publish how far this scrollable can travel, so the dispatcher can pick a
    // container that is able to move rather than merely the newest one.
    LaunchedEffect(token, state.maxValue) {
        TestAutomationState.setScrollableCapacity(token, state.maxValue)
    }

    LaunchedEffect(token, state) {
        TestAutomationState.scrollRequests.collectLatest { request ->
            if (request == null ||
                !TestAutomationState.isActiveScrollable(token, request.container)
            ) return@collectLatest
            val delta = when (request.direction.lowercase()) {
                "up" -> -request.amount
                else -> request.amount
            }
            val before = state.value
            try {
                state.animateScrollBy(delta.toFloat())
            } catch (e: CancellationException) {
                // Another scroll took over, or the screen went away. Given up by name, or
                // nothing would ever clear it: collectLatest swallows this.
                TestAutomationState.clearScrollRequest(request)
                throw e
            }
            // REPORT THE MOVEMENT, NOT THE ATTEMPT. A scrollable with no
            // overflow, or one already at its end, consumes the request and
            // does not move; without these offsets `/scroll` answered 200 for
            // that exactly as for a scroll that worked (CIRISClient#44).
            TestAutomationState.recordScrollOutcome(before, state.value, state.maxValue)
            // CLEARING IS THE ACKNOWLEDGEMENT. handleScroll waits for this, so
            // it must happen after the scroll has run, never before.
            TestAutomationState.clearScrollRequest(request)
        }
    }
    return state
}

/** `verticalScroll` over a state automation can drive. See [rememberTestableScrollState]. */
fun Modifier.testableVerticalScroll(name: String? = null): Modifier = composed {
    verticalScroll(rememberTestableScrollState(name = name))
}

/**
 * The same, for a LAZY list. A `LazyColumn` over a bare `rememberLazyListState()`
 * is a container `/scroll` cannot reach: the request goes to whatever other
 * scrollable is registered, which moves and reports `moved` while the row the
 * caller wants stays where it was (CIRISClient#427: People's list under the
 * add card on the Android emulator, "composed but off screen after scrolling
 * (scrolls: down: moved)").
 *
 * A lazy list knows no total height, so the offsets it reports are an estimate
 * from the average height of the items it has laid out: enough for `/scroll`
 * to tell moved from stuck and top from bottom, which is all it says.
 */
@Composable
fun rememberTestableLazyListState(name: String? = null): LazyListState {
    val state = rememberLazyListState()
    if (!TestAutomation.isEnabled()) return state

    val token = remember(name) { TestAutomationState.registerScrollable(name) }
    DisposableEffect(token) {
        onDispose { TestAutomationState.unregisterScrollable(token) }
    }
    LaunchedEffect(token, state) {
        snapshotFlow { lazyMax(state) }.collect { TestAutomationState.setScrollableCapacity(token, it) }
    }
    LaunchedEffect(token, state) {
        TestAutomationState.scrollRequests.collectLatest { request ->
            if (request == null ||
                !TestAutomationState.isActiveScrollable(token, request.container)
            ) return@collectLatest
            val delta = when (request.direction.lowercase()) {
                "up" -> -request.amount
                else -> request.amount
            }
            val before = lazyOffset(state)
            try {
                state.animateScrollBy(delta.toFloat())
            } catch (e: CancellationException) {
                TestAutomationState.clearScrollRequest(request)
                throw e
            }
            TestAutomationState.recordScrollOutcome(before, lazyOffset(state), lazyMax(state))
            TestAutomationState.clearScrollRequest(request)
        }
    }
    return state
}

private fun lazyAverageItem(state: LazyListState): Int {
    val seen = state.layoutInfo.visibleItemsInfo
    return if (seen.isEmpty()) 0 else seen.sumOf { it.size } / seen.size
}

/** How far down the list is, in estimated pixels. */
private fun lazyOffset(state: LazyListState): Int =
    state.firstVisibleItemIndex * lazyAverageItem(state) + state.firstVisibleItemScrollOffset

/** How far it can go, in the same estimate; 0 when it cannot move either way. */
private fun lazyMax(state: LazyListState): Int {
    if (!state.canScrollForward && !state.canScrollBackward) return 0
    val info = state.layoutInfo
    val viewport = info.viewportEndOffset - info.viewportStartOffset
    val estimate = info.totalItemsCount * lazyAverageItem(state) - viewport
    // At the end the estimate can fall short of where the list is; never below it.
    return maxOf(estimate, lazyOffset(state), 1)
}
