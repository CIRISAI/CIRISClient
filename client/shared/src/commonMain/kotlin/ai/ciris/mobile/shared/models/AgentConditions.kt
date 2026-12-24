package ai.ciris.mobile.shared.models

import kotlinx.serialization.Serializable

/**
 * What holds the agent: `GET {agent}/v1/agent/conditions`, with the session, unwrapped (CIRISAgent `routes/agent.py`
 * `get_conditions`; CSD-146 §3, row 1). Served while the agent is stopped. An empty [conditions] says nothing holds it.
 */
@Serializable
data class AgentConditions(
    /** Grows by one each time the list is seen to differ, across restarts too. */
    val revision: Long = 0,
    /** This agent's own key reference (ckt URN): the value a RESUME names as `target_agent_id`. Null when its engine is not up. */
    val agent: String? = null,
    val conditions: List<AgentCondition> = emptyList(),
)

@Serializable
data class AgentCondition(
    /** `stopped_by_owner`, `paused`, `halted` or `setup_incomplete`. */
    val kind: String,
    val since: String? = null,
    /** An identity reference. Given to the owner's session only for the owner's stop and pause; null to any other. */
    val by: String? = null,
    /** Given to the owner's session only; never drawn (CSD-145 §3.2, row 5). */
    val reason: String? = null,
) {
    companion object {
        const val STOPPED_BY_OWNER = "stopped_by_owner"
    }
}

/**
 * The owner's resume, refused or unanswered: what the notice draws as "not resumed" (CSD-146 §2.2). [step] is `compose`
 * (this device signs it) or `resume` (the AI assistant is given it); [status] is null when nothing answered, and
 * [reasonId] is what the answer said, when it said it.
 */
class OwnerResumeRefused(val step: String, val status: Int?, detail: String, val reasonId: String? = null) :
    Exception("$step: ${status ?: "no answer"}: $detail")
