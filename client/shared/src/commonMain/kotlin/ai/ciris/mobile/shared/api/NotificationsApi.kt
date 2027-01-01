package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.models.notifications.NotificationSettings
import ai.ciris.mobile.shared.models.notifications.NotificationSettingsAnswer
import ai.ciris.mobile.shared.models.notifications.PushAddress
import ai.ciris.mobile.shared.models.notifications.PushStanding
import ai.ciris.mobile.shared.notifications.WakeSound

/**
 * What the notifications page asks a device (CSD-155). An interface of its own, like [ContactRequestsApi], so the view
 * model is driven by a fake in tests. Every call names the [nodeUrl] it goes to. Refusals throw [NodeRefusal].
 */
interface NotificationsApi {
    /** `GET {nodeUrl}/v1/self/notifications`. */
    suspend fun read(nodeUrl: String): NotificationSettingsAnswer

    /** `PUT {nodeUrl}/v1/self/notifications`: the whole document with the revision that was read. */
    suspend fun write(nodeUrl: String, settings: NotificationSettings): NotificationSettingsAnswer

    /** `GET {nodeUrl}/v1/self/notifications/push`: how it stands with waking this device. */
    suspend fun push(nodeUrl: String): PushStanding

    /** `PUT {nodeUrl}/v1/self/notifications/push`: the way this device's push service reaches it. */
    suspend fun handOver(nodeUrl: String, address: PushAddress): PushStanding

    /** `DELETE {nodeUrl}/v1/self/notifications/push`: forgotten, here and at the gateways. */
    suspend fun forget(nodeUrl: String): PushStanding
}

/** [NotificationsApi] over the real client, with the client's session. */
class ClientNotificationsApi(private val client: CIRISApiClient) : NotificationsApi {
    override suspend fun read(nodeUrl: String) = client.getNotificationSettings(nodeUrl).also { WakeSound.keep(it.settings) }
    override suspend fun write(nodeUrl: String, settings: NotificationSettings) = client.putNotificationSettings(settings, nodeUrl).also { WakeSound.keep(it.settings) }
    override suspend fun push(nodeUrl: String) = client.getPushStanding(nodeUrl)
    override suspend fun handOver(nodeUrl: String, address: PushAddress) = client.putPushAddress(address, nodeUrl)
    override suspend fun forget(nodeUrl: String) = client.deletePushAddress(nodeUrl)
}
