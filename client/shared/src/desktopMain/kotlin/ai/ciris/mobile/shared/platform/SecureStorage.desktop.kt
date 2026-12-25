package ai.ciris.mobile.shared.platform

import java.io.File
import java.util.prefs.Preferences
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import java.security.SecureRandom
import java.util.Base64

/**
 * WHERE THE DESKTOP KEEPS ITS SESSION: one Java Preferences node PER CIRIS HOME (CIRISClient#413).
 *
 * Every value used to sit on one user-wide node (`/ai/ciris/mobile/shared/platform`), so two apps on one
 * account shared one `access_token` slot: a test app run with its own `CIRIS_HOME` overwrote the real
 * app's token, and the real app had to sign in again. A home is one install (its node, its `.env`, its
 * data), so the slot is a child node named from the home's canonical path.
 *
 * The old slot is read ONCE, and only by the default home (`~/ciris`, no `CIRIS_HOME`): that is the
 * install every existing user has, and it takes over what the user-wide node held so nobody is signed out
 * by the move. The old keys are then removed. Any other home starts empty: handing it the default home's
 * token would be the same leak in the other direction.
 */
internal object DesktopSecureScope {
    /** The user-wide node every home's node hangs under (and where everything used to be kept). */
    fun root(): Preferences = Preferences.userNodeForPackage(SecureStorage::class.java)

    fun home(): File =
        File(System.getenv("CIRIS_HOME")?.takeIf { it.isNotBlank() } ?: "${System.getProperty("user.home")}/ciris")

    fun defaultHome(): File = File("${System.getProperty("user.home")}/ciris")

    private fun canonical(f: File): String = runCatching { f.canonicalPath }.getOrElse { f.absolutePath }

    fun isDefault(home: File, default: File = defaultHome()): Boolean = canonical(home) == canonical(default)

    /** `home-<first 16 hex of sha256(canonical path)>`: stable for a home, different for every other. */
    fun nodeName(home: File): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(canonical(home).toByteArray(Charsets.UTF_8))
        return "home-" + digest.take(8).joinToString("") { "%02x".format(it) }
    }

    /** This process's home's node. */
    fun node(): Preferences = root().node(nodeName(home()))

    const val MIGRATED = "legacy_slot_read"
}

/**
 * Desktop SecureStorage implementation using Java Preferences with AES encryption.
 * Stores encrypted values in the system preferences, in the node of this CIRIS home ([DesktopSecureScope]).
 */
