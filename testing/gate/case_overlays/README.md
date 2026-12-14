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
UX refactor's acceptance tasks 3 and 4 (CIRISClient#385). The members the engine reads (`cards:`, `node:`, a
destination's `says:`, `from:`, `ends:`, `holds:`) are written as in `first_run.yaml`, and
`card_plan.load_overlay` loads each file. Four members are this repository's, because ciris-harness 0.9.0 has no
word for them: `needs:` (the app is owned and stands where it opens), `seed:` (what the node holds first, made by
`testing/gate/task_seed.py`), a destination's `path:` (the journey: `reach: <Screen>` for the shell's presses,
`card:` with its `to:` marks) and `then:` (what follows the person's last step, over the API). Two members of
`cards:` are too: `not_drawn:` (an instance the model draws and the code does not, by the `csd:code_gaps` entry that
declares it) and `blank_ok:`. `python3 -m testing.gate.task_run plan <name>` prints a plan and its counts (steps,
the person's, navigation); `testing/gate/EXTRACTION.md` section 12 is the request to the engine, row by row.
`python3 -m testing.gate.first_run destinations` does not check these files: it checks the manifest's one.
