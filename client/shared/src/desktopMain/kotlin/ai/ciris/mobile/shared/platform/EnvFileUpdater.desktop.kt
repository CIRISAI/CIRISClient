package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.config.CIRISConfig
import java.io.File

/**
 * Desktop EnvFileUpdater implementation.
 * Reads/writes .env files in the CIRIS home directory.
 *
 * @param home the CIRIS home to read and write — `CIRIS_HOME`, else `~/ciris`.
 *   Injectable so the token write-through and the refresh-signal handling can
 *   be exercised against a temp directory (CIRISClient#172); production goes
 *   through [createEnvFileUpdater] and never names one.
 */
actual class EnvFileUpdater(home: File? = null) {
    private val cirisHome: File by lazy {
        val dir = home ?: File(
            System.getenv("CIRIS_HOME")
                ?: "${System.getProperty("user.home")}/ciris",  // ~/ciris not ~/.ciris
        )
        dir.also { it.mkdirs() }
    }

    private val envFile: File get() = File(cirisHome, TokenHandshake.ENV_FILE)
    private val configReloadFile: File get() = File(cirisHome, TokenHandshake.CONFIG_RELOAD_SIGNAL_FILE)
    private val tokenRefreshSignalFile: File get() = File(cirisHome, TokenHandshake.TOKEN_REFRESH_REQUEST_FILE)
    private var lastSignalTimestamp: Long = 0

    actual suspend fun updateEnvWithToken(oauthIdToken: String): Result<Boolean> = runCatching {
        val envContent = if (envFile.exists()) envFile.readText() else ""
        val lines = envContent.lines().toMutableList()

        // WRITE THE NAME PYTHON READS. This wrote CIRIS_BILLING_OAUTH_TOKEN,
        // which no Python code has ever read — Android writes
        // CIRIS_BILLING_GOOGLE_ID_TOKEN and iOS writes
        // CIRIS_BILLING_APPLE_ID_TOKEN, and those are the two the agent looks
        // for. So on desktop the refresh handshake ran to completion and
        // achieved nothing: silent re-sign-in, .env rewritten, .config_reload
        // tripped, and the agent re-read the SAME expired token. The hosted
        // proxy authenticates with that token, so it 401'd every call from
        // roughly an hour after setup and never recovered.
        //
        // Desktop sign-in is Google, so it takes the Google name.
        val tokenKey = TokenHandshake.GOOGLE_TOKEN_VAR
        val tokenLine = "$tokenKey=$oauthIdToken"

        val existingIndex = lines.indexOfFirst { it.startsWith("$tokenKey=") }
        if (existingIndex >= 0) {
            lines[existingIndex] = tokenLine
        } else {
            lines.add(tokenLine)
        }

        // Drop the legacy name if this .env still carries one, so a stale
        // value cannot sit next to the fresh token confusing the next reader.
        lines.removeAll { it.startsWith("${TokenHandshake.LEGACY_DESKTOP_TOKEN_VAR}=") }

        envFile.writeText(lines.joinToString("\n"))
        triggerConfigReload()
        true
    }

    actual fun triggerConfigReload() {
        configReloadFile.writeText(System.currentTimeMillis().toString())
    }

    actual suspend fun readRawEnv(): String? =
        if (envFile.exists()) envFile.readText() else null

    actual suspend fun readLlmConfig(): EnvLlmConfig? {
        if (!envFile.exists()) return null

        val envVars = mutableMapOf<String, String>()
        envFile.readLines().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isNotEmpty() && !trimmed.startsWith("#") && trimmed.contains("=")) {
                val (key, value) = trimmed.split("=", limit = 2)
                envVars[key.trim()] = value.trim().removeSurrounding("\"")
            }
        }

        // Read provider from .env or runtime environment variables
        val explicitProvider = envVars["CIRIS_LLM_PROVIDER"]
            ?: envVars["LLM_PROVIDER"]
            ?: System.getenv("CIRIS_LLM_PROVIDER")
            ?: System.getenv("LLM_PROVIDER")

        // Check for mock LLM (env var or .env)
        val isMockLlm = envVars["CIRIS_MOCK_LLM"]?.lowercase() in listOf("true", "1", "yes", "on")
            || System.getenv("CIRIS_MOCK_LLM")?.lowercase() in listOf("true", "1", "yes", "on")

        // Check for API keys (prefer provider-specific, fall back to OPENAI_API_KEY for compatibility)
        val anthropicKey = envVars["ANTHROPIC_API_KEY"]
        val openaiKey = envVars["OPENAI_API_KEY"]
        val apiKey = anthropicKey ?: openaiKey

        // Base URL (check provider-specific first)
        val baseUrl = envVars["ANTHROPIC_BASE_URL"]
            ?: envVars["OPENAI_API_BASE"]
            ?: envVars["OPENAI_BASE_URL"]

        // Model (OPENAI_MODEL is used for all providers in CIRIS)
        val model = envVars["OPENAI_MODEL"]

        // CIRIS's own address, told as on a phone: not any address with "proxy" or "ciris" in it (CSD-010 section 3).
        val isCirisProxy = usesCirisHostedAi(envVars, baseUrl)

        // Determine provider: mock > explicit > detected from key > detected from URL
        val provider = when {
            isMockLlm -> "mockllm"
            explicitProvider != null -> explicitProvider
            !anthropicKey.isNullOrEmpty() -> "anthropic"
            baseUrl?.contains("anthropic") == true -> "anthropic"
            baseUrl?.contains("openai") == true -> "openai"
            baseUrl?.contains("localhost") == true -> "local"
            isCirisProxy -> "ciris"
            baseUrl != null && CIRISConfig.isCirisProxyUrl(baseUrl) -> "other" // turned off, and still not OpenAI's; as on a phone
            else -> "openai" // default
        }

        return EnvLlmConfig(
            provider = provider,
            baseUrl = baseUrl,
            model = model,
            apiKeySet = !apiKey.isNullOrEmpty(),
            isCirisProxy = isCirisProxy
        )
    }

    actual suspend fun deleteEnvFile(): Result<Boolean> = runCatching {
        // The legacy .env in CWD and CWD/ciris/ (Python first_run checks both), then the primary one (~/ciris/.env or
        // CIRIS_HOME/.env). The primary last: one that can't be deleted leaves the settings in use as they were.
        val cwd = File(System.getProperty("user.dir") ?: ".")
        listOf(File(cwd, ".env"), File(cwd, "ciris/.env"), envFile).filter { it.exists() }.forEach { file ->
            // `delete()` says no by its result. A file that is still there means that setup doesn't open.
            if (!file.delete()) error("not deleted: ${file.absolutePath}")
            println("[EnvFileUpdater.desktop] Deleted: ${folderForLog(file.absolutePath)}")
        }
        true
    }

    actual fun checkTokenRefreshSignal(): Boolean {
        if (!tokenRefreshSignalFile.exists()) return false

        return try {
            val signalContent = tokenRefreshSignalFile.readText().trim()
            val signalTimestamp = signalContent.toDoubleOrNull()?.toLong() ?: 0L

            if (signalTimestamp > lastSignalTimestamp) {
                lastSignalTimestamp = signalTimestamp
                tokenRefreshSignalFile.delete()
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    actual suspend fun clearSigningKey(): Result<Boolean> = runCatching {
        // Delete the data directory which contains the encrypted key file and databases
        val dataDir = File(cirisHome, "data")
        if (dataDir.exists()) {
            val deleted = dataDir.deleteRecursively()
            println("[EnvFileUpdater.desktop] Data directory ${if (deleted) "deleted" else "NOT deleted"}: ${folderForLog(dataDir.absolutePath)}")
        }

        // Also try the older path where key might be stored
        val oldKeyFile = File(cirisHome, "agent_signing.ed25519.enc")
        if (oldKeyFile.exists()) {
            val deleted = oldKeyFile.delete()
            println("[EnvFileUpdater.desktop] Old key file ${if (deleted) "deleted" else "NOT deleted"}: ${folderForLog(oldKeyFile.absolutePath)}")
        }

        // Desktop doesn't use hardware keystore, so no keystore deletion needed
        println("[EnvFileUpdater.desktop] Signing key and data cleared successfully")
        true
    }

    /**
     * Clear only the data directory, preserving the signing key.
     * Use this for a "soft reset" that keeps the signing key.
     */
    actual suspend fun clearDataOnly(): Result<Boolean> = runCatching {
        // Clear data directories in all possible locations
        // Python dev mode uses CWD/data/, production uses ~/ciris/data/
        val dataDirs = mutableListOf<File>()

        // Primary: cirisHome/data (~/ciris/data or CIRIS_HOME/data)
        dataDirs.add(File(cirisHome, "data"))

        // Dev mode: Python uses git repo root as CIRIS_HOME
        // Walk up from CWD to find the repo root (contains .git)
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        while (dir != null) {
            if (File(dir, ".git").exists()) {
                val repoData = File(dir, "data")
                if (repoData != dataDirs[0]) {
                    dataDirs.add(repoData)
                    println("[EnvFileUpdater.desktop] Dev mode: found repo root at ${folderForLog(dir.absolutePath)}")
                }
                break
            }
            dir = dir.parentFile
        }

        // Also check for legacy root-level databases in repo root
        if (dir != null) {
            val repoRoot = dir
            val legacyDbs = listOf("ciris_engine.db", "ciris_audit.db", "secrets.db", "audit.db")
            for (dbName in legacyDbs) {
                val legacyDb = File(repoRoot, dbName)
                if (legacyDb.exists()) {
                    val deleted = legacyDb.delete()
                    println("[EnvFileUpdater.desktop] Legacy DB ${if (deleted) "deleted" else "NOT deleted"}: ${folderForLog(legacyDb.absolutePath)}")
                }
                for (suffix in listOf("-wal", "-shm")) {
                    val walFile = File(repoRoot, "$dbName$suffix")
                    if (walFile.exists()) walFile.delete()
                }
            }
        }

        // Files to preserve during soft reset (the signing key and its manifest)
        val preservePatterns = listOf("agent_signing", "agent_manifest")

        for (dataDir in dataDirs) {
            if (dataDir.exists()) {
                // Selectively delete: preserve signing key files, delete everything else
                var deletedCount = 0
                var preservedCount = 0
                dataDir.listFiles()?.forEach { file ->
                    val shouldPreserve = preservePatterns.any { file.name.startsWith(it) }
                    if (shouldPreserve) {
                        preservedCount++
                    } else if (file.isDirectory) {
                        file.deleteRecursively()
                        deletedCount++
                    } else {
                        file.delete()
                        deletedCount++
                    }
                }
                println("[EnvFileUpdater.desktop] Data directory cleaned: ${folderForLog(dataDir.absolutePath)} (deleted=$deletedCount, preserved=$preservedCount)")
            } else {
                println("[EnvFileUpdater.desktop] Data directory does not exist: ${folderForLog(dataDir.absolutePath)}")
            }
        }

        println("[EnvFileUpdater.desktop] Data cleared - signing key preserved")
        true
    }
}

actual fun createEnvFileUpdater(): EnvFileUpdater = EnvFileUpdater()
