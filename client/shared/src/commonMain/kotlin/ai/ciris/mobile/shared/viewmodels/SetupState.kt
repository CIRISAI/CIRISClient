package ai.ciris.mobile.shared.viewmodels

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/*
 * Types shared by first run and the screens around it. The wizard's own model is in SetupChanges.kt (the
 * answers), SetupSteps.kt (which steps, what each needs) and SetupApply.kt (the one place it writes).
 */

/**
 * The names a CIRIS ID must not take, kept for [ai.ciris.mobile.shared.ui.screens.AddFederationIdScreen].
 * The wizard's own check is [GENERIC_NAMES].
 */
object FederationIdentitySetupState {
    val REJECTED_GENERIC_LABELS: Set<String> get() = GENERIC_NAMES
}

/**
 * Should the client still hold the post-setup "the node is restarting" state? Only while there is no
 * session: a session proves the backend came back and the owner can talk to it (CIRISClient#46).
 */
fun shouldHoldForReconfigure(reconfiguring: Boolean, hasSession: Boolean): Boolean =
    reconfiguring && !hasSession


/**
 * Supported language for the PREFERENCES step.
 * Mirrors localization/manifest.json (29 languages).
 * ISO 639-1 codes with native names for display.
 */
data class SupportedLanguage(
    val code: String,        // ISO 639-1 code (e.g., "en", "am")
    val nativeName: String,  // Name in native script (e.g., "English", "አማርኛ")
    val englishName: String  // Name in English for accessibility
)

/**
 * Available languages for selection in the PREFERENCES step.
 * Sorted alphabetically by English name for consistent, culturally-neutral ordering.
 * Matches localization/manifest.json.
 */
val SUPPORTED_LANGUAGES = listOf(
    SupportedLanguage("am", "አማርኛ", "Amharic"),
    SupportedLanguage("ar", "العربية", "Arabic"),
    SupportedLanguage("bn", "বাংলা", "Bengali"),
    SupportedLanguage("my", "မြန်မာ", "Burmese"),
    SupportedLanguage("zh", "中文", "Chinese"),
    SupportedLanguage("en", "English", "English"),
    SupportedLanguage("fr", "Français", "French"),
    SupportedLanguage("de", "Deutsch", "German"),
    SupportedLanguage("ha", "Hausa", "Hausa"),
    SupportedLanguage("hi", "हिन्दी", "Hindi"),
    SupportedLanguage("id", "Bahasa Indonesia", "Indonesian"),
    SupportedLanguage("it", "Italiano", "Italian"),
    SupportedLanguage("ja", "日本語", "Japanese"),
    SupportedLanguage("ko", "한국어", "Korean"),
    SupportedLanguage("mr", "मराठी", "Marathi"),
    SupportedLanguage("fa", "فارسی", "Persian"),
    SupportedLanguage("pt", "Português", "Portuguese"),
    SupportedLanguage("pa", "ਪੰਜਾਬੀ", "Punjabi"),
    SupportedLanguage("ru", "Русский", "Russian"),
    SupportedLanguage("es", "Español", "Spanish"),
    SupportedLanguage("sw", "Kiswahili", "Swahili"),
    SupportedLanguage("ta", "தமிழ்", "Tamil"),
    SupportedLanguage("te", "తెలుగు", "Telugu"),
    SupportedLanguage("th", "ไทย", "Thai"),
    SupportedLanguage("tr", "Türkçe", "Turkish"),
    SupportedLanguage("uk", "Українська", "Ukrainian"),
    SupportedLanguage("ur", "اردو", "Urdu"),
    SupportedLanguage("vi", "Tiếng Việt", "Vietnamese"),
    SupportedLanguage("yo", "Yorùbá", "Yoruba")
)

/**
 * Supported currency for display and conversion.
 * Uses ISO 4217 codes.
 */
data class SupportedCurrency(
    val code: String,        // ISO 4217 code (e.g., "USD", "EUR")
    val symbol: String,      // Currency symbol (e.g., "$", "€")
    val name: String,        // English name (e.g., "US Dollar")
    val nativeName: String,  // Native/local name
    val decimals: Int = 2    // Decimal places for display
)

/**
 * Available currencies for wallet display conversion.
 * Sorted by common usage. USDC is the native wallet currency.
 * Exchange rates are fetched at runtime from CurrencyManager.
 */
val SUPPORTED_CURRENCIES = listOf(
    // Native crypto
    SupportedCurrency("USDC", "$", "USDC", "USD Coin", 2),
    // Major fiat
    SupportedCurrency("USD", "$", "US Dollar", "US Dollar", 2),
    SupportedCurrency("EUR", "€", "Euro", "Euro", 2),
    SupportedCurrency("GBP", "£", "British Pound", "Pound Sterling", 2),
    SupportedCurrency("JPY", "¥", "Japanese Yen", "円", 0),
    SupportedCurrency("CNY", "¥", "Chinese Yuan", "人民币", 2),
    // Regional
    SupportedCurrency("ETB", "Br", "Ethiopian Birr", "ብር", 2),
    SupportedCurrency("INR", "₹", "Indian Rupee", "रुपया", 2),
    SupportedCurrency("KRW", "₩", "South Korean Won", "원", 0),
    SupportedCurrency("BRL", "R$", "Brazilian Real", "Real", 2),
    SupportedCurrency("MXN", "$", "Mexican Peso", "Peso Mexicano", 2),
    SupportedCurrency("RUB", "₽", "Russian Ruble", "Рубль", 2),
    SupportedCurrency("TRY", "₺", "Turkish Lira", "Türk Lirası", 2),
    SupportedCurrency("ZAR", "R", "South African Rand", "Rand", 2),
    SupportedCurrency("NGN", "₦", "Nigerian Naira", "Naira", 2),
    SupportedCurrency("KES", "KSh", "Kenyan Shilling", "Shilingi", 2),
    // Crypto
    SupportedCurrency("BTC", "₿", "Bitcoin", "Bitcoin", 8),
    SupportedCurrency("ETH", "Ξ", "Ethereum", "Ethereum", 6)
)

