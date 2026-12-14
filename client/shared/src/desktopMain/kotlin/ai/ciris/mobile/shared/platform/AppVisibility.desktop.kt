package ai.ciris.mobile.shared.platform

/** Nothing to observe: on this platform the gate never waits ([AppVisibility.enforced] is false). */
internal actual fun installVisibilityObserver() = Unit
