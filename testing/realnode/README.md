# Rounds on real nodes

Desktop apps in test mode on real `ciris-server` nodes, joined only to each other on one computer. They found and proved the
problems of 0.7.0 to 0.7.7 that stand-in servers could not show. They are a tester's tools, not gates: each prints what it saw,
and a person reads it. CI only checks that they parse (`testing/test_realnode_tools.py`), with one exception: `card_cases.py` judges
itself, and `.github/workflows/card-cases.yml` runs it every night on a new home, a filled home and a device with the AI assistant.
They were moved here from a scratch folder and made general; since the move `card_cases.py`, `filled_home.py`, `answers.py`,
`second_device_early.py` and `both_at_once.py` have run here, the others only had that check.

## Set up

    export REALNODE_ROOT=<an empty scratch folder>   # homes, servers, logs, evidence; never a real home
    export APPJAR=<the desktop app's jar>            # inside the ciris-client wheel, ciris_client/_artifacts/
    pip install -r testing/requirements.txt          # the card runner; REALNODE_HARNESS names it if it isn't on PATH
    testing/realnode/install.sh ciris-server==0.7.7 new
    testing/realnode/case.sh basic.py first new 4620 9210

`new` is the label of the installed server, `first` names the round, 4620 is the first node port, 9210 the first test port. A label
listed in `REALNODE_OLD` (default `076`) is a server from before the router question. Needs Java 17, a screen, about 2 GB of disk
and 35% free memory for two apps. `case.sh` takes the lock (`REALNODE_LOCK`) and closes everything at the end; use it for all
rounds. To run two rounds at once, give the second a lock and a folder of its own (`REALNODE_LOCK`, `RUNROOT`) and other ports: each
closes only what is under its own folder. Each script's first line gives its arguments. Results: `REALNODE_ROOT/evidence/<round>/` (a timeline, stills, trees).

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
| `card_cases.py <round> <label> <port> <app port> [filled] [CSD-NNN[:case] …]` | every case a card itself says enough about (`testing/gate/case_flows.py`): one route answered the way the case says, everything else the node's own; what the app then draws, against the card. Default: every CSD/5 card, a good hour. After the others come the pages that are there only over an answer of the run's own, then the sign-in screen and Server connection (each of their cases signs in for real and out again through the app), then the page a start passes through (each of its cases closes the app and starts it; one that takes ten minutes runs only by its name). `filled`: on a home with things in it. A label that starts with `agent`: on a device with the AI assistant |
| `answers.py <round> <label> <port> <app port> [filled]` | what the server really answers on every route a card reads, for whoever writes a card or an overlay |
| `filled_home.py <round> <label> <port> <app port>` | makes that home: a contact, a chat with messages, a group, a note, files, a request each way, two invitations (`testing/gate/case_overlays/given.yaml` lists them), over the nodes' own routes, and keeps it packed, so that each run starts from the same one |
| `first_message.py`, `big_chat_make.py`, `big_chat_app.py`, `slow_lists.py`, `slow_field.py` | times after a restart, in long chats, and on a slow node |
| `block_and_flag.py` | nodes alone, server 0.7.9: whose an invitation is and when that is proven, a no and a new invitation, a moderator's flag seen by the others, a block inside a shared group and one before it |
| `app_blocks.py` | nodes for `BlockOnRealNodesTest`: the app's own page, view models and client block a person in a group, hide what they wrote, offer Unblock and show it again |
| `sign_in_ways.py` | one node for `WaysToSignInOnARealNodeTest`: the app's own card of the ways to sign in, its view model and client, on two made-up sign-ins: remove, the last way, a password, ending the other sign-ins and everybody's, each looked at from a second session |
| `member_known.py` | nodes alone: how long until a member of a group is known to the others, with and without names, with a block made before, and by who came first |
| `first_after_start.py` | nodes alone: the first message to a device that has just started, 1, 3, 6 and 10 s after its start; seconds until it is there |
| `film_call.py` | two apps on one Mac in a video call, a film as both cameras: pictures a second, delay, the climb to 4K, sound, CPU and memory (CSD-134 §2.9; H.264 by Apple's encoder only with the test's switch) |
| `slow_line.py` | a relay between two nodes that makes their line slow, without administrator rights; `--self-test` |
| `slow_call.py` | a video call over that line, a new call for each rate: second by second what the node asks for, what is sent, at what size, the sound and how late it is; the sums at the end (CSD-134 §2.9) |
| `ring_after_restart.py` | nodes alone: a person with two devices, one of them off when the call comes and back while it rings |
| `call_again.py` | nodes alone: the caller hangs up and calls again 2.0 to 2.9 s later, ten times; a new call each time, both in it, nobody alone in the old one |
| `phone_look.py` | the desktop app in a window as large as a phone, a picture after every press: a group, a message's menu, block, Blocked people, a flag, a device just added |
| `update_stay.py` (`APPJAR_OLD`) | the app's update on one home and one server: who has to sign in again, what the app says about it, and what is still there |
| `own_device.py` | a first run on an empty home, sign out and in again with "stay signed in" asked for, and a second device that joins in its app |
| `ios_pages.py`, `ios_calls.py` | the app in the iOS simulator (`docs/local-ios.md`, "Every main page opens"): every page once; a chat opened five times and three calls. After each press: is the app still there? |
| `mixed_ring.py`, `mixed_group.py` | nodes alone, two versions: a call to a person with two devices, with a no on one of them; a group of three, a flag and a block |
| `wheel_check.py` | macOS: a server wheel, compared from outside, installed, run once |
| `assistant.sh fresh`, `assistant.sh again` | macOS: the AI assistant's desktop start, twice, and an older home with a newer build |
| `verify_keychain_test.sh` | macOS: CIRISVerify's own tests on the real keychain |
| `routerlist.py`, `router_allow.py <label>` | what the router maps (reads only); setup held at the router question for a person |

