package ai.ciris.mobile.shared.models

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** CSD-054 §7: what a partnership covers, in the body CIRISAgent's `routes/partnership.py` builds. */
class PartnershipOptionsTest {
    @Test
    fun theOptionsDecodeTheAssistantsShape() {
        val options = agentReadOf(
            200,
            """{"success":true,"data":{"required_categories":["interaction","preference","improvement"],
              "optional_categories":["research","sharing"],"approval_process":"…","benefits":[],"responsibilities":[],
              "revocation":"Either party can revoke partnership at any time. Data handling follows consent decay protocols."}}""",
            PartnershipOptionsDto.serializer(),
        )
        assertIs<AgentRead.Ok<PartnershipOptionsDto>>(options)
        assertEquals(listOf("interaction", "preference", "improvement"), options.value.requiredCategories)
        assertEquals(listOf("research", "sharing"), options.value.optionalCategories)
    }
}
