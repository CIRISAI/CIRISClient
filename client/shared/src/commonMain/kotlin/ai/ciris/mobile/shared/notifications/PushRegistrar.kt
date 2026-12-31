package ai.ciris.mobile.shared.notifications

import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.NotificationsApi
import ai.ciris.mobile.shared.models.notifications.NotificationSettings
import ai.ciris.mobile.shared.models.notifications.PushStanding
import ai.ciris.mobile.shared.models.notifications.PushState
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.PushSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * **Hands this device the way its push service reaches it, where the person asked to be woken** (CSD-155, step 2).
 * Written once for Apple's, Google's and the open standard's service ([PushSource]).
 *
 * The rule is the person's switch: with notifications on and "Also when CIRIS is closed" on, the service is asked for
 * an address and the device gets it, at every start and whenever the service gives a new one. With either off, the
 * service is not asked at all, and an address the device still holds is taken back, there and at the gateways.
 *
 * The address is a secret of this device. Nothing here logs it: only which service it is of.
 */
class PushRegistrar(
    private val api: NotificationsApi,
    private val nodeUrl: () -> String,
    private val source: PushSource,
) {
    /** [listener] runs whenever the service gives this app a new address in place of the one before. */
    fun onNewAddress(listener: () -> Unit) = source.onNew { listener() }

    /**
     * The page's rule (CSD-155, `wake_look`, `hand_over`, `take_back`): the device is asked how it stands, and its own
     * word decides. It says it has no address: the service is asked for one and it is handed over. It says waking is
     * not asked for and still holds an address: that is taken back. Anything else is left as it is.
     */
    suspend fun settle(): PushStanding {
        val url = nodeUrl()
        val now = api.push(url)
        return when {
            now.state == PushState.NO_TOKEN -> {
                val address = source.address()
                if (address == null) {
                    PlatformLogger.i(TAG, "[push] this device's push service gave no address")
                    now
                } else {
                    PlatformLogger.i(TAG, "[push] handing over an address of ${address.platform}")
                    orAsItStood(now, "hand-over") { api.handOver(url, address) }
                }
            }
            now.state == PushState.OFF && now.platform != null -> {
                PlatformLogger.i(TAG, "[push] not asked for: the address is taken back")
                // The device takes itself off the gateways as soon as the switch is off; this removes the address from
                // the device too, and the push service is told to drop it whether or not the device answered.
                orAsItStood(now, "take-back") { api.forget(url) }.also {
                    try { source.retire() } catch (e: CancellationException) { throw e } catch (e: Exception) {
                        PlatformLogger.w(TAG, "[push] the push service did not drop the address (${e::class.simpleName})")
                    }
                }
            }
            else -> now
        }
    }

    /**
     * The device's answer to a hand-over or a take-back; where it refuses or does not answer, what it said just before,
     * which still holds. Logged by its reason id only: a refusal's body may quote what was sent.
     */
    private suspend fun orAsItStood(now: PushStanding, what: String, call: suspend () -> PushStanding): PushStanding = try {
        call().also { PlatformLogger.i(TAG, "[push] $what: state=${it.state?.wire ?: "<unknown>"}") }
    } catch (e: CancellationException) { throw e } catch (e: NodeRefusal) {
        PlatformLogger.w(TAG, "[push] $what refused status=${e.statusCode} reason_id=${e.reasonId ?: "<none>"}")
        now
    } catch (e: Exception) {
        PlatformLogger.w(TAG, "[push] $what: no answer (${e::class.simpleName})")
        now
    }

    /** A start, or a new address from the service: the device's settings are read and followed. */
    suspend fun atStart(): PushStanding = follow(api.read(nodeUrl()).settings)

    /** What [settings] ask for is done, and how it then stands is returned. Refusals and silence throw, as the calls do. */
    suspend fun follow(settings: NotificationSettings): PushStanding {
        val url = nodeUrl()
        if (!(settings.on && settings.push)) {
            val now = api.push(url)
            if (now.platform == null) return now
            PlatformLogger.i(TAG, "[push] not asked for: the address is taken back")
            return api.forget(url)
        }
        val address = source.address()
        if (address == null) {
            PlatformLogger.i(TAG, "[push] this device's push service gave no address")
            return api.push(url)
        }
        PlatformLogger.i(TAG, "[push] handing over an address of ${address.platform}")
        return api.handOver(url, address).also { PlatformLogger.i(TAG, "[push] state=${it.state?.wire ?: "<unknown>"}") }
    }

    private companion object {
        const val TAG = "PushRegistrar"
    }
}

/**
 * **Keeps the device's address for waking it current while somebody is signed in** (CSD-155, step 2): at every start
 * of the app, and whenever the push service gives a new address. Nothing on a device nothing wakes ([registrar] is
 * null), where the device does not name `self:notifications` ([served]), or while nobody is signed in.
 */
@Composable
fun PushHost(registrar: PushRegistrar?, served: Boolean, signedIn: Boolean, nodeUrl: String) {
    if (registrar == null) return
    val scope = rememberCoroutineScope()
    LaunchedEffect(registrar, served, signedIn, nodeUrl) {
        if (!served || !signedIn) return@LaunchedEffect
        suspend fun settle() {
            try { registrar.atStart() } catch (e: CancellationException) { throw e } catch (e: Exception) {
                // The page says how it stands when it is opened; a start that could not ask says nothing.
                PlatformLogger.w("PushRegistrar", "[push] not settled: ${ai.ciris.mobile.shared.platform.errorForLog(e)}")
            }
        }
        registrar.onNewAddress { scope.launch { settle() } }
        settle()
    }
}
