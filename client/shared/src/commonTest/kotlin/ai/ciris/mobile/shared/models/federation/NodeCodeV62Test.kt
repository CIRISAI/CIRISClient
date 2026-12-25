package ai.ciris.mobile.shared.models.federation

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

/** 0.6 `GET /v1/federation/node-code` (CIRISServer 844c0a74): share the V4 contact code, never the V1 claim handle. */
class NodeCodeV62Test {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun a_06_node_shares_its_contact_code() {
        val n = json.decodeFromString(NodeCodeShareResponse.serializer(), """
            {"code":"CIRIS-V1-AAAA","qr_payload":"CIRISV1AAAA","key_id":"urn:n","contact_code":"CIRIS-V4-BBBB","contact_qr_payload":"CIRISV4BBBB"}
        """.trimIndent())
        assertEquals("CIRIS-V4-BBBB", n.shareCode)
        assertEquals("CIRIS-V1-AAAA", n.code, "claiming still reads the V1 handle")
    }

    @Test
    fun with_no_contact_code_the_old_code_is_shared() {
        val n = json.decodeFromString(NodeCodeShareResponse.serializer(), """
            {"code":"CIRIS-V1-AAAA","qr_payload":"CIRISV1AAAA","key_id":"urn:n","contact_code":null,"contact_code_unavailable":"mesh not up"}
        """.trimIndent())
        assertEquals("CIRIS-V1-AAAA", n.shareCode)
        assertEquals("mesh not up", n.contactCodeUnavailable)
    }
}
