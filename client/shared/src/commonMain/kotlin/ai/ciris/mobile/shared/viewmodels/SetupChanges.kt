package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.LocationResultData
import ai.ciris.mobile.shared.models.SetupOptions
import ai.ciris.mobile.shared.models.SetupOptionsBody

/**
 * **Everything the person answered in first run, as one value** (CIRISClient#384, the brief of 2026-12-10).
 *
 * The steps (You · Secure · Private · Your agent · Review and apply) only ever replace this value. Nothing in
 * it is sent anywhere until [SetupViewModel.apply] hands it to the apply chain ([SetupApplyRunner]), which is
 * the one place first run writes to the node. Secrets in it (the held provider token, the password, an API
 * key) are left out of [toString], so a log of the state never carries them.
 */
data class SetupChanges(
    // ── You ──────────────────────────────────────────────────────────────────────────────────────
    /** A new CIRIS ID, or this device joining one the person already has ("Already use CIRIS on another device?"). */
    val path: IdentityPath = IdentityPath.NEW,
    /** How the owner signs in. [SignInChoice.None] until a provider sign-in is held or the local form is chosen. */
    val signIn: SignInChoice = SignInChoice.None,
    /** The person's name. Prefilled from a provider's display name (never its raw user id, #361), always editable. It names the CIRIS ID. */
    val name: String = "",
    /** True once the person edited [name]; a later provider sign-in no longer overwrites it. */
    val nameEdited: Boolean = false,
    /** Required on the new-ID path. Null = not answered. */
    val age: AgeAnswer? = null,

    // ── Secure ───────────────────────────────────────────────────────────────────────────────────
    /** "Require sign-in every time". Null = the platform's default ([SetupBuild.signInAlwaysRequired] wins). */
    val requireSignInEveryTime: Boolean? = null,
    /** Advanced. A name for this device (e.g. "Mac mini"); optional. Kept on this device and used as the add-device label. */
    val deviceName: String = "",
    /** Advanced. "Use a hardware key or load an existing identity from storage". The hardware controls exist only on Review, and only when this is ticked. */
    val useHardwareOrStoredIdentity: Boolean = false,
    /** The controls Review shows when [useHardwareOrStoredIdentity] is ticked. Ignored when it is not. */
    val hardware: HardwareChoices = HardwareChoices(),

    // ── Private ──────────────────────────────────────────────────────────────────────────────────
    /** Who can find and reach you. Visible is ON and recommended (CC 4.5.13; Eric 2026-12-05). Not offered under 18. */
    val visibility: Visibility = Visibility.VISIBLE,
    val privacy: PrivacyAnswers = PrivacyAnswers(),
    /** "Where are you?" Optional, and never an answer to whether it is shared ([PrivacyAnswers.localCommunity]). */
    val place: PlaceAnswer = PlaceAnswer(),
    /** "Share its traces?" On the agent step, or under Private's Advanced on a build with no agent step. */
    val traces: TraceAnswers = TraceAnswers(),

    // ── Your agent ───────────────────────────────────────────────────────────────────────────────
    val agent: AgentAnswers = AgentAnswers(),
) {
    /** The hardware choices that apply: none unless the checkbox was ticked. */
    val effectiveHardware: HardwareChoices get() = if (useHardwareOrStoredIdentity) hardware else HardwareChoices()

    /**
     * **Under 18 on the new-ID path: first run is refused** (Eric 2026-12-11, CIRISClient#357). The person who
     * looks after a node or an agent has to be an adult (CC 3.2), and there is no support for minors yet. Nothing
     * is made, claimed, signed or sent: step 1 draws the refusal, and neither Next nor Apply goes past it
     * ([SetupAnswer.ADULT_REQUIRED]). The question stays above the refusal and may be answered again; nothing is
     * kept on the device for the answer, so a relaunch asks it afresh. The earlier path (the claim skipped,
     * an adult asked to be the steward) is gone, and so is the third answer, "Prefer not to say".
     */
    val refusedAsMinor: Boolean get() = path == IdentityPath.NEW && age == AgeAnswer.UNDER_18

    /** The custody the mint asks for: an explicit backend, else a hardware second factor means `pkcs11`, else the node's ladder. */
    val mintBackend: String?
        get() = effectiveHardware.backend ?: if (effectiveHardware.secondFactor) "pkcs11" else null

    /**
     * The invariants every edit keeps, applied after each one so a step cannot leave the value half-changed:
     * scoring lives only under a Yes to traces, hosted AI only with a provider sign-in, a local password only on
     * the local form, and an unchecked hardware box drops nothing the person typed (it is just not applied).
     */
    fun normalized(): SetupChanges {
        val provider = signIn is SignInChoice.Provider
        val agentFixed = if (!provider && agent.llm.mode == LlmMode.HOSTED) agent.copy(llm = agent.llm.copy(mode = null)) else agent
        val tracesFixed = if (traces.share != true && traces.beScored != null) traces.copy(beScored = null) else traces
        return copy(agent = agentFixed, traces = tracesFixed)
    }

    override fun toString(): String =
        "SetupChanges(path=$path, signIn=$signIn, name=${if (name.isBlank()) "<blank>" else "<set>"}, age=$age, " +
            "requireSignIn=$requireSignInEveryTime, deviceName=${if (deviceName.isBlank()) "<blank>" else "<set>"}, " +
            "hardware=$useHardwareOrStoredIdentity/$hardware, visibility=$visibility, privacy=$privacy, place=$place, traces=$traces, agent=$agent)"
}