/**
 * Location search result from GeoNames database.
 * Used for typeahead autocomplete in the PREFERENCES step.
 */
data class LocationSearchResult(
    val city: String,
    val region: String?,
    val country: String,
    val countryCode: String,
    val latitude: Double,
    val longitude: Double,
    val population: Int,
    val timezone: String?,
    val displayName: String  // Pre-formatted "City, Region, Country"
)


/**
 * State for the UNDER-18 STEWARDSHIP request (CIRIS Constitution 0.5.1 §2580 —
 * the minor-stewardship rule).
 *
 * When the founder self-declares the `minor` age band they MUST NOT self-claim
 * ownership; instead the wizard produces a **stewardship request** the minor
 * hands to an over-18 adult. The adult's signature on a live
 * `delegates_to(adult-user → minor-user)` (CC 2.4.1) IS the agreement to be the
 * accountable responsible party (CC 0.5.1 §2580). Until a live adult steward
 * accepts, the minor's account is **fail-secure**: it cannot operate. If the
 * steward is ever withdrawn/superseded-without-replacement the account pauses
 * until re-stewarded — identical posture to a steward-less node/agent.
 *
 * The app holds NO keys. This state only tracks the hand-off artifact (a claim
 * URL + PIN, mirroring the delegation-offer shape) and the in-flight/result of
 * generating it. The adult ACCEPTS out-of-band on their own device/session.
 */
@Serializable
data class MinorStewardshipState(
    val inProgress: Boolean = false,
    /** True once a hand-off stewardship request artifact has been generated. */
    val requested: Boolean = false,
    /** The claim URL the minor hands to their adult steward (the adult opens it
     *  on their own device to ACCEPT and sign `delegates_to(adult → minor)`). */
    val requestUrl: String? = null,
    /** The short human-handover PIN the adult enters to accept stewardship. */
    val requestPin: String? = null,
    /** Seconds until the request PIN expires. */
    val expiresIn: Long = 0,
    /** True once a live adult steward has accepted (account unlocked). Stays
     *  false through the wizard — acceptance happens out-of-band — so the
     *  account remains fail-secure until the steward signs. */
    val stewardAccepted: Boolean = false,
    /**
     * The node cannot take a steward request yet (edition 2: 0.6 pending, CIRISServer). Nothing was
     * sent, and the account stays paused, as it does until a steward accepts. Not an error.
     */
    val notAvailableHere: Boolean = false,
    /** The edition could not be read, so nothing was sent; "Try again" reads it again. */
    val editionUnread: Boolean = false,
    val error: String? = null,
)


/** How a step asked of the node ended. */
@Serializable
enum class StepOutcomeKind {
    /** Not asked (not chosen, or not reached). */
    NONE,
    DONE,
    /** The node answered and said no; [StepOutcome.reasonId] is its reason id when it named one. */
    REFUSED,
    /** The call did not complete (network, timeout, no session), or the node's answer was unreadable. */
    FAILED,
    /** The node does not take this write yet (a bare 404, or an edition known not to). Not a refusal. */
    NOT_SERVED,
}

/**
 * One step's outcome. [reasonId] is the node's id for a refusal, or the client's
 * own id (`setup.no_owner_session`, `setup.step_timed_out`) for a step it never
 * sent. It is an id, never a sentence, and never carries the answer that was sent
 * (the age band, the PIN): the log and the screen say that a write happened and how
 * it ended.
 */
@Serializable
data class StepOutcome(
    val kind: StepOutcomeKind = StepOutcomeKind.NONE,
    val reasonId: String? = null,
    val status: Int? = null,
) {
    val needsNote: Boolean
        get() = kind == StepOutcomeKind.REFUSED || kind == StepOutcomeKind.FAILED || kind == StepOutcomeKind.NOT_SERVED
}

/** Where POST /v1/setup/complete stands on the agent build. */
@Serializable
enum class SetupCompletePhase {
    NOT_ASKED,
    ASKING,
    DONE,
    /** 409 with a reason that can pass: the node has not read the owner's standing yet. The client asks again, bounded and visible. */
    WAITING_FOR_OWNER_STANDING,
    /** The wait ran out its window (a few minutes). A line and a "Check again" press, not a failure. */
    WAITING_STOPPED,
    /** 409 `owner_standing_unavailable` / `no_node` with `checked: false`: asking again can never succeed. */
    UNAVAILABLE,
    /** A declined or under-18 setup the agent refuses over an unowned node: no claim is offered, an adult must accept. */
    NEEDS_STEWARD,
    /** 423 with a kind other than `stopped_by_owner` (paused, halted, setup_incomplete): held, no re-send. */
    HELD,
    /** 409 `node_unclaimed`: the node has no owner at all. */
    NODE_UNCLAIMED,
    /** 423 `stopped_by_owner`: the owner's stop stands. */
    STOPPED_BY_OWNER,
    /** Anything else (an unnamed refusal, or a re-read that says setup is still required). NEVER re-sent: the completion may have gone (CIRISAgent#1193). */
    FAILED,
    /** No answer (or a 5xx): whether the agent applied it is not known, and `GET /v1/setup/status` is being read, or could not be. */
    NOT_KNOWN,
}

