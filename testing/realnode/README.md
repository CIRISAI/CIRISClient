# Rounds on real nodes

Desktop apps in test mode on real `ciris-server` nodes, joined only to each other on one computer. They found and proved the
problems of 0.7.0 to 0.7.7 that stand-in servers could not show. They are a tester's tools, not gates: each prints what it saw,
and a person reads it. CI only checks that they parse (`testing/test_realnode_tools.py`). They were moved here from a scratch
folder and made general; after the move only that check has run.

## Set up

    export REALNODE_ROOT=<an empty scratch folder>   # homes, servers, logs, evidence; never a real home
    export APPJAR=<the desktop app's jar>            # inside the ciris-client wheel, ciris_client/_artifacts/
    pip install -r testing/requirements.txt          # the card runner; REALNODE_HARNESS names it if it isn't on PATH
    testing/realnode/install.sh ciris-server==0.7.7 new
    testing/realnode/case.sh basic.py first new 4620 9210

`new` is the label of the installed server, `first` names the round, 4620 is the first node port, 9210 the first test port. A label
listed in `REALNODE_OLD` (default `076`) is a server from before the router question. Needs Java 17, a screen, about 2 GB of disk
and 35% free memory for two apps. `case.sh` takes the lock (`REALNODE_LOCK`) and closes everything at the end; use it for all
rounds. Each script's first line gives its arguments. Results: `REALNODE_ROOT/evidence/<round>/` (a timeline, stills, trees).

## What each proves

| script | what |
|---|---|
| `basic.py` | first run on two apps, Ignore and undo, Accept, messages, a call each way |
| `contact_requests.py` | decline, cancel, Try again |
| `call_after_kill.py`, `call_of_three.py` | back into a call after a kill; three on a call, one leaves the room |
| `mixed_versions.py`, `update_home.py` (`APPJAR_OLD`), `home_older_build.py` | an old and a new node together; an old home opened by the new build |
| `start_over.py`, `same_name.py [back]` | Start over, then setup; is it the same person to themselves and to their contact, and how they find each other again |
| `filled_name.py`, `name_taken.py`, `erase_ids.py`, `small_window.py` | the name in setup after Start over; both confirms in a small window |
| `closes.py`, `patient_start.py`, `home_lock.py`, `slept_node.py` | no node is left or doubled; a slow start; a home already in use; a computer that slept |
| `claim_refused.py`, `second_device.py`, `confirms.py`, `chat_after_removal.py` | what a person reads and what the node then holds |
| `both_at_once.py <round> <label a> <label b> … [over]` | both press "Start chat" in one moment: one chat; a call under the other room's id is the same call. `over`: one then starts over and adds the other again |
| `second_device_early.py <round> <label>[,<label of the new device>] … [dead] [hold [sheet]]` | a new device taps a contact before its chats have come: nobody is invited, and the old chat opens. `dead`: a left-over invitation is there too. `hold`: the first device is frozen in the half second before the chats. `sheet`: it comes back only when a tap has opened the start sheet; the chat must open in its place |
| `first_message.py`, `big_chat_make.py`, `big_chat_app.py`, `slow_lists.py`, `slow_field.py` | times after a restart, in long chats, and on a slow node |
| `wheel_check.py` | macOS: a server wheel, compared from outside, installed, run once |
| `assistant.sh fresh`, `assistant.sh again` | macOS: the AI assistant's desktop start, twice, and an older home with a newer build |
| `verify_keychain_test.sh` | macOS: CIRISVerify's own tests on the real keychain |
| `routerlist.py`, `router_allow.py <label>` | what the router maps (reads only); setup held at the router question for a person |

Shared: `rig.py`, `legs.py`, `pair_up.py`, `calls.py`, `cycle.py`, `naming.py`, `proxy.py`, `way_back_steps.py`, `assistant.py`,
`keychain_names.sh`, `java/`.

## Never

- **Never press "Allow" at the router question, and never send `enabled: true`.** It asks the owner's real router for a port.
  `router_allow.py` stops there; the owner presses, or nobody.
- **Never answer a question of macOS** (keychain, network, files). Leave it, end the round, tell the owner. An "Always Allow" also
  makes that Mac useless for the keychain tests.
- **Never a canonical or production node.** Every node starts with `--bootstrap` set to a neighbour or `none`; the assistant runs
  in a sandbox that reaches this computer only.
- **Never a real home, account or credential.** Names are made up; the password is made per scratch folder.
- **Never change key names inside the server library.** A home made that way can't be opened again.
- Don't commit what these write: homes, logs, router lists and keychain names belong to the owner of the computer.

## Traces they leave

On a Mac each node and person adds keys to the login keychain, and each home adds its own app settings. Nothing removes them.
`keychain_names.sh before` and `after` list the names, so that the owner can decide. A locked screen adds about 44 s to every start
of the assistant.
