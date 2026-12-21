# Phase 2, batch A: fourteen cards drafted to CSD/5, not yet integrated

`batch-a.patch` holds the first part of the CSD/5 uplift tracked in CIRISClient#602. It applies on
`35d753b`. It is kept here as a patch, not applied, because it has not passed the steps that put a card in
the tree: an independent review and the full gate. The cards under `FSD/CSD/` are unchanged until someone
applies it.

## What is in it

There are fourteen cards, each with `csd:inputs`, `csd:view` and `csd:acts` written by an author agent and
its generated `formal/csd5/` module. On `35d753b` with the patch applied, every one passes the one-card gate
(`python3 packaging/check_csd5.py FSD/CSD/<card>.md`), and `check_csd_code_gaps.py` and
`check_csd_model.py` pass:

| card | states walked | gaps |
|---|---|---|
| CSD-002 environment | 2,508 | 29 |
| CSD-004 capacity attestations | 8 | 12 |
| CSD-011 sessions | 50 | 21 |
| CSD-013 tickets | 48,250 | 23 |
| CSD-014 tools | 225 | 15 |
| CSD-015 skills | 4,984 | 27 |
| CSD-016 services | 17 | 12 |
| CSD-020 adapters | 68,592 (4 parts) | 55 |
| CSD-022 agent settings | 2,377 (3 parts) | 29 |
| CSD-024 runtime | 53 | 18 |
| CSD-025 system | 30,326 | 25 |
| CSD-026 client interface | 20 | 15 |
| CSD-027 memory | 76,230 | 3 |
| CSD-044 health and reputation | 7 | 5 |

There is also a fifteenth, CSD-092: about 90 lines of prose and no blocks. Its author stopped early, and it
is listed in batch B as a redo.

Together the gaps raise the tree's open `csd:code_gaps` from 368 on 47 cards to 592 on 61. Each gap is a
place where the card, read against CIRISAgent 3.0.13 and CIRISServer 0.7.5, says something the client does
not do. Each one is checked against the tree.

## How to finish it

1. `git apply docs/phase2-batch-a/batch-a.patch`, on `35d753b` or on a later tree after a rebase. A conflict
   can only be in these cards or modules.
2. Review each card independently, not by its author. Check that:
   - each input names its route, and the route exists in v0.7.5's `routes.tsv` or is gated on `edition`;
   - each act's `row` and `confirm` match the pinned model;
   - no count, signer or list of states is typed by hand where `csd:model` can cite it;
   - each gap is true (what the card says, what the code does, where).
   This has not happened for any card here.
3. Set CSD-027's `**Standard**:` line to say CSD/5, as the other thirteen do.
4. Commit, then from that clean tree:
   - `python3 packaging/check_csd5.py --write-baseline`. It may raise `unclaimed_tags` only for files a card
     names for the first time.
   - `--cases packaging/csd5/cases.json`
   - `python3 packaging/check_csd_cases.py --baseline`
   - `python3 packaging/gen_csd_roster.py`
5. Run the full gate (`python3 packaging/check_csd5.py`, about 40 minutes) and `--cases-check`, TLC on the
   fourteen modules (`--tlc <tla2tools.jar> <card>`), `gen_csd_roster.py --check` and the pytest set.
   Then amend those records into the commit.
6. Delete this directory in that commit.

## Is it worth finishing?

Yes. These are the assistant's own pages: sessions, tickets, tools, skills, services, adapters, settings,
runtime, system and memory. Before this, none of them was modelled. The expensive part, the authoring, is
done and walks clean. What is left is review and the gate. The gaps are also the most concrete list there is
of where the assistant's screens differ from what 3.0.13 serves, so they are worth having even before
review. The risk is in the review: an author agent can write a gap that is true of the tree but describes
the card wrongly. So treat the counts above as drafts until step 2 is done.
