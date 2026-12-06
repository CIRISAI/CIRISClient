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
