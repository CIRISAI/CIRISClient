package ai.ciris.mobile.shared.testing

import android.content.Context
import android.content.pm.ApplicationInfo

/**
 * Whether the RUNNING app is debuggable: `ApplicationInfo.FLAG_DEBUGGABLE` of
 * the app this library is loaded into, read at runtime.
 *
 * Not this library's `BuildConfig`. The library ships as one release AAR, and
 * the agent's app and this repo's app both embed it in a debug and a release
 * build of their own; only the host's manifest says which one is running.
 *
 * It is what [TestModeGate] asks before it reads any switch outside the app
 * (CIRISClient#473).
 *
 * UNKNOWN IS NOT DEBUGGABLE. The context arrives at process start, from the
 * library's own provider (`AppVisibilityInitProvider`, merged into every
 * host's manifest and created before any activity), and again from
 * `initUrlOpener`. A process that has neither answers false, and false is not
 * remembered, so a context that arrives later is still asked.
 */
internal object RunningApp {
    @Volatile private var app: Context? = null
    @Volatile private var debuggable: Boolean? = null

    fun attach(context: Context) {
        if (app == null) app = context.applicationContext ?: context
    }

    fun isDebuggable(): Boolean {
        debuggable?.let { return it }
        val info = app?.applicationInfo ?: return false
        return ((info.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0).also { debuggable = it }
    }
}
