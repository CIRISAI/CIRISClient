package ai.ciris.mobile.shared.calls

import ai.ciris.mobile.shared.calls.media.platformCallMediaDevices
import ai.ciris.mobile.shared.platform.AppVisibility
import kotlinx.coroutines.CoroutineScope

/**
 * iOS rings through the call speaker while the app is open. A closed or suspended app
 * is not rung: that takes a push and CallKit (CIRISClient#458), and nothing here
 * stands in for them.
 */
internal actual fun platformRingSound(scope: CoroutineScope): RingSound =
    SpeakerRingSound(RingTone({ platformCallMediaDevices().speaker() }, scope))

internal actual fun platformRingNotifier(): RingNotifier = RingNotifier.None

internal actual fun platformAppInFront(): Boolean = AppVisibility.state.value.visible
