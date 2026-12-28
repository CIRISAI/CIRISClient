package ai.ciris.mobile.shared.calls

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.errorForLog

/**
 * One call in one room (CSD-134), against the routes agreed for CIRISServer
 * 0.5.246 (CIRISServer#859). Media is not here: this holds who is in the call,
 * one tile per publisher, and why anyone left, from the join answer, the
 * socket's text events and the frames themselves.
 *
 * Tiles are keyed by the publisher's key id, never by arrival order, and a
 * member who rejoins with a new stream is a new tile, never the old one resumed.
 * Members are key ids only: the screen names them from its own contacts.
 */
class CallSession(
    private val room: String,
    private val transport: CallTransport,
    private val scope: CoroutineScope,
    /** Read the call again after a leave the node refused or did not answer; the caller decides what that is. */
    private val rereadAfterLeave: suspend () -> Unit = {},
) {
    private val _state = MutableStateFlow<CallState>(CallState.Idle)
    val state: StateFlow<CallState> = _state.asStateFlow()

    private val _frames = kotlinx.coroutines.flow.MutableSharedFlow<ReceivedFrame>(
        extraBufferCapacity = 256,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )

    /**
     * Every decoded frame from another member, in arrival order, for the media
     * engine. Live media is never late-delivered: a slow collector loses the
     * oldest frames, which the decoder then conceals as gaps.
     */
    val frames: kotlinx.coroutines.flow.SharedFlow<ReceivedFrame> = _frames

    private var socket: CallSocket? = null
    private var reader: Job? = null
    /** This device's node, when the node says (`in_call.me`): its own attendance is never a tile. */
    private var myNode: String? = null
    /** What the join asked for, so a move to another call of the room asks the same ([startMove]). */
    private var joinedVideo = false
    /**
     * How the join read the person's relay choice, kept so the join of the call this one gives
     * way to says it too: a join that says nothing takes the node's default, and nothing else
     * tells the node again while the person stays in a call.
     */
    private var joinedRelay: suspend () -> Boolean? = { null }

    /**
     * The move to the call this one gave way to, while it is under way (CSD-134 §2.5). Not null
     * from the node's `call_replaced` (or its `call_ended {ended: replaced}`) until the new
     * call's socket is open or the move is given up.
     */
    @kotlin.concurrent.Volatile
    private var mover: Job? = null
    /** Completed when the call that gave way has said its last on its socket (`call_ended`, or the close). */
    @kotlin.concurrent.Volatile
    private var oldOver: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    /**
     * [relay] is this device's choice to carry others' media (CSD-134 §2.1, the
     * relay switch): null leaves it to the node, which decides by what it is.
     */
    fun join(video: Boolean, relay: Boolean? = null, alert: CallAlert? = null) {
        join(video, alert, suspend { relay })
    }

    /** As above, where the answer has to be read first (the person's stored choice). */
    fun join(video: Boolean, relay: suspend () -> Boolean?) = join(video, null, relay)

    /**
     * [alert] is how the room's other people hear of the call, the opener's choice
     * (CIRISServer 0.5.255): null leaves it to the node (a room of at most four rings,
     * a bigger one is told). Joining a call already live alerts nobody, whatever is asked.
     */
    fun join(video: Boolean, alert: CallAlert?, relay: suspend () -> Boolean?) {
        if (_state.value is CallState.Joining || _state.value is CallState.InCall) return
        // A new call: an earlier leave's "not confirmed" belongs to that call, not to this one.
        _leaveUnconfirmed.value = false
        _state.value = CallState.Joining
        joinedVideo = video
        joinedRelay = relay
        val mine = ++attempt
        val leave = leaving
        joiner = scope.launch {
            // In order (CIRISClient#633): a Rejoin pressed inside a call leaves and joins, and the
            // join used to go out 1 to 3 ms after the leave, before the node had answered it. The
            // two raced to the node, and a leave that landed second took this device out of the
            // call it had just joined. The join now waits for the leave's answer, or its failure.
            if (leave != null) {
                withTimeoutOrNull(LEAVE_WAIT_MS) { leave.join() }
                // That leave's "not confirmed" is the last call's; this is a new one.
                if (attempt == mine) _leaveUnconfirmed.value = false
            }
            val say = relay()
            // Left while it was read: nothing was asked of the node, and nothing is. Nor by a join
            // a later one replaced (a second press of Rejoin): one join goes out, the newest.
            fun wanted() = _state.value is CallState.Joining && attempt == mine
            if (!wanted()) return@launch
            asked = mine
            val answer = try {
                transport.join(room, video, say, alert)
            } catch (e: CancellationException) {
                throw e
            } catch (e: CallRefusal) {
                PlatformLogger.w(TAG, "[join] refused reason_id=${e.reasonId}")
                if (wanted()) _state.value = CallState.Refused(e.reasonId, e.maxPeople)
                return@launch
            } catch (e: Exception) {
                // No answer that can be read. It was not caught: the page said "Joining…" for good. The node may
                // have joined all the same, so it is told that this device is not in the call.
                PlatformLogger.w(TAG, "[join] not answered: ${e::class.simpleName}")
                notConnected(mine, ::wanted)
                return@launch
            }
            PlatformLogger.i(
                TAG,
                "[join] answered call_id=${answer.callId} attendees=${answer.attendees.size} " +
                    "video_allowed=${answer.videoAllowed} budget=${answer.frameBudgetBytes}",
            )
            // Left while the node was being asked: it joined, so it is told. The person is not put back into a call
            // they left, and nobody is rung by a call nobody is in.
            if (!wanted()) return@launch undo(mine)
            val s = try {
                transport.openFrames(room)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // This was silent, so a node that logged `left why="left"` right after every join
                // (2026-11-21) left nothing in the app's log to say the socket was why.
                PlatformLogger.w(TAG, "[join] frames socket did not open, leaving: ${errorForLog(e)}")
                notConnected(mine, ::wanted)
                return@launch
            }
            // Left, or a newer join took over, while this one was on its way: the call is that one's.
            if (!wanted()) {
                s.close()
                return@launch undo(mine)
            }
            PlatformLogger.i(TAG, "[join] frames socket open")
            socket = s
            _state.value = inCallOf(answer)
            myNode = answer.inCall?.meNode
            PlatformLogger.i(
                TAG,
                "[join] tiles=${answer.let(::tilesOf).keys} in_call=" + (answer.inCall?.let { ic ->
                    "me=${ic.meNode}/${ic.mePerson} people=" + ic.people.joinToString(",") { "${it.person}:${it.nodes}:${it.connected}" }
                } ?: "-") + " attendee_people=${answer.attendeePeople}",
            )
            reader = scope.launch { s.incoming.collect { onMessage(it) } }
        }
    }

    /** The join of attempt [mine] came to nothing: the page says the call couldn't start, and the node is told. */
    private suspend fun notConnected(mine: Int, wanted: () -> Boolean) {
        if (wanted()) {
            leaving = kotlinx.coroutines.currentCoroutineContext()[Job]
            _state.value = CallState.NotConnected
        }
        undo(mine)
    }

    /** Tell the node that this device is not in the call that attempt [mine] asked for, unless a newer join has gone out since. */
    private suspend fun undo(mine: Int) {
        if (asked != mine) return
        try { transport.leave(room) } catch (e: CancellationException) { throw e } catch (e: Exception) {
            PlatformLogger.w(TAG, "[join] the leave after it was not confirmed: ${e::class.simpleName}")
            // Said where the person left. A call that couldn't start says that, and nothing of a leave.
            if (attempt == mine && _state.value is CallState.Left) unconfirmed()
        }
    }

    /** The person asks for video again after a refusal nothing here will take back ([CallState.InCall.videoAskable]). The next frame is the question. */
    fun askForVideo() = updateCall { if (it.videoAskable) it.copy(videoAllowed = true, videoOff = null) else it }

    /** The node did not confirm that this device left: say so, and read the call again. */
    private suspend fun unconfirmed() {
        _leaveUnconfirmed.value = true
        try { rereadAfterLeave() } catch (e: CancellationException) { throw e } catch (e: Exception) { /* the line stands */ }
    }

    /** Counts joins, so one that a later join replaced can tell and stop. */
    @kotlin.concurrent.Volatile
    private var attempt = 0
    /** The newest join the node was asked for: a leave for an older one would take this device out of the newer. */
    @kotlin.concurrent.Volatile
    private var asked = 0
    /** The join on its way, until it has said its last word to the node. */
    @kotlin.concurrent.Volatile
    private var joiner: Job? = null
    /** The leave the node was last told, until it answers: a join after it goes out once it has. */
    @kotlin.concurrent.Volatile
    private var leaving: Job? = null

    private val _leaveUnconfirmed = MutableStateFlow(false)
    /** This device left (its socket is closed) but the node did not answer the leave: say so, never that the node recorded it. */
    val leaveUnconfirmed: StateFlow<Boolean> = _leaveUnconfirmed.asStateFlow()

    /** The node has heard, or refused, the last leave, or could not be reached for it. The transport's own time limit ends the wait. */
    suspend fun leaveTold() { leaving?.join() }

    fun leave(reason: LeaveReason = LeaveReason.LEFT) {
        // Already out of it: said again (a page closed after the press), it is no second leave, and what the node
        // did not confirm is not forgotten.
        if (_state.value.let { it is CallState.Left || it is CallState.Refused || it is CallState.NotConnected }) return
        val wasIn = _state.value is CallState.InCall
        PlatformLogger.i(TAG, "[leave] reason=$reason in_call=$wasIn")
        // Leaving in the middle of a move leaves whichever call the node is in by now.
        mover?.cancel()
        mover = null
        oldOver = null
        reader?.cancel()
        socket?.close()
        socket = null
        // Local first: the socket is closed above, so nothing more leaves this device. Whether the
        // NODE recorded the leave is a separate fact, and only a confirmed one is claimed.
        _leaveUnconfirmed.value = false
        // Left on the way in: the join takes itself back once the node has answered it, and a join after it waits for that.
        leaving = if (!wasIn) joiner else scope.launch {
            try { transport.leave(room, reason) } catch (e: CancellationException) { throw e } catch (e: Exception) {
                PlatformLogger.w(TAG, "[leave] the node did not confirm: ${e::class.simpleName}")
                unconfirmed()
            }
        }
        _state.value = CallState.Left(reason)
    }

    /**
     * Turn relaying for others on or off, live (POST …/call/relay; edge
     * `Call::set_relay`). The node's answer is the truth: on a CIRIS public
     * server it stays off and says `serve_seat`, and the switch goes away.
     * A [RelayAsk.FAILED] one may be tried again; a [RelayAsk.REFUSED] one may not.
     */
    suspend fun setRelay(on: Boolean): RelayAsk {
        if (_state.value !is CallState.InCall) return RelayAsk.REFUSED
        return try {
            val a = transport.setRelay(room, on)
            PlatformLogger.i(TAG, "[relay] asked=$on relaying=${a.relaying} for=${a.relayingFor} serve_seat=${a.serveSeat}")
            updateCall { it.copy(relaying = a.relaying, relayingFor = a.relayingFor, relaySeat = a.serveSeat) }
            RelayAsk.ANSWERED
        } catch (e: CancellationException) {
            throw e
        } catch (e: CallRefusal) {
            PlatformLogger.w(TAG, "[relay] refused reason_id=${e.reasonId}")
            RelayAsk.REFUSED
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "[relay] failed: ${e::class.simpleName}")
            RelayAsk.FAILED
        }
    }

    /**
     * Publish one frame. Over the call's budget it is not sent, and the state says
     * so: the node would refuse it, and a frame cut to fit is a corrupt one.
     */
    fun publish(frame: OutgoingFrame): Boolean {
        val call = _state.value as? CallState.InCall ?: return false
        if (!call.ready) return false
        // The node refuses video while the call is over its size for video; it is not sent at all.
        if (!call.videoAllowed && frame.codecId != CallFrames.CODEC_OPAQUE) return false
        if (!call.fragmenting && frame.payload.size > call.frameBudgetBytes) {
            _state.value = call.copy(notice = CallNotice.OverBudget(call.frameBudgetBytes))
            return false
        }
        socket?.send(CallFrames.encode(frame)) ?: return false
        return true
    }

    /** The call's own way to the node ([CallSocket.behindMs], [CallSocket.leftOut]). */
    val behindMs: Long get() = socket?.behindMs ?: 0
    val leftOut: Int get() = socket?.leftOut ?: 0

    internal fun onMessage(message: CallSocketMessage) {
        when (message) {
            is CallSocketMessage.Binary -> onFrame(message.bytes)
            is CallSocketMessage.Text -> CallEvent.parse(message.text)?.let(::onEvent)
                // Unknown to this build: named in the log, so a missing screen line can be told
                // from an event that never came (CSD-134; live5 calls-2d had no trace either way).
                ?: PlatformLogger.i(TAG, "[event] skipped type=${eventType(message.text) ?: "-"}")
            is CallSocketMessage.Closed -> {
                PlatformLogger.w(TAG, "[socket] closed by the node, reason=${message.reason}")
                socket = null
                // The call that gave way closed its socket with no `call_ended` first: the move goes on.
                if (mover != null) {
                    reader?.cancel()
                    oldOver?.complete(Unit)
                    return
                }
                // A `call_ended` already said why; the close that follows must not blur it to "lost".
                if (_state.value !is CallState.Left) _state.value = CallState.Left(LeaveReason.of(message.reason))
            }
        }
    }

    private fun onFrame(bytes: ByteArray) {
        val frame = try { CallFrames.decodeReceived(bytes) } catch (e: CallFrameException) { return }
        val stream = streamHex(frame.streamId)
        val now = _state.value as? CallState.InCall
        // A frame still in flight on a stream the node said ended draws nothing.
        if (now != null && stream in now.endedStreams) return
        _frames.tryEmit(frame)
        // Someone's media reached this device: it reaches them, whatever was said before (CSD-134 §2.4).
        if (now != null && now.strandedSaid && frame.publisher != myNode) {
            updateCall { if (it.strandedSaid) it.copy(strandedSaid = false) else it }
            PlatformLogger.i(TAG, "[stranded] over: media arrived")
        }
        updateCall { call ->
            // A share's frames come from the sharer's node on a second stream: that is not a
            // rejoin, and must not reset the member's camera tile to the share and back on
            // alternate frames (read as a rejoin, each swap cleared sendingAudio/sendingVideo).
            if (stream in call.shares) return@updateCall call.copy(lastFrame = frame)
            val prior = call.attendees[frame.publisher] ?: Attendee(frame.publisher)
            // A frame on a new stream from a known member is a rejoin: a new tile.
            val base = if (prior.streamId != null && !prior.streamId.contentEquals(frame.streamId)) {
                Attendee(frame.publisher)
            } else prior
            val updated = if (frame.codecId == CallFrames.CODEC_OPAQUE) {
                base.copy(streamId = frame.streamId, sendingAudio = true)
            } else {
                base.copy(streamId = frame.streamId, sendingVideo = true, videoPaused = null)
            }
            call.copy(attendees = call.attendees + (frame.publisher to updated), lastFrame = frame)
        }
    }

    private val _keyframeWanted = kotlinx.coroutines.flow.MutableSharedFlow<CallEvent.KeyframeWanted>(extraBufferCapacity = 4)
    /** The streams (hex ids) the node asked for a keyframe on, and why: this device's camera, if it is that stream. */
    val keyframeWanted: kotlinx.coroutines.flow.SharedFlow<CallEvent.KeyframeWanted> = _keyframeWanted

    private val _linkUp = kotlinx.coroutines.flow.MutableSharedFlow<String>(
        extraBufferCapacity = 16,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )

    /**
     * Each node a link to which just came up: `leg_up`, or a `leg_path_changed` for a node this
     * device did not count as linked (it can be all that arrives of an up). Whoever is behind
     * that link has no picture of this device to start from until a keyframe is sent (CSD-134 §2.6).
     */
    val linkUp: kotlinx.coroutines.flow.SharedFlow<String> = _linkUp

    /** Those of [linkUp] whose link had closed in this call: what was sent into it may have been too much for it (CSD-134 §2.9). */
    private val _linkBack = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 8)
    val linkBack: kotlinx.coroutines.flow.SharedFlow<String> = _linkBack

    /** A link closed in this call and none is up: what this device sends reaches nobody. */
    fun everyLinkClosed(call: CallState.InCall): Boolean = call.reconnecting.isNotEmpty() && call.legsUp.none { it != myNode }

    private fun onEvent(event: CallEvent) {
        if (event is CallEvent.KeyframeWanted) {
            _keyframeWanted.tryEmit(event)
            return
        }
        (_state.value as? CallState.InCall)?.let { call ->
            if (event is CallEvent.LegUp) _linkUp.tryEmit(event.node)
            if (event is CallEvent.LegPathChanged && event.node !in call.linked) _linkUp.tryEmit(event.node)
            val up = (event as? CallEvent.LegUp)?.node ?: (event as? CallEvent.LegPathChanged)?.node
            if (up != null && up in call.reconnecting) _linkBack.tryEmit(up)
        }
        if (event is CallEvent.CallReplaced) {
            PlatformLogger.i(TAG, "[replaced] this call gives way to call_id=${event.callId} why=${event.why ?: "-"}")
            startMove(over = false)
            return
        }
        if (event is CallEvent.CallEnded) {
            // Before the socket closes: the event names why; the close reason only repeats it.
            PlatformLogger.i(TAG, "[ended] ended=${event.ended} reason_id=${event.reasonId ?: "-"}")
            reader?.cancel()
            socket?.close()
            socket = null
            // A call that gave way is not over for this person (CSD-134 §2.5): the node left it for
            // the room's other call, and this is that leave. 0.7.1 says `hung_up` after its
            // `call_replaced`; a later node says `replaced`, which means the same with no
            // `call_replaced` before it. Any other word ends the call as it says.
            val gaveWay = event.ended == ENDED_REPLACED || (mover != null && event.ended == ENDED_HUNG_UP)
            if (gaveWay && _state.value is CallState.InCall) {
                if (mover == null) startMove(over = true) else oldOver?.complete(Unit)
                return
            }
            mover?.cancel()
            mover = null
            oldOver = null
            // A ring nobody answered ends the call from the node's side: keep why, so the
            // screen says "nobody answered" rather than only "the call ended".
            val noAnswer = (_state.value as? CallState.InCall)?.noAnswer
            // The node's own id for why, where it is one this client has a sentence for (CSD-134
            // §2.7). Any other id leaves the end worded by `ended`, as before: never a raw id.
            _state.value = CallState.Left(LeaveReason.of(event.ended), event.maxPeople, noAnswer, event.reasonId?.takeIf { it in END_IDS })
            return
        }
        val before = _state.value as? CallState.InCall
        updateCall { call ->
            when (event) {
                is CallEvent.Ready -> call.copy(ready = true, frameBudgetBytes = event.frameBudgetBytes, fragmenting = event.fragmenting)
                // This device's own attendance is not a tile: you are not someone else in the call.
                is CallEvent.AttendeeJoined -> if (event.member == myNode) call.also {
                    PlatformLogger.i(TAG, "[attendee] joined member=${event.member} person=${event.person ?: "-"}: this device, no tile")
                } else call.also {
                    PlatformLogger.i(TAG, "[attendee] joined member=${event.member} person=${event.person ?: "-"}")
                }.let { c ->
                    // 0.5: member is the node and person its owner, whose placeholder tile it
                    // replaces. 0.6: member is the owner's room key (the voice), person a name.
                    val voice = c.voiceOf(event.member, event.person)
                    c.named(voice, event.person).arrived(voice, event.node).arrived(event.member, null).copy(
                        attendees = c.attendees - (if (c.roomKeyed) "" else event.person ?: "") +
                            (event.member to Attendee(event.member, streamId = streamIdBytes(event.streamId), person = if (c.roomKeyed) voice else event.person)),
                        // Back in the call: no longer departed, and no longer reconnecting.
                        departed = c.departed - event.member - voice,
                        reconnecting = c.reconnecting.withoutPerson(voice, event.member, event.node),
                        linked = c.linked + listOfNotNull(event.node),
                        // Joined is not linked: the node says a link is up with `leg_up`.
                        joinedNoLeg = c.joinedNoLeg + listOfNotNull(event.node?.takeIf { it !in c.linked }),
                    )
                }
                // A person is one tile however many of their devices are in the call (CSD-134 §2.7):
                // a second device joining adds none, and whoever was waited for is here.
                is CallEvent.DeviceJoined -> {
                    PlatformLogger.i(TAG, "[attendee] device joined member=${event.member ?: "-"} node=${event.node ?: "-"} back=${event.back}")
                    val who = event.member ?: event.node.orEmpty()
                    val here = call.arrived(who, event.node)
                    // A device that is back had a link, and the person is no longer waited for. One
                    // that joins for the first time says its link is up itself, with `leg_up`.
                    if (!event.back) here else here.copy(
                        reconnecting = here.reconnecting.withoutPerson(here.voiceOf(who, null), who, event.node),
                        linked = here.linked + listOfNotNull(event.node),
                        joinedNoLeg = here.joinedNoLeg + listOfNotNull(event.node?.takeIf { it !in here.linked }),
                    )
                }
                // One device of theirs went; they are still in the call on another. The person, their
                // tile and the call's count stay: the tile carries on with a device of theirs that is
                // still there ([tilesFor]). Nothing is "reconnecting": the node says another is in it.
                is CallEvent.DeviceLeft -> {
                    PlatformLogger.i(TAG, "[attendee] device left member=${event.member ?: "-"} node=${event.node ?: "-"} lost=${event.lost}")
                    val node = event.node ?: return@updateCall call
                    call.copy(
                        attendees = call.attendees - node,
                        reconnecting = call.reconnecting - node,
                        linked = call.linked - node,
                        older = call.older - node,
                    )
                }
                is CallEvent.CallWaiting -> {
                    PlatformLogger.i(TAG, "[call] waiting to be let in cause=${event.cause ?: "-"}")
                    call.copy(waiting = true)
                }
                is CallEvent.CallStarted -> {
                    PlatformLogger.i(TAG, "[call] started")
                    call.copy(waiting = false)
                }
                is CallEvent.FirstSound -> call.also { PlatformLogger.i(TAG, firstSoundLine(event)) }
                is CallEvent.NewCallWanted -> {
                    PlatformLogger.w(TAG, "[call] start a new call why=${event.why ?: "-"}: the call goes on")
                    call.copy(newCallWanted = true)
                }
                is CallEvent.MemberMustUpdate -> {
                    PlatformLogger.i(TAG, "[member] must update member=${event.member ?: "-"} node=${event.node ?: "-"}")
                    val who = event.member ?: event.node.orEmpty()
                    call.named(who, event.person).copy(mustUpdate = call.mustUpdate + who)
                }
                is CallEvent.DeviceOlder -> {
                    PlatformLogger.i(TAG, "[member] older=${event.older} node=${event.node}")
                    call.copy(older = if (event.older) call.older + event.node else call.older - event.node)
                }
                is CallEvent.MemberInOtherCall -> {
                    PlatformLogger.i(TAG, "[member] in another call member=${event.member ?: "-"} node=${event.node ?: "-"}")
                    val who = event.member ?: event.node.orEmpty()
                    call.named(who, event.person).copy(inOtherCall = call.inOtherCall + who)
                }
                is CallEvent.MemberWaits -> {
                    PlatformLogger.i(TAG, "[member] waits member=${event.member ?: "-"} cause=${event.cause ?: "-"}")
                    if (event.member == null) call.copy(othersWait = true) else call.named(event.member, event.person).copy(waits = call.waits + event.member)
                }
                is CallEvent.OwnMediaWithheld -> {
                    PlatformLogger.w(TAG, "[media] own media withheld stream=${event.stream?.take(12) ?: "-"}")
                    call.copy(ownMediaWithheld = true)
                }
                is CallEvent.OwnMediaResumed -> {
                    PlatformLogger.i(TAG, "[media] own media resumed withheld_ms=${event.withheldMs ?: "-"}")
                    call.copy(ownMediaWithheld = false)
                }
                is CallEvent.VideoLimitsSaid -> {
                    val l = event.limits
                    if (l != call.videoLimits) {
                        PlatformLogger.i(TAG, "[video] limits large_frames=${l.largeFrames} frame_budget=${l.frameBudgetBytes ?: "-"} target_bps=${l.targetBps ?: "-"} path=${l.path ?: "-"}")
                    }
                    call.copy(videoLimits = l)
                }
                is CallEvent.TargetBitrate -> call
                is CallEvent.NotAlerted -> call.also { PlatformLogger.i(TAG, "[ring] not alerted why=${event.why ?: "-"}") }
                // 0.6 names the PERSON in attendee_left (member = person key, sign-off
                // 2026-12-05) while their media came from their node, so the person's
                // nodes go too; else a tile of frozen frames outlives their leaving.
                is CallEvent.AttendeeLeft -> {
                    val theirs = (call.people.orEmpty()
                        .filter { it.person == call.voiceOf(event.member, event.person) }
                        .flatMap { it.nodes }
                        .filter { it != myNode }).toSet()
                    val voice = call.voiceOf(event.member, event.person)
                    // `lost` is not gone (CSD-134 §2.4): the node stopped hearing from them and keeps
                    // them on the call until they leave or it ends. Their tile stays and reads
                    // "Reconnecting…", whether or not a `leg_down` said so first, until a link to one
                    // of their nodes is up again. Nothing of theirs is marked ended: the stream they
                    // had may be the one that carries on.
                    if (event.lost) {
                        PlatformLogger.i(TAG, "[attendee] lost member=${event.member} node=${event.node ?: "-"}: the tile stays, reconnecting")
                        val nodes = theirs + listOfNotNull(event.node?.takeIf { it != myNode })
                        return@updateCall call.copy(
                            // With no node of theirs known, the person's own key holds the line.
                            reconnecting = call.reconnecting + (nodes.ifEmpty { setOf(voice) }).associateWith { voice },
                            linked = call.linked - nodes - event.member,
                        )
                    }
                    call.copy(
                        endedStreams = call.endedStreams + listOfNotNull(event.streamId?.lowercase()),
                        attendees = call.attendees - event.member - theirs,
                        departed = call.departed + (event.member to event.left),
                        here = call.here - theirs - setOfNotNull(event.member, voice, event.person, event.node, call.names[voice]),
                        // Gone, not reconnecting: the departed line says why they left.
                        reconnecting = call.reconnecting.filterNot { (node, member) ->
                            node == event.member || node == event.node || node in theirs || (member != null && member == voice)
                        },
                        linked = call.linked - event.member - theirs - listOfNotNull(event.node).toSet(),
                        older = call.older - theirs - event.member - listOfNotNull(event.node).toSet(),
                    ).let { gone ->
                        // The last other person left: nobody is left to reach, so a `stranded` the
                        // node said is over (CSD-134 §2.4), and does not come back when someone
                        // joins later. The node says it again after five seconds if it is so.
                        if (gone.strandedSaid && tilesFor(gone).isEmpty()) gone.copy(strandedSaid = false) else gone
                    }
                }
                // The link to one node of someone in the call opened: whatever was said of it before is over.
                is CallEvent.LegUp -> {
                    PlatformLogger.i(TAG, "[leg] up node=${event.node} member=${event.member ?: "-"} path=${event.path ?: "-"}")
                    val theirs = call.people.orEmpty().firstOrNull { event.node in it.nodes }?.person
                    backFromLost(call.copy(reconnecting = call.reconnecting.withoutNode(call, event.node, event.member), linked = call.linked + event.node))
                        .inThisCall(setOfNotNull(event.node, event.member, theirs))
                        .linkUp(event.node)
                }
                // A leg whose path changed is a leg that is up. The node queues a node's leg events
                // under one key, where a later unread one replaces an earlier (CIRISServer 0.7.1
                // `EventBox`, key `leg:<node>`), so this can be all that arrives of an up.
                is CallEvent.LegPathChanged -> {
                    PlatformLogger.i(TAG, "[leg] path changed node=${event.node} from=${event.from ?: "-"} to=${event.to ?: "-"}")
                    backFromLost(call.copy(reconnecting = call.reconnecting.withoutNode(call, event.node), linked = call.linked + event.node))
                        .linkUp(event.node)
                }
                is CallEvent.LegDown -> {
                    PlatformLogger.i(
                        TAG,
                        "[leg] down node=${event.node} member=${event.member ?: "-"} cause=${event.cause ?: "-"} " +
                            "member_linked=${event.memberLinked ?: "-"} up_for_ms=${event.upForMs ?: "-"}",
                    )
                    when (event.cause) {
                        // The one cause that is an outage this call may recover from. `member_linked` is
                        // the node's own word on the person's other devices (a node that lists
                        // `chat:call:devices`; 0.7.1 sends none): true, another is still linked and nothing
                        // is shown; false, none is, whatever this device was told earlier. Absent, this
                        // device goes by the links it was told of ([reconnectingPeople]).
                        LEG_LINK_CLOSED -> call.copy(
                            linked = if (event.memberLinked == false) call.linked - nodesOf(call, event.node) else call.linked - event.node,
                            reconnecting = if (event.memberLinked == true) call.reconnecting - event.node
                            else call.reconnecting + (event.node to event.member),
                        )
                        // Not an outage: another leg took this one's place, and that leg says so itself.
                        LEG_REPLACED -> call
                        // The node took them off the call, or the call is over: `attendee_left` or
                        // `call_ended` says it. Nothing here is coming back.
                        LEG_ROSTER_DROPPED, LEG_CALL_ENDED -> call.copy(linked = call.linked - event.node, reconnecting = call.reconnecting - event.node)
                        // A cause this client does not know says nothing it can show: the call is left as it is.
                        else -> call
                    }
                }
                is CallEvent.EpochRolled -> call.copy(epoch = event.epoch)
                is CallEvent.TierChanged -> call.copy(serviceTier = event.tier)
                is CallEvent.VideoPaused -> call.attendees[event.member]?.let {
                    call.copy(attendees = call.attendees + (event.member to it.copy(videoPaused = event.reason)))
                } ?: call
                is CallEvent.StreamAdded -> call
                // The node has a link to no one in the call (CSD-134 §2.4). Not taken while a link
                // is up here: by the node's rule a link that comes up ends the spell, so a
                // `stranded` read while one is up is already over.
                CallEvent.Stranded -> if (call.legsUp.none { it != myNode }) call.copy(strandedSaid = true) else call
                CallEvent.StrandedOver -> call.copy(strandedSaid = false)
                is CallEvent.VideoRestored -> call.attendees[event.member]?.let {
                    call.copy(attendees = call.attendees + (event.member to it.copy(videoPaused = null)))
                } ?: call
                is CallEvent.KeepRefused -> call.copy(notice = CallNotice.KeepRefused(event.reasonId))
                // The refusal says the same as the event, so a missed event is not a camera
                // that goes on encoding for nobody.
                // With a reason the node means the call, not one frame: nothing more is sent, whatever the reason, known here or not.
                is CallEvent.PublishRefused -> if (event.reasonId != null && event.reasonId != CALL_OVER) {
                    PlatformLogger.w(TAG, "[video] refused reason_id=${event.reasonId} cause=${event.cause ?: "-"} max_people=${event.maxPeople ?: "-"}")
                    call.withoutVideo(event.reasonId, event.cause, event.maxPeople)
                } else {
                    call.copy(notice = CallNotice.PublishRefused(event.reason, event.budget))
                }
                is CallEvent.VideoAllowed -> if (event.allowed) call.copy(videoAllowed = true, videoOff = null, videoMaxPeople = event.maxPeople ?: call.videoMaxPeople)
                else call.withoutVideo(event.reasonId, event.cause, event.maxPeople)
                // Same tile, new stream: what it was sending carries on until the new
                // stream's frames say otherwise, so the picture never reads as "left".
                is CallEvent.ShareStarted -> {
                    PlatformLogger.i(TAG, "[share] started member=${event.member} stream=${event.streamId?.take(12) ?: "-"}")
                    val id = event.streamId.orEmpty().lowercase()
                    call.named(call.voiceOf(event.member, event.person), event.person)
                        .copy(shares = call.shares + (id to Share(event.member, call.voiceOf(event.member, event.person))))
                }
                // stream_ended names any stream, a member's media as well as a share: either
                // way that stream is over, and its picture goes.
                is CallEvent.ShareStopped -> {
                    PlatformLogger.i(TAG, "[share] ended member=${event.member} stream=${event.streamId?.take(12) ?: "-"}")
                    val id = event.streamId?.lowercase()
                    if (id == null) call
                    else call.copy(shares = call.shares - id, endedStreams = call.endedStreams + id)
                }
                is CallEvent.MediaPathFailed -> {
                    val f = event.failure
                    PlatformLogger.w(
                        TAG,
                        "[path] no media path to ${f.member}: cause=${f.cause} detail=${f.detail ?: "-"} retryable=${f.retryable} " +
                            "local=${f.localNat?.legacyClass ?: "-"} peer=${f.peerNat?.legacyClass ?: "-"} relay=${f.relay ?: "-"} " +
                            "tried=" + f.tried.joinToString(",") { "${it.kind}:${it.outcome}" },
                    )
                    call.copy(pathFailures = call.pathFailures + (f.member to f), pathRestored = call.pathRestored - f.member)
                }
                is CallEvent.MediaPathRestored -> {
                    val r = event.restored
                    PlatformLogger.i(TAG, "[path] media path to ${r.member} restored via=${r.via ?: "-"} through=${r.through ?: "-"}")
                    call.copy(
                        pathFailures = call.pathFailures - r.member,
                        pathRestored = call.pathRestored + (r.member to r),
                    )
                }
                is CallEvent.RelayStatus -> {
                    PlatformLogger.i(TAG, "[relay] relaying=${event.relaying} for=${event.relayingFor} people")
                    call.copy(relaying = event.relaying, relayingFor = event.relayingFor)
                }
                // Handled before this: the call is over, so the state is not InCall.
                is CallEvent.CallEnded -> call
                is CallEvent.CallReplaced -> call // handled before this: a move, not state
                is CallEvent.Rung -> {
                    PlatformLogger.i(TAG, "[ring] rung " + event.members.joinToString(",") { "${it.person ?: it.member}:${it.state.wire ?: "other"}" })
                    event.members.fold(call) { c, m -> c.named(c.voiceOf(m.member, m.person), m.person) }
                        .let { c ->
                            // The node says how the ring went once every device has answered it, which can be after
                            // somebody has joined: whoever is in the call isn't ringing any more, and nobody else is either
                            // ([CallState.InCall.inThisCall]).
                            val out = event.members.filterNot {
                                it.member in c.here || it.person in c.here || (it.state == RungState.RINGING && c.here.isNotEmpty())
                            }
                            c.copy(rung = c.rung + out.associate { c.voiceOf(it.member, it.person) to it.state })
                        }
                }
                is CallEvent.Declined -> {
                    PlatformLogger.i(TAG, "[ring] declined by ${event.person ?: event.member} reason=${event.reason}")
                    val st = if (event.reason == "busy") RungState.BUSY else RungState.DECLINED
                    val voice = call.voiceOf(event.member, event.person)
                    call.named(voice, event.person).copy(rung = call.rung + (voice to st))
                }
                is CallEvent.NoAnswerEvent -> {
                    PlatformLogger.i(TAG, "[ring] no answer why=${event.why}")
                    call.copy(noAnswer = event.why)
                }
                is CallEvent.KeyframeWanted -> call // handled before this: not state
                is CallEvent.InCallChanged -> {
                    event.inCall.meNode?.let { myNode = it }
                    PlatformLogger.i(TAG, "[in_call] " + event.inCall.people.joinToString(",") { "${it.person}:${it.nodes}:${it.connected}" })
                    backFromLost(
                        call.copy(
                            people = event.inCall.people,
                            otherDevices = event.inCall.otherDevices,
                            // One that was listed and is not any more has left; the node says it anew if it comes back.
                            older = call.older - (call.devices() - event.inCall.devices()),
                            roomKeyed = call.roomKeyed || event.inCall.roomKeyed,
                            names = call.names + event.inCall.names,
                        ),
                    ).inThisCall(event.inCall.people.filter { it.connected }.flatMap { it.nodes + it.person }.toSet())
                }
                is CallEvent.StreamReplaced -> {
                    val prior = call.attendees[event.member] ?: Attendee(event.member)
                    call.copy(
                        attendees = call.attendees + (event.member to prior.copy(streamId = streamIdBytes(event.newStreamId))),
                        endedStreams = call.endedStreams + listOfNotNull(event.oldStreamId?.lowercase()),
                    )
                }
            }
        }
        val after = _state.value as? CallState.InCall
        if (before != null && after != null) logStranded(event, before, after)
    }

    /**
     * The node said a link to [node] is up: it is a link, whatever was only counted before, and a
     * `stranded` the node said is over (CSD-134 §2.4; edge: a `leg_up` always follows the end of
     * a spell). A link to this device's own node says nothing of the others.
     */
    private fun CallState.InCall.linkUp(node: String): CallState.InCall =
        copy(joinedNoLeg = joinedNoLeg - node, strandedSaid = strandedSaid && node == myNode)

    /**
     * One line for each `stranded` this device takes, saying what became of it, and one when it is
     * taken back, saying by what (CSD-134 §2.4; CIRISClient#633: a line that stayed over a working
     * call left nothing in the log to say why). No key, token or name in either.
     */
    private fun logStranded(event: CallEvent, before: CallState.InCall, after: CallState.InCall) {
        when {
            event is CallEvent.Stranded -> PlatformLogger.i(
                TAG,
                "[stranded] said by the node: " + when {
                    !after.strandedSaid -> "not drawn and not kept, a link is up"
                    after.stranded -> "drawn"
                    else -> "kept, not drawn, still waiting to be let in"
                },
            )
            before.strandedSaid && !after.strandedSaid -> PlatformLogger.i(TAG, "[stranded] over: ${strandedEndedBy(event)}")
            event is CallEvent.StrandedOver -> PlatformLogger.i(TAG, "[stranded] stranded_over, and none was held")
            !before.stranded && after.stranded -> PlatformLogger.i(TAG, "[stranded] drawn: let in, and still no link")
            before.stranded && !after.stranded -> PlatformLogger.i(TAG, "[stranded] kept, no longer drawn: waiting to be let in")
        }
    }

    private fun strandedEndedBy(event: CallEvent): String = when (event) {
        is CallEvent.LegUp -> "leg_up"
        is CallEvent.LegPathChanged -> "leg_path_changed"
        is CallEvent.StrandedOver -> "stranded_over"
        is CallEvent.AttendeeLeft -> "nobody else in the call"
        else -> "another event"
    }

    private fun updateCall(change: (CallState.InCall) -> CallState.InCall) {
        _state.update { if (it is CallState.InCall) change(it) else it }
    }

    /**
     * The call this device is in gave way to another call of the same room (CSD-134 §2.5): the
     * node left it and joins the other one by itself. The person stays on the call screen; this
     * follows the node. It waits for the old call's last word ([over]: it has been said), reads
     * which call the node is in until it is another one, asks the join again (answered
     * `already_joined`, with a ticket and that call's people) and opens the frames socket at the
     * same address. Bounded at every step: the old call not ending leaves it the call it was;
     * no other call, a refusal or no socket ends the call as [LeaveReason.LOST], never a wait
     * without end.
     */
    private fun startMove(over: Boolean) {
        val from = _state.value as? CallState.InCall ?: return
        if (mover != null) return
        val done = kotlinx.coroutines.CompletableDeferred<Unit>().also { if (over) it.complete(Unit) }
        oldOver = done
        updateCall { it.copy(moving = true) }
        // Started only once it is in [mover]: the move clears that field itself when it is done.
        val job = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            if (kotlinx.coroutines.withTimeoutOrNull(MOVE_BOUND_MS) { done.await() } == null) {
                // Named another call and went on with this one: this is still the call.
                PlatformLogger.w(TAG, "[replaced] the call did not end in ${MOVE_BOUND_MS}ms: it is still the call")
                mover = null
                oldOver = null
                updateCall { it.copy(moving = false) }
                return@launch
            }
            // Nothing goes out between the two calls: there is no socket to send on.
            updateCall { it.copy(ready = false) }
            var now: String? = null
            for (attempt in 1..MOVE_READS) {
                now = try { transport.joinedCall(room) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
                if (now != null && now != from.callId) break
                now = null
                kotlinx.coroutines.delay(MOVE_READ_EVERY_MS)
            }
            if (now == null) return@launch moveFailed("the node is in no other call of the room after ${MOVE_READS * MOVE_READ_EVERY_MS}ms")
            // The choice is read again, as the first join read it: it is the person's choice now,
            // and whoever keeps what the node was last told hears of this join too.
            val answer = try {
                transport.join(room, joinedVideo, joinedRelay(), null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@launch moveFailed("the join was not answered: ${(e as? CallRefusal)?.reasonId ?: e::class.simpleName}")
            }
            val s = try {
                transport.openFrames(room)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                runCatching { transport.leave(room) }
                return@launch moveFailed("the frames socket did not open: ${errorForLog(e)}")
            }
            PlatformLogger.i(TAG, "[replaced] now in call_id=${answer.callId}, frames socket open")
            socket = s
            myNode = answer.inCall?.meNode ?: myNode
            mover = null
            oldOver = null
            // The new call's facts, from its own answer; only the names learned so far carry over.
            _state.update { old -> if (old is CallState.InCall) inCallOf(answer).let { it.copy(names = old.names + it.names) } else old }
            reader = scope.launch { s.incoming.collect { onMessage(it) } }
        }
        mover = job
        job.start()
    }

    private fun moveFailed(why: String) {
        PlatformLogger.w(TAG, "[replaced] not moved, the call is over: $why")
        mover = null
        oldOver = null
        socket?.close()
        socket = null
        if (_state.value is CallState.InCall) _state.value = CallState.Left(LeaveReason.LOST)
    }

    companion object {
        private const val TAG = "CallSession"
        /** How long a join waits for the node's answer to the leave before it; then it goes out anyway. */
        const val LEAVE_WAIT_MS = 5_000L
        const val PLUMBING = "call.plumbing"

        /** Why video is not sent in a call of more than [CallState.InCall.videoMaxPeople] people (CIRISServer 0.5.246). */
        const val VIDEO_TWO_PEOPLE_ONLY = "call.video_two_people_only"
        /** The cause where somebody's device takes video for fewer people than are in the call. */
        const val VIDEO_DEVICE_LIMIT = "call.video_device_limit"
        /** `cause` beside it (CIRISServer 0.7.10): a device in the call said no number of people, so its CIRIS is an older one. */
        const val ALL_MUST_UPDATE = "call.video_all_must_update"
        /** `publish_refused` of a call that is over: about no picture. */
        private const val CALL_OVER = "call.not_joined"

        /** Why one member's video does not reach this device: the route to them carries audio only (CIRISServer 0.5.246). */
        const val RELAY_AUDIO_ONLY = "call.relay_canonical_audio_only"
        /** The call has as many people as the node carries (CIRISServer 0.5.254); `max_people` rides with it. */
        const val CALL_FULL = "call.full"

        /**
         * `leg_down.cause` (CIRISServer 0.6.15 / 0.7.0, edge 47.4.4; CIRISClient#500). Only
         * [LEG_LINK_CLOSED] is a link that dropped and may come back: the person's tile then
         * reads "Reconnecting" until a `leg_up` names the same node.
         */
        const val LEG_LINK_CLOSED = "link_closed"
        const val LEG_REPLACED = "replaced"
        const val LEG_ROSTER_DROPPED = "roster_dropped"
        const val LEG_CALL_ENDED = "call_ended"

        /** `member_older.what`: a device that joins a call out of turn, as server 0.7.9 does (CIRISServer#1136). The one word this client acts on. */
        const val JOINS_OUT_OF_TURN = "joins_out_of_turn"
        /** From so many devices on, one that joins out of turn can leave others without sound. */
        const val OUT_OF_TURN_FROM = 3

        /** `attendee_left.left` for someone the node stopped hearing from and has not taken off the call. */
        const val LOST_WIRE = "lost"

        /** `call_ended.ended` of a call that gave way to another (CIRISServer after 0.7.1; 0.7.1 says [ENDED_HUNG_UP]). */
        const val ENDED_REPLACED = "replaced"
        const val ENDED_HUNG_UP = "hung_up"

        /**
         * The `[call]` log line for `first_sound`: how long the first sound took, in three
         * steps from the join. Three numbers and nothing else: no id and no name.
         */
        fun firstSoundLine(e: CallEvent.FirstSound): String =
            "[call] first_sound asked_ms=${e.askedMs ?: "-"} let_in_ms=${e.letInMs ?: "-"} heard_ms=${e.heardMs ?: "-"}"

        /**
         * The `call_ended.reason_id`s that have a sentence of their own (CIRISServer 0.7.2
         * `call_routes.rs` `end_of`; the bundle's `call.end.*`). `call.end.replaced` is not one:
         * it is no end (§2.5).
         */
        val END_IDS = setOf(
            "call.end.not_let_in", "call.end.removed", "call.end.start_a_new_call", "call.end.not_started", "call.end.backgrounded",
        )

        /** How long a call the node said gives way may take to end before it is taken as still the call. */
        const val MOVE_BOUND_MS = 10_000L
        /** The node is read this many times, this far apart, for the call it joined instead: ten seconds. */
        const val MOVE_READS = 34
        const val MOVE_READ_EVERY_MS = 300L

        /** The call as its join answer describes it. */
        internal fun inCallOf(answer: CallJoinAnswer): CallState.InCall = CallState.InCall(
            callId = answer.callId,
            myStreamId = answer.streamId,
            epoch = answer.epoch,
            frameBudgetBytes = answer.frameBudgetBytes,
            serviceTier = answer.serviceTier,
            attendees = tilesOf(answer),
            videoAllowed = answer.videoAllowed,
            videoMaxPeople = answer.videoMaxPeople,
            videoOff = if (answer.videoAllowed) null else VideoOff.of(null, answer.videoCause),
            relaying = answer.relay?.relaying,
            relayingFor = answer.relay?.relayingFor ?: 0,
            relaySeat = answer.relay?.serveSeat ?: false,
            alert = answer.alert,
            people = answer.inCall?.people,
            otherDevices = answer.inCall?.otherDevices.orEmpty(),
            roomKeyed = answer.inCall?.roomKeyed ?: false,
            names = answer.inCall?.names.orEmpty(),
            linked = answer.legs,
            // Joined into a call that goes on: who is in it isn't rung, whatever a ring says of them later.
            here = answer.inCall?.people?.filter { it.connected }?.flatMap { it.nodes + it.person }?.toSet()
                ?: (answer.attendees + answer.attendeePeople.keys + answer.attendeePeople.values).toSet(),
        )

        /**
         * The reconnecting entries without [node]'s, and without the one a `lost` left under the
         * person's own key when none of their nodes was known (the link that is up is theirs).
         */
        private fun Map<String, String?>.withoutNode(call: CallState.InCall, node: String, member: String? = null): Map<String, String?> {
            val person = call.people.orEmpty().firstOrNull { node in it.nodes }?.person ?: call.attendees[node]?.person
            return filterNot { (key, _) -> key == node || (person != null && key == person) || (member != null && key == member) }
        }

        /** The reconnecting entries without any that are [voice]'s, [member]'s or [node]'s: that person is here. */
        private fun Map<String, String?>.withoutPerson(voice: String, member: String, node: String?): Map<String, String?> =
            filterNot { (key, who) -> key == node || key == member || key == voice || who == voice || who == member }

        /**
         * The people whose link dropped and has not come back, by the key their tile is told
         * apart by ([Attendee.person], else the node). A person with two devices in the call is
         * not reconnecting while a link to another of their nodes is up, as far as the node said.
         */
        /**
         * Someone this device counts as departed for a word it did not know (read as
         * [LeaveReason.LOST]) is back when the node lists them as connected and the link to one
         * of their nodes is up: they are a tile again and the departed line goes. The node's own
         * `lost` never gets here: that person keeps their tile ([CallEvent.AttendeeLeft.lost]).
         * Someone who chose to leave is back when `attendee_joined` says so.
         */
        internal fun backFromLost(call: CallState.InCall): CallState.InCall {
            if (call.departed.none { it.value == LeaveReason.LOST }) return call
            val back = call.people.orEmpty()
                .filter { p -> p.connected && call.departed[p.person] == LeaveReason.LOST && p.nodes.any { it in call.linked } }
                .map { it.person }
            return if (back.isEmpty()) call else call.copy(departed = call.departed - back.toSet())
        }

        /** Every node of the person `node` belongs to, as the join answer listed them; at least `node`. */
        internal fun nodesOf(call: CallState.InCall, node: String): Set<String> =
            call.people.orEmpty().firstOrNull { node in it.nodes }?.nodes.orEmpty().toSet() + node

        fun reconnectingPeople(call: CallState.InCall): Set<String> {
            if (call.reconnecting.isEmpty()) return emptySet()
            fun personOf(node: String, member: String?): String =
                call.people.orEmpty().firstOrNull { node in it.nodes }?.person
                    ?: call.attendees[node]?.person
                    ?: member
                    ?: node
            val down = call.reconnecting.map { (node, member) -> personOf(node, member) }.toSet()
            val up = call.linked.map { personOf(it, null) }.toSet()
            return down - up
        }

        /**
         * An event's `stream_id` as the frames' raw 32 bytes, when it is 64 hex
         * characters. Anything else leaves the tile's stream unset until its first
         * frame names it, so a format we did not expect costs nothing.
         */
        /**
         * The tiles a join starts with: one per NODE of each OTHER person in the call.
         * `attendees` is edge's attendance record, signed by persons and holding this
         * device's own (CIRISServer, 2026-11-28), so a tile per key in it drew the other
         * person twice and drew you. 0.5.255's `in_call.people` names the others and their
         * nodes; before it, `attendee_people` maps each attendee NODE to its person.
         */
        /**
         * The tiles to draw: one per OTHER person, from [CallState.InCall.people], each
         * carrying the media of the first of that person's nodes that this device has
         * heard from (media is tied to a person by its publisher node being one of theirs).
         * A node heard from that no person lists yet is drawn too, so media never goes
         * unseen while `in_call` catches up. Attendance keys (persons) are never tiles.
         * Before `in_call`, the attendees as they are.
         */
        fun tilesFor(call: CallState.InCall): List<Attendee> {
            val people = call.people ?: return call.attendees.values.sortedBy { it.member }
            val listed = people.flatMap { it.nodes }.toSet()
            val persons = people.map { it.person }.toSet()
            // in_call keeps the last minute's attendance: someone who declined, was busy or
            // could not be reached is listed with no node and not connected. They are not
            // connecting, so they are no tile; the ring line says what happened (0.5.255 d5db8ffd).
            val notComing = setOf(RungState.DECLINED, RungState.BUSY, RungState.UNREACHABLE, RungState.REFUSED)
            val byPerson = people.filterNot { p ->
                val unheard = p.nodes.none { it in call.attendees }
                // Left (attendee_left) and no node of theirs still sending: no tile, even
                // while in_call has not caught up and still says connected. The departed
                // row says they left.
                (unheard && p.person in call.departed) ||
                    (!p.connected && unheard && call.rung[p.person] in notComing)
            }.sortedBy { it.person }.map { p ->
                val node = p.nodes.firstOrNull { it in call.attendees } ?: p.nodes.firstOrNull()
                val heard = node?.let { call.attendees[it] }
                (heard ?: Attendee(node ?: p.person)).copy(person = p.person)
            }
            val strays = call.attendees.values.filter {
                it.member !in listed && it.member !in persons && it.person !in persons
            }.sortedBy { it.member }
            return byPerson + strays
        }

        internal fun tilesOf(answer: CallJoinAnswer): Map<String, Attendee> {
            answer.inCall?.let { inCall ->
                // A person whose node is not seen yet keeps a tile under their person key, so
                // they read as connecting rather than vanish; their node's attendee_joined replaces it.
                return inCall.people.flatMap { p ->
                    if (p.nodes.isEmpty()) listOf(p.person to Attendee(p.person, person = p.person))
                    else p.nodes.map { n -> n to Attendee(n, person = p.person) }
                }.toMap()
            }
            if (answer.attendeePeople.isNotEmpty()) {
                val persons = answer.attendeePeople.values.toSet()
                return answer.attendeePeople.filterKeys { it !in persons }.mapValues { (n, p) -> Attendee(n, person = p) }
            }
            return answer.attendees.associateWith { Attendee(it) }
        }

        /** A frame's stream id as the lowercase hex the events and the picture tiles use. */
        internal fun streamHex(id: ByteArray): String =
            id.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

        /** An event's `type`, for the log only; null when there is none to read. */
        internal fun eventType(text: String): String? =
            Regex("\"type\"\\s*:\\s*\"([A-Za-z0-9_.]{1,64})\"").find(text)?.groupValues?.get(1)

        internal fun streamIdBytes(text: String?): ByteArray? {
            if (text == null || text.length != 64 || !text.all { it in '0'..'9' || it in 'a'..'f' }) return null
            return ByteArray(32) { text.substring(2 * it, 2 * it + 2).toInt(16).toByte() }
        }
    }
}

