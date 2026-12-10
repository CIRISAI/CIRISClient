package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.CommunicationAdapter
import ai.ciris.mobile.shared.models.ConfigSessionData
import ai.ciris.mobile.shared.models.DiscoveredItemData
import ai.ciris.mobile.shared.models.LoadableAdaptersData
import ai.ciris.mobile.shared.models.SelectOptionData
import ai.ciris.mobile.shared.models.SetupMode
import ai.ciris.mobile.shared.models.ToolDisclosureReport
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * Setup wizard state management.
 *
 * Source: android/app/src/main/java/ai/ciris/mobile/setup/SetupWizardActivity.kt
 * and android/app/src/main/java/ai/ciris/mobile/setup/SetupViewModel.kt
 */

/**
 * Setup wizard steps.
 *
 * Source: SetupWizardActivity.kt:29-32
 * The Android app uses a 3-step wizard:
 * 1. Welcome - Introduction
 * 2. LLM Configuration - Choose CIRIS_PROXY or BYOK mode
 * 3. Confirmation - Summary + account creation (if needed)
 */
enum class SetupStep {
    /**
     * Screen 1 — **You**. One question: who are you?
     *
     * Merges the former WELCOME, ACCOUNT_AND_CONFIRMATION,
     * FEDERATION_IDENTITY_SETUP and AGE_RANGE. Those were four screens asking
     * the same question in four vocabularies: WELCOME collected nothing (169
     * lines, no interactive elements), the fed-ID copy already says "your
     * portable digital identity — how the network knows it is you", and the age
     * band is a property of the same person. The mint carries no reference to
     * the local account and its ordering is not enforced, so there is no reason
     * to ask twice.
     *
     * Collects: fed-ID name (required), username + password (required), device
     * name (optional), age range (optional, declining sets the protective
     * default). The fed-ID mint keeps its OWN button — it is an apex act with a
     * hardware ceremony, and hiding it behind Next would strand the user with no
     * legible cause when it fails.
     */
    YOU,

    /**
     * Screen 2 — **Join the federation**. One question: do you join?
     *
     * The consent decision, rendered from `ciris_server.consent_disclosure()`
     * rather than composed here. Announce is the FLOOR for service (a node that
     * does not announce gets no service access), sending traces and being scored
     * are two separate grants, and rough location is optional with named costs.
     *
     * The wizard only COLLECTS this. `author_consent_embedded` refuses on an
     * unclaimed node ("there is no owner on whose behalf to consent"), so
     * completion performs it after the claim. That is a substrate constraint,
     * not a design choice.
     */
    JOIN_FEDERATION,

    /**
     * **Privacy** (CSD-088 §2.1, §2.5): what the network's watchers can learn about you, and what it
     * costs this device. Between JOIN and the AI step (or COMPLETE when there is none). Reads
     * `GET /v1/setup/options`, writes `POST /v1/setup/options` once on Next. A choice the node needs
     * nothing from: Next works on the preselected answers, and a read that failed never blocks it.
     */
    PRIVACY,

    /**
     * Screen 3 — **AI**. One question: what powers it?
     *
     * Agent builds only ([CIRISBuild.HAS_AGENT]); the node client has no brain
     * to configure. Arrives pre-answered for almost everyone — the CIRIS proxy
     * on OAuth mobile, on-device inference on capable desktops — and every
     * keyless option is listed ahead of the ones that need a key.
     *
     * This step CANNOT simply be skipped. Any path that ends without a usable
     * provider must write `CIRIS_SERVICES_DISABLED=true`, or the NEXT boot makes
     * `llm_service` critical and initialization aborts instead of degrading.
     */
    AI,

    /**
     * Final step: Setup is complete.
     */
    COMPLETE
}

/**
 * The ONE forward transition. Not two branches — the old `isNodeFlow` fork
 * produced byte-identical transitions on both sides, which is a duplicate
 * pretending to be a choice.
 *
 * @param hasAgent [CIRISBuild.HAS_AGENT] — the node client has no brain, so it
 *        has no AI screen to show.
 */
/**
 * IS THERE AN LLM SCREEN AT ALL?
 *
 * TWO reasons there might not be, and they are different reasons:
 *
 *   [hasAgent] false — a node client has no brain to configure. Structural: the
 *   screen could never have applied.
 *
 *   [runWithoutAi] true — the person was asked, on screen 1, whether they want
 *   an AI assistant, and said no. A CHOICE, not an absence.
 *
 * Both mean the same thing to the step machine, which is why this is one
 * predicate rather than two branches in each of the three functions below. It is
 * also the only place the two reasons are joined, so a future third reason has
 * one place to go.
 *
 * ASKING FIRST IS WHY THIS EXISTS. The choice used to live ON the LLM screen, so
 * the only way to say "no AI" was to visit the screen that configures one. Moving
 * the question to screen 1 means the screen can be skipped entirely — but only if
 * every function that walks the steps agrees, or Next lands on a screen that is
 * not rendered and the wizard strands the user with no Complete button.
 */
fun hasAiStep(hasAgent: Boolean, runWithoutAi: Boolean): Boolean = hasAgent && !runWithoutAi

/**
 * Should the client still hold the post-setup "the node is restarting" state?
 *
 * ONLY WHILE THERE IS NO SESSION. `reconfiguring` is a latch set when setup
 * completes and cleared by whichever branch routes out of the hold — but the
 * hold runs inside `LaunchedEffect(phase)`, so any setPhase() cancels it
 * mid-poll and leaves the latch set with nothing routed. A later phase change
 * re-enters it, and when that lands after the owner has signed back in the app
 * holds "Restarting your node…" over a working session and strands them on
 * Login (CIRISClient#46 — a SYSTEM_ADMIN login succeeding against an agent
 * alive in `work`, with the client's own gate line saying so).
 *
 * A session is exactly the evidence the hold exists to gather: it proves the
 * backend came back AND that the owner can talk to it. So holding one makes
 * the hold moot however we arrived. One predicate, because the latch has one
 * reader and eight writers and guarding the reader is what makes this true by
 * construction rather than by everyone remembering.
 */
fun shouldHoldForReconfigure(reconfiguring: Boolean, hasSession: Boolean): Boolean =
    reconfiguring && !hasSession

