package ai.ciris.mobile.shared.viewmodels

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The assistant's free tools as it lists them, and which of them its setup is sent (CSD-083 §2.7). */
class FreeToolsTest {
    private val stated = """{"data": {"free_tools": [
      {"id": "weather",    "default_on": true, "asks": ["MET Norway", "WMO"],                "sends": "place_rough"},
      {"id": "navigation", "default_on": true, "asks": ["Photon", "FOSSGIS", "Transitous"], "sends": "place_exact"},
      {"id": "web_search", "default_on": true, "asks": ["Mwmbl", "Wikipedia"],              "sends": "question"}
    ]}}"""

    private fun one(entry: String) = freeToolsAnswered(200, """{"data":{"free_tools":[$entry]}}""")

    private fun sent(list: FreeToolList?, answers: Map<String, Boolean> = emptyMap(), chips: Set<String> = setOf("api"), wants: Boolean? = true, mode: LlmMode? = LlmMode.HOSTED) =
        completeSetupRequest(
            SetupBuild(hasAgent = true, signInAlwaysRequired = false, nativeProviderSignIn = false),
            SetupChanges(agent = AgentAnswers(wantsAssistant = wants, llm = LlmAnswers(mode = mode), enabledAdapterIds = chips, freeTools = list, toolAnswers = answers)),
            "pw",
        )

    @Test
    fun theStatedBodyIsReadAsGiven() {
        val l = freeToolsAnswered(200, stated)
        assertTrue(l.readable)
        assertEquals(
            listOf(
                FreeTool("weather", true, listOf("MET Norway", "WMO"), ToolSends.PLACE_ROUGH),
                FreeTool("navigation", true, listOf("Photon", "FOSSGIS", "Transitous"), ToolSends.PLACE_EXACT),
                FreeTool("web_search", true, listOf("Mwmbl", "Wikipedia"), ToolSends.QUESTION),
            ),
            l.tools,
        )
        assertEquals(listOf("api", "weather", "navigation", "web_search"), sent(l).enabled_adapters)
    }

    @Test
    fun webSearchStartsOnOnlyWithCirisHostedAi() {
        val l = freeToolsAnswered(200, stated)
        for (mode in listOf(LlmMode.OWN, null)) {
            assertEquals(listOf("api", "weather", "navigation"), sent(l, mode = mode).enabled_adapters, "$mode")
            assertEquals(listOf("api", "weather", "navigation", "web_search"), sent(l, mapOf("web_search" to true), mode = mode).enabled_adapters, "the person's own yes")
        }
        assertEquals(listOf("api", "weather", "navigation"), sent(l, mapOf("web_search" to false)).enabled_adapters, "the person's own no")
    }

    @Test
    fun anAssistantFromBeforeTheListHasWeatherOnAndDirectionsOff() {
        val l = freeToolsAnswered(404, """{"detail":"Not Found"}""")
        assertTrue(l.readable)
        assertEquals(listOf("weather" to true, "navigation" to false), l.tools.map { it.id to it.defaultOn })
        assertEquals(listOf("api", "weather"), sent(l).enabled_adapters)
        assertEquals(listOf("api", "navigation"), sent(l, mapOf("weather" to false, "navigation" to true)).enabled_adapters)
    }

    @Test
    fun whatCannotBeReadTurnsNothingOn() {
        val unread = listOf(
            500 to stated, 401 to "", 200 to "", 200 to "<html>", 200 to "[]", 200 to """{"data":{}}""", 200 to """{"data":{"free_tools":"all"}}""",
            200 to """{"data":{"free_tools":[{"id":"weather","default_on":"true","asks":["X"],"sends":"nothing"}]}}""",
            200 to """{"data":{"free_tools":[{"default_on":true,"asks":["X"],"sends":"nothing"}]}}""",
        )
        for ((status, body) in unread) {
            val l = freeToolsAnswered(status, body)
            assertFalse(l.readable, "$status $body")
            assertEquals(listOf("weather" to false, "navigation" to false), l.tools.map { it.id to it.defaultOn })
            assertEquals(listOf("api"), sent(l).enabled_adapters)
        }
        // The person may still turn one on.
        assertEquals(listOf("api", "weather"), sent(toolsThatCouldNotBeRead(), mapOf("weather" to true)).enabled_adapters)
    }

    @Test
    fun aToolWithoutANameHereIsNeitherShownNorSent() {
        val l = one("""{"id":"telescope","default_on":true,"asks":["Somebody"],"sends":"question"}""")
        assertTrue(l.readable && l.tools.isEmpty())
        assertEquals(setOf("telescope"), l.unnamed)
        assertEquals(listOf("api"), sent(l, mapOf("telescope" to true), chips = setOf("api", "telescope")).enabled_adapters)
    }

    @Test
    fun anUnknownWordForWhatIsSentStartsOffAndKeepsTheNames() {
        val l = one("""{"id":"weather","default_on":true,"asks":["MET Norway"],"sends":"heartbeat"}""")
        assertEquals(listOf(FreeTool("weather", false, listOf("MET Norway"), ToolSends.UNKNOWN)), l.tools)
        assertEquals(listOf("api"), sent(l).enabled_adapters)
    }

    @Test
    fun onlyWhatIsShownAndOnIsSent() {
        val l = one("""{"id":"weather","default_on":true,"asks":["MET Norway"],"sends":"place_rough"}""")
        // The assistant's other list turned these on too; web search and directions are not in the list that is shown.
        val chips = setOf("api", "weather", "navigation", "web_search", "discord")
        assertEquals(listOf("api", "discord", "weather"), sent(l, chips = chips).enabled_adapters)
        assertEquals(listOf("api", "discord"), sent(l, mapOf("weather" to false), chips).enabled_adapters)
        assertEquals(listOf("api", "discord"), sent(null, chips = chips).enabled_adapters, "nothing was shown yet")
        for (wants in listOf(false, null)) assertEquals(listOf("api", "discord"), sent(l, chips = chips, wants = wants).enabled_adapters)
        assertEquals(emptyMap(), sent(l).adapter_config, "no contact address goes along")
    }

    @Test
    fun namesAreOneLineAndCapped() {
        val names = (1..8).joinToString(",") { "\"  N$it ${"x".repeat(60)}\"" }
        val asks = one("""{"id":"weather","default_on":true,"asks":["a\nb\u202e"," ",$names],"sends":"nothing"}""").tools.single().asks
        assertEquals(6, asks.size)
        assertEquals("ab", asks[0])
        assertTrue(asks.all { it.length <= 40 && it == it.trim() })
        assertEquals(emptyList(), one("""{"id":"weather","default_on":true,"asks":[],"sends":"nothing"}""").tools.single().asks)
    }
}
