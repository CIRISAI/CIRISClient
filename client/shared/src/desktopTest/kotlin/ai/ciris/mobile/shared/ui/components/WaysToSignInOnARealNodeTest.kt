package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.auth.ClientWays
import ai.ciris.mobile.shared.auth.KeptRemember
import ai.ciris.mobile.shared.auth.RememberRoutes
import ai.ciris.mobile.shared.auth.RememberStore
import ai.ciris.mobile.shared.auth.StaySignedIn
import ai.ciris.mobile.shared.auth.WaysAnswer
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.PageThread
import ai.ciris.mobile.shared.viewmodels.FakeSeen
import ai.ciris.mobile.shared.viewmodels.WaysToSignInViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * The card of the ways to sign in (CSD-154), with the app's own view model, client and "stay signed in", against a real server:
 * `testing/realnode/sign_in_ways.py` stands it up and names its round file in `CIRIS_WAYS_ROUND`. Without one nothing runs, and it says so.
 */
class WaysToSignInOnARealNodeTest {
    private val drawn get() = FirstRunKit.registered
    private val made = mutableListOf<ViewModel>()
    private var kept: KeptRemember? = null

    @Test
    fun theOwnersWaysThroughTheAppsOwnCard() {
        val file = System.getenv("CIRIS_WAYS_ROUND")?.takeIf { it.isNotBlank() }?.let(::File)
            ?: return println("[ways round] skipped: CIRIS_WAYS_ROUND names no round of a real node")
        val round = Json.parseToJsonElement(file.readText()).jsonObject.mapValues { it.value.jsonPrimitive.content }
        val before = CIRISApiClient.LOCAL_NODE_URL
        val words = LocalizationHelper.getManager()
        var came = "failed"
        Dispatchers.setMain(PageThread)
        LocalizationHelper.setManager(FirstRunKit.english)
        FirstRunKit.arm()
        try {
            CIRISApiClient.setLocalNodeUrl(round.getValue("url"))
            play(round.getValue("url"), round.getValue("token"), round.getValue("other"), round.getValue("list").toBoolean(), file)
            came = "passed"
        } finally {
            File("${file.path}.done").writeText(came)
            FirstRunKit.disarm()
            stopViewModels(made)
            words?.let { LocalizationHelper.setManager(it) }
            CIRISApiClient.setLocalNodeUrl(before)
            Dispatchers.resetMain()
        }
    }

    /** The status of a request with [bearer], and its body. Nothing of a session is printed. */
    private fun ask(url: String, method: String, path: String, bearer: String?, body: String? = null): Pair<Int, String> {
        val c = URI("$url$path").toURL().openConnection() as HttpURLConnection
        c.requestMethod = method
        bearer?.let { c.setRequestProperty("Authorization", "Bearer $it") }
        body?.let { c.doOutput = true; c.setRequestProperty("Content-Type", "application/json"); c.outputStream.use { o -> o.write(it.encodeToByteArray()) } }
        val s = c.responseCode
        return s to ((if (s < 400) c.inputStream else c.errorStream)?.use { it.readBytes().decodeToString() } ?: "")
    }

