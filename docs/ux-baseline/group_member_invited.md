# Before: a person adds someone to a group

A person who founded a group invites one of their contacts to it, to the destination `group_member_invited`
(`testing/gate/case_overlays/destinations/group_member_invited.yaml`). Nobody joins a group without saying yes, so
adding someone is inviting them: the task ends when the invitation is sent.

- **Run:** CIRISClient run 49226892189, 2026-12-14, spec `ux_before_group`, `capture: clips`, pace one second a step.
- **Versions:** client 0.6.11 (branch `ux/before-chat-and-group` at `e18aaeff`), ciris-server v0.6.13, CIRISHarness v0.9.0.
- **Result:** the destination held on Linux and on Android; both clips verified.
- **Starts from:** a device that has a CIRIS ID and is signed in, on the screen the app opens on (People). Before the
  first step the run made, over the device's own routes: a second person on a second device, each a contact of the
  other, their two-person chat with one message in it, the name "Sam Rivera" for that person, and a group "Book
  club" that the person founded alone.

## Numbers

| Platform | Mode | Screens | Steps | The person takes | Of which navigation | The app takes | Answers | Clip | Frames |
|---|---|---|---|---|---|---|---|---|---|
| Linux | device only | 3 | 10 | 6 | 2 | 1 | 3 | 11.6 s | 58 |
| Android | device only | 3 | 10 | 6 | 2 | 1 | 3 | 10.8 s | 26 |

The screens are People, the list of what the People tab holds, and Community members; the invitation sheet opens
over the third. The steps themselves took 0.3 s on Linux and 0.7 s on Android; the rest of each clip is the pace.

## What the person does

1. **People** (where the app opens): presses the People tab, which is already selected. The tab then lists what it
   holds in this circle: Contacts, Users, Community members, Affiliation members (1 press, navigation).
2. Presses "Community members" (1 press, navigation).
3. **Community members:** presses "Invite someone" in the group's section (1).
4. Picks the contact's row in the list that opens (1).
5. Presses "Invite" (1).
6. **The sheet** "Invite Sam Rivera to Book club?": presses "Send invitation" (1).

The app reads the groups by itself when the page opens (1 step), and the device's server answers three times: the
groups, the contacts, and the group's invitations after the send.

The person did not press a circle: a device with no agent opens in "Communities and affiliations", which is the
circle the group's members are in. From any other circle the same task is one press more.

## What the clips show

- The first frames are People, with the row "Sam Rivera" and "Open chat".
- Then the People tab's list of four rows, then Community members with "Book club", "1 member · your role:
  founder" and "Invite someone".
- The picker: the contact's row, and under it a field "or type their key". On Android the row reads "Chosen" after
  the pick and the field holds the person's key.
- The sheet, with three facts: which room, what changes, who signs.
- The last frames are Community members with the line "Sent. If their device isn't reached by (a time), send it
  again. They join only if they accept." The group still reads "1 member".

Stills at four of those moments: `members`, `picker`, `confirm`, `invited`.

## What the devices held afterwards

- The invited person's device listed the invitation, to "Book club", as an invitation to a group.
- Then the run accepted it for that person over the API, which is not part of the person's task. The inviter's
  device then listed two members, the invited person as a member.

## On a phone with the agent set up

- **Run:** recorded on the owner's Mac with the local iOS leg (`docs/local-ios.md`), not on a GitHub runner,
  2026-12-14: `python3 -m testing.gate.local_ios ux_before_group --capture clips --server v0.6.13 --model mock:llm`.
- **Device:** the iOS simulator `CIRIS-gate-iPhone`, iOS 26.4, built with Xcode 26.4. The app embeds CIRISAgent
  `aca4b63a` and its ciris-server 0.6.13; the run's server, the other person's, is v0.6.13.
- **Model:** the agent's MOCK model (`mock:llm`, `CIRIS_MOCK_LLM=true` at launch). The agent is set up and answers,
  but no real model was asked anything.
- **Versions:** client 0.6.12 (branch `testing/local-ios`), CIRISHarness v0.10.0.
- **Starts from:** the first run to `new_id_with_agent`, unfilmed (provider with a key, the mock key, the agent set up
  and anchored), then the same seed as above.

| Platform | Mode | Screens | Steps | The person takes | Of which navigation | The app takes | Answers | Clip | Frames |
|---|---|---|---|---|---|---|---|---|---|
| iOS (simulator) | with the agent | 5 | 12 | 8 | 4 | 1 | 3 | 10.1 s | 180 |

The four navigation presses:

1. The back arrow (`btn_nav_back`). The app opens on the agent's chat (Interact) in "Just me". On a phone a chat
   puts the circle bar away ("the circles are back the moment you leave it, by the back arrow", #186), so there is
   no circle to press until the person leaves the chat.
2. "Communities and affiliations" (`circle_global_communities`).
3. The People tab (`tab_people`).
4. "Community members" (`nav_epistemic_community_roster`).

The four steps after them are the same as above: Invite someone, the contact, Invite, and Send invitation.

The plan before this drive had 3 navigation presses and 7 steps, and the drive stopped at its first press because
no circle was drawn. `nav_map.hops_from` now puts the back arrow first on a phone, from a screen that hosts a
composer (`screenHostsComposer`: Interact and a person's chat). On a desktop the circles stay drawn, so the plan
there keeps 3 presses.

The clip was verified by ffmpeg (10.1 s, 180 frames, a window of 12.8 s). Its frames show:

- the first frame: "Just me", the Chats tab, Interact with "Welcome to Ally";
- Community members in "Communities and affiliations", with Book club, Sam Rivera "Chosen" and "Invite";
- the line "Sent. If their device isn't reached by …, send it again."

On the release: `group_member_invited-ios-agent.mp4`, `.clip.json`, `.cuts.json`, `.run-record.json` (the
journey's record) and `.local-host.json` (the Mac, Xcode, simulator and engine it was made on).

## Files

On the release `ux-baseline-0.6.11`, for `<platform>` in `linux`, `android`:
`group_member_invited-<platform>.mp4`, `group_member_invited-<platform>.clip.json` (the verification),
`group_member_invited-<platform>.cuts.json` (the time of every step),
`group_member_invited-<platform>.run-record.json` (the plan, the steps as driven, what each device held), and the
stills `group_member_invited-<platform>.<still>.png`.

In the run's own artifacts, until they expire: the clip is `task/app.mp4` in `harness-clips-<platform>`, beside the
clip of that run's first run (`app.mp4`); the stills, the cut list and the record are under `task/` in
`harness-capture-<platform>`.

## Not in this recording

- macOS and Windows.
- A desktop with an agent. It opens on the agent's chat in "Just me", so the plan there has three navigation
  presses (the circle, the tab, the row) and seven steps the person takes. Planned, not driven. A phone with the
  agent is in the section above.
- Founding the group. It was made over the API before the first step.
- The invited person's side on a screen: their device was driven over the API only.
- The invitation on the inviter's own page. A 0.6 group keeps no list of the invitations it sent, so after the
  line "Sent." nothing on the page shows that one is waiting.
- A person's time. The run presses as soon as a control is drawn and holds one second after each press.
- The run does not ask the app for two things the card's model draws: the picker and the key field while the sheet
  is open. The app of that day closed them when "Invite" was pressed (CSD-103 gap `add-control-closes-at-the-sheet`,
  closed on 2026-12-24: they stay open under the sheet now).
