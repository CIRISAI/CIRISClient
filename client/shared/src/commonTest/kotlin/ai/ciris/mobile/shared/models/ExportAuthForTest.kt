package ai.ciris.mobile.shared.models

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The telemetry destination form sends only what the chosen sign-in type's own fields show. A credential
 * typed for Bearer stayed in memory when the type changed to None, and was sent unseen.
 */
class ExportAuthForTest {
    @Test
    fun noneSendsNoCredentialAndNoHeaderWhateverIsLeftInTheFields() {
        assertEquals(null to null, exportAuthFor(AuthType.NONE, "left-over-secret", "X-API-Key"))
    }

    @Test
    fun bearerAndBasicSendTheCredentialAndNeverAHiddenHeaderName() {
        assertEquals("tok" to null, exportAuthFor(AuthType.BEARER, "tok", "X-API-Key"))
        assertEquals("user:pass" to null, exportAuthFor(AuthType.BASIC, "user:pass", "X-API-Key"))
    }

    @Test
    fun headerSendsBoth() {
        assertEquals("k" to "X-API-Key", exportAuthFor(AuthType.HEADER, "k", "X-API-Key"))
    }

    /** The sheet that asks shows the name without the spaces around it, and the name went out with them. */
    @Test
    fun theHeadersNameIsSentAsItIsShown() {
        assertEquals("k" to "X-API-Key", exportAuthFor(AuthType.HEADER, "k", " X-API-Key "))
    }

    /** A line break came with a pasted token: the AI assistant could not send it, and said the whole token in its answer. */
    @Test
    fun aPastedTokenLosesWhatStandsAroundItAndAPasswordKeepsIt() {
        assertEquals("tok" to null, exportAuthFor(AuthType.BEARER, " tok\n", ""))
        assertEquals("k" to "X-API-Key", exportAuthFor(AuthType.HEADER, " k ", "X-API-Key"))
        assertEquals("user:pass " to null, exportAuthFor(AuthType.BASIC, "user:pass ", ""))
    }

    @Test
    fun aBlankIsNeverSent() {
        assertEquals(null to null, exportAuthFor(AuthType.HEADER, "  ", ""))
        assertEquals(null to null, exportAuthFor(AuthType.BEARER, "", "X"))
    }
}