/**
 * Should COMPLETE hand off to the app by itself?
 *
 * ONLY WHEN THE CLAIM SUCCEEDED AND NOTHING NAMED IS STILL PENDING. A refused
 * or failed claim used to fall through to `return true` and leave two seconds
 * later: the person was never told, and the node stayed unclaimed (CSD-082
 * PRIORITY, CSD-083 PRIORITY). So:
 *
 *  - not while the claim is in flight, or while the add-device path waits for
 *    the other device;
 *  - not unless [NodeOwnershipClaimState.claimed] with no error. The one
 *    exception is [NodeOwnershipClaimState.skipped]: a minor's fail-secure
 *    skip is a state COMPLETE already names, not a failure to hold on;
 *  - not while a follow-up step (age, announce, trace, mint) ended refused,
 *    failed or not served: those lines are on the screen and the person leaves
 *    by pressing Continue, so the words are read, not raced;
 *  - on the agent build ([needsSetupComplete]) not until POST /v1/setup/complete
 *    answered ([SetupCompletePhase.DONE]).
 */
fun shouldAutoFinishSetup(
    claim: NodeOwnershipClaimState,
    addDevicePath: Boolean,
    needsSetupComplete: Boolean = false,
): Boolean {
    if (claim.inProgress || claim.awaitingApproval) return false
    // The add-device path leaves COMPLETE only on an APPLIED claim. A
    // recoverable `apply_failed` used to auto-exit two seconds later, before
    // Retry could work (Codex, PR #189). The new-ID path now keeps the same rule.
    val claimedOk = claim.claimed && claim.error == null
    if (!claimedOk && !(claim.skipped && !addDevicePath && claim.error == null)) return false
    if (claim.hasPendingStepNote) return false
    if (needsSetupComplete && claim.setupComplete.phase != SetupCompletePhase.DONE) return false
    return true
}

/**
 * What COMPLETE offers the person to DO, as stable names: `continue` (leave setup,
 * back to sign-in), `check_again` (ask the agent again, only after its wait ran
 * out), `retry_claim` (claim again, only when the node has no owner and the
 * refusal was not final). Pure, so a test can assert that no terminal state is
 * left without a way out (CSD-082/083 review B1, B2).
 */
fun completeActions(claim: NodeOwnershipClaimState, needsSetupComplete: Boolean): Set<String> {
    if (claim.inProgress) return emptySet()
    val acts = linkedSetOf<String>()
    // A skipped claim (a minor's, or a declined one) can still carry a line to read:
    // the capture step asked for traces and had no owner session to send it with.
    val pendingRead = (claim.claimed || claim.skipped) && claim.error == null && claim.hasPendingStepNote
    if (needsSetupComplete) {
        when (claim.setupComplete.phase) {
            SetupCompletePhase.WAITING_STOPPED -> { acts += "check_again"; acts += "continue" }
            SetupCompletePhase.UNAVAILABLE,
            SetupCompletePhase.STOPPED_BY_OWNER,
            SetupCompletePhase.HELD,
            SetupCompletePhase.NEEDS_STEWARD,
            SetupCompletePhase.NOT_KNOWN,
            SetupCompletePhase.FAILED -> acts += "continue"
            SetupCompletePhase.NODE_UNCLAIMED -> {
                acts += "continue"
                if (claim.error == null || claim.errorRecoverable) acts += "retry_claim"
            }
            SetupCompletePhase.DONE -> if (claim.hasPendingStepNote) acts += "continue"
            else -> {}
        }
    } else if (pendingRead) {
        acts += "continue"
    }
    return acts
}

fun nextSetupStep(current: SetupStep, hasAiStep: Boolean): SetupStep = when (current) {
    SetupStep.YOU -> SetupStep.JOIN_FEDERATION
    SetupStep.JOIN_FEDERATION -> SetupStep.PRIVACY
    SetupStep.PRIVACY -> if (hasAiStep) SetupStep.AI else SetupStep.COMPLETE
    SetupStep.AI -> SetupStep.COMPLETE
    SetupStep.COMPLETE -> SetupStep.COMPLETE
}

/** The exact mirror of [nextSetupStep]. */
fun previousSetupStep(current: SetupStep, hasAiStep: Boolean): SetupStep = when (current) {
    SetupStep.YOU -> SetupStep.YOU
    SetupStep.JOIN_FEDERATION -> SetupStep.YOU
    SetupStep.PRIVACY -> SetupStep.JOIN_FEDERATION
    SetupStep.AI -> SetupStep.PRIVACY
    SetupStep.COMPLETE -> if (hasAiStep) SetupStep.AI else SetupStep.PRIVACY
}

/** Is [step] the last one the user acts on before the wizard completes? */
fun isFinalSetupStep(step: SetupStep, hasAiStep: Boolean): Boolean =
    step == (if (hasAiStep) SetupStep.AI else SetupStep.PRIVACY)

/**
 * Device auth state for the "Connect to Node" flow.
 * Tracks the RFC 8628 device authorization session.
 */
@Serializable
data class DeviceAuthState(
    val nodeUrl: String = "",
    val verificationUri: String = "",
    val deviceCode: String = "",
    val userCode: String = "",
    val portalUrl: String = "",
    val status: DeviceAuthStatus = DeviceAuthStatus.IDLE,
    val expiresIn: Int = 900,
    val interval: Int = 5,
    /** When the grant's `expires_in` runs out (epoch ms): the waiting poll retries transport failures until then. */
    val expiresAtMs: Long = 0L,
    // Provisioned data (set after user completes in Portal)
    val provisionedTemplate: String? = null,
    val provisionedAdapters: List<String> = emptyList(),
    val signingKeyB64: String? = null,
    val keyId: String? = null,
    val orgId: String? = null,
    val stewardshipTier: Int? = null,
    val error: String? = null,
    // Node manifest for display
    val nodeManifest: Map<String, String> = emptyMap()
)

/**
 * Device auth flow status.
 */
@Serializable
enum class DeviceAuthStatus {
    IDLE,           // Not started
    CONNECTING,     // Fetching node manifest + initiating device auth
    WAITING,        // Waiting for user to complete in browser
    COMPLETE,       // User completed, key provisioned
    ERROR           // Something went wrong
}

/**
 * Location sharing granularity for user preferences.
 * Mirrors the CLI wizard's location options from wizard.py:377-382.
 */
@Serializable
enum class LocationGranularity {
    NONE,           // Prefer not to say
    COUNTRY,        // Country only
    REGION,         // Country + Region/State
    CITY            // Country + Region + City
}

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
 * CIRISVerify setup state for the optional verification step.
 */