/** How the owner signs in to this device. */
sealed interface SignInChoice {
    /** Nothing chosen yet: step 1 shows the provider buttons (or the local form when there are none). */
    data object None : SignInChoice

    /**
     * A provider sign-in (Apple or Google) whose ID token is HELD, not exchanged: the node is told at Apply,
     * through the claim (the owner's provider pair is stamped on the owner's record) and, only when the claim
     * returns no session, by exchanging [idToken] then. [subject] is the provider's stable id, sent with the
     * claim; it is never shown. [displayName] is what prefills the name.
     */
    data class Provider(
        val provider: String,
        val idToken: String?,
        val subject: String?,
        val email: String?,
        val displayName: String?,
        /**
         * A browser sign-in the node verified and HELD (CIRISServer#980), on a platform with no native control:
         * the one-use value Apply presents to `POST /v1/auth/native/{provider}`, and when it lapses. Null for a
         * native sign-in, whose [idToken] is exchanged instead.
         */
        val hold: HeldSignIn? = null,
    ) : SignInChoice {
        override fun toString(): String =
            "Provider($provider, token=${if (idToken.isNullOrBlank()) "<none>" else "<held>"}, subject=${if (subject == null) "<none>" else "<set>"}" +
                (if (hold != null) ", hold=$hold" else "") + ")"
    }

    /** A username and password on this device's node ("Set up without Apple/Google"). */
    data class Local(
        val username: String = "",
        val password: String = "",
        val confirm: String = "",
    ) : SignInChoice {
        override fun toString(): String =
            "Local(username=${if (username.isBlank()) "<blank>" else "<set>"}, password=${if (password.isEmpty()) "<empty>" else "<set>"})"
    }

    /** Signed in by the host (Home Assistant add-on, SSO): no account is asked for here. */
    data object External : SignInChoice
}

/**
 * A held browser sign-in's redemption (CIRISServer#980): [value] is one-use and the node forgets it at
 * [expiresAtMs] (30 minutes after the node held it, or on a restart). Never printed.
 */
class HeldSignIn(val value: String, val expiresAtMs: Long) {
    override fun toString(): String = "HeldSignIn(<held>, expiresAtMs=$expiresAtMs)"
    override fun equals(other: Any?): Boolean = other is HeldSignIn && other.value == value && other.expiresAtMs == expiresAtMs
    override fun hashCode(): Int = value.hashCode() * 31 + expiresAtMs.hashCode()
}

/**
 * The age question's two answers (Eric 2026-12-11, CIRISClient#357): 18 or older, which first run goes on with
 * and Apply records, and under 18, which first run refuses ([SetupChanges.refusedAsMinor]). There is no third
 * answer: setup does not finish without one of these.
 */
enum class AgeAnswer {
    ADULT, UNDER_18;

    /** The band POST /v1/self/age takes ([AgeBandWire]). Only `adult` is ever sent: under 18 is refused before anything is. */
    val wireToken: String get() = when (this) {
        ADULT -> "adult"
        UNDER_18 -> "minor"
    }
}

/** Who can find and reach you. */
enum class Visibility {
    /** Visible to the network (the default; a device that is not visible gets no service from the network). */
    VISIBLE,
    /** Only people I add. */
    NOT_VISIBLE,
}

/** The custody choices Review offers when the hardware checkbox was ticked. All optional; none means the node's ladder. */
data class HardwareChoices(
    /** `pkcs11` (YubiKey), `platform-sealed` (TPM / Secure Enclave), `software`, or null for the node's default. */
    val backend: String? = null,
    /** A hardware second factor: with no explicit [backend], the mint asks for `pkcs11`. */
    val secondFactor: Boolean = false,
    /** Link an existing key on a token: its key id or name. Blank = make a new one. */
    val linkExistingKey: String = "",
    /** Load an existing identity from this folder (a USB keyset). Null = none chosen. Looked at with [SetupViewModel.inspectKeysetDir], loaded only at Apply. */
    val importDir: String? = null,
)

/** The Private step's Advanced answers. Each one left untouched keeps the node's own default. */
data class PrivacyAnswers(
    /** "Hide when I'm active": the node's position id, or null for the node's suggestion. */
    val shapingPick: String? = null,
    /** "Help others connect" turned off. */
    val relayOff: Boolean = false,
    /** The anonymous tier picked (only where the node says it is available). */
    val anonymousPick: Boolean = false,
    /** The anonymous line was tapped while the node refuses it: its refusal is shown, nothing is picked. */
    val anonymousAsked: Boolean = false,
    /** "Rough location": local communities tied to where you are. Kept on this device only. */
    val localCommunity: LocalCommunityIntent = LocalCommunityIntent.UNANSWERED,
)

