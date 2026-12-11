package ai.ciris.mobile.shared.platform.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * A code from a newer CIRIS against a code that did not come through whole
 * (CIRISClient#409). The codes are built the way CIRISVerify's
 * `edition2::fedcode` builds them: `CIRIS-V4-` and base32 of the payload with
 * its CRC-16-CCITT, version byte first, kind byte second.
 */
class ContactCodeFormatTest {
    private fun code(version: Int, kind: Int = 1, prefix: String = "CIRIS-V4-"): String {
        // A user code naming no node: version, kind, a 32-byte kid, a node count of 0.
        val payload = byteArrayOf(version.toByte(), kind.toByte()) + ByteArray(32) { (it * 7 + 3).toByte() } + byteArrayOf(0)
        val crc = ContactCodeFormat.crc16(payload)
        val body = ContactCodeFormat.base32Encode(payload + byteArrayOf((crc shr 8).toByte(), crc.toByte()))
        return prefix + body.chunked(4).joinToString("-")
    }

    @Test
    fun aWholeCodeInTodaysFormatIsCurrent() {
        assertEquals(ContactCodeFormat.Kind.CURRENT, ContactCodeFormat.classify(code(4)))
        // The QR form (ungrouped) and lower case read the same.
        assertEquals(ContactCodeFormat.Kind.CURRENT, ContactCodeFormat.classify(code(4).replace("-", "").lowercase()))
    }

    @Test
    fun aNewerVersionByteOrKindUnderTheV4PrefixIsNewer() {
        assertEquals(ContactCodeFormat.Kind.NEWER, ContactCodeFormat.classify(code(5)))
        assertEquals(ContactCodeFormat.Kind.NEWER, ContactCodeFormat.classify(code(4, kind = 6)))
    }

    @Test
    fun aNewerPrefixIsNewer() {
        assertEquals(ContactCodeFormat.Kind.NEWER, ContactCodeFormat.classify(code(5, prefix = "CIRIS-V5-")))
    }

    @Test
    fun aTruncatedOrChangedCodeIsDamagedNotNewer() {
        val whole = code(5)
        assertEquals(ContactCodeFormat.Kind.DAMAGED, ContactCodeFormat.classify(whole.dropLast(6)), "cut short")
        val flipped = whole.substring(0, 20) + (if (whole[20] == 'A') 'B' else 'A') + whole.substring(21)
        assertEquals(ContactCodeFormat.Kind.DAMAGED, ContactCodeFormat.classify(flipped), "one character changed")
        assertEquals(ContactCodeFormat.Kind.DAMAGED, ContactCodeFormat.classify("CIRIS-V4-AB!C"), "not base32")
    }

    @Test
    fun aFedIdOrTextIsNotACode() {
        assertEquals(ContactCodeFormat.Kind.NOT_A_CODE, ContactCodeFormat.classify("urn:ietf:params:oauth:ckt:sha-256:abc"))
    }

    @Test
    fun onlyTheNodesMalformedOrUnknownRefusalIsReadAsNewer() {
        assertTrue(ContactCodeFormat.refusalMeansNewer("contacts.malformed_code", "fedcode_version", code(5)))
        assertTrue(ContactCodeFormat.refusalMeansNewer("contacts.unknown_fed_id", "not a CIRIS-V4 code", code(5, prefix = "CIRIS-V5-")))
        // The node's own token, on a code whose CRC holds.
        assertTrue(ContactCodeFormat.refusalMeansNewer("contacts.malformed_code", "fedcode_kind", code(4)))
        // Truncated: the current line stays, whatever token the node gave.
        assertFalse(ContactCodeFormat.refusalMeansNewer("contacts.malformed_code", "fedcode_crc", code(5).dropLast(6)))
        assertFalse(ContactCodeFormat.refusalMeansNewer("contacts.malformed_code", "fedcode_version", code(5).dropLast(6)))
        // Another refusal is never re-read.
        assertFalse(ContactCodeFormat.refusalMeansNewer("contacts.self_contact", null, code(5)))
    }
}