@Serializable
data class SetupCompleteOutcome(
    val phase: SetupCompletePhase = SetupCompletePhase.NOT_ASKED,
    /** The node's or agent's reason token for the 409 (`owner_standing_unreadable`, a node token), or null. */
    val reasonId: String? = null,
    /** How many times the request has been sent in this run (visible progress while waiting). */
    val asks: Int = 0,
)

/**
 * The first run's two paths: a NEW CIRIS ID, or this device added to an EXISTING one ("Already use CIRIS on
 * another device?", a secondary link on step 1). A live add-device request locks the path until it is cancelled.
 */
@Serializable
enum class IdentityPath { NEW, EXISTING }


/** Can this node add a device at all? Learned from `GET /v1/setup/add-device`. */
@Serializable
enum class AddDeviceAvailability {
    /** Not asked yet. The choice is offered; sending the request is the real test. */
    UNKNOWN,
    /** The node answered the route. */
    AVAILABLE,
}

/**
 * Where THIS device's request stands, as the wizard renders it. The server's
 * states (`requested | approved | applied | denied | expired | failed`) plus the
 * client's own: [SENDING] (the POST is in flight), [REFUSED] (the POST was
 * refused, by id) and [INTERRUPTED] (the node answers `idle` for a request this
 * wizard had sent: the node restarted before the other device answered, and an
 * unapproved request does not survive a restart; only a VERIFIED approval does,
 * `src/add_device.rs:692-713`).
 */
@Serializable
enum class AddDevicePhase {
    IDLE, SENDING, REQUESTED, APPROVED, APPLIED, DENIED, EXPIRED, FAILED, REFUSED, INTERRUPTED,

    /**
     * `add_device.unreachable` (502) while the other device's link comes up:
     * it can last 2+ minutes when this device boots a few minutes after the
     * owner's (CIRISServer#792). The wizard re-sends every ~10 s for ~5 min,
     * saying so, with Cancel available; then the refusal and a manual Retry.
     */
    RETRYING,

    /**
     * The request was sent and NO ANSWER came back: it is not known whether it
     * reached the node. Not a refusal. The wizard asks the node where the request
     * stands (GET) and the read decides what is drawn.
     */
    UNSURE;

    /** The request is out and alive: the rest of the wizard may run while the other device answers. */
    val inFlight: Boolean get() = this == REQUESTED || this == APPROVED || this == APPLIED

    /** Over, and not approved: the only way on is a new request (fresh keys on the node). */
    val needsNewRequest: Boolean get() = this == DENIED || this == EXPIRED || this == FAILED || this == INTERRUPTED
}

/**
 * The add-device path's state (CSD-093). Holds nothing secret: the match code
 * is shown on both screens by design, and the claim PIN never enters it.
 */
@Serializable
data class AddDeviceSetupState(
    val availability: AddDeviceAvailability = AddDeviceAvailability.UNKNOWN,
    /** The fedID as typed, pasted or scanned (QR text, long form or short form). The node resolves it. */
    val contact: String = "",
    val phase: AddDevicePhase = AddDevicePhase.IDLE,
    /** The digits both screens show (edge's pairing code; nothing assumes how many). */
    val matchCode: String? = null,
    /** The words both screens show beside the digits. */
    val matchWords: List<String> = emptyList(),
    /** The node's own state word (`dialling`, `waiting_for_owner`, `seating`, ...), for the line and for Cancel. */
    val serverState: String? = null,
    /** Whether this device's node became the person's: `bound`, `already_owned`, `owned_by_another`, `refused`. */
    val nodeOwner: String? = null,
    val nodeOwnerReasonId: String? = null,
    /** `waiting`, `collected` or `unavailable`: the node's word on this device's owner session. Never the pickup. */
    val session: String? = null,
    /** The identity being joined, once the approval verified. */
    val ownerKeyId: String? = null,
    /** The node's `detail` for `failed`, or its English for a refusal. */
    val detail: String? = null,
    /** The refusal's id (`add_device.*`), when [phase] is [AddDevicePhase.REFUSED]. */
    val refusalReasonId: String? = null,
    val refusalStatus: Int? = null,
    /** The "Cancel this request" confirm is up. */
    val confirmingCancel: Boolean = false,
    /** `DELETE /v1/setup/add-device` is in flight. */
    val cancelling: Boolean = false,
    /** How the last cancel ended, for the line shown after it. */
    val cancelOutcome: AddDeviceCancelOutcome? = null,
    /** The node's English when a cancel was refused for another reason (the request stays live). */
    val cancelError: String? = null,
    /** The cancel got no answer: it is not known whether the request was withdrawn. The wizard re-reads. */
    val cancelUnsure: Boolean = false,
    /** The re-read after a cancel with no answer found the join still live: the cancel did not land. */
    val cancelStillLive: Boolean = false,
) {
    /**
     * A request is live (being sent, waiting, approved and held, or applied),
     * so the first question is LOCKED: switching to a new CIRIS ID now would
     * mint and self-claim a SECOND identity over a live join (Codex, PR #189).
     * The way out is "Cancel this request", which unlocks it — except once
     * `applied`, when this node already belongs to the existing identity.
     */
    val pathLocked: Boolean
        get() = phase == AddDevicePhase.SENDING || phase == AddDevicePhase.RETRYING || phase == AddDevicePhase.UNSURE || phase.inFlight

    /** Cancel is offered while a request is live and not yet applied, while re-sending to an unreachable device, and while it is not known whether it got there. */
    val cancellable: Boolean
        // Not once the other device has confirmed (`seating`): cancel stops only this side and the person's rows
        // are already on the other (CSD-093).
        get() = (phase == AddDevicePhase.REQUESTED && serverState != "seating") || phase == AddDevicePhase.RETRYING || phase == AddDevicePhase.UNSURE
}