/**
 * "Where are you?" ([text] as it stands in the field). [found] is the place picked from the AI assistant's city list; typing
 * again lets it go. On a device with no assistant there is no list, and [text] is all there is.
 */
data class PlaceAnswer(val text: String = "", val found: LocationResultData? = null) {
    /** Never printed: it says where a person is. */
    override fun toString(): String = if (found != null) "<picked>" else if (text.isBlank()) "<blank>" else "<typed>"
}

/** The traces question and, only after a Yes, "be scored". Both start unanswered (CC 4.5.13); unanswered sends nothing. */
data class TraceAnswers(
    val share: Boolean? = null,
    val beScored: Boolean? = null,
) {
    val scored: Boolean get() = share == true && beScored == true
}

/** Hosted AI (the CIRIS proxy, paid with the provider sign-in) or the person's own provider. */
enum class LlmMode { HOSTED, OWN }

data class LlmAnswers(
    /** Null until chosen. HOSTED is offered only with a provider sign-in. */
    val mode: LlmMode? = null,
    /** Canonical provider id (`openai`, `anthropic`, `local`, `mobile_local`, ...). */
    val provider: String = "",
    val apiKey: String = "",
    val baseUrl: String = "",
    val model: String = "",
) {
    /** On-device inference and local servers need no key (the agent's `KEYLESS_LLM_PROVIDERS`). */
    val keyless: Boolean
        get() = runsWithoutKey(provider)

    /** Where it is asked, for the check, the list of models and the finished setup alike; null while nobody said where. */
    val address: String? get() = if (provider.isBlank()) null else providerAddress(provider, baseUrl)

    /**
     * The person says where it is: "Another provider" (the agent's `other`), and a server they run. The agent sends the
     * key to the address it is given and, with none, to OpenAI's, so Next waits for one (CSD-083 `base_url`). Every other
     * provider has its own address, and the step draws no field for it.
     */
    val needsBaseUrl: Boolean
        get() = provider.isNotBlank() && ownAddressOf(provider) == null && canonicalProviderId(provider) != LOCAL_ON_DEVICE_PROVIDER_ID

    /** The step draws a model field for it: every provider but the model on this device (CIRISClient#600). */
    val needsModel: Boolean
        get() {
            val p = provider.lowercase()
            return p.isNotBlank() && p != LOCAL_ON_DEVICE_PROVIDER_ID && !p.startsWith("mobile local")
        }

    override fun toString(): String =
        "LlmAnswers(mode=$mode, provider=$provider, key=${if (apiKey.isEmpty()) "<none>" else "<set>"}, model=$model)"
}

/** The agent step. Present only on a build that can run an agent. */
data class AgentAnswers(
    /** "Want an AI assistant?" Null = not answered. No = the agent runs without AI (`run_without_ai`). */
    val wantsAssistant: Boolean? = null,
    val llm: LlmAnswers = LlmAnswers(),
    // Advanced: tools and adapters.
    val templateId: String = DEFAULT_TEMPLATE_ID,
    /** Adapters to enable; `api` is always in the set. */
    val enabledAdapterIds: Set<String> = setOf("api"),
    /** The assistant's free tools as they are drawn; null until they were read. */
    val freeTools: FreeToolList? = null,
    /** What the person answered, by tool id; a tool that isn't in it stands as its list says. */
    val toolAnswers: Map<String, Boolean> = emptyMap(),
    val preferredLanguage: String = "en",
) {
    val runWithoutAi: Boolean get() = wantsAssistant == false

    /** Whether [tool] is on: the person's answer, else where it starts. */
    fun isOn(tool: FreeTool): Boolean = toolAnswers[tool.id] ?: startsOn(tool)

    /**
     * Where the list starts it; web search only with CIRIS hosted AI (the owner, 2026-12-31: "web search is only on by
     * default if they are using CIRIS provided services"). With a provider of their own it is there, and off.
     */
    private fun startsOn(tool: FreeTool): Boolean = tool.defaultOn && (tool.id != WEB_SEARCH || llm.mode == LlmMode.HOSTED)

    /** Adapters with a switch of their own, or that the assistant listed as a free tool without a name here: never a chip. */
    val askedApart: Set<String> get() = FREE_TOOL_TITLES.keys + freeTools?.unnamed.orEmpty()

    /** What the assistant starts with: the chosen features, and of the free tools those that are drawn and on. */
    val adapters: List<String>
        get() = (enabledAdapterIds - askedApart).toList() +
            (if (wantsAssistant == true) freeTools?.tools.orEmpty().filter(::isOn).map { it.id } else emptyList())
}

/** What the Private step sends, built from the node's options as read and the person's answers. Null = nothing to send. */
fun SetupChanges.privacyBody(options: SetupOptions?, adult: Boolean): SetupOptionsBody? =
    SetupPrivacyState(
        read = if (options != null) PrivacyRead.OK else PrivacyRead.FAILED,
        options = options,
        shapingPick = privacy.shapingPick,
        relayOff = privacy.relayOff,
        anonymousPick = privacy.anonymousPick,
        anonymousAsked = privacy.anonymousAsked,
    ).bodyFor(announce = visibility == Visibility.VISIBLE, adult = adult)
