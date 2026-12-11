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
`minor_waiting`, `not_claimed`), each a guard over the card's own inputs with what the node must hold afterwards
(`holds:`, reads the node really serves, and `unreadable:` for what nothing reads back); the reachable ends that are
none of them (`other_ends:`, each with why); the acts a card models as Actions that the app performs by itself
(`auto:`, `poll:`); the state in which a wizard hands off (`hands_off_when:`); the answers a 0.6 node gives when a run
says nothing else (`node:`); the two-device conversation for adding a device; and the cross-device assertions.
`ciris_harness.card_plan` (CIRISHarness) reads it; `python3 -m testing.gate.first_run destinations` checks it against the cards
(every destination reachable from each wizard it names, none two at once, every end named). `case_flows.py` does
not read this directory (it reads `<card>.yaml` only).