    private fun play(url: String, token: String, other: String, list: Boolean, round: File) {
        val client = CIRISApiClient(url).also { it.setAccessToken(token, url) }
        val caps = runBlocking { client.getNodeCapabilities(url) }
        val stays = StaySignedIn(
            routes = object : RememberRoutes {
                override suspend fun remember(bearer: String, at: String) = client.issueRememberToken(bearer, at)
                override suspend fun session(rememberToken: String, at: String) = client.sessionFromRememberToken(rememberToken, at)
                override suspend fun forget(rememberToken: String, bearer: String?, at: String) = client.forgetRememberToken(rememberToken, bearer, at)
            },
            store = object : RememberStore {
                override suspend fun read() = kept
                override suspend fun write(kept: KeptRemember) { this@WaysToSignInOnARealNodeTest.kept = kept }
                override suspend fun clear() { kept = null }
            },
            allowed = { true }, at = { client.baseUrl }, own = { url },
        )
        runBlocking { stays.afterSession(token) }
        val asked = kept?.token
        assertTrue(asked != null, "the device gives a token to stay signed in")
        val api = ClientWays(client, { setOf("google", "apple") }, { caps.hasFeature(it) }, { change ->
            stays.through({ client.sessionToSend() }, { client.setAccessToken(it, url) }, change)
        })
        fun lives(session: String?) = ask(url, "GET", "/v1/auth/me", session).first == 200
        fun mine() = client.sessionToSend()
        /** The kept sign-in is good after a change, and not the one from before it. */
        fun staysSignedIn(what: String, was: String?) {
            assertTrue(lives(mine()), "$what: this session goes on")
            val now = kept?.token
            assertTrue(now != null && now != was, "$what: a new token to stay signed in")
            assertEquals(200, ask(url, "POST", "/v1/auth/remember/session", null, """{"remember_token":"$now"}""").first, "$what: and it signs in")
        }
        fun login(password: String): String {
            val (s, b) = ask(url, "POST", "/v1/auth/login", null, """{"username":"$NAME","password":"$password"}""")
            assertEquals(200, s, "signing in with the password")
            return Json.parseToJsonElement(b).jsonObject.getValue("access_token").jsonPrimitive.content
        }

        val vm = WaysToSignInViewModel(api, FakeSeen(null), intervalMs = 200).also { made += it }
        FirstRunKit.Scene(420, 1100, 1f) {
            FirstRunKit.Themed { Box(Modifier.padding(16.dp)) { WaysToSignInCard(vm, openBrowser = { true }) }; WaysToSignInHost(vm) }
        }.use { page ->
            fun picture(name: String) = FirstRunKit.writePng(page.frames(8), File("${round.path}-$name.png"))
            fun said() = drawn["txt_signin_ways_said"]?.text
            with(page) {
                PageThread.run { vm.open() }
                if (!list) {
                    until("a device that lists none has the last one alone") { "btn_signin_ways_out_all" in drawn }
                    assertTrue(drawn.keys.none { it.startsWith("row_signin_way") }, "${drawn.keys.sorted()}")
                    picture("no-list")
                    println("[ways round] this server lists none; only everybody's end is played")
                } else {
                    // ── What is there: two, one without an account, and no password ──
                    until("both rows") { drawn.keys.count { it.startsWith("row_signin_way.") } == 2 }
                    val ways = runBlocking { client.signInWays() }
                    val google = ways.links.first { it.provider == "google" }
                    val apple = ways.links.first { it.provider == "apple" }
                    assertFalse(ways.password)
                    assertEquals(null, apple.account)
                    assertFalse(google.account.orEmpty().contains("someone@"), "the account is masked by the device")
                    picture("list")

                    // ── Remove ends the other session and its own row, and this one stays ──
                    assertTrue(lives(other))
                    var was = kept?.token
                    press("btn_signin_way_remove.${apple.id}"); press("btn_signin_ways_ask_yes")
                    until("Apple's row is gone") { "row_signin_way.${apple.id}" !in drawn && !vm.working.value }
                    println("[ways round] after Remove: ${said()}")
                    assertFalse(lives(other), "the other sign-in ended")
                    staysSignedIn("Remove", was)

                    // ── The last way: no press here, and the device refuses it too ──
                    until("the last way says so") { "txt_signin_ways_last" in drawn }
                    assertFalse(TestAutomation.triggerClick("btn_signin_way_remove.${google.id}"))
                    assertEquals("auth.oauth.link_last_way_in", assertIs<WaysAnswer.Refused>(runBlocking { api.remove(google.id) }).reasonId)
                    assertEquals("auth.oauth.link_unknown", assertIs<WaysAnswer.Refused>(runBlocking { api.remove(apple.id) }).reasonId)

                    // ── A first password, then another one ──
                    press("btn_signin_ways_password")
                    until("the two fields") { "input_signin_ways_username" in drawn }
                    TestAutomation.requestTextInput("input_signin_ways_username", NAME, true); frames(8)
                    TestAutomation.requestTextInput("input_signin_ways_password", FIRST, true); frames(8)
                    was = kept?.token
                    press("btn_signin_ways_ask_yes")
                    until("it is set") { !vm.working.value && runBlocking { client.signInWays() }.password }
                    println("[ways round] after the password: ${said()}")
                    staysSignedIn("the password", was)
                    val browser = login(FIRST)
                    assertTrue(lives(browser))

                    // ── The other sign-ins end, this one stays ──
                    was = kept?.token
                    press("btn_signin_ways_out_else")
                    until("it says so") { said() == "Your other sign-ins to this device have ended." }
                    assertFalse(lives(browser), "the other sign-in ended")
                    staysSignedIn("Sign out everywhere else", was)
                    picture("ended")

                    until("Google can be removed now") { TestAutomation.triggerClick("btn_signin_way_remove.${google.id}") }
                    press("btn_signin_ways_ask_yes")
                    until("only the password is left") { drawn.keys.none { it.startsWith("row_signin_way.") } && "row_signin_ways_password" in drawn }
                }

                // ── Everybody ──
                val beside = if (list) login(FIRST) else other
                assertTrue(lives(beside))
                val was = kept?.token
                press("btn_signin_ways_out_all"); press("btn_signin_ways_ask_yes")
                until("it says so") { said() != null && !vm.working.value }
                println("[ways round] after everybody's end: ${said()}")
                assertFalse(lives(beside), "the other sign-in ended")
                staysSignedIn("Sign out everybody else", was)
                assertNotEquals(asked, kept?.token)
                picture("everybody")
            }
        }
    }

    private fun FirstRunKit.Scene.until(what: String, holds: () -> Boolean) {
        val end = System.nanoTime() + 60_000_000_000L
        while (!holds()) {
            assertTrue(System.nanoTime() < end, "$what; drawn: ${drawn.mapValues { it.value.text }}")
            frames(1); Thread.sleep(20)
        }
    }

    private fun FirstRunKit.Scene.press(tag: String) { until("$tag takes no press") { TestAutomation.triggerClick(tag) }; frames(10) }

    private companion object {
        const val NAME = "someone"
        const val FIRST = "made-up-for-this-round-1"
    }
}
