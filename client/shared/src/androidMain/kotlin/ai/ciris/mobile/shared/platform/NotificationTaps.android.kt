package ai.ciris.mobile.shared.platform

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.util.Consumer

/**
 * The notification's intent comes to the activity: with its start, or, where the app runs, as a new one. Both are heard here, in the
 * library, so every app that draws it follows the press without a line of its own.
 */
@Composable
actual fun NotificationTapsHost() {
    val activity = LocalContext.current.activity() ?: return
    DisposableEffect(activity) {
        // One that is opened again from the list of recent apps carries the old intent: that is no press.
        fun hear(intent: Intent?) {
            if (intent == null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
            val to = intent.getStringExtra(NotificationTarget.KEY) ?: return
            intent.removeExtra(NotificationTarget.KEY)
            NotificationTaps.press(to)
        }
        hear(activity.intent)
        val listener = Consumer<Intent> { hear(it) }
        activity.addOnNewIntentListener(listener)
        onDispose { activity.removeOnNewIntentListener(listener) }
    }
}

private tailrec fun Context.activity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}