/** How "Cancel this request" ended. */
@Serializable
enum class AddDeviceCancelOutcome {
    /** `DELETE /v1/setup/add-device` answered 200: the other device was told to drop (or undo) it. */
    WITHDRAWN,
    /** A node at 0.5.231 or older has no DELETE (bare 404/405): forgotten here only. */
    LOCAL_ONLY,
    /** 409 `add_device.already_owned`: the claim was already applied, so there was nothing to cancel. */
    ALREADY_APPLIED,
    /** Re-sending to an unreachable device was stopped; no request had reached it. */
    STOPPED_RETRYING,
}


/**
 * Result of LLM validation test.
 * Source: POST /v1/setup/validate-llm
 */
@Serializable
data class LlmValidationResult(
    val valid: Boolean,
    val message: String,
    val error: String? = null
)

/**
 * Model info from provider's live API.
 * Source: POST /v1/setup/list-models
 */
@Serializable
data class ModelInfo(
    val id: String,
    val displayName: String,
    val cirisCompatible: Boolean = false,
    val cirisRecommended: Boolean = false,
    val contextWindow: Int? = null
)

/**
 * Discovered local LLM server from network discovery.
 * Source: POST /v1/setup/discover-local-llm
 */
@Serializable
data class DiscoveredLlmServer(
    /** Unique server ID (ip_port format) */
    val id: String,
    /** Display label (e.g., "jetson.local:8080 (Gemma 4)") */
    val label: String,
    /** Server URL (http://ip:port) */
    val url: String,
    /** Server type: ollama, llama_cpp, vllm, lmstudio, localai, openai_compatible */
    @SerialName("server_type")
    val serverType: String,
    /** Number of models available */
    @SerialName("model_count")
    val modelCount: Int = 0,
    /** Model names available on server */
    val models: List<String> = emptyList()
)

/**
 * Result of starting a local LLM server.
 * Source: POST /v1/setup/start-local-server
 */
@Serializable
data class StartLocalServerResult(
    /** Whether the server was started successfully */
    val success: Boolean,
    /** Human-readable message explaining the result */
    val message: String,
    /** Server URL if started (http://127.0.0.1:port) */
    @SerialName("server_url")
    val serverUrl: String? = null,
    /** Server type that was started: llama_cpp, ollama */
    @SerialName("server_type")
    val serverType: String? = null,
    /** Model being loaded */
    val model: String? = null,
    /** Process ID of the server */
    val pid: Int? = null,
    /** Estimated seconds until server is ready to accept requests */
    @SerialName("estimated_ready_seconds")
    val estimatedReadySeconds: Int = 60,
    /** Whether the model needs to be downloaded first */
    @SerialName("requires_download")
    val requiresDownload: Boolean = false,
    /** Human-readable download size (e.g., "~2.5 GB") */
    @SerialName("download_size")
    val downloadSize: String? = null
)

/**
 * Result of setup completion.
 * Source: POST /v1/setup/complete
 */
@Serializable
data class SetupCompletionResult(
    val success: Boolean,
    val message: String,
    val agentId: String? = null,
    val adminUserId: String? = null,
    val error: String? = null,
    /** HTTP status of a refusal, when the agent answered one. */
    val status: Int? = null,
    /**
     * The agent's named refusal: `owner_not_verifiable` | `node_unclaimed` (409,
     * body `error`) or `stopped_by_owner` (423, `detail.kind`). Null for success
     * and for anything the client has no name for. Provisional (CIRISAgent 0.6
     * branch, unverified).
     */
    val refusal: String? = null,
    /** The 409's `reason`: a node token passed through, or `owner_standing_unreadable` | `owner_standing_unavailable` | `no_node`. Never the `message` (logs only). */
    val refusalReason: String? = null,
    /** The 409's `checked`: false when the agent supplied the reason because the node was not asked. */
    val refusalChecked: Boolean? = null,
    /**
     * The 200 data's `trace_capture_not_applied` (0.6 agent, provisional): the person
     * asked for traces and the node's `traces.capture` switch is not on. Its presence is
     * the cue to write the node row after the claim; null on 0.5.x and when the switch
     * is already on.
     */
    val traceCaptureNotApplied: ai.ciris.mobile.shared.api.CaptureNotApplied? = null,
)

/**
 * The agent's `default.yaml`, whose name is Ally. Ally is the strong default for
 * a personal install; there is no `ally` template id, and sending one would
 * write a template that does not exist into the agent's config.
 */
const val DEFAULT_TEMPLATE_ID = "default"

/** The chooser's order: Ally first, the rest as the agent listed them. */
fun templatesDefaultFirst(templates: List<AgentTemplateInfo>): List<AgentTemplateInfo> =
    templates.sortedBy { it.id != DEFAULT_TEMPLATE_ID }

/**
 * Agent template info for display in setup wizard.
 * Source: GET /v1/setup/templates
 */
@Serializable
data class AgentTemplateInfo(
    val id: String,
    val name: String,
    val description: String,
    // Book VI stewardship tier, 1-5 (higher = more oversight). REQUIRED on the
    // agent's AgentTemplate (routes/setup/models.py:44) and dropped by the
    // mapping until the setup review; the picker shows it.
    val stewardship_tier: Int? = null,
)

