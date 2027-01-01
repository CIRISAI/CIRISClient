# CSD/5 — the screen as a function of its inputs

**Status**: the registry is owned by CIRISConstitution; the draft this repo checks against is `_meta.draft` in the pinned copy, `packaging/csd5/ui_primitives.json` (do not read the number from this prose: it said 4 while the pin was 5). CC publishes the registry as
`manifests/ui_primitives.json`, beside `namespace_registry.json` and
`topology_vocabulary.json` (since CC `5ccba18a`, 2026-11-11; draft 3 at `181c48a0`; draft 4 at `92ebbf45`).
This repo vendors it byte for byte at the commit `packaging/csd5/PIN.tsv` names, the
same CC commit as the model in `packaging/model/`. The gate fails on any local
edit, so a change goes to CC first and is re-vendored. This text is the client's
reading of the standard, and CC's registry wins where they differ. L6 is keyed on the
`confirm` cell of CC's `manifests/transitions.json`, pinned in `packaging/model/`.
**To write, update or review a card**: [`CSD5_GUIDE.md`](CSD5_GUIDE.md).
**Builds on**: CSD/3 (`CSD.md`: stage, surface, shows, states) and CSD/4
(`FSD/CSD4_EVALUATION.md`, `packaging/csd4/`: what the node holds at one instant).
**Adopted by**: see the CSD/5 column of the roster, [`CSD/README.md`](CSD/README.md), which is generated and lists every gated card with its states and cases; `formal/csd5/README.md` is the list the gate holds. A list kept by hand here named 9 cards when 32 were gated. A card may carry a draft under a `yaml csd5-draft` fence, which the gate does not check; the card says why (`CSD5_GUIDE.md`, the draft fence). The first adoption, CSD-070 Commons, is §8.
**Checked by**: `packaging/check_csd5.py`. **Model**: `formal/csd5/`.

## 0. What this is and what it is not

CSD/3 says what a card shows. CSD/4 says what the node holds when a test looks.
Neither says which control is drawn, in which state, and with what enabled, for a
given answer from the node and a given thing the person has typed. That part was
in the Kotlin and in nobody's head, and it is where the Commons screen went wrong
(§8).

CSD/5 writes that part down. A card declares its inputs, what it draws from them,
and what the person can do. A tool then walks every state those declarations
allow and checks thirteen laws in each one. One more law, L15, is an order of
reading on the drawn screen: the tool holds what a card can state of it, and a
runner holds the rest (§4).

It is **not** a proof about the Kotlin. The model reads the card. The only tie to
the code is the tags, which the five-platform flows also drive. A screen whose
code disagrees with its card in some way the tags do not show passes this check
(§6).

Nothing here is native review, a usability claim, or a claim that a flow ran on a
node. A card says separately which of its claims were observed and which were
read from source.

## 1. Three kinds of input and nothing else

What a screen draws is decided by exactly these (law L8):

| input | what it is | values |
|---|---|---|
| **context** | where the screen sits; fixed for a run | `circle` (self, family, community, affiliations, federation), `window` (compact, wide), `mode` (node, agent), `camera` (ready, none), `platform` (android, ios, desktop, web) |
| **local** | what the person has typed, picked or opened on this screen | `bool`, `text` (the model keeps only blank or filled), `enum` (listed values) |
| **read outcome** | what the node said | `idle` not asked · `pending` asked · `failed` no answer or unreadable · `ok` the node answered |

