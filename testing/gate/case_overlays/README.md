# Case overlays: what a card would have to say for its cases to run

`testing/gate/case_flows.py` derives a test from a card. Where the card does not
say enough, the case is `underivable` and names the missing member. An overlay
here supplies those members for ONE card so the prototype can run the case
anyway, and every result line that needed the overlay says which member it
supplied. An overlay is a proposal, not a source: when CSD/5 takes the members
(`answers:`, `asked:`, `refused:`, `example:`), they move into the card and the
overlay is deleted. `check_csd5.py` never reads this directory.

* `blocks:` whole `csd:` blocks, for a card that is not a CSD/5 card yet (none today; CSD-008 was the
  example until it became a CSD/5 card).
* `merge:` members merged into the card's own blocks (CSD-005, CSD-008).
* `given:` which thing of the home makes a name of the card true (below).
* `tags:` what the app draws an instance as today, where the card's own `was:` cannot say it.
* `opened_by:` for a card that is a part of its page and that another card's control opens.
* `about:` what a name of the card's own `context:` is in a run (`circle: community`).

## Writing one

    python3 -m testing.gate.case_flows --owed --have all CSD-005               # every case that still can't run, and what it lacks
    python3 -m testing.gate.case_flows --owed --have all --with-agent CSD-021  # the same, on a device with the AI assistant

```yaml
given:                                          # the card's own name -> a thing of given.yaml
  contact: contact                              # `per: contact`: there is such a row
  /v1/contacts/{key_id}: contact                # a route with an object in it: there is such an object
tags:                                           # only where a shared building block makes the tag: a card's `was:` needs a Kotlin
  receipt: ["btn_receipt_$keyId"]               # file of its own that holds it, and comes first
  join: {"true": [toggle_announce]}             # a Choice the app draws otherwise: what is pressed for a value of it, here a switch
  holder: {picked: {from: dd_holder, press: ["mi_holder_.+"]}}     # and here a row of the menu that `from` opens
merge:
  inputs:
    reads:
      contacts:
        only_with: agent                        # only for a route of the AI assistant (this one is the node's: leave it out)
        asked: [refresh]                        # which act asks it, where the module picks a wrong one; `open`: opening the page. An act
                                                # named here may also drop the read, where the page then asks it again by itself
        also: ["GET /v1/contacts/connect-requests"]   # another request the card folds into this read, in its own words
        answers:
          populated: {real: contact, carries: {refused: false, rows: true}}     # the node's own answer, on a home that holds one
          empty:     {absent: contact, carries: {refused: false, rows: false}}  # its own answer, on a home that holds none
          refused:   {status: 403, keyed_on: reason_id, reasons: [contacts.owner_only], carries: {refused: true, rows: false}}
          held:      {route: "GET /v1/contacts/connect-requests", status: 200, body: {...}, carries: {held: true}}   # said for one of `also:`
        failed: all                             # only where the page falls back to the `also:` requests: then none of them is answered
        needs: request_in                       # only where the page asks it on a home that holds such a thing and on no other
        own: {offered: true}                    # what the node of a run says by itself, where nothing in the home decides it
        unseen: "Manage nodes opens it only over the answer the page is about"   # this page is never up over an answer a case could give
      here_only:
        here: "the app reads its own record as the page opens"   # a `via: local` read: only its answer is run, nothing is answered for
    writes:
      remove:
        refused: {status: 409, keyed_on: reason_id, reasons: [contacts.not_yours]}
        then_press: [btn_contacts_remove_confirm]   # the app still asks where the card has one press; name the gap that says so
        sent_by: opener                         # the other way round: the card asks first and the app sends at once; name the gap
        needs: request_sent                     # its control is drawn only where the home holds such a thing; its row is the one pressed
        first: [device_open]                    # acts pressed for real before anything is armed, when the control is not there yet
        never: "it erases this device"          # no run lets it through to the node, whatever is armed; a `via: local` one is not run
        comes_by: "GET /v1/auth/oauth/handoff"  # its answer comes over another request, which the card names (a sign-in in the browser)
        takes: 210                              # how many seconds the app goes on asking before it says that no answer came
        after: mint                             # the app sends it by itself once `mint` was answered `done:`: the press is mint's, and the
                                                # proxy says yes to every write before and after the one the case is about
        once: propose                           # its own control can be pressed only once `propose` was answered `done:`: that one goes first
        here: "to the address the app is set to"   # a `via: local` write the run may really press: only its `done` is run
        done: {status: 200, body: {...}}        # what the server says for `done`, said by the proxy, where a run can't have the node's own yes
        route: "POST /v1/system/runtime/pause"  # where several members share one `via:` with a name in it
    local:
      add_key: {example: "..."}                 # a value the real node takes
      group_key: {filled_by: group}             # on a home that holds one, the way in has filled the field already
      pin: {untyped: "a touch policy needs none"}   # the write goes without it, and no run types it
opened_by: {press: [btn_contact_code_open], close: [btn_contact_code_close]}   # the presses that open this part of the page
words: {status: {idle: DISCONNECTED, error: ERROR}}     # a StateBlock whose one old tag says its state as a text: the text per state
never: {"GET /v1/auth/oauth/google/login": "it leads to a provider's own page"}   # a route no run lets through, whatever is armed
leads_to: {finish: [ManageNodes]}               # an act by which the app itself leaves the page, and where it goes: such a case is run too
by_itself: [roster_full]                        # what the card models as an act and the app does by itself: no control is looked for
shares_tag: {prep: {runtime: [loading_known]}}  # in this state the page draws the tag for something else: that it is there says nothing then
```

