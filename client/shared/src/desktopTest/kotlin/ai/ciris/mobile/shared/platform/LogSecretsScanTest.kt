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
 * no file has gone blind and fails. [planted] is the red path: each shape is shown to be caught. It goes by names, so it
 * can't know what every value holds: a line it could not know is in [GONE], and one that only looks like a fault in [HARMLESS].
 */
class LogSecretsScanTest {

    /** What must not stand in a log call, and in which files that is asked. */
    private class Rule(val why: String, val shape: Regex, val asked: (file: String) -> Boolean = { true })

    private companion object {
        /** A log call: the name, then its argument list. */
        val CALL = Regex(
            """\b(?<!\.)(?<!fun )(?:(?:ai\.ciris\.mobile\.shared\.platform\.)?PlatformLogger\.[a-z]+|KMPFileLogger\.log|""" +
                """log(?:Info|Debug|Warn|Error|Exception|V|Request|Unread)?|platformLog|jsLog|probeLog|(?:System\.err\.)?println|""" +
                """(?:android\.util\.)?Log\.[a-z]+|NSLog|print|console\.(?:log|warn|error))\s*\(""",
        )

        /** Where a value begins in a text: `$x`, `${x`, Swift's `\(x`; then the way to a member of it. */
        const val VALUE = """(?:\$\{?|\\\()\s*"""
        const val OF = """(?:\w+(?:\[\w+\])?(?:\(\))?\??\.)*"""

        /** Not whether it is there, and not what is asked of it: its length, its id, its kind. */
        const val SAID = """\b(?!\s*(?:!=|==)|\()(?!\??\.(?!(?:take|takeLast|orEmpty|trim|lowercase|uppercase|ifBlank|ifEmpty|replace|toString)\b))"""

        fun kotlin(file: String) = file.endsWith(".kt")

        /** On a phone the app's folder is called after the app; on a computer it lies in the folder of somebody's account. */
        fun onAComputer(file: String) = kotlin(file) && listOf("android", "ios", "wasmJs").none { it in file }

        val RULES = listOf(
            /** A setting's value beside its key: `$key=$value`, `${key}: ${value}`. */
            Rule("a setting's value", Regex("""\$\{?\s*key\s*}?\s*[=:]\s*\$\{?\s*(?:value|newValue|rawValue)\b""")),

            /** The Authorization header itself. */
            Rule(
                "the Authorization header",
                Regex("""\$\{\s*authHeader\(\)\s*}|\$\{?\s*(?:authValue|authHeaderValue|bearer\w*)\s*}?(?!\s*(?:!=|==))(?![\w.])|Authorization:\s*\$"""),
            ),

            /**
             * A token, secret, password, key or code written whole or in part. Allowed: whether it is there (`!= null`),
             * its length, and `maskToken(…)`.
             */
            Rule(
                "a secret",
                Regex(
                    VALUE + OF + """\w*(?:[Tt]oken|[Ss]ecret|[Pp]assword|[Pp]asswd|[Aa]piKey|deviceCode|userCode|nodeCode|[Pp]rivateKey|[Ss]eed|[Mm]nemonic|[Nn]once|[Pp]in)\b""" +
                        """(?!\s*(?:!=|==)|\(|::|\??\.(?:length|size|count|isNullOrBlank|isNullOrEmpty|isNotEmpty|isEmpty|isBlank|isNotBlank)\b)|\b[cC]ode\??\.take\(""",
                ),
            ),

            /**
             * What a person typed, wrote, picked, reads or is called, and an answer written whole. The start of every
             * message to the AI assistant and of its reply stood in this file, every search, the picked place and the
             * address of the signed-in account; a refused form (422) comes back whole, with the password typed into it. A
             * log line says how long it was; `answerForLog` says what a refusal named.
             */
            Rule(
                "what somebody typed, wrote or is called, or a whole answer",
                Regex(
                    VALUE + """(?!phase\b)""" + OF + """(?:q|query|search|e?mail|username|admin_username|aliasHint|displayName|nickname|title|text|""" +
                        """file[nN]ame|first_?[nN]ame|masked_?[eE]mail|uri|address|locationDisplay|countryCode|agentResponse|raw|rawBody|body|errorBody|""" +
                        """responseBody|responseText|goalDescription|(?<!status\.)description|triggerPrompt|prompt|comment|line|detail|""" +
                        """(?:task|agent|skill|device|room|group|person|contact)Name|(?<!slot\.)(?<!ring\.)label|\w*[aA]mount|\w*[tT]icket|serialPort|""" +
                        """groupKeyId|(?:llm|provider)BaseUrl|\w*(?:signIn|[oO]auth|authorize|callback|portal|timeline)\w*Ur[li])""" + SAID,
                ),
            ),

            /** The name of a thing somebody named. */
            Rule(
                "a name",
                Regex(
                    VALUE + """(?:\w+(?:\[\w+\])?\??\.)*(?:destination|dest|item|file|f|profile|refusal|it|\w+\[\w+\])\??\.(?:name|label)\b(?!\s*(?:!=|==))|""" +
                        """\bname=\$\{?name\b|(?:joinToString|map)\s*\{\s*it\.(?:name|label|title)\b""",
                ),
            ),

            /** A folder that holds the name of this computer's account, or one that somebody picked. `folderForLog` leaves the account out. */
            Rule(
                "a folder",
                Regex(
                    VALUE + OF + """(?:absolutePath|canonicalPath|savedTo|admissionRecordsPath|\w*UsbPath|targetDir|sourceDir|dir|cwd|home)""" + SAID +
                        """|\$\{[^}]*(?:File|log|\))\.path\s*}""",
                ),
                ::onAComputer,
            ),

            /**
             * An error's own words: they repeat the text a decoder could not read, the address with what was searched for,
             * a header with its credential, the place of a file, and an answer that was put into them. `errorForLog` says
             * what may be said. In Swift only the system's own errors are written.
             */
            Rule(
                "an error's own words",
                Regex(
                    """\??\.message\b(?!\??\.length|\s*(?:!=|==))|\.error$SAID|$VALUE(?:\w*[eE]rr(?:or)?M(?:sg|essage)|msg|lastError|failure|stackTrace)$SAID|""" +
                        """$VALUE${OF}failure\s*}|$VALUE(?:e|ex|t|err|error|throwable|cause|exception)\s*(?:}|(?![\w.(:?{\[]))|stackTraceToString\(|localizedDescription""",
                ),
                ::kotlin,
            ),

            /** An answer, or a thing with all its members, written whole: a data class says every one of them. */
            Rule(
                "a whole answer",
                Regex(
                    VALUE + """(?:response|result|resp|res|reply|entity|\w+Result|r|draft|dest|destination|profile|contact|person|member|readout)\s*(?:}|(?![\w.(:?{\[]))|""" +
                        """\$\{\s*(?:\w+\.)*bodyAsText\(\)|(?:^|,)\s*(?:raw|rawBody|body|errorBody|responseBody|responseText)\s*(?:,|$)""",
                ),
            ),

            /** The beginning of a text. Ids are cut to 24 characters at most; a stack trace and the console's own lines are the app's. */
            Rule("the beginning of a text", Regex("""(?<!\bline)(?<!\(\))\.take(?:Last)?\(\s*(?:[3-9]\d|\d{3,})\s*\)""")),
        )

        /** Android's own log writes a last argument that is an error with its whole text. */
        val AN_ERROR_LAST = Regex("""^(?:android\.util\.)?Log\.[\s\S]*,\s*(?:e|ex|t|it|err|error|throwable|exception|cause|[\w.]*\bexceptionOrNull\(\))\s*$""")

        /** What these let through is what a log may hold. */
        val MADE_FOR_THE_LOG = Regex("""\b(?:(?:error|answer|words|frames|folder|line|ffmpegLine)ForLog|maskToken)\(""")
        val MADE_BY_REFERENCE = Regex("""[\w.?()\[\]!]*\?\.let\(::(?:\w+\.)*\w+ForLog\)""")

        /** Lines that were written once and that no rule knows by their names. None of them comes back. */
        val GONE = listOf(
            "node declared home: \${h ?:", "] \${kind.wire} from \$path", "finalOutcome=\$finalOutcome", "context.outcome=\${entry.context?.outcome},",
            "[confirmHouseholdAct] \${_confirming.value} is", "[confirmMemberAct] \${_confirming.value} is", "[confirmMemberAct] \$act is",
            "\"\${_download.value}\"", "saved server URL: \$saved", "Set base URL to: \$baseUrl", "from discovery: \${server.models}",
            "reads refused): \$why", "[CONSOLIDATOR] \$status", "[STARTUP][SERVER] \$status", "[VERIFY_LOG] \$message", "\${answer.why} — starting",
            "ciris-server at: \$cirisServer", "[camera] opened \$url", "provider=\$provider, baseUrl=\$", "- \$message", "user: \${user.user_id}",
            "Submitting manual URL: \$url", "[Screen.Audit] Filter changed: \$filter", "scheduled task: \$name", "baseUrl=\${_llmBaseUrl.value}",
            ", url=\$url)", "Preview: \${result.name}", "Loading skill from: \$url",
        )

        /** Lines a rule takes for a fault that hold none, each with what it writes. */
        val HARMLESS = listOf(
            "[\$tag] \$line", "/\$tag: \$line", // the loggers' own: every line has passed its own call
            "camera error \$error", // Android's number for it
            "} (\$description)", ": \${it.description}", // the size and the rate of a clip a test supplies
            "detail=\${f.detail ?: \"-\"}", // the node's token for a path it could not open
            "time(s): \${said.detail}", "asking again: \${said.detail}", // the route that was asked, and its status
            "refused grant: \${validation.error}", "Grant not made: \${outcome.error}", // one of the app's own ids
            "\${r.error ?: r.response ?: \"no response\"}", // already made for the log
            "microphone: \$msg", "encoder: \$msg", "decoder: \$msg", "(\$codecString): \$msg", // what the browser says of a device or a codec
        )

        /** The place behind the bracket that closes the one before [from]. A bracket within a text or a comment doesn't count. */
        fun behind(text: String, from: Int, close: Char): Int {
            val open = if (close == ')') '(' else '{'
            var depth = 1
            var i = from
            while (i < text.length) {
                when {
                    text.startsWith("\"\"\"", i) -> { i = behindText(text, i + 3, "\"\"\""); continue }
                    text[i] == '"' -> { i = behindText(text, i + 1, "\""); continue }
                    text[i] == '\'' -> A_CHARACTER.matchAt(text, i)?.let { i = it.range.last }
                    text.startsWith("//", i) -> i = text.indexOf('\n', i).let { if (it < 0) text.length else it }
                    text[i] == open -> depth++
                    text[i] == close -> if (--depth == 0) return i + 1
                }
                i++
            }
            return text.length
        }

        fun behindText(text: String, from: Int, mark: String): Int {
            var i = from
            while (i < text.length) {
                when {
                    text.startsWith(mark, i) -> return i + mark.length
                    text.startsWith("\${", i) -> i = behind(text, i + 2, '}')
                    text.startsWith("\\(", i) -> i = behind(text, i + 2, ')')
                    mark == "\"" && text[i] == '\\' -> i += 2
                    else -> i++
                }
            }
            return text.length
        }

        val A_CHARACTER = Regex("""'(?:\\u[0-9a-fA-F]{4}|\\.|[^'\\\n])'""")

        /** [arguments] without what was made for the log, whole or cut. */
        fun withoutWhatIsMadeForTheLog(arguments: String): String {
            var rest = arguments
            while (true) {
                val m = MADE_FOR_THE_LOG.find(rest) ?: break
                val end = behind(rest, m.range.last + 1, ')')
                val cut = Regex("""\??\.take\(\w+\)""").matchAt(rest, end)?.range?.last?.plus(1) ?: end
                rest = rest.removeRange(m.range.first, cut)
            }
            if ("ForLog)" in rest) rest = rest.replace(MADE_BY_REFERENCE, "")
            return HARMLESS.fold(rest) { text, harmless -> text.replace(harmless, "") }
        }

        fun calls(text: String): Sequence<MatchResult> = CALL.findAll(text).filter {
            val line = text.substring(text.lastIndexOf('\n', it.range.first) + 1, it.range.first).trimStart()
            !line.startsWith("*") && !line.startsWith("//")
        }

        fun violations(text: String, file: String = "src/commonMain/Any.kt"): List<String> = calls(text).mapNotNull { fault(text, it, file) }.toList()

        /** What is wrong with one [call], after its line's number, or null. */
        fun fault(text: String, call: MatchResult, file: String): String? {
            val arguments = text.substring(call.range.last + 1, (behind(text, call.range.last + 1, ')') - 1).coerceAtLeast(call.range.last + 1))
            val rest = withoutWhatIsMadeForTheLog(arguments)
            val why = RULES.firstNotNullOfOrNull { rule -> rule.shape.takeIf { rule.asked(file) }?.find(rest)?.let { "${rule.why} (${it.value.trim()})" } }
                ?: GONE.firstOrNull { it in arguments }?.let { "a line that was taken out ($it)" }
                ?: "an error with its whole text".takeIf { AN_ERROR_LAST.containsMatchIn(call.value + rest) }
            return why?.let { "${text.substring(0, call.range.first).count { c -> c == '\n' } + 1}: $it: ${arguments.lines().first { l -> l.isNotBlank() }.trim().take(120)}" }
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
            // Found by the readers of the first pass: a plain log(...), a whole value, an answer as an argument of its own, Swift.
            """log("INFO", "token=${'$'}accessToken (new)")""",
            """log("remember token: ${'$'}{issue.token}")""",
            """ai.ciris.mobile.shared.platform.PlatformLogger.i(TAG, "idToken=${'$'}{result.idToken}")""",
            """platformLog(TAG, "[DEBUG][onGoogleSignIn] Processing result: ${'$'}result")""",
            """platformLog(TAG, "[INFO][onGoogleSignIn] opening browser: ${'$'}signInUrl")""",
            """logInfo(method, "node_code=${'$'}{nodeCode.take(20)}… user_code=${'$'}userCode")""",
            """logError(method, errorBody)""",
            """logInfo(method, "Creating a task: name=${'$'}name")""",
            """logInfo(method, "node list now ${'$'}{list.size}: " + list.joinToString { it.name })""",
            """logWarn(method, "refused: ${'$'}{refusal.detail.orEmpty()}")""",
            """PlatformLogger.i(TAG, "started, output to ${'$'}{log.path}")""",
            """println("[Desktop] Data directory: ${'$'}{dataDir.absolutePath}")""",
            """console.log("Search ${'$'}query (page 2)")""",
            """NSLog("[StoreKitManager] Verification failed: \(errorBody)")""",
            """NSLog("[AppleSignInHelper] token \(result.idToken)")""",
            // An error's own words, however they come.
            """logWarn(method, "no answer: ${'$'}{e.message?.take(80)}")""",
            """logError(method, "Failed to fetch users: ${'$'}{e.message}")""",
            """logError(method, "Failed: ${'$'}{result.exceptionOrNull()?.message}")""",
            """logError(method, "Failed: ${'$'}e")""",
            """println("[${'$'}TAG] Failed: ${'$'}{error}")""",
            """logError(method, "Auth failed: ${'$'}{response.error}")""",
            """PlatformLogger.e(tag, "[${'$'}operation] ${'$'}msg", e)""",
            """PlatformLogger.e(TAG, "crashed: ${'$'}{t.stackTraceToString()}")""",
            """println("[${'$'}TAG] ${'$'}{error.localizedDescription}")""",
            """Log.e(TAG, "HTTP server error", cause)""",
            """Log.w(TAG, "the share could not follow", moved.exceptionOrNull())""",
            """PlatformLogger.w(TAG, "Runtime state not read: ${'$'}{read.failure}")""",
            // A bracket within a text ends nothing: what comes after it is read as well.
            """logInfo(method, "a smile :) for ${'$'}username")""",
            """logInfo(method, "found (1${'$'}{if (more) " or more)" else ")"} for " + "${'$'}query")""",
        ) + GONE.map { "logInfo(method, \"x\", \"$it\")" }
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
            """logInfo(method, "POST /v1/files named=${'$'}{write.filename != null}")""",
            """logInfo(method, "refused: ${'$'}{answerForLog(r.bodyAsText())}")""",
            """logWarn(method, "no answer: ${'$'}{errorForLog(e)}")""",
            """logWarn(method, "no answer: ${'$'}{errorForLog(e).take(80)} (${'$'}{e::class.simpleName})")""",
            """logError(method, "Failed: ${'$'}{result.exceptionOrNull()?.let(::errorForLog)}")""",
            """PlatformLogger.e(TAG, "init failed: ${'$'}{result.exceptionOrNull()?.message?.let(::wordsForLog)}")""",
            """println("[Desktop] Data directory: ${'$'}{folderForLog(dataDir.absolutePath)}")""",
            """logWarn(method, "refused reason_id=${'$'}{e.reasonId} status=${'$'}{e.statusCode}, ${'$'}{e.message?.length} characters")""",
            """logInfo(method, "Ticket ${'$'}{ticket.ticketId} for ${'$'}{server.label.length} characters at ${'$'}{response.status.description}")""",
            """logInfo(method, "a bracket (${'$'}{if (more) "more)" else ")"} and an end") ; val query = "${'$'}query" """,
            """// logInfo(method, "token=${'$'}accessToken")""",
        )
        for (line in allowed) assertEquals(emptyList(), violations(line), "a false alarm: $line")
        // The same words where they say nothing: the app's folder on a phone, an error of the system's own in Swift.
        assertEquals(emptyList(), violations("""Log.i(TAG, "Data directory: ${'$'}{dataDir.absolutePath}")""", "src/androidMain/Any.kt"))
        assertEquals(emptyList(), violations("""NSLog("[AppAttest] attestKey failed: \(error)")""", "../iosApp/iosApp/Any.swift"))
    }

    @Test
    fun noLogLineWritesASecret() {
        val roots = listOf("src/commonMain", "src/desktopMain", "src/androidMain", "src/iosMain", "src/iosArm64Main", "src/iosSimulatorArm64Main",
            "src/wasmJsMain", "../androidApp/src/main", "../desktopApp/src/main", "../iosApp/iosApp").map(::File)
        val files = roots.filter { it.exists() }.flatMap { r ->
            r.walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "swift") }.toList()
        }
        assertTrue(files.size > 100, "the scan read only ${files.size} files: run from client/shared")
        var calls = 0
        val wrong = files.flatMap { f ->
            val text = f.readText()
            calls(text).onEach { calls++ }.mapNotNull { fault(text, it, f.invariantSeparatorsPath) }.map { "${f.path}:$it" }.toList() +
                // An error's own way to the console: its whole text, past every log.
                listOfNotNull("${f.path}: printStackTrace".takeIf { "printStackTrace(" in text })
        }
        assertTrue(calls > 1000, "the scan found only $calls log calls: its pattern has gone blind")
        if (wrong.isNotEmpty()) {
            fail(
                "log lines that write a secret, a person's words, an error's own words or a whole answer " +
                    "(log its presence, its length, errorForLog, answerForLog, wordsForLog or folderForLog instead):\n" + wrong.joinToString("\n"),
            )
        }
    }
}
