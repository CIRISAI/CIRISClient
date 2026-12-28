package ai.ciris.mobile.shared.api

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.reflect.KClass
import kotlin.reflect.KFunction
import kotlin.reflect.KParameter
import kotlin.reflect.KType
import kotlin.reflect.full.callSuspendBy
import kotlin.reflect.full.declaredMemberFunctions
import kotlin.reflect.full.primaryConstructor
import kotlin.reflect.jvm.isAccessible
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * EVERY FUNCTION OF THE CLIENT, called with the addresses of two devices while the app is signed in to the second: no
 * request carries a session the addressed device didn't issue (CSD-084). The functions are read from the class, so a new
 * one is in here by itself.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EveryCallsSessionTest {
    private val first = "https://first.example"
    private val second = "https://second.example"
    private val here = "http://127.0.0.1:4243"
    private val issuer = mapOf("of-the-second" to "second.example", "of-the-first" to "first.example")

    /** Words some functions check before they send. Nothing real is reached. */
    private val words = mapOf("kind" to "drill", "op" to "withdraw", "cohort" to "community", "band" to "adult", "rememberToken" to "rem:of-this-device")
    private val sink: suspend (Any?) -> Unit = {}

    /** Something of [type] to call with: text is a word, a list is empty, a class is built from its own parts. */
    private fun some(type: KType, depth: Int = 0): Any? {
        if (type.isMarkedNullable && depth > 0) return null
        val c = type.classifier as? KClass<*> ?: return null
        return when {
            c == String::class -> "x"
            c == Int::class -> 1
            c == Long::class -> 1L
            c == Double::class -> 1.0
            c == Float::class -> 1f
            c == Boolean::class -> true
            c == ByteArray::class -> ByteArray(1)
            c == List::class || c == Collection::class -> emptyList<Any>()
            c == Set::class -> emptySet<Any>()
            c == Map::class -> emptyMap<Any, Any>()
            c.java.isEnum -> c.java.enumConstants.first()
            c.objectInstance != null -> c.objectInstance
            c.isSealed -> c.sealedSubclasses.firstNotNullOfOrNull { s -> s.objectInstance ?: runCatching { build(s, depth) }.getOrNull() }
            c.qualifiedName.orEmpty().startsWith("kotlin.Function") -> sink
            depth > 5 -> null
            else -> build(c, depth)
        }
    }

    private fun build(c: KClass<*>, depth: Int): Any? {
        val make = c.primaryConstructor ?: return null
        make.isAccessible = true
        return make.callBy(make.parameters.filterNot { it.isOptional }.associateWith { some(it.type, depth + 1) })
    }

    private fun KParameter.namesADevice() = type.classifier == String::class && name.orEmpty().let { it.endsWith("nodeUrl", ignoreCase = true) || it == "baseUrl" }

    @Test
    fun no_call_hands_a_device_the_session_of_another() = runTest(timeout = kotlin.time.Duration.parse("10m")) {
        val devices = TwoDevices(StandardTestDispatcher(testScheduler))
        val c = CIRISApiClient(second, null, devices.engine)
        val calls = CIRISApiClient::class.declaredMemberFunctions.filter { it.isSuspend && it.visibility != kotlin.reflect.KVisibility.PRIVATE }
        // A call's own requests and its web socket, the stream that rings, and pictures are built for one device.
        val parts = listOf(first, second, here).flatMap { at -> listOf(c.callTransport(at, this), c.ringTransport(at), c.pictureSource(at)) }
        val sent = mutableMapOf<KFunction<*>, Int>()
        val silent = mutableListOf<String>()

        suspend fun call(f: KFunction<*>, device: String?, token: String?, on: Any = c) {
            // As the app is then: at the second device and signed in there; the first one's older session is still known.
            c.updateBaseUrl(second); c.setAccessToken("of-the-first", from = first); c.setAccessToken("of-the-second", from = second)
            val args = f.parameters.mapNotNull { p ->
                when {
                    p.kind == KParameter.Kind.INSTANCE -> p to on
                    p.namesADevice() -> device?.let { p to it } ?: if (p.isOptional) null else p to second
                    p.name == "token" && token != null -> p to token
                    p.name == "outcome" && f.name == "appealRoomItem" -> p to null
                    p.name in words && p.type.classifier == String::class -> p to words.getValue(p.name!!)
                    p.isOptional -> null
                    else -> p to (runCatching { some(p.type) }.getOrNull() ?: if (p.type.isMarkedNullable) null else return)
                }
            }.toMap()
            val before = devices.carried.size
            f.isAccessible = true
            withTimeoutOrNull(120_000) { runCatching { f.callSuspendBy(args) } }
            sent[f] = (sent[f] ?: 0) + devices.carried.size - before
        }

        val naming = calls.filter { f -> f.parameters.any { it.namesADevice() } }
        for (f in calls) call(f, null, null)
        for (f in naming) for (device in listOf(first, second, here)) for (token in listOf(null, "of-the-second", "of-the-first")) call(f, device, token)

        for (part in parts) for (f in part::class.declaredMemberFunctions.filter { it.isSuspend && it.visibility != kotlin.reflect.KVisibility.PRIVATE }) call(f, null, null, part)

        val astray = devices.astray(issuer::get)
        assertEquals(emptyList(), astray.map { "${it.session} -> ${it.url}" }.distinct(), "${astray.size} of ${devices.carried.size} requests")

        // The token that keeps somebody signed in is this device's own, and travels in the body.
        val remembered = devices.carried.filter { "rem:of-this-device" in it.body }
        assertEquals(setOf("127.0.0.1"), remembered.map { it.url.host }.toSet())

        // The test sees what it asks about: the calls went out, to both devices, and each was handed its own session.
        for ((f, n) in sent) if (n == 0 && (f in naming || f !in calls) && f.name != "hasChatSize") silent += f.name // hasChatSize only reads what `served` was told
        assertEquals(emptyList(), silent.sorted(), "these name a device and sent nothing here")
        assertTrue(naming.size > 150, "${naming.size} functions name a device")
        for ((session, host) in issuer) devices.carried.count { it.session == session && it.url.host == host }.let { assertTrue(it > 50, "$it to $host") }
        assertTrue(devices.carried.any { it.url.host == "first.example" && it.url.protocol.name == "wss" }, "a web socket to the first")
        println("EveryCallsSession: ${calls.size} functions, ${naming.size} name a device, ${devices.carried.size} requests, ${devices.carried.count { it.session != null }} with a session")
    }

    /** Who sends requests at all. The client's are checked above; another place has to say here what it carries, and where. */
    @Test
    fun nobody_else_builds_a_client_unseen() {
        val builders = java.io.File("src").listFiles()!!.filter { it.name.endsWith("Main") }.flatMap { root ->
            root.walkTopDown().filter { it.extension == "kt" }.filter { file ->
                file.readLines().any { line -> Regex("""(?<![\w.])(io\.ktor\.client\.)?HttpClient\s*[({]|openConnection\(|NSURLSession\.|NSMutableURLRequest""").containsMatchIn(line.substringBefore("//")) && !line.trimStart().startsWith("*") }
            }.map { "${root.name}/${it.name}" }
        }.toSet()
        assertEquals(
            setOf(
                "commonMain/CIRISApiClient.kt", // SessionRetry on every one
                "commonMain/ReasoningStreamClient.kt", "commonMain/FederationEventStream.kt", // sessionToSend(their own address)
                "commonMain/NetworkDiagnostics.kt", // carries none
            ),
            builders.filter { it.startsWith("commonMain") }.toSet(),
        )
        println("Builders on one platform: ${builders.filterNot { it.startsWith("commonMain") }.sorted()}")
    }

    /**
     * Connected to another device, the app shows and does everything there (CSD-084 section 2.0): a function called without an
     * address goes to the device the client asks. Those that stay with the device in the person's hand are named here, with
     * why; a new one that stays has to be added, and says so by that.
     */
    @Test
    fun without_an_address_everything_goes_to_the_device_the_app_is_connected_to() = runTest(timeout = kotlin.time.Duration.parse("10m")) {
        val devices = TwoDevices(StandardTestDispatcher(testScheduler))
        val c = CIRISApiClient(second, "of-the-second", devices.engine)
        val stays = sortedMapOf<String, MutableSet<String>>()
        var there = 0
        for (f in CIRISApiClient::class.declaredMemberFunctions.filter { it.isSuspend && it.visibility != kotlin.reflect.KVisibility.PRIVATE }) {
            if (f.parameters.any { (it.namesADevice() || it.name == "url" || it.name == "canonicalBaseUrl") && !it.isOptional }) continue // its caller says where
            c.updateBaseUrl(second); c.setAccessToken("of-the-second", from = second)
            val args = argumentsFor(f, c) ?: continue
            val before = devices.carried.size
            f.isAccessible = true
            withTimeoutOrNull(120_000) { runCatching { f.callSuspendBy(args) } }
            for (sent in devices.carried.drop(before)) if (sent.url.host.startsWith("second.example")) there++ else stays.getOrPut(f.name) { sortedSetOf() } += sent.url.encodedPath
        }
        val unnamed = stays.filterValues { paths -> paths.any { path -> THIS_DEVICE_ONLY.none { path.startsWith(it) } } }
        assertEquals(emptyMap(), unnamed.toMap(), "these leave the device the app is connected to, and nobody said why")
        assertTrue(there > 150, "$there requests to the device the app is connected to")
        println("WithoutAnAddress: $there there, ${stays.size} functions stay with this device")
    }

    private fun argumentsFor(f: KFunction<*>, on: Any): Map<KParameter, Any?>? = f.parameters.mapNotNull { p ->
        when {
            p.kind == KParameter.Kind.INSTANCE -> p to on
            p.isOptional -> null
            p.name == "outcome" && f.name == "appealRoomItem" -> p to null
            p.name in words && p.type.classifier == String::class -> p to words.getValue(p.name!!)
            else -> p to (runCatching { some(p.type) }.getOrNull() ?: if (p.type.isMarkedNullable) null else return null)
        }
    }.toMap()

    private companion object {
        /** The routes of the device in the person's hand. Those marked `itself` the device answers to nobody but the app on it. */
        val THIS_DEVICE_ONLY = listOf(
            "/v1/setup/", "/v1/trust-root", "/v1/auth/oauth/", "/v1/auth/native/", "/v1/auth/signin-state", // itself
            "/v1/self/add-device", "/v1/accord", // itself, or signed with a key plugged in here
            "/v1/self/identity", "/v1/self/associate", "/v1/self/upgrade-owner", "/v1/self/oauth-link", "/v1/self/login", // the first run
            "/v1/auth/login", "/v1/auth/owner/", "/v1/federation/announce", // the first run's sign-in and statement
            "/v1/auth/remember", // issued here, and good for nothing elsewhere
            "/v1/self/occurrence", "/v1/self/nodes", "/v1/self/roster", // My devices, and the keys (CSD-037, CSD-095, CSD-133)
            "/v1/auth/device", // who may act for you (CSD-055)
            "/v1/mesh/relay", "/v1/identity",
        )
    }
}
