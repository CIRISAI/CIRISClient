package ai.ciris.mobile.shared.models.federation

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * `GET /v1/federation/node-code` sends two codes. The page draws the one its words are true of: this device is added to
 * one's own devices, and claimed, by the V1 code, and the V4 code is refused for both (CSD-032).
 */
class NodeCodeV62Test {
    private val json = Json { ignoreUnknownKeys = true }
    private fun sent(rest: String) = json.decodeFromString(NodeCodeShareResponse.serializer(), """{"code":"CIRIS-V1-AAAA","qr_payload":"CIRISV1AAAA","key_id":"urn:n",$rest}""")

    @Test
    fun theCodeDrawnIsTheOneAClaimTakesWhateverElseIsSent() {
        for (rest in listOf(
            """"contact_code":"CIRIS-V4-BBBB","contact_qr_payload":"CIRISV4BBBB"""",
            """"contact_code":null,"contact_code_unavailable":"mesh not up"""",
        )) {
            val n = sent(rest)
            assertEquals("CIRIS-V1-AAAA", n.claimCode, rest)
            assertEquals("CIRISV1AAAA", n.claimQrPayload, "the picture says the same code")
        }
    }

    @Test
    fun noCodeIsNoCode() {
        val n = json.decodeFromString(NodeCodeShareResponse.serializer(), """{"code":"","qr_payload":"","key_id":"urn:n","contact_code":"CIRIS-V4-BBBB"}""")
        assertNull(n.claimCode)
        assertNull(n.claimQrPayload)
    }
}