/**
 * CIRISVerify status response for Trust and Security card.
 * Source: GET /v1/setup/verify-status
 *
 * CIRISVerify is REQUIRED for CIRIS 2.0+ agents. Without it, agents cannot
 * operate as they need cryptographic identity verification.
 */
@Serializable
data class VerifyStatusResponse(
    /** Whether CIRISVerify library is loaded */
    val loaded: Boolean,
    /** CIRISVerify version if loaded */
    val version: String? = null,
    /** CIRIS Agent version */
    @SerialName("agent_version")
    val agentVersion: String? = null,
    /** Hardware security type (TPM_2_0, SECURE_ENCLAVE, SOFTWARE_ONLY, etc.) */
    @SerialName("hardware_type")
    val hardwareType: String? = null,
    /** Key status: 'none', 'ephemeral', 'portal_pending', 'portal_active' */
    @SerialName("key_status")
    val keyStatus: String = "none",
    /** Portal-issued key ID if activated */
    @SerialName("key_id")
    val keyId: String? = null,
    /** Attestation: 'not_attempted', 'pending', 'verified', 'failed' */
    @SerialName("attestation_status")
    val attestationStatus: String = "not_attempted",
    /** Error message if verify failed to load */
    val error: String? = null,
    /** Detailed diagnostic info for troubleshooting */
    @SerialName("diagnostic_info")
    val diagnosticInfo: String? = null,
    /** Trust and security disclaimer text */
    val disclaimer: String = "CIRISVerify provides cryptographic attestation of agent identity.",

    // === Attestation Level Checks ===
    /** CIRIS DNS connectivity (US) */
    @SerialName("dns_us_ok")
    val dnsUsOk: Boolean = false,
    /** CIRIS DNS connectivity (EU) */
    @SerialName("dns_eu_ok")
    val dnsEuOk: Boolean = false,
    /** CIRIS HTTPS connectivity (US) */
    @SerialName("https_us_ok")
    val httpsUsOk: Boolean = false,
    /** CIRIS HTTPS connectivity (EU) */
    @SerialName("https_eu_ok")
    val httpsEuOk: Boolean = false,
    /** CIRISVerify binary loaded and functional */
    @SerialName("binary_ok")
    val binaryOk: Boolean = false,
    /** File integrity verified */
    @SerialName("file_integrity_ok")
    val fileIntegrityOk: Boolean = false,
    /** Signing key registered with Portal/Registry */
    @SerialName("registry_ok")
    val registryOk: Boolean = false,
    /** Audit trail intact */
    @SerialName("audit_ok")
    val auditOk: Boolean = false,
    /** Environment (.env) properly configured */
    @SerialName("env_ok")
    val envOk: Boolean = false,
    /** Google Play Integrity verification passed */
    @SerialName("play_integrity_ok")
    val playIntegrityOk: Boolean = false,
    /** Play Integrity verdict (MEETS_STRONG_INTEGRITY, etc.) */
    @SerialName("play_integrity_verdict")
    val playIntegrityVerdict: String? = null,
    /** Maximum attestation level achieved (0-5) */
    @SerialName("max_level")
    val maxLevel: Int = 0,
    /** True if waiting for device attestation (Play Integrity/App Attest) */
    @SerialName("level_pending")
    val levelPending: Boolean = false,
    /** Attestation mode: 'full' or 'partial' */
    @SerialName("attestation_mode")
    val attestationMode: String = "partial",
    /** Per-check details with ok/label/level */
    val checks: Map<String, CheckDetail>? = null,
    /** Full attestation details from CIRISVerify */
    val details: Map<String, kotlinx.serialization.json.JsonElement>? = null,
    /** Platform OS from attestation */
    @SerialName("platform_os")
    val platformOs: String? = null,
    /** Platform architecture */
    @SerialName("platform_arch")
    val platformArch: String? = null,
    /** Total files in registry manifest */
    @SerialName("total_files")
    val totalFiles: Int? = null,
    /** Number of files checked for integrity */
    @SerialName("files_checked")
    val filesChecked: Int? = null,
    /** Number of files that passed integrity */
    @SerialName("files_passed")
    val filesPassed: Int? = null,
    /** Number of files that failed integrity */
    @SerialName("files_failed")
    val filesFailed: Int? = null,
    /** Reason for integrity failure if any */
    @SerialName("integrity_failure_reason")
    val integrityFailureReason: String? = null,

    // === v0.6.0 Fields ===
    /** Function integrity: verified, tampered, unavailable:{reason}, signature_invalid, not_found, pending */
    @SerialName("function_integrity")
    val functionIntegrity: String? = null,
    /** Per-source error details: {source: {category: str, details: str}} */
    @SerialName("source_errors")
    val sourceErrors: Map<String, SourceErrorDetail>? = null,

    // === v0.7.0 Fields - Enhanced verification details ===
    /** Ed25519 public key fingerprint (SHA-256 hex) */
    @SerialName("ed25519_fingerprint")
    val ed25519Fingerprint: String? = null,
    /** Key storage mode: SOFTWARE, HARDWARE_BACKED, or specific provider */
    @SerialName("key_storage_mode")
    val keyStorageMode: String? = null,
    /** Whether the key is hardware-backed (Secure Enclave/Keystore) */
    @SerialName("hardware_backed")
    val hardwareBacked: Boolean = false,
    /** Target triple being checked against registry (e.g., aarch64-linux-android) */
    @SerialName("target_triple")
    val targetTriple: String? = null,
    /** Binary self-check status: verified, mismatch, not_found, unavailable:{reason} */
    @SerialName("binary_self_check")
    val binarySelfCheck: String? = null,
    /** Binary hash computed locally */
    @SerialName("binary_hash")
    val binaryHash: String? = null,
    /** Expected binary hash from registry */
    @SerialName("expected_binary_hash")
    val expectedBinaryHash: String? = null,
    /** Function self-check status: verified, mismatch, not_found, unavailable:{reason} */
    @SerialName("function_self_check")
    val functionSelfCheck: String? = null,
    /** Number of functions verified */
    @SerialName("functions_checked")
    val functionsChecked: Int? = null,
    /** Number of functions that passed verification */
    @SerialName("functions_passed")
    val functionsPassed: Int? = null,
    /** Registry key verification status */
    @SerialName("registry_key_status")
    val registryKeyStatus: String? = null,
    // v0.8.1: Python integrity for mobile
    /** Python module integrity verified */
    @SerialName("python_integrity_ok")
    val pythonIntegrityOk: Boolean = false,
    /** Number of Python modules checked */
    @SerialName("python_modules_checked")
    val pythonModulesChecked: Int? = null,
    /** Number of Python modules that passed */
    @SerialName("python_modules_passed")
    val pythonModulesPassed: Int? = null,
    /** Total hash of all Python modules */
    @SerialName("python_total_hash")
    val pythonTotalHash: String? = null,
    /** Whether Python total hash matches expected */
    @SerialName("python_hash_valid")
    val pythonHashValid: Boolean = false,

    // v0.8.4: Detail lists for UI
    /** Number of manifest files not on device */
    @SerialName("files_missing_count")
    val filesMissingCount: Int? = null,
    /** List of missing files (max 50) */
    @SerialName("files_missing_list")
    val filesMissingList: List<String>? = null,
    /** List of files that failed hash check (max 50) */
    @SerialName("files_failed_list")
    val filesFailedList: List<String>? = null,
    /** List of unexpected files (max 50) */
    @SerialName("files_unexpected_list")
    val filesUnexpectedList: List<String>? = null,
    /** List of functions that failed verification (max 50) */
    @SerialName("functions_failed_list")
    val functionsFailedList: List<String>? = null,

    // v0.8.6: Mobile exclusion tracking (discord, reddit, cli, etc. not bundled in APK)
    /** Number of files excluded from mobile (server-only adapters) */
    @SerialName("mobile_excluded_count")
    val mobileExcludedCount: Int? = null,
    /** List of mobile-excluded files (max 50) */
    @SerialName("mobile_excluded_list")
    val mobileExcludedList: List<String>? = null,

    // v0.8.6+: Per-file results for deconflicted integrity display
    /** Per-file status map (path → passed/failed/missing/unreadable) */
    @SerialName("per_file_results")
    val perFileResults: Map<String, String>? = null,

    // v0.8.5: Registry sources agreement
    /** Number of registry sources that agree (0-3) */
    @SerialName("sources_agreeing")
    val sourcesAgreeing: Int? = null,

    /**
     * Each trust-root host verify checked (verify 21+, agent with the v44 pin).
     * Empty from an older agent, and then the old flags apply. Non-empty, the
     * DNS flags are always false and the HTTPS flags mean "any host verified", so
     * this list is the truth. Read by [VerifySources]; never key copy on a
     * version.
     */
    val sources: List<VerifySource> = emptyList(),
    /** Verify's own summary; not used for copy until its assignment is confirmed in verify v22. */
    @SerialName("source_validation_status")
    val sourceValidationStatus: String? = null,

    // v0.8.5: Attestation proof hardware type (SoftwareOnly, TEE, StrongBox, etc.)
    // This is the actual hardware security level from attestation_proof.hardware_type
    @SerialName("attestation_proof_hardware_type")
    val attestationProofHardwareType: String? = null,

    // v0.9.7: Cache timestamp
    /** When this attestation result was cached (ISO 8601 timestamp) */
    @SerialName("cached_at")
    val cachedAt: String? = null,

    // v0.9.7: Unified module integrity (cross-validation of disk/agent/registry)
    /** Whether unified module integrity check passed */
    @SerialName("module_integrity_ok")
    val moduleIntegrityOk: Boolean = false,
    /** Summary counts: total_manifest, verified, failed, missing, excluded, cross_validated */
    @SerialName("module_integrity_summary")
    val moduleIntegritySummary: Map<String, Int>? = null,
    /** Files where disk == agent == registry (strongest verification) */
    @SerialName("cross_validated_files")
    val crossValidatedFiles: List<String>? = null,
    /** Files where disk == registry (no agent hash) */
    @SerialName("filesystem_verified_files")
    val filesystemVerifiedFiles: List<String>? = null,
    /** Files where agent == registry (not on disk, e.g., Chaquopy) */
    @SerialName("agent_verified_files")
    val agentVerifiedFiles: List<String>? = null,
    /** RED FLAG: Files with disk != agent hash (tampering indicator) */
    @SerialName("disk_agent_mismatch")
    val diskAgentMismatch: Map<String, JsonElement>? = null,
    /** Files that don't match registry */
    @SerialName("registry_mismatch_files")
    val registryMismatchFiles: Map<String, JsonElement>? = null,

    // =========================================================================
    // CIRISVerify 1.2.x: Hardware Trust Detection
    // =========================================================================
    // Detects SoC-level vulnerabilities (CVE-2026-20435, CVE-2026-21385) that compromise TEE

    /** THE KEY FLAG - True if hardware security is compromised. When true, wallet is RECEIVE-ONLY. */
    @SerialName("hardware_trust_degraded")
    val hardwareTrustDegraded: Boolean = false,
    /** Human-readable reason (e.g., "Vulnerable MediaTek SoC detected") */
    @SerialName("trust_degradation_reason")
    val trustDegradationReason: String? = null,
    /** SoC manufacturer (mediatek, qualcomm, samsung, etc.) */
    @SerialName("soc_manufacturer")
    val socManufacturer: String? = null,
    /** SoC model identifier (mt6893, sm8550, etc.) */
    @SerialName("soc_model")
    val socModel: String? = null,
    /** Android security patch level (YYYY-MM-DD) */
    @SerialName("security_patch_level")
    val securityPatchLevel: String? = null,
    /** Device is an emulator */
    @SerialName("is_emulator")
    val isEmulator: Boolean = false,
    /** Sophisticated emulator hiding detection */
    @SerialName("is_suspicious_emulator")
    val isSuspiciousEmulator: Boolean = false,
    /** Bootloader is unlocked (if detectable) */
    @SerialName("bootloader_unlocked")
    val bootloaderUnlocked: Boolean? = null,
    /** TEE implementation (TrustZone, StrongBox, etc.) */
    @SerialName("tee_implementation")
    val teeImplementation: String? = null,
    /** Device shows signs of root access */
    @SerialName("is_rooted")
    val isRooted: Boolean = false,
    /** List of limitations explaining why trust is degraded */
    @SerialName("hardware_limitations")
    val hardwareLimitations: List<HardwareLimitationData>? = null,
    /** CVE details for vulnerable hardware */
    @SerialName("security_advisories")
    val securityAdvisories: List<SecurityAdvisoryData>? = null
) {
    /**
     * Calculate actual achieved attestation level (0-5).
     * This is the highest level where ALL required checks pass.
     * Use this instead of maxLevel which is the maximum *achievable* level.
     *
     * @param deviceAttestationPassed Optional override for Play Integrity from UI check
     */
    fun calculateActualLevel(deviceAttestationPassed: Boolean? = null): Int {
        // L1: Binary loaded and verified
        val l1Passed = binaryOk && binarySelfCheck == "verified"
        // L2: Environment AND device attestation (HW + Play Integrity)
        // Use UI's device attestation result if provided, otherwise fall back to API field
        val playOk = deviceAttestationPassed ?: playIntegrityOk
        val l2Passed = l1Passed && envOk && playOk
        // L3: Registry cross-validation. Verify 21+ needs one verified host and
        // no two disagreeing; an older agent needs 2 of 3 sources.
        val sourcesOk = VerifySources.of(this).rootAgreed
        val l3Passed = l2Passed && sourcesOk
        // L4: Module integrity check (excludes server-only files correctly)
        val l4Passed = l3Passed && moduleIntegrityOk
        // L5: Portal key active AND audit trail intact
        val portalKeyOk = registryKeyStatus?.contains("active", ignoreCase = true) == true
        val l5Passed = l4Passed && portalKeyOk && auditOk

        return when {
            l5Passed -> 5
            l4Passed -> 4
            l3Passed -> 3
            l2Passed -> 2
            l1Passed -> 1
            else -> 0
        }
    }
}

