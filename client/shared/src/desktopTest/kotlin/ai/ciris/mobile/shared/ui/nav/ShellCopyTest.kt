package ai.ciris.mobile.shared.ui.nav

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Every key the shell builds dynamically resolves in the canonical bundle.
 * The localization gate only sees literal `localizedString("…")` calls; the
 * destinations shell (CSD-149) derives its destinations', Me's and More's
 * labels from data, so this is where they are checked.
 */
class ShellCopyTest {

    private fun enJson(): JsonObject {
        val candidates = listOf(
            File("src/desktopMain/resources/localization/en.json"),
            File("shared/src/desktopMain/resources/localization/en.json"),
            File("client/shared/src/desktopMain/resources/localization/en.json"),
        )
        val f = candidates.firstOrNull { it.exists() } ?: error("en.json not found from ${File(".").absolutePath}")
        return Json.parseToJsonElement(f.readText()) as JsonObject
    }

    private fun resolves(root: JsonObject, key: String): Boolean {
        var node: Any? = root
        for (part in key.split('.')) {
            node = (node as? JsonObject)?.get(part) ?: return false
        }
        return node is JsonPrimitive && node.isString
    }

    @Test
    fun everyShellKeyResolves() {
        val en = enJson()
        val keys = mutableListOf<String>()
        for (d in ai.ciris.mobile.shared.ShellDestination.entries) keys += ai.ciris.mobile.shared.ui.shell.destinationLabelKey(d)
        for (e in ai.ciris.mobile.shared.ShellEntry.entries) {
            keys += e.labelKey
            for (s in e.surfaces) s.labelKey?.let { keys += it }
        }
        keys += listOf("nav.stop_everything", "nav.stop.title", "nav.stop.fact_ask_label", "nav.stop.fact_what_ask",
            "nav.stop.fact_keeps_label", "nav.stop.fact_keeps",
            "nav.stop.confirm", "nav.stop.sent", "nav.stop.not_confirmed", "nav.stop.stopped", "nav.stop.still_running", "nav.stop.fact_keeps_desktop", "nav.stop.nothing_body", "nav.surface.help")
        val missing = keys.filter { !resolves(en, it) }
        assertTrue(missing.isEmpty(), "shell keys missing from en.json: $missing")
    }

    @Test
    fun stopOutcomeDrawsSentOrNotConfirmed() {
        val en = enJson()
        assertTrue(ai.ciris.mobile.shared.ui.shell.stopOutcomeKey(ai.ciris.mobile.shared.viewmodels.StopOutcome.SENT) == "nav.stop.sent")
        assertTrue(ai.ciris.mobile.shared.ui.shell.stopOutcomeKey(ai.ciris.mobile.shared.viewmodels.StopOutcome.NOT_CONFIRMED) == "nav.stop.not_confirmed")
        assertTrue(resolves(en, "nav.stop.sent") && resolves(en, "nav.stop.not_confirmed"))
        assertTrue(!resolves(en, "nav.stop.fact_again") && !resolves(en, "nav.stop.not_sent") && !resolves(en, "nav.stop.fact_what_label"))
    }
}
