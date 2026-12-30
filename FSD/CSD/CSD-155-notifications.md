# CSD-155 — Notifications (what makes a sound on this device, for whom, and when it stays quiet)

**CSD**: CSD-155 · **Standard**: CSD/3 (`CSD.md`); a CSD5 draft in §2.1, walked by `check_csd5_drafts.py` · **Origin**: the owner's order of 2026-12-30, given in the CIRISServer session and passed on: "align on a notifications setting screen and build it out"; CIRISClient#759
**Reads with**: CSD-134 (Calls: the ring this page sets the sound of), CSD-091 (a chat, whose menu opens this page for that chat), CSD-005 (People, where a contact request stands and a person's page opens this page for that person), CSD-152 (blocking, which comes before every setting here), CSD-150 (the switch this page's switches copy), CSD-149 (the shell, which places the page), and CIRISServer `FSD/NOTIFICATIONS.md`
**Sources read**: CIRISServer `feat/notifications` @ `941af18dc` (`FSD/NOTIFICATIONS.md`, a draft: sections 1 to 3 and 6 to 8; nothing of it is served); this repo at v0.8.2 (`calls/RingAlerts.kt`, `calls/RingAlerts.android.kt`, `platform/ScheduledTaskNotifications*.kt`, `platform/NotificationTaps.ios.kt`, `iosApp/Info.plist`, `iosApp/iosApp.entitlements`, `androidApp/src/main/AndroidManifest.xml`)
**Flow**: unwritten. No screen draws this card, the client makes none of its calls, and no node serves them (§3)

```yaml csd:stage
stage: sketched
owner: CIRISClient
```

## 1. Mission (why)

**A person decides, in one place, what CIRIS on this device may interrupt them with:
for messages, for calls and for requests from people they don't know yet; for one
person or one chat differently; and when it stays quiet.** The owner's three points
(2026-12-30):

1. A visible notification that says "Something new in CIRIS" is right to begin with.
   It names nobody and quotes nothing.
2. Only contacts, and people you share a room with, may wake you.
3. A sound per person; ring, silent, do not disturb, and somebody who calls again
   gets through, since that may be an emergency; one design for Apple, Google and
   the open standard.

**One rule, in one place.** The device keeps the settings and decides, for each ring
and each new message, what it does here: shown or not, which sound or none,
vibration, and whether it may pass do not disturb. It says that answer (`tell`) with
the thing it announces, and the app does what it is told. No app repeats the rule,
so a phone, a computer and the AI assistant's app cannot come to differ
(CIRISServer `FSD/NOTIFICATIONS.md` §1, §3). Three things the device cannot know
stay the app's, and with them the app shows less, never more: the app is in front,
that chat is open, this device is in a call (there the banner says it and no ring
sounds, as `RingAlerts` does today).

Falsifiable:

* What a person is set to never leaves this device. Nobody learns that they are
  muted, and a caller sees an ordinary ring.
* Somebody silenced on purpose (silent, off, muted) does not get through by calling
  again. The second call within three minutes passes do not disturb, and nothing else.
* A blocked person makes nothing happen here, whatever is set (CSD-152).
* The page never says that the phone will ring when it won't: while the phone's own
  settings refuse notifications, and while a closed phone cannot be woken (step 1,
  below), it says so in a sentence.

