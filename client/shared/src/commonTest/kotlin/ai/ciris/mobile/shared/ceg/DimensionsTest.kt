package ai.ciris.mobile.shared.ceg

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * THE GENERATED TABLE IS THE REGISTRY. The generator refuses most defects
 * before this runs; these pin what the UI leans on.
 */
class DimensionsTest {

    @Test
    fun oneRowPerFamilyAndNoDuplicates() {
        assertEquals(REGISTRY_FAMILY_COUNT, Dim.all.size)
        assertEquals(202, Dim.all.size, "rc25 @18e06e3a has 202 families (rc24 had 195; it adds the four study rows, ballot:moderator_decline, duty_seat:end and observation:result:{kind})")
        assertEquals(Dim.all.size, Dim.all.map { it.prefix }.toSet().size)
        assertEquals(Dim.all.size, Dim.all.map { it.slug }.toSet().size)
        assertEquals("2143184473b97c5f807422276788a54a78a41798e68b720decd4dea968e125da", REGISTRY_SHA256,
            "the rc25 grammar hash every CSD pins (CIRISConstitution#112)")
        assertEquals("1.0-rc25", REGISTRY_CC_VERSION)
    }

    @Test
    fun polarityIsAVisualRule() {
        for (d in Dim.all) {
            if (d.polarity.minusOnly) assertEquals(Renderer.VIOLATION_MARKER, d.renderer, d.prefix)
            if (d.renderer == Renderer.VIOLATION_MARKER) assertTrue(d.polarity.minusOnly, d.prefix)
            if (d.polarity == Polarity.POSITIVE_ONLY) assertTrue(d.renderer != Renderer.SIGNED_SCORE, d.prefix)
            if (d.polarity == Polarity.PLUS_ONE_ONLY) {
                assertTrue(d.renderer != Renderer.SIGNED_SCORE && d.renderer != Renderer.POSITIVE_ONLY_ACCRUAL, d.prefix)
            }
        }
        assertEquals(Polarity.PLUS_ONE_ONLY, Dim.accordLifecycleKind.polarity)
        assertEquals(Renderer.VIOLATION_MARKER, Dim.prohibitedCategory.renderer)
        assertEquals(Renderer.POSITIVE_ONLY_ACCRUAL, Dim.creditsDomainLanguageSubject.renderer)
        assertEquals(Renderer.STATE_PILL, Dim.objectionState.renderer)
        assertEquals(Renderer.CONSENT_LEAF, Dim.consentKind.renderer)
        assertEquals(Renderer.CONTENT_REFERENCE, Dim.fileVersion.renderer)
        assertEquals(Renderer.CONTENT_REFERENCE, Dim.custodyKind.renderer)
    }

    @Test
    fun theFamiliesTheUiTouchesAreGlossed() {
        for (d in listOf(Dim.consentKind, Dim.trustJobVersion, Dim.custodyKind, Dim.fileVersion, Dim.objectionState,
                         Dim.contentClassClass, Dim.prohibitedCategory, Dim.deliveryAckStreamId)) {
            assertNotNull(d.labelKey, d.prefix); assertNotNull(d.glossKey, d.prefix)
            assertTrue(d.labelKey!!.startsWith("ceg.${d.slug}."), d.prefix)
        }
        assertEquals(5, Envelope.all.size)
        for (m in Envelope.all) assertTrue(m.labelKey.startsWith("ceg.envelope."), m.id)
        assertEquals("consent:scope", Envelope.consentScope.wire)
    }

