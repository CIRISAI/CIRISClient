package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.config.CIRISConfig

/**
 * WHICH LINES OF .env A FRESH SIGN-IN TOKEN GOES INTO. One rule for every phone, text in and text out.
 *
 * The person's Google or Apple token is what CIRIS's hosted AI takes for a key. So it goes into a provider's key line only
 * when that same provider's address is CIRIS's own: a file can hold the person's own provider first and CIRIS second, and a
 * token in the wrong line is sent to the other provider with the next question.
 */
private val KEY_AND_ADDRESS = listOf(
    "OPENAI_API_KEY" to "OPENAI_API_BASE",
    "CIRIS_OPENAI_API_KEY_2" to "CIRIS_OPENAI_API_BASE_2",
)

/**
 * [env] with [token] in the line [billingVar] (added when there is none), in each of [alsoWhereSet] that has a line, and in
 * the key line of each provider that is CIRIS's own. No other line changes. A token that would break its line is refused,
 * without a word of it.
 */
internal fun envWithSignInToken(env: String, token: String, billingVar: String, alsoWhereSet: List<String> = emptyList()): String {
    require(token.isNotEmpty() && token.none { it == '"' || it == '\\' || it.isWhitespace() }) { "not a sign-in token" }
    val lines = env.split('\n')
    val take = buildSet {
        add(billingVar)
        addAll(alsoWhereSet)
        // A name that is set twice counts as its last line says.
        for ((key, address) in KEY_AND_ADDRESS) {
            if (isCirisAddress(lines.lastOrNull { envNameOf(it) == address }?.let(::envValueOf))) add(key)
        }
    }
    val put = lines.map { line -> envNameOf(line)?.takeIf { it in take }?.let { "$it=\"$token\"" } ?: line }
    val text = put.joinToString("\n")
    return if (lines.any { envNameOf(it) == billingVar }) text else "$text\n$billingVar=\"$token\"\n"
}

private val ASSIGNMENT = Regex("""^\s*(?:export\s+)?([A-Za-z_][A-Za-z0-9_]*)\s*=(.*)$""")

/** The name a line of .env sets, whole; null for a comment and for anything else. */
private fun envNameOf(line: String): String? = ASSIGNMENT.find(line.trimEnd())?.groupValues?.get(1)

private fun envValueOf(line: String): String {
    val raw = ASSIGNMENT.find(line.trimEnd())?.groupValues?.get(2)?.trim().orEmpty()
    val quote = raw.firstOrNull()?.takeIf { it == '"' || it == '\'' } ?: return raw.substringBefore(" #").trim()
    return raw.drop(1).substringBefore(quote)
}

/** The address IS a host of CIRIS's hosted AI: one that only has its name somewhere in it is somebody else's. */
private fun isCirisAddress(address: String?): Boolean {
    val rest = address?.trim()?.lowercase()?.takeIf { it.startsWith("https://") }?.removePrefix("https://") ?: return false
    val host = rest.takeWhile { it != '/' && it != '?' && it != '#' && it != '\\' }.substringAfterLast('@').substringBefore(':')
    return CIRISConfig.LLM_PROXY_PATTERN.matches(host)
}
