package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.localization.LocalizationResourceLoader
import ai.ciris.mobile.shared.localization.createLocalizationResourceLoader
import ai.ciris.mobile.shared.models.notifications.PushAddress
import ai.ciris.mobile.shared.notifications.SystemIncomingNotice
import ai.ciris.mobile.shared.notifications.WakeNotice
import ai.ciris.mobile.shared.notifications.WakeSound
import ai.ciris.mobile.shared.notifications.platformOnceSound
import ai.ciris.mobile.shared.sounds.Sounds
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Google's service, where this build is set up for it (CSD-155, step 2). A build without the publisher's Firebase
 * settings, and a host app that does not carry Google's library, have no push source: the page then says that a closed
 * phone is not told, and Google is asked nothing.
 */
actual fun platformPushSource(): PushSource? = AndroidPush.source()

internal object AndroidPush {
    private const val TAG = "AndroidPush"

    @Volatile private var listener: ((PushAddress) -> Unit)? = null

    fun source(): PushSource? {
        val context = ScheduledTaskNotifications.appContext() ?: return null
        return try {
            if (FirebaseApp.getApps(context).isEmpty()) null else Source
        } catch (e: LinkageError) {
            // The host app was built without Google's library.
            null
        }
    }

    /** Google gave this app a new token in place of the one before. The token itself is logged nowhere. */
    fun newToken(token: String) {
        if (token.isBlank()) return
        PlatformLogger.i(TAG, "[push] Google gave a new address")
        listener?.invoke(PushAddress("fcm", token))
    }

    private object Source : PushSource {
        // Asked only here, after the person turned the switch on: the manifest turns Google's own start-up asking off.
        override suspend fun address(): PushAddress? = suspendCancellableCoroutine { c ->
            try {
                FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                    val token = if (task.isSuccessful) task.result?.takeIf { it.isNotBlank() } else null
                    if (token == null) PlatformLogger.w(TAG, "[push] Google gave no address (${task.exception?.let { it::class.simpleName } ?: "empty"})")
                    if (c.isActive) c.resume(token?.let { PushAddress("fcm", it) })
                }
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[push] Google's service could not be asked (${e::class.simpleName})")
                if (c.isActive) c.resume(null)
            }
        }

        override fun onNew(listener: (PushAddress) -> Unit) { AndroidPush.listener = listener }

        override suspend fun retire() = suspendCancellableCoroutine<Unit> { c ->
            FirebaseMessaging.getInstance().deleteToken().addOnCompleteListener { if (c.isActive) c.resume(Unit) }
        }
    }
}

/**
 * What Google delivers to this app. A wake of CIRIS's shows the app's own one notice, "Something new in CIRIS", which
 * names nobody and says nothing of what came in; anything else sent to the app's address shows nothing. The sealed
 * body is not opened in this step.
 */
class CirisPushService : FirebaseMessagingService() {
    override fun onNewToken(token: String) = AndroidPush.newToken(token)

    override fun onMessageReceived(message: RemoteMessage) {
        val inFront = AppVisibility.isOnScreen()
        if (!WakeNotice.shows(message.data, inFront)) {
            PlatformLogger.i(TAG, "[push] a message that shows nothing (wake=${WakeNotice.isWake(message.data)}, in front=$inFront)")
            return
        }
        // Woken with no screen of the app alive: the words are loaded here, in the person's language, and before the
        // channels are made, which take their names from them.
        val text = somethingNew()
        if (ScheduledTaskNotifications.appContext() == null) ScheduledTaskNotifications.initialize(applicationContext)
        PlatformLogger.i(TAG, "[push] woken: the notice is shown")
        SystemIncomingNotice { "CIRIS" to text }.show(ai.ciris.mobile.shared.notifications.IncomingNotice.Where.CHATS)
        sound()
    }

    /** The notice itself is silent. Google lets a woken app run until this returns, so the sound is waited for. */
    private fun sound() {
        val nowMs = System.currentTimeMillis()
        val name = runCatching { runBlocking { WakeSound.now(nowMs, java.util.TimeZone.getDefault().getOffset(nowMs) / 60_000) } }.getOrNull()
        val sound = name?.let { Sounds.message(it) }
        PlatformLogger.i(TAG, "[push] sound ${sound?.name ?: "none"}")
        if (sound == null || !ScheduledTaskNotifications.hasNotificationPermission()) return
        platformOnceSound().play(sound)
        Thread.sleep(sound.lengthMs + 500L)
    }

    private fun somethingNew(): String {
        val key = "mobile.notifications_something_new"
        if (LocalizationHelper.getManager() == null) {
            // The main screen does this for the rest of the app, and a wake opens no screen.
            LocalizationResourceLoader.init(applicationContext)
            runCatching {
                runBlocking {
                    val manager = LocalizationManager(CoroutineScope(SupervisorJob() + Dispatchers.Default), createSecureStorage(), createLocalizationResourceLoader())
                    manager.initialize()
                    LocalizationHelper.setManager(manager)
                }
            }.onFailure { PlatformLogger.w(TAG, "[push] the words could not be loaded (${it::class.simpleName})") }
        }
        return LocalizationHelper.getString(key).takeIf { it != key && it.isNotBlank() } ?: "Something new in CIRIS"
    }

    private companion object {
        const val TAG = "CirisPushService"
    }
}
