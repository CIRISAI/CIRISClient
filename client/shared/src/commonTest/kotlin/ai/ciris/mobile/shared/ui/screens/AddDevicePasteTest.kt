package ai.ciris.mobile.shared.ui.screens

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * **Paste on the new device** (CSD-093, CIRISClient#375): what one press of Paste puts in the code field.
 * The code arrives the way the person sent it to themselves (a chat, a note, a mail), so it can be wrapped
 * or have words around it. The node reads the code alone and ignores whitespace and dashes inside it.
 */
class AddDevicePasteTest {

    private val code = "CIRIS-V4-AEAQ-CAIB-AEAQ-CAIB-AEAQ-CAIB-AEAQ-CAIB-QK7M"

    @Test
    fun anEmptyClipboardPastesNothing() {
        assertNull(pastedContactCode(null))
        assertNull(pastedContactCode(""))
        assertNull(pastedContactCode("  \n\t "))
    }

    @Test
    fun theCodeAloneIsPastedAsItIs() {
        assertEquals(code, pastedContactCode(code))
        assertEquals(code, pastedContactCode("\n  $code  \n"))
    }

    @Test
    fun wordsAroundTheCodeAreLeftOut() {
        assertEquals(code, pastedContactCode("My code: $code"))
        assertEquals(code, pastedContactCode("$code\n\nSent from my phone"))
        assertEquals(code, pastedContactCode("$code Sent from my phone"))
        assertEquals(code, pastedContactCode("\"$code\"."))
    }

    @Test
    fun aCodeWrappedAfterADashIsJoinedAgain() {
        val wrapped = "CIRIS-V4-AEAQ-CAIB-AEAQ-\nCAIB-AEAQ-CAIB-\r\n   AEAQ-CAIB-QK7M\nthanks"
        assertEquals(code, pastedContactCode(wrapped))
    }

    @Test
    fun theUngroupedQrFormAndLowerCaseAreKept() {
        // The node reads either form and either case (Verify's FedCodeE2::decode); the paste does not rewrite them.
        assertEquals("CIRISV4AEAQCAIBQK7M", pastedContactCode("see CIRISV4AEAQCAIBQK7M"))
        assertEquals("ciris-v4-aeaq-caib", pastedContactCode("ciris-v4-aeaq-caib"))
    }

    @Test
    fun textWithNoCodeIsKeptTrimmedForTheNodeToRefuseByName() {
        // An older code form or a mistyped one: the node says what is wrong (add_device.code_too_old, .malformed_code).
        assertEquals("CIRIS-V3-ABCD-EFGH", pastedContactCode("  CIRIS-V3-ABCD-EFGH \n"))
        assertEquals("hello", pastedContactCode("hello"))
    }
}
