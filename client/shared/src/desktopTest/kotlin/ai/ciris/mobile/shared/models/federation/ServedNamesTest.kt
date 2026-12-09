package ai.ciris.mobile.shared.models.federation

import ai.ciris.mobile.shared.models.chat.CegChatMessage
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Server 0.6.7's served names (CIRISServer#964), and 0.6.6's rows without them. */
class ServedNamesTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val urn = "urn:ietf:params:oauth:ckt:sha-256:AbCdEf0123456789AbCdEf"

    @Test
    fun aContactIsCalledByTheNameTheNodeServes() {
        val c = json.decodeFromString(Contact.serializer(), """{"key_id":"$urn","display_name":"Dana"}""").withServedName()
        assertEquals("Dana", c.aliasOverride)
        assertEquals("Dana", c.displayName())
    }

    @Test
    fun a066RowWithoutANameFallsBackToTheShortKeyNeverTheUrn() {
        val c = json.decodeFromString(Contact.serializer(), """{"key_id":"$urn","fed_id":"$urn"}""").withServedName()
        assertNull(c.aliasOverride)
        assertEquals("AbCdEf012345…", c.displayName())
    }

    @Test
    fun aRoomAndItsMembersCarryTheirNames() {
        val r = json.decodeFromString(
            CommunityRoom.serializer(),
            """{"community_id":"c1","name":"chat","display_name":"Dana","members":[{"key_id":"rk1","person":"$urn","display_name":"Dana"},{"key_id":"rk2"}]}""",
        ).withServedName()
        assertEquals("Dana", r.name)
        assertEquals(mapOf("rk1" to "Dana", urn to "Dana"), r.memberNames())
    }

    @Test
    fun aRoomWithoutAServedNameKeepsItsOwn() {
        val r = json.decodeFromString(CommunityRoom.serializer(), """{"community_id":"c1","name":"Garden"}""").withServedName()
        assertEquals("Garden", r.name)
    }

    @Test
    fun aMessageCarriesItsAuthorsName() {
        val m = json.decodeFromString(CegChatMessage.serializer(), """{"attestation_id":"a1","author_person":"$urn","author_name":"Dana"}""")
        assertEquals("Dana", m.authorName)
    }
}