- **The node's own answer first** (`real:`, `absent:`). A written body (`status:`, `body:`) is for what a healthy home can't be
  brought to say: a refusal, an empty list a home always fills, an older server. Its shape is read off the server's source, and a
  comment names the file and the line.
- `carries:` gives every carried value of the read that a guard of the card names; one left out is judged by nobody.
- `only_with: agent`, on a read or a write, says that only a device with the AI assistant serves the route: all its cases, "no answer"
  and "still loading" too, are then run there. Without it a case is run in the first round that can run it, and a device without the
  assistant answers 404 or never asks.
- `keyed_on:` is the member of the answer that holds the reason id (`detail.reason_id` where it lies deeper, the rest of the answer in
  `body:`); `reasons:` the ids the server really sends there. The case then looks for the id's sentence on the screen, not only for a
  line. `keyed_on: none` is a server that says no in a sentence and sends no id: then the refusal must be drawn, and `words:` are
  looked for only where they are given.
- `by_id:` beside `reasons:` where the server says one of the ids otherwise than the rest:
  `{status: 403, keyed_on: reason_id, reasons: [a.b, c.d], by_id: {c.d: {status: 404}}}` (`status:`, `body:`, `words:`).
- **The way to a control is found from the card**: what has to be opened, picked or typed first, up to four steps. Nothing is written
  for it here. A case that says `the card shows no way to it` lacks a row (`given:`), a state (`first:`), or the card lacks an act.
- **A write whose card names kinds of answers** (`answers: [user, node]`) has a case per kind. Say when the node gives which: an
  `example:` per kind (`{user: "...", node: "..."}`), `done: {user: {real: <thing>}}`, or an answer said by the proxy per kind.
- **Whose row**: where a control stands in a row and `given:` names the thing, the run presses the row of that very thing (the home
  says its ids), not the first one on the page. A yes that the node really gives is asked for on that row and on no other.
- `then_press:` only while the gap that says so stands in the card.
- **The run's own words** in an `example:` or a `body:`: `<user>` and `<password>` of the home's owner, `<session>` (a real one),
  `<here>` (the address the app is set to). They are put in as the case runs and stand in no file.
- **A page a person sees signed out** (`signed_out: true` in `reach.yaml`): its cases come after all others, and each begins with a
  real sign-in and a sign-out through the app, so nothing an earlier case left is on the page. No other case leaves its page that way.
