package ai.ciris.mobile.shared.ceg

import ai.ciris.mobile.shared.api.CIRISApiClient

/**
 * The owner's own name, from the node that now keeps it (server 0.6.7,
 * CIRISServer#964: `GET` / `PUT /v1/self/name`).
 *
 * Read once after sign-in. A key made before 0.6.7 has no name on the node, so
 * the one this device held from setup is stated once. A 0.6.6 node has no such
 * route: nothing happens and the device's own copy stays in use. Quiet on every
 * failure; the next sign-in asks again.
 */
object OwnNameSync {
    suspend fun run(api: CIRISApiClient) {
        try {
            val (of, name) = api.getSelfName()
            if (of.isNullOrBlank()) return
            if (!name.isNullOrBlank()) PersonNames.learnOwn(of, name)
            else PersonNames.ownOf(of)?.let { api.putSelfName(it) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }
}
