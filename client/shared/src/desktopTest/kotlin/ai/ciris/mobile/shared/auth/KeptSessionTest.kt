package ai.ciris.mobile.shared.auth

import ai.ciris.mobile.shared.platform.SecureStorage
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.util.prefs.Preferences
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A session kept over a restart is kept with the device that issued it; one nobody noted that for is not used (CSD-084). */
class KeptSessionTest {
    private val home = Files.createTempDirectory("kept-session").toFile()
    private val kept = Preferences.userRoot().node("ai.ciris.test.kept.session")
    private val store = SecureStorage(home, home) { kept }

    @AfterTest
    fun gone() { kept.removeNode(); home.deleteRecursively() }

    @Test
    fun a_session_is_kept_with_its_device() = runBlocking<Unit> {
        val device = deviceAt("https://second.example")
        store.keepSession("s-1", device).getOrThrow()
        assertEquals("s-1 $device", store.keptSession()?.let { "${it.token} ${it.from}" })
        assertFalse(store.keepsUnknownSession())
        clearSession(store.asSessionStore())
        assertNull(store.keptSession()); assertFalse(store.keepsUnknownSession(), "signed out: there is nothing to say")
    }

    @Test
    fun one_nobody_noted_a_device_for_is_not_used() = runBlocking<Unit> {
        store.saveAccessToken("from-an-earlier-version").getOrThrow()
        assertNull(store.keptSession()); assertTrue(store.keepsUnknownSession())
        // Nor is the note of one session taken for another that was written over it.
        store.keepSession("s-1", "loopback").getOrThrow(); store.saveAccessToken("s-2").getOrThrow()
        assertNull(store.keptSession()); assertTrue(store.keepsUnknownSession())
    }
}