sealed interface CallState {
    data object Idle : CallState
    data object Joining : CallState
    /** The join got no answer that could be read, or its frames socket did not open. Not a refusal: the node gave no reason. */
    data object NotConnected : CallState

    data class InCall(
        val callId: String,
        val myStreamId: String,
        val epoch: Long,
        val frameBudgetBytes: Int,
        val serviceTier: String?,
        /** Keyed by member key id; one tile each. */
        val attendees: Map<String, Attendee>,
        /** Members who left, and why, so their tile can say it. */
        val departed: Map<String, LeaveReason> = emptyMap(),
        val notice: CallNotice? = null,
        /**
         * The node said `stranded` and nothing has taken it back: this device's node had people to
         * reach in the call and a link to none of them for five seconds (CSD-134 §2.4). Taken only
         * while no link is up here ([legsUp]); taken back by the next link that comes up
         * (`leg_up`, `leg_path_changed`), by the node's `stranded_over`, by media arriving, and
         * by the last other person leaving. What the screen draws is [stranded].
         */
        val strandedSaid: Boolean = false,
        val lastFrame: ReceivedFrame? = null,
        /** Screens and windows being shared, by their stream id (hex): one tile each. */
        val shares: Map<String, Share> = emptyMap(),
        /**
         * Streams the node said have ended (hex): a stopped share (`stream_ended` /
         * `share_stopped`), a leaver's stream, a replaced one. Their pictures go, and a
         * frame that still arrives on one is not drawn: a frozen last frame never lingers.
         */
        val endedStreams: Set<String> = emptySet(),
        /** The node said `ready`. Nothing is published before it (CIRISServer d662d99a). */
        val ready: Boolean = false,
        /**
         * The node fragments frames itself (Edge 45.0.0, `ready.fragmenting`): the budget
         * is then information, and a whole frame of any size goes. Read from the node,
         * never assumed from a version.
         */
        val fragmenting: Boolean = false,
        /**
         * False while the call has more people than the node carries video for: it is
         * then audio only, the node refuses every video frame, and none is sent. The
         * node says so on join and again each time it changes. A node that says
         * nothing has no such limit.
         */
        val videoAllowed: Boolean = true,
        /** How many people a call may have and still carry video, when the node says. */
        val videoMaxPeople: Int? = null,
        /** Why there is no video now; null while there is ([videoAllowed]). */
        val videoOff: VideoOff? = null,
        /** The node's `video_limits`, the latest (CSD-134 §2.9). Null from a node that sends none: today's sizes. */
        val videoLimits: ai.ciris.mobile.shared.calls.media.VideoLimits? = null,
        /**
         * Members this device could not reach directly, and why (CSD-134 §2.1; edge
         * 45.1.11 via CIRISServer 0.5.254). The latest report per member; a restore
         * clears it. Nobody is removed from the call for it: a leg can come back.
         */
        val pathFailures: Map<String, MediaPathFailure> = emptyMap(),
        /** Members whose path came back, and how: direct, or through another member. */
        val pathRestored: Map<String, PathRestored> = emptyMap(),
        /** Whether this device is relaying others' media, once the node says; null before. */
        val relaying: Boolean? = null,
        /** How many PEOPLE (not nodes) this device relays for; the node maps nodes to owners. */
        val relayingFor: Int = 0,
        /** This node is a CIRIS public server: it never relays calls, so there is no switch. */
        val relaySeat: Boolean = false,
        /**
         * What happened when this call rang the room's other people (CIRISServer 0.5.255),
         * by person key: ringing, busy, declined, unreachable, refused or in_call. Empty
         * until the node says; a call joined into one already going never rings.
         */
        val rung: Map<String, RungState> = emptyMap(),
        /** Who else has come into this call and not left it, by every key the node named them with. How they were rung is over. */
        val here: Set<String> = emptySet(),
        /** Nobody answered: everyone rung declined or was busy, or 45 s passed with nobody joining. */
        val noAnswer: NoAnswer? = null,
        /** How the node told the room, from the join answer; null when this joined a call already going. */
        val alert: CallAlert? = null,
        /**
         * Who else is in the call, by person with their nodes (CIRISServer 0.5.255 `in_call`):
         * from the join answer, then each `in_call` event. Null from a node before it. The
         * tiles are drawn from this, one per person ([CallSession.tilesFor]).
         */
        val people: List<InCallPerson>? = null,
        /**
         * 0.6 with F7 (CIRISServer, 2026-12-05): the node keys every call event by the
         * ROOM KEY in `member` (`in_call` sends it as `room_key`), and `person` is the
         * fed-ID, sent only when the node knows it. True once `in_call` carried a
         * `room_key`; then [voiceOf] keys by `member`. False on 0.5 and earlier 0.6,
         * where `person ?: member` is the key, as before.
         */
        val roomKeyed: Boolean = false,
        /** Room key -> fed-ID, for NAMES only (never to tell people apart). */
        val names: Map<String, String> = emptyMap(),
        /**
         * Nodes whose link to this device closed and has not come back (`leg_down {cause:
         * link_closed}`), each with the `member` the event named, if any; and the nodes of someone
         * the node called `lost` (`attendee_left {left: lost}`), or their own key where no node of
         * theirs is known. Cleared by a `leg_up` for the same node, by their joining again, and when
         * that person leaves. Who reads "Reconnecting" is [CallSession.reconnectingPeople].
         */
        val reconnecting: Map<String, String?> = emptyMap(),
        /**
         * Nodes this device counts as linked, for who reads "Reconnecting": the join answer's
         * `legs`, then `leg_up` and `leg_down`, and the node of a device that joined, whether or
         * not the node has said its link is up yet. Whether a link is up is [legsUp].
         */
        val linked: Set<String> = emptySet(),
        /** Nodes in [linked] only because their device joined: the node has not said a link to them is up. */
        val joinedNoLeg: Set<String> = emptySet(),
        /**
         * The node said this call gives way to another call of the room, and this device is
         * following it there (CSD-134 §2.5). Nothing on screen reads it: the call screen stays,
         * and what the person set (microphone, camera, share) is kept. False again once the other
         * call's socket is open, with that call's id in [callId].
         */
        val moving: Boolean = false,
        /** This device is in the call and not let into its group yet (`call_waiting`), until `call_started`. */
        val waiting: Boolean = false,
        /** The node said this device cannot hear everyone and only a new call fixes it (`start_a_new_call`). The call goes on. */
        val newCallWanted: Boolean = false,
        /** People of the room who must update their app to join this call (`member_must_update`), by their key, until they join. */
        val mustUpdate: Set<String> = emptySet(),
        /** People of the room who are in another call (`member_in_other_call`), by their key, until they join this one. */
        val inOtherCall: Set<String> = emptySet(),
        /** People waiting to be let into this call (`member_waits`), by their key, until they join. */
        val waits: Set<String> = emptySet(),
        /** This person's own other devices in the call (`in_call.me.other_devices`), by node. */
        val otherDevices: List<String> = emptyList(),
        /**
         * Nodes the node called too old for a call of three devices (`member_older`), until it takes that back or they leave.
         * What is said of them, and whether, is [olderSaid].
         */
        val older: Set<String> = emptySet(),
        /** Some people are waiting to be let in and the node did not say who (`member_waits {member: null}`), until someone joins. */
        val othersWait: Boolean = false,
        /** The node is holding back some of what this device sends (`own_media_withheld`), until `own_media_resumed`. */
        val ownMediaWithheld: Boolean = false,
    ) : CallState {
        /** Nodes the node itself said a link is up to: the join answer's `legs`, `leg_up`, `leg_path_changed`, until it says otherwise. */
        val legsUp: Set<String> get() = linked - joinedNoLeg

        /**
         * "This device can't reach the others in this call", with Rejoin under it (CSD-134 §2.4).
         * Drawn while all three hold: the node said `stranded` ([strandedSaid]: no link was up
         * then, and none has come up since); and this device is not waiting to be let in, since
         * a device that is not in the call's group yet has no link to expect. A `stranded` that
         * came while waiting is kept, and is drawn if the device is let in and still has no link.
         */
        val stranded: Boolean get() = strandedSaid && !waiting

        /**
         * [who] joined the call ([node]: the device they came on): nothing is said any more of
         * their needing an update, being in another call or waiting, and "some people are waiting"
         * is no longer known to be true.
         */
        fun arrived(who: String, node: String?): InCall =
            inThisCall(setOfNotNull(who.takeIf { it.isNotEmpty() }, node, names[who])).let { if (it.othersWait) it.copy(othersWait = false) else it }

        /**
         * The people or devices [keys] are in this call, as the node says (they joined, or a link
         * to a device of theirs is up): whatever was said of their not being in it is over. A node
         * says "in another call" of someone no link could be made to; a link that is up ends that.
         * And nobody rings any more, in a group either: the first answer ends the ring on every device
         * (CIRISServer `call_ring.rs`, `answered`); whoever didn't take it joins by the call's row in the chat.
         */
        fun inThisCall(keys: Set<String>): InCall =
            if (keys.isEmpty() || keys.all { it in here } && keys.none { it in mustUpdate || it in inOtherCall || it in waits || it in rung } && rung.values.none { it == RungState.RINGING }) this
            else copy(mustUpdate = mustUpdate - keys, inOtherCall = inOtherCall - keys, waits = waits - keys, rung = (rung - keys).filterValues { it != RungState.RINGING }, here = here + keys)

        internal fun withoutVideo(reasonId: String?, cause: String?, maxPeople: Int?): InCall =
            copy(videoAllowed = false, videoOff = VideoOff.of(reasonId, cause), videoMaxPeople = maxPeople ?: videoMaxPeople)

        /** Whether a press on the camera or on Share asks the node again: it refused for a reason that nothing here will take back. */
        val videoAskable: Boolean get() = !videoAllowed && videoOff == VideoOff.NOT_TAKEN

        /** Somebody else's shared screen that keeps this device from sharing: in a call of three people or more one shares at a time. */
        val sharedByOther: Share? get() = shares.values.firstOrNull()?.takeIf { CallSession.tilesFor(this).mapTo(mutableSetOf()) { it.person ?: it.member }.size >= 2 }

        /** Every device in the call but this one, as `in_call` lists them. */
        internal fun devices(): Set<String> = people.orEmpty().flatMap { it.nodes }.toSet() + otherDevices

        /**
         * How many devices are in the call, this one with them: THE one place that counts them (CSD-134 §2.7). Devices, not people: two
         * people with three devices have the fault of a call of three. Zero where the node does not say who is in the call.
         */
        val devicesInCall: Int get() = if (people == null) 0 else 1 + devices().size

        /**
         * Whose CIRIS is too old for this call, or null where there is nothing to say: fewer than three devices, or none of the older
         * ones is listed in the call (not yet, or not any more).
         */
        val olderSaid: OlderDevices? get() {
            if (older.isEmpty() || devicesInCall < CallSession.OUT_OF_TURN_FROM) return null
            val whose = people.orEmpty().filter { p -> p.nodes.any { it in older } }.map { it.person }
            return OlderDevices(own = otherDevices.any { it in older }, people = whose).takeIf { it.own || it.people.isNotEmpty() }
        }

        /** The older ones are named, and are why there is no video. */
        val olderStopsVideo: Boolean get() = !videoAllowed && videoOff == VideoOff.MUST_UPDATE && olderSaid != null

        /** The key a person is told apart by in this call, from an event's `member` and `person`. */
        fun voiceOf(member: String, person: String?): String = if (roomKeyed) member else person ?: member

        /** Remember [person] as the fed-ID behind [voice] when the node sent one. */
        fun named(voice: String, person: String?): InCall =
            if (roomKeyed && person != null && person != voice && names[voice] != person) copy(names = names + (voice to person)) else this
    }

