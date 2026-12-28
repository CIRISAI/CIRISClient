package ai.ciris.mobile.shared.viewmodels

/**
 * **Which steps first run has, and what each still needs** (the brief of 2026-12-10, CIRISClient#384).
 *
 * Pure functions of the build and the [SetupChanges]: a step that does not apply is absent (not greyed) and
 * is not counted; [missing] lists the required answers not yet given in the order the screen draws them, so
 * Next can scroll to the first. Nothing here reads or writes the node.
 */
enum class WizardStep { YOU, SECURE, PRIVATE, AGENT, REVIEW }

/**
 * What this build and this platform offer. Fixed for the wizard's life ([SetupViewModel] is keyed on it).
 */
data class SetupBuild(
    /** The attached node carries an agent (the probed `ClientMode`, CIRISServer#479): the agent step exists. */
    val hasAgent: Boolean,
    /**
     * Sign-in is required every time and cannot be turned off here: desktop, web, and a node on another
     * machine. Off by default and changeable on Android and iOS.
     */
    val signInAlwaysRequired: Boolean,
    /** The platform has a native provider control (Sign in with Apple on iOS, Google on Android). */
    val nativeProviderSignIn: Boolean,
    /** Home Assistant add-on / SSO: the host signed the person in, so step 1 asks for no account. */
    val haAddon: Boolean = false,
    /** The providers this platform may offer at all ([signInProvidersOn]); the node's list is narrowed to these. */
    val signInProviders: Set<String> = ALL_SIGN_IN_PROVIDERS,
)

/** Where the app runs, as far as provider sign-in tells platforms apart. */
enum class SignInPlatform { IOS, ANDROID, MACOS, DESKTOP_OTHER, WEB }

val ALL_SIGN_IN_PROVIDERS: Set<String> = setOf("apple", "google")

/**
 * Which provider sign-ins a platform may offer (CIRISClient#389): Sign in with Apple on iOS and macOS
 * only, Google everywhere except iOS. This is the most a platform offers; what is drawn is still only
 * what the node serves there (`signin-state`), so macOS shows Apple only where a node lists it
 * (`web_login` and `web_hold`, CIRISServer#981).
 */
fun signInProvidersOn(platform: SignInPlatform): Set<String> = when (platform) {
    SignInPlatform.IOS -> setOf("apple")
    SignInPlatform.MACOS -> setOf("apple", "google")
    SignInPlatform.ANDROID, SignInPlatform.DESKTOP_OTHER, SignInPlatform.WEB -> setOf("google")
}

/**
 * The sign-ins to draw, of those the node [listed] and this platform [allowed], from the top down. The node's order says
 * nothing: Apple stands first where it is allowed at all, which is Apple's own computers and phones. A provider the
 * device's [owner] is known to use stands before it: an owner who signs in with Google isn't led to Apple by the order.
 */
fun signInsToOffer(listed: List<String>?, allowed: Set<String>, owner: String? = null): List<String> {
    val here = listed.orEmpty().map { it.trim().lowercase() }.toSet()
    return listOf("apple", "google").filter { it in here && it in allowed }.sortedBy { if (it == owner?.trim()?.lowercase()) 0 else 1 }
}

/** How the owner of this node signs in, as far as hosted AI needs to know (CIRISClient#389). */
enum class HostedAiOffer {
    /** The owner signs in with Google or Apple: hosted AI may be turned on. */
    OFFERED,
    /** The owner signs in locally (a password): hosted AI is absent, with one sentence saying why. */
    LOCAL_OWNER,
    /** The node has not said how its owner signs in: nothing is offered and nothing is claimed. */
    UNKNOWN,
}

/**
 * Hosted AI is for an owner who signed in with Google or Apple, and there is no linking step for a
 * local-login owner (CIRISClient#389, narrowed 2026-12-10). [hint] is `GET /v1/auth/owner-hint`, whose
 * `oauth_provider` is null for a password owner; null [hint] is a read that failed or a node with no owner.
 */
fun hostedAiOfferFor(hint: ai.ciris.mobile.shared.models.OwnerHint?): HostedAiOffer = when {
    hint == null -> HostedAiOffer.UNKNOWN
    hint.oauth_provider?.lowercase() in ALL_SIGN_IN_PROVIDERS -> HostedAiOffer.OFFERED
    else -> HostedAiOffer.LOCAL_OWNER
}

