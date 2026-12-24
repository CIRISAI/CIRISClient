package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.models.AgentRead
import ai.ciris.mobile.shared.models.ConfigSessionData
import ai.ciris.mobile.shared.models.DiscoveredItemData
import ai.ciris.mobile.shared.models.LoadableAdaptersData
import ai.ciris.mobile.shared.models.SelectOptionData
import ai.ciris.mobile.shared.models.isSecret
import ai.ciris.mobile.shared.ui.screens.NotDone

/**
 * The wizard over the adapters page (CSD-020): one value, so that no part of it is drawn without the rest. It adds an
 * adapter, or opens the configuration of one that is there from its row.
 */
data class AdaptersWizard(
    /** The type of the adapter whose row opened it (Re-authenticate, Edit), or null when one is being added. */
    val from: String? = null,
    /** What can be added, null while that is being read. A wizard that a row opened never asks. */
    val types: AgentRead<LoadableAdaptersData>? = null,
    /** The AI assistant's session, where its last answer left it. */
    val session: ConfigSessionData? = null,
    /** What the scan of a discovery step found, null when the scan did not work. */
    val found: List<DiscoveredItemData>? = null,
    /** What a select step offers. */
    val options: List<SelectOptionData> = emptyList(),
    /** A call is out. */
    val busy: Boolean = false,
    /** What the last call came to, when it was not done. */
    val note: NotDone? = null,
    /** A sign-in is out: the person signs in somewhere else. */
    val signIn: SignInWait? = null,
    /** The last step got no answer, or a sign-in none in time: the session may have moved since, and is read before the next step is sent. */
    val mayHaveMoved: Boolean = false,
    /** The fields of this session that hold a secret, by name: the summary at its end has names and values only. */
    val secretFields: Set<String> = emptySet(),
) {
    val at: WizardAt
        get() = when {
            session == null -> if (from == null) WizardAt.CATALOG else WizardAt.NONE
            session.pastItsLastStep -> WizardAt.READY
            else -> when (session.currentStep?.stepType) {
                "discovery" -> when {
                    found == null -> WizardAt.DISCOVERY_UNREAD
                    found.isEmpty() -> WizardAt.DISCOVERY_EMPTY
                    else -> WizardAt.DISCOVERY
                }
                "oauth" -> WizardAt.OAUTH
                "device_auth" -> WizardAt.DEVICE_AUTH
                "select" -> WizardAt.SELECT
                "confirm" -> WizardAt.CONFIRM
                else -> WizardAt.INPUT
            }
        }

    /** What the wizard's own tag says: where it is, by CSD-020's names. */
    val stateWord: String get() = if (busy) "loading" else at.name.lowercase()

    /** The same wizard with the session at [session]'s step: nothing of the step before it is left. */
    fun on(session: ConfigSessionData): AdaptersWizard = copy(
        session = session, found = null, options = emptyList(), signIn = null, mayHaveMoved = false,
        secretFields = secretFields + session.currentStep?.fields.orEmpty().filter { it.isSecret }.map { it.name },
    )
}

/** Where the wizard is (CSD-020 `at`). */
enum class WizardAt { CATALOG, NONE, DISCOVERY, DISCOVERY_EMPTY, DISCOVERY_UNREAD, OAUTH, DEVICE_AUTH, SELECT, CONFIRM, INPUT, READY }

/** Every step was taken: what is left is to apply what was set. */
val ConfigSessionData.pastItsLastStep: Boolean get() = currentStepIndex >= totalSteps

/** What the person does meanwhile, for a sign-in that is out. */
sealed interface SignInWait {
    /** The AI assistant was asked where to sign in and hasn't said yet. */
    data object Asking : SignInWait

    /** In the browser, at [address]. */
    data class Browser(val address: String) : SignInWait

    /** Type [code] at [address]. Without a code the AI assistant gave the address only. */
    data class Code(val address: String, val code: String?) : SignInWait
}
