package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.OwnedNodeClaim
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.assertNotNull
import com.sun.net.httpserver.HttpServer
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * **No claim PIN on a node that already has an owner is not "go read a
 * console"** (CIRISClient#184 item 3).
 *
 * The node consumes its claim_pin file on the first claim, and an upgraded
 * node never armed one, so an absent file on an OWNED node is the expected
 * shape, not a fault. The view model asks the node which ownership state it is
 * in — the same two loopback reads ciris-server 0.5.231 serves for exactly
 * this (`GET /v1/setup/owned-nodes` → `owner`, `src/auth/bootstrap.rs:1619`;
 * `GET /v1/setup/status` → `setup_required`, `src/auth/bootstrap.rs:1653`) —
 * and names the outcome:
 *
 * - owner-binding present → `claim.node_already_claimed`, sign in as the owner;
 * - ROOT present, no binding → `claim.node_owner_upgrade`, sign in as the
 *   owner, then the Add Federation ID catch-up mints (`POST /v1/self/identity`)
 *   and re-roots (`POST /v1/self/upgrade-owner`);
 * - neither → the existing `claim.pin_file_absent`;
 * - `owned-nodes` answers a bare 404 → `claim.node_too_old`.
 *
 * The same reads name a MINT that the node refused: once a ROOT exists,
 * `POST /v1/self/identity` is owner-gated (`src/identity.rs:1815`), so the
 * wizard's setup session is turned away before any PIN is read, and "could
 * not create your federation identity" was the wrong name for an owned node.
 *
 * Each runs against a real socket.
 */
class OwnedNodeClaimTest {

    private var savedNodeUrl = CIRISApiClient.LOCAL_NODE_URL

    // A view model launches on viewModelScope from init and from its acts.
    // Left running past resetMain(), a call that comes back resumes with no
    // test Main and throws outside any test; kotlinx-coroutines-test then pins
    // it on the NEXT runTest (PR #203: PortalConnectTest failed with
    // UncaughtExceptionsBeforeTest). Every view model made here is stopped, and waited for, first (stopViewModels).
    private val viewModels = mutableListOf<ViewModel>()

    @BeforeTest fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        savedNodeUrl = CIRISApiClient.LOCAL_NODE_URL
    }

    @AfterTest fun tearDown() {
        CIRISApiClient.setLocalNodeUrl(savedNodeUrl)
        stopViewModels(viewModels)
        viewModels.clear()
        Dispatchers.resetMain()
    }

    /**
     * The ids are looked up through [OwnedNodeClaim.messageKey], not a literal
     * `localizedString("…")`, so check_localization_sync cannot see them. This
     * does: every outcome's key resolves in en.json, and none says "console".
     */
    @Test
    fun everyOutcomeHasEnglishThatSendsNobodyToAConsole() {
        val en = kotlinx.serialization.json.Json.parseToJsonElement(
            java.io.File("src/desktopMain/resources/localization/en.json").readText(),
        ).jsonObject
        val ids = listOf(OwnedNodeClaim.ALREADY_CLAIMED, OwnedNodeClaim.OWNER_UPGRADE, OwnedNodeClaim.NODE_TOO_OLD)
        val keys = ids.map { assertNotNull(OwnedNodeClaim.messageKey(it), "no message key for $it") } +
            listOf("mobile.setup_claim_owned_title", "mobile.setup_owner_sign_in")
        for (key in keys) {
            val text = key.split('.').fold<String, kotlinx.serialization.json.JsonElement?>(en) { o, part ->
                (o as? kotlinx.serialization.json.JsonObject)?.get(part)
            }?.jsonPrimitive?.content
            assertNotNull(text, "$key does not resolve in en.json")
            assertFalse(text.contains("console", ignoreCase = true), "$key sends someone to a console: $text")
        }
    }

}
