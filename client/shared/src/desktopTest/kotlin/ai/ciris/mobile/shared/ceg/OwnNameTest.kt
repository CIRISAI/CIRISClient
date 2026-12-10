package ai.ciris.mobile.shared.ceg

import kotlin.test.Test
import kotlin.test.assertEquals

/** A person's own federation ID is shown by the name they gave it, never as a URN. */
class OwnNameTest {
    private val urn = "urn:ietf:params:oauth:ckt:sha-256:OwnNameTestKeyAbCdEf0123456789"

    @Test
    fun theNameTypedAtSetupIsShownAndSurvivesAContactsReload() {
        PersonNames.learnOwnStored(PersonNames.ownStored(urn, " eric "))
        PersonNames.learn(emptyMap())
        assertEquals("eric", personName(urn))
        assertEquals("eric", friendlyName("root:$urn"))
    }

    @Test
    fun anUnknownIdIsItsShortHeadNeverTheUrn() {
        val other = "urn:ietf:params:oauth:ckt:sha-256:ZzZzZzZzZzZzQQQQQQQQ"
        assertEquals("ZzZzZzZzZzZz…", friendlyName("root:$other"))
        assertEquals("Eric", friendlyName("Eric"))
    }

    @Test
    fun aUrnIsNotAName() {
        val k = "urn:ietf:params:oauth:ckt:sha-256:NotANameKey0000000000"
        PersonNames.learnOwn(k, k)
        assertEquals("NotANameKey0…", personName(k))
    }
}
