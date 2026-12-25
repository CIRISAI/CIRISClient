package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.DeviceAuthRefused
import ai.ciris.mobile.shared.api.FederationEventStreamException
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.RuntimeActionDeclined
import ai.ciris.mobile.shared.calls.CallRefusal
import ai.ciris.mobile.shared.viewmodels.RelayRefusal
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * What a log line may hold of an answer: the reason it names, for a refused form which field was wrong and how, and its
 * length. Never the answer itself: a refused form comes back whole as `input`, whatever was typed into it, and nearly
 * every other answer holds what somebody wrote, reads or is called. The log is a file that people send to others (CSD-034).
 */
fun answerForLog(answer: String): String {
    val root = runCatching { Json.parseToJsonElement(answer) }.getOrNull() as? JsonObject
    val said = root?.let { it.saying("reason_id", "error", "code", "kind") + it["detail"].asDetail() }.orEmpty()
    return (said + "${answer.length} characters").joinToString(" ")
}

/** `detail` is a sentence, an object with a code and a sentence, or a list of the fields that were wrong. */
private fun JsonElement?.asDetail(): List<String> = when (this) {
    is JsonPrimitive -> text()?.let { listOf("detail=$it") }.orEmpty()
    is JsonObject -> saying("reason_id", "error", "code", "kind", "message")
    is JsonArray -> listOf("detail=" + mapNotNull { (it as? JsonObject)?.asWrongField() })
    null -> emptyList()
}

/** `body.admin_password: string_too_short`. Its `msg`, `input` and `ctx` can repeat what was typed, so they stay out. */
private fun JsonObject.asWrongField(): String {
    val where = (this["loc"] as? JsonArray)?.joinToString(".") { (it as? JsonPrimitive)?.content.orEmpty().idOrLength() }.orEmpty()
    return "$where: ${this["type"].text() ?: "?"}"
}

private fun JsonObject.saying(vararg keys: String): List<String> = keys.mapNotNull { key -> this[key].text()?.let { "$key=$it" } }

private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content?.idOrLength()

/** An id as it stands, a sentence by its length: a server's sentence can repeat what was typed. */
private fun String.idOrLength(): String =
    if (length in 1..80 && all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "_.:-" }) this else "$length characters"

/**
 * What a log line may hold of an error. The page keeps the error's message; the log has neither that nor the stack
 * trace, which begins with it.
 *
 * A refusal is its status and reason id, also behind an error that was made from it. A sentence somebody else wrote is
 * its length. Any other error is its class and its own words, without what these quote: the text a decoder could not
 * read, the value of a header, the query of an address, the folder and the name of a file.
 */
fun errorForLog(e: Throwable): String {
    val name = e::class.simpleName ?: "error"
    // An error that cannot be put in words still leaves its log line.
    val said = runCatching { wordsOf(e, name) }.getOrDefault("")
    return (if (said.isEmpty()) name else "$name: $said") + placeOf(e)
}

/** A fault in the app itself says little without the line of the app it came from. */
private fun placeOf(e: Throwable): String = when (e) {
    is NullPointerException, is IndexOutOfBoundsException, is NoSuchElementException, is ClassCastException,
    is ConcurrentModificationException, is Error,
    -> framesForLog(e).lineSequence().firstOrNull { "ai.ciris" in it }?.let { " ${it.trim()}" }.orEmpty()
    else -> ""
}

/**
 * Where an error came from: the frames of its stack trace and the classes of its causes, without the words between.
 * Empty where the causes loop, because Kotlin/Native never comes back from that ([CrashReport.loops]).
 */
fun framesForLog(e: Throwable): String = if (CrashReport.loops(e)) "" else runCatching {
    e.stackTraceToString().lineSequence().mapIndexedNotNull { i, line ->
        if (Shapes.FRAME.containsMatchIn(line)) line else (if (i == 0) Shapes.CLASS else Shapes.CAUSE).find(line)?.value
    }.joinToString("\n")
}.getOrDefault("")

/**
 * What the system, a sign-in sheet or a runtime that is starting says, for the log, which is where a failed start's own
 * words are kept (CSD-080 section 1). None of them has heard what a person types here, so the words stay, without a
 * credential, the query of an address, an e-mail address and the name of this computer's account.
 */
fun wordsForLog(words: String): String = words.lineSequence().joinToString("\n") {
    folderForLog(it)
        .replace(Shapes.USER, "://")
        .replace(Shapes.QUERY, "$1?...")
        .replace(Shapes.CREDENTIAL, "...")
        .replace(Shapes.E_MAIL, "...")
}

/** Where a file of CIRIS itself lies, for the log: the folder that is called after this computer's account is `~`. */
fun folderForLog(path: String): String = path.replace(Shapes.ACCOUNT, "~")

/**
 * What every line passes before it is written ([PlatformLogger]): a name and a password before a host go. The Server
 * Connection page refuses such an address, but one kept before it did is still asked, and its node stands in most lines.
 */
internal fun lineForLog(line: String): String = if ('@' in line) line.replace(Shapes.BEFORE_HOST, "://") else line

