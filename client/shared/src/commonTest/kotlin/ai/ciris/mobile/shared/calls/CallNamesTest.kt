package ai.ciris.mobile.shared.calls

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Live run on 0.6 (2026-12-06): B's tiles for A, a contact, read "Someone in this room"
 * because A's contact had no alias. A call names people as the chat names a sender.
 */
class CallNamesTest {
    private val roomKey = "urn:ietf:params:oauth:ckt:sha-256:KtJ44MR1fCNlWELm5rxEPRt34Pv-1MBhUZ0HWpaHwM8"
    private val fed = "urn:ietf:params:oauth:ckt:sha-256:iUo10y0FF82zNbyJW1hbCuHWy-zksYIU5p6KcdQcNtU"
    private val node = "urn:ietf:params:oauth:ckt:sha-256:CbYntUdU30m2_DPiMw-Vu3M7VIo5oNZMVnRSjwFDDbE"

    @Test fun aContactIsNamedByTheirNameThroughTheRoomKey() {
        assertEquals("Ada", callName(roomKey, mapOf(roomKey to fed)) { if (it == fed) "Ada" else null })
    }

    @Test fun withNoNameTheShortKeyOfTheFedIdNotTheScheme() {
        assertEquals("iUo10y0FF82z…", callName(roomKey, mapOf(roomKey to fed)) { null })
        assertEquals("KtJ44MR1fCNl…", callName(roomKey, emptyMap()) { null })
    }

    @Test fun onlyNoKeyAtAllIsSomeone() {
        assertNull(callName(null, emptyMap()) { "x" })
        assertNull(callName("", emptyMap()) { "x" })
    }

    @Test fun aPublishingNodeIsTracedToItsPerson() {
        val call = CallState.InCall(
            callId = "c", myStreamId = "s", epoch = 1, frameBudgetBytes = 1, serviceTier = null,
            attendees = emptyMap(), people = listOf(InCallPerson(roomKey, listOf(node), true)),
        )
        assertEquals(roomKey, call.personKeyOf(node))
        assertEquals(roomKey, call.personKeyOf(roomKey))
        assertNull(call.personKeyOf("someone-else"), "a key no one in the call holds names nobody")
    }
}