    /** The node said no, by id (`call.not_a_member`, `call.anonymous_mode`, …). */
    /** [maxPeople] is the node's cap, where the refusal is `call.full`. */
    data class Refused(val reasonId: String, val maxPeople: Int? = null) : CallState

    /**
     * This device is out of the call; [reason] tells "you were removed" from "you left".
     * [endId] is the node's `reason_id` where it has a sentence of its own
     * ([CallSession.END_IDS]): the screen then says that sentence.
     */
    data class Left(
        val reason: LeaveReason,
        val maxPeople: Int? = null,
        val noAnswer: NoAnswer? = null,
        val endId: String? = null,
    ) : CallState
}

/** Whose devices are too old for the call: one of this person's [own], and [people] by the key `in_call` lists them with, each once. */
data class OlderDevices(val own: Boolean, val people: List<String>)

/** Why a call carries no video now. */
enum class VideoOff {
    /** Somebody's CIRIS is an older one, which says no number of people it can show. */
    MUST_UPDATE,
    /** More people than somebody's device, or the node, takes video for: [CallState.InCall.videoMaxPeople]. */
    TOO_MANY,
    /** The same, and the node says that it is somebody's device (`call.video_device_limit`): one in a browser shows two. */
    DEVICE_LIMIT,
    /** Another reason of the node's. No event need ever take it back, so a press asks again ([CallState.InCall.videoAskable]). */
    NOT_TAKEN;

