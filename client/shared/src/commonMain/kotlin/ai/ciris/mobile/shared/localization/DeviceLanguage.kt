package ai.ciris.mobile.shared.localization

import ai.ciris.mobile.shared.viewmodels.SUPPORTED_LANGUAGES

/** The languages this device is set to, the most wanted first, as it writes them (`de-AT`, `zh-Hant-TW`, `pt_BR`). Empty: it doesn't say. */
expect fun deviceLanguages(): List<String>

/**
 * The first of [wanted] the app speaks, else English: what a person who has chosen no language reads (CSD-080 section 2.5).
 * A regional form counts for its language. The old codes some systems still write are read as the new ones.
 */
fun languageFor(wanted: List<String>, spoken: List<String> = SUPPORTED_LANGUAGES.map { it.code }): String =
    wanted.firstNotNullOfOrNull { tag ->
        val code = tag.trim().substringBefore('-').substringBefore('_').lowercase()
        (OLD_CODES[code] ?: code).takeIf { it in spoken }
    } ?: "en"

private val OLD_CODES = mapOf("in" to "id", "iw" to "he", "ji" to "yi", "cmn" to "zh")