/**
 * Detail for a single attestation check.
 */
@Serializable
data class CheckDetail(
    val ok: Boolean = false,
    val label: String = "",
    val level: Int = 0,
    // File integrity specific
    @SerialName("total_files")
    val totalFiles: Int? = null,
    @SerialName("files_checked")
    val filesChecked: Int? = null,
    @SerialName("files_passed")
    val filesPassed: Int? = null,
    @SerialName("files_failed")
    val filesFailed: Int? = null,
    @SerialName("failure_reason")
    val failureReason: String? = null
)

/**
 * v0.6.0: Per-source error details for network validation.
 * Categories: timeout, dns_resolution, tls_error, connection_refused, network_unreachable, server_error
 */
@Serializable
data class SourceErrorDetail(
    val category: String = "unknown",
    val details: String = ""
)

/**
 * CIRISVerify 1.2.x: Hardware limitation explaining trust degradation.
 * Each limitation may have an associated security advisory (CVE).
 */
@Serializable
data class HardwareLimitationData(
    /** Type: Emulator, VulnerableSoC, OutdatedPatchLevel, RootedDevice, etc. */
    @SerialName("limitation_type")
    val limitationType: String,
    /** Affected manufacturer (mediatek, qualcomm, etc.) */
    val manufacturer: String? = null,
    /** Associated security advisory if applicable */
    val advisory: SecurityAdvisoryData? = null,
    /** Human-readable explanation */
    val reason: String? = null,
    /** Current security patch level on device */
    @SerialName("current_patch")
    val currentPatch: String? = null,
    /** Minimum required patch level to remediate */
    @SerialName("minimum_patch")
    val minimumPatch: String? = null
)