    companion object {
        fun of(reasonId: String?, cause: String?): VideoOff = when {
            cause == CallSession.ALL_MUST_UPDATE -> MUST_UPDATE
            cause == CallSession.VIDEO_DEVICE_LIMIT && (reasonId == null || reasonId == CallSession.VIDEO_TWO_PEOPLE_ONLY) -> DEVICE_LIMIT
            reasonId == null || reasonId == CallSession.VIDEO_TWO_PEOPLE_ONLY -> TOO_MANY
            else -> NOT_TAKEN
        }
    }
}

/** A member's share: whose it is, so the tile reads "Ada's screen". */
data class Share(val member: String, val person: String?)

data class Attendee(
    /** The NODE key the stream arrives from (CIRISServer: Edge names a stream by its link). */
    val member: String,
    val streamId: ByteArray? = null,
    val sendingAudio: Boolean = false,
    val sendingVideo: Boolean = false,
    /** The node's reason when it paused this member's video, said on the tile. */
    val videoPaused: String? = null,
    /**
     * The PERSON who owns that node, from the server's roster, or null until it is
     * bound: the tile then reads "someone in this room". Name them from contacts.
     */
    val person: String? = null,
) {
    override fun equals(other: Any?) = other is Attendee && member == other.member &&
        (streamId?.contentEquals(other.streamId) ?: (other.streamId == null)) &&
        sendingAudio == other.sendingAudio && sendingVideo == other.sendingVideo && videoPaused == other.videoPaused &&
        person == other.person
    override fun hashCode() = listOf(member, streamId?.contentHashCode(), sendingAudio, sendingVideo, videoPaused, person).hashCode()
}

