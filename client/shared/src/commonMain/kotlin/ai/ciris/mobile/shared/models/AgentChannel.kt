package ai.ciris.mobile.shared.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * One channel of `GET /v1/agent/channels`, member by member. A null was not sent: a channel nobody called active is not
 * drawn as active, and a count nobody sent is no 0 (CSD-025 missing-drawn-as-a-value).
 */
@Serializable
data class AgentChannel(
    @SerialName("channel_id") val channelId: String,
    @SerialName("channel_type") val channelType: String = "",
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("is_active") val isActive: Boolean? = null,
    @SerialName("message_count") val messageCount: Int? = null,
)

@Serializable
private data class ChannelsAnswer(val data: ChannelsList? = null)

@Serializable
private data class ChannelsList(val channels: List<AgentChannel>)

private val channelsJson = Json { ignoreUnknownKeys = true }

/** The channels of the answer. Throws on a body that is not one: that is a read that failed, not a list of none. */
fun parseAgentChannels(raw: String): List<AgentChannel> =
    channelsJson.decodeFromString<ChannelsAnswer>(raw).data?.channels ?: throw IllegalStateException("the channels answered without data")