@Serializable
data class VerifySetupState(
    val enabled: Boolean = false,
    val downloading: Boolean = false,
    val downloaded: Boolean = false,
    val binaryPath: String? = null,
    val version: String? = null,
    val requireHardware: Boolean = false,
    val error: String? = null
)

/**
 * State for the FEDERATION_IDENTITY_SETUP step.
 *
 * Tracks the hardware-key ceremony: whether the platform can mint a
 * hardware-rooted identity, progress, the resulting identity key id, and any
 * error. The actual key material + attestation blob are NOT held here (they are
 * transient and sent straight to /v1/self/login).
 */
@Serializable
data class FederationIdentitySetupState(
    /** Whether the platform reports a usable hardware authenticator. */
    val hardwareAvailable: Boolean = false,
    /** Probe completed (so the UI knows availability is meaningful). */
    val probed: Boolean = false,
    val inProgress: Boolean = false,
    /** Set once self-login admitted the identity. */
    val admitted: Boolean = false,
    /** Identity key id after a successful ceremony. */
    val identityKeyId: String? = null,
    val error: String? = null,
    // ── Mint inputs (driven into the local node's POST /v1/self/identity) ──
    /** REQUIRED unique identity name → the local node's `label-fingerprint`
     *  key_id. Must be non-blank and not a generic default (see [isLabelValid]);
     *  this is the single canonical name the user's federation identity is keyed
     *  by, so an empty/generic value would collide identities across devices. */
    val label: String = "",
    /** True once the user edits the Fed-ID label field directly. Until then the
     *  label AUTO-DERIVES from the username / OAuth id (see [SetupViewModel]), so
     *  the YOU step needs one fewer field to fill in the common case. */
    val labelManuallyEdited: Boolean = false,
    /** Custody backend hint. ALWAYS `null` now — the only option is the SECURE
     *  one: the substrate auto-picks the most secure custody available
     *  (YubiKey → TPM/Secure-Enclave → software). The UI exposes no selection. */
    val backend: String? = null,
    // ── Associate-existing-Fed-ID path (adopt prior crypto — same user) ──
    /** The user chose "associate existing Fed ID" instead of minting a new one. */
    val associateExisting: Boolean = false,
    /** The existing federation key_id (or fedcode) to associate. */
    val associateKeyId: String = "",
    // ── Mint result (the public surface returned by the local node) ──
    /** True once the local node minted a USER identity (vs only reporting one). */
    val minted: Boolean = false,
    /** The shareable `CIRIS-V2-…` fedcode the local node returned. */
    val fedcode: String? = null,
    /** The honest hardware-tier label ("YubiKey" / "TPM / Secure Enclave" /
     *  "software") the local node reported. */
    val hardwareLabel: String? = null,
    // ── NODE VENDOR DRIFT #12 (restored after the 2.9.28 re-vendor dropped it):
    //    look BEFORE you import (CIRISServer#404) ──────────────────────────
    /** A folder the operator picked and has not yet committed to importing. */
    val inspectDir: String? = null,
    /** `true` while the node is being asked about [inspectDir]. */
    val inspecting: Boolean = false,
    /**
     * What the node found in [inspectDir] — the IMPORTER's own discovery.
     *
     * `null` while [inspecting], and also when the node could not be asked at
     * all. Those two are rendered differently on purpose: "we could not look" is
     * not "we looked and it is empty", and a UI that shows one for the other
     * tells the operator their good USB is bad.
     */
    val inspection: ai.ciris.mobile.shared.models.federation.KeysetInspection? = null,
    /** Set when the probe itself failed, as opposed to finding nothing. */
    val inspectUnavailable: Boolean = false,
) {
    /**
     * Is the entered [label] a usable, UNIQUE federation-identity name?
     *
     * The label is now REQUIRED (it names + keys the user's federation identity,
     * via the local node's `derive_key_id(label, pubkey)`). We reject:
     *  - blank / whitespace-only input (a name is mandatory), and
     *  - the generic node defaults `ciris-client` / `ciris-client-user`, which
     *    caused TWO machines to mint DIFFERENT identities under the SAME alias —
     *    the collision this gate exists to prevent. The user must choose a
     *    meaningful, unique name (e.g. `firstname-lastname-v1`).
     */
    fun isLabelValid(): Boolean {
        val trimmed = label.trim()
        if (trimmed.isEmpty()) return false
        return trimmed.lowercase() !in REJECTED_GENERIC_LABELS
    }

    companion object {
        /**
         * Generic default labels that MUST NOT name a federation identity. These
         * are the node-launch `--key-id` (`ciris-client`) and the identity it
         * would derive by default (`ciris-client-user`); reusing them across
         * devices collides distinct identities under one alias. Matched
         * case-insensitively against the trimmed label.
         */
        val REJECTED_GENERIC_LABELS = setOf("ciris-client", "ciris-client-user")

        /**
         * What the fed-ID is called when nothing better can be derived.
         *
         * Deliberately NOT one of [REJECTED_GENERIC_LABELS]: those are what the
         * TOOLING generates by default, so they appear without anyone choosing
         * them. This one is a visible, editable starting value on a field the
         * person is looking at.
         *
         * AND IT DOES NOT COLLIDE. The node appends a UUID when it mints, so
         * two people who both leave this untouched get distinct identities that
         * merely share a human-readable stem. That is the difference from
         * [REJECTED_GENERIC_LABELS], which name the identity outright.
         *
         * The alternative was an empty label, which fails isLabelValid() and
         * blocks Next with no legible cause on an OAuth identity that returned
         * no email — a dead end on the first screen.
         */
        const val DEFAULT_FED_LABEL = "cirisuser"
    }
}

/**
 * State for the AGE_RANGE onboarding step (the foundational protective gate).
 *
 * The app holds NO keys: the selected band is sent to THIS device's local node
 * (`POST /v1/safety/age-assurance`, self level) which signs + records it. This
 * state only tracks the user's selection + the in-flight/result of that drive.
 * `null` [selectedBand] = not yet chosen.
 */