sealed interface CallNotice {
    data class OverBudget(val budget: Int) : CallNotice
    data class KeepRefused(val reasonId: String) : CallNotice
    data class PublishRefused(val reason: String, val budget: Int?) : CallNotice
}

/**
 * CSD-134 §2.1: why the media path to one member could not be set up. Every field
 * is the node's token, verbatim; the screen turns them into sentences by literal
 * key and shows anything it does not recognise raw, under Details.
 */
data class MediaPathFailure(
    val member: String,
    /** A closed set ([MediaPathText.CAUSES]); one this client does not know reads as `other`. */
    val cause: String,
    val reasonId: String?,
    /** Edge's own reading of whether trying again could help. */
    val retryable: Boolean,
    val retryAfterS: Int?,
    /** A stable snake_case token, always set for `other`; shown raw, never as a sentence. */
    val detail: String?,
    val localNat: NatReport?,
    /** The PEER's own claim about its network, on its clock: "as they report it". */
    val peerNat: NatReport?,
    /** `none_available`, `refused_by_policy` (only a server offered; servers never relay calls), or a newer token. */
    val relay: String?,
    val tried: List<PathAttempt>,
    /** The node's name for the member's owner, when it sends one; else the attendee map names them. */
    val person: String? = null,
)

/** One network's NAT behaviour (RFC 4787 axes), as edge measured or the peer reported it. */
data class NatReport(
    /** The one the sentence uses: open, full_cone, restricted, port_restricted, symmetric, unknown. */
    val legacyClass: String,
    val mapping: String? = null,
    val allocation: String? = null,
    val filtering: String? = null,
    val portPreserving: Boolean? = null,
    /** held_pcp, held_nat_pmp, held_upnp, none, not_tried. */
    val routerMapping: String? = null,
    val family: String? = null,
    val evidence: String? = null,
    val measuredAt: Long? = null,
) {
    val portHeld: Boolean get() = routerMapping?.startsWith("held_") == true
}

/** One way edge tried to reach the member, and what came of it. Details only. */
data class PathAttempt(
    val kind: String,
    val outcome: String,
    val attempts: Int? = null,
    val elapsedMs: Long? = null,
    val knocksSent: Int? = null,
    val sockets: Int? = null,
)

/** CSD-134: why someone left. A word this client does not know reads as [LOST], never as a choice. */
enum class LeaveReason(val wire: String) {
    LEFT("left"), BACKGROUNDED("backgrounded"), REMOVED("removed"), LOST("lost"),

    /** Edge 45.2.0 `ended:expired`: an ad-hoc call's community expired. */
    EXPIRED("expired"),

    /**
     * This device stopped carrying call media mid-call (edge 45.2.0
     * `ended:<token>`): it was set to shaped links only, or to anonymous mode.
     * Said with the same words as the join refusal, and not undone by a tap.
     */
    SHAPED_ONLY("shaped_only_no_media"),
    ANONYMOUS("onion_anonymous_no_media"),

    /**
     * This join made the call more people than the node carries (CIRISServer
     * 0.5.254: four). The people already there stay. Rejoining may work: two who
     * joined in the same seconds can both be turned away.
     */
    FULL("call_full"),

