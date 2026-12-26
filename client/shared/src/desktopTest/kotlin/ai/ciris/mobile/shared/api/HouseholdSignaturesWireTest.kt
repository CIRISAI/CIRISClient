package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.models.federation.FamilyChangeCarry
import ai.ciris.mobile.shared.ui.screens.decodeCarry
import ai.ciris.mobile.shared.ui.screens.encodeCarry
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull

/**
 * What a member signs over the rows of a household change (CSD-100 §2.2; server 0.5.218, `src/roster_rows.rs`) goes on
 * to the next signer and to the assemble as the device gave it: the device counts a co-signed row from nothing else.
 */
class HouseholdSignaturesWireTest {

    private lateinit var server: HttpServer
    private val sent = CopyOnWriteArrayList<Pair<String, String>>()
    private var cosigned = ""

    @BeforeTest fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            sent += ex.requestURI.rawPath.substringAfterLast('/') to ex.requestBody.readBytes().decodeToString()
            val out = (if (ex.requestURI.rawPath.endsWith("/cosign")) cosigned else "{}").toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, out.size.toLong())
            ex.responseBody.use { it.write(out) }
        }
        server.start()
    }

    @AfterTest fun stop() = server.stop(0)

    private val envelope = buildJsonObject {
        put("family_key_id", JsonPrimitive("family:v1:9f2c"))
        put("action", JsonPrimitive("remove"))
    }

    private fun signatures(body: String): JsonArray = Json.parseToJsonElement(body).jsonObject.getValue("signatures").jsonArray
    private fun rows(body: String): List<JsonElement?> = signatures(body).map { it.jsonObject["row_signatures"] }

    /** Ada signs on her device and hands the text to Bo; Bo signs and makes the change. */
    private fun ceremony(): Pair<String, String> = runBlocking {
        val households = ClientHouseholds(CIRISApiClient(), "http://127.0.0.1:${server.address.port}")
        val first = households.cosign("family:v1:9f2c", envelope, emptyList())
        val carried = assertNotNull(decodeCarry(encodeCarry(FamilyChangeCarry(envelope, first.signatures))), "the text is a change")
        val second = households.cosign("family:v1:9f2c", envelope, carried.signatures)
        households.assemble("family:v1:9f2c", envelope, second.signatures)
        assertEquals(listOf("cosign", "cosign", "assemble"), sent.map { it.first })
        sent[1].second to sent[2].second
    }

    @Test
    fun what_a_member_signed_over_the_rows_reaches_the_next_signer_and_the_assemble() {
        val rowsAda = """[{"row":"b2:9c41","scrub_key_id":"ada","ed25519_signature_base64":"RA==","mldsa65_signature_base64":"Uw==","at":1766534400123456789}]"""
        cosigned = """{"signature":{"member_id":"ada","ed25519_signature_base64":"RQ==","mldsa65_signature_base64":"TQ==","row_signatures":$rowsAda},
            "signatures":[{"member_id":"ada","ed25519_signature_base64":"RQ==","mldsa65_signature_base64":"TQ==","row_signatures":$rowsAda},
                          {"member_id":"bo","ed25519_signature_base64":"Rg==","mldsa65_signature_base64":"Tg==","row_signatures":[]}],
            "required_signatures":2,"quorum_met":true}"""
        val (toBo, made) = ceremony()
        val theirs = listOf(Json.parseToJsonElement(rowsAda), JsonArray(emptyList()))
        assertEquals(theirs, rows(toBo), "the next signer's device gets them")
        assertEquals(theirs, rows(made), "and so does the one that makes the change")
        assertEquals(
            listOf("ada", "bo"), signatures(made).map { (it.jsonObject["member_id"] as JsonPrimitive).content },
            "with the signatures over the change itself",
        )
    }

    /** A device before 0.5.218 sends none and would not take the member: nothing is made up for it. */
    @Test
    fun a_signature_without_any_is_sent_without_the_member() {
        cosigned = """{"signatures":[{"member_id":"ada","ed25519_signature_base64":"RQ=="}],"required_signatures":2,"quorum_met":false}"""
        val (toBo, made) = ceremony()
        for (body in listOf(toBo, made)) assertFalse("row_signatures" in body, "not even as null: $body")
    }
}
