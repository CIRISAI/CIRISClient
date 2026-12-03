package ai.ciris.mobile.shared.ceg

import kotlin.test.Test
import kotlin.test.assertEquals

/** 0.6 key ids all start `urn:ietf:params:oauth:ckt:sha-256:`; a short form must not be cut from that. */
class KeyLabelTest {
    private val v62 = "urn:ietf:params:oauth:ckt:sha-256:CDIze9TZQ7izpogcE_1ae4HPEP9yAzSus53UYkM0mh4"

    @Test
    fun a_06_key_is_named_by_what_follows_the_scheme() {
        assertEquals("CDIze9TZQ7iz…", keyLabel(v62))
        assertEquals("CDIze9TZ…0mh4", shortKey(v62))
    }

    @Test
    fun a_05_key_is_unchanged() {
        assertEquals("abcdef123456…", keyLabel("abcdef1234567890"))
        assertEquals("abcdef12…7890", shortKey("abcdef1234567890"))
        assertEquals("short", keyLabel("short"))
    }
}