- **A page that is there only over an answer the node of a run does not give** (`answered:` in `reach.yaml`: the requests and what the
  node says to them). The app is started with these answers before the first case of such a page and without them after the last one; a
  case's own answer comes before them. What a page draws of them is the proxy's word: say in the file whose shape it has.
- **The page a start passes through** (`start: true` in `reach.yaml`): each of its cases closes the app, arms the answers and starts it.
  Its reads say more than others: `pending: {silent: true}` (the app asks again and again, so the wait is no answer each time),
  `failed: {status: 200, body: {...}}` (an answer it cannot use), and `with: {setup: first_run, "GET /v1/...": {status: 200, body: {...}}}`:
  what the node says to the other questions of that start, by the name of one of their `answers:`. An answer, a `pending:` and a
  `failed:` may each have a `with:` of their own. The app starts a node of its own when neither GET /v1/identity nor its health is
  answered: no case may do that, and a test reads every case for it.
- A case that takes more than five minutes is run only by its name (`CSD-080:runtime=failed`); the runner says which it left out.
- `quiet: true` on a read runs an outcome that the card says only by what is *not* drawn, and judges it with the rest of the page: what
  stood there before stands there still, and an empty page is not a right one. Without it such a case stays the card's debt.
- Nothing the card says is changed here. A card that is wrong is corrected in the card; a card and an app that disagree are a gap.

Two files here belong to no card. `given.yaml` lists what a filled home holds; `testing/realnode/filled_home.py` makes each of them
on real nodes. `reach.yaml` lists the pages that open from another page, one press deeper than the shell's own walk, the pages
before sign-in, and the one a start passes through.

## `destinations/`: where a run can be dialled TO

`destinations/first_run.yaml` holds what CSD/6 is asked to take (CIRISAI/CIRISConstitution#274, named exits and a
drivable target) for the first-run cards: the named DESTINATIONS (`new_id`, `new_id_with_agent`, `add_device`,
`not_claimed`), each a guard over the card's own inputs with what the node must hold afterwards
(`holds:`, reads the node really serves, and `unreadable:` for what nothing reads back); the reachable ends that are
none of them (`other_ends:`, each with why); the acts a card models as Actions that the app performs by itself
(`auto:`, `poll:`); the state in which a wizard hands off (`hands_off_when:`); the answers a 0.6 node gives when a run
says nothing else (`node:`); the two-device conversation for adding a device; and the cross-device assertions.
`ciris_harness.card_plan` (CIRISHarness) reads it; `python3 -m testing.gate.first_run destinations` checks it against the cards
(every destination reachable from each wizard it names, none two at once, every end named). `case_flows.py` does
not read this directory (it reads `<card>.yaml` only).

### A task across cards: `chat_with_person.yaml`, `group_member_invited.yaml`

One journey per file: a destination a signed-in app is taken to across the shell and two or three cards, the
UX refactor's acceptance tasks 3 and 4 (CIRISClient#385). Every member is the engine's (CIRISHarness
docs/reference.md, "Journeys"): `needs:`, `owned_by:`, `seed:` (made by the host's `seed` part,
`testing/gate/task_seed.py`), a destination's `path:` (`reach: <Screen>` for the shell's presses, `card:` with its
`to:` marks), `ends_on:`, `holds:` and `then:`, and in `cards:` the members `not_drawn:` and `blank_ok:`. The
manifest's `destinations` is this directory, so `ciris-harness plan <name> --mode node` prints a plan and its counts
(steps, the person's, navigation). The destinations check reads every file here and checks each file's one-card
destinations with that file's `cards:`; a journey is checked by planning it (`testing/test_journeys.py`).

`video_call.yaml` holds the two filmed scenes with a second person in them (`video_call_with_person`,
`photos_shown_in_call`). Their seed's `app:` starts that person's own app and says what it does and with which media
(`testing/gate/two_apps.py`); `docs/filming.md` is the page for people.