    @Test
    fun aWireDimensionResolvesToItsFamily() {
        // rc6 registers the consent leaves as rows of their own (CC 3.3.1); the
        // longer literal match wins. (forWire resolves for rendering; it is not
        // the validator — an unlisted leaf is refused by the reference matcher,
        // which check_csd_v3 does not port yet: CIRISClient#114.)
        assertSame(Dim.consentReplicationVersion, Dim.forWire("consent:replication:v1"))
        // CIRISServer#717: the device-name row. The old name resolves to nothing.
        assertSame(Dim.deviceLabel, Dim.forWire("device:label:v1"))
        assertNull(Dim.forWire("self:device_label:v1"), "self is a cohort scope and names no family (rc6)")
        // rc22 retires holds_bytes:sha256:{prefix}; the holding claim is custody:ack.
        assertNull(Dim.forWire("holds_bytes:sha256:ab12"))
        assertSame(Dim.custodyKind, Dim.forWire("custody:ack:v1"))
        // rc22 folds rows that differ only in their last segment into one row with a closed
        // list: the old wire still resolves, to the folded row, and a value off the list does not.
        assertSame(Dim.capacityFactor, Dim.forWire("capacity:integrity:v1"))
        assertSame(Dim.accordLifecycleKind, Dim.forWire("accord:lifecycle:active:v1"))
        assertSame(Dim.detectionDetector, Dim.forWire("detection:temporal_drift"))
        // A row it fits beats a row it is off the list of.
        assertSame(Dim.accordLifecycle, Dim.forWire("accord:lifecycle:v1"))
        // A key segment has a pattern: an identity reference in its place is no key.
        assertNull(Dim.forWire("licensure:urn:ietf:params:oauth:ckt:sha-256:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA:v1"))
        // rc22 closes objection:{state} to assent | raised.
        assertSame(Dim.objectionState, Dim.forWire("objection:raised:v1"))
        // Off the closed list is no row. Persist v61 writes objection:upheld, dismissed and
        // overruled: CC rules them unregistered, drawn as rows the registry does not admit.
        for (v in listOf("upheld", "dismissed", "overruled")) assertNull(Dim.forWire("objection:$v:v1"), v)
        assertNull(Dim.forWire("capacity:cheerfulness"))
        assertSame(Dim.image, Dim.forWire("image:leaf:v1"), "image:* is registered")
        assertNull(Dim.forWire("zz_unminted:jpeg"), "not a registry family — cannot be rendered")
        assertSame(Dim.consentKind, Dim.byPrefix("consent:{kind}"))
    }

    @Test
    fun bindFillsPlaceholders() {
        assertEquals("consent:replication", Dim.consentKind.bind(mapOf("kind" to "replication")))
        assertEquals("custody:ack", Dim.custodyKind.bind(mapOf("kind" to "ack")))
    }

    @Test
    fun formattersRefuseWhatPolarityForbids() {
        assertTrue(Renderer.VIOLATION_MARKER.format(0.5, null) is Formatted.Refused)
        assertTrue(Renderer.VIOLATION_MARKER.format(0.0, null) is Formatted.Refused)
        assertTrue(Renderer.VIOLATION_MARKER.format(-1.0, null) is Formatted.Text)
        assertTrue(Renderer.POSITIVE_ONLY_ACCRUAL.format(-3.0, null) is Formatted.Refused)
        assertEquals("42", (Renderer.POSITIVE_ONLY_ACCRUAL.format(42.0, null) as Formatted.Text).text)
        assertEquals("+0.8", (Renderer.SIGNED_SCORE.format(0.8, null) as Formatted.Text).text)
        assertTrue(Renderer.CONSENT_LEAF.format(null, null, null) is Formatted.Refused)
        assertEquals("abcd1234…wxyz", shortKey("abcd1234EFGHIJKLMNOPwxyz"))
        assertEquals("short", shortKey("short"))
    }

    @Test
    fun cohortScopeFoldsSevenToFive() {
        assertEquals(ai.ciris.mobile.shared.ui.nav.CohortScope.GLOBAL_COMMONS, cohortScopeOf("federation"))
        assertEquals(ai.ciris.mobile.shared.ui.nav.CohortScope.GLOBAL_COMMONS, cohortScopeOf("planet"))
        assertEquals(ai.ciris.mobile.shared.ui.nav.CohortScope.AGENT, cohortScopeOf("self"))
        assertNull(cohortScopeOf("everyone"), "not a wire value")
    }

    /**
     * Every one of CC rc5's seven `cohort_scope` tokens resolves. `biosphere`
     * returned null while `planet` (only its colloquial alias) resolved, so a
     * receipt scoped to the living community showed no circle at all.
     */
    @Test
    fun everyCanonicalCohortScopeTokenResolves() {
        val canonical = listOf("self", "family", "community", "affiliations", "species", "biosphere", "federation")
        for (token in canonical) {
            assertNotNull(cohortScopeOf(token), "cohort_scope '$token' is canonical and must resolve")
        }
        assertEquals(ai.ciris.mobile.shared.ui.nav.CohortScope.GLOBAL_COMMONS, cohortScopeOf("biosphere"))
        assertEquals(ai.ciris.mobile.shared.ui.nav.CohortScope.GLOBAL_COMMONS, cohortScopeOf(" Biosphere "))
    }
}
