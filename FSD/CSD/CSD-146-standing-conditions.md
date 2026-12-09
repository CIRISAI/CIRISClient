# CSD-146 — What holds now (the notice on every screen)

**CSD**: CSD-146 · **Standard**: CSD/3 (`CSD.md`) · **Origin**: Eric, 2026-12-04: a card for critical notifications (update available, halt, ringing calls, pause active, stopped by owner), and "the client is responsible for making the resume accessible easily"
**Reads with**: CSD-067 and CSD-003 (the accord halt), CSD-010 and CSD-024 (pause), CSD-134 (rings, the call bar), CSD-095 (a change to your devices), CSD-041 (a deferral waiting on a person), CSD-056 (billing sign-in), CSD-145 (reserved: the owner's stop itself)
**Placed**: in the app shell, over every screen. **No screen of its own** (§2).
**Flow**: none yet. Every node route below is pending (§3).

```yaml csd:stage
stage: sketched
owner: CIRISClient
```

> **Design for after the 0.6 roll.** Nothing here is built as one thing. Five
> pieces exist separately in the code (§6.1). The node's read is agreed in shape
> with CIRISServer and not built. Four questions are CIRISConstitution's to
> settle (§6.2). This card describes what is ruled and marks the rest open.

## 1. Mission (why)

**Whatever screen you are on, you can see what holds on your node and your
agent right now: what it is, since when, who can clear it, and the way to clear
it if that is you. It stays until the thing itself ends, and it is never drawn
from a guess.**

Today a person in a chat cannot tell that an accord halt is in force, that
their agent is paused, or that they stopped it yesterday and it is still
stopped. Each of those is shown on one screen and nowhere else, so a message
that goes unanswered looks like a fault. An owner's stop holds until that owner
clears it, in every layout and across restarts; an owner who cannot find the
way to clear it has an agent that is off for good. Serves **Transparency**
(the true state is in front of the person, with its reason beside it, CC 4.5.13)
and **Autonomy** (the owner's own stop is theirs to lift, in one step).

**Falsifiable:** with any condition of §2.1 holding, on any screen in the shell,
the notice names it within one read of the node; with none holding, nothing is
drawn; with the node unreachable, the notice says so and never says "nothing
holds".

## 2. Surface (what)

The notice is not a screen and no sidebar row reaches it, so it has no
`csd:surface` the checker can resolve; the block below is plain `yaml` for that
reason (CSD-108's precedent). Where it is placed in the registry's terms is open
(§6.2, item 1).

```yaml
surface: null
placed: the app shell, above the screen in every circle and tab, wherever a session exists
```

**One strip, one list.** A strip at the top of every screen names the first
condition that holds (order in §2.3). When more than one holds it ends with
"and {n} more"; pressing it opens the list, one row per condition. The strip is
a StateBlock bound to one read (§3): it has a state on every screen, and "nothing
holds" is the `empty` state, which draws nothing. A ring is not in the strip: it
keeps its own banner over the screen (CSD-134), because it ends by itself in
seconds and carries Answer and Decline.

### 2.1 What can hold

Four classes. The class decides whether it can be put away and whether it comes
back.

**Standing: stays while it holds, cannot be put away.**

| condition | what the strip says | what the person can do | source |
|---|---|---|---|
| Accord halt, one holder's (`accord_halt`, standing `lone`) | "Accord halt in force. Agents are held from acting. It lapses {lapses_at} unless a majority of the accord confirms it." | open the Safety tab (CSD-067) | node |
| Accord halt, confirmed (`accord_halt`, standing `confirmed`) | "Accord halt confirmed. It stands until a majority of the accord lifts it." | open the Safety tab | node |
| Accord drill (`accord_drill`) | "Drill. A test of the accord halt." Marked as a drill everywhere it is drawn (CC 4.2.1.2) | open the Safety tab | node |
| An accord kind this app does not know (`accord_unknown`) | "The accord sent something this app does not recognise." Never drawn as a notice from the accord | open the Safety tab | node |
| Agent stopped by its owner (`agent_stopped_by_owner`) | to the owner: "You stopped your agent {since}. It stays stopped until you resume it." To anyone else: "This agent was stopped by its owner. Only the owner can resume it." | owner: **Resume**, one step (§2.2) | node, from the agent |
| Agent paused (`agent_paused`) | "Your agent is paused. Messages wait until it is resumed." | owner or admin: **Resume**, one step | node, from the agent |
| Agent setup not finished (`agent_setup_incomplete`) | "Agent setup is not finished." | owner: open setup | node, from the agent |
| The node cannot tell (`state: unknown` on any of the above) | "Can't tell whether {the condition} holds." Never absent, never "running" | Try again | node |
| A kind this app does not know | "Something holds on this node that this app does not know by name. Since {since}." | none | node |
| The node cannot be reached | "Can't reach your node. Last read {time}." with what held at that read, marked as of then | Try again | the app |
| The session is no longer valid | "Your session is no longer valid. Sign in again to continue." | Sign in | the app |
| You are in a call | the call bar (CSD-134 owns its controls; this card places it above the strip) | Mute, Camera, Leave, return | the app |

**Waiting on you: stays until answered, and carries its clock.**

| condition | what the strip says | what the person can do | source |
|---|---|---|---|
| A change to your devices lands by itself (CSD-095) | "A change to your devices takes effect {earliest_lone_at} unless you object." | open it: Agree or Object | node: **kind not yet agreed** (§3) |
| The agent is waiting on a person (CSD-041) | "Your agent is waiting on {n} decision(s). Oldest since {since}." | open Someone I trust | node, from the agent: **kind not yet agreed** (§3) |

**Passing: interrupts, ends by itself.** A ring and the quieter "{who} started
a call" (CSD-134). A lift: when the node says a condition ended
(`condition_ended`), one line for a short time, "The accord halt was lifted
{time}." It is not kept in the list; a lifted or lapsed halt is history, not
something that holds.

**Advisory: may be put away, and returns when the fact changes.**

| condition | what the strip says | source |
|---|---|---|
| A notice from the accord (`accord_notify`) | "Notice from the accord." Never drawn like a halt (CC 4.2.1.2) | node |
| The node and the app are on different versions | "This node runs {node_version} and this app is {app_version}. Update the older one." | the app: its own compare. **The node has no source for "a newer build exists"** (§3) |
| Billing sign-in has lapsed (CSD-056) | "Sign in again to keep your agent's model calls paid for." | agent |

Left on their own screens, with at most a badge there: invitations, contact
requests, cosign requests, credits, wallet, the trust shield, a standing the
node's owner declared. None blocks the agent and none has a clock the person
did not set.

### 2.2 Clearing a condition

Every condition says who can clear it (`clear_by`: the owner, a majority of the
accord, or nobody). A session that may clear it gets the control; a session that
may not is told who can, never shown nothing (L5).

* **Resume is one step, with no confirm** (Eric's ruling of 2026-12-02 for
  pause and resume; the same holds for the owner's own stop). The Action says
  what it sends.
* **Resuming an owner's stop** is two calls behind one press: the node composes
  an owner-signed resume, and the app posts that object to the agent unchanged.
  The app signs nothing and edits nothing.
* **A node claimed from another device cannot compose it.** The condition then
  carries `clear_unavailable`, and the strip says: "Resume it from the device
  that holds your key." Eric accepted this for the roll (2026-12-04); the path
  that would close it (the owner signs on their own device through owner
  requests, CSD-131) is not built.
* **An accord halt has no control here.** Lifting one takes a strict majority
  of the standing roster, with N and m read from the node (CSD-067).

### 2.3 Order when several hold

A proposal; no rule sets it (§6.2, item 4). First what qualifies everything
else, then what holds the most, then by deadline:

1. the node cannot be reached; the session is no longer valid
2. accord halt (confirmed, then one holder's)
3. agent stopped by its owner
4. an accord kind or a kind this app does not know; a state the node cannot tell
5. agent setup not finished; agent paused
6. accord drill
7. waiting on you, soonest deadline first
8. advisory

A halt can arrive over a pause; both are listed, and the pause still stands when
the halt ends (CSD-010).

### 2.4 Outside the app

An operating-system notification is raised once per condition, never per read,
for: an accord halt (once per invocation), a change to your devices, and a
decision the agent is waiting on (built today for approvals, CSD-041). It
carries the condition in words and nothing else: no name, no room, no key id,
no reason text. A ring does not wake a backgrounded phone (CIRISServer#24).
Three things are never told to the person they concern, here or anywhere: a
mute, an ignored contact request, a privately filed report (CC 4.5.5, 5.4.6,
4.5.13). What may appear on a lock screen has no rule yet (§6.2, item 4).

```yaml csd:shows
registry_sha256: 5f8ff71fd1415c88179b73a8b7d9a047613b22cb81f609909ca9ab9ccc2a8d69
fields:
  - ceg: x_private:condition
    use: display-only
    type: unconfirmed
    example: "agent_stopped_by_owner · holds · since 2026-12-04T19:02:11Z"
    renders: "one row per condition the node lists: what holds in plain words, since when, and who can clear it; the strip draws the first by §2.3"
    tag: "proposed:row_condition_*"
  - ceg: x_private:condition_clear
    use: emit
    type: unconfirmed
    example: "emergency_resume"
    renders: "Resume, one step, present only when the node says this session may clear the condition; the notice clears from the node's next answer, never from the press"
    tag: "proposed:btn_condition_clear_*"
  - ceg: x_private:condition_clear_by
    use: display-only
    type: unconfirmed
    example: "owner"
    renders: "who can clear it, drawn when this session cannot: 'Only the owner can resume it.' or 'Resume it from the device that holds your key.'"
    tag: "proposed:txt_condition_clear_by_*"
  - ceg: x_private:condition_ended
    use: display-only
    type: unconfirmed
    example: "accord_halt · 2026-12-05T08:00:00Z"
    renders: "one passing line that a condition ended, by kind and time; not kept in the list"
    tag: "proposed:txt_condition_ended"
```

```yaml csd:states
populated: {tag: "proposed:state_conditions", renders: "the strip names the first condition and '{n} more'; the list has one row per condition"}
empty:     {tag: "proposed:state_conditions__empty", renders: "nothing visible: the node answered and nothing holds; a zero-height marker carries the tag"}
loading:   {tag: "proposed:state_conditions__loading", renders: "nothing visible before the first answer of a session; never 'nothing holds'"}
error:     {tag: "proposed:state_conditions__error", renders: "'Can't reach your node. Last read {time}.' with what held at that read marked as of then, and Try again; a node without the read draws nothing and the screens' own states speak"}
```

## 3. Contracts (who)

Eric, 2026-12-04: the server owns the routes the client reads for this, not the
agent. The shape below was agreed with the CIRISServer session the same day and
is **not built**; the read and the event may land after 0.6.0.

| value | endpoint | owner | state |
|---|---|---|---|
| what holds now | `GET /v1/self/conditions` → `{revision, conditions: [{kind, state: holds \| unknown, since, by, reason, clear: null \| {how}, clear_by, clear_unavailable, …}]}` | CIRISServer | **0.6: pending (CIRISServer).** Any valid session reads kind, state, since, clear, clear_by; `by` and `reason` go to the owner's session only. `since` is null when the state is unknown. `revision` only grows |
| the kinds | `agent_stopped_by_owner`, `agent_paused`, `agent_setup_incomplete`, `accord_halt` (`standing: lone \| confirmed`, `lapses_at`, `invocation_id`), `accord_notify`, `accord_drill`, `accord_unknown` | CIRISServer | **0.6: pending.** The list is open: a kind this app does not know is drawn by kind, state and since, never dropped. A lapsed or lifted halt is not listed |
| a change | event `conditions` carrying the full list, and `condition_ended` with kind and time, on `GET /v1/calls/events` | CIRISServer | **0.6: pending.** A reader that fell behind is told to fetch the read. An answer with an older `revision` is not drawn |
| whether the node serves it | a capability, expected `node:conditions` | CIRISServer | **0.6: pending**; the exact string comes with the build. The app holds the events stream for this capability or for `chat:call:ring`, and gates on the capability, never on a version |
| the same kind on a refusal | `reason_id` of a node act a condition blocks | CIRISServer; the agent for its own routes | **0.6: pending.** A send that fails while the agent is stopped lands on the notice, not on a generic error |
| resume an owner's stop (`clear.how: emergency_resume`) | `POST /v1/self/emergency-shutdown/resume/compose` (owner session, loopback), then the answer unchanged to the agent's `POST /v1/emergency/resume` | CIRISServer composes; CIRISAgent 3.0 admits | **0.6: pending.** Refused 403 `community.author_signer_unavailable` on a node claimed from another device. The compose takes no body: the node writes the reason itself, so the one-step resume has no field |
| resume a pause (`clear.how: runtime_resume`) | the agent's runtime resume (CSD-010, CSD-024) | CIRISAgent | **0.6: pending (CIRISAgent).** Today a pause is held in memory: a restart un-pauses and nobody is recorded as having paused |
| a change to your devices; a decision the agent waits on | kinds on the same read | CIRISServer | **not asked for by name yet.** Until they exist these two stay on their own screens (CSD-095, CSD-041) |
| a newer build exists | none | nobody | **no source.** Nothing on 0.6 tells a node that a newer signed build of the node or the app exists. The app's own compare of the node's version with its build is the only signal |
| rings | `GET /v1/calls/events`, `GET /v1/calls/ringing` | CIRISServer | live at 0.5.255 (CSD-134); deliberately not on the conditions list, so one fact has one source |

## 4. Flow (how)

One node N with an agent, the owner's app A, and a second signed-in app B that
is not the owner's.

1. Nothing holds. On A and B the strip draws nothing on every screen.
2. The owner stops the agent. Within one read, A's strip on a chat screen says "You stopped your agent {since}…" with Resume; B's says only the owner can resume it, with no control and no reason text.
3. Restart N and the agent. The first answer after the restart still lists the stop; at no point does either app draw nothing.
4. An accord halt arrives. The strip on both apps leads with the halt and says "and 1 more"; the list has both rows.
5. On A, Resume the stop is refused while the halt stands, by the node's reason id, drawn on the row.
6. The halt is lifted. One passing line says so; the stop row remains.
7. On A, press Resume. The node composes, the app posts the object unchanged, and the row leaves when the node's next answer no longer lists it.
8. Take N off the network. The strip says "Can't reach your node. Last read {time}." and never "nothing holds".

## 5. QA plan

`commonTest`: the strip is a function of the read's outcome and the list
alone; `empty` only when the node answered an empty list; an answer with an
older revision is dropped; an unknown kind is drawn, and an unknown accord kind
is never drawn as a notice; `reason` and `by` absent draws no blank label; the
control is present exactly when `clear` is; `clear_unavailable` draws the
other-device line; the resume posts the composed object byte for byte. A
`desktopTest` wire test over two sockets (node, agent) for the two-call resume.
The flow above on a real 0.6 node once the read exists; evidence from the
earlier mesh does not count.

## 6. Delta: card vs code vs CC

### 6.1 What the code does today

Built separately, each with its own source and wording, and none of it through
one read:

* **Ring banner** over every screen (`IncomingCallBanner.kt`, CSD-134). Stays as it is.
* **Version banner** (`VersionMismatchBanner` in `CIRISApp.kt`): drawn on the login screen, with a hard-coded floor and English text, owned by no card until this one.
* **Backend banner** (`BackendBanner.kt`, `BackendNotice.kt`): the node or the embedded backend starting, restarting or not answering, with an action on each.
* **Operating-system notifications** for approvals (`ApprovalNotifier.kt`) and scheduled tasks (`ScheduledTaskNotifications`).
* **Badges** for a change to your devices, on two navigation rows (CSD-095).
* **Accord halt**: read and drawn only on the Safety tab and the constitutional card, in three wordings and tones across CSD-067, CSD-003 and CSD-010. This card's wording replaces them when it is built.
* **Pause**: Interact and Runtime only. **Stopped by owner**: nowhere.

### 6.2 Open at CIRISConstitution

Only the accord halt has a rule that obliges an interface to show it (CC
4.2.1.2: the five accord kinds are drawn apart). CIRISConstitution has taken
these for after the roll, in this order:

1. **A shell-level construct.** The primitive registry's shell prefixes are `circle`, `tab`, `nav` and `screen`, and every tag belongs to one card's surface. A notice on every screen needs a new prefix or a ruling that a card's surface may be composed into the shell.
2. **A role for a standing state.** A queue item of kind `notice` exists (CC 4.5.13), and its `context.role` is closed to five values, none of which fits a halt, a pause, a stop, a call or an update.
3. **Transition families for an owner's stop and its clearing.** Without one, the confirm cell for Resume cannot be looked up (L6). The card follows Eric's ruling: one step.
4. **Order, putting away and return of a safety state, and what never appears in an operating-system notification or on a lock screen.** §2.3 and §2.4 are this card's proposal until then.
5. **The rule already ruled**, landing at the next pre-release tag: "A client that shows the agent shows its owner the stop and the way to clear it."

### 6.3 Open with Eric

* The order of §2.3 and the four classes of §2.1.
* Whether an advisory notice that was put away returns on the next start or only when the fact changes.
