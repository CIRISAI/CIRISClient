package ai.ciris.mobile.shared

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Which device the app starts with is said by the app itself, by the page a browser loaded or by whoever starts the program,
 * and by no link (CSD-084 section 2.0). The entry points can't be run here, so they are read.
 */
class EntryPointsTest {
    private fun source(path: String) = File("..", path).also { assertTrue(it.exists(), it.path) }.readText()
        .replace(Regex("""/\*[\s\S]*?\*/"""), "").lines().joinToString("\n") { it.substringBefore("// ") }

    /** The browser: the page's address goes to [ai.ciris.mobile.shared.platform.pageDevice] and to its neighbour, whether Home Assistant opened it. */
    @Test
    fun aPagesAddressIsReadInOnePlaceAndItsHashNowhere() {
        val main = source("shared/src/wasmJsMain/kotlin/Main.kt")
        assertEquals(listOf("pageDevice(window.location.protocol, window.location.host, window.location.search)"), Regex("""pageDevice\([^\n]*?search\)""").findAll(main).map { it.value }.toList())
        assertEquals(2, Regex("""location\.search""").findAll(main).count(), "pageDevice and openedByHomeAssistant")
        assertTrue("referrer" !in main, "where somebody came from signs nobody in")
        assertEquals(listOf("apiBaseUrl = firstDevice", "nodeBaseUrl = firstDevice"), Regex("""\w+BaseUrl = \w+""").findAll(main).map { it.value }.toList())
        val web = File("src/wasmJsMain").walk().filter { it.extension == "kt" }.map { it.path to it.readText() }.toList()
        assertTrue(web.isNotEmpty())
        for ((path, text) in web) assertTrue(listOf("location.hash", "window.name", "onmessage", "\"message\"").none { it in text && "port." !in text }, path)
        for ((path, text) in web) if (!path.endsWith("kotlin/Main.kt")) assertTrue("location.search" !in text, path)
    }

    /** Android: the address is a constant, and a link brings a sign-in's code or its error and nothing else. */
    @Test
    fun aLinkOrAnotherAppGivesAnAndroidPhoneNoAddress() {
        val main = source("androidApp/src/main/kotlin/ai/ciris/mobile/MainActivity.kt")
        assertEquals(listOf("\"http://127.0.0.1:4243\""), Regex("""BaseUrl = ([^,\n]+)""").findAll(main).map { it.groupValues[1].trim() }.distinct().toList())
        for (read in listOf("intent.data", "intent?.data", "getStringExtra", "getQueryParameter")) assertTrue(read !in main, "MainActivity reads $read")
        val link = source("androidApp/src/main/kotlin/ai/ciris/mobile/OAuthCallbackActivity.kt")
        assertEquals(setOf("code", "error"), Regex("""getQueryParameter\("(\w+)"\)""").findAll(link).map { it.groupValues[1] }.toSet())
        assertEquals(setOf("ciris"), Regex("""android:scheme="(\w+)"""").findAll(source("androidApp/src/main/AndroidManifest.xml")).map { it.groupValues[1] }.toSet())
    }

    /** A purchase and the device check go through a client of the phone's own: without the device a session is of, it would send none. */
    @Test
    fun thePhonesOwnClientKnowsWhoseItsSessionIs() {
        val given = File("../androidApp/src").walk().filter { it.extension == "kt" }.flatMap { Regex("""setAccessToken\([^)]*\)""").findAll(it.readText()).map { m -> m.value } }.toList()
        assertEquals(listOf("setAccessToken(token, from = it.baseUrl)"), given)
    }

    /** iPhone: the app takes no links at all. */
    @Test
    fun anIphoneTakesNoLinks() {
        val app = File("../iosApp").walk().filter { it.extension in setOf("swift", "plist") && "Frameworks" !in it.path && "Resources" !in it.path }.toList()
        assertTrue(app.any { it.name == "ContentView.swift" }, "the sources are there to read")
        for (f in app) for (way in listOf("onOpenURL", "CFBundleURLSchemes", "openURLContexts", "onContinueUserActivity")) assertTrue(way !in f.readText(), "${f.path} has $way")
    }
}
