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
    fun anUnknownIdIsAStatedFallbackNeverTheKey() {
        val other = "urn:ietf:params:oauth:ckt:sha-256:ZzZzZzZzZzZzQQQQQQQQ"
        assertEquals("someone you haven't named yet", friendlyName("root:$other"), "CIRISClient#406: never a key fragment")
        assertEquals("Eric", friendlyName("Eric"))
    }

    @Test
    fun aUrnIsNotAName() {
        val k = "urn:ietf:params:oauth:ckt:sha-256:NotANameKey0000000000"
        PersonNames.learnOwn(k, k)
        assertEquals("someone you haven't named yet", personName(k))
    }

    @Test
    fun aDeviceIsCalledByTheLabelItsOwnerGaveItNeverByItsKey() {
        val laptop = "urn:ietf:params:oauth:ckt:sha-256:I8EGTKixZOv9DeviceKey000"
        DeviceNames.learn(laptop, "  laptop ")
        assertEquals("laptop", DeviceNames.of(laptop))
        DeviceNames.learn("urn:x:other", "urn:x:other")
        assertEquals(null, DeviceNames.of("urn:x:other"), "a urn is not a label")
    }
}
