package ai.ciris.mobile.shared.api

import io.ktor.client.HttpClientConfig

/**
 * **A request with a body leaves once.** Where a connection breaks, Android's engine (OkHttp) sends the request again by
 * itself, over the device's second address or in place of a connection kept from an earlier call. The device may have done
 * what the first one asked, and the answer to the second was then drawn as what came of it: a skill that was removed was
 * said to be still there. Here such a request is marked as one that can be sent once, so the break is what the app sees, and
 * a page says that it isn't known what came of it. One that never left still goes to the next address, and a read, which has
 * no body, is asked again as before.
 */
internal expect fun HttpClientConfig<*>.sendBodiesOnce()
