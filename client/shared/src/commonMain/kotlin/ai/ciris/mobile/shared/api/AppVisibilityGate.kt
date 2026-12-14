package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.platform.AppVisibility
import io.ktor.client.plugins.api.createClientPlugin

/**
 * **Nothing is sent while the app sleeps** ([AppVisibility]): before every
 * request, wait at the one gate. Installed on every HttpClient
 * [CIRISApiClient] builds (its generated APIs, `agentHttpClient`, and so
 * `federationHttpClient`), on [ReasoningStreamClient] and on
 * [FederationEventStream].
 *
 * The wait is on the REQUEST pipeline, ahead of the send pipeline where
 * `HttpTimeout` starts its clock and [AgentRateLimit] counts: a request held
 * here has not started, so it cannot time out, retry or spend the agent's
 * budget, whichever order a client installed its plugins in.
 */
val AppVisibilityGate = createClientPlugin("AppVisibilityGate") {
    onRequest { _, _ -> AppVisibility.awaitMaySend() }
}
