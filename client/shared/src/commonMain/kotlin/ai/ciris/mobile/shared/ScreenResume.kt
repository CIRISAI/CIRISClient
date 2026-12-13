package ai.ciris.mobile.shared

/**
 * The screen the person is on, held by the PROCESS (CIRISClient#459).
 *
 * Everything else that says where the person is belongs to one composition:
 * `currentScreen` is a `remember`, and the view models live in the Activity's
 * store. Android can destroy the Activity while the process, the runtime and
 * the node all live, and a new Activity then composes from `Screen.Startup`
 * with nothing to say where the person was. They landed on the first screen
 * and read it as a restart.
 *
 * This holds the one thing the next composition needs, the route. It dies with
 * the process, and a new process is a start. It is not a back stack and it
 * holds no screen's contents: a returned-to screen loads again from the node.
 */
internal object ScreenResume {
    /** The last screen shown inside the shell; null before sign-in, after sign-out and after a restart. */
    var held: Screen? = null
}

/**
 * What the process holds once a composition shows [shown].
 *
 * @param landed this composition has already left Startup once. Every
 *   composition BEGINS on Startup, and that first Startup says nothing about
 *   where the person was. A return to it is a restart (Retry, a reset, a
 *   change of node), and nothing is held across one.
 */
internal fun heldAfter(held: Screen?, shown: Screen, landed: Boolean): Screen? = when (shown) {
    Screen.Startup -> if (landed) null else held
    // Outside the shell there is nowhere to return to.
    Screen.Login, Screen.Setup, Screen.ServerConnection, is Screen.MeshUpgraded -> null
    else -> shown
}

/**
 * Where a recreated screen returns the person, or null for the ordinary landing.
 *
 * Only over a backend that was already serving ([backendAlreadyServing]): after
 * a real start the app lands where a start lands.
 *
 * Not every held screen can be opened by its name alone, so:
 * - a call ended with the screen that held it, and returns to its room;
 * - a room, a circle's tab, an instrument and a files list carry everything
 *   their screen reads, and return as they are;
 * - anything else returns as the card the shell opens for it, which is the
 *   screen itself when it is a card and its card when it is a leaf entered with
 *   state the old screen held (a peer's detail, a claim in progress);
 * - a screen with no card returns null.
 */
internal fun resumeTarget(held: Screen?, backendAlreadyServing: Boolean): Screen? = when {
    held == null || !backendAlreadyServing -> null
    held is Screen.Call -> held.room
    held is Screen.UserChat || held is Screen.CircleTab || held is Screen.Instrument || held is Screen.Files -> held
    else -> screenToSurface(held)?.let { surfaceToScreen(it) }
}
