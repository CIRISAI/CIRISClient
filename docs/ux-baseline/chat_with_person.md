# Before: a person finds their chat with a person and sends a message

A person opens the chat they already have with one of their contacts, types a message and sends it, to the
destination `chat_with_person` (`testing/gate/case_overlays/destinations/chat_with_person.yaml`).

- **Run:** CIRISClient run 49232342526, 2026-12-14, spec `ux_before_chat`, `capture: clips`, pace one second a step.
- **Versions:** client 0.6.11 (branch `ux/before-chat-and-group` at `e18aaeff`), ciris-server v0.6.13, CIRISHarness v0.9.0.
- **Result:** the destination held on Linux and on Android; both clips verified. The Linux leg is the run's second
  attempt: on the first its build could not fetch a Gradle plugin and nothing was driven.
- **Starts from:** a device that has a CIRIS ID and is signed in, on the screen the app opens on (People). Before the
  first step the run made, over the device's own routes: a second person on a second device, each a contact of the
  other, their two-person chat with one message from that person in it ("Are we still on for Saturday?"), and the
  name "Sam Rivera" for that person.

## Numbers

| Platform | Mode | Screens | Steps | The person takes | Of which navigation | The app takes | Answers | Clip | Frames |
|---|---|---|---|---|---|---|---|---|---|
| Linux | device only | 2 | 8 | 3 | 0 | 2 | 3 | 7.8 s | 39 |
| Android | device only | 2 | 8 | 3 | 0 | 2 | 3 | 5.6 s | 14 |

The screens are People and the chat. The steps themselves took 0.1 s on Linux and 0.2 s on Android; the rest of
each clip is the pace.

## What the person does

1. **People** (where the app opens): presses "Open chat" on the person's row (1 press).
2. **The chat:** types the message (1) and presses "Send" (1).

The app reads the contacts when People opens and the chat when it opens (2 steps), and the device's server answers
three times: the contacts, the chat, and the chat again after the send.

There is no navigation step because a device with no agent opens on People, and a chat with a person opens from
that person's row there.

## What the clips show

- The first frames are People, with one row: "Sam Rivera", "Conversation open", and "Open chat".
- The chat, titled "Sam Rivera" with "You and Sam Rivera" under it, and the message from them.
- The typed words in the box, "Yes. See you at ten.", with "Send" enabled.
- On Android the chat has no circle bar at the bottom, and the button reads "Sending…" for a moment after the
  press.
- The last frames are the chat with both messages, the person's own under "You", and the box empty.

Stills at three of those moments: `people`, `chat_open`, `sent`.

## What the devices held afterwards

- The person's device listed the message in that chat, with the words typed, as a live message.
- The other person's device listed it too, with the same words. That is read after the task, over the API.

## On a phone with the agent set up

- **Run:** recorded on the owner's Mac with the local iOS leg (`docs/local-ios.md`), not on a GitHub runner,
  2026-12-14: `python3 -m testing.gate.local_ios ux_before_chat --capture clips --server v0.6.13 --model mock:llm`.
- **Device:** the iOS simulator `CIRIS-gate-iPhone`, iOS 26.4, built with Xcode 26.4. The app embeds CIRISAgent
  `aca4b63a` and its ciris-server 0.6.13; the run's server, the other person's, is v0.6.13.
- **Model:** the agent's MOCK model (`mock:llm`, `CIRIS_MOCK_LLM=true` at launch). The agent is set up and answers,
  but no real model was asked anything.
- **Versions:** client 0.6.12 (branch `testing/local-ios`), CIRISHarness v0.10.0.
- **Starts from:** the first run to `new_id_with_agent`, unfilmed. The app picked a provider with a key, because the
  app reported `onDeviceModel: true` and the host's `facts` part passed that on. It then typed the mock key, set up
  the agent and anchored it. After that, the same seed as above.

| Platform | Mode | Screens | Steps | The person takes | Of which navigation | The app takes | Answers | Clip | Frames |
|---|---|---|---|---|---|---|---|---|---|
| iOS (simulator) | with the agent | 3 | 9 | 4 | 1 | 2 | 3 | 5.0 s | 106 |

The person's four steps:

1. The People tab (`tab_people`), the one navigation press. The app opens on the agent's chat (Interact) in
   "Just me", Chats tab.
2. "Open chat" on Sam Rivera's row.
3. Typing the message.
4. "Send".

The People tab opens Contacts at once. The plan used to add a second navigation press on a phone, the Contacts row
(`nav_epistemic_contacts`), so `docs/ux-baseline/predicted.md` said 5 steps with 2 navigation. The app does not
list a single card first on any layout: `openTab` opens a tab's only card. The first drive of this task failed on
that planned press, with Contacts already drawn, and `nav_map.hops_from` no longer adds it.

The clip was verified by ffmpeg (5.0 s, 106 frames, a window of 8.8 s). Its frames show:

- the first frame: "Just me", the Chats tab, Interact with "Welcome to Ally";
- People;
- the chat with Sam Rivera and his message, the draft "Yes. See you at ten." and "Sending…".

On the release: `chat_with_person-ios-agent.mp4`, `.clip.json`, `.cuts.json`, `.run-record.json` (the journey's
record) and `.local-host.json` (the Mac, Xcode, simulator and engine it was made on).

## Files

On the release `ux-baseline-0.6.11`, for `<platform>` in `linux`, `android`:
`chat_with_person-<platform>.mp4`, `chat_with_person-<platform>.clip.json` (the verification),
`chat_with_person-<platform>.cuts.json` (the time of every step), `chat_with_person-<platform>.run-record.json`
(the plan, the steps as driven, what each device held), and the stills `chat_with_person-<platform>.<still>.png`.

In the run's own artifacts, until they expire: the clip is `task/app.mp4` in `harness-clips-<platform>`, beside the
clip of that run's first run (`app.mp4`); the stills, the cut list and the record are under `task/` in
`harness-capture-<platform>`.

## Not in this recording

- macOS and Windows.
- A desktop with an agent. It opens on the agent's chat in "Just me", so the plan there has one navigation press
  (the People tab). Planned, not driven. A phone with the agent is in the section above.
- Starting a chat with someone for the first time, which meets a confirm sheet, and adding the contact. Both were
  made over the API before the first step.
- Any other way to the same chat, such as looking under the Chats tab first. The plan is the shortest path the
  cards give from where the app opens.
- That the other person saw the message. A device lists messages and keeps no read receipt.
- A person's time. The run presses as soon as a control is drawn and holds one second after each press.
- The run does not ask the app for one thing the card's model draws: the byte counter under a draft. The app draws
  it only past half the size limit (code gap `counter-past-half-ceiling`, CSD-091).
- An earlier run of the same task (49223132071) held on both platforms and is not kept: on Linux its clip opened
  with the row reading "Someone you haven't named yet", because the name arrived after the row was drawn.
