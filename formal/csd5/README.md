# `formal/csd5/` — one TLA+ module per CSD/5 card

**GENERATED.** `python3 packaging/check_csd5.py --write-tla` writes
`<card>.tla`, `<card>.cfg` and `<card>.join.json` from the card's `csd:inputs`, `csd:view` and
`csd:acts` blocks. Edit the card, not these files: the gate regenerates each
module in memory on every run and fails if the committed one differs.

The standard is `FSD/CSD5.md`. The registry and its laws are
`packaging/csd5/ui_primitives.json`: thirteen held in every state, which a
module's invariants state, and L15, an order on the drawn screen that no module
states (the `order` member of a card's `.join.json` carries it for a runner).

## What is here

| module | card | distinct states, explorer | distinct states, TLC | invariants |
|---|---|---|---|---|
| `CSD070.tla` | CSD-070 Commons | 134,928 | 134,928 | 11 |
| `CSD005.tla` | CSD-005 People | 1,263,440 | not run yet (CI's `csd5 (TLC)`) | 6 |
| `CSD007.tla` | CSD-007 Files | 19,049 | not run yet (CI's `csd5 (TLC)`) | 10 |
| `CSD088.tla` | CSD-088 First run (the upgrade notice) | 1 | 1, no error | 0 |
| `CSD110.tla` | CSD-110 Chats (every conversation the person is in) | 80,060 | not run yet (CI's `csd5 (TLC)`) | 14 |
| `CSD149.tla` | CSD-149 The shell (the frame: five destinations, the stop) | 34 | not run yet (CI's `csd5 (TLC)`) | 3 |
| `CSD134.tla` | CSD-134 Calls | 1,300,476 | not run yet (CI's `csd5 (TLC)`) | 10 |
| `CSD006.tla` | CSD-006 Receipt (the template every item asserts) | 5 | 5, no error | 2 |
| `CSD012.tla` | CSD-012 Scheduler (what the AI assistant will do later) | 4,036 | 4,036, no error | 13 |
| `CSD037.tla` | CSD-037 My keys (My things › Devices & keys) | 3,226 | 3,226, no error | 5 |
| `CSD048.tla` | CSD-048 The transports this node carries traffic on | 13 | 13, no error | 7 |
| `CSD080.tla` | CSD-080 Startup (the screen before there is a shell) | 398 | 398, no error | 13 |
| `CSD081.tla` | CSD-081 Login (the one door, and which one it is) | 22,768 | 22,768, no error | 3 |
| `CSD084.tla` | CSD-084 Server connection (which node this client is talking to) | 594 | 594, no error | 5 |
| `CSD101.tla` | CSD-101 Household members (the roster) | 9,372 | 9,372, no error | 10 |
| `CSD109.tla` | CSD-109 Contact requests | 21,713 | 21,713, no error | 4 |
| `CSD150.tla` | CSD-150 Direct connections (setup's last question and the router switch) | 489 | not run yet (CI's `csd5 (TLC)`) | 2 |
| `CSD155.tla` | CSD-155 Notifications (this device's settings, under Me; one person's and one chat's; waking a closed phone) | 251,265 | 251,265, no error | 4 |

`CSD070.join.json` is the same card as data (`FSD/CSD5.md` §7.0): each write
with its row, its confirm, what it sends and shows and who may send it, and each
drawn instance with what it is bound to. It is for the model that joins a card to
CIRISConstitution `formal/event_lifecycle`, which CC plans and has not built.

## What has been run

* **The Python explorer** in `packaging/check_csd5.py`. It walks every
  reachable state of the card and checks every law in each one. Its count is
  the number in the table and in the module's header.
* **TLC** 2.19 (`tla2tools.jar` v1.7.4, sha256
  `936a262061c914694dfd669a543be24573c45d5aa0ff20a8b96b23d01e050e88`), on the
  committed module:

  ```
  Model checking completed. No error has been found.
  1414922 states generated, 134928 distinct states found, 0 states left on queue.
  The depth of the complete state graph search is 21.
  ```

  The explorer reads the card's blocks directly; TLC reads the module generated
  from them. The same number of distinct states from both is the cross-check.
  A different number means the generator and the explorer disagree about the
  card, and that is a defect in `check_csd5.py`, not in the card.
* **`--self-test`**, which plants 54 defects and requires each to go red,
  including one that removes the L7 invariant from a generated module and
  requires the drift check to notice. Twenty-two are registry draft 4's (where a
  row is entered, a cell read by stage, a write in flight and its Stop). It also
  plants two things that must stay green: a one-step write sent by an Action
  with no sheet, and a small draft-4 card as written.
* **`--self-test --tlc`**, five more. Four modules are generated from the card
  with one defect planted each, and TLC must name an invariant of the broken
  law as violated:

  | planted | TLC must report |
  |---|---|
  | the grounds can be edited while the dry run stays held | an `Inv_L11_` invariant |
  | the dismissal can be submitted with no dry run held | an `Inv_L7_` invariant |
  | the grounds are off screen when the dismissal is confirmed | an `Inv_L12_` invariant |
  | `empty` and `populated` both hold | an `Inv_L2_` invariant |

  The fifth holds the clean module against a state count that is off by one
  and requires the comparison to fail.

CI runs `--self-test --tlc` and `--tlc` in the `csd5 (TLC)` job of `build.yml`
whenever something the walk reads changed (cards, these modules, the registry,
the checkers, the client's Kotlin: `packaging/ci_scope.py`), fetching the jar
by its release URL, or from the cache kept under its hash, and refusing it
unless the sha256 above matches. That job is the one place a build run walks
the cards; the tag's gates (`packaging/gates.sh`) run the walk without TLC.

## Run it

```
python3 packaging/check_csd5.py --tlc tla2tools.jar
```

or TLC alone:

```
java -cp tla2tools.jar tlc2.TLC -workers auto -metadir /tmp/tlc -config CSD070.cfg CSD070.tla
```

TLA+ tools 1.7.4, the version CIRISConstitution's `formal/` uses. The `.cfg`
sets `CHECK_DEADLOCK FALSE`: leaving the screen is a terminal state, not a
defect. `--tlc` runs TLC in a temporary copy, so no `states/` directory is left
here.

## How the module is laid out

* One variable, `st`, a record of strings. Field prefixes say what a field is:
  `x_` context, `l_` a local value, `w_` a write in flight (idle, pending,
  failed, done), `r_` a read's outcome, `c_` what an answer
  carries, `p_` a preview, `q_` an input as it stood when an answer was taken
  over it, and `sheet`.
* One action per thing that can happen: `Edit_<field>`, `Pick_<choice>`,
  `Press_<act>`, `Answer_<read>`, `Confirm_<sheet>`, `Cancel_<sheet>`, and
  `Outcome_<write>` for the node ending a write in flight.
* One invariant per law instance, named `Inv_<law>_<instance>_<what>`. L2, L3,
  L4, L7, L11, L12 and L13 (a Stop is present only while its write is pending)
  have per-state invariants. L1, L5, L6, L8, L9 and L10 are
  checked on the card's structure or need the whole reachable set and have
  none; the explorer checks them.

## What the model does not say

`FSD/CSD5.md` §6. In short: no time, one element per collection, a text is
blank or filled, nothing about the Kotlin beyond the tags it shares with the
card, and nothing about whether a write's `confirm:` is the cell CC's manifest
holds.

## Relation to CIRISConstitution `formal/`

CC's `formal/event_lifecycle` proves `preview_is_execution`,
`confirm_is_lookup` and `exit_is_one_step` over the rows a node holds. L7 and
L6 here are the same properties stated over what a screen draws and sends, and
L12 is the screen's half of `answer.shown_digest`. The two are not composed:
nothing checks that this module's `issue` is that kernel's rewrite, or that a
card's `confirm:` is the manifest's cell. That is part of what moving the
standard to CC is for.
