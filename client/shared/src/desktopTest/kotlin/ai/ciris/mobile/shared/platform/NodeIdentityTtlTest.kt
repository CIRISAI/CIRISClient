package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.platform.NodeIdentityTtl.Decision
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * CIRISClient#438: a debuggable Android host turns the harness's
 * `setprop debug.ciris.node_identity_ttl_s 2700` into CIRIS_NODE_IDENTITY_TTL_S
 * for the embedded node. What it hands over is a positive integer, never a string.
 */
class NodeIdentityTtlTest {
    @Test
    fun aHarnessDeclarationIsHandedOver() {
        assertEquals("2700", NodeIdentityTtl.fromDeclared("2700"))
        assertEquals("600", NodeIdentityTtl.fromDeclared(" 600\n"))
    }

    @Test
    fun noDeclarationMeansNothingIsSet() {
        assertNull(NodeIdentityTtl.fromDeclared(null))
        assertNull(NodeIdentityTtl.fromDeclared(""))
        assertNull(NodeIdentityTtl.fromDeclared("  "))
    }

    @Test
    fun anythingThatIsNotAPositiveIntegerIsRefused() {
        assertNull(NodeIdentityTtl.fromDeclared("0"))
        assertNull(NodeIdentityTtl.fromDeclared("-5"))
        assertNull(NodeIdentityTtl.fromDeclared("+5"))
        assertNull(NodeIdentityTtl.fromDeclared("12abc"))
        assertNull(NodeIdentityTtl.fromDeclared("2700.5"))
        assertNull(NodeIdentityTtl.fromDeclared("99999999999999999999999"))
        assertNull(NodeIdentityTtl.fromDeclared("4294967296"))
    }

    @Test
    fun aReleaseBuildIgnoresThePropertyEntirely() {
        val d = NodeIdentityTtl.decide("2700", debuggable = false, alreadySet = false)
        assertTrue(d is Decision.Ignored, "release build must ignore the property, got $d")
    }

    @Test
    fun aDebuggableBuildHandsItOver() {
        assertEquals(Decision.Set("2700"), NodeIdentityTtl.decide("2700\n", debuggable = true, alreadySet = false))
    }

    @Test
    fun anExistingEnvironmentWins() {
        assertTrue(NodeIdentityTtl.decide("2700", debuggable = true, alreadySet = true) is Decision.Ignored)
    }

    @Test
    fun aBadValueOnADebuggableBuildIsIgnored() {
        assertTrue(NodeIdentityTtl.decide("12abc", debuggable = true, alreadySet = false) is Decision.Ignored)
        assertTrue(NodeIdentityTtl.decide(null, debuggable = true, alreadySet = false) is Decision.Ignored)
    }
}