@Serializable
data class AgeRangeSetupState(
    /** The user's chosen band as the server token (`minor` / `adult`), or null
     *  if not yet selected. Kept as the raw token to avoid leaking the safety
     *  enum into the serializable setup state. */
    val selectedBandToken: String? = null,
    /**
     * The subject exercised their right NOT to state an age.
     *
     * Distinct from [selectedBandToken] being null, which means "not asked yet".
     * Before this existed the two were the same value, so "declining sets the
     * protective default" — which the wizard's own test asserted — had nowhere to
     * be encoded, and the required-age branch necessarily blocked both.
     *
     * Declining is a RIGHT and is never punished. It is also never treated as
     * adulthood: a subject who has not stated an age is treated as a child, which
     * is what [SetupFormState.isMinorBand] returns and what the stewardship rule
     * keys on. Adult treatment follows from an adult declaration, not from silence.
     *
     * It is deliberately NOT recorded as `age_self_declared:band:minor:v1`. That would
     * put a statement in the subject's own assurance record that they never made,
     * and age.rs's honesty discipline is the whole point of this surface. Nothing
     * is posted; the protective treatment is applied locally. Closing that gap
     * server-side needs a `declined` assurance band — filed upstream.
     */
    val declined: Boolean = false,
    val inProgress: Boolean = false,
    /** Set once the local node recorded the self-declared assurance. */
    val recorded: Boolean = false,
    /** The `age_self_declared:band:{band}:v1` dimension the node returned. */
    val dimension: String? = null,
    val error: String? = null,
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

/**
 * State for the LOCAL-node ownership self-claim performed on setup COMPLETE.
 *
 * After the local account + federation ID exist, the setup flow drives the LOCAL
 * node to claim ownership so the just-created user becomes the node's ROOT/owner.
 * The app holds NO keys: the local node builds + signs the owner-binding in its
 * substrate (`POST /v1/setup/claim-remote` self-targeted → its own
 * `/v1/setup/root`). This state only tracks the in-flight/result for the UI.
 */
@Serializable
data class NodeOwnershipClaimState(
    val inProgress: Boolean = false,
    /** True once the local node bound this user as ROOT/owner. */
    val claimed: Boolean = false,
    /** The bridged role on success (`SYSTEM_ADMIN`). */
    val role: String? = null,
    /** The claimed `wa_id` on success. */
    val waId: String? = null,
    /** Human-readable failure reason, localized where the client authors it. */
    val error: String? = null,
    /**
     * The stable name of a client-side failure, when there is one
     * (`claim.pin_file_absent`: the node's claim_pin file never appeared,
     * CIRISClient#184). Tests and automation key on this, never on [error].
     */
    val errorId: String? = null,
    /**
     * NODE VENDOR DRIFT #14 (restored after the 2.9.28 re-vendor dropped it):
     * is [error] worth RETRYING? Set where the failure happens, because that is
     * the only place that knows.
     *
     * Every claim failure used to render as unrecoverable — including "claim PIN
     * not captured", whose own message tells the operator to claim later, and
     * ordinary network blips. So the panel said retrying could not work and
     * offered a wipe-and-reinstall for a node that was fine. Classifying HERE
     * rather than pattern-matching the message downstream keeps one author for
     * the fact: a screen that greps an error string is a second opinion about
     * what happened.
     */
    val errorRecoverable: Boolean = false,
    /**
     * The node ALREADY HAS AN OWNER, so the way in is signing in as that owner,
     * not a claim (CIRISClient#184 item 3). Set with
     * [ai.ciris.mobile.shared.models.OwnedNodeClaim.ALREADY_CLAIMED] and
     * [ai.ciris.mobile.shared.models.OwnedNodeClaim.OWNER_UPGRADE]; the
     * COMPLETE step then offers "Sign in as the owner" instead of finishing a
     * setup that would re-claim an owned node.
     */
    val ownerSignIn: Boolean = false,
    /**
     * Non-fatal soft notice from the optional federation-announce opt-in. The
     * claim itself already succeeded; the announce can be retried later, so a
     * failure here is surfaced (not fatal). Null when not attempted / succeeded.
     */
    val announceNotice: String? = null,
    /**
     * Add-device path only: `add-device/complete` answered 409
     * `add_device.not_approved` (the other device has not approved this one
     * yet). Not an error and not a claim: COMPLETE holds on "waiting for your
     * other device" and finishes by itself once the approval arrives.
     */
    val awaitingApproval: Boolean = false,
    /** The node's id for [error] when it gave one (`add_device.apply_failed`), so COMPLETE renders it by id. */
    val errorReasonId: String? = null,
    /**
     * The claim was NOT attempted on purpose: a minor's fail-secure skip (CC 0.5.1
     * 2580). Not a failure and not a claim; COMPLETE may leave.
     */
    val skipped: Boolean = false,
    // One outcome per step asked of the node (CSD-083 PRIORITY 1). Separate from
    // the claim: a claim that succeeded can still carry an age that was not
    // recorded, and "You now own this node" is said of the claim only.
    val mint: StepOutcome = StepOutcome(),
    val age: StepOutcome = StepOutcome(),
    val announce: StepOutcome = StepOutcome(),
    val trace: StepOutcome = StepOutcome(),
    /**
     * The node's `traces.capture` row, written after the claim when the agent's
     * completion said the person's trace choice was not applied
     * (`trace_capture_not_applied`). DONE only when the node answered 200; sharing
     * is never said to be on any other way. Separate from [trace], which is the
     * federation consent.
     */
    val capture: StepOutcome = StepOutcome(),
    /**
     * The owner's approval of the signed template's base link, folded into the claim
     * (Eric, 2026-12-05; [ai.ciris.mobile.shared.approvals.ClaimAnchor]). NONE when there was
     * nothing to approve. REFUSED carries the agent's reason id; FAILED with no id is "not
     * known", FAILED with [ANCHOR_STILL_PENDING] is "read again and not anchored".
     */
    val anchor: StepOutcome = StepOutcome(),
    /** The key id of the key this home already held, when the mint was skipped for it and the node confirmed it is the one chosen. */
    val mintHeldKeyId: String? = null,
    /** The name of the held key, drawn when its key id could not be read. */
    val mintHeldAlias: String? = null,
    /** The band our own POST /v1/self/age sent, set only when the node answered 200: what "you told us" draws from. */
    val ageRecordedBand: String? = null,
    /** The template the anchor line names ("name version"), when the profile was seen anchored. */
    val anchorTemplate: String? = null,
    /** The full digest the approval sent (what the line's short form stands for); null until an approval is sent. */
    val anchorDigest: String? = null,
    /**
     * Edition 2 only: the owner's consent to analysis of their agent's traces, written to the
     * node with `POST /v1/self/consent/capacity-analysis` after the claim (CSD-082). DONE only when
     * the node answered 2xx, or the one re-read says `granted`. [StepOutcome.reasonId]
     * [ANALYSIS_NOT_GRANTED] is a re-read that did not say granted; [ANALYSIS_EDITION_UNKNOWN] is
     * nothing sent because the node's edition could not be read. FAILED with no id is "not known".
     */
    val analysis: StepOutcome = StepOutcome(),
    /** POST /v1/setup/complete on the agent build: its own outcome, never folded into the claim's. */
    val setupComplete: SetupCompleteOutcome = SetupCompleteOutcome(),
) {
    /** A follow-up step that ended badly, so COMPLETE has a line to show and holds for it. */
    val hasPendingStepNote: Boolean
        get() = listOf(mint, age, announce, trace, capture, anchor, analysis).any { it.needsNote }
}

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
 * **The wizard's first question** (CIRISServer 0.5.231 `FSD/ADD_DEVICE.md` §1,
 * Eric's ruling): set up a NEW CIRIS ID, or add this device to an EXISTING one.
 * Null until answered: Next stays disabled, because the two paths ask different
 * things and a default would quietly mint a second identity for someone who
 * already has one, which is the failure CSD-093 exists to prevent.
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
 * Form state for the setup wizard.
 *
 * Source: SetupViewModel.kt:15-167
 * Tracks all user inputs and Google OAuth state.
 */
@Serializable
data class SetupFormState(
    // Current step in the wizard
    val currentStep: SetupStep = SetupStep.YOU,

    // Home Assistant addon mode: skips login and user creation
    val isHAAddonMode: Boolean = false,

    // Device auth state (Connect to Node flow)
    val deviceAuth: DeviceAuthState = DeviceAuthState(),

    // CIRISVerify setup state (node flow only)
    val verifySetup: VerifySetupState = VerifySetupState(),

    // Federation identity setup state (the mint card on screen 1)
    val federationIdentity: FederationIdentitySetupState = FederationIdentitySetupState(),

    // Age-range state (the foundational protective gate, on screen 1)
    val ageRange: AgeRangeSetupState = AgeRangeSetupState(),

    // Under-18 stewardship request state (CC 0.5.1 §2580). Populated only when
    // the founder self-declares the `minor` band; the minor cannot self-claim
    // ownership and must hand an adult a stewardship request to be accepted.
    val minorStewardship: MinorStewardshipState = MinorStewardshipState(),

    // LOCAL-node ownership self-claim state (driven on setup COMPLETE)
    val ownershipClaim: NodeOwnershipClaimState = NodeOwnershipClaimState(),

    /** The first question: a new CIRIS ID, or this device added to an existing one. Null = not answered. */
    val identityPath: IdentityPath? = null,

    /** The add-device path (CSD-093); untouched on the new-ID path. */
    val addDevice: AddDeviceSetupState = AddDeviceSetupState(),

    // Google/Apple OAuth state
    //
    // NODE VENDOR DRIFT #12: `isGoogleAuth` is misnamed — it is set from `isAuth`
    // for BOTH Google and Apple (see SetupViewModel's OAuth handler), so it means
    // "authenticated via an external provider", not "Google specifically". Read it
    // through [SetupState.isExternalAuth] rather than directly.
    val isGoogleAuth: Boolean = false,
    val googleIdToken: String? = null,
    val googleEmail: String? = null,
    val googleUserId: String? = null,
    val oauthProvider: String = "google", // "google" or "apple"

    // Language and location preferences
    // Mirrors CLI wizard fields from wizard.py:324-395
    val preferredLanguage: String = "en",  // ISO 639-1 code
    val locationGranularity: LocationGranularity = LocationGranularity.NONE,
    val country: String = "",
    val region: String = "",
    val city: String = "",

    // Location search state (typeahead autocomplete)
    val locationSearchQuery: String = "",
    @kotlinx.serialization.Transient
    val locationSearchResults: List<LocationSearchResult> = emptyList(),
    val locationSearchLoading: Boolean = false,
    // Selected location from search (auto-fills country/region/city)
    @kotlinx.serialization.Transient
    val selectedLocation: LocationSearchResult? = null,

    // Setup mode. Defaults to LOCAL_ON_DEVICE: this is the AI-free CIRIS NODE
    // client (agent optional), so there is no LLM/proxy choice — the node always
    // runs locally. This makes needsLocalAccountStep()=true + showLocalUserFields()
    // =true, so first-run ALWAYS asks for a local login/account to associate the
    // fed-ID + node ownership to (the agent inherits this; it only adds the brain).
    val setupMode: SetupMode? = SetupMode.LOCAL_ON_DEVICE,

    // LLM configuration (for BYOK mode)
    val llmProvider: String = "OpenAI",      // "OpenAI", "Anthropic", "LocalAI", "Azure OpenAI"
    val llmApiKey: String = "",
    val llmBaseUrl: String = "",
    val llmModel: String = "",

    // User account (for non-Google users only)
    val username: String = "",
    val email: String = "",
    val userPassword: String = "",
    val userPasswordConfirm: String = "",

    /**
     * OPTIONAL friendly per-device name (e.g. "Mac mini") — distinct from the
     * federation-identity label (which names the human's fed-ID). Empty is
     * allowed. There is no server field for this on the wizard's mint/claim
     * requests today, so it is persisted as a CLIENT-SIDE preference and used to
     * label "this device" in the UI. See [SetupViewModel.setDeviceName].
     */
    val deviceName: String = "",

    /**
     * Opt IN to an EXTERNAL hardware token (YubiKey / PKCS#11) as the custody
     * root for the federation identity. Defaults OFF: the mint then requests the
     * platform ladder — TPM/Secure-Enclave when available, software (keychain /
     * sealed-at-rest) as the last resort — which works on every device without a
     * token. Turning this ON routes the mint to pkcs11; if no token is present the
     * node falls back DOWN the same ladder rather than failing (server-side).
     *
     * Was defaulted ON + hard-mapped to pkcs11, which 500'd on any machine without
     * a YubiKey (libykcs11 missing) — see CIRISServer 0.5.61. The full priority is:
     * YubiKey (if available AND selected) → TPM/SE (if available) → software.
     */
    val secureWith2FA: Boolean = false,

    /**
     * ANNOUNCE this owner to the federation — `POST /v1/federation/announce`.
     * Promotes the owner-binding self→FEDERATION and enables the node's identity
     * announce so the community can find and federate with this node. Takes
     * effect on next boot; applied best-effort post-claim (see
     * [SetupViewModel.claimLocalNodeOwnership]).
     *
     * ON by default, and this is NOT a privacy default being overridden — it is
     * the FLOOR for service. The substrate is unambiguous: "a node that does not
     * announce gets no service access on the mesh and no agent services",
     * because the accord's kill switch is only meaningful against a node it can
     * reach. Turning it off leaves a working private node with no federation;
     * defaulting it off silently disabled the product while calling itself
     * "recommended".
     */
    val announceOwnership: Boolean = true,

    /**
     * **Send traces** — `consent:replication:v1`. The peer may HOLD your traces.
     *
     * NO DEFAULT. This used to be ON, a switch the person could leave alone;
     * now it is a question they must answer, the same way the age band is —
     * two options, neither pre-selected, and Next stays disabled until one is
     * chosen ([traceConsentAnswered]). A consent that was never looked at is
     * not a consent, and the cost of declining (no capacity score, no commons
     * credits) belongs on the option before the choice, not in a settings
     * screen after it. Until answered this reads false, because an unanswered
     * question must not send anything.
     */
    val accordMetricsConsent: Boolean = false,

    /**
     * Whether the send-traces question has been ANSWERED — yes or no. Screen 2
     * cannot be left until it has. Set by [SetupViewModel.setAccordMetricsConsent];
     * clearing consent because announce was turned off does not count as an
     * answer, because the person did not give one.
     */
    val traceConsentAnswered: Boolean = false,

    /**
     * Did the node's consent disclosure carry a `replication` grant to ask about?
     *
     * The send-traces question renders from that grant, so a disclosure without
     * one leaves nothing to answer — and [traceConsentAnswered] could never
     * become true, stranding the wizard on screen 2 with a disabled Next and no
     * visible cause (CSD-082 §2, the `empty` state). False means the substrate
     * offered no trace grant: nothing is sent, and the step says so.
     */
    val traceQuestionOffered: Boolean = true,

    /**
     * Has the node's consent disclosure been shown on screen 2? Next waits on THIS,
     * not on the traces answer (CC 4.5.13: an unanswered choice never blocks). It
     * still has to wait for something: announce is preselected ON, and "its cost
     * on screen" is only true once the disclosure that states the cost has loaded.
     * Loading or failed, Next stays shut (CSD-082 §2).
     */
    val consentDisclosureShown: Boolean = false,

    /** The PRIVACY step (CSD-088). Not persisted: the node keeps what was written. */
    @kotlinx.serialization.Transient
    val privacy: SetupPrivacyState = SetupPrivacyState(),

    /**
     * "Local communities tied to where you are": asked on JOIN, never preselected, Next does not wait for it.
     * Kept on this device only and sent nowhere ([LocalCommunityIntentStore]).
     */
    @kotlinx.serialization.Transient
    val localCommunityIntent: LocalCommunityIntent = LocalCommunityIntent.UNANSWERED,

    /**
     * **Be scored** — CC#46 `analyze`. The peer may SCORE your traces, which is
     * what builds reputation. A SEPARATE grant on the opposite edge: granting
     * one does not grant the other. OFF until the person turns it on: CC 4.5.13
     * says a grant to a peer starts unanswered and is never preselected
     * (CSD-088). It is only sent at all when traces are, and its three named
     * costs are on screen beside it.
     */
    val traceAnalyze: Boolean = false,

    /**
     * **Run without AI** — writes `CIRIS_SERVICES_DISABLED=true`, the same state
     * `POST /v1/system/llm/ciris-services/disable` produces, which is what keeps
     * `llm_service` optional at boot.
     *
     * NEVER a default. Defaulting it on would disable a working agent on capable
     * hardware and turn off CIRIS services on the platforms where they are the
     * entire point.
     */
    val runWithoutAi: Boolean = false,

    // Public API Services (Navigation & Weather)
    // Email included in User-Agent header for Nominatim (OSM) and weather.gov (NOAA)
    // Required by their usage policies for contact if issues arise
    // Default to support@ciris.ai so users don't need to enter email
    val publicApiEmail: String = "support@ciris.ai",
    val publicApiServicesEnabled: Boolean = false,

    // V1.9.7: Template selection (Advanced Settings)
    val availableTemplates: List<AgentTemplateInfo> = emptyList(),
    val selectedTemplateId: String = DEFAULT_TEMPLATE_ID,
    val showAdvancedSettings: Boolean = false,
    val templatesLoading: Boolean = false,
    // The template list could not be READ. Distinct from an empty list: an
    // empty list is the agent saying "no templates", this is the client not
    // knowing. The step says which, and the default template is used either way.
    val templatesError: Boolean = false,

    // Adapter configuration
    // Available adapters from /v1/setup/adapters
    val availableAdapters: List<CommunicationAdapter> = emptyList(),
    // IDs of adapters that will be enabled (api is always included)
    val enabledAdapterIds: Set<String> = setOf("api"),
    // Loading state for adapter list
    val adaptersLoading: Boolean = false,
    // The optional-feature list could not be read (not "there are none").
    val adaptersError: Boolean = false,

    // Tool disclosure (#941): exactly what each adapter choice grants the agent,
    // generated server-side from the live tool services. Disclosure only --
    // wide tool access is intended and nothing here gates or defaults anything off.
    // null = not fetched (or fetch failed); the UI must say so rather than imply
    // that a choice grants nothing.
    @kotlinx.serialization.Transient
    val toolDisclosure: ToolDisclosureReport? = null,
    val toolDisclosureLoading: Boolean = false,
    // The disclosure request FAILED, as opposed to not having run yet. Both leave
    // [toolDisclosure] null; only this one may say "could not be listed".
    val toolDisclosureError: Boolean = false,
    // Adapter ids (and always-on group ids) whose tool list is expanded
    val expandedToolDisclosureIds: Set<String> = emptySet(),

    // Adapter wizard state (for adapters that require configuration)
    // This mirrors AdaptersViewModel's wizard state for use during setup
    val showAdapterWizard: Boolean = false,
    val adapterWizardType: String? = null,  // Adapter type being configured (e.g., "home_assistant")
    @kotlinx.serialization.Transient
    val loadableAdaptersData: LoadableAdaptersData? = null,
    @kotlinx.serialization.Transient
    val adapterWizardSession: ConfigSessionData? = null,
    val adapterWizardError: String? = null,
    val adapterWizardLoading: Boolean = false,
    @kotlinx.serialization.Transient
    val adapterDiscoveredItems: List<DiscoveredItemData> = emptyList(),
    val adapterDiscoveryExecuted: Boolean = false,
    val adapterOAuthUrl: String? = null,
    val adapterAwaitingOAuthCallback: Boolean = false,
    @kotlinx.serialization.Transient
    val adapterSelectOptions: List<SelectOptionData> = emptyList(),
    // Map of adapterId -> completed configuration for adapters configured during setup
    val configuredAdapterData: Map<String, Map<String, String>> = emptyMap(),

    // Validation state
    val isValidating: Boolean = false,
    val validationError: String? = null,

    // Submission state
    val isSubmitting: Boolean = false,
    val submissionError: String? = null
) {
    /**
     * **Did this user authenticate through an external provider?** — the ONE
     * derivation, because answering it twice is what broke setup.
     *
     * `/v1/setup/complete` computes `is_oauth_user = bool(oauth_provider)` and,
     * when true, GENERATES a random password for an account that will never use
     * one. When false it refuses with *"New user password must be at least 8
     * characters"* — correct for a password account, and nonsense to someone who
     * has just signed in with Google.
     *
     * The two call sites disagreed. The CIRIS-proxy branch passed
     * [oauthProvider] straight through; the BYOK branch required
     * `isGoogleAuth && googleUserId != null`. So a BYOK user who signed in with
     * OAuth, but whose provider returned no subject id, read as a PASSWORD user
     * and was asked mid-wizard for a password they had never set.
     *
     * [googleUserId] is evidence about WHICH account, not about WHETHER OAuth
     * happened, so it must not gate this. [isGoogleAuth] is the authoritative
     * signal and covers Apple too — it is set from `isAuth` for both providers,
     * despite the name.
     *
     * HA add-on mode counts: SUPERVISOR_TOKEN is external auth with no password
     * either.
     */
    val isExternalAuth: Boolean
        get() = isGoogleAuth || isHAAddonMode

    /**
     * The provider to send as `oauth_provider`, or null for a genuine password
     * account. Paired with [isExternalAuth] so the flag and the value cannot
     * disagree.
     */
    val effectiveOAuthProvider: String?
        get() = when {
            isHAAddonMode -> "home_assistant"
            isGoogleAuth -> oauthProvider
            else -> null
        }

    /**
     * Check if using CIRIS proxy mode.
     * Source: SetupViewModel.kt:125-127
     */
    fun useCirisProxy(): Boolean {
        return setupMode == SetupMode.CIRIS_PROXY
    }

    /**
     * Did the founder self-declare the `minor` (under-18) age band?
     *
     * When true the minor-stewardship rule (CC 0.5.1 §2580) applies: the minor
     * MUST NOT self-claim ownership and must instead hand an over-18 adult a
     * stewardship request. Drives the AGE_RANGE step's under-18 branch and the
     * fail-secure skip of the local-node self-claim on COMPLETE.
     */
    fun isMinorBand(): Boolean {
        // Declining is treated exactly as `minor`, stewardship included. Anything
        // less would make declining cost the subject their protections, and a
        // decline that costs you something is not a right — it is a toll. The
        // difference between the two lives in what is RECORDED, not in how the
        // subject is treated: see AgeRangeSetupState.declined.
        return ageRange.selectedBandToken == "minor" || ageRange.declined
    }

    /**
     * Will completion announce THIS device to the federation?
     *
     * Announce is per device (CIRISServer#655): only the devices a person
     * announced are public, and they are exactly the devices people can reach
     * them through. It is not offered to an under-18 or undeclared account —
     * the constitution says minors are not discoverable by unconnected adults
     * (CIRISConstitution#111), and the server's limit for them has not landed —
     * so the switch is hidden for them and this reads false whatever the
     * switch last held. The claim reads THIS, never [announceOwnership] alone.
     */
    fun announcesThisDevice(): Boolean = announceOwnership && !isMinorBand()

    /**
     * Check if local user account fields should be shown.
     * Source: SetupViewModel.kt:133-135
     */
    fun showLocalUserFields(): Boolean {
        return !isGoogleAuth
    }

    /**
     * The keyless LLM providers — on-device inference and local inference
     * servers. Mirrors the backend's own whitelist (`KEYLESS_LLM_PROVIDERS` in
     * `routes/setup/complete.py`); a provider outside this set with no key is
     * not a configuration, it is an unfinished one.
     */
    fun isKeylessLlmProvider(): Boolean {
        val p = llmProvider.lowercase()
        return p == "localai" || p == "local" || p == "local_inference" ||
            p == "mobile_local" || p.startsWith("mobile local") || p.startsWith("local inference")
    }

    /**
     * Does the AI screen currently describe something that will actually run?
     *
     * "Run without AI" counts — it is an explicit, complete answer that writes
     * `CIRIS_SERVICES_DISABLED=true`. The untouched default (provider "OpenAI",
     * no key) does not.
     */
    fun hasUsableLlmChoice(): Boolean = when {
        runWithoutAi -> true
        setupMode == SetupMode.CIRIS_PROXY -> isGoogleAuth && googleIdToken != null
        llmProvider.isEmpty() -> false
        isKeylessLlmProvider() -> true
        else -> llmApiKey.isNotEmpty()
    }

    /**
     * Check if current step is valid and can proceed to next.
     */
    fun canProceedFromCurrentStep(): Boolean = when (currentStep) {
        // Screen 1 asks four things; three of them can block. The fed-ID needs a
        // valid, non-generic name (or an already-minted identity), the local
        // account needs a matching password pair, and a self-declared MINOR must
        // have generated a stewardship request first — that last one is
        // fail-secure (CC 0.5.1 §2580): an under-18 founder must not self-claim.
        // The age question must be ANSWERED; "prefer not to say" is an answer.
        SetupStep.YOU -> when (identityPath) {
            null -> false
            IdentityPath.EXISTING -> canProceedAddingThisDevice()
            IdentityPath.NEW -> {
            // Age now leads the YOU step and is REQUIRED — it also seeds the fed-ID
            // and the minor-stewardship gate, so nothing below it can be judged
            // until it's answered.
            // An ANSWER is required, not a band. Declining is an answer.
            val ageOk = ageRange.selectedBandToken != null || ageRange.declined
            val fedIdOk = federationIdentity.minted ||
                federationIdentity.admitted ||
                federationIdentity.isLabelValid()
            val accountOk = if (showLocalUserFields()) {
                username.isNotEmpty() && userPassword.length >= 8 &&
                    userPassword == userPasswordConfirm
            } else {
                true
            }
            val stewardshipOk = !isMinorBand() || minorStewardship.requested
            ageOk && fedIdOk && accountOk && stewardshipOk
            }
        }

        // CC 4.5.13: a choice the node does not need in order to run never blocks
        // the person. Send traces starts unanswered and is never preselected;
        // left unanswered it is deferred and NOTHING is sent (setup only writes
        // the grant on a yes), the same effect as "no" with no answer recorded.
        SetupStep.JOIN_FEDERATION -> consentDisclosureShown

        // CC 4.5.13: nothing here is needed for the node to run, so a failed or unanswered read never blocks Next.
        SetupStep.PRIVACY -> privacy.canProceed()

        SetupStep.AI -> hasUsableLlmChoice()

        SetupStep.COMPLETE -> true
    }

    /**
     * Why the local account blocks Next, or null. One author for both paths
     * that ask it: the new-ID path, and the add-device path with an agent.
     */
    private fun localAccountError(): String? = when {
        username.isEmpty() -> LocalizationHelper.getString("setup_validation_username_required")
        // Reject 'admin' client-side (the backend reserves it — see
        // api/routes/setup/models.py) so the user gets an inline error
        // now instead of a 422 at completeSetup after the whole wizard.
        username.trim().lowercase() == "admin" ->
            LocalizationHelper.getString("setup_validation_username_reserved")
        userPassword.isEmpty() -> LocalizationHelper.getString("setup_validation_password_required")
        userPassword.length < 8 -> LocalizationHelper.getString("setup_validation_password_length")
        userPassword != userPasswordConfirm -> LocalizationHelper.getString("setup_validation_password_mismatch")
        else -> null
    }

    /**
     * The add-device path's YOU step: the person's fedID is entered and, with an
     * agent, the local account is filled. The request is NOT sent here: the
     * device sends it at the LAST step of the wizard (Eric, 2026-12-04). NO fedID
     * name and no age band: the identity is the existing one and its age is
     * already recorded on it; the server names it once the approval verifies.
     */
    private fun canProceedAddingThisDevice(): Boolean {
        val accountOk = if (false) {
            username.isNotEmpty() && userPassword.length >= 8 && userPassword == userPasswordConfirm
        } else {
            true
        }
        return (addDevice.contact.isNotBlank() || addDevice.phase.inFlight) && accountOk
    }

    /**
     * Does this setup create a local admin account?
     *
     * For OAuth users (Google/Apple) the WA identity comes from the provider,
     * and HA addon mode authenticates via SUPERVISOR_TOKEN — both bypass local
     * username/password. Everyone else needs the first human user created
     * before COMPLETE, or the wizard ships an empty `admin_password` to
     * /v1/setup/complete and the desktop login fails (the 2.7.5 incident).
     */
    fun needsLocalAccountStep(): Boolean {
        if (isGoogleAuth) return false
        if (isHAAddonMode) return false
        // CIRIS_PROXY without isGoogleAuth shouldn't really exist (the proxy
        // mode requires Google/Apple), but be defensive — only require the
        // local-account step when the user is actually password-bound.
        return setupMode == SetupMode.BYOK || setupMode == SetupMode.LOCAL_ON_DEVICE
    }

    /**
     * Get validation error for current step — the reason Next is disabled.
     */
    fun getStepValidationError(): String? = when (currentStep) {
        SetupStep.YOU -> if (identityPath == null) {
            LocalizationHelper.getString("mobile.setup_path_required")
        } else if (identityPath == IdentityPath.EXISTING) {
            // The request first, then (with an agent) the local account: Next
            // is disabled for either, and a disabled Next must say why (Codex,
            // PR #189).
            when {
                addDevice.contact.isBlank() && !addDevice.phase.inFlight -> LocalizationHelper.getString("mobile.add_device_contact_first")
                else -> null
            }
        } else {
            val fedIdError = if (federationIdentity.minted || federationIdentity.admitted) {
                null
            } else {
                val trimmed = federationIdentity.label.trim()
                when {
                    trimmed.isEmpty() ->
                        LocalizationHelper.getString("setup_validation_fedid_label_required")
                    trimmed.lowercase() in FederationIdentitySetupState.REJECTED_GENERIC_LABELS ->
                        LocalizationHelper.getString("setup_validation_fedid_label_generic")
                    else -> null
                }
            }
            val accountError = if (showLocalUserFields()) localAccountError() else null
            val stewardshipError = if (isMinorBand() && !minorStewardship.requested) {
                LocalizationHelper.getString("setup_validation_minor_steward_required")
            } else {
                null
            }
            // Age is the first thing asked now, so its "please choose" is the first
            // reason surfaced when Next is disabled.
            val ageError = if (ageRange.selectedBandToken == null && !ageRange.declined) {
                LocalizationHelper.getString("setup_validation_age_required")
            } else {
                null
            }
            ageError ?: fedIdError ?: accountError ?: stewardshipError
        }

        SetupStep.JOIN_FEDERATION -> null

        // Next is never held by a missing answer here: the node's defaults stand unless the person changes them.
        SetupStep.PRIVACY -> null

        SetupStep.AI -> when {
            runWithoutAi -> null
            // "Google sign-in is required" told a SIGNED-IN user to sign in.
            //
            // The desktop browser-handoff path forwards the provider's ID token
            // when the node sends one (CIRISApp: idToken = collected.idToken,
            // CIRISServer#434 / ciris-server 0.5.177+). An older node — or a
            // provider that issues no ID token — leaves isGoogleAuth true while
            // googleIdToken is null, and the old single check read that as
            // "not signed in".
            //
            // The token still genuinely matters: CIRIS_PROXY sends it AS the LLM
            // api_key (SetupViewModel: llm_api_key = googleIdToken ?: ""), so
            // waving a null through would configure the proxy with an EMPTY key
            // and fail later, further from the cause. Two states, two messages.
            setupMode == SetupMode.CIRIS_PROXY && !isGoogleAuth ->
                LocalizationHelper.getString("setup_validation_google_required")
            setupMode == SetupMode.CIRIS_PROXY && googleIdToken == null ->
                LocalizationHelper.getString("setup_validation_proxy_needs_token")
            llmProvider.isEmpty() -> LocalizationHelper.getString("setup_validation_select_provider")
            !isKeylessLlmProvider() && llmApiKey.isEmpty() ->
                LocalizationHelper.getString("setup_validation_api_key_required")
            else -> null
        }

        SetupStep.COMPLETE -> null
    }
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

/** The person said yes to traces but did not tick "be scored", so no analysis grant was sent. */
const val ANALYSIS_NOT_ASKED = "analysis.not_asked"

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