/**
 * One required answer, named. The order of the entries is the order the steps draw them, so the first
 * missing one is the one to scroll to.
 */
enum class SetupAnswer(val step: WizardStep) {
    // You, new-ID path.
    SIGN_IN(WizardStep.YOU),
    NAME(WizardStep.YOU),
    /** The name is one of the generic defaults that would collide across devices (`ciris-client`, ...). */
    NAME_GENERIC(WizardStep.YOU),
    AGE(WizardStep.YOU),
    /**
     * Not a missing answer: the answer was "Under 18", and first run is refused ([SetupChanges.refusedAsMinor]).
     * While it stands nothing else on the step is asked for, and neither Next nor Apply goes past step 1.
     */
    ADULT_REQUIRED(WizardStep.YOU),
    USERNAME(WizardStep.YOU),
    /** `admin` is reserved by the agent. */
    USERNAME_RESERVED(WizardStep.YOU),
    PASSWORD(WizardStep.YOU),
    /** Shorter than [MIN_PASSWORD]. */
    PASSWORD_SHORT(WizardStep.YOU),
    PASSWORD_MISMATCH(WizardStep.YOU),
    // You, add-a-device path.
    /** The CIRIS ID of the person's other device, when no request is live yet. */
    ADD_DEVICE_CONTACT(WizardStep.YOU),
    // Your agent.
    WANTS_ASSISTANT(WizardStep.AGENT),
    /** Yes to an assistant, and no way to run it chosen yet (hosted or a provider). */
    LLM_MODE(WizardStep.AGENT),
    LLM_PROVIDER(WizardStep.AGENT),
    LLM_API_KEY(WizardStep.AGENT),
    /** The address of a provider that has none of its own ([LlmAnswers.needsBaseUrl]): without it the key would go to OpenAI. */
    LLM_BASE_URL(WizardStep.AGENT),
    /**
     * The model the assistant will use, wherever the step draws the model field (every provider but the model on this
     * device). The agent checks that exact model and refuses a blank one without a call (CIRISClient#600), and it will
     * not guess one, so Next waits for it: typed, or picked from the provider's list.
     */
    LLM_MODEL(WizardStep.AGENT),
    /** Hosted AI with a provider sign-in that returned no token the hosted service can use. */
    HOSTED_NEEDS_TOKEN(WizardStep.AGENT),
    ;

    companion object {
        const val MIN_PASSWORD = 8
    }
}

/** The steps present for this build and these answers, in order. */
fun presentSteps(build: SetupBuild, changes: SetupChanges): List<WizardStep> = buildList {
    // Who the person is, how they sign in and who sees them was settled at the first setup.
    if (changes.path == IdentityPath.OWNER) { add(WizardStep.AGENT); add(WizardStep.REVIEW); return@buildList }
    add(WizardStep.YOU)
    add(WizardStep.SECURE)
    add(WizardStep.PRIVATE)
    if (build.hasAgent) add(WizardStep.AGENT)
    add(WizardStep.REVIEW)
}

/** Hosted AI is offered only with a provider sign-in: a local login cannot pay for it. */
fun hostedAiOffered(changes: SetupChanges): Boolean = changes.signIn is SignInChoice.Provider

/** What "Require sign-in every time" is, after the platform's rule. */
fun requireSignInEffective(build: SetupBuild, changes: SetupChanges): Boolean =
    build.signInAlwaysRequired || (changes.requireSignInEveryTime ?: false)

/** Is the age shown as asked on this path? Only the new-ID path asks it; a joined ID already has one. */
fun ageAsked(changes: SetupChanges): Boolean = changes.path == IdentityPath.NEW

/**
 * The required answers of [step] not yet given, in screen order. Empty means Next may advance.
 *
 * [addDevice] is the one act allowed before Apply, whose state lives outside the change set.
 */