/**
 * CIRISVerify 1.2.x: Security advisory for hardware vulnerabilities.
 * Contains CVE details for UI display.
 */
@Serializable
data class SecurityAdvisoryData(
    /** CVE identifier (e.g., "CVE-2026-20435") */
    val cve: String,
    /** Brief title (e.g., "MediaTek TEE Key Extraction") */
    val title: String,
    /** Impact description (e.g., "Key extraction possible in <45s") */
    val impact: String,
    /** Whether a software patch can fix this (false for silicon-level vulns) */
    @SerialName("software_patchable")
    val softwarePatchable: Boolean,
    /** Minimum patch level that fixes (if software_patchable) */
    @SerialName("min_patch_level")
    val minPatchLevel: String? = null
)


/** One trust-root host from `GET /v1/setup/verify-status` `sources[]` (verify 21+). */
@kotlinx.serialization.Serializable
data class VerifySource(
    val endpoint: String,
    val reachable: Boolean = false,
    val verified: Boolean = false,
    @SerialName("bundle_fingerprint")
    val bundleFingerprint: String? = null,
    val error: String? = null,
)

/**
 * What the trust page says about where the trust root came from, for both shapes
 * the agent serves. Eric, 2026-11-06: show how many hosts verified, call an
 * unreachable host unreachable and not failed, and never say "fully trusted".
 */
