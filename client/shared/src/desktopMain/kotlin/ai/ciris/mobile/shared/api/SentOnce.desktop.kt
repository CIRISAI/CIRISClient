package ai.ciris.mobile.shared.api

import io.ktor.client.HttpClientConfig

/** Nothing to mark: the desktop's engine (CIO) repeats no request. */
internal actual fun HttpClientConfig<*>.sendBodiesOnce() = Unit