Shared: `rig.py`, `legs.py`, `pair_up.py`, `calls.py`, `cycle.py`, `naming.py`, `proxy.py`, `way_back_steps.py`, `assistant.py`,
`keychain_names.sh`, `java/`.

## With the AI assistant

    python3 -m venv $REALNODE_ROOT/venvagent311 && $REALNODE_ROOT/venvagent311/bin/pip install ciris-agent==3.1.1
    RUNROOT=runagent REALNODE_LOCK=/tmp/realnode-agent.lock testing/realnode/case.sh card_cases.py agent1 agent311 9800 9890 CSD-021

The assistant brings its own server; it runs as its own command does, with its built-in stand-in for an AI model (`--mock-llm`), in
a folder of its own. **The round first cuts itself off from every network** (Linux: a network of its own with only the loopback;
`rig.closed_room`), and ends before it starts anything if it can still reach beyond this computer: the assistant would otherwise
call home. It holds the fixed ports 4242, 4243 and 8080, inside that closed room, so it stands in nobody's way.

## Never

- **Never press "Allow" at the router question, and never send `enabled: true`.** It asks the owner's real router for a port.
  `router_allow.py` stops there; the owner presses, or nobody.
- **Never answer a question of macOS** (keychain, network, files). Leave it, end the round, tell the owner. An "Always Allow" also
  makes that Mac useless for the keychain tests.
- **Never a canonical or production node.** Every node starts with `--bootstrap` set to a neighbour or `none`; the assistant runs
  in a sandbox or a closed room that reaches this computer only.
- **Never a real home, account or credential.** Names are made up; the password is made per scratch folder.
- **Never change key names inside the server library.** A home made that way can't be opened again.
- Don't commit what these write: homes, logs, router lists and keychain names belong to the owner of the computer.

## Traces they leave

On a Mac each node and person adds keys to the login keychain, and each home adds its own app settings. Nothing removes them.
`keychain_names.sh before` and `after` list the names, so that the owner can decide. A locked screen adds about 44 s to every start
of the assistant.
