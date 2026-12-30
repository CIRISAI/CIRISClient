package ai.ciris.mobile.shared.platform

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred

/**
 * Android. From 13 on, showing a notification is a permission the person is asked for (`POST_NOTIFICATIONS`); before
 * that there is no question, only the switch in the system's settings. Android does not say whether its question was
 * ever put, so this app remembers that it asked and was told no: after that the way is the system's settings, and the
 * person is not asked a second time by a button that reads as if it were the first.
 */
@Composable
actual fun rememberSystemNotices(): SystemNoticesAccess {
    val context = LocalContext.current
    // The launcher's callback is fixed at registration; the one who waits is not.
    val waiting = remember { arrayOfNulls<CompletableDeferred<Boolean>>(1) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        waiting[0]?.complete(granted)
        waiting[0] = null
    }
    return remember(context, launcher) {
        object : SystemNoticesAccess {
            private val kept = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

            override suspend fun state(): SystemNotices = systemNoticesOf(
                asksFirst = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
                turnedOn = NotificationManagerCompat.from(context).areNotificationsEnabled(),
                saidNo = kept.getBoolean(SAID_NO, false),
            )

            override suspend fun ask(): SystemNotices {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && state() == SystemNotices.NOT_ASKED) {
                    val answer = CompletableDeferred<Boolean>()
                    waiting[0]?.cancel()
                    waiting[0] = answer
                    launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    if (!answer.await()) kept.edit().putBoolean(SAID_NO, true).apply()
                }
                return state()
            }

            override fun openSettings() {
                val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                } else {
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                }
                runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { PlatformLogger.w("SystemNotices", "the system's settings did not open: ${it::class.simpleName}") }
            }
        }
    }
}

private const val PREFS = "ciris_system_notices"
private const val SAID_NO = "said_no"