**Context is settled before the screen opens, and is never a node's answer**
(registry draft 7, CIRISConstitution#282, ruled 2026-12-19; CC `csd/CSD.md` §4). A
fact of the device that the shell knows without asking, such as whether a camera
can be used (`camera`), is context. A change of a context value ends the run, and
the screen opens again under the new value with its locals at their start.
Anything a node says is a read, and a capability the shell must ask a node about
stays a read. Another capability is another key, by a registry change.
`platform` (registry draft 8, CIRISConstitution#291) is the platform the app was
built for, for a line or a step that only one of them has.

A refusal is an answer. A non-2xx status with a body is an answer. `failed` means
nothing readable arrived. This is the distinction CSD/3's `error` and `empty`
states already made in prose; here a tool holds it.

An `ok` read **carries** declared values (a bool or an enum each), and a card may
restrict which combinations the node can send with `where:` guards, each citing
the server source it was read from.

Two more things are derived from those three:

* a **preview** is an answer to "what would this write do", taken over (`covers:`)
  named local values;
* a **write** names the local values it `sends:`, the preview that covers it
  (`previewed_by:`) if it has one, the row it puts on the node (`row:`, a family,
  a verb and the scope it is placed at, and `addressed: true` when it is addressed
  to one recipient), the scope of the surface it is entered on (`entered_at:`), its
  stage where the family has stages (`stage:`), the refusals it draws apart
  (`refusals:`, draft 8), and whether that row is confirmed (`confirm:`, L6);
* a **write in flight** (`in_flight: true`, draft 4) runs past its press: an
  upload, a join. It is `pending` from the press and then `done` (the node
  answered; a refusal is an answer) or `failed` (no answer). A write that declares
  nothing is instantaneous.

## 2. The registry

`packaging/csd5/ui_primitives.json` (CC's, pinned) holds everything a card may refer to:

* **24 primitives.** B01–B22 are the basis of the CEWPOS UX alignment review.
  B23 `Document` and B24 `Media` are proposed here, raised by the NodeCore
  article, news and gallery cards (CSD-135..144) and by Calls (CSD-134).
* **Tag prefixes**, each owned by exactly one primitive:
  `card txt row scope chip btn mi receipt state stat sheet opt pick input step
  ceremony chain code qr scan msg note conscience lens canvas doc media`.
  Four more belong to the shell: `circle tab nav screen`.
* **Slots** per primitive: the fixed parts it has (a ConfirmSheet has `fact_1`,
  `fact_2`, `fact_3`, `note`, `confirm`, `cancel`).
* **17 states** a StateBlock may be in, each tied to the read outcome it is
  allowed under: `idle` · `loading`, `loading_known` · `error` · and, under an
  answer, `populated`, `empty`, `refused`, `gone`, `withheld`, `lapsed`, `ended`,
  `locked`, `hidden_by_rules`, `unreviewed`, `waiting`, `unknown`,
  `not_on_this_node`. Draft 3 added four:
  * `withheld`: held and drawn under a cover that says on what ground and who
    acted, when any window closes, and, where the act allows it, how the viewer
    lifts it for themselves alone. It is one state for a moderator's flag and for
    a takedown; `hidden_by_rules` stays the reader's own rules.
  * `lapsed`: a grant, seat, session or claim passed its end and nobody took it
    back.
  * `ended`: the question is no longer open. The rules' verdict word is `closed`.
  * `locked`: a group is locked while it seats someone it needs.

  `closed` and `locked` are also wire values that a `populated` view may carry,
  and the state names are kept apart from them.
* **`write_outcomes`** (draft 4): `pending`, `failed`, `done`, for a write in flight.
* **13 laws** (§4), and the five **write verbs** a row may be written with
  (`attest`, `authorize`, `recant`, `supersede`, `withdraw`), which are CC's.

A new primitive, prefix, slot, state or law, or a changed meaning, bumps the
registry's `draft` number in CC. A new note does not. To take a new draft, re-vendor
the file and its sha256 into `PIN.tsv`, then fix every card the gate names in the
same commit.

## 3. The tag grammar

```
tag        = prefix "_" surface "_" instance [ "__" slot ] [ "." key ]
shell_tag  = shell_prefix "_" name
```

| part | rule |
|---|---|
| `prefix` | one lower-case word, owned by exactly one primitive |
| `surface` | the card's `surface:` id with `-` written `_`; for a card with no surface, the `flow:` id its `csd:view` declares. No surface id is another one followed by `_`, so the split is unique |
| `instance` | declared in the card's `csd:view` or `csd:acts` |
| `slot` | from the primitive's closed slot list |
| `key` | which one of several: a row id, an option, a step. Everything after the first `.` |

**A tag is written by nobody.** It is derived from (primitive, surface,
instance, slot, key). In Kotlin only `ui/primitives` builds one.

Three consequences, all checked:

* An instance drawn once per element of a collection declares `per:` and takes
  that element's id as its key. Two rows never share a tag.
* A StateBlock's root tag is always present and its **value** is the state's
  name. A flow asserts `state_commons_standing` has value `refused`; it does not
  go looking for which of eight tags happens to exist.
* A ConfirmSheet's confirm and cancel are slots of the sheet
  (`sheet_commons_raise__confirm`), not free buttons.

Where the Kotlin still carries an older tag, the card records it under `was:`.
`python3 packaging/check_csd5.py --tags CSD-070` prints old → derived. The
Kotlin is renamed card by card, with the flows and the other repos that drive
those tags; a card's `was:` entries are the list of what that rename touches.
One instance's `was:` may name several old tags for one derived tag only when the
instance also carries `was_why:`, a sentence saying why they became one (a `Choice`
or a `per:` instance is a family and needs none): a long `was:` list is otherwise a
way to clear tags the instance does not model. `--tags` prints each such merge.

Two more things a `was:` may not claim, because three writers invented `btn_...__reason` and the gate found nothing wrong with it: a `btn_` tag as the root tag of an instance that is only shown (a FieldRow, an ItemRow, a Chip, a Metric, a StateBlock, a CardShell, a ScopePill, a Document, a Transcript, a ReceiptSheet, Media, a LineageChain, a GraphView or a PolicyLens; `btn_` is the prefix of an Action, and a button inside a sheet or a code is a slot of it); and a `__` anywhere but between a root and one of the instance's own slots (the text after `__` must be the slot's name, and a root has none). An id with `__` in it was already refused as not a lower-case id.

## 4. The laws

Thirteen are held in every reachable state (L1 to L13). L14 is this gate's own
ratchet (§5, "Dead ends") and is not in the registry. L15 is held on the drawn
screen by a runner; the gate holds that its declaration can be run.

| | law | what it refuses |
|---|---|---|
| L1 | **One owner.** Every prefix has one owning primitive; every derived tag names one instance | two primitives claiming `btn`; two rows sharing a tag |
| L2 | **Exactly one state.** A StateBlock is in exactly one declared state in every reachable state of the card | `empty` and `populated` both true; no state at all |
| L3 | **An honest zero.** `error` only when the read failed, `loading` only while pending, never `empty` or `populated` unless the node answered. Anything drawn from a read is present only when it was answered. Anything drawn from the progress of a write in flight is present only while that write is `pending`. A number in it is what the node answered, or this device's own count of what it has sent, drawn as sent | a failed read drawn as "nothing here"; last answer left on screen under an error |
| L4 | **An honest number.** A Metric shows a value only when its read was answered and the value was sent | a default `0` drawn as the node's number |
| L5 | **A reasoned refusal.** A disabled Action names the reason it shows; an act that is not the reader's to know is absent | a grey button with no explanation |
| L6 | **Confirmed when it widens or has no way back, and only then.** A write is `confirm: true` when CC's `manifests/transitions.json` says so for its family and verb, at its stage where the cell answers one. Where the cell's `when` is `if_widens`, the row widens exactly when the scope it is placed at is neither `self` nor the scope of the surface it is entered on. Such a write is sent only from the confirm of a ConfirmSheet. Every other write takes one step: an Action sends it and no sheet stands in front of it. A write in flight is decided once, at the press that starts it | a button that widens directly; a confirm in front of withdrawing a consent or leaving a room |
| L7 | **The preview is the execution.** A write that has a preview is sent only while that preview is held and sends only values the preview covered | a dry run shown, then different bytes sent |
| L8 | **A function of its inputs.** A guard names only what the card declares | a screen that depends on something unwritten |
| L9 | **Nothing declared is unreachable.** Every instance is present somewhere; every declared state is reached | dead controls and dead states |
| L10 | **Media is never drawn bare.** A Media instance has alt text and an AI-disclosure value or it is not drawn | an unlabelled image |
| L11 | **An answer is about its question.** A read's answer, and a preview, are held only while every input they were taken over still has the value it had when asked | a standing drawn beside a cohort key it was not read for |
| L12 | **Shown is sent.** A write is sent only from something the person answered, a ConfirmSheet's confirm or an Action, and at that moment every value it sends is drawn: by a present Field or Choice bound to it, or by the sheet or Action, which lists it under `shows:`. A write in flight is sent at the press that starts it | a write that carries a value the person could not see when they pressed; a write sent when another is answered |
| L13 | **Stop is an exit.** A write in flight may carry one Action, its Stop, present only while the write is `pending`. Stop takes one step. The card states what a Stop leaves: nothing, rows that remain, or the withdraw that follows | a Stop left on screen after the write ended; a confirm in front of Stop; a Stop that does not say what it leaves |
| L15 | **Declared order is drawn order.** An instance may say `before: <instance>`. Where both are on screen, the first comes before the second in reading order, in every text direction. The gate fails a `before:` that names no instance of the card or names its own, an order that runs in a circle, and a pair that no reachable state draws together. The order on the screen is a runner's to hold: the model has no layout | the newest message drawn under an older one; an order no run can ever observe |

Where the laws come from. CIRISConstitution `formal/event_lifecycle` proves that
the queue, the preview and the door are one function over the rows a node holds,
over a view whose only moving part is the object's state (CC 4.5.13,
`manifests/view.cddl`, `manifests/choice_item.cddl`). It says nothing about
values, about an answer going stale, or about what was drawn. The laws sort by
how much of each that work carries. This is the CC session's reading at rc19
`7f79649`, agreed with this repo; it is not a ruling, and no Part states the
laws.

* **L6 is carried and proved.** It is `confirm_is_lookup`, with its halves
  `widening_is_confirmed` and `no_way_back_is_confirmed`, and `exit_is_one_step`.
  Which writes are confirmed is not decided here. CC's
  `manifests/transitions.json` gives every transition a `confirm` cell, true
  when the row widens or the table offers no way back, and a card copies that
  cell for the row its write puts down. The law runs both ways on purpose: a
  confirm in front of an exit is friction on the way out, and the gate refuses
  it as it refuses a missing one. Where a transition's `undo` cell is `gap`, the
  `confirm` value is provisional.

  **Confirm is decided for the row as signed, from where it is entered.**
  The table's `widens` and `confirm` cells each carry a boolean and a
  `when`, and one rule reads every cell (the table's `_meta.widens_when`): the
  boolean never under-states, and `when` narrows it. `widens.when` is `always`
  (families that live at the federation whatever the signer picks), `by_scope`,
  or on a supersede `by_scope_change` (a replacing row widens when its scope is
  wider than the row it replaces). `confirm.when` is `always` (the row widens at
  every scope, or has no way back) or `if_widens` (it has a way back, and is
  confirmed only when `widens.when` holds for the row as signed).

  **`by_scope` is read from where a row is entered** (CC 4.5.13, from the pin at
  `92ebbf45`). A row placed at `self`, or at the scope of the surface it is
  entered on, does not widen. A row placed at any other scope does: sharing from
  one's own space into a room, forwarding to another room, posting wider than the
  room. So a message typed in a room's composer, a file added on a room's own
  Files tab and a call joined from the room's screen are one step. Before this
  pin the rule was "a row at `self` does not widen, a wider one does", which
  confirmed every one of them.

  A write therefore says two scopes: `row.scope`, where the row is placed, and
  `entered_at:`, the scope of the surface it is entered on. Each is one circle,
  the context `circle` (the circle the card is opened in), or an enum local
  whose values are circles. A write that names no `entered_at` is read by its
  scope alone, as before the pin, and a row that names no scope by the cell's
  boolean. Both over-confirm and neither under-states, so a card written before
  draft 4 still passes and stays over-confirmed until it says where it is
  entered. On a card that reads `circle`, a write that names one circle as its
  surface may be sent only while the card is opened in that circle; the gate
  walks the states and holds it.

  **Draft 6 (CIRISConstitution#278, ruled 2026-12-13; rc24 `a6405c2c`).** An
  `entered_at:` is one circle, the context `circle`, or `item`, and never a
  local: a pick chooses `row.scope` and never where a write is entered
  (`pick_as_entry`). A list of items of several circles is opened in no one
  circle; it reads no `circle`, and a write entered on it says `entered_at:
  self`. `entered_at: item` is the scope of the item of the ItemRow the write is
  drawn on, and `row.scope` may be `item` only on such a write. The gate holds
  its conditions: `sends:` and `adds:` empty (`carried_as_row_entry`); every act
  that issues it declares one `per:`, and an ItemRow and a ScopePill with that
  `per:` exist and are present in every state where such an act is
  (`row_entry_undrawn`). `item` equals `item` alone, so a row placed in a circle
  from a row widens. A scope is a circle and its group: a row placed by a
  picked local at the circle it is entered on may be another group of it, so
  the gate reads that placement as widening too and a boolean `confirm:` fails
  there (`group_ignored`; the card declares two writes). Where the pill draws
  the right scope, that nothing from off the row rides along, and whether a
  write is a share or a forward (`opened_as_entry`) stay the card's claim (CC
  `csd/CSD.md` §11, item 8).

  **Draft 7 (CIRISConstitution#251 and #282, ruled 2026-12-19; rc24-pre3
  `6fb9daef`, the pin).** One more context key, `camera` (§1 above), and one more
  shell prefix, `notice`: `notice_<kind>` is a standing state that the shell draws
  on every screen, outside every card, of kind `halt`, `stop` (an owner's stop),
  `call` (a ringing call) or `update`. A notice is present only while the answer
  it is drawn from says the state holds (L3), and its absence says nothing: a
  failed read draws no notice and no "all clear". A control in a notice is an
  Action, bound by L5, L6 and L12. A standing state is an answer and never
  context, so a card whose controls depend on one declares that read itself. The
  draft does not state the order when several notices hold, whether a person may
  put one away, or what an operating-system notification may carry. The gate reads
  both additions from the registry (a context key's values, a shell prefix's
  owner) and needed no change for them; a notice is drawn outside every card, so
  no card's walk holds the notice rule.

  **Draft 8 (CIRISConstitution#283, #284, #290 to #293 and #295; rc25
  `18e06e3a`, the pin).** Seven additions, each held by the gate where a card can
  state it.
  * **`platform`** is a context key (§1).
  * **A row is placed at one of seven scopes**, the values of `cohort_scope`:
    `self`, `family`, `community`, `affiliations`, `species`, `biosphere`,
    `federation`. The Commons' three scopes are three, so a row placed at
    `species` or `biosphere` from a surface at `federation` widens
    (`commons_one_scope`). `row.scope` is one of the seven, the context `circle`,
    an enum local whose values are all among the seven, or `item`. `entered_at`
    stays one circle (the registry's five), the context `circle`, or `item`. A
    ScopePill names the scope by its own name, one of the seven
    (`pill_folds_commons`); a card does not say which scope a pill draws, so on
    a card this stays a claim that only the drawn screen can show.
  * **A row addressed to one recipient** states `scope: self` and
    `addressed: true` (here: `row: {family, verb, scope: self, addressed: true}`).
    It is read at that recipient and not at the signer, so it widens unless it is
    entered on a surface of that recipient alone, and no `entered_at` names such a
    surface in this draft. Where its cell's `when` is `if_widens`, the write is
    therefore `confirm: true` (`addressed_as_self`). An addressed row at any other
    scope fails.
  * **`reask:`** starts a read again over the same inputs, and the read keeps its
    outcome until a new answer lands (§5.4). While an answer is held, its
    StateBlock stays in that answer's state and never draws `loading` or `error`
    (`reread_as_loading`); a failed read asked again stays `error`. A re-read that
    gets no answer leaves the held answer **stale** until a re-read is answered
    or the answer is let go (`freshness_kept`). A StateBlock has a slot
    `freshness`, tag `state_<surface>_<id>__freshness`, with no guard: it is
    drawn exactly while the held answer is stale (`stale_unmarked`), and says
    when that answer was read and that the last re-read got no answer (the
    words are the screen's; the model holds the slot). The gate
    derives the tag only for a read some effect asks again, and fails a line or
    a Metric drawn from a stale answer where no StateBlock of that read is
    present to draw it. A `reask:` that can never meet an answer or a failure is
    an `ask:` and fails L9.
  * **`refusals: [id, ...]`** on a write or a preview lists the reason ids the
    card draws apart. Each `on_refused` of it is then a mapping with exactly one
    entry per listed id and one `other`; a plain list, a missing or an extra id,
    no `other`, or a mapping where none is listed fails. Every entry is explored
    as its own branch, so an entry whose line is never drawn fails L9
    (`refusal_remedy_crossed`), and `on_fail` may not have the same effects as
    any entry (`failed_as_refused`). The cases are `<write>=refused:<id>` and
    `<write>=refused:other`, in place of `refused`. That a listed id is one the
    node sends is the author's claim, as `keyed_on:` is.
  * **`before:`** on an instance, and L15 (the table above).
  * **A `csd:shows` row may carry `member:`** beside `ceg:`. The value is then
    that member of a row of the family; `ceg` is a registered family, never the
    `x_private:` prefix, and the name is one CC types for the row: a member of
    the envelope every row carries, or one of the family's own. `check_csd_v3.py`
    resolves it against `packaging/model/row_members.json`, which
    `check_csd_model.py --vendor` writes from CC's `signed_object_v2.cddl` and the
    `body` cell of `family_model.json` at the pinned commit. Nothing is checked
    after `x_private:`.

  **A cell may answer by stage.** `membership:{stage}` attest is confirmed, and
  not at stages `decline` and `resignation`. A write names its `stage:`, and the
  gate reads the `widens` and `confirm` cells there. A stage the table does not
  name fails.

  **Not yet held by the gate**: a card's `confirm:` is still one boolean. A
  confirm that depends on a served value, and `by_scope_change` as a decidable
  arm, come after the cut (CIRISConstitution, 2026-12-02). Until then the boolean
  stands and never under-states: a supersede is read by the cell's boolean, so a
  replacement is confirmed in the model even where it keeps its scope. That is
  known over-confirmation, accepted for this cut (CSD-091's Replace, and
  CSD-007's file withdraw on a node that keeps the signer's copy). A write that
  can be placed both where it widens and where it does not still fails the gate.

  **Agreed with CIRISConstitution (2026-12-02).** A write that names no surface
  is read by the boolean, as the registry says; CC is correcting its screen
  model, which read it as not widening. The names here stay: `entered_at` for
  the surface's scope, and the row's scope inside `row:`. The registry will
  point at the table's `widens_when` and list the breaks of `formal/screen`.

  One caution from CC, which this standard carries: "has a way back" in the
  table means the table offers a withdraw or recant of the ROW. It does not
  mean the effect can be undone in the world: a copy a peer already took is not
  recalled. `if_widens` is honest only for the question the table answers, and
  a screen draws no "this can be undone" from it.
* **L7 is half carried.** `preview_is_execution` proves that the view an item
  previews is the view the door produces when the row arrives. It does not prove
  that a write is sent only while its preview is held, or that it sends only
  what the preview covered: the kernel has no held preview and no values. That
  half is this standard's own, and it is the half CSD-070 broke (§8).
* **L5 is carried, in part proved.** `queue_sound`, `queue_complete` and
  `door_is_queue` give "offered if and only if admitted";
  `stranger_sees_nothing` gives absence for a reader with no standing;
  `refused_previews_nothing` says a transition not offered produces nothing at
  the door. That an Action is disabled with a reason and not absent is data,
  `option.available` and `option.unavailable` in `choice_item.cddl`, and no
  theorem.
* **L3 and L4 are carried from data, in part.** `fact.provenance` in
  `choice_item.cddl` and `kind` in `view.cddl` say a fact is `wire`, `by_rule`
  or `not_sent`, and a `not_sent` fact is not a value. The read-outcome half of
  L3 (`error`, `loading`, `empty` only when the node answered) has no CC source:
  a read's transport outcome is the client's.
* **L10 is carried from text**: CC 3.4.14, the AI-generation disclosure, which
  is mandatory and has its own fail rule, and CC 3.3.13, the Source struct. The
  alt text has no CC source found.
* **L12 is carried from data and no theorem.** `answer.shown_digest` in
  `choice_item.cddl` is the hash of the item as the node served it: it binds an
  answer to that item, not to what was drawn. "Every value it sends is drawn" is
  this standard's claim on top of the digest, and no CC text says who checks
  the digest.
* **L1, L2, L8, L9 and L11 are method.** No promise requires them. They are
  what lets a screen be checked at all, as "state is a fold over the held rows
  and nothing else" lets a node be. L11 is what makes L7 and L12 mean anything
  on a screen, and `shown_digest` is its natural anchor, since an answer to a
  stale item carries another digest.

The two models are **not composed**. CC plans a refinement from a card to its
kernel (an Action that is present and enabled is a transition in the queue; a
card's `issue` is the door's step; a ConfirmSheet is the item's confirm) and
has not started it. Until it exists nothing checks one model against the other.
[`CSD5_GUIDE.md`](CSD5_GUIDE.md) has the same table for a card's author.

The gate checks that a write's `row:` names a family in the namespace registry
pinned at `client/ceg/namespace_registry.json` and one of the five verbs. It
then holds the card's `confirm:` to CC's cell in the pinned
`packaging/model/transitions.json`, read at the write's `stage:` where the cell
has `stages`:
* a `confirm` cell that is false gives false. `confirm.when` `always`, or none,
  gives true.
* `if_widens` gives `widens`: its value when `widens.when` is `always` or none;
  under `by_scope`, true exactly when the row's scope is neither `self` nor the
  write's `entered_at`.
* a `supersede` whose widening is `by_scope_change` gives the cell's boolean,
  until a card can say the scope of the row it replaces (after the cut).
* A write that can be placed both where it widens and where it does not cannot
  be decided from a boolean `confirm:`. The gate fails such a write and says so.

**A write in flight** (draft 4) is checked in five places:
* L3: an instance drawn `of:` the write is its progress, and is present only
  while the write is `pending`. A number drawn while a write is pending is
  either what the node answered, or a count of what this device itself has sent,
  drawn as that: "sent", never received, stored or delivered. Nothing about what
  the node holds is drawn until the node answers (CIRISConstitution,
  2026-12-02; the registry text pinned today still has the older sentence, and
  carries the new one at the next re-pin). A write's answer carries no number in
  this model, so a Metric bound to a write declares `count: sent` and is shown
  only while the write is pending. `on_fail` must not be the same effects as
  `on_refused`: no answer is never drawn as a refusal.
* L6, decided once: no second confirmation while it runs. The same write may be
  started again while one is pending; each start is its own press with its own
  outcome (CIRISConstitution, 2026-12-02). The gate does not refuse a second
  start (§6 item 11 says what it cannot see of one).
* L6: it starts from a ConfirmSheet exactly when it is `confirm: true`, as any
  write does. Nothing decides it again while it runs.
* L12: every value it sends is drawn at the press, as for any write, and no
  write is issued from its branches: a write is sent at a press, not at an
  answer.
* L13: its `stop: {by, leaves}` names the one Action that ends it. That Action
  is present only while the write is `pending`, ends it in its own effect
  (`drop:` of the write, no sheet), and `leaves:` is `nothing`, `remain`, or
  `{withdraw: <write>}`. Nothing else may let go of the write while it is
  pending.
* The model keeps one outcome for the write, so every place that starts it gives
  it the same branches.

CC's screen model (`formal/screen`) names seven breaks a card must not make. This
gate refuses them as: `progress_after_end` and `failed_as_refused` (L3),
`progress_unanswered` (L4, a Metric bound to a write that is not `count: sent`), `stop_after_end`,
`stop_unnamed` and `stop_confirmed` (L13), `resend_at_answer` (L12).

Draft 8 names seven more. Two are L6 on a card: `commons_one_scope` and
`addressed_as_self`. Four are readings of a read asked again or of a refusal,
and no card can write them, so the gate proves its own reading instead:
`reread_as_loading`, `stale_unmarked` and `freshness_kept` against an independent
statement of CC's rule over every sequence of up to six events on a read (ask,
ask again, an answer of each kind, no answer, let go), and
`refusal_remedy_crossed` on a card whose entries each draw their own line. The
seventh, `pill_folds_commons`, is what a pill names; the gate holds the seven
names and a runner holds the pill. `--self-test` switches each of the seven on
and fails unless the same clean card then fails.

L5 has a recorded debt. A card writes `reason: null` for a disabled Action that
draws no reason today. Each is counted in `packaging/csd5/baseline.json` and the
count may only fall.

## 5. The three blocks

A card adopts CSD/5 by adding three typed blocks. The worked example is CSD-070
§2.3; this section is the reference.

### 5.1 `csd:inputs`

```yaml
context: [window]                       # which context keys this screen reads
local:
  cohort_key:  {type: text}
  lifting:     {type: bool, lives_while: "has_objections or dry_run = taken"}
reads:
  standing:
    of: [cohort, cohort_key, action]    # the inputs the question is asked over (L11)
    carries:
      refused: {type: bool}
      arm:     {type: enum, values: [quiet, objected, stood, reversed]}
    where:                              # combinations the node can actually send
      - "not standing.refused or standing.arm = unreadable"
previews:
  dry_run:
    covers: [cohort, cohort_key, action, dismiss_grounds]
    lives_while: "standing != ok or has_objections"
writes:
  dismiss:
    sends: [cohort, cohort_key, action, dismiss_grounds]
    adds: [cosigners]
    previewed_by: dry_run
    row: {family: "objection:{state}", verb: attest, scope: cohort}   # the row this write puts on the node
    confirm: true                                      # CC transitions.json, that family and verb
defs:
  has_objections: "standing = ok and not standing.refused and standing.objections"
```

A read or a write may say which server route it is, with `via:`:

```yaml
reads:
  standing:
    via: {verb: GET, path: /v1/commons/standing}   # the server's route template; any `{name}` matches
writes:
  raise:
    via: {verb: POST, path: /v1/commons/objections}
```

`via` is optional (`via: local` says a read is no route, a keystore or a setting on
this device; nothing checks that the read really calls no route). When it is there,
the path is written `/v1/a/{name}/b` (no trailing slash, no query, no `$name`;
`{name}` is lower snake case), and the pair must be one the client's route
map has (the map `packaging/check_csd_routes.py` builds from the client; there is
no second one). `--write-tla` carries it into the card's `.join.json`
(`reads.<name>.via`, `writes.<name>.via`) with the path as the route map writes
it, every `{name}` as `{}`. Reads and writes that say nothing are counted per card
by a ratchet, `inputs_without_via` in the baseline, which records the NAMES per
card (`read standing`, `write raise`), not a count: a name the baseline does not
list for the card fails, so one cannot be swapped for another; a card the baseline
does not list may carry none; a baseline without the key, or one that records a
count, fails the gate.

`lives_while` is how a value held by a part of the screen that is not drawn is
written down: when the guard is false the value returns to its initial value.
`adds:` names values a write carries that the preview did not need to cover,
because they do not change what is signed (co-signatures over the previewed
bytes). Every write declares `confirm:` and `row:`. A row names its family, its verb
and its `scope:`, which is one circle of the registry, the context `circle`, or
the enum local the person picks the circle with (that local's values are all
circles, and the write sends it). The door judges a row at one scope. `row: null`
is for a write that puts no row on the node, and says so. A write may also declare:

```yaml
writes:
  # placed in the room whose tab the person is on: it does not widen (L6)
  add:
    sends: []
    row: {family: "file:{version}", verb: attest, scope: circle}
    entered_at: circle                      # the scope of the surface it is entered on
    confirm: false
    in_flight: true                         # pending from the press, then done or failed
    stop: {by: add_cancel, leaves: nothing} # its Stop, and what a Stop leaves (L13)
  decline: {sends: [], row: {family: "membership:{stage}", verb: attest, scope: family},
            stage: decline, confirm: false} # the cell is read at this stage
```

A guard may name a write in flight and compare it with `idle`, `pending`,
`failed` or `done`. `observed_by:` names the read, or the value one carries, in
which the written row's state shows afterwards; it is exported for the join
(§7.0) and checks nothing.

**Three outcomes (L3).** Every write whose `via:` is not a GET or `local` (a write with no `via:` is held to it too: it is a write) says what happens when it is applied, refused and unknown. Each `issue:` of it carries all three branches: `on_ok` (applied), `on_refused` (the node answered no, drawn with its id) and `on_fail` (unknown: no answer, a 5xx, a timeout, which is never drawn as a refusal). The `on_fail` branch must `ask:` a read again (`reask:` is asking again too, and keeps what the screen holds), so the screen re-reads what it may or may not have written; when the write names `observed_by:`, it is that read. A write no act or sheet issues fails too, since its outcomes are drawn nowhere. The failure is `L3 CSD-NNN: write `x` ...`, naming the act and what is missing. Cards not yet uplifted are ratcheted by NAME: `writes_without_outcomes` in the baseline lists, per card, the writes allowed to lack it, and may only shrink; a card the baseline does not list may carry none, and a baseline without the key fails the gate.

**A write confirmed by the step, or by a held answer (`confirm: step`, `confirm: held`).** L6 says a write that widens or has no way back is confirmed. Usually a ConfirmSheet confirms it (`confirm: true`); some writes are confirmed another way by a ruling, and the card says which. `confirm: step` is a write whose Action IS the signing act and which draws what it does beside it (the YOU step's Next, for the mint); `confirm: held` is an answer given on an earlier step, held, and signed by a later Action once an outcome stands (announce, asked on JOIN and signed at the claim; it lapses without the claim). Both need `confirmed_at:` and CC's cell must still say confirm (`confirm: false` against it still fails):

```yaml
mint:     {row: {...}, confirm: step,
           confirmed_at: {instance: next_you, cost: you_facts, ruling: "CC 4.5.13: the YOU step is the confirm"}}
announce: {row: {...}, confirm: held,
           confirmed_at: {instance: announce_choice, local: announce, cost: announce_cost,
                          after: {local: claim_result, value: done}, ruling: "CC 4.5.13 held-answer rule",
                          preselected: {ruling: "Eric 2026-12-05, ON and recommended", off_text: announce_off_cost}}}
```

`instance` is the signing Action (step) or the Choice that asks (held); `cost` is the instance that draws what the write does; `ruling` is a citation and may not be blank; `local` (held) is what the Choice binds; `after` (held) is the outcome that must stand before the write is sent. The gate fails when: `instance`, `cost` or `off_text` is not an instance of the card; a `step` write is issued by anything but its named Action; a ConfirmSheet is also put in front of it; in any reachable state its cost is not drawn where the write can be sent (`step`), or the question of a held write is drawn without its cost; a held write can be sent while `after` does not hold or while its local is still unanswered; or the held local STARTS answered (an enum whose init is not `unanswered`/`none`/`unset`/`blank`, or a bool that starts true) and `preselected` does not give a `ruling` and an `off_text` instance (the instance that draws what the other answer costs, drawn wherever the question is). Both modes are checked on a card explored whole; a card split into `csd:parts` is not yet checked for them. A card with neither mode is not affected.

**A read the client never makes (`via: none` + `gap:`).** A read declares `via: {verb, path}` (or `via: local`). One the client does not make today, because the route is not built on the client side, says `via: none` and `gap: <id>`, the id of an entry in the same card's `csd:code_gaps`. The gate fails: `via: none` with no `gap:`; a `gap:` that is not in the card's code gaps (the gap closed, so the read has a route now and `via:` must name it); a member that has a real `via:` and still names a `gap:`; a write with `via: none` (a write is a call). The member leaves the `inputs without via` count.

**A write that signs no row is confirmed when it cannot be undone, and a stop as it is placed (L6, registry draft 7: `rowless_irreversible_unconfirmed`, `rowless_undoable_confirmed`, `rowless_way_back_on_row`, `landing_stop_unconfirmed`, `navigated_stop_confirmed`, `harmful_delay_stop_confirmed`).** A write with `row: null` that cannot be undone says `way_back: none` and MUST say `confirm: true`; anything else fails as `rowless_irreversible_unconfirmed`. A write is a stop exactly when it declares `reach:`: `landing` when its control is drawn on a surface the person reaches without choosing to go to it (the opening surface, or anything that persists across surfaces: a bar, a widget, a notification action, a lock-screen control), `navigated` otherwise; any other value is refused. A stop may declare `delay_harms: true` when a delay in it can harm a person, and a write that is not a stop may not declare it. A stop that declares `delay_harms: true` takes one step wherever it is drawn (`harmful_delay_stop_confirmed`). Otherwise a stop that can be undone is confirmed when it is `landing` (`landing_stop_unconfirmed`) and takes one step when it is `navigated` (`navigated_stop_confirmed`), and a stop that cannot be undone is confirmed. A stop's confirm is a ConfirmSheet, `confirm: true`. For a stop that signs no row, "can be undone" is the absence of `way_back: none`; for a stop that signs a row the cell does not change, and the law reads it with the placement: a cell that takes one step is a stop that can be undone. CSD-145's `stop` (the shutdown of the assistant on this device, which a restart undoes, from the shell's top bar) says `reach: landing` and is confirmed by the law, not by a named exception: CC 85eadc1df removed `rowless_confirm_allowed`, and the checker no longer carries one. A write with `row: null` that is not a stop and has no `way_back: none` and carries any confirm (`true`, `step`, `held`) fails as `rowless_undoable_confirmed`. No verb of the transition table is a stop verb, so a stop that declares no `reach:` is read as any other write. `way_back:` on a write that signs a row fails as `rowless_way_back_on_row` (the transition table's cell decides there), and its only value is `none`. A confirmed rowless write that is under question rather than ruled may still be recorded, with its reason, in `packaging/csd5/rowless_confirm_baseline.json` (`{card: {write: reason}}`): the entry may only be deleted, and one the card no longer needs is stale and fails (today the file is empty). Not checked yet: `stop_confirm_asks_more` (a stop's ConfirmSheet that asks for a reason, a typed word or a wait). The Stop of a write in flight is L13's, and `reach` does not govern it. Planted in `--self-test`: each break above, red, and each permitted placement, green.

**Day-one cards (`day_one: true`).** A card that is on the day-one screen says so in its `csd:stage` block: `day_one: true` (or `false`; any other value is an error). `check_csd_code_gaps.py` and `check_csd_cases.py` take the day-one set from these markers (until a card carries one, the `DAY_ONE` tuple stands); a day-one card's open gaps need a tracked `blocked_on` or `decides:`/`asked:`, and the gate prints `day-one open gaps: N on M card(s)` so a declared gap there is visible and not silently green.

**Served routes no client reaches (`packaging/check_server_routes.py`, reverse direction).** Every route in the server's exact list (`routes.tsv` / openapi) must have a caller a Screen reaches, or be accounted for in exactly one way: a card cites it AND an open `csd:code_gaps` entry of that card names its path; or a row in `packaging/server_routes_not_client.tsv` (`VERB<TAB>/path<TAB>class<TAB>reason`, class one of operator, agent, probe, device-to-device, not-client: a human decision per row). A row the client now reaches, or the server stopped serving, is stale and fails; both ways at once fails.

**Dead ends (L14, a ratchet).** A reachable state is a dead end when no act changes anything in it, no Action that leaves is present, and it does not match the card's `terminal:` guard (an optional key of `csd:inputs`, always with `terminal_why:` naming the card line that says the end is meant; a bare `terminal:` is refused; for a state the card ends in on purpose: a circle that has nothing to show, a finished wizard that the shell takes over). The generated `.cfg` runs TLC with `CHECK_DEADLOCK FALSE`, so TLC cannot see them; the explorer counts them. The count per card may only fall, in both directions, against `packaging/csd5/dead_ends_baseline.json` (re-record with `--write-baseline`); a card that gains a dead end fails with one example state, and a card that loses one must re-record. Cards explored in parts are not counted. A dead end the card should not have (after a refused mint with nothing to press) is a code-versus-card mismatch to fix, not to baseline; one the card means is declared with `terminal:`.

**The kinds of a write's answer (`answers:`).** A 2xx that the card draws as different lines, by what the node says it was (`POST /v1/contacts` answers `kind: user` or `kind: node`), is declared on the write: `answers: [user, node]`. Its `on_ok` is then a mapping with exactly one entry per kind, `on_ok: {user: [...], node: [...]}`; a plain list, a missing kind, an extra kind, or a mapping on a write that declares no `answers:` is an error. The explorer takes each kind as its own branch (the TLA has one branch per kind), so a row drawn for one kind is reached by it, and `--cases` emits `add=done:user` and `add=done:node` in place of `add=done`; the marker repeats the id as written. `refused` and `failed` are not kinds. A read has no such member: what a read's answer tells apart is a `carries:` enum, which the card already types; the case overlays' per-read `answers:` is the wire shape the proxy sends for one carried valuation, and stays an overlay.

**A completion several wizards share (`hands_off:`, `takes:`, `cited_by:`).** When two cards end in the same chain (the with-AI and node wizards both finish in claim, owner session, age, announce, grants, anchor), the chain is its own card, explored for every valuation of what it takes; a wizard hands off one such valuation, so what holds in the chain holds for each wizard, and neither card carries the product of the other's states. The interface is declared on both sides in `csd:inputs`:

```yaml
hands_off: {card: CSD-147, context: {mode: agent}, passes: [band, announce, traced, trace, scored]}   # the wizard
takes: [band, announce, traced, trace, scored]                                                          # the chain
cited_by: {CSD-082: {mode: agent}, CSD-083: {mode: node}}                                               # the chain
```

The gate fails when a hand-off names a card that is not gated or that does not cite it back with the same context; a context key or value is not the registry's; `passes` and `takes` differ, or a passed name is not a local of the wizard, or has other values than the chain's; the chain cites a card that does not hand off to it. A held write that lives in the chain and whose question is asked in the wizard says `confirmed_at: {card: CSD-082, instance, local, cost, after, ruling, ...}`; the gate then requires, on the wizard, that the asking instance, its cost and its off text exist and the Choice binds the local, that the wizard passes that local, that a preselected local has its ruling and off text, and, in every reachable state of the wizard where the question is drawn, that the cost (and off text) is drawn too. In the chain, a local it `takes` starts FREE: the explorer starts from every valuation of the taken locals (as it does from every context value), so a row or Action that exists only for one valuation is reachable (L9), and a write that sends a taken local needs no binder in the chain (L12: the wizard drew it, and the gate requires the wizard to bind each passed local). A taken local with `lives_while` starts normalized, and the TLA `Init` normalizes the same way. `takes` naming something that is not a local of the card is an error. The state count is the sum over valuations, so it is judged against `MAX_STATES`, not against what one part may have. NOT checked: that a passed local is final at the hand-off. `--cases` emits every case of a chain card once per citing card with the context in the id (`CSD-147 anchor=done @CSD-082(mode=agent)`), and counts it toward that citing card's coverage; the `csd-case:` marker repeats the id as written.

**A bare 404 (`served_by:`).** `refused` is an answer keyed on a reason id; the gate refuses a `refused` whose description says it includes a bare 404, an unmounted route or no reason. A bare 404 is its own enum value (`not_served`, `not_here`, `NOT_SERVED`), and the gate requires that value to be backed by one of two things, read from the block and not from prose: a `csd:code_gaps` entry that names the member (the route is expected and missing), or `served_by: <host>[@<edition>]` on the member (`kind: {type: enum, values: [loaded, refused, not_here], served_by: agent}`: the route is another host's, so this host's 404 is the right answer). A route the node should serve and does not is a defect, never a state of the model.

**A bool that means "the route is absent" (`facet:` / `absent_route:`).** A read's outcome enum cannot see a second answer hidden in a carried bool, as CSD-005's `contacts.mounted` ("a bare 404 is a node without the route", drawn as "needs ciris-server 0.5.185 or newer" on a 0.6 node). The checker cannot tell `any` (a property of the list) from `mounted` (a statement about the route), so it does not guess: every carried bool of a read that appears in a guard together with `R = ok` must say which it is, in its own mapping. `facet: data` says it is a property of what the node sent; such a bool may not gate the read's own `refused` (`R = ok and R.b and R.refused` is a route-absent flag in disguise, and fails). `absent_route: true` says the answer means the route is absent; it is the `not_served` outcome in a bool, and owes `served_by:` or a `csd:code_gaps` entry naming the member, like any bare-404 outcome. An unclassified bool fails (`bool:<read>.<carry>` in `packaging/csd5/unmounted_outcomes_baseline.json` for those not yet classified; the ratchet runs both ways). The classification is the author's claim; the check is that none is left unsaid and that the one structural tell, the mask over `refused`, is refused.

**`refused` is keyed on a reason id (`keyed_on:`).** Every enum member with a `refused` value must name the member of the node's answer that carries its machine-readable id: `keyed_on: reason_id` inside the member (`kind: {type: enum, values: [loaded, refused], keyed_on: reason_id}`), or `keyed_on: error` where the answer is `{error: "<id>", reason: ...}` (the agent's setup/complete). The value is one identifier; `keyed_on:` with no value, or with prose, fails, and so does a comment that says "reason id". That the named member is a STABLE id and not prose is the author's claim: the checker cannot verify it from the card. A refusal worded from exception text, with no id member, stays non-compliant. Members that predate the rule are listed per card in `packaging/csd5/refused_reason_baseline.json` (a ratchet both ways: no new entry, and an entry that becomes compliant is removed). The members are read from the block as flow mappings, which may span lines; a `type: enum` the parse cannot read (block style, an unclosed brace) fails loudly as `unparsed`, never skipped.

**Cases, and the tests that cover them (`csd-case:`).** `check_csd5.py --cases packaging/csd5/cases.json` writes one case for every (member, outcome) a gated card declares: each outcome value of a local named `result`/`*_result`, a read's `ok` and `failed`, each value of a carried enum that holds an outcome word, and a write's `done`, `refused` and `failed`; a member may list `reasons: [id, ...]`, which adds `member=refused:<id>` per id. A case is `CSD-082 claim_result=refused`; its entry says the kind, whether a confirm comes first, and the view tags a `present:`/`shown:` guard draws for it (syntactic, so it may over-approximate and is empty where no guard names the outcome). `--cases-check` fails when the committed file is not what the cards generate. A test covers a case by ONE comment line naming it, `// csd-case: CSD-082 claim_result=refused` in Kotlin, `# csd-case: ...` in Python and YAML (`packaging/check_csd_cases.py` scans `*Test.kt`, `testing/**/*.py`, `testing/flows/**/*.yaml`).

**A test with no case is a card failure.** A marker that names a case no card declares fails the gate: the test claims something the card does not say, so either the card is missing a member or the test is about to rot. A malformed marker fails, and so does a file where `csd-case:` occurs and nothing parses. A declared case with no marker is debt, held by `packaging/csd5/uncovered_cases_baseline.json`: a ratchet in both directions (a new uncovered case fails; a case that gets a marker must be removed from the baseline). The gate prints the uncovered count per day-one card first.

### 5.2 `csd:view`

```yaml
kotlin: [client/shared/src/commonMain/kotlin/.../CommonsScreen.kt]
instances:
  - id: standing
    primitive: StateBlock
    of: standing
    states:
      loading: "standing = pending"
      error:   "standing = failed"
      refused: "standing = ok and standing.refused"
      # ...one guard per state; L2 says exactly one holds, everywhere
  - {id: raise_price, primitive: Metric, of: standing, shown: "standing = ok and standing.prices", sent: standing.prices}
  - {id: cohort_key, primitive: Field, var: cohort_key, on_change: [{drop: [standing, dry_run]}]}
  - {id: ballot_grounds, primitive: Field, var: ballot_grounds, per: objection, present: has_objections}
  - id: raise
    primitive: ConfirmSheet
    while: "standing = ok and raise_grounds != blank"
    shows: [action, cohort_key]     # what the sheet itself draws of what is sent (L12)
    confirm:
      - issue: raise
        on_ok:      [{set: {raise_grounds: blank}}, {ask: standing}]
        on_refused: [{set: {result: answer}}]
        on_fail:    [{set: {write_error: true}}]
```

Every instance has `present:` (default: always). A Field or Choice names the
local `var:` it edits. A Metric names `shown:` and what must have been `sent:`.
A ConfirmSheet names the guard it stays open `while:` and what its confirm does.
A ConfirmSheet or an Action that sends a write lists under `shows:` the sent
values it draws itself; every other sent value must be in a Field or Choice that
is present at that moment (L12). A Field under an open sheet counts as drawn.

### 5.3 `csd:acts`

```yaml
acts:
  - {id: read, enabled: "question_filled and standing != pending", reason: null, effect: [{ask: standing}]}
  - {id: dismiss_submit, per: objection, present: "lifting and has_objections",
     enabled: "dry_run = taken", reason: surfaces.commons.dismiss_gate, effect: [{open: dismiss}]}
```

An act is an Action plus a transition. `reason:` is the localization key drawn
while it is disabled, and the key must exist in `en.json`.

### 5.4 Guards and effects

A guard is `a = v`, `a != v`, `a in [v, w]` or a bare bool name, joined by `and`,
`or`, `not` and parentheses. It is parsed into a tree; it is never handed to an
interpreter as written.

| effect | does |
|---|---|
| `set` | give a bool or enum local a value, or blank a text |
| `toggle` | flip a bool |
| `ask` | start a read; the old answer is dropped first |
| `reask` | start a read again over the same inputs; the read keeps its outcome, and what it holds, until a new answer lands. From `idle` or `pending` it is `ask` (draft 8) |
| `call` | ask the node for a preview; branches `on_ok` / `on_refused` / `on_fail`. Where the preview lists `refusals:`, `on_refused` is a mapping, one entry per listed id and `other` |
| `drop` | let go of a read, a preview, a local value, or a write in flight (its Stop, or closing its result) |
| `open` | open a ConfirmSheet |
| `issue` | send a write: from a sheet's confirm when the write is `confirm: true`, from an Action's effect when it is not (L6, L12); same three branches. A write in flight is `pending` until the node ends it, and its branches are taken then |
| `leave` | leave the screen |

A node-reaching effect that declares no `on_refused` claims a refusal leaves the
screen exactly as an answer does. That branch is then not explored, and it is
the card's claim that it cannot differ.

## 6. What the model leaves out

The model is explicit-state and small on purpose. These are not checked, and a
card that passes says nothing about them:

1. **Time.** How long anything takes; ordering between two requests in flight
   beyond "an answer for an older question is not drawn". A read asked on a
   timer is an act with no control; whether it keeps what is drawn is the
   card's choice of `ask` or `reask` (draft 8). How old a stale answer is, and
   any time drawn in its `freshness` slot, are not modelled.
2. **What a write's answer says** beyond done, refused, or unanswered.
3. **More than one element.** A `per:` instance is checked for one element. That
   two elements do not interfere is carried by the key in the tag, not by the
   exploration.
4. **Text content.** A text is blank or filled. Against each answer taken over
   it the model also keeps whether the text still equals what was asked, which
   is what two distinct non-blank values would show, and no more.
5. **Layout, colour, wording, translation.**
6. **The Kotlin.** The check ties the card to the code only through tags. A
   tag is read from a literal at a tag position, from a `const val` or a
   one-line builder of an object (`Obj.NAME`, `Obj.f(x)`), from a literal,
   constant or `if` of them passed to a helper whose `String` parameter is a
   tag (by name or by position), from a template such a helper names (`"btn_${op}_x"`)
   filled by the literal a call passes, from the default of such a parameter, from
   a `tagPrefix` expanded by what its callee draws (`PREFIX_CALLEES`, checked
   against the Kotlin on every run; `tagPrefix = if (c) "a" else "b"` expands
   both), and from any other tag-shaped member of an object whose name ends in
   `Tags` that the file mentions (the second sweep; a reason id, a setting key or an
   environment name in some other object is not a tag, and the sweep counts a member
   in the ratchet only where the argument's name contains `tag`, such as
   `loadingTag = Obj.X`). A template slot is filled when it is bare (`$p`, `${p}`) or
   `${p.lowercase()}` / `${p.uppercase()}`, which apply the transform; any other
   transformed slot (`${p.take(3)}`) is not a fill. A value that carries a `$x` of
   its own goes in as `${x}` where a word character follows. A helper's call binds
   by Kotlin's rule: a parameter with no default must be given, except a trailing
   function-type parameter when a lambda follows the call. A template over the
   function's own `String` parameters that every call of the function fills (a
   literal for each slot, or a default) is the function's construction, not a tag
   of its file: only the fills are tags and counted. If some call passes something
   the scan cannot fill (a local, an expression) or no call exists, the template
   stays a tag, counted once. A call outside any function body is not seen.
   `testableVerticalScroll(name)` is not a tag position: its name is a scroll
   container for `/scroll`.
   What is demanded: every tag in a file the card names that carries the card's
   surface word is accounted for by the model, and every old tag the model names
   exists there. What is not: any other tag in those files that no card accounts for
   is not asked of any card; it is recorded per file by name (`unclaimed_tags`) and
   the set may only shrink, so a tag the baseline does not list fails even when
   another was claimed in the same change, and it closes as cards claim tags with
   `was:` rows or derive them (any card's derived tags count, a card that does not
   name the file included). `python3 packaging/check_csd5.py --unclaimed CSD-NNN` prints, per Kotlin file the card names, each tag no card accounts for with its file:line (a tag a constant, a template or a prefix callee makes has no line of its own and is marked), so a card writer sees what there is to claim. A card that does not load (half-written, a block of the wrong shape) is a `FAIL` line for that card and is left out; it never stops the gate or `--unclaimed`. A builder is read when its body is one expression string or one `return "...$x"`; a concatenation, an elvis or more than one statement (`CustodyTags.why`) stays loud. An expression
   in a tag position the check cannot read (a `+`, a `when`, a `${...}` slot that is
   not a bare name, a call of one or a property chain of one) is counted per file
   (`unreadable_tags`) and may only fall. Behaviour is tied by unit tests on the
   view model and by the five-platform flows, which drive the same tags.
7. **The node.** `where:` and the three branches are the card's reading of the
   server's source. A card says which of them were observed on a node.
8. **Whether the scope is right.** `confirm:` is compared with CC's cell (§4),
   and the comparison trusts the card's `scope:` for the row and its
   `entered_at:` for the surface. The surface is a circle, and the row's scope
   one of the seven. L6 reads the surface as the
   circle "and its group where the circle has more than one"; that a row lands in
   the same room as the surface, and not another room of the same circle, is the
   card's claim. Forwarding from one room to another in one circle widens, and
   two circle names cannot say it. Comparing circles is accepted for this cut
   (CIRISConstitution, 2026-12-02).
9. **What a covering sheet hides.** L12 counts a Field as drawn while a sheet is
   open over it. A sheet that states everything it sends under `shows:` does not
   lean on that; CSD-070's three do not state the grounds, and lean on it.
10. **That the hash a preview shows is the hash that lands.** L7 holds the values
   sent to the values previewed. The node may still stamp a new instant and id
   onto them (§8, last row).
11. **What a write in flight was started with, and more than one at once.** The
   registry's model keeps each write in flight's outcome with the values it was
   started with. This gate keeps the outcome only: a write's values are read
   once, at the issue, and no guard or effect can read them again. A write may
   be started again while one is pending, each start its own press and its own
   outcome. The gate keeps one outcome per write: after a second start it follows
   one flight, and the first one's progress, Stop and outcome are not followed.
   What a write's answer says beyond done, refused or unanswered is not modelled
   (the registry's `not_modelled`), so a line that depends on the answer's
   content is a read's. Open for after the cut, owner CIRISConstitution
   (2026-12-02): a write's answer carrying members that `done` branches on, and
   a write whose life outlasts its answer (a call join is not a write in flight:
   a write is in flight only until its answer, and leaving the session is an
   exit of the card, not a Stop).

## 7. The gate

```
python3 packaging/check_csd5.py                 # registry, every CSD/5 card, Kotlin tags, baseline, TLA+ drift
python3 packaging/check_csd5.py FSD/CSD/CSD-070-commons.md
python3 packaging/check_csd5.py --tags CSD-070  # old tag -> derived tag
python3 packaging/check_csd5.py --parts CSD-065 # derive a csd:parts block for a card that is over the budget
python3 packaging/check_csd5.py --where CSD-005 # where a card's states go: what each group of inputs multiplies them by (§7.4)
python3 packaging/check_csd5.py --write-tla     # regenerate formal/csd5/<card>.tla, .cfg and .join.json
python3 packaging/check_csd5.py --write-baseline  # refuses if a card is in error or has a law problem; --debts also re-records L5
python3 packaging/check_csd5.py --self-test     # plant defects; each must go red
python3 packaging/check_csd5.py --tlc tla2tools.jar              # also run TLC on each committed module
python3 packaging/check_csd5.py --self-test --tlc tla2tools.jar  # and plant defects TLC must find
python3 packaging/check_csd5.py --vendor <full sha>              # re-pin the registry from a pushed CC commit
```

What the gate fails on:

* the registry is not byte for byte the pinned copy of CC's file;
* the registry breaks its own rules (a prefix with two owners or of more than
  one word, a primitive that owns no prefix, a state tied to no read outcome,
  a missing law, no `write_verbs`, `write_outcomes` that are not `pending`,
  `failed` and `done`);
* a write whose `confirm:` is not what CC's transition table says for its row;
* a write that does not say `confirm:` and `row:`, or whose row names a family
  the pinned namespace registry does not have, a verb outside the five, a
  scope that is neither one of the seven scopes, the context `circle`, a local
  whose values are all among the seven nor `item`, an `entered_at` that is neither
  a circle, the context `circle` nor `item`, an `entered_at: item` whose
  conditions fail (draft 6), a row that is `addressed: true` at another scope
  than `self`, or a `stage:` the table does not name;
* a write or a preview lists `refusals:` and an `on_refused` of it is not a
  mapping with exactly one entry per listed id and one `other`; a `before:` that
  names no other instance, an order in a circle, or an ordered pair no reachable
  state draws together (draft 8);
* a CSD/5 card breaks any law in any reachable state. The failure prints the
  shortest sequence of edits, presses and answers that reaches it;
* a tag in the card's Kotlin files that carries its surface word and that the model does not account for, a reference to a
  constant or builder the scan cannot read, a `tagPrefix` handed to a callee the
  gate has no row for, or a `was:` tag the Kotlin does not have;
* `formal/csd5/<card>.tla`, `.cfg` or `.join.json` differs from what the card
  generates;
* with `--tlc`: TLC does not finish the search, finds an invariant violated, or
  counts a different number of distinct states than the explorer did;
* **the ratchet.** `packaging/csd5/baseline.json` records, for the whole
  client: the tags (one per use site, written or through a constant, a builder or
  a helper; a `tagPrefix` expansion and a helper's own filled template are not
  counted, only what they draw is) whose first word no primitive owns, as a count
  per prefix (recorded at adoption: 669 tags under 114 prefixes; the scan has
  since learned to read constants, helpers and prefix callees, which made
  committed tags visible, and later stopped counting expansions twice, so the
  number to read is the file's); the tags of the named files no card claims, as
  the NAMES per file; the expressions the scan cannot read, as a count per file;
  the reads and writes with no `via`, as the NAMES per card; and the disabled
  Actions that draw no reason (6, all on CSD-070). A new unowned prefix, one
  more tag under an existing one, a name in either list the baseline does not
  hold (even when another was claimed in the same change), or one more silent
  Action fails. Nothing recorded may grow; when something has fallen, the gate
  says how many can be lowered. `--write-baseline` re-records, from a clean
  checkout of the commit that is measured, prints every entry that rises against
  the old file, keeps `undrawn_reasons` as recorded unless `--debts` is given, and
  refuses (rc 1, nothing written) when any card does not load or has a law
  problem, or when it is given one card.

`--self-test` plants 221 defects, one or more per law plus the Kotlin, TLA+ and
ratchet checks, a `confirm:` that disagrees with CC's table, a registry
edited here instead of re-vendored, and four against the display-only facets
and their bound (§7.4). It fails unless every one goes red. Twenty-two
of them are draft 4's, planted on a small card written inside the self-test (a
room's composer, an invitation's decline, an upload in flight): a row forwarded
in one step, a message in its own room behind a confirm, a surface the card is
not opened in, a decline behind a confirm, an acceptance in one step, an unknown
stage, a replacement in one step, the seven breaks of CC's screen model, a count
that is not this device's own or is drawn after the end, a second control that
ends a write in flight, and a registry without `write_outcomes` or L13. Ten more
are draft 6's, on a list opened in no one circle: five of the six breaks CC's
`formal/screen` property 9 names (`row_entry_undrawn` three ways,
`carried_as_row_entry` two ways, `pick_as_entry`, `group_ignored`,
`list_as_undeclared`), a row placed in a circle from a row in one step, and a row
at `item` from a write not entered there; the list itself, with a note to self
and an on-row act each in one step, must stay green. Thirty-six are draft 8's,
on a card with a read asked again, a write whose refusals are drawn apart, an
order between two lines, a line on a computer only, a row at `species` and a row
addressed to one recipient: the seven breaks of draft 8, each as a card where a
card can make it and each as a reading switched on; the shapes of `refusals:`
and `on_refused`; the four failures of a `before:`; and a registry without L15,
`reask`, the `freshness` slot or one of the breaks. It also plants two
things that must stay green: an exit sent in one step from an Action, with no
sheet; and that small card as written, where a message at the scope of its
surface, a decline and a write in flight with its Stop each take one step.
The first planted defect is the one that shipped: editing the dismissal grounds
while the dry run stays held. With `--tlc` it plants five more, 190 in all: four
modules, each generated from the card with one defect planted (L2, L7, L11,
L12), where TLC must name an invariant of that law as violated; and the clean
module held against a state count that is off by one. No TLC twin is planted for
a write in flight yet.

A card with no `csd:inputs` block is untouched. Adoption is per card; the
ratchet is what holds the rest of the client still while that happens.

### 7.0 The join export

`--write-tla` also writes `formal/csd5/<card>.join.json`: the card as data, for
the model that will join it to CIRISConstitution's kernel (§4). It holds each
write as family, verb, scope, confirm, what it sends and adds, the preview that
covers it, and every sender: the ConfirmSheet or Action that issues it, the
guards under which it can, the Actions that open the sheet, the tags a flow
presses, and what the sender itself `shows:`. It also lists every drawn
instance with the read, preview or local value it is bound to. Guards are the
card's own text. `scope` is one circle, or the local or context that carries it
with the circles it can hold. Four more members are present only where the card
declares them (added at draft 4; the format number stays 1, since no member
changed its meaning): `entered_at`, encoded as `scope` is; `stage`;
`in_flight` with `stop` (the Stop's id, guard, tags and what it leaves); and
`observed_by`. Draft 8 adds, in the same way: a write's `addressed` and
`refusals`, a preview's `refusals`, a read's `asked_again` (its StateBlock then
has the `freshness` tag among its tags), and at the top `order`, the pairs a
runner holds in reading order, each with both instances' tags (L15).

It is an export, not a proof. Nothing reads it yet. CC asked for this data to
build the join, and the gate holds it to the card so that it cannot go stale
while it waits.

### 7.1 The TLA+ module

`--write-tla` emits one module per card from the same three blocks: one record
variable, one action per edit, press, answer, confirm and cancel, and one
invariant per law instance. A write in flight is a field `w_<write>`, an
`Outcome_<write>` action for the node ending it, and an `Inv_L13_` invariant for
its Stop. A read asked again has two more fields, `a_<read>` (an ask again is
pending) and `f_<read>` (the held answer is stale), a `Reanswer_<read>` action,
and two invariants: it keeps what it holds, and a stale answer is drawn only
beside a StateBlock of its read. Each entry of a listed refusal is its own
branch of the action that sends the write. The module's header states how many distinct states
the Python explorer reached (CSD-070: 134,928). `--tlc` runs TLC 2.19
(`tla2tools.jar` v1.7.4, the release CIRISConstitution's `formal/` uses) on the
committed module and requires the same number and no violated invariant. That
agreement is the cross-check between two independent readings of the card: the
explorer walks the card's blocks directly, and TLC walks the module generated
from them. On CSD-070 TLC reports 134,928 distinct states and no error. CI runs
both on every push. See `formal/csd5/README.md` for the output.

### 7.2 Independent parts (`csd:parts`)

The search visits the product of everything a screen can vary at once. A screen that holds several things sharing no variable (a ladder, a form, a verdict line) pays for the product of them when the sum is what matters. A card that is over the budget may declare the split:

```yaml csd:parts
crossings: [group_key, rung]        # inputs more than one part reads
parts:
  ladder: {inputs: [rung, sheet, ...], instances: [review_deadmit, ...]}
  form:   {inputs: [group_key, ...],   instances: [file, ...]}
```

What the gate does. Each part is the card cut down to its inputs, view instances and acts, and is explored on its own; every law is checked in each part, and a problem found there is reported with `(part <id>)`. The gate prints the per-part sum and the product, and the budget (`PART_BUDGET`, 300,000) applies to the **largest part**, not to the sum or the product. A card with no `csd:parts` is bound only by the 3,000,000 ceiling, on its whole count and on the states the explorer stores (§7.4), and one that is over the budget is told to run `--parts`.

Why the split is sound, and what fails. A part sees every other part only through a crossing, and a crossing must be a local, a context key or a read. Where something outside the part changes a crossing, the part gets a free step standing for it (`free_<name>`, a Field for text and a Choice otherwise, for a local; `free_ask_<name>` and `free_drop_<name>` for a read), so the part sees it change at any time. A free step is no binder of the value, so L12 is never satisfied by one. The gate FAILS, naming the part and the name, when:

- a part, an input or an instance is unknown;
- an input or an instance is in no part;
- an input is in two parts and is not a declared crossing (a hidden shared variable);
- a crossing is not a local, context key or read (a write, a preview, an instance);
- a part reads a crossing and does not list it, or reads anything that lives in another part, or in none. A read is any name in a guard, an effect, a `set:` key, an `open:` or `stop.by:` target or an `of:`, with a def expanded; the values a guard compares with do not count, except that a value compared with `sheet` names the sheet instance. A crossing's own `lives_while` and `where` are such references too;
- a write is not in the part of the Fields and Choices that draw what it `sends` or `adds` (L12 asks whether they are drawn), or of `circle` when it says `entered_at` (L6 compares the circle by name);
- an answer (a read or a preview) taken over a local crossing is not listed in the part of every element that changes that local (a Field or Choice on it, or a `set:`, `toggle:`, `drop:` of it), because the part that drops the answer and the part that holds it must be one (L11);
- a part reaches an item (L9: present, enabled, opened, issued) only through a free step. L9 is "somewhere reached", and a free step lets a part reach states the whole cannot, so each part is explored a second time without its free steps, and an item that is missing there and present with them fails with "without a free step". The cure is to list the elements that change the crossing in the part, or to drop the split. The one exception is a read another part really asks (an `ask:` of it in an element of that part): the node's answer is not another part's input, so that part's free ask stays when the free steps are taken away;
- a part is over the budget.

The open-sheet slot is a variable like any other. Every instance whose guard reads `sheet`, and every act that opens a sheet, shares it, so `sheet` is listed as an input of exactly one part and all of them go there.

What a pass means: the safety laws (L1 to L8, L10 to L13) hold in the whole if they hold in every part, with the crossings free. L9 holds in the whole if it holds in every part without free steps. The split does not compute the whole card's reachable states and does not claim to.

`--parts CSD-NNN` (or a path) derives the finest split that needs no free step: it cuts only the inputs nothing changes (a context key, a local no editor or effect sets), takes the connected components of what is left (a read, a local an act or a Field changes, and a write with what it sends all stay together), merges components whose states multiply to no more than 20,000, and prints the states of each part, the sum, the product and a ready `csd:parts` block. Part names are taken from the first read or instance in the part; rename them. A card that does not load is not derived.

`--write-tla` writes one module per part, `<CARD>_<part>.tla` and `.cfg`, and one `<CARD>.join.json` that adds `parts` (id to distinct states) and `crossings`. In it `distinct_states` is `null` and `sum_of_part_states` is the sum of the parts: the card's reachable states are not computed. TLC runs on each module and must agree with its count. The modules embed the free steps, so TLC agreeing with each part's count checks the generator against the explorer, not the split.

### 7.3 A read nothing observes

A read carries a status (`idle`, `pending`, `failed`, `ok`), and the search multiplies every state by it. A read that nothing observes only costs states. The gate does not give it a status, in the explorer or in the TLA, when ALL of these hold: it carries no values, it is taken over no input (`of:`, so L11 does not apply), it has no `where:`, and nothing in the card says its name except an `ask:` or a `drop:` of it (a guard, a def, a view instance's `of:`, a `states:`, a preview, a write's `sends`, prose) and a write's `observed_by:`, which is exported for the join and checks nothing. The `ask:` stays in the card and L3 still demands it, syntactically: the reduction only means the `ask:` changes nothing.

Why it is sound. The status is read by three things: a guard or a `states:` (which would name the read), an instance drawn from it (an `of:`), and a law (L3, L9, L11, which look at reads through those, or through `of:`). A read none of them names has a status no transition, guard, effect or law reads, so forgetting it maps every run of the full model onto a run of the reduced one and every run of the reduced one back; the two have the same states once that variable is removed. The self-test checks it on a small card: the reduced explorer has exactly the states of the full one with that variable projected away (10 against 40), and with `--tlc` TLC agrees with the explorer on both the reduced and the full module. The gate also re-checks every card it reduces, and every part of a split card, from the PARSED model and not from the text the reduction scanned: a read in the collapsed set that carries or is taken over a value, that appears in any compiled guard (a `present`, `enabled`, `while`, `shown`, `states`, `lives_while` or `where`, defs inlined), or that a view instance is `of` or a write sends or is previewed by, is an `L9` failure ("is not tracked and something does"). The join export says `tracked: false` on such a read, and keeps `observed_by` as written. Planted: a read a `FieldRow` depends on, forced into the set, and a collapsed read an Action needs to be present (L9 then reports it never present); and one accepted case, where the reduced and full state counts match and a read a line depends on is kept.

**A re-read of a read nothing draws is not a re-read (L3).** §5.1's three outcomes ask the unknown branch to `ask:` a read again so the screen re-reads what it may have written. If every read that branch asks is one of these (nothing in the card draws or guards on it), the re-read tells the person nothing, so it does not count: the same `on_fail` must also `set:` a local that a line of the view (a non-Action instance's `present`, `shown`, `while` or `states`) shows, the "not known" or "not confirmed" line. The failure reads "re-reads only `r`, which nothing on the screen draws". Planted both ways: a ghost read re-read alone is red, a ghost read re-read with a local no line shows is red, and the same with a local a line shows is accepted. This is a ruling on L3's wording, not a result of the reduction; the reduction only makes the case decidable.

What is reduced shows in the state count only: a read nothing observes is a constant `idle` slot in the TLA module and has no answer action.

### 7.4 A carried value only a drawn line reads

A read's carries multiply the search too, and some only decide what a line draws: CSD-005's `contacts.flagged` picks which small lines a row carries, and nothing the person can do depends on it. The explorer does not STORE such a value, when nothing in `csd:inputs`, `csd:view` or `csd:acts` names it but these: the `present:` of a drawn line (a view instance that is no control, so no Action, Field, Choice or ConfirmSheet, and has no effect of its own) and its own read's `where:`, directly or through a def only those use. An act's guard, a Field's or a Choice's, an `enabled`, a sheet's `while`, a `states:`, a `shown:`, a `lives_while`, `terminal`, another read's `where`, a Metric's `sent:`, a write's `observed_by:` and prose in those three blocks each make it part of the flow (`Model.display_facets`, `facet_mentioned`; it over-reads on purpose, and CSD/3's prose blocks are not read).

What the explorer does. A read that carries such a value (a display-only facet) is answered once per value of its other carries, with the facets of the first answer that has those values; that state stands for itself with every value of the facets the read's `where:` allows beside its other carries. Each of those states is checked against every law, counted and, where it is a dead end, counted as one, so the gate's verdict, the state count, the dead ends and the TLA module are those of the whole model; only the states kept in memory are fewer. The bound (`MAX_STATES`, 3,000,000) applies twice: to the states the explorer stores, and to the whole count. The second is TLC's bound: TLC is not reduced, it stores every state, and `csd5 (TLC)` takes as long as the whole count makes it, so a card over 3,000,000 states fails exactly as it did before this section, whatever it stores. The gate prints both: `CSD-005 contacts: 2,818,380 states (… stored)`. A law broken in a state only a facet value reaches is reported with the stored state's steps, the last answer of that read giving the values it holds there, which is a run of the whole model.

Why it is exact. A facet is set only by an answer of its read and forgotten only by an `ask:` or a `drop:` of it (the read is then not answered, and a facet of a read that is not answered is `-`). No transition guard, effect, normalisation (`lives_while`, a sheet's `while`), leaving Action or `terminal:` reads it, so every value of it has the same successors, with the facets carried along, the same normalisation and the same dead-end verdict. Where the read is answered, the run to a stored state passes through its last answer, and that answer could have given any facet value the `where:` allows beside the same other carries, with nothing after it reading or setting them. So the reachable states are exactly the stored states, each with every allowed value of its facets, and breadth first visits them at the same depth. The gate re-checks every card it reduces, and every part of a split card, from the PARSED model and not from the text the scan read: a facet that any compiled guard but a drawn line's `present:` and its own read's `where:` names (defs inlined), or that is a Metric's `sent:` or a write's `observed_by:`, is a `Facets` failure ("is explored apart from the flow ... and ... names it"). Planted in the self-test: on a small card, the states are exactly the full model's with every facet value stored; a line drawn from a read that is idle, present only for a facet value no stored state holds, is found (L3) with steps that replay on the full explorer; an act guard that reads the facet makes it flow again, with the same state count; a carried value an act reads, forced into the set, and again with the text scan blinded, is refused; and a card whose whole count is over the bound while what it stores is under it is refused. With `--tlc`, TLC's count of the small card's module is the explorer's, with the facets stored and not.

`--where CSD-NNN` explores a card once and prints where its states go: for each group of inputs (each context key, each local, each read with its carries, each preview, each write in flight and the open sheet) how much it multiplies the count, its own number of values, and the states left, and of those stored, when it is projected out; then each read's display-only facets on their own. It is exact (each stored state weighted by the facet values it stands for; the self-test holds every row against a projection of every state of its small card), and it reads only the card. A group that is independent of the rest multiplies the count by its own values; less, and the rest decides it in part.

## 8. What adoption found on its first card

CSD-070 Commons is where one cohort member raises a brake on a pending commons
act and the cohort's m-of-n lifts it. Every write on it is signed on the owner's
behalf and replicates to every peer. Each widens beyond `self`, so each is
confirmed. CC's table does give the objection row a withdraw by its author, so
the card draws no "cannot be taken back".

**0.6 is rebuilding this surface.** CIRISServer 0.6 removed 0.5's commons
objections, ballots and dismissals, and is rebuilding them for 0.6.0 as
CIRISServer#919 (Eric, 2026-12-02: moderation, including room governance, is in
0.6.0). The card's `where:` clauses and branches cite 0.5 server source. They are
re-read against the rebuilt routes before the card counts for 0.6. CC rc23 also
changes the rule: an objection lifts a duty holder's act by a strict majority in
the `moderation_overturn` window, with no dismissal, so the dismissal branch and
its dry run (the L7 rows below) are 0.5 only (CSD-070, note under its stage). Writing its three
blocks, and reading the server source the `where:` clauses cite, found:

| law | what the screen did | status |
|---|---|---|
| L7 | A co-signed dismissal did not echo the dry run's envelope, which the server has required since CIRISServer#402; the node refuses it `stamped_envelope_required` | fixed; read from source, not run on a node |
| L11 | The grounds, cohort key and action could be edited after the dry run; the submit sent the current values under the old hash | fixed |
| L3 | A failed re-read or failed write left the previous standing drawn in full under an error line | fixed |
| L4 | A refused standing drew a raise price and a floor of `0` that the node did not send | fixed |
| L1 | Tags inside the per-objection card are not keyed by objection id | Compose cards keyed; tags wait for the rename |
| L5 | Six Actions can be disabled and draw no reason | counted in the baseline |
| L7 | A dismissal with no co-signer: the node ignores the echoed envelope and stamps again, so the row that lands has another instant, id and hash than the dry run showed. Nothing false is sent and the result card draws the hash that landed; the two hashes differ | open: CIRISServer is asked to honour the echoed envelope on every path (`evidence/blocked_upstream.tsv`) |

The card's §5 lists what is still not asserted.

## 9. Ownership, and what is asked of other repos

* **CIRISConstitution owns the registry** as `manifests/ui_primitives.json`
  (since 2026-11-11), as it owns the namespace registry and the topology
  vocabulary. This repo pins it by sha256 (`packaging/csd5/PIN.tsv`), and pins
  `manifests/transitions.json` in `packaging/model/`, so a card's `confirm:` is
  compared with the cell. The standard's prose is still only here. Two things in
  that manifest a screen must not turn into copy: 31 of its `undo` cells are marked `gap`, which means
  nobody has written the way back down, not that there is none, so a screen
  draws no "cannot be undone" from one; and the halt
  (`accord:invoke:constitutional:{halt_id}`, attest) is `confirm: true` there,
  so a card that draws a halt puts a sheet in front of it unless CC changes the
  cell.
* **The 22's owners (CEWPOS)** are asked about three things the first card
  raised: `idle` and `refused` as StateBlock states; a state for "the node
  answered that this is not governed", which CSD-070 draws as `populated`
  today; and B23 `Document` and B24 `Media`.
* **Six surface ids are shared by more than one card** (`health_reputation`,
  `contacts`, `files`, `nodes`, `identity_management`, `layer_family`). The
  grammar needs a surface id to name one card's screen; each pair is either one
  card twice or two screens that need two ids. Decided card by card at adoption.
* **CIRISAgent and CEWPOS** drive this client's tags. A card's rename lands
  with its `was:` list, and nothing is renamed ahead of the card that owns it.
