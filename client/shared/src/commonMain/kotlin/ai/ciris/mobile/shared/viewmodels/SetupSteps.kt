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
)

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
    /** Under 18: the steward request has not been made (or the node has not said it cannot take one). */
    STEWARD(WizardStep.YOU),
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
    /** Hosted AI with a provider sign-in that returned no token the hosted service can use. */
    HOSTED_NEEDS_TOKEN(WizardStep.AGENT),
    ;

    companion object {
        const val MIN_PASSWORD = 8
    }
}

/** The steps present for this build and these answers, in order. */
fun presentSteps(build: SetupBuild, changes: SetupChanges): List<WizardStep> = buildList {
    add(WizardStep.YOU)
    add(WizardStep.SECURE)
    add(WizardStep.PRIVATE)
    if (build.hasAgent) add(WizardStep.AGENT)
    add(WizardStep.REVIEW)
}

/** "Who can find and reach you" is not asked under 18 or of someone who declined to say (CIRISConstitution#111). */
fun visibilityOffered(changes: SetupChanges): Boolean = !changes.isMinorPath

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
 * [steward] and [addDevice] are the two acts allowed before Apply, whose state lives outside the change set.
 */
fun missing(
    step: WizardStep,
    build: SetupBuild,
    changes: SetupChanges,
    steward: MinorStewardshipState = MinorStewardshipState(),
    addDevice: AddDeviceSetupState = AddDeviceSetupState(),
): List<SetupAnswer> = buildList {
    when (step) {
        WizardStep.YOU -> when (changes.path) {
            IdentityPath.EXISTING ->
                if (changes.addDeviceContactMissing(addDevice)) add(SetupAnswer.ADD_DEVICE_CONTACT)
            IdentityPath.NEW -> {
                if (changes.signIn == SignInChoice.None && !build.haAddon) add(SetupAnswer.SIGN_IN)
                val name = changes.name.trim()
                when {
                    name.isEmpty() -> add(SetupAnswer.NAME)
                    name.lowercase() in GENERIC_NAMES -> add(SetupAnswer.NAME_GENERIC)
                }
                if (changes.age == null) add(SetupAnswer.AGE)
                if (changes.isMinorPath && !steward.requested && !steward.notAvailableHere) add(SetupAnswer.STEWARD)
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
