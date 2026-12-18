package ai.ciris.mobile.shared.calls

import ai.ciris.mobile.shared.calls.media.platformCallMediaDevices
import ai.ciris.mobile.shared.platform.AppVisibility
import kotlinx.coroutines.CoroutineScope

/** The browser rings through the call speaker while the page is open; it has no notice of its own here. */
internal actual fun platformRingSound(scope: CoroutineScope): RingSound =
    SpeakerRingSound(RingTone({ platformCallMediaDevices().speaker() }, scope))

internal actual fun platformRingNotifier(): RingNotifier = RingNotifier.None

internal actual fun platformAppInFront(): Boolean = AppVisibility.state.value.visible
