package ai.ciris.mobile.shared.platform

import android.app.Activity
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner

/** Android's observer is installed at process start by [AppVisibilityInitProvider]; nothing to do on first use. */
internal actual fun installVisibilityObserver() = Unit

/**
 * Tells [AppVisibility] when the app is in front of the person, in EVERY host
 * that embeds this library, without the host's own code: declared in the
 * library's manifest, so manifest merging puts it in this repo's app and in
 * the agent's app alike (which consume the AAR as a bare file), and Android
 * creates it on the main thread before any activity or service.
 */
class AppVisibilityInitProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        // The same early start tells the test-mode gate which app it is in, before
        // anything can ask whether this build is debuggable (CIRISClient#473).
        context?.let(ai.ciris.mobile.shared.testing.RunningApp::attach)
        (context?.applicationContext as? Application)?.let(::installAndroidVisibility)
        return true
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}

private var visibilityInstalled = false

/**
 * `ProcessLifecycleOwner`: ON_START is the first activity started, ON_STOP the
 * last one stopped (after its 700 ms debounce, so a rotation is not a trip to
 * the background). A host without lifecycle-process on its classpath gets the
 * same count from the activity callbacks instead of a crash.
 */
internal fun installAndroidVisibility(app: Application) {
    if (visibilityInstalled) return
    visibilityInstalled = true
    try {
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = AppVisibility.reportForeground()
            override fun onStop(owner: LifecycleOwner) = AppVisibility.reportBackground()
        })
        Log.i("AppVisibility", "installed (ProcessLifecycleOwner)")
    } catch (e: Throwable) {
        // NoClassDefFoundError: the host did not ship androidx.lifecycle:lifecycle-process.
        app.registerActivityLifecycleCallbacks(StartedActivities())
        Log.i("AppVisibility", "installed (activity callbacks; no ProcessLifecycleOwner: ${e::class.simpleName})")
    }
}

private class StartedActivities : Application.ActivityLifecycleCallbacks {
    private var started = 0
    override fun onActivityStarted(activity: Activity) {
        if (started++ == 0) AppVisibility.reportForeground()
    }
    override fun onActivityStopped(activity: Activity) {
        started = (started - 1).coerceAtLeast(0)
        if (started == 0 && !activity.isChangingConfigurations) AppVisibility.reportBackground()
    }
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