fun missing(
    step: WizardStep,
    build: SetupBuild,
    changes: SetupChanges,
    addDevice: AddDeviceSetupState = AddDeviceSetupState(),
): List<SetupAnswer> = buildList {
    when (step) {
        WizardStep.YOU -> when (changes.path) {
            IdentityPath.OWNER -> Unit
            IdentityPath.EXISTING ->
                if (changes.addDeviceContactMissing(addDevice)) add(SetupAnswer.ADD_DEVICE_CONTACT)
            IdentityPath.NEW -> {
                // Refused: nothing else is asked of a person first run does not go on for.
                if (changes.refusedAsMinor) { add(SetupAnswer.ADULT_REQUIRED); return@buildList }
                if (changes.signIn == SignInChoice.None && !build.haAddon) add(SetupAnswer.SIGN_IN)
                val name = changes.name.trim()
                when {
                    name.isEmpty() -> add(SetupAnswer.NAME)
                    name.lowercase() in GENERIC_NAMES -> add(SetupAnswer.NAME_GENERIC)
                }
                if (changes.age == null) add(SetupAnswer.AGE)
                val local = changes.signIn as? SignInChoice.Local
                if (local != null) {
                    when {
                        local.username.isBlank() -> add(SetupAnswer.USERNAME)
                        local.username.trim().lowercase() == "admin" -> add(SetupAnswer.USERNAME_RESERVED)
                    }
                    when {
                        local.password.isEmpty() -> add(SetupAnswer.PASSWORD)
                        local.password.length < SetupAnswer.MIN_PASSWORD -> add(SetupAnswer.PASSWORD_SHORT)
                    }
                    if (local.password.isNotEmpty() && local.password != local.confirm) add(SetupAnswer.PASSWORD_MISMATCH)
                }
            }
        }
        WizardStep.SECURE, WizardStep.PRIVATE, WizardStep.REVIEW -> Unit
        WizardStep.AGENT -> {
            if (!build.hasAgent) return@buildList
            val agent = changes.agent
            when (agent.wantsAssistant) {
                null -> add(SetupAnswer.WANTS_ASSISTANT)
                false -> Unit
                true -> when (agent.llm.mode) {
                    null -> add(SetupAnswer.LLM_MODE)
                    LlmMode.HOSTED -> {
                        val p = changes.signIn as? SignInChoice.Provider
                        if (p == null) add(SetupAnswer.LLM_MODE)
                        else if (p.idToken.isNullOrBlank()) add(SetupAnswer.HOSTED_NEEDS_TOKEN)
                    }
                    LlmMode.OWN -> {
                        if (agent.llm.provider.isBlank()) add(SetupAnswer.LLM_PROVIDER)
                        else if (!agent.llm.keyless && agent.llm.apiKey.isEmpty()) add(SetupAnswer.LLM_API_KEY)
                        else if (agent.llm.needsBaseUrl && agent.llm.baseUrl.isBlank()) add(SetupAnswer.LLM_BASE_URL)
                        else if (agent.llm.needsModel && agent.llm.model.isBlank()) add(SetupAnswer.LLM_MODEL)
                    }
                }
            }
        }
    }
}.sortedBy { it.ordinal }

/** The add-device path needs the other device's CIRIS ID, unless a request is already live. */
private fun SetupChanges.addDeviceContactMissing(addDevice: AddDeviceSetupState): Boolean =
    addDevice.contact.isBlank() && !addDevice.phase.inFlight && addDevice.phase != AddDevicePhase.SENDING &&
        addDevice.phase != AddDevicePhase.RETRYING && addDevice.phase != AddDevicePhase.UNSURE

/**
 * Names that must not name a CIRIS ID: the node launch's `--key-id` and the identity it derives by default.
 * Two machines minting under one of these collided distinct identities under one alias.
 */
val GENERIC_NAMES: Set<String> = setOf("ciris-client", "ciris-client-user")

/** "2 of 5": the position of [step] among the present steps, counted from 1. */
fun positionOf(step: WizardStep, steps: List<WizardStep>): Int = steps.indexOf(step) + 1

/** The step after [step], or null on the last. */
fun nextOf(step: WizardStep, steps: List<WizardStep>): WizardStep? = steps.getOrNull(steps.indexOf(step) + 1)

/** The step before [step], or null on the first. */
fun previousOf(step: WizardStep, steps: List<WizardStep>): WizardStep? = steps.indexOf(step).takeIf { it > 0 }?.let { steps[it - 1] }