private fun wordsOf(e: Throwable, name: String): String {
    val chain = generateSequence(e) { it.cause }.take(8).toList()
    val refusal = chain.firstNotNullOfOrNull { (it as? AnsweredError)?.refusal ?: it as? NodeRefusal }
    val words = e.message.orEmpty()
    return when {
        refusal != null -> "status=${refusal.statusCode} reason_id=" +
            (refusal.reasonId?.idOrLength() ?: ("<none>" + refusal.body?.let { " ${answerForLog(it)}" }.orEmpty()))
        e is CallRefusal -> "reason_id=${e.reasonId.idOrLength()}"
        e is RelayRefusal -> "status=${e.status} token=${e.token?.idOrLength() ?: "<none>"}"
        e is RuntimeActionDeclined || e is DeviceAuthRefused -> "${words.length} characters"
        // The server's code, then its sentence.
        e is FederationEventStreamException -> ownWords(words.substringBefore(" — "))
        // The address that could not be read is most of what it says.
        chain.any { Shapes.OF_AN_ADDRESS.containsMatchIn(it::class.simpleName.orEmpty()) } -> ""
        // The file's own name; one of these errors puts the system's reason in brackets behind it.
        name == "FileNotFoundException" -> Shapes.REASON.find(words)?.groupValues?.get(1).orEmpty()
        Shapes.OF_A_FILE.containsMatchIn(name) -> ""
        else -> ownWords(words)
    }
}

/** The first line of an error's own message, with three dots for each thing it quotes. */
private fun ownWords(message: String): String {
    // A decoder's sentence for an answer without a member: the names in it are the app's own.
    val missing = Shapes.MISSING.find(message)?.value.orEmpty()
    val status = Shapes.STATUS.find(message)?.let { " status=${it.groupValues[1]}" }.orEmpty()
    val rest = message.removePrefix(missing).substringBefore("JSON input:").withoutQuotations()
        .replace(Shapes.JSON_TEXT, "$1 ...").replace(Shapes.JSON_VALUE, "Value ... of type")
        .replace(Shapes.USER, "://")
        .replace(Shapes.QUERY, "$1?...")
        .replace(Shapes.PARAMETERS, "?...")
        .replace(Shapes.FILE, "$1...")
        .replace(Shapes.HEADER_VALUE, "value: ...")
        .replace(Shapes.CREDENTIAL, "...")
        .replace(Shapes.E_MAIL, "...")
    return (missing + rest).trim().lineSequence().first().trim().take(200) + status
}

/** Everything between the first quotation mark and the last goes: what stands between two of them can hold one itself. */
private fun String.withoutQuotations(): String {
    val first = indexOfFirst { it in QUOTATION_MARKS }
    val last = indexOfLast { it in QUOTATION_MARKS }
    return when {
        first < 0 -> this
        // One mark: an apostrophe within a word, or a quotation that was cut off.
        first == last -> if (first > 0 && this[first - 1].isLetter()) this else substring(0, first) + "..."
        // The last one opens a quotation that was cut off.
        !this[last - 1].isLetterOrDigit() && last < lastIndex && this[last + 1].isLetterOrDigit() -> substring(0, first) + "..."
        else -> substring(0, first) + "..." + substring(last + 1)
    }
}

private const val QUOTATION_MARKS = "'\"`\u2018\u2019\u201a\u201c\u201d\u201e\u00ab\u00bb"

private object Shapes {
    val OF_AN_ADDRESS = Regex("URL|URI")
    val OF_A_FILE = Regex("File|Directory|AccessDenied")
    val REASON = Regex("""\(([^()]*)\)\s*$""")

    val MISSING = Regex("""^(?:Illegal input: )?Fields? (?:'\w+'|\[[\w, ]+\]) (?:is|are) required for type with serial name '[\w.]+'""")

    /** The status in ktor's error for an answer that is no JSON (a proxy's 502). */
    val STATUS = Regex("""Response status `(\d{3})""")

    /** Android's reader of JSON ends its sentence with the whole text, or puts the value into the middle. */
    val JSON_TEXT = Regex("""(\bat character \d+ of) [\s\S]*""")
    val JSON_VALUE = Regex("""^Value [\s\S]* of type""")
    val USER = Regex("""://[^\s?#]*@""")
    val BEFORE_HOST = Regex("""://[^\s/?#]*@""")
    val QUERY = Regex("""(://[^?#]*)[?#].*""")

    /** The query of an address that begins at its path: `/v1/calls/frames?ticket=...`. */
    val PARAMETERS = Regex("""[?#][\w.~%-]+=.*""")

    /** Where a file lies, up to the end or to the reason in brackets that Java puts behind it. */
    val FILE = Regex(
        """(^|[^\w/.-])(?:(?:file|content):/|[A-Za-z]:[\\/]|\\\\|/(?:home|Users|root|data|storage|sdcard|mnt|media|run|srv|Volumes|var|private|tmp|opt|usr)/).*?(?= \([^()]*\)\s*(?:\n|$)|\n|$)""",
    )
    val ACCOUNT = Regex("""[A-Za-z]:[\\/]Users[\\/][^\\/"':]+|/(?:home|Users|media|run/media)/[^/\s"':]+""")
    val HEADER_VALUE = Regex("""\bvalue: .*""")
    val CREDENTIAL = Regex("""\bBearer\s+\S+|\beyJ[\w.=-]+""")
    val E_MAIL = Regex("""[\w.+-]+@[\w-]+(?:\.[\w-]+)+""")

    val FRAME = Regex("""^\s+(?:at (?:[\w.$/<>@-]+\(|\d+ |\S+ \((?:wasm|https?|file))|\.\.\. \d+ )""")
    val CLASS = Regex("""^[\w.$]+""")
    val CAUSE = Regex("""^\s*(?:Caused by|Suppressed): [\w.$]+""")
}