actual class SecureStorage internal constructor(
    private val home: File,
    private val defaultHome: File,
    private val rootNode: () -> Preferences,
) {
    actual constructor() : this(DesktopSecureScope.home(), DesktopSecureScope.defaultHome(), DesktopSecureScope::root)

    // RESOLVED ON EVERY USE, NOT CACHED. "IllegalStateException: Node has been
    // removed" is java.util.prefs talking, not CIRIS: it is what a Preferences
    // handle throws once removeNode() has been called on it. The Reset wipe
    // removes this exact node (LocalDataWipe.desktop.kt), and logout() then
    // touched the cached handle — so the expected recovery path logged an ERROR,
    // and because that throw skipped logout's completion callback, the restart
    // after a successful wipe never ran (CIRISClient#56). A fresh
    // userNodeForPackage() returns the live node while it exists and a new one
    // after it was removed, so every operation here is wipe-safe.
    private val prefs: Preferences
        get() {
            val root = rootNode()
            val scoped = root.node(DesktopSecureScope.nodeName(home))
            takeOverLegacySlot(root, scoped)
            return scoped
        }

    /**
     * The one read of the user-wide slot (CIRISClient#413), by the default home only: its keys move into
     * this home's node and leave the old one. Marked done either way, so a value an older build writes
     * there later is never picked up, by this home or any other.
     */
    private fun takeOverLegacySlot(root: Preferences, scoped: Preferences) {
        if (scoped.getBoolean(DesktopSecureScope.MIGRATED, false)) return
        runCatching {
            if (DesktopSecureScope.isDefault(home, defaultHome)) {
                for (key in root.keys()) {
                    val value = root.get(key, null) ?: continue
                    if (scoped.get(key, null) == null) scoped.put(key, value)
                    root.remove(key)
                }
                root.flush()
            }
            scoped.putBoolean(DesktopSecureScope.MIGRATED, true)
            scoped.flush()
        }
    }
    private val secretKey: SecretKeySpec by lazy { deriveKey() }

    private fun deriveKey(): SecretKeySpec {
        // Use machine-specific key derivation
        val machineId = System.getProperty("user.name") + System.getProperty("os.name")
        val salt = "CIRISDesktopSalt".toByteArray()
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(machineId.toCharArray(), salt, 65536, 256)
        val key = factory.generateSecret(spec).encoded
        return SecretKeySpec(key, "AES")
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        val iv = ByteArray(16)
        SecureRandom().nextBytes(iv)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, IvParameterSpec(iv))
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val combined = iv + encrypted
        return Base64.getEncoder().encodeToString(combined)
    }

    private fun decrypt(value: String): String {
        val combined = Base64.getDecoder().decode(value)
        val iv = combined.sliceArray(0 until 16)
        val encrypted = combined.sliceArray(16 until combined.size)
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey, IvParameterSpec(iv))
        return String(cipher.doFinal(encrypted), Charsets.UTF_8)
    }

    private val envFile: File by lazy { File(home, ".env") }

    private fun readEnvVars(): MutableMap<String, String> {
        val envVars = mutableMapOf<String, String>()
        if (envFile.exists()) {
            envFile.readLines().forEach { line ->
                val trimmed = line.trim()
                if (trimmed.isNotEmpty() && !trimmed.startsWith("#") && trimmed.contains("=")) {
                    val (k, v) = trimmed.split("=", limit = 2)
                    envVars[k.trim()] = v.trim().removeSurrounding("\"")
                }
            }
        }
        return envVars
    }

    private fun getEnvKeyName(provider: String): String = when (provider.lowercase()) {
        "anthropic" -> "ANTHROPIC_API_KEY"
        "google" -> "GOOGLE_API_KEY"
        // Every other provider: the AI assistant keeps one line for all of them.
        else -> "OPENAI_API_KEY"
    }

    /**
     * Whether the key line of .env is [provider]'s. OPENAI_API_KEY holds the key of whichever provider the AI assistant is set
     * to, so it is that one's and no other's (CIRISClient#744). Which one that is, is told as the assistant tells it
     * (`routes/setup/config.py`, `_detect_llm_provider`).
     */
    private fun envKeyBelongsTo(provider: String, env: Map<String, String>): Boolean {
        if (getEnvKeyName(provider) != "OPENAI_API_KEY") return true
        fun named(id: String) = if (id == "openai_compatible") "other" else id
        val said = (env["CIRIS_LLM_PROVIDER"]?.ifEmpty { null } ?: env["LLM_PROVIDER"])?.lowercase().orEmpty()
        val base = env["OPENAI_API_BASE"].orEmpty()
        val holds = when {
            said.isNotEmpty() -> said
            base.isEmpty() || "api.openai.com" in base -> "openai"
            else -> listOf("openrouter.ai" to "openrouter", "groq.com" to "groq", "together." to "together", "mistral.ai" to "mistral",
                "deepseek.com" to "deepseek", "cohere" to "cohere", "deepinfra.com" to "deepinfra", "api.x.ai" to "xai",
                "localhost" to "local", "127.0.0.1" to "local").firstOrNull { it.first in base }?.second ?: "other"
        }
        return named(holds) == named(provider.lowercase())
    }

    actual suspend fun saveApiKey(key: String, value: String): Result<Unit> = runCatching {
        // Save to Java Preferences (cache)
        val node = prefs
        node.put("apikey_$key", encrypt(value))
        node.flush()

        // Save to .env file (source of truth)
        val envKeyName = getEnvKeyName(key)
        // A file that is set to another provider is not this key's: beside that one's address it would go there.
        if (!envKeyBelongsTo(key, readEnvVars())) return@runCatching

        // Rebuild .env file preserving comments and order
        val lines = if (envFile.exists()) envFile.readLines().toMutableList() else mutableListOf()
        var found = false
        for (i in lines.indices) {
            val trimmed = lines[i].trim()
            if (trimmed.startsWith("$envKeyName=")) {
                lines[i] = "$envKeyName=\"$value\""
                found = true
                break
            }
        }
        if (!found) {
            lines.add("$envKeyName=\"$value\"")
        }
        envFile.parentFile?.mkdirs()
        envFile.writeText(lines.joinToString("\n"))
    }

    actual suspend fun getApiKey(key: String): Result<String?> = runCatching {
        // Read from .env file (source of truth)
        val envVars = readEnvVars()
        val envKeyName = getEnvKeyName(key)
        val envValue = envVars[envKeyName]
        if (!envValue.isNullOrEmpty() && envKeyBelongsTo(key, envVars)) {
            return@runCatching envValue
        }

        // Fall back to Java Preferences (legacy/cache)
        prefs.get("apikey_$key", null)?.let { decrypt(it) }
    }

    actual suspend fun saveAccessToken(token: String): Result<Unit> = runCatching {
        val node = prefs
        node.put("access_token", encrypt(token))
        node.flush()
    }

    actual suspend fun getAccessToken(): Result<String?> = runCatching {
        prefs.get("access_token", null)?.let { decrypt(it) }
    }

    actual suspend fun deleteAccessToken(): Result<Unit> = runCatching {
        val node = prefs
        node.remove("access_token")
        node.flush()
    }

    actual suspend fun save(key: String, value: String): Result<Unit> = runCatching {
        val node = prefs
        node.put(key, encrypt(value))
        node.flush()
    }

    actual suspend fun get(key: String): Result<String?> = runCatching {
        prefs.get(key, null)?.let { decrypt(it) }
    }

    actual suspend fun delete(key: String): Result<Unit> = runCatching {
        val node = prefs
        node.remove(key)
        node.flush()
    }

    actual suspend fun clear(): Result<Unit> = runCatching {
        val node = prefs
        node.clear()
        // Cleared is not "never migrated": the old slot stays read.
        node.putBoolean(DesktopSecureScope.MIGRATED, true)
        node.flush()
    }
}

actual fun createSecureStorage(): SecureStorage = SecureStorage()
