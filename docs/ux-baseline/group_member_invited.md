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

- macOS, Windows and iOS.
- A device with an agent. It opens on the agent's chat in "Just me", so the plan there has three navigation
  presses (the circle, the tab, the row) and seven steps the person takes. Planned, not driven.
- Founding the group. It was made over the API before the first step.
- The invited person's side on a screen: their device was driven over the API only.
- The invitation on the inviter's own page. A 0.6 group keeps no list of the invitations it sent, so after the
  line "Sent." nothing on the page shows that one is waiting.
- A person's time. The run presses as soon as a control is drawn and holds one second after each press.
- The run does not ask the app for two things the card's model draws: the picker and the key field while the sheet
  is open. The app closes them when "Invite" is pressed (code gap `add-control-closes-at-the-sheet`, CSD-103).
