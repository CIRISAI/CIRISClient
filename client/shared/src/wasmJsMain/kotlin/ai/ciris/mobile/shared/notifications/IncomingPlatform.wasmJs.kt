package ai.ciris.mobile.shared.notifications

/** The browser page has no sound of its own for a new message. */
internal actual fun platformOnceSound(): OnceSound = OnceSound.Quiet