data class VerifySources(
    /** Hosts checked; null on an older agent, which reports no list. */
    val checked: Int?,
    val verified: Int,
    val unreachable: Int,
    /**
     * Two verified hosts with different bundles: equivocation. Verify selects no
     * root and the node goes RESTRICTED, so this reads as serious, always.
     */
    val disagree: Boolean,
    /** Level 3 passes: a trust root was agreed. */
    val rootAgreed: Boolean,
    /** Any trust-root host answered, for the network badge. */
    val anyReachable: Boolean,
) {
    companion object {
        fun of(status: VerifyStatusResponse): VerifySources {
            val list = status.sources
            if (list.isEmpty()) {
                val agreeing = status.sourcesAgreeing ?: 0
                return VerifySources(
                    checked = null,
                    verified = agreeing,
                    unreachable = 0,
                    disagree = false,
                    rootAgreed = agreeing >= 2,
                    anyReachable = status.dnsUsOk || status.dnsEuOk || status.httpsUsOk || status.httpsEuOk,
                )
            }
            val verified = list.filter { it.verified }
            val disagree = verified.mapNotNull { it.bundleFingerprint }.toSet().size > 1
            return VerifySources(
                checked = list.size,
                verified = verified.size,
                unreachable = list.count { !it.reachable },
                disagree = disagree,
                rootAgreed = verified.isNotEmpty() && !disagree,
                anyReachable = list.any { it.reachable },
            )
        }
    }
}

/** [StepOutcome.reasonId] of an anchor that the one re-read still showed pending. */
const val ANCHOR_STILL_PENDING = "anchor.still_pending"

/** [StepOutcome.reasonId] of an analysis grant whose one re-read did not say `granted`. */
const val ANALYSIS_NOT_GRANTED = "analysis.not_granted"

/** [StepOutcome.reasonId] of an analysis grant not sent: the node's edition could not be read (fail closed). */
const val ANALYSIS_EDITION_UNKNOWN = "analysis.edition_unknown"


/**
 * The `held` member of a 409 `self_identity.alias_held` refusal: the key this home already holds under the
 * name asked for. [backend] is `software`, `platform-sealed` or a pkcs11 label; [keyId] is null when it
 * cannot be read without touching a hardware token; [active] means claim-remote would sign with this key.
 */
data class HeldKey(val alias: String, val backend: String, val keyId: String?, val active: Boolean)

private val heldJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; isLenient = true }

private fun heldRoot(body: String?): kotlinx.serialization.json.JsonObject? {
    if (body == null) return null
    return try { heldJson.parseToJsonElement(body) as? kotlinx.serialization.json.JsonObject } catch (e: Exception) { null }
}

/** `held` out of the refusal body; null when absent or not complete (alias, backend and active are required). */
fun heldKeyOf(body: String?): HeldKey? {
    val h = heldRoot(body)?.get("held") as? kotlinx.serialization.json.JsonObject ?: return null
    fun str(k: String) = (h[k] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
    val alias = str("alias") ?: return null
    val backend = str("backend") ?: return null
    val active = (h["active"] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { !it.isString }?.content?.toBooleanStrictOrNull() ?: return null
    return HeldKey(alias, backend, str("key_id"), active)
}

const val HELD_UNVERIFIED = "setup_alias_held_unverified"
const val HELD_NOT_ACTIVE = "setup_alias_held_not_active"
const val HELD_WRONG_KIND = "setup_alias_held_wrong_kind"

/**
 * Null when the held key may be claimed with; else the en key of the line naming the fact that did not
 * match. [chosen] is the custody the mint asked for: `pkcs11` (a YubiKey) means any key kind other than
 * `software` or `platform-sealed`; another value must equal the held kind; null (no choice) accepts any.
 */
fun heldKeyVerdict(held: HeldKey?, chosen: String?): String? = when {
    held == null -> HELD_UNVERIFIED
    !held.active -> HELD_NOT_ACTIVE
    chosen == null -> null
    chosen.equals("pkcs11", ignoreCase = true) ->
        if (held.backend.equals("software", true) || held.backend.equals("platform-sealed", true)) HELD_WRONG_KIND else null
    held.backend.equals(chosen, ignoreCase = true) -> null
    else -> HELD_WRONG_KIND
}

/**
 * The bands POST /v1/self/age takes on edition 2: exactly these strings, and anything else is a 400
 * (server preview). The wizard's two-way choice sends `minor` or `adult`, both in the set. A GET of the
 * age is never what the app draws "you told us" from: reading back may give unknown for an adult, or
 * under_13 for a minor, or unknown once expired.
 */
object AgeBandWire {
    val TOKENS: Set<String> = setOf("minor", "under_13", "13_15", "16_17", "adult")
    fun sendable(token: String?): Boolean = token != null && token in TOKENS
    fun tokenOf(band: ai.ciris.mobile.shared.models.safety.AgeBand): String =
        if (band == ai.ciris.mobile.shared.models.safety.AgeBand.MINOR) "minor" else "adult"
}