    /**
     * The call rang and nobody joined within 45 s, so the node left it (CIRISServer
     * 0.5.255: `call_ended {ended: "no_answer", reason_id: "call.no_answer"}`).
     */
    NO_ANSWER("no_answer");

    companion object {
        /**
         * Reads this client's words, edge's end tokens (`hung_up`, `revoked`, with or
         * without `ended:`) and the socket's close reason, which is the bare token.
         */
        fun of(wire: String?): LeaveReason = when (val w = wire?.removePrefix("ended:")) {
            "hung_up" -> LEFT
            "revoked" -> REMOVED
            else -> entries.firstOrNull { it.wire == w } ?: LOST
        }
    }
}

/** A path to [member] came back (edge 45.2.0): direct, or relayed by the member [through]. */
data class PathRestored(
    val member: String,
    /** A path kind; `peer_relay` means another member relays it, anything else reads "direct". */
    val via: String?,
    /** The relaying member's node key id, the same id space as attendees; null when direct. */
    val through: String? = null,
    /** The node's name for [member]'s owner, when it sends one. */
    val person: String? = null,
    /** The node's name for [through]'s owner, when it sends one. */
    val throughPerson: String? = null,
) {
    val direct: Boolean get() = via != "peer_relay"
}

/** `POST …/call/relay` answer: what the node is doing now, not what was asked. */
data class RelayAnswer(val relaying: Boolean, val relayingFor: Int, val serveSeat: Boolean) {
    companion object {
        /** The join answer's `relay` object (CIRISServer 0.5.254). Absent on an older node, or without a ruling: null. */
        fun parse(o: JsonObject): RelayAnswer? {
            fun bool(k: String) = (o[k] as? JsonPrimitive)?.takeIf { !it.isString }?.contentOrNull?.toBooleanStrictOrNull()
            return RelayAnswer(
                relaying = bool("relaying") ?: return null,
                relayingFor = (o["relaying_for"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0,
                serveSeat = bool("serve_seat") ?: false,
            )
        }
    }
}

/** How asking the node to relay, or to stop, ended. */
enum class RelayAsk { ANSWERED, REFUSED, FAILED }

/** The socket's text events (CSD-134 §3): one JSON object each, members as key ids only. */
/** A frame budget the node sent as null (0.6: an audio-only call has no per-frame cap). */
const val NO_FRAME_BUDGET: Int = Int.MAX_VALUE

/**
 * `frame_budget_bytes` as a number of bytes. JSON `null` is the node saying
 * there is no per-frame cap ([NO_FRAME_BUDGET]); an absent or unreadable value
 * is 0, the old reading, which holds frames until a `ready` names a budget.
 */
internal fun frameBudget(e: kotlinx.serialization.json.JsonElement?): Int = when {
    e is kotlinx.serialization.json.JsonNull -> NO_FRAME_BUDGET
    else -> (e as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0
}

sealed interface CallEvent {
    /** The node is ready for this device's frames, at this budget; sent again when the budget changes. */
    data class Ready(val frameBudgetBytes: Int, val fragmenting: Boolean = false) : CallEvent
    data class AttendeeJoined(
        val member: String, val streamId: String?, val person: String? = null,
        /** The node that joined, where the event names it (a node that speaks the per-device protocol). */
        val node: String? = null,
        /** The node's word that this is someone it had called `lost` coming back (`back: true`; after 0.7.1). */
        val back: Boolean = false,
    ) : CallEvent
    data class AttendeeLeft(
        val member: String, val streamId: String?, val left: LeaveReason, val person: String? = null,
        /** The node that left, where the event names it beside the person (0.6: `member` is the room key). */
        val node: String? = null,
        /**
         * The node's word was exactly `lost`: it stopped hearing from them and has NOT taken them off
         * the call (CIRISServer, 2026-12-18: they stay on its attendee list until they leave or the call
         * ends). Their tile stays. A word this client does not know also reads as [LeaveReason.LOST],
         * and is not this: that person's tile goes, as before.
         */
        val lost: Boolean = false,
    ) : CallEvent
    /**
     * Another device of someone already in the call joined it, or came back to it ([back]):
     * `attendee_device_joined` (a node that lists `chat:call:devices`; CIRISServer 0.7.2). The
     * person is one tile however many devices they have in the call; [member] is their key where
     * the node could say it.
     */
    data class DeviceJoined(val member: String?, val node: String?, val back: Boolean = false) : CallEvent

    /**
     * One device of someone who is still in the call on another left it, or was lost ([lost]):
     * `attendee_device_left`. The person stays: their tile, their name, the call's count.
     */
    data class DeviceLeft(val member: String?, val node: String?, val lost: Boolean = false) : CallEvent

    /**
     * This device is not let into the call's group yet (`call_waiting {cause}`, CIRISServer 0.7.2):
     * it is in the call and can send nothing until [CallStarted].
     */
    data class CallWaiting(val cause: String?) : CallEvent
    /** This device was let in (`call_started`): whatever it was waiting for is over. */
    data object CallStarted : CallEvent

    /**
     * How long the first sound took, in milliseconds from the join: asked to be let in, let in,
     * heard (`first_sound`). Logged, never drawn.
     */
    data class FirstSound(val askedMs: Long?, val letInMs: Long?, val heardMs: Long?) : CallEvent

    /**
     * The call goes on, and this device cannot hear everyone in it (`start_a_new_call {why:
     * group_went_on}`): only a new call fixes it. Not an end.
     */
    data class NewCallWanted(val why: String?) : CallEvent

    /** Someone in the room cannot join this call until their app is updated (`member_must_update`). [person] is their fed-ID, where the node knows it. */
    data class MemberMustUpdate(val member: String?, val node: String?, val person: String? = null) : CallEvent
    /**
     * A device in the call whose CIRIS is too old for a call of three devices ([older]), or no longer (`member_older`,
     * CIRISServer#1136). Read only where its one word is there, or where it is taken back; who it is, `in_call` says of [node].
     */
    data class DeviceOlder(val node: String, val older: Boolean) : CallEvent
    /** Someone in the room is in another call (`member_in_other_call`). */
    data class MemberInOtherCall(val member: String?, val node: String?, val person: String? = null) : CallEvent
    /**
     * Someone is waiting to be let into this call (`member_waits {member, cause}`); with no
     * [member], some people are, and the node does not say who.
     */
    data class MemberWaits(val member: String?, val cause: String?, val person: String? = null) : CallEvent

    /** The node is holding back some of what this device sends: its uplink is slow (`own_media_withheld`). */
    data class OwnMediaWithheld(val stream: String?) : CallEvent
    /** And sends it again (`own_media_resumed`). */
    data class OwnMediaResumed(val withheldMs: Long?) : CallEvent

    /** How large this device's pictures may be, a camera's and a share's alike (`video_limits`, CSD-134 §2.9): at joining, and on each change. */
    data class VideoLimitsSaid(val limits: ai.ciris.mobile.shared.calls.media.VideoLimits) : CallEvent

    /** Read so they are not logged as unknown; nothing is drawn for either. */
    data class TargetBitrate(val bps: Long?) : CallEvent
    data class NotAlerted(val why: String?) : CallEvent
    /**
     * The link to one NODE of someone in the call opened (CIRISServer 0.6.15 / 0.7.0). A leg is
     * per node, not per person: two devices are two legs. [member] is that node's person in
     * this room when the node names it (0.7.1).
     */
    data class LegUp(val node: String, val member: String?, val path: String?) : CallEvent
    /**
     * That link went. [cause] is the node's token, kept as sent; [memberLinked] is true while
     * another device of the same person is still linked, on a node that says so (after 0.7.1).
     */
    data class LegDown(
        val node: String, val member: String?, val cause: String?,
        val memberLinked: Boolean? = null, val upForMs: Long? = null,
    ) : CallEvent
    /** The link to [node] goes another way now ([from] to [to]: direct, forwarded, neighbour): it is up. */
    data class LegPathChanged(val node: String, val from: String?, val to: String?) : CallEvent
    data class EpochRolled(val epoch: Long) : CallEvent
    /** The node says [member]'s video reaches this device again. */
    data class VideoRestored(val member: String) : CallEvent
    /** A member's media stream started: their frames carry what it is, so nothing changes. */
    data class StreamAdded(val member: String, val streamId: String?) : CallEvent
    /**
     * This device's node has people to reach in the call and a link to none of them, and that
     * has lasted five seconds (`{"type":"stranded"}`, CIRISServer v0.7.6 `src/call_routes.rs`;
     * edge v47.5.4 `src/call/core.rs`, `STRANDED_AFTER_MS`). Once per spell, and no other
     * member: an older edge sent `epoch` and `reason` with it, which are read past. Nothing on
     * the socket takes it back but the next [LegUp], or [StrandedOver] from a node that sends it.
     */
    data object Stranded : CallEvent
    /** A link came up after a `stranded` (`{"type":"stranded_over"}`; from CIRISServer 0.7.7). Read now, so that node needs no new client. */
    data object StrandedOver : CallEvent
    data class TierChanged(val tier: String) : CallEvent
    data class VideoPaused(val member: String, val reason: String) : CallEvent
    data class KeepRefused(val reasonId: String) : CallEvent
    data class PublishRefused(val reason: String, val budget: Int?, val reasonId: String? = null, val maxPeople: Int? = null, val cause: String? = null) : CallEvent
    /** Whether this call carries video now: the node counts the people in it and says when that changes. */
    data class VideoAllowed(val allowed: Boolean, val maxPeople: Int?, val reasonId: String? = null, val cause: String? = null) : CallEvent
    /**
     * A codec change (CC, 2026-11-10): the member's new stream replaces the old one
     * in the same membership, make-before-break. The tile swaps in place; nobody left.
     */
    data class StreamReplaced(val member: String, val oldStreamId: String?, val newStreamId: String?) : CallEvent
    /** A member started sharing: a second stream and a second tile, "Ada's screen". */
    data class ShareStarted(val member: String, val streamId: String?, val person: String?) : CallEvent
    data class ShareStopped(val member: String, val streamId: String?) : CallEvent
    /** No media path to [failure].member could be set up (CSD-134 §2.1). Sent once per member, again only with changed facts. */
    data class MediaPathFailed(val failure: MediaPathFailure) : CallEvent
    /** A path came up after all; re-sent when the relaying member changes. */
    data class MediaPathRestored(val restored: PathRestored) : CallEvent
    /** Whether this device relays others' media, and for how many people. */
    data class RelayStatus(val relaying: Boolean, val relayingFor: Int) : CallEvent
    /** The call is over for this device ([ended] is edge's token); the socket closes next. */
    /** [maxPeople] is the node's cap, sent with `call_full`. */
    data class CallEnded(val ended: String, val reasonId: String?, val maxPeople: Int? = null) : CallEvent

    /**
     * This call gives way to another call of the same room, and the node joins that one by
     * itself (CIRISServer 0.7.1 `call_ring.rs` `give_way`). [callId] is the call that STAYS;
     * [why] is `both_called`, `rung` or `live_call`, and a word this client does not know
     * changes nothing: the move is the same.
     */
    data class CallReplaced(val callId: String, val why: String?) : CallEvent
    /** How each person rung answered the ring, once every node has answered or failed to. */
    data class Rung(val members: List<RungMember>) : CallEvent
    data class Declined(val member: String, val person: String?, val reason: String) : CallEvent
    data class NoAnswerEvent(val why: NoAnswer) : CallEvent
    /**
     * Send a keyframe next on [streamId] (edge 45.3 via CIRISServer 0.5.255): this device's
     * video resumed after edge held or dropped some, and receivers need a picture to start
     * from. At most once a second per stream, always on the main call socket, a share's too:
     * the share socket carries frames only (CIRISServer, 2026-11-28).
     */
    data class KeyframeWanted(val streamId: String, val why: String? = null) : CallEvent
    /** Who is in the call changed (CIRISServer 0.5.255): live legs plus the last minute's attendance. */
    data class InCallChanged(val inCall: InCallPeople) : CallEvent

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
        private fun JsonObject.l(k: String) = (this[k] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull
        private fun JsonObject.b(k: String) = (this[k] as? JsonPrimitive)?.takeIf { !it.isString }?.contentOrNull?.toBooleanStrictOrNull()

        internal fun natReport(o: JsonObject?): NatReport? = o?.let {
            NatReport(
                legacyClass = it.s("legacy_class") ?: "unknown",
                mapping = it.s("mapping"), allocation = it.s("allocation"), filtering = it.s("filtering"),
                portPreserving = it.b("port_preserving"), routerMapping = it.s("router_mapping"),
                family = it.s("family"), evidence = it.s("evidence"), measuredAt = it.l("measured_at"),
            )
        }

        /**
         * Lenient on purpose: a missing or odd field never drops the event, because a
         * call that fails silently is the defect this event exists to end. A missing
         * `retryable` reads as false, so nothing offers a retry edge did not.
         */
        internal fun mediaPathFailure(member: String, o: JsonObject): MediaPathFailure {
            // CIRISServer 0.5.254 nests the diagnostics under `diag`; 45.1.11's were top level.
            val d = (o["diag"] as? JsonObject) ?: o
            val peer = d["peer_nat"] as? JsonObject
            return MediaPathFailure(
                member = member,
                person = o.s("person"),
                cause = o.s("cause") ?: o.s("reason_id")?.substringAfterLast('.') ?: "other",
                reasonId = o.s("reason_id"),
                retryable = o.b("retryable") ?: false,
                retryAfterS = o.l("retry_after_s")?.toInt(),
                detail = d.s("detail") ?: o.s("detail"),
                localNat = natReport(d["local_nat"] as? JsonObject),
                // Frozen shape: {report, source: "self_reported"}; a bare report is read too.
                peerNat = natReport((peer?.get("report") as? JsonObject) ?: peer?.takeIf { "legacy_class" in it }),
                relay = o.s("relay"),
                tried = (d["tried"] as? JsonArray).orEmpty().mapNotNull { e ->
                    (e as? JsonObject)?.let {
                        PathAttempt(
                            kind = it.s("kind") ?: return@let null,
                            outcome = it.s("outcome") ?: "unknown",
                            attempts = it.l("attempts")?.toInt(), elapsedMs = it.l("elapsed_ms"),
                            knocksSent = it.l("knocks_sent")?.toInt(), sockets = it.l("sockets")?.toInt(),
                        )
                    }
                },
            )
        }

        /** Null for an unreadable or unknown event: a newer node's event is skipped, never fatal. */
        fun parse(text: String): CallEvent? {
            val o = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
            fun str(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull
            fun int(k: String) = str(k)?.toIntOrNull()
            return when (str("type")) {
                // 0.6 sends `frame_budget_bytes: null` on an audio-only join
                // (`call_routes.rs` `frame_budget`): no per-frame cap, not "no
                // ready". Dropping that frame left a voice call never ready.
                "ready" -> if (o.containsKey("frame_budget_bytes")) Ready(
                    frameBudget(o["frame_budget_bytes"]),
                    (o["fragmenting"] as? JsonPrimitive)?.contentOrNull == "true",
                ) else null
                "attendee_joined" -> str("member")?.let { AttendeeJoined(it, str("stream_id"), str("person"), o.s("node"), o.b("back") == true) }
                "attendee_left" -> str("member")?.let {
                    AttendeeLeft(it, str("stream_id"), LeaveReason.of(str("left")), str("person"), o.s("node"), lost = o.s("left") == CallSession.LOST_WIRE)
                }
                // Per-device calls (CIRISServer 0.7.2, `chat:call:devices`). Each needs the member or the
                // node to be placed; a frame with neither says nothing this client can use.
                "attendee_device_joined" -> if (o.s("member") != null || o.s("node") != null) DeviceJoined(o.s("member"), o.s("node"), o.b("back") == true) else null
                "attendee_device_left" -> if (o.s("member") != null || o.s("node") != null) {
                    DeviceLeft(o.s("member"), o.s("node"), lost = o.s("left") == CallSession.LOST_WIRE)
                } else null
                "call_waiting" -> CallWaiting(o.s("cause"))
                "call_started" -> CallStarted
                "first_sound" -> FirstSound(o.l("asked_ms"), o.l("let_in_ms"), o.l("heard_ms"))
                "start_a_new_call" -> NewCallWanted(o.s("why"))
                "member_must_update" -> if (o.s("member") != null || o.s("node") != null) MemberMustUpdate(o.s("member"), o.s("node"), o.s("person")) else null
                // The word is needed to say it, never to take it back. Any other word is another matter, and says nothing here.
                "member_older" -> {
                    val node = o.s("node")
                    val older = o.b("older")
                    val known = (o["what"] as? JsonArray).orEmpty().any { (it as? JsonPrimitive)?.takeIf { w -> w.isString }?.content == CallSession.JOINS_OUT_OF_TURN }
                    if (node == null || older == null || older && !known) null else DeviceOlder(node, older)
                }
                "member_in_other_call" -> if (o.s("member") != null || o.s("node") != null) MemberInOtherCall(o.s("member"), o.s("node"), o.s("person")) else null
                // `member: null` is the node's own way of saying "some people, not named".
                "member_waits" -> MemberWaits(o.s("member"), o.s("cause"), o.s("person"))
                "own_media_withheld" -> OwnMediaWithheld(o.s("stream"))
                "own_media_resumed" -> OwnMediaResumed(o.l("withheld_ms"))
                // What cannot be read counts as the careful value and never costs the message.
                "video_limits" -> VideoLimitsSaid(
                    ai.ciris.mobile.shared.calls.media.VideoLimits(
                        largeFrames = o.b("large_frames") == true,
                        frameBudgetBytes = o.l("frame_budget_bytes")?.takeIf { it > 0 }?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt(),
                        targetBps = o.l("target_bps")?.takeIf { it >= 0 },
                        path = o.s("path"),
                        // An entry without a codec is left out; a list that is not one counts as not said.
                        shows = (o["shows"] as? JsonArray)?.mapNotNull { e ->
                            (e as? JsonObject)?.let { s -> s.s("codec")?.let { ai.ciris.mobile.shared.calls.media.Shows(it, s.l("max_height")?.takeIf { h -> h in 1..65_536 }?.toInt()) } }
                        },
                        silent = (o.l("silent") ?: 0).coerceIn(0, 10_000).toInt(),
                    ),
                )
                "target_bitrate" -> TargetBitrate(o.l("bps"))
                "not_alerted" -> NotAlerted(o.s("why"))
                // Legs (CIRISClient#500). `node` is required: a leg is a node's. Everything else is
                // optional, so a node that adds or drops a member never costs the event.
                "leg_up" -> o.s("node")?.let { LegUp(it, o.s("member"), o.s("path")) }
                "leg_down" -> o.s("node")?.let { LegDown(it, o.s("member"), o.s("cause"), o.b("member_linked"), o.l("up_for_ms")) }
                "leg_path_changed" -> o.s("node")?.let { LegPathChanged(it, o.s("from"), o.s("to")) }
                "epoch_rolled" -> (o["epoch"] as? JsonPrimitive)?.longOrNull?.let { EpochRolled(it) }
                "tier_changed" -> str("tier")?.let { TierChanged(it) }
                "keep_refused" -> str("reason_id")?.let { KeepRefused(it) }
                "publish_refused" -> PublishRefused(str("reason") ?: "", int("budget"), str("reason_id"), int("max_people"), str("cause"))
                // `allowed` must be a JSON true or false: anything else is not a ruling either way.
                "video_allowed" -> (o["allowed"] as? JsonPrimitive)?.takeIf { !it.isString }?.contentOrNull?.toBooleanStrictOrNull()
                    ?.let { VideoAllowed(it, int("max_people"), str("reason_id"), str("cause")) }
                // The server's vectors (b08f3eca) name the new stream `new_stream_id`; its
                // 0.5.246 socket was described as sending `stream_id`. Either is read.
                "stream_replaced" -> str("member")?.let { StreamReplaced(it, str("old_stream_id"), str("new_stream_id") ?: str("stream_id")) }
                // 0.5.246: one member's video stopped reaching this device, by id
                // (call.relay_canonical_audio_only: the route carries audio only).
                "video_unavailable" -> str("member")?.let { VideoPaused(it, str("reason_id") ?: "") }
                "video_restored" -> str("member")?.let { VideoRestored(it) }
                "share_started" -> str("member")?.let { ShareStarted(it, str("stream_id"), str("person")) }
                // Edge v45.0.0's names: a second stream (kind `share`) is a shared screen; any
                // other kind is a member's media, which their frames already say (CC rc18:
                // an unknown kind renders as media).
                "stream_added" -> str("member")?.let { m ->
                    if (str("kind") == "share") ShareStarted(m, str("stream_id"), str("person")) else StreamAdded(m, str("stream_id"))
                }
                "stream_ended" -> str("member")?.let { ShareStopped(it, str("stream_id")) }
                "stranded" -> Stranded
                "stranded_over" -> StrandedOver
                "share_stopped" -> str("member")?.let { ShareStopped(it, str("stream_id")) }
                "media_path_failed" -> str("member")?.let { m -> MediaPathFailed(mediaPathFailure(m, o)) }
                "media_path_restored" -> str("member")?.let {
                    MediaPathRestored(PathRestored(it, str("via"), str("through"), str("person"), str("through_person")))
                }
                // `relaying_for` is PEOPLE (the server maps nodes to owners); `relaying_for_nodes` is diag.
                "relay_status" -> (o["relaying"] as? JsonPrimitive)?.takeIf { !it.isString }?.contentOrNull?.toBooleanStrictOrNull()
                    ?.let { RelayStatus(it, int("relaying_for") ?: 0) }
                "call_ended" -> str("ended")?.let { CallEnded(it, str("reason_id"), int("max_people")) }
                "call_replaced" -> str("call_id")?.let { CallReplaced(it, str("why")) }
                "ringing" -> Rung(
                    (o["members"] as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { e ->
                        val m = e as? JsonObject ?: return@mapNotNull null
                        fun s(k: String) = (m[k] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
                        val member = s("member") ?: return@mapNotNull null
                        RungMember(member, s("person"), RungState.of(s("state")))
                    },
                )
                "notified" -> Rung(
                    (o["members"] as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { e ->
                        val m = e as? JsonObject ?: return@mapNotNull null
                        fun s(k: String) = (m[k] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
                        val member = s("member") ?: return@mapNotNull null
                        RungMember(member, s("person"), RungState.of(s("state")))
                    },
                )
                "declined" -> str("member")?.let { Declined(it, str("person"), str("reason") ?: "declined") }
                "keyframe_wanted" -> str("stream_id")?.let { KeyframeWanted(it, o.s("why")) }
                "in_call" -> InCallChanged(InCallPeople.parse(o))
                "no_answer" -> NoAnswerEvent(NoAnswer.of(str("why")))
                else -> null
            }
        }
    }
}

/** `POST /v1/chat/{room}/call` answer (CSD-134 §3). */
data class CallJoinAnswer(
    val callId: String,
    val streamId: String,
    val epoch: Long,
    val frameBudgetBytes: Int,
    val serviceTier: String?,
    val attendees: List<String>,
    /** False when the call already has more people than the node carries video for. Absent from the node means no limit. */
    val videoAllowed: Boolean = true,
    val videoMaxPeople: Int? = null,
    val videoCause: String? = null,
    /** Whether the node is relaying others' media as of this join; null from a node before 0.5.254. */
    val relay: RelayAnswer? = null,
    /** Each attendee node's owner (`attendee_people`), so a tile can name the person. */
    val attendeePeople: Map<String, String> = emptyMap(),
    /** The alert the node used (CIRISServer 0.5.255); null for a join into a live call, or from an older node. */
    val alert: CallAlert? = null,
    /** Who else is in the call, by person with their nodes, and which node is this device (CIRISServer 0.5.255). */
    val inCall: InCallPeople? = null,
    /** The nodes a link is already up to when the join answers (`legs`); empty where the node sends none. */
    val legs: Set<String> = emptySet(),
) {
    companion object {
        /**
         * Read leniently: an attendee may arrive as a bare key id or as an object
         * with `member` or `key_id`, until the routes are on a tag.
         */
        fun parse(o: JsonObject): CallJoinAnswer {
            fun str(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull
            val attendees = (o["attendees"]?.let { runCatching { it.jsonArray }.getOrNull() } ?: emptyList<JsonElement>())
                .mapNotNull { a ->
                    (a as? JsonPrimitive)?.contentOrNull
                        ?: runCatching { a.jsonObject }.getOrNull()?.let { (it["member"] ?: it["key_id"])?.jsonPrimitive?.contentOrNull }
                }
            return CallJoinAnswer(
                callId = str("call_id") ?: "",
                streamId = str("stream_id") ?: "",
                epoch = (o["epoch"] as? JsonPrimitive)?.longOrNull ?: 0,
                frameBudgetBytes = frameBudget(o["frame_budget_bytes"]),
                serviceTier = str("service_tier"),
                attendees = attendees,
                videoAllowed = (o["video_allowed"] as? JsonPrimitive)?.takeIf { !it.isString }?.contentOrNull?.toBooleanStrictOrNull() ?: true,
                videoMaxPeople = str("video_max_people")?.toIntOrNull(),
                videoCause = str("video_cause") ?: str("cause"),
                relay = (o["relay"] as? JsonObject)?.let { RelayAnswer.parse(it) },
                attendeePeople = (o["attendee_people"]?.let { runCatching { it.jsonArray }.getOrNull() } ?: emptyList<JsonElement>())
                    .mapNotNull { e ->
                        val p = runCatching { e.jsonObject }.getOrNull() ?: return@mapNotNull null
                        val m = (p["member"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                        val who = (p["person"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                        m to who
                    }.toMap(),
                alert = CallAlert.of(str("alert")),
                inCall = ((o["in_call"] ?: (o["joined"] as? JsonObject)?.get("in_call")) as? JsonObject)
                    ?.let { InCallPeople.parse(it) },
                // Node key ids; an entry of any other shape is not a leg this client can name.
                legs = (o["legs"] as? JsonArray).orEmpty()
                    .mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.contentOrNull }.toSet(),
            )
        }
    }
}

/** A refusal by id from the call routes. */
class CallRefusal(val reasonId: String, detail: String? = null, val maxPeople: Int? = null, val why: String? = null) : Exception(detail ?: reasonId)

/** The node side, injected so the session is driven by a fake in tests. */
interface CallTransport {
    suspend fun join(room: String, video: Boolean): CallJoinAnswer

    /** Join, saying whether this device relays for others; null leaves it to the node. */
    suspend fun join(room: String, video: Boolean, relay: Boolean?): CallJoinAnswer = join(room, video)
    /** With the opener's [alert] (CIRISServer 0.5.255); a transport that cannot say it leaves it to the node. */
    suspend fun join(room: String, video: Boolean, relay: Boolean?, alert: CallAlert?): CallJoinAnswer = join(room, video, relay)
    /** `GET /v1/chat/{room}/call`'s `reach`, before joining (CIRISServer 0.5.255); null where the node has none. */
    suspend fun reach(room: String): List<ReachMember>? = null

    /**
     * The id of the call this device's node is in, in [room], or null when it is in none
     * (`GET …/call`, `joined.call_id`). Read while a call gives way to another, to learn when the
     * node has joined that one. A transport that cannot say answers null.
     */
    suspend fun joinedCall(room: String): String? = null
    suspend fun leave(room: String)

    /** POST …/call/relay `{relay}`: switch relaying live. A node without the route refuses by name. */
    suspend fun setRelay(room: String, relay: Boolean): RelayAnswer = throw CallRefusal(RELAY_UNAVAILABLE)

    /** POST …/call/stats (CIRISServer 0.6): what this device measured. A transport without it says so. */
    suspend fun postStats(room: String, stats: CallStats): StatsAnswer = StatsAnswer.NOT_SERVED

    /** `POST …/call/shows`: what this device can show from now on, the whole list. True once the node took it. */
    suspend fun sayShows(room: String, shows: List<ai.ciris.mobile.shared.calls.media.Shows>): Boolean = false

    /** Leave, saying why: the node passes `backgrounded` on to the others (CSD-134). */
    suspend fun leave(room: String, reason: LeaveReason) = leave(room)
    suspend fun openFrames(room: String): CallSocket

    /**
     * Start sharing a screen or window (CSD-134): a second own stream with no
     * `replaces`, its frames on their own socket. Needs Edge 45.1 on the node; a
     * node without the route refuses by name.
     */
    suspend fun startShare(room: String): CallShareAnswer = throw CallRefusal(SHARE_UNAVAILABLE)
    suspend fun openShareFrames(room: String): CallSocket = throw CallRefusal(SHARE_UNAVAILABLE)
    suspend fun stopShare(room: String) = Unit

    companion object {
        const val SHARE_UNAVAILABLE = "call.share_unavailable"
        const val RELAY_UNAVAILABLE = "call.relay_unavailable"
        /** The stop's answer when the node has no share from this device: already stopped. */
        const val NO_SHARE = "call.no_share"
    }
}

/** `POST /v1/chat/{room}/call/share` answer. */
data class CallShareAnswer(val streamId: String, val frameBudgetBytes: Int)

interface CallSocket {
    val incoming: Flow<CallSocketMessage>
    fun send(bytes: ByteArray)

    /**
     * How long the frame now being handed to the node has been on its way there; 0 when none is. More than a picture's
     * time means that the way to the node, or the node, does not keep up. It says nothing of the line beyond the node.
     */
    val behindMs: Long get() = 0

    /** Frames that found no room and were left out, since the socket opened. */
    val leftOut: Int get() = 0

    fun close()
}

sealed interface CallSocketMessage {
    class Binary(val bytes: ByteArray) : CallSocketMessage
    class Text(val text: String) : CallSocketMessage
    /** [reason] is the close reason: this device's own leave reason when the node ended it. */
    class Closed(val reason: String?) : CallSocketMessage
}

/**
 * Sharing this device's screen or one window (CSD-134): its own stream and its
 * own socket. Frames from [source] go through [encoder] and out; nothing comes
 * back on this socket (receivers see the share on their main call socket).
 */
class CallShare(
    private val room: String,
    private val transport: CallTransport,
    private val scope: kotlinx.coroutines.CoroutineScope,
    /** Read the call again after a share write got no answer; the caller decides what that is. */
    private val reread: suspend () -> Unit = {},
    /**
     * Asked when the node closes the share's socket: true when the call is giving way to another
     * call of the room (CSD-134 §2.5), where the share is the person's and goes with them. The
     * share then stays as it is, sending nothing, until [afterMove].
     */
    private val moving: suspend () -> Boolean = { false },
) {
    sealed interface State {
        data object Idle : State
        data object Starting : State
        /** The start got no answer (a timeout, a 5xx): not sharing, and whether the node started it is not known. */
        data object NotKnown : State
        data class Sharing(val streamId: String, val budget: Int, val fragmenting: Boolean = false) : State
        data class Refused(val reasonId: String, val cause: String? = null, val maxPeople: Int? = null) : State
        data object Stopped : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()
    private var socket: CallSocket? = null
    private var reader: Job? = null
    /** The socket closed while the call was moving: nothing is sent, and [afterMove] says what becomes of the share. */
    @kotlin.concurrent.Volatile
    private var held = false

    private val _stopUnconfirmed = MutableStateFlow(false)
    /** This device stopped sending (capture and socket are down) but the node did not answer the stop. Never "the node recorded it". */
    val stopUnconfirmed: StateFlow<Boolean> = _stopUnconfirmed.asStateFlow()

    fun start() {
        if (_state.value is State.Starting || _state.value is State.Sharing) return
        _state.value = State.Starting
        _stopUnconfirmed.value = false
        scope.launch { open { _state.value is State.Starting } }
    }

    /**
     * The call's move to another call of the room is over (CSD-134 §2.5). [moved]: the node is
     * in the other call now, and a share that was on is started again there as a new stream,
     * whether or not its old socket closed (a 0.7.1 node leaves it open, on a call the node has
     * left). Not moved: the call is the one it was; a share whose socket closed meanwhile has
     * stopped, and one whose socket is open goes on.
     */
    fun afterMove(moved: Boolean) {
        if (_state.value !is State.Sharing) return
        if (!moved) {
            if (held) { held = false; _state.value = State.Stopped }
            return
        }
        held = false
        reader?.cancel()
        socket?.close()
        socket = null
        PlatformLogger.i("CallShare", "[share] the call moved: starting the share again in the call the node joined")
        scope.launch { open { _state.value is State.Sharing } }
    }

    /** Ask the node for a share and open its socket. [wanted] is false once the person stopped it meanwhile. */
    private suspend fun open(wanted: () -> Boolean) {
        val answer = try { transport.startShare(room) } catch (e: CallRefusal) {
            _state.value = State.Refused(e.reasonId, e.why, e.maxPeople); return
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            // No answer: the node may or may not have started it. This device is not sharing.
            _state.value = State.NotKnown
            runCatching { transport.stopShare(room) }
            runCatching { reread() }
            return
        }
        // Stopped while the start was in flight: it must not come back as Sharing.
        if (!wanted()) { runCatching { transport.stopShare(room) }; return }
        val s = try { transport.openShareFrames(room) } catch (e: Exception) {
            runCatching { transport.stopShare(room) }
            _state.value = State.Refused(CallSession.PLUMBING); return
        }
        if (!wanted()) { s.close(); runCatching { transport.stopShare(room) }; return }
        socket = s
        PlatformLogger.i("CallShare", "[share] sharing stream=${answer.streamId.take(12)} socket open")
        _state.value = State.Sharing(answer.streamId, answer.frameBudgetBytes)
        reader = scope.launch {
            s.incoming.collect { m ->
                if (m is CallSocketMessage.Text) {
                    val e = CallEvent.parse(m.text)
                    val cur = _state.value
                    if (e is CallEvent.Ready && cur is State.Sharing) {
                        _state.value = cur.copy(budget = e.frameBudgetBytes, fragmenting = e.fragmenting)
                    }
                    // Refused on its own socket: nothing more is sent, and the node is told that it is over.
                    if (e is CallEvent.PublishRefused && e.reasonId != null && cur is State.Sharing) {
                        PlatformLogger.w("CallShare", "[share] refused reason_id=${e.reasonId} cause=${e.cause ?: "-"}")
                        val s = socket
                        socket = null
                        _state.value = State.Refused(e.reasonId, e.cause, e.maxPeople)
                        s?.close()
                        runCatching { transport.stopShare(room) }
                    }
                }
                if (m is CallSocketMessage.Closed) {
                    socket = null
                    if (moving()) {
                        PlatformLogger.i("CallShare", "[share] socket closed while the call moves: held")
                        held = true
                    } else if (_state.value !is State.Refused) {
                        _state.value = State.Stopped
                    }
                }
            }
        }
    }

    /** The share's own way to the node ([CallSocket.behindMs], [CallSocket.leftOut]). */
    val behindMs: Long get() = socket?.behindMs ?: 0
    val leftOut: Int get() = socket?.leftOut ?: 0

    fun publish(frame: OutgoingFrame): Boolean {
        val s = _state.value as? State.Sharing ?: return false
        if (!s.fragmenting && frame.payload.size > s.budget) return false
        socket?.send(CallFrames.encode(frame)) ?: return false
        return true
    }

    fun stop() {
        reader?.cancel()
        socket?.close()
        socket = null
        // A share held across a move has no share on the node to stop: the call it was in is gone.
        val wasSharing = _state.value is State.Sharing && !held
        held = false
        // Local first, unconditionally: the socket is closed and the state leaves Sharing, so
        // publish() sends nothing, whatever the node answers.
        _state.value = State.Stopped
        PlatformLogger.i("CallShare", "[share] stop was_sharing=$wasSharing")
        if (wasSharing) scope.launch {
            try { transport.stopShare(room) } catch (e: CancellationException) { throw e } catch (e: CallRefusal) {
                // `call.no_share`: the node holds no share from this device, which is what was asked.
                if (e.reasonId != CallTransport.NO_SHARE) {
                    PlatformLogger.w("CallShare", "[share] stop refused reason_id=${e.reasonId}")
                    _stopUnconfirmed.value = true
                    runCatching { reread() }
                }
            } catch (e: Exception) {
                PlatformLogger.w("CallShare", "[share] stop got no answer: ${e::class.simpleName}")
                _stopUnconfirmed.value = true
                runCatching { reread() }
            }
        }
    }
}

/** One person rung, as the node reports it on the caller's socket. */
data class RungMember(val member: String, val person: String?, val state: RungState)

/** How a ring went for one person (CIRISServer 0.5.255 `member_states`). An unknown word is [OTHER]. */
enum class RungState(val wire: String?) {
    RINGING("ringing"),
    /** Told of the call, not rung (`alert: notify`). */
    NOTIFIED("notified"),
    IN_CALL("in_call"),
    BUSY("busy"),
    DECLINED("declined"),
    /** No path to them now, or no answer within 8 s. */
    UNREACHABLE("unreachable"),
    /** Their node refused the ring, e.g. it does not hold this room yet. */
    REFUSED("refused"),
    OTHER(null);

    companion object {
        fun of(s: String?): RungState = entries.firstOrNull { it.wire != null && it.wire == s } ?: OTHER
    }
}

/** Why nobody answered: everyone rung declined or was busy, or the 45 s ran out. */
enum class NoAnswer {
    DECLINED, TIMEOUT,

    /**
     * The ring never reached anyone: its envelope found no route, the node resent it while
     * ring time remained, and nobody was reached (CIRISServer#1010). Said as its own line,
     * never as a decline.
     */
    UNREACHABLE;

    companion object {
        /** `no_answer.why`. A word this client does not know reads as a decline, as before. */
        fun of(why: String?): NoAnswer = when (why) {
            "timeout" -> TIMEOUT
            "unreachable" -> UNREACHABLE
            else -> DECLINED
        }
    }
}

/**
 * How the room's other people hear of a call, the opener's choice (CIRISServer 0.5.255,
 * Eric's ruling): [RING] rings them, [NOTIFY] tells them without ringing, [OPEN] sends
 * nothing. An unknown word reads as null, which leaves it to the node.
 */
enum class CallAlert(val wire: String) {
    OPEN("open"), NOTIFY("notify"), RING("ring");

    companion object {
        fun of(s: String?): CallAlert? = entries.firstOrNull { it.wire == s }

        /** The node's own default when none is asked: a room of at most four rings, a bigger one is told. */
        const val RING_UP_TO_PEOPLE = 4
        fun defaultFor(roomPeople: Int?): CallAlert =
            if ((roomPeople ?: 2) <= RING_UP_TO_PEOPLE) RING else NOTIFY
    }
}

/**
 * The join answer's `in_call` (CIRISServer 0.5.255): this device, and one entry per OTHER
 * person in the call with the nodes they are in it from. [InCallPerson.connected] is
 * whether a leg to one of those nodes is up.
 */
data class InCallPeople(
    val meNode: String?,
    val mePerson: String?,
    val people: List<InCallPerson>,
    /** The node sent `room_key` (0.6 with F7): [InCallPerson.person] is that room key. */
    val roomKeyed: Boolean = false,
    /** This person's other devices in the call (`me.other_devices`); [people] leaves this person out. None where the node doesn't say. */
    val otherDevices: List<String> = emptyList(),
) {
    internal fun devices(): Set<String> = people.flatMap { it.nodes }.toSet() + otherDevices

    /** Room key -> fed-ID, from the entries that carried both. */
    val names: Map<String, String>
        get() = if (!roomKeyed) emptyMap() else people.mapNotNull { p -> p.name?.let { p.person to it } }.toMap()

    companion object {
        fun parse(o: JsonObject): InCallPeople {
            fun str(x: JsonObject?, k: String) = (x?.get(k) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
            val me = o["me"] as? JsonObject
            val people = (o["people"] as? JsonArray).orEmpty().mapNotNull { e ->
                val p = e as? JsonObject ?: return@mapNotNull null
                // F7: `room_key` is who this is; `person` became the fed-ID, sent only when known.
                val roomKey = str(p, "room_key")
                val person = roomKey ?: str(p, "person") ?: return@mapNotNull null
                InCallPerson(
                    person = person,
                    name = if (roomKey != null) str(p, "person") else null,
                    nodes = (p["nodes"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull },
                    connected = (p["connected"] as? JsonPrimitive)?.takeIf { !it.isString }?.contentOrNull?.toBooleanStrictOrNull() ?: false,
                )
            }
            val keyed = str(me, "room_key") != null ||
                (o["people"] as? JsonArray).orEmpty().any { (it as? JsonObject)?.get("room_key") != null }
            return InCallPeople(
                str(me, "node"), str(me, "room_key") ?: str(me, "person"), people, keyed,
                otherDevices = (me?.get("other_devices") as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { n -> n.isString }?.content }.distinct(),
            )
        }
    }
}

/**
 * One other person in the call. [person] is the key they are told apart by: the room key
 * on 0.6 (`room_key`), else the node's `person`. [name] is their fed-ID, for naming only,
 * present when the node knows it (0.6 with F7).
 */
data class InCallPerson(val person: String, val nodes: List<String>, val connected: Boolean, val name: String? = null)

/**
 * How reachable one other person in the room is, as this node sees it (CIRISServer
 * 0.5.255 `reach.members[]`, edge 45.3 peer_reach): [reachableNow] true for a live link
 * or a path to dial, false for none, null when the node could not tell.
 */
data class ReachMember(
    val person: String,
    val nodes: List<String>,
    val inCall: Boolean,
    val lastHeardMsAgo: Long?,
    val reachableNow: Boolean?,
    val reachState: String?,
) {
    companion object {
        /** The `reach` object, at the top level or under `joined`; null when absent. */
        fun parseList(o: JsonObject): List<ReachMember>? {
            val reach = (o["reach"] ?: (o["joined"] as? JsonObject)?.get("reach")) as? JsonObject ?: return null
            return (reach["members"] as? JsonArray).orEmpty().mapNotNull { e ->
                val m = e as? JsonObject ?: return@mapNotNull null
                fun str(k: String) = (m[k] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
                fun bool(k: String) = (m[k] as? JsonPrimitive)?.takeIf { !it.isString }?.contentOrNull?.toBooleanStrictOrNull()
                val person = str("person") ?: str("member") ?: return@mapNotNull null
                ReachMember(
                    person = person,
                    nodes = (m["nodes"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull },
                    inCall = bool("in_call") ?: false,
                    lastHeardMsAgo = (m["last_heard_ms_ago"] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull,
                    reachableNow = bool("reachable_now"),
                    reachState = str("reach_state"),
                )
            }
        }
    }
}