**In four steps** (the Server's §8). Step 1 needs no push: the settings, the rule,
this page, and what is still broken of CIRISClient#676. It works while CIRIS runs;
on an iPhone that is while CIRIS is in front or in a call, because iOS stops an app
in the background. Step 2 wakes a closed phone with "Something new in CIRIS". Step 3
plays a person's own sound with the app closed. Step 4 is a real ringing screen with
the app closed (CIRISClient#458). The page says which of these this device has.

## 2. Surface (what)

No `csd:surface` block yet (CSD-108's, CSD-144's and CSD-151's precedent). The page
belongs under **Me › Notifications**, a row of its own. CSD-149 leaves a card with no
screen to place itself (CSD-149 §2.7, "A card with no screen yet"), so the placement
is **OPEN (the client lead, in CSD-149's map)**.

```yaml
# csd:surface once the screen is declared in CIRISApp.kt
surface: notifications
screen: Notifications
```

**Three doors, one page.** The general page is under Me. The same settings for one
person open from that person's page on People (CSD-005), and for one chat from the
chat's menu (CSD-091): there every row has one more choice, "Like everything else",
and that is how a setting is taken away again. Those two doors are rows on their own
cards, added when this page is built (§6, 5).

**The person's words.** "This device", never node. Calls "ring"; messages "make a
sound". "Do not disturb" is the phone's word too, so the page always says "in CIRIS"
where it means its own and names the phone's own setting where it means that.

**What is on the general page, top to bottom.**

| Row | What it sets | Field of the device's document |
|---|---|---|
| Notifications on this device | everything, on or off. Off: nothing is shown outside CIRIS, whoever and whatever else is set | `on` (a document without it counts as on) |
| what the phone allows | beside the switch, while the phone has not been asked or says no: a sentence, and the button that asks or the way to the system's settings. The switch is on unless turned off, so without this line it would say "on" on a phone that shows nothing | the system, not the document |
| Messages | ring or sound / silent / off; which sound; vibration | `messages` |
| Calls | ring / silent / off; which ring; vibration | `calls` |
| Requests from people you don't know yet, and invitations to a room | shown with a sound / shown silently / not shown | `requests` (silent unless set) |
| Do not disturb in CIRIS, now | for an hour, until tomorrow morning, until I turn it off | `dnd.now` |
| Do not disturb in CIRIS, at set times | days, from, to | `dnd.schedule`, `dnd.utc_offset_min` |
| Somebody who calls again within 3 minutes gets through | on or off | `dnd.repeat_calls` |
| People who always get through | a list | `people.<person>.always` |
| People and chats with settings of their own | a list; each opens that person's or chat's page | `people`, `rooms` |
| Also when CIRIS is closed | on or off, with who learns what (step 2); until then a sentence that a closed phone is not woken | `push.on` |

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:notifications_on
    use: display-only
    type: bool
    example: "true"
    renders: "the switch 'Notifications on this device', the first field of the document this device keeps (GET /v1/self/notifications). The document is no row: it lies in the device's sealed store and goes nowhere else"
    tag: "proposed:btn_notifications_turn_on"
  - ceg: x_private:notifications_mode
    use: display-only
    type: "enum[sound,silent,off]"
    example: "silent"
    renders: "for messages, for calls and for requests one choice each: with its sound (a call: 'Ring'), 'Silent' (shown, no sound, no vibration), 'Off' (nothing shown outside CIRIS; the chat still has it)"
    tag: "proposed:opt_notifications_mode.<what>.<mode>"
  - ceg: x_private:notifications_sound
    use: display-only
    type: string
    example: "default"
    renders: "the sound's name from the list every app carries, with a way to hear it; 'none' is vibration only. A name this app does not know plays the first of the list and is shown as that"
    tag: "proposed:opt_notifications_sound.<what>.<sound>"
  - ceg: x_private:notifications_vibrate
    use: display-only
    type: bool
    example: "true"
    renders: "'Vibrate', on a device that can; not drawn on one that cannot"
    tag: "proposed:btn_notifications_vibrate.<what>"
  - ceg: x_private:notifications_dnd_now
    use: display-only
    type: "enum[off,until,until_turned_off]"
    example: "until"
    renders: "'Do not disturb in CIRIS is on until 07:00' or '... until you turn it off', with the way to end it; three ways to begin it while it is off"
    tag: "proposed:txt_notifications_dnd_now"
  - ceg: x_private:notifications_dnd_schedule
    use: display-only
    type: unconfirmed
    example: "every day, 22:00 to 07:00, on this device's clock"
    renders: "one row per span: its days, from and to, on this device's clock. A span that ends before it begins ends the next day, and the row says 'the next day'"
    tag: "proposed:row_notifications_dnd_span.<n>"
  - ceg: x_private:notifications_repeat_calls
    use: display-only
    type: bool
    example: "true"
    renders: "'Somebody who calls again within 3 minutes gets through', with the sentence that a person you silenced does not"
    tag: "proposed:btn_notifications_repeat_calls"
  - ceg: x_private:notifications_own
    use: display-only
    type: unconfirmed
    example: "a person or a chat with a setting of its own"
    renders: "one row per person and per chat that has a setting of its own: the name, and what differs in a few words ('Silent', 'Muted until 18:00', 'Always gets through'). A press opens that person's or chat's page"
    tag: "proposed:row_notifications_own.<who>"
  - ceg: x_private:notifications_mute
    use: display-only
    type: "enum[off,until,until_turned_off]"
    example: "until"
    renders: "on a person's and a chat's page: 'Mute' for 1 hour, for 8 hours, until I turn it on again; while muted, until when, and the way to end it"
    tag: "proposed:txt_notifications_mute"
  - ceg: x_private:notifications_always
    use: display-only
    type: bool
    example: "false"
    renders: "on a person's page: 'Always gets through do not disturb in CIRIS', with the sentence that the phone's own do not disturb is above it"
    tag: "proposed:btn_notifications_always"
  - ceg: x_private:notifications_system
    use: display-only
    type: "enum[allowed,refused,not_asked]"
    example: "refused"
    renders: "beside the switch, on a phone: the switch says what this device holds (on, unless turned off), and this line says what the phone allows. Not asked yet: 'This phone hasn't been asked yet', with the button that asks. Refused: 'This phone's settings don't let CIRIS show notifications', with a way to those settings. Read from the system, never from the device's document"
    tag: "proposed:txt_notifications_system_off"
  - ceg: x_private:notifications_closed
    use: display-only
    type: "enum[not_woken,woken]"
    example: "not_woken"
    renders: "until this device can be woken (step 2): 'While CIRIS is closed, this device is not told of anything new.' On an iPhone in step 1 also: 'CIRIS has to be open.'"
    tag: "proposed:txt_notifications_closed"
```

```yaml csd:states
populated: {tag: "proposed:state_notifications", renders: "the rows of §2, as the device holds them"}
empty:     {tag: "proposed:state_notifications__empty", renders: "never: a device that serves the settings always has them, a document nobody changed included"}
loading:   {tag: "proposed:state_notifications__loading", renders: "the heading with a progress affordance and no sentence"}
error:     {tag: "proposed:state_notifications__error", renders: "'Could not read this device's notification settings', with the way to ask again; never the rows with values the app made up"}
refused:   {tag: "proposed:state_notifications__refused", renders: "the device's own words: it answered, and said no by a reason id (not the owner, no session)"}
not_on_this_node: {tag: "proposed:state_notifications__not_on_this_node", renders: "the row under Me is not drawn at all: a device that does not name `self:notifications` among its features has no such page. Reached anyway, 'This isn't available on this device yet.'"}
```

### 2.1 The general page as a function of its inputs (a CSD5 draft)

This section writes the general page as the three CSD/5 blocks of `FSD/CSD5.md`.
Nothing in `client/` draws it, the client makes none of its calls and no node serves
them (the code gap below), so it cannot be gated. The blocks are under draft fences
and `packaging/check_csd5_drafts.py` walks them. A draft has no TLA+ module and no
cases. The blocks move into gated fences when the screen is built.

**Reading the blocks.**

* **The page asks when it opens**, and draws one of five things: a progress
  affordance, that it could not read, the device's refusal, that this device has no
  such page, or the rows.
* **One switch above everything.** While it is off, the page says that nothing is
  shown outside CIRIS on this device and offers only the switch: no row below it is
  drawn as if it did something.
* **Every row saves at once**, as one write of the whole document with the revision
  that was read. While a save is out, every control is disabled and says "Saving".
  Saved: the device's answer is the document, and the page draws it. Refused: the
  page says it was not saved, with the device's words, and reads the settings again,
  because the commonest refusal is that another window of the same person was
  quicker (a 409 with the present document). No answer: the page says it does not
  know whether it was saved, and reads again.
* **Do not disturb in CIRIS, now** is drawn as a sentence while it is in force, by
  hand or by the schedule, with the way to end the one begun by hand.
* **People and chats with settings of their own** are rows; a press leaves this page
  for that person's or chat's.

**Not in the model, and why.**

* *The values themselves.* Which of three modes, which sound, which days: the walk
  knows a row is there and that changing it is a write, not what was chosen.
  `change` stands for every such press.
* *The phone's own permission.* It is the system's question and the system's answer,
  asked from this page and never at the first start (§6, 2). The model has no system.
* *A person's and a chat's page.* The same rows with "Like everything else"; they
  are modelled when the two doors are (§6, 5).
* *"Also when CIRIS is closed".* Step 2. Until the route exists the row is one
  sentence and no control.
* *What a ring or a message then does.* That is the device's rule and CSD-134's and
  CSD-091's drawing of `tell`, not this page.

```yaml csd:code_gaps
- id: notifications-settings-not-built
  card: 'Me › Notifications: this device''s notification settings read from the device and each change saved to it; the same for one person and for one chat; and the app doing what the device says (`tell`) for a ring, a message and a contact request (the draft''s read `settings` and write `save`)'
  code: 'no screen draws this card and no client call reads or writes the settings. No released node serves them: GET and PUT /v1/self/notifications, `tell` on a ring and the stream GET /v1/self/notifications/events are CIRISServer''s draft FSD/NOTIFICATIONS.md on branch feat/notifications, where only the rule is written. Today a ring always sounds (calls/RingAlerts.kt), a new message and a contact request make no notification at all, and what CIRISClient#676 lists is partly still open. So the read `settings` is `via: none` and carries `kind = not_served`'
  issue: 'CIRISClient#759'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'state_notifications'
  blocked_on: 'CIRISServer: the two routes, `tell`, the stream, and `self:notifications` in the features (FSD/NOTIFICATIONS.md, step 1); then the screen here'
```

```yaml csd5-draft:inputs
# A device that refuses the reader, or has no such page, draws that and offers nothing: there is nothing to set there.
terminal: "settings = ok and settings.kind != served"
terminal_why: "CSD-155 section 2: the device's refusal and 'This isn't available on this device yet' are whole pages; the settings belong to the owner, on a device that serves them"
local:
  # What the last change left when it was not saved. It goes with the next change (CSD-150's local of the same name).
  write_result: {type: enum, values: [none, refused, not_known], keyed_on: reason_id}
reads:
  # PROPOSED: GET /v1/self/notifications at this device's own node (CIRISServer FSD/NOTIFICATIONS.md section 2), owner
  # only. Pending (CIRISServer): no node serves it (gap notifications-settings-not-built).
  #   served:     200 {settings, dnd_on}; `settings` is the document {v, revision, on, messages, calls, requests,
  #               people, rooms, dnd, push}.
  #   refused:    401 / 403 / 503 auth.owner_gate.* by its reason id: no session, not the owner, or the node could not tell.
  #   not_served: a device that does not name `self:notifications` among its features. Every released node.
  settings:
    via: none
    gap: notifications-settings-not-built
    of: []
    carries:
      kind: {type: enum, values: [served, refused, not_served], keyed_on: reason_id}
      # Notifications on this device (`on`; a document without the field counts as on).
      shown: {type: bool, facet: data}
      # Do not disturb in CIRIS is in force now, by hand or by the schedule: the answer's `dnd_on`, which the node works
      # out so that no app does.
      quiet: {type: bool, facet: data}
      # Some person or chat has a setting of its own (`people`, `rooms`).
      own: {type: bool, facet: data}
    where:
      - "settings.kind = served or (not settings.shown and not settings.quiet and not settings.own)"
writes:
  # PROPOSED: PUT /v1/self/notifications, the whole document with the `revision` that was read (pending (CIRISServer)),
  # so the write names no route. NO ROW: the settings are one document in the node's sealed store on this device
  # (`notify/{owner}`), like the names a person gives their contacts. Nothing is signed, nothing enters the log of rows
  # and nothing of it goes to another device, on purpose: a row would record whom somebody has muted (CIRISServer,
  # 2026-12-30). So this is not the port-mapping switch's write (CSD-150), which is a config row.
  #   ok: 200, the same body as the read. Refused, by its reason id: 401 / 403 / 503 auth.owner_gate.*; 409 with the present
  #   document when the revision is no longer the newest; 400 naming a field the node does not know. Unknown: any 5xx, or
  #   silence; the settings are read again.
  save:
    sends: []
    row: null
    confirm: false
    in_flight: true
    observed_by: settings
defs:
  served: "settings = ok and settings.kind = served"
  showing: "settings = ok and settings.kind = served and settings.shown"
  saving: "save = pending"
```

```yaml csd5-draft:view
flow: notifications
kotlin: []
instances:
  - {id: page, primitive: CardShell}
  - id: settings
    primitive: StateBlock
    of: settings
    states:
      idle:             "settings = idle"
      loading:          "settings = pending"
      error:            "settings = failed"
      refused:          "settings = ok and settings.kind = refused"
      not_on_this_node: "settings = ok and settings.kind = not_served"
      populated:        served
  # While the switch is off: nothing is shown outside CIRIS on this device.
  - {id: nothing_shown, primitive: FieldRow, of: settings, present: "served and not settings.shown"}
  # Messages, calls, requests: each a row with its mode, its sound and its vibration.
  - {id: messages, primitive: FieldRow, of: settings, present: showing}
  - {id: calls, primitive: FieldRow, of: settings, present: showing}
  - {id: requests, primitive: FieldRow, of: settings, present: showing}
  # Do not disturb in CIRIS: that it is in force now, and until when.
  - {id: quiet_now, primitive: FieldRow, of: settings, present: "showing and settings.quiet"}
  # Its times of day, and that a second call gets through.
  - {id: quiet_times, primitive: FieldRow, of: settings, present: showing}
  # One row per person and per chat with a setting of its own.
  - {id: own, primitive: ItemRow, of: settings, per: who, present: "showing and settings.own"}
  # A closed phone is not woken (until step 2).
  - {id: closed, primitive: FieldRow, present: showing}
  # What the last change came to.
  - {id: saving, primitive: FieldRow, present: "served and saving"}
  - {id: not_saved, primitive: FieldRow, present: "served and write_result = refused"}
  - {id: not_known, primitive: FieldRow, present: "served and write_result = not_known"}
```

```yaml csd5-draft:acts
acts:
  # Not a press: the page asks when it opens.
  - {id: load, present: "settings = idle", effect: [{ask: settings}]}
  # Ask again, where the page could not read.
  - {id: retry, present: "settings = failed", effect: [{ask: settings}]}
  # The switch above everything: `turn_on` while the device says off, `turn_off` while it says on.
  - id: turn_on
    present: "served and not settings.shown"
    enabled: "not saving"
    reason: mobile.settings_saving
    effect:
      - issue: save
        on_ok: [{set: {write_result: none}}, {ask: settings}]
        on_refused: [{set: {write_result: refused}}, {ask: settings}]
        on_fail: [{set: {write_result: not_known}}, {ask: settings}]
  - id: turn_off
    present: showing
    enabled: "not saving"
    reason: mobile.settings_saving
    effect:
      - issue: save
        on_ok: [{set: {write_result: none}}, {ask: settings}]
        on_refused: [{set: {write_result: refused}}, {ask: settings}]
        on_fail: [{set: {write_result: not_known}}, {ask: settings}]
  # Every other change on the page: a mode, a sound, vibration, do not disturb now, its times, the second call.
  - id: change
    present: showing
    enabled: "not saving"
    reason: mobile.settings_saving
    effect:
      - issue: save
        on_ok: [{set: {write_result: none}}, {ask: settings}]
        on_refused: [{set: {write_result: refused}}, {ask: settings}]
        on_fail: [{set: {write_result: not_known}}, {ask: settings}]
  # A press on a person's or a chat's row opens that one's page.
  - {id: open_own, per: who, present: "showing and settings.own", effect: [{leave: true}]}
```

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| this device's notification settings | `GET` / `PUT /v1/self/notifications`, the whole document with its `revision` (`FSD/NOTIFICATIONS.md` §2); both answer `{settings, dnd_on}`. Kept in the device's sealed store, not as a row: unsigned, in no log, on no other device | CIRISServer | **draft**; not served. Gap `notifications-settings-not-built` |
| what a ring, a message or a request does here | `tell: {show, sound, vibrate, through_dnd}` on `call_ringing`, `call_notice`, `GET /v1/calls/ringing`, and on the events below (§3 of the draft) | CIRISServer | **draft**; the rule is written and tested on its own |
| a new message, a contact request, an invitation to a room | `GET /v1/self/notifications/events`: `message {room, person, at_ms, tell}` (`person` may be null), `request {person, tell}`, `invitation {room, person, tell}` (under the setting for requests; `person` is null until it is proven who invites, and then the notification says "Somebody invites you" and takes no name from what the invitation claims), `resync {}` (read the lists). Nothing of what a message says; none for the person's own words from another device, for a blocked person, for an edit, or for what was written before this device joined. One event per writer and chat when many arrive, so it is no counter; the app shows one notification per chat and replaces it | CIRISServer | **draft**, agreed 2026-12-30 |
| is the page there | `self:notifications` in `features` of `GET /v1/federation/conformance` | CIRISServer | **draft** |
| the list of sounds | names and the numbers each is made from, in shared code beside `RingPattern`; a build step writes the files a phone's system needs | CIRISClient | **to build** (step 1) |
| showing and sounding | the app, each platform's own way (`RingSound`, `RingNotifier`, `ScheduledTaskNotifications`) | CIRISClient | ring: built; message and request: **not built** (CIRISClient#675, #676) |
| waking a closed phone | CIRISServer's gateway, one sealed body for Apple, Google and Web Push (§4, §5 of the draft) | CIRISServer; the apps' half CIRISClient and CIRISAgent | **draft**, step 2 |

An app acts on `tell` where it is there and does what it does today where it is
not; the page is drawn where the feature word is there. Neither is tied to a version.

## 4. Flow (how)

Unwritten.

## 5. QA plan

Until a node serves the settings, the draft of §2.1 is walked by
`check_csd5_drafts.py`. Then, on real nodes and with the machine as the ear
(a test must hear what the loudspeaker plays):

* a call with Calls on "Ring", "Silent" and "Off": rings, shows without a sound,
  shows nothing; the caller's screen is the same each time;
* do not disturb in CIRIS: a first call is silent, a second within three minutes
  rings; a person set to silent stays silent on the second call;
* a person's own sound in a chat of two and in a group that makes a sound;
* a change made in a second window of the same person: the first says it was not
  saved and shows the present settings.

## 6. Status and asks

Sketched, with a CSD5 draft of the general page (§2.1). Open, each with who decides:

1. **Do "Start over" and "Erase everything" take the settings along?** They lie in
   the store both empty, so they should. Decides: CIRISServer, which tests it before
   it says so.
2. **When the phone's own permission is asked.** From this page, by the button
   beside the switch, and never at the first start of the app, where a person cannot
   yet know what for. CIRISServer reads it the same way. Decided: the client lead.
3. **A contact request.** It comes from somebody who is neither a contact nor a
   room-mate. While CIRIS runs it is shown, silently unless the person sets
   otherwise, and it never wakes a closed phone. An invitation to a room is treated
   the same. **Decided: the owner, 2026-12-30** ("contact requests are shown
   silently").
   They are also what a stranger can send in any number (the owner, the same day:
   "no freezing just a number and some options to address"), so there is one
   notification for all of them, which names nobody and is not sent again while
   it stands; the page's side is CSD-109 §2.3, and on the stream a `request` and
   an `invitation` come at most every 5 seconds, with the number that waits.
4. **The sounds.** Proposed names: for calls `default` (today's two tones), `bell`,
   `pulse`, `soft`; for messages `default`, `chime`, `tick`, `soft`; `none` for
   vibration only. Made from numbers, so no file comes from anywhere else. Decides:
   the client lead; the owner hears them before they ship.
5. **The two doors.** A row on a person's page (CSD-005) and in a chat's menu
   (CSD-091), each a change to a gated card, made with the screen.
6. **Where the row stands under Me.** Decides: the client lead, in CSD-149's map.

Asks, one repo each:

* **CIRISServer**: the answer to question 1; then step 1 of its draft.
* **CIRISAgent**: when step 2 is near, the parts only an app project can hold: the
  iPhone extension's target, the push entitlement and the shared container, Google's
  library and its config file (CIRISAgent#1495).
