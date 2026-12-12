package ai.ciris.mobile.shared.platform

import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.UUID
import java.util.prefs.Preferences
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

/**
 * The desktop session store is one node per CIRIS home (CIRISClient#413). Found by a real-app dial: three
 * apps on one macOS account shared one `access_token` slot, so a test app with its own `CIRIS_HOME`
 * overwrote the real app's token and the real app had to sign in again.
 *
 * Each test has its own throwaway root node, standing where the user-wide node stands in the app.
 */
class SecureStorageScopeTest {
    private val root: Preferences = Preferences.userRoot().node("ai/ciris/test-secure-scope-${UUID.randomUUID()}")
    private val tmp = File(System.getProperty("java.io.tmpdir"), "ciris-scope-${UUID.randomUUID()}")
    private val defaultHome = File(tmp, "ciris")

    @AfterTest
    fun tearDown() {
        runCatching { root.removeNode(); root.flush() }
        tmp.deleteRecursively()
    }

    private fun storage(home: File) = SecureStorage(home, defaultHome) { root }

    /** What a build before this change wrote: the value on the user-wide node itself. */
    private fun plantLegacy(key: String, value: String) = runBlocking {
        // An encrypted value in the store's own format: written through a storage, then lifted to the old slot.
        val scratch = storage(File(tmp, "scratch-${UUID.randomUUID()}"))
        scratch.save(key, value)
        val node = root.node(DesktopSecureScope.nodeName(File(tmp, "unused")))
        node.removeNode()
        val written = root.childrenNames().map { root.node(it) }.first { it.get(key, null) != null }
        root.put(key, written.get(key, null))
        written.removeNode()
        root.flush()
    }

    @Test
    fun twoHomesOnOneAccountDoNotShareASignIn() = runBlocking {
        val real = storage(defaultHome)
        val test = storage(File(tmp, "qa-home-b"))
        real.saveAccessToken("token-of-the-real-app")
        assertNull(test.getAccessToken().getOrThrow(), "another home starts with no session")
        test.saveAccessToken("token-of-the-test-app")
        assertEquals("token-of-the-real-app", real.getAccessToken().getOrThrow(), "the test app did not overwrite it")
        assertEquals("token-of-the-test-app", test.getAccessToken().getOrThrow())
        test.deleteAccessToken()
        test.clear()
        assertEquals("token-of-the-real-app", real.getAccessToken().getOrThrow(), "signing out of one leaves the other signed in")
        assertNotEquals(DesktopSecureScope.nodeName(defaultHome), DesktopSecureScope.nodeName(File(tmp, "qa-home-b")))
        assertEquals(DesktopSecureScope.nodeName(defaultHome), DesktopSecureScope.nodeName(File(defaultHome, "../ciris")), "one home, one node, however its path is spelled")
    }

    @Test
    fun theDefaultHomeTakesOverTheOldSlotOnceSoNobodyIsSignedOut() = runBlocking {
        plantLegacy("access_token", "token-from-before")
        plantLegacy("own_fed_id_name", "kept too")
        val real = storage(defaultHome)
        assertEquals("token-from-before", real.getAccessToken().getOrThrow(), "the real user is still signed in after the move")
        assertEquals("kept too", real.get("own_fed_id_name").getOrThrow())
        assertNull(root.get("access_token", null), "the old slot no longer holds the token")
        // Read ONCE: what an older build writes there afterwards is never picked up.
        plantLegacy("access_token", "token-an-old-build-wrote-later")
        assertEquals("token-from-before", storage(defaultHome).getAccessToken().getOrThrow())
        real.deleteAccessToken()
        assertNull(storage(defaultHome).getAccessToken().getOrThrow(), "signed out stays signed out: the old slot is not read again")
    }

    @Test
    fun anotherHomeNeverTakesTheOldSlot() = runBlocking {
        plantLegacy("access_token", "token-of-the-real-user")
        val test = storage(File(tmp, "qa-home-c"))
        assertNull(test.getAccessToken().getOrThrow(), "a test app does not sign in as the real user")
        assertEquals("token-of-the-real-user", storage(defaultHome).getAccessToken().getOrThrow(), "and the real app still finds it")
    }
}
