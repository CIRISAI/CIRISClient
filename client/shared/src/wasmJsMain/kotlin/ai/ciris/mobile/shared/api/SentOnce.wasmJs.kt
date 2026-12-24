package ai.ciris.mobile.shared.api

import io.ktor.client.HttpClientConfig

/** Nothing to mark: the browser sends the request. Whether it repeats one by itself has not been tried. */
internal actual fun HttpClientConfig<*>.sendBodiesOnce() = Unit
