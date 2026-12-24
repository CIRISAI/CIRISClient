package ai.ciris.mobile.shared.platform

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * NO SECRET IN A LOG LINE, AND NOBODY'S WORDS. The app's logs can be downloaded and sent (CSD-034), so a log call that writes a setting's
 * value, a token or any part of one, or an Authorization header gives it to whoever reads the file. The Config screen
 * logged `Update config: $key=$value` for every edit; a session token's first eight and last four characters were
 * logged at sign-in; one read logged its whole Authorization header.
 *
 * Every one of these lines also reaches `kmp_app.log`, on Android too since CIRISClient#646 (its log used to fail in silence).
 *
 * This scans every log call in the client's sources (Kotlin and Swift) for the shapes that did it. A scan that reads
 * no file has gone blind and fails. [planted] is the red path: each shape is shown to be caught.
 */
class LogSecretsScanTest {

    private companion object {
        /** A log call: the name, then its argument list (read with its parentheses balanced). */
        val CALL = Regex("""(?<![\w.])(PlatformLogger\.[a-z]+|KMPFileLogger\.log|logRequest|log(?:Info|Debug|Warn|Error|Exception|V)|platformLog|println|Log\.[a-z]|NSLog|print)\s*\(""")

        /** A setting's value beside its key: `$key=$value`, `${key}: ${value}`. */
        val KEY_VALUE = Regex("""\$\{?\s*key\s*}?\s*[=:]\s*\$\{?\s*(?:value|newValue|rawValue)\b""")

        /** The Authorization header itself. */
        val AUTH_HEADER = Regex("""\$\{\s*authHeader\(\)\s*}|\$\{?\s*(?:authValue|authHeaderValue|bearer\w*)\s*}?(?!\s*(?:!=|==))(?![\w.])|Authorization:\s*\$""")

        /**
         * A token, secret, password, key or code written whole or in part. Allowed: whether it is there (`!= null`), its
         * length, and `maskToken(…)` (a call, which this does not match).
         */
        val SECRET = Regex(
            """\$\{?\s*(\w*(?:[Tt]oken|[Ss]ecret|[Pp]assword|[Pp]asswd|[Aa]piKey|deviceCode|[Pp]rivateKey|[Ss]eed|[Mm]nemonic))\b""" +
                """(?!\s*(?:!=|==|\(|::)|\??\.(?:length|size|isNullOrBlank|isNullOrEmpty|isNotEmpty|isEmpty|isBlank|isNotBlank)\b)""",
        )

        /**
         * What a person typed, wrote, reads or is called, and an answer written whole. The start of every message to
         * the AI assistant and of its reply stood in this file, every search, the picked place and the address of the
         * signed-in account; a refused form (422) comes back whole, with the password typed into it. A log line says
         * how long it was; `answerForLog` says what a refusal named.
         */
        val PERSONAL = Regex(
            """\$\{?\s*(?!phase\b)(?:\w+\??\.)*(query|search|e?mail|username|displayName|title|file[nN]ame|first_?[nN]ame|masked_?[eE]mail|uri|locationDisplay|agentResponse|raw|rawBody|body|errorBody|responseBody|responseText|goalDescription|triggerPrompt)\b""" +
                """(?!\s*(?:!=|==|\())(?!\??\.(?!take\b))""",
        )

        /** The beginning of a text. Ids are cut to 24 characters at most; an exception's message, a stack trace and the console's own lines are the app's. */
        val BEGINNING = Regex("""(?<!\bline)(?<!\bmessage\?)(?<!\(\))\.take(?:Last)?\(\s*(?:[3-9]\d|\d{3,})\s*\)""")

        /** An answer read on the spot and written whole. */
        val WHOLE = Regex("""\$\{\s*(?:\w+\.)*bodyAsText\(\)""")

        fun violations(text: String): List<String> {
            val out = mutableListOf<String>()
            for (m in CALL.findAll(text)) {
                var depth = 1
                var j = m.range.last + 1
                while (j < text.length && depth > 0) {
                    when (text[j]) { '(' -> depth++; ')' -> depth-- }
                    j++
                }
                val args = text.substring(m.range.last + 1, (j - 1).coerceAtLeast(m.range.last + 1))
                val why = when {
                    KEY_VALUE.containsMatchIn(args) -> "a setting's value"
                    AUTH_HEADER.containsMatchIn(args) -> "the Authorization header"
                    SECRET.containsMatchIn(args) -> "a secret (${SECRET.find(args)!!.groupValues[1]})"
                    PERSONAL.containsMatchIn(args) -> "what somebody typed, wrote or is called, or a whole answer (${PERSONAL.find(args)!!.groupValues[1]})"
                    BEGINNING.containsMatchIn(args) -> "the beginning of a text"
                    WHOLE.containsMatchIn(args) -> "a whole answer"
                    else -> null
                }
                if (why != null) {
                    val line = text.substring(0, m.range.first).count { it == '\n' } + 1
                    out += "$line: $why: ${args.lines().first().trim().take(120)}"
                }
            }
            return out
        }
    }

