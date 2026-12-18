package ai.ciris.mobile.shared.calls

/**
 * A call the node says is running in a room this device holds (CSD-134 §2.3;
 * CIRISClient#509). From `GET /v1/communities` (each room's `call` member) and the
 * events `call_live` and `call_over` on `GET /v1/calls/events`, CIRISServer 0.7.1.
 */
data class LiveCall(
    val room: String,
    val video: Boolean,
    /** How many are in it, when the node says. A 0.7.1 node says null. */
    val people: Int? = null,
    /** The opener's key in the room, from the room list. Null when only the event has been heard. */
    val openedBy: String? = null,
    /** This person opened it: `opened_by` is their own key in the room. On this device or another of theirs. */
    val mine: Boolean = false,
    /** This device is in it, by the node's word. */
    val joinedHere: Boolean = false,
)

/** What the open room's bar shows: that a call is running, whose it is, and whether Join is offered. */
data class LiveCallBar(val room: String, val video: Boolean, val mine: Boolean, val canJoin: Boolean)

object LiveCalls {
    /**
     * The bar for the room on screen, or null for none.
     *
     * None while this device is in that call (the call screen and the call bar say
     * so), and none while that room rings or is announced here (the banner has
     * Answer or Join already). A call this person opened themselves is joined from a
     * second device only on a node that says each device joins by itself
     * ([devices]: the feature `chat:call:devices`); a 0.7.1 node does not promise
     * that join (CIRISServer#1019), so there the bar says the call is theirs and
     * offers nothing.
     */
    fun barFor(
        openRoom: String?,
        live: Map<String, LiveCall>,
        inCallRoom: String?,
        ringing: Set<String>,
        devices: Boolean,
    ): LiveCallBar? {
        val call = openRoom?.let { live[it] } ?: return null
        if (inCallRoom == call.room || call.joinedHere) return null
        if (call.room in ringing) return null
        return LiveCallBar(call.room, call.video, call.mine, canJoin = !call.mine || devices)
    }
}
