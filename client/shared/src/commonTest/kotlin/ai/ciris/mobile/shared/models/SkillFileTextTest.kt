package ai.ciris.mobile.shared.models

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The file the Skill Studio writes (CSD-015). The AI assistant reads its head as YAML (skill_import/parser.py), where a
 * colon, a `#`, a line break, a quote or a bare number in what a person typed means something else: it called such a file
 * invalid, or dropped the rest of the line. It read the text expected here back as it was typed (3.1.1 and 3.1.2).
 */
class SkillFileTextTest {
    @Test
    fun whatAPersonTypedCannotMeanAnythingElseInTheFile() {
        val draft = SkillDraft(
            name = "2024",
            description = "Weather: today # and \"tomorrow\"\nin C:\\Rain",
            version = "1.0",
            author = "- Ana",
            homepage = "https://example.org/#top",
            license = "Yes",
            tags = listOf("#1", "a, b", "sun: all day"),
            environmentVariables = listOf(EnvVarRequirement("WEATHER_KEY", "d"), EnvVarRequirement("NO", "d")),
            requiredBinaries = listOf("curl", "7"),
            instructions = "Look at the sky: now.",
        )
        assertEquals(
            """
            ---
            name: "2024"
            description: "Weather: today # and \"tomorrow\"\nin C:\\Rain"
            version: "1.0"
            author: "- Ana"
            homepage: "https://example.org/#top"
            license: "Yes"
            category: general
            tags: ["#1", "a, b", "sun: all day"]
            metadata:
              openclaw:
                requires:
                  env: ["WEATHER_KEY", "NO"]
                  bins: ["curl", "7"]
            ---

            Look at the sky: now.
            """.trimIndent(),
            draft.toSkillMd(),
        )
    }
}