    @Test
    fun planted() {
        val caught = listOf(
            """PlatformLogger.i("CIRISApp", "[Screen.Config] Update config: ${'$'}key=${'$'}value")""",
            """logDebug(method, "Auth header: ${'$'}{authHeader()}")""",
            """platformLog(TAG, "[INFO] Got CIRIS access token: ${'$'}{cirisToken.take(8)}...${'$'}{cirisToken.takeLast(4)}")""",
            """logInfo(method, "deviceCode: ${'$'}{deviceCode.take(16)}...")""",
            """logInfo(method, "token=${'$'}accessToken")""",
            """logInfo(method,
                   "the key ${'$'}apiKey")""",
            """println("Authorization: ${'$'}header")""",
            """KMPFileLogger.log("INFO", TAG, "token=${'$'}accessToken")""",
            """logRequest(id, "opened with ${'$'}accessToken")""",
            """logInfo(method, "Sending message: '${'$'}{message.take(50)}...'")""",
            """PlatformLogger.i("CIRISApp", "[Screen.Users] Search: ${'$'}query")""",
            """logInfo(method, "Filter changed: search=${'$'}{newFilter.search}, authType=x")""",
            """PlatformLogger.i(TAG, "Google Sign-In successful: ${'$'}{account.email}")""",
            """logError(method, "Client error (HTTP 422): ${'$'}responseBody")""",
            """logError(method, "body=${'$'}{raw.take(200)}")""",
            """logDebug(method, "Response body: ${'$'}body")""",
            """Log.i(TAG, "OAuth callback received: ${'$'}uri")""",
            """PlatformLogger.i("ScheduledTaskNotifications", "[${'$'}title] ${'$'}message")""",
            """logInfo(method, "POST /v1/files name=${'$'}{write.filename ?: "(none)"}")""",
            """logInfo(method, "node refused the link: ${'$'}{r.status.value} ${'$'}{r.bodyAsText()}")""",
        )
        for (line in caught) assertEquals(1, violations(line).size, "not caught: $line")
        val allowed = listOf(
            """logInfo(method, "accessToken present: ${'$'}{accessToken != null}")""",
            """logDebug(method, "token: ${'$'}{maskToken(accessToken)}")""",
            """platformLog(TAG, "[INFO] Got CIRIS access token (${'$'}{cirisToken.length} chars)")""",
            """PlatformLogger.i("CIRISApp", "[Screen.Config] Update config: ${'$'}key (value not logged)")""",
            """logInfo(method, "Environmental: tokens=${'$'}tokensLastHour/hr")""",
            """logInfo(method, "LLM Config: apiKeySet=${'$'}{data.llmApiKeySet}")""",
            """logInfo(method, "Search (${'$'}{query.length} characters)")""",
            """logError(method, "Client error: ${'$'}{answerForLog(responseBody)}")""",
            """logInfo(method, "Impact: helped=${'$'}{body.usersHelped}, mail=${'$'}{email != null}")""",
            """logInfo(method, "added ${'$'}{keyId.take(16)}")""",
            """logWarn(method, "no answer: ${'$'}{e.message?.take(80)}")""",
            """logInfo(method, "POST /v1/files named=${'$'}{write.filename != null}")""",
            """logInfo(method, "refused: ${'$'}{answerForLog(r.bodyAsText())}")""",
        )
        for (line in allowed) assertEquals(emptyList(), violations(line), "a false alarm: $line")
    }

    @Test
    fun noLogLineWritesASecret() {
        val roots = listOf("src/commonMain", "src/desktopMain", "src/androidMain", "src/iosMain",
            "../androidApp/src/main", "../desktopApp/src/main", "../iosApp/iosApp").map(::File)
        val files = roots.filter { it.exists() }.flatMap { r ->
            r.walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "swift") }.toList()
        }
        assertTrue(files.size > 100, "the scan read only ${files.size} files: run from client/shared")
        val calls = files.sumOf { f -> CALL.findAll(f.readText()).count() }
        assertTrue(calls > 1000, "the scan found only $calls log calls: its pattern has gone blind")
        val wrong = files.flatMap { f -> violations(f.readText()).map { "${f.path}:$it" } }
        if (wrong.isNotEmpty()) fail("log lines that write a secret, a person's words or a whole answer (log its presence, its length or answerForLog instead):\n" + wrong.joinToString("\n"))
    }
}
