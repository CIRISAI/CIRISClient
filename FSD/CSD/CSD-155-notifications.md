# CSD-155 — Notifications (what makes a sound on this device, for whom, and when it stays quiet)

**CSD**: CSD-155 · **Standard**: CSD/5 (`FSD/CSD5.md`) · **Origin**: the owner's order of 2026-12-30, given in the CIRISServer session and passed on: "align on a notifications setting screen and build it out"; CIRISClient#759
**Reads with**: CSD-134 (Calls: the ring this page sets the sound of), CSD-091 (a chat, whose menu opens this page for that chat), CSD-005 (People, where a contact request stands and a person's page opens this page for that person), CSD-152 (blocking, which comes before every setting here), CSD-150 (the switch this page's switches copy), CSD-149 (the shell, which places the page), and CIRISServer `FSD/NOTIFICATIONS.md`
**Sources read**: CIRISServer `feat/notifications` @ `e4c218e24` (`FSD/NOTIFICATIONS.md` and `src/notifications.rs`: the two routes, the rule and `tell` are served by that build and by no release); this repo at v0.8.2 (`calls/RingAlerts.kt`, `calls/RingAlerts.android.kt`, `platform/ScheduledTaskNotifications*.kt`, `platform/NotificationTaps.ios.kt`, `iosApp/Info.plist`, `iosApp/iosApp.entitlements`, `androidApp/src/main/AndroidManifest.xml`)
**Placed**: Me › Notifications, an entry of its own (CSD-149 §2.7, §2.11), drawn only on a device that names `self:notifications` among its features
**Flow**: none yet (gap `notifications-no-flow`); CIRISServer 0.7.12 is the first release that serves the settings (§5)

```yaml csd:stage
stage: building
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

**Of step 2, the half that is the same on every phone is built.** The app hands its
own device the address its push service reaches it at (`PUT
/v1/self/notifications/push`), only after the person turned "Also when CIRIS is
closed" on, again at every start and for every new address, and takes it back when
the switch goes off (`notifications/PushRegistrar.kt`). The address is a secret of
the device: the app writes it to no log. The three services, Apple's, Google's and
the open standard's, are one interface (`platform/PushSource.kt`), so this is
written once.

**Android's half is built** (`platform/PushSource.android.kt`): Google's service
gives the address, asked only after the switch is on (the library's own asking at
every start is turned off in the manifest), and a data message marked as a wake
(`ciris: wake`) shows the app's one notice, "Something new in CIRIS", unless a screen
of CIRIS is in front; the process a wake starts has none. Anything else sent to the
app's address shows nothing, so no text of a stranger's is ever shown. A gateway adds
a sealed body only for an app that hands it `p256dh` and `auth`, which this one does
not in this step. So a wake here does not say who it is from, nor whether it is a
message or a call, and it sounds (`notifications/WakeSound.kt`) only where that is
right whatever it is: not in do not disturb, not where messages or calls or any one
person or chat are silent, and with the general sound, not a person's own. The app
keeps that part of the settings, with no person or chat in it, because the device's
node does not run then. Opening CIRIS takes the notice away, on both phones. Turning
the switch off also tells Google to drop the address. A build has this only where the
publisher's Firebase settings are there (`androidApp/google-services.json`, which
is never committed); without them the app asks Google nothing and the page says
that a closed CIRIS tells nothing.

**The iPhone's half is built** (`platform/PushSource.ios.kt`,
`notifications/ApnsAddress.kt`): Apple is asked only after the switch is on, the
token goes to the device as hex, and whether Apple's sandbox takes it is read from
the profile the app was signed with, not from how it was compiled. The app's shell
has its part (`client/iosApp/iosApp/PushDelegate.swift`): the delegate that passes
Apple's answer on, the push entitlement, and the two sentences of the alert, which
Apple shows by itself and so lie in the app in every language (`push_wake_title`,
`push_wake_body`; `client/tools/gen_ios_push.py` makes them from the locale bundles
and its `--check` fails when one is missing or stale). While CIRIS is in front, a wake
shows nothing on an iPhone either. The store app is built from CIRISAgent's own Xcode
project and needs the same part there (CIRISAgent#1495).

**Both have been woken** (2026-12-31, one iPhone 14 and one Galaxy S21, closed, over a
canonical on CIRISServer 0.7.13): the notice came 4 to 7 seconds after a message or a
call, once 17 seconds on the iPhone. A development-signed iPhone app got no address
from Apple on that phone; one signed as a released app is did.
The open standard's half is not built (a gap).

## 2. Surface (what)

```yaml csd:surface
surface: notifications
screen: Notifications
```

`nav_map` derives `destination_me -> nav_me_notifications`, the entry's one card
(CSD-149 §2.7: Me › notifications). The entry is drawn where the device names
`self:notifications` among the features of `GET /v1/federation/conformance`
(`ShellEntry.feature`), and nowhere by a version.

**Three doors, one page.** The general page is under Me. The same settings for one
person or one chat have a page of their own (`NotificationsOwnScreen.kt`): there
every row has one more answer, "Like everything else", and that is how a setting is
taken away again. It opens from the chat's menu (CSD-091, `btn_chat_notifications`)
and from the general page's list of people and chats with settings of their own;
the third door, on a person's page on People (CSD-005), is not built (gap
`notifications-no-door-on-people`; §6, 5).

**Whose page a chat opens** is the device's rule and not how the chat was opened
(`decide`, CIRISServer `src/notifications.rs`): with two people in it, the other
person's, whose settings hold for their calls and in every chat of two with them;
with more, the chat's, which hold whoever writes there. A chat opened as a room
offers the line only once its roster is read, because until then the app cannot
say which of the two it is. A person's own sound is theirs in a group too, where
the group makes a sound at all.

**On that page**, top to bottom: Messages (like everything else / with a sound /
silent / off) and their sound; Calls and their ring; Mute, for an hour, until
tomorrow morning or until turned off, and while it is on until when, with the way
to take it off; and for a person, "Always gets through do not disturb in CIRIS",
with the sentence that this device's own do not disturb still comes first. A row
set back to "Like everything else" leaves the document, and an entry with nothing
left in it is taken out, so the list on the general page holds only what somebody
set. While notifications are off on this device the page says so and still sets:
what is set holds again when they are turned on.

**The person's words.** "This device", never node. Calls "ring"; messages "make a
sound". "Do not disturb" is the phone's word too, so the page always says "in CIRIS"
where it means its own and names the phone's own setting where it means that.

**What is on the general page, top to bottom.** "Built" is what `NotificationsScreen.kt`
draws today; each row that is not has its gap in §2.1.

| Row | What it sets | Field of the device's document | Built |
|---|---|---|---|
| Notifications on this device | everything, on or off. Off: nothing is shown outside CIRIS, whoever and whatever else is set | `on` (a document without it counts as on) | yes |
| what the phone allows | beside the switch, while the phone has not been asked or says no: a sentence, and the button that asks or the way to the system's settings. The switch is on unless turned off, so without this line it would say "on" on a phone that shows nothing | the system, not the document | yes: an iPhone and an Android phone; a computer has nothing to ask, and a browser's question is not built |
| Messages | with a sound / silent / off; which sound, heard when it is chosen | `messages.mode`, `messages.sound` | yes; vibration no |
| Calls | ring / silent / off; which ring, heard when it is chosen | `calls.mode`, `calls.sound` | yes; vibration no |
| Requests from people you don't know yet, and invitations to a chat | with a sound / silent / off | `requests.mode` (silent unless set) | yes |
| Do not disturb in CIRIS, now | for an hour, until tomorrow morning (07:00 on this device's clock), until I turn it off; while it is on, until when, and the way to end the one begun by hand | `dnd.now` | yes |
| Do not disturb in CIRIS, at set times | days, from, to | `dnd.schedule`, `dnd.utc_offset_min` | no; that it is on now by its times is said |
| Somebody who calls again within 3 minutes gets through | on or off | `dnd.repeat_calls` | yes |
| People who always get through | on that person's page, a switch; they stand in the list below | `people.<person>.always` | yes |
| People and chats with settings of their own | a list; each opens that person's or chat's page. Somebody who is no longer a contact, and a chat that was left, keep their row, so that it can be found and taken away | `people`, `rooms` | yes |
| Also when CIRIS is closed | on a phone a push service reaches: on or off, with who learns what (that service learns that CIRIS is on this phone and when something comes in, never who wrote or what; the CIRIS server that passes the wake on also learns which device asked for it), and under it how it stands in the device's own word. Anywhere else, and while it is off: a sentence that a closed phone is not woken | `push.on`; `GET /v1/self/notifications/push` | yes; Android where the publisher's Firebase settings are in the build, no other platform yet |

**What the app does when something comes in** (`notifications/IncomingAlerts.kt`,
fed by the device's stream for as long as somebody is signed in). The same on
every platform, and the app's own part only takes away:

* no `tell`, or one that says "not shown": nothing. The chat and the count have it;
* a message in the chat that is open and in front: nothing, it arrives before the
  person's eyes;
* the sound the device named, once, played by the app itself: not while this device
  is in a call or something rings here, and never more often than every two
  seconds, so many messages at once are one sound. On a phone it is played as a
  notification: at that volume, and not at all where the phone is set to silent;
* where the app is not in front, one notice of the system's: "Something new in
  CIRIS". One for everything, replaced and not stacked, with no name and no word of
  what came; a press opens Chats, and for an invitation People. The system adds no
  sound of its own to it. It is taken back when the person has the app in front
  again;
* a contact request keeps the one notice People has for it (CSD-109 §2.3), now
  silent as the owner ruled; here it is only the sound, where the person set one.
  With requests set to "Off" it is counted in the app and shown nowhere else, and
  is not told later when that is changed.

A stream that drops is opened again, and what came meanwhile is read from the
lists and not told. A phone's app that iOS has stopped hears nothing: that is
step 2.

**What the page keeps of a document it does not draw.** A change replaces one member
and sends the rest as it was read (`NotificationSettings`), so a person's own
settings made elsewhere, the times of day and a member a newer device added all
survive a press on this page.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:notifications_on
    use: display-only
    type: bool
    example: "true"
    renders: "the switch 'Notifications on this device', the first field of the document this device keeps (GET /v1/self/notifications). The document is no row: it lies in the device's sealed store and goes nowhere else"
    tag: "btn_notifications_turn_on"
  - ceg: x_private:notifications_mode
    use: display-only
    type: "enum[sound,silent,off]"
    example: "silent"
    renders: "for messages, for calls and for requests three answers each, the held one marked (`txt_notifications_messages`, `txt_notifications_calls`, `txt_notifications_requests`) and each other one a press (`btn_notifications_set_calls.<mode>`): with its sound (a call: 'Ring'), 'Silent' (shown, without a sound), 'Off' (nothing shown outside CIRIS; the chat still has it)"
    tag: "txt_notifications_messages"
  - ceg: x_private:notifications_sound
    use: display-only
    type: string
    example: "default"
    renders: "the ring's name and the message sound's name (`txt_notifications_ring`, `txt_notifications_message_sound`) from the list every app carries, drawn while that mode makes a sound; a press on another (`btn_notifications_set_ring.<sound>`) plays it once and saves it. A name this app does not know plays the first of the list and is shown as that. 'none', vibration only, is not offered until vibration is (gap `notifications-vibration-not-built`)"
    tag: "txt_notifications_ring"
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
    renders: "'Do not disturb in CIRIS is on until 07:00', '... until you turn it off', or '... is on now, by its set times'; the way to end the one begun by hand, and three ways to begin it while none is"
    tag: "txt_notifications_quiet_now"
  - ceg: x_private:notifications_dnd_schedule
    use: display-only
    type: "list[string]"
    example: "days 0-6, from 22:00, to 07:00"
    renders: "one row per span: its days, from and to, on this device's clock. A span that ends before it begins ends the next day, and the row says 'the next day'"
    tag: "proposed:row_notifications_quiet_span.<n>"
  - ceg: x_private:notifications_repeat_calls
    use: display-only
    type: bool
    example: "true"
    renders: "'Somebody who calls again within 3 minutes gets through', with the sentence that a person you silenced does not"
    tag: "btn_notifications_repeat_calls_turn_off"
  - ceg: x_private:notifications_own
    use: display-only
    type: "list[string]"
    example: "the keys of `people` and of `rooms`"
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
    tag: "proposed:txt_notifications_system"
  - ceg: x_private:notifications_closed
    use: display-only
    type: "enum[not_woken,woken]"
    example: "not_woken"
    renders: "while this device is not woken (no push service reaches it, the device has not said how it stands, or 'Also when CIRIS is closed' is off): 'While CIRIS is closed, nothing new is shown or heard on this device.' On an iPhone also: 'On an iPhone, CIRIS has to be open on the screen.'"
    tag: "txt_notifications_closed"
  - ceg: x_private:notifications_push
    use: display-only
    type: bool
    example: "false"
    renders: "on a phone a push service reaches, once the device has said how it stands: the switch 'Also when CIRIS is closed', on unless the device says `off`, with the sentence on who learns what: 'Apple's or Google's notification service wakes this device then. That service learns that CIRIS is on this device and when something comes in, but not who wrote or what. The notification says only \"Something new in CIRIS\". The CIRIS server that passes this on also learns which device asked for it.'"
    tag: "btn_notifications_push_turn_on"
  - ceg: x_private:notifications_push_state
    use: display-only
    type: "enum[not_announced,no_token,waiting,registered]"
    example: "registered"
    renders: "while the switch is on, the device's own word in a sentence (`state` of GET /v1/self/notifications/push): registered 'This device is woken when something new comes in while CIRIS is closed.'; waiting 'This is still being set up. ...'; no_token 'The notification service has not given CIRIS an address for this device yet, ...'; not_announced 'This device is not yet known to the federation, and only a device that is can be woken. ...'. Each of the last three says that nothing new is shown or heard while CIRIS is closed"
    tag: "txt_notifications_push_state"
```

```yaml csd:states
populated: {tag: "state_notifications_settings__populated", renders: "the rows of §2, as the device holds them"}
empty:     {tag: "state_notifications_settings", renders: "never: a device that serves the settings always has them, a document nobody changed included"}
loading:   {tag: "state_notifications_settings__loading", renders: "the heading with a progress affordance and no sentence"}
error:     {tag: "state_notifications_settings__error", renders: "'Couldn't read this device's notification settings.', with the way to ask again; never the rows with values the app made up"}
refused:   {tag: "state_notifications_settings__refused", renders: "the device's own words: it answered, and said no by a reason id (not the owner, no session)"}
not_on_this_node: {tag: "state_notifications_settings__not_on_this_node", renders: "the entry under Me is not drawn at all: a device that does not name `self:notifications` among its features has no such page. Reached anyway, 'This isn't available on this device yet.'"}
```

### 2.1 The general page as a function of its inputs

This section writes the general page as the three CSD/5 blocks of `FSD/CSD5.md`,
for what `NotificationsScreen.kt` draws. What the page does not draw yet is in
the gaps below, each followed by CIRISClient#759.

**Reading the blocks.**

* **The page asks when it opens**, and draws one of five things: a progress
  affordance, that it could not read, the device's refusal, that this device has no
  such page, or the rows.
* **One switch above everything.** While it is off, the page says that nothing is
  shown outside CIRIS on this device and offers only the switch: no row below it is
  drawn as if it did something.
* **Every row saves at once**, as one write of the whole document with the revision
  that was read. While a save is out no other press is taken and one line at the
  foot of the page says "Saving". That line stays where it is while the rows move
  under it, so what a press came to is read wherever on the page it was made. Saved: the device's answer is the document, and the page
  draws it. Refused: the page says it was not saved, with the device's words, and
  draws the present settings: the commonest refusal is that another window of the
  same person was quicker, a 409 that carries them; after any other the settings
  are read again. No answer: the page says it does not know whether it was saved,
  and reads again. The page never draws a value the device did not send.
* **A choice shows what the device holds.** Messages, calls and requests are three
  answers each, and the ring and the message sound a list. The answer that is held
  is a line of the read (`txt_notifications_calls`) and no control; each other
  answer is an act keyed by it (`btn_notifications_set_calls.silent`). The mark
  moves when the device's answer to the press does: the page keeps no value of its
  own, which is why none of the five is a Choice.
* **Do not disturb in CIRIS, now** is drawn as a sentence while it is in force, by
  hand or by its set times. Begun by hand and not run out, the page offers to end
  it; else it offers the three ways to begin it.

* **One person's or one chat's page** asks for the same document and draws that
  one entry of it. Each row's answer is a line, "Like everything else" where the
  entry says nothing, and each other answer a press that saves; mute and "Always
  gets through" are a sentence and their presses. The model keeps the two pages
  apart (`page`), and whose page it is (`subject`): a chat's has no "Always gets
  through".
* **What the phone allows** is asked of the phone, when the page opens and whenever
  the app is in front again. While CIRIS is set to show and the phone is not, a
  sentence under the switch says so, with the phone's own question where it was
  never put, and the way to the phone's settings after a no. The phone's answer
  is saved nowhere: turning the switch off in CIRIS and a phone that refuses are
  two things, and the page says which one it is.

**Not in the model, and why.**

* *The values themselves.* Which of three modes, which sound: the walk knows a row
  is there and that a press on another answer is a write, not which answer is held.
* *Hearing a sound.* A press on a ring or a message sound plays it once on this
  device. It is no input and no answer.
* *The clock.* "Until 07:00" is this device's clock, and a do not disturb that has
  run out is not drawn as on; the model has `by_hand` as the device's answer and
  the clock.
* *What a ring or a message then does.* That is the device's rule and CSD-134's and
  CSD-091's drawing of `tell`, not this page.

```yaml csd:code_gaps
- id: notifications-no-flow
  card: 'a flow drives this page on a released node: the row under Me, a change that is saved, do not disturb, and one person''s own settings'
  code: 'no flow does. CIRISServer 0.7.12 is the first release that names `self:notifications` among its features and serves the settings; on 0.7.11 and older the entry under Me is not drawn and the read `settings` carries `kind = not_served`. The page was run on scratch nodes of 0.7.12 and of the builds before it by scripts kept outside the repository'
  issue: 'CIRISClient#759'
  where: testing/flows/*.yaml
  open_until: 'nav_me_notifications'
- id: notifications-no-door-on-people
  card: 'one person''s notification settings also open from that person''s page on People (CSD-005)'
  code: 'the page is built (NotificationsOwnScreen.kt) and opens from the chat''s menu and from the general page''s list. People has no row for it, so somebody with whom there is no chat yet has no way to it'
  issue: 'CIRISClient#759'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'btn_contacts_notifications'
- id: notifications-quiet-times-not-built
  card: 'Do not disturb in CIRIS at set times: one row per span with its days, from and to, on this device''s clock, added, changed and removed'
  code: 'the page says that do not disturb is on now by its set times (`txt_notifications_quiet_now`) and offers no way to set them. The view model sends the times with this device''s zone (`changeTimes`), and no control calls it'
  issue: 'CIRISClient#759'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'row_notifications_quiet_span'
- id: notifications-vibration-not-built
  card: '"Vibrate" for messages and for calls on a device that can, and the sound `none` for vibration only'
  code: 'no control sets `vibrate`, `none` is not offered, and no platform vibrates on `tell.vibrate` (calls/Tell.kt reads it)'
  issue: 'CIRISClient#759'
  where: client/shared/src/commonMain/kotlin/**/*.kt
  open_until: 'btn_notifications_vibrate'
- id: notifications-open-standard-not-woken
  card: 'a phone without Apple''s or Google''s service is woken through the open standard (Web Push, RFC 8030 and 8291; on Android a UnifiedPush distributor): the address is an https endpoint with the two keys the wake is sealed to'
  code: 'the address type carries them (`PushAddress.p256dh`, `auth`) and the device takes `platform: web`; no platform gives such an address, and the app does not ask who wakes phones and with which key a subscription is made (GET /v1/self/notifications/push/gateways)'
  issue: 'CIRISClient#759'
  where: client/**/*.kt
  open_until: 'UnifiedPush'
```

```yaml csd:inputs
# A device that refuses the reader, or has no such page, draws that and offers nothing: there is nothing to set there.
terminal: "page = general and settings = ok and settings.kind != served"
terminal_why: "CSD-155 section 2: the device's refusal and 'This isn't available on this device yet' are whole pages; the settings belong to the owner, on a device that serves them"
local:
  # What the last change left when it was not saved. It goes with the next change (CSD-150's local of the same name).
  write_result: {type: enum, values: [none, refused, not_known], keyed_on: reason_id}
  # Which of the two pages is open: the general one under Me, or one person's or one chat's (NotificationsOwnScreen.kt).
  # The second is opened from a row of the general page's list and from a chat's menu (CSD-091, `notifications`).
  page: {type: enum, values: [general, own]}
  # Whose page it is. The device's rule decides which a chat is: with two in it the other person's, whose settings
  # hold for their calls too; with more, the chat's, whoever writes (CIRISServer src/notifications.rs, `decide`).
  subject: {type: enum, values: [person, room], lives_while: "page = own"}
reads:
  # GET /v1/self/notifications at this device's own node (CIRISServer feat/notifications @ e4c218e24,
  # src/notifications.rs; FSD/NOTIFICATIONS.md section 2), owner only. Seen on a scratch node of that build.
  #   served:     200 {settings, dnd_on}; `settings` is the document {v, revision, on, messages, calls, requests,
  #               people, rooms, dnd, push}. A device nobody changed sends it with `on: true` and the rest empty.
  #   refused:    401 / 403 / 503 auth.owner_gate.* by its reason id: no session, not the owner, or the node could not tell.
  #   not_served: a route that is not there (an id-less 404): a device that does not name `self:notifications` among
  #               its features. Every node before CIRISServer 0.7.12.
  settings:
    via: {verb: GET, path: /v1/self/notifications}
    of: []
    carries:
      kind: {type: enum, values: [served, refused, not_served], keyed_on: reason_id}
      # Notifications on this device (`on`; a document without the field counts as on).
      shown: {type: bool, facet: data}
      # Do not disturb in CIRIS is in force now, by hand or by its set times: the answer's `dnd_on`, which the node
      # works out so that no app does.
      quiet: {type: bool, facet: data}
      # It was begun by hand and has not run out (`dnd.now`, read against this device's clock): the page offers to end it.
      by_hand: {type: bool, facet: data}
      # Messages make a sound (`messages.mode`, sound unless set): the list of message sounds is drawn.
      messages_sound: {type: bool, facet: data}
      # Calls ring (`calls.mode`, ring unless set): the list of rings is drawn.
      calls_ring: {type: bool, facet: data}
      # Somebody who calls again gets through (`dnd.repeat_calls`, on unless set).
      repeat: {type: bool, facet: data}
      # Somebody, or some chat, has settings of their own (`people`, `rooms`; an entry that says nothing is none, and
      # the device drops it): the list is drawn.
      own_any: {type: bool, facet: data}
    where:
      - "settings.kind = served or (not settings.shown and not settings.quiet and not settings.by_hand and not settings.messages_sound and not settings.calls_ring and not settings.repeat and not settings.own_any)"
  # The same document, asked for one person's or one chat's page: what that entry of `people` or `rooms` holds, and
  # what the general settings give where it holds nothing. Its three kinds are the read `settings`' three.
  own:
    via: {verb: GET, path: /v1/self/notifications}
    of: [subject]
    carries:
      kind: {type: enum, values: [served, refused, not_served], keyed_on: reason_id}
      # Notifications are off on this device (`on`): the page says why nothing comes of what is set here.
      off_here: {type: bool, facet: data}
      # Messages from here make a sound (the entry's `messages.mode`, else the general one): the sounds are listed.
      messages_sound: {type: bool, facet: data}
      # Calls from here ring: the rings are listed.
      calls_ring: {type: bool, facet: data}
      # Muted, and the mute has not run out by this device's clock (`mute`).
      muted: {type: bool, facet: data}
      # Gets through do not disturb in CIRIS (`always`; a person's only, the device refuses it on a chat).
      always: {type: bool, facet: data}
    where:
      - "own.kind = served or (not own.off_here and not own.messages_sound and not own.calls_ring and not own.muted and not own.always)"
  # Not the device's settings and not a route: what the system of this phone lets the app show (platform/SystemNotices.kt).
  # An iPhone and Android 13 or later ask their owner once (`not_asked` until then); after a no, and on an older Android
  # with the switch off, only the system's own settings change it (`said_no`). A computer has nothing to ask (`allowed`).
  system:
    via: local
    of: []
    carries:
      allows: {type: enum, values: [allowed, not_asked, said_no]}
      # What can wake this app on this phone while it is closed: a push service (Apple's, Google's or one of the open
      # standard; platform/PushSource.kt), or nothing: a computer, and a build that carries no service.
      woken_by: {type: enum, values: [nothing, push_service]}
  # GET /v1/self/notifications/push at this device's own node (CIRISServer 0.7.12, src/notifications.rs;
  # FSD/NOTIFICATIONS.md section 4), owner only: how it stands with waking this device while CIRIS is closed. Asked only
  # on a phone a push service reaches. Seen on a scratch device of that build, with invented addresses.
  #   200 {on, state, platform, gateways, devices_told, handles}. `state` is the device's own word, and the switch
  #   "Also when CIRIS is closed" is drawn from it, so the page never says more than the device does:
  #     not_wanted:    the word `off`: not asked for (`push.on` is off, or notifications are), and no address is held
  #     holding:       the same word `off`, with a `platform`: not asked for, and the device still holds an address
  #     not_announced: this device is not announced, and only an announced device is woken
  #     no_token:      asked for, and the app has handed over no address
  #     waiting:       handed over, and no gateway has taken it yet
  #     registered:    a gateway has it
  #   A word this app does not know, and a device without the route, are no answer: no switch is drawn, and the page
  #   says that a closed phone is not told.
  wake:
    via: {verb: GET, path: /v1/self/notifications/push}
    of: []
    carries:
      state: {type: enum, values: [not_wanted, holding, not_announced, no_token, waiting, registered]}
writes:
  # PUT /v1/self/notifications, the whole document with the `revision` that was read (src/notifications.rs). NO ROW: the
  # settings are one document in the node's sealed store on this device (`notify/{owner}`), like the names a person
  # gives their contacts. Nothing is signed, nothing enters the log of rows and nothing of it goes to another device, on
  # purpose: a row would record whom somebody has muted (CIRISServer, 2026-12-30). So this is not the port-mapping
  # switch's write (CSD-150), which is a config row.
  #   ok: 200, the same body as the read. Refused, by its reason id: 401 / 403 / 503 auth.owner_gate.*; 409
  #   notifications.changed_meanwhile with the present document when the revision is no longer the newest; 400
  #   notifications.not_settings naming a member the node does not know. Unknown: silence; the settings are read again.
  save:
    via: {verb: PUT, path: /v1/self/notifications}
    sends: []
    row: null
    confirm: false
    in_flight: true
    observed_by: settings
  # The same PUT from one person's or one chat's page: the document with that one entry replaced, or taken out where
  # every row is "Like everything else". Its answers are `save`'s.
  save_own:
    via: {verb: PUT, path: /v1/self/notifications}
    sends: []
    row: null
    confirm: false
    in_flight: true
    observed_by: own
  # PUT /v1/self/notifications/push {platform: apns | fcm | web, token, sandbox?, p256dh?, auth?}: the app hands its own
  # device the way its push service reaches it. NO ROW, and it goes to nobody but the gateways the device chooses. The
  # address is a secret of this device: the app writes it to no log. Not a press: it follows the switch
  # (notifications/PushRegistrar.kt), and every start of the app repeats it.
  #   ok: 200, the read's body; the device may wait a few seconds for a gateway first. Refused: 400
  #   notifications.not_a_push_address for an address no service would take; 401 / 403 / 503 auth.owner_gate.*.
  #   Unknown: silence, and also a push service that gave the app no address, so that nothing was sent.
  #   Refused or unknown, the device still says that it has no address, and the page says that and no more; the next
  #   start of the app hands it over again.
  hand_over:
    via: {verb: PUT, path: /v1/self/notifications/push}
    sends: []
    row: null
    confirm: false
    observed_by: wake
  # DELETE /v1/self/notifications/push: the address is forgotten, on this device and at the gateways. Its answers are
  # `hand_over`'s, without the 400.
  take_back:
    via: {verb: DELETE, path: /v1/self/notifications/push}
    sends: []
    row: null
    confirm: false
    observed_by: wake
defs:
  served: "settings = ok and settings.kind = served"
  showing: "settings = ok and settings.kind = served and settings.shown"
  saving: "save = pending"
  own_served: "page = own and own = ok and own.kind = served"
  own_saving: "save_own = pending"
  # A push service reaches this phone, and the phone has said so.
  can_wake: "settings = ok and settings.kind = served and system = ok and system.woken_by = push_service"
  # The device has said how it stands with waking it: the switch "Also when CIRIS is closed" is drawn.
  wake_said: "settings = ok and settings.kind = served and settings.shown and system = ok and system.woken_by = push_service and wake = ok"
  # The switch is on: the device says anything but `off` (`not_wanted`, `holding`).
  woken: "settings = ok and settings.kind = served and settings.shown and system = ok and system.woken_by = push_service and wake = ok and wake.state != not_wanted and wake.state != holding"
  # The phone itself shows nothing of CIRIS, while CIRIS is set to show.
  held_back: "settings = ok and settings.kind = served and settings.shown and system = ok and system.allows != allowed"
```

```yaml csd:view
flow: notifications
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/NotificationsScreen.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/NotificationsOwnScreen.kt
instances:
  - {id: page, primitive: CardShell, was: screen_notifications}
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
  # What the phone allows, while that is not everything: the switch above reads "on" and the phone shows nothing.
  - {id: system, primitive: FieldRow, of: system, present: held_back}
  # Messages, calls, requests: the answer the device holds for each, marked among its three. The sound lists only where
  # it sounds. Each is a line of the read and no Choice: the page keeps no value of its own.
  - {id: messages, primitive: FieldRow, of: settings, present: showing}
  - {id: message_sound, primitive: FieldRow, of: settings, present: "showing and settings.messages_sound"}
  - {id: calls, primitive: FieldRow, of: settings, present: showing}
  - {id: ring, primitive: FieldRow, of: settings, present: "showing and settings.calls_ring"}
  - {id: requests, primitive: FieldRow, of: settings, present: showing}
  # Do not disturb in CIRIS: that it is in force now, and until when.
  - {id: quiet_now, primitive: FieldRow, of: settings, present: "showing and (settings.quiet or settings.by_hand)"}
  # A closed phone is not woken: on a device no push service reaches, where the device has not said how it stands,
  # and while the switch below is off.
  - {id: closed, primitive: FieldRow, present: "showing and not woken"}
  # How it stands with waking this phone, in the device's word: one sentence each for `not_announced`, `no_token`,
  # `waiting` and `registered`.
  - {id: push_state, primitive: FieldRow, of: wake, present: woken}
  # People and chats with settings of their own: a row each, which opens that page.
  - {id: own, primitive: ItemRow, of: settings, per: entry, present: "showing and settings.own_any", was: "row_notifications_own.$entry"}
  # What the last change came to.
  - {id: saving, primitive: FieldRow, present: "served and saving"}
  - {id: not_saved, primitive: FieldRow, present: "served and write_result = refused and not saving"}
  - {id: not_known, primitive: FieldRow, present: "served and write_result = not_known and not saving"}
  # ── One person's or one chat's page ──
  - {id: own_page, primitive: CardShell, was: screen_notifications_own}
  - id: own_settings
    primitive: StateBlock
    of: own
    states:
      idle:             "own = idle"
      loading:          "own = pending"
      error:            "own = failed"
      refused:          "own = ok and own.kind = refused"
      not_on_this_node: "own = ok and own.kind = not_served"
      populated:        "own = ok and own.kind = served"
  - {id: own_title, primitive: FieldRow, present: "page = own"}
  - {id: own_off_here, primitive: FieldRow, of: own, present: "own_served and own.off_here"}
  # Each row's answer as the entry holds it, "Like everything else" among them.
  - {id: own_messages, primitive: FieldRow, of: own, present: own_served}
  - {id: own_message_sound, primitive: FieldRow, of: own, present: "own_served and own.messages_sound"}
  - {id: own_calls, primitive: FieldRow, of: own, present: own_served}
  - {id: own_ring, primitive: FieldRow, of: own, present: "own_served and own.calls_ring"}
  - {id: own_muted, primitive: FieldRow, of: own, present: "own_served and own.muted"}
  - {id: own_saving, primitive: FieldRow, present: "own_served and own_saving"}
  - {id: own_not_saved, primitive: FieldRow, present: "own_served and write_result = refused and not own_saving"}
  - {id: own_not_known, primitive: FieldRow, present: "own_served and write_result = not_known and not own_saving"}
```

```yaml csd:acts
acts:
  # Not a press: the page asks when it opens.
  - {id: load, present: "page = general and settings = idle", effect: [{ask: settings}, {ask: system}]}
  # Not a press either: the phone is asked again whenever the app is in front again, since the person may come back
  # from the system's settings.
  - {id: system_look, present: "system = ok or system = failed", effect: [{ask: system}]}
  # The phone's own question, which it puts once. Its answer is the read, asked again.
  - {id: system_ask, present: "held_back and system.allows = not_asked", effect: [{ask: system}]}
  # After a no: the app's page in the phone's settings. It leaves CIRIS and changes nothing here.
  - {id: system_settings, present: "held_back and system.allows = said_no", effect: []}
  # Ask again, where the page could not read.
  - {id: retry, present: "settings = failed", effect: [{ask: settings}]}
  # The switch above everything: `turn_on` while the device says off, `turn_off` while it says on.
  # Every change that is saved puts away what the device last said of waking (`drop: [wake]`): the two switches change
  # it, so it is asked again (`wake_look`) and never drawn stale. On a device nothing wakes there is nothing to put away.
  - id: turn_on
    present: "served and not settings.shown"
    enabled: "not saving"
    reason: mobile.settings_saving
    effect:
      - issue: save
        on_ok: [{set: {write_result: none}}, {ask: settings}, {drop: [wake]}]
        on_refused: [{set: {write_result: refused}}, {ask: settings}]
        on_fail: [{set: {write_result: not_known}}, {ask: settings}]
  - id: turn_off
    present: showing
    enabled: "not saving"
    reason: mobile.settings_saving
    effect:
      - issue: save
        on_ok: [{set: {write_result: none}}, {ask: settings}, {drop: [wake]}]
        on_refused: [{set: {write_result: refused}}, {ask: settings}]
        on_fail: [{set: {write_result: not_known}}, {ask: settings}]
  # Every answer but the one that is held, keyed by the mode (sound, silent, off) or by the sound's name: a press saves it.
  - id: set_messages
    per: mode
    present: "showing"
    enabled: "not saving"
    reason: mobile.settings_saving
    effect:
      - issue: save
        on_ok: [{set: {write_result: none}}, {ask: settings}, {drop: [wake]}]
        on_refused: [{set: {write_result: refused}}, {ask: settings}]
        on_fail: [{set: {write_result: not_known}}, {ask: settings}]
  - id: set_message_sound
    per: sound
    present: "showing and settings.messages_sound"
    enabled: "not saving"
    reason: mobile.settings_saving
    effect:
      - issue: save
        on_ok: [{set: {write_result: none}}, {ask: settings}, {drop: [wake]}]
        on_refused: [{set: {write_result: refused}}, {ask: settings}]
        on_fail: [{set: {write_result: not_known}}, {ask: settings}]
  - id: set_calls
    per: mode
    present: "showing"
    enabled: "not saving"
    reason: mobile.settings_saving
    effect:
      - issue: save
        on_ok: [{set: {write_result: none}}, {ask: settings}, {drop: [wake]}]
        on_refused: [{set: {write_result: refused}}, {ask: settings}]
        on_fail: [{set: {write_result: not_known}}, {ask: settings}]
  - id: set_ring
    per: sound
    present: "showing and settings.calls_ring"
    enabled: "not saving"
    reason: mobile.settings_saving
    effect:
      - issue: save
        on_ok: [{set: {write_result: none}}, {ask: settings}, {drop: [wake]}]
        on_refused: [{set: {write_result: refused}}, {ask: settings}]
        on_fail: [{set: {write_result: not_known}}, {ask: settings}]
  - id: set_requests
    per: mode
    present: "showing"
    enabled: "not saving"
    reason: mobile.settings_saving
    effect:
      - issue: save
        on_ok: [{set: {write_result: none}}, {ask: settings}, {drop: [wake]}]
        on_refused: [{set: {write_result: refused}}, {ask: settings}]
        on_fail: [{set: {write_result: not_known}}, {ask: settings}]
  # Do not disturb in CIRIS, begun by hand: for an hour, until tomorrow morning, until turned off.
  - id: quiet_hour
    present: "showing and not settings.by_hand"
    enabled: "not saving"
    reason: mobile.settings_saving
    effect:
      - issue: save
        on_ok: [{set: {write_result: none}}, {ask: settings}, {drop: [wake]}]
        on_refused: [{set: {write_result: refused}}, {ask: settings}]
        on_fail: [{set: {write_result: not_known}}, {ask: settings}]
  - id: quiet_morning
    present: "showing and not settings.by_hand"
    enabled: "not saving"
    reason: mobile.settings_saving
    effect:
      - issue: save
        on_ok: [{set: {write_result: none}}, {ask: settings}, {drop: [wake]}]
        on_refused: [{set: {write_result: refused}}, {ask: settings}]
        on_fail: [{set: {write_result: not_known}}, {ask: settings}]
  - id: quiet_on
    present: "showing and not settings.by_hand"
    enabled: "not saving"
    reason: mobile.settings_saving
    effect:
      - issue: save
        on_ok: [{set: {write_result: none}}, {ask: settings}, {drop: [wake]}]
        on_refused: [{set: {write_result: refused}}, {ask: settings}]
        on_fail: [{set: {write_result: not_known}}, {ask: settings}]
  # And ended, while the one begun by hand is in force.
  - id: quiet_end
    present: "showing and settings.by_hand"
    enabled: "not saving"
    reason: mobile.settings_saving
    effect:
      - issue: save
        on_ok: [{set: {write_result: none}}, {ask: settings}, {drop: [wake]}]
        on_refused: [{set: {write_result: refused}}, {ask: settings}]
        on_fail: [{set: {write_result: not_known}}, {ask: settings}]
  # Somebody who calls again within 3 minutes gets through: one switch, as the two it is.
  - id: repeat_calls_turn_on
    present: "showing and not settings.repeat"
    enabled: "not saving"
    reason: mobile.settings_saving
    effect:
      - issue: save
        on_ok: [{set: {write_result: none}}, {ask: settings}, {drop: [wake]}]
        on_refused: [{set: {write_result: refused}}, {ask: settings}]
        on_fail: [{set: {write_result: not_known}}, {ask: settings}]
  - id: repeat_calls_turn_off
    present: "showing and settings.repeat"
    enabled: "not saving"
    reason: mobile.settings_saving
    effect:
      - issue: save
        on_ok: [{set: {write_result: none}}, {ask: settings}, {drop: [wake]}]
        on_refused: [{set: {write_result: refused}}, {ask: settings}]
        on_fail: [{set: {write_result: not_known}}, {ask: settings}]
  # "Also when CIRIS is closed", on a phone a push service reaches and once the device has said how it stands:
  # `push_turn_on` while it says off, `push_turn_off` while it says anything else. A press saves `push.on`.
  - id: push_turn_on
    present: "wake_said and not woken"
    enabled: "not saving"
    reason: mobile.settings_saving
    effect:
      - issue: save
        on_ok: [{set: {write_result: none}}, {ask: settings}, {drop: [wake]}]
        on_refused: [{set: {write_result: refused}}, {ask: settings}]
        on_fail: [{set: {write_result: not_known}}, {ask: settings}]
  - id: push_turn_off
    present: woken
    enabled: "not saving"
    reason: mobile.settings_saving
    effect:
      - issue: save
        on_ok: [{set: {write_result: none}}, {ask: settings}, {drop: [wake]}]
        on_refused: [{set: {write_result: refused}}, {ask: settings}]
        on_fail: [{set: {write_result: not_known}}, {ask: settings}]
  # Not presses, the three that follow: what the app does about the address by itself, by the device's own word.
  # The device is asked how it stands once the settings are there, on a phone that can be woken.
  - {id: wake_look, present: "can_wake and wake = idle", effect: [{ask: wake}]}
  # Asked to be woken, and the device has no address: the push service is asked for one, and it is handed over.
  - id: hand_over
    present: "can_wake and wake = ok and wake.state = no_token"
    effect:
      - issue: hand_over
        on_ok: [{ask: wake}]
        on_refused: [{ask: wake}]
        on_fail: [{ask: wake}]
  # Not asked to be woken, and the device still holds an address: it is taken back, there and at the gateways.
  - id: take_back
    present: "can_wake and wake = ok and wake.state = holding"
    effect:
      - issue: take_back
        on_ok: [{ask: wake}]
        on_refused: [{ask: wake}]
        on_fail: [{ask: wake}]
  # ── One person's or one chat's page ──
  # A row of the general page's list opens the page of the person or the chat it names.
  - {id: open_person, per: entry, present: "showing and settings.own_any and not saving", effect: [{set: {page: own, subject: person}}, {drop: [settings, wake]}, {ask: own}], was: "btn_notifications_open_person.$entry"}
  - {id: open_room, per: entry, present: "showing and settings.own_any and not saving", effect: [{set: {page: own, subject: room}}, {drop: [settings, wake]}, {ask: own}], was: "btn_notifications_open_room.$entry"}
  # Not a press of this page: a chat's menu opens it (CSD-091 `notifications`), for the other person of a chat of two
  # and for a chat of more.
  - {id: enter_person, present: "page = general and not saving", effect: [{set: {page: own, subject: person}}, {drop: [settings, wake]}, {ask: own}]}
  - {id: enter_room, present: "page = general and not saving", effect: [{set: {page: own, subject: room}}, {drop: [settings, wake]}, {ask: own}]}
  # Not a press of this page either: the shell's way back, to the general page where it was opened from its list.
  - {id: own_back, present: "page = own and not own_saving", effect: [{set: {page: general}}, {drop: [own]}, {ask: settings}]}
  - {id: own_retry, present: "page = own and own = failed", effect: [{ask: own}]}
  # Every answer but the one that holds, "Like everything else" (`like`) among them: a press saves it.
  - id: own_set_messages
    per: mode
    present: "own_served"
    enabled: "not own_saving"
    reason: mobile.settings_saving
    effect:
      - issue: save_own
        on_ok: [{set: {write_result: none}}, {ask: own}]
        on_refused: [{set: {write_result: refused}}, {ask: own}]
        on_fail: [{set: {write_result: not_known}}, {ask: own}]
  - id: own_set_message_sound
    per: sound
    present: "own_served and own.messages_sound"
    enabled: "not own_saving"
    reason: mobile.settings_saving
    effect:
      - issue: save_own
        on_ok: [{set: {write_result: none}}, {ask: own}]
        on_refused: [{set: {write_result: refused}}, {ask: own}]
        on_fail: [{set: {write_result: not_known}}, {ask: own}]
  - id: own_set_calls
    per: mode
    present: "own_served"
    enabled: "not own_saving"
    reason: mobile.settings_saving
    effect:
      - issue: save_own
        on_ok: [{set: {write_result: none}}, {ask: own}]
        on_refused: [{set: {write_result: refused}}, {ask: own}]
        on_fail: [{set: {write_result: not_known}}, {ask: own}]
  - id: own_set_ring
    per: sound
    present: "own_served and own.calls_ring"
    enabled: "not own_saving"
    reason: mobile.settings_saving
    effect:
      - issue: save_own
        on_ok: [{set: {write_result: none}}, {ask: own}]
        on_refused: [{set: {write_result: refused}}, {ask: own}]
        on_fail: [{set: {write_result: not_known}}, {ask: own}]
  # Mute: for an hour, until tomorrow morning, until turned off; and taken off again.
  - id: own_mute_hour
    present: "own_served and not own.muted"
    enabled: "not own_saving"
    reason: mobile.settings_saving
    effect:
      - issue: save_own
        on_ok: [{set: {write_result: none}}, {ask: own}]
        on_refused: [{set: {write_result: refused}}, {ask: own}]
        on_fail: [{set: {write_result: not_known}}, {ask: own}]
  - id: own_mute_morning
    present: "own_served and not own.muted"
    enabled: "not own_saving"
    reason: mobile.settings_saving
    effect:
      - issue: save_own
        on_ok: [{set: {write_result: none}}, {ask: own}]
        on_refused: [{set: {write_result: refused}}, {ask: own}]
        on_fail: [{set: {write_result: not_known}}, {ask: own}]
  - id: own_mute_on
    present: "own_served and not own.muted"
    enabled: "not own_saving"
    reason: mobile.settings_saving
    effect:
      - issue: save_own
        on_ok: [{set: {write_result: none}}, {ask: own}]
        on_refused: [{set: {write_result: refused}}, {ask: own}]
        on_fail: [{set: {write_result: not_known}}, {ask: own}]
  - id: own_unmute
    present: "own_served and own.muted"
    enabled: "not own_saving"
    reason: mobile.settings_saving
    effect:
      - issue: save_own
        on_ok: [{set: {write_result: none}}, {ask: own}]
        on_refused: [{set: {write_result: refused}}, {ask: own}]
        on_fail: [{set: {write_result: not_known}}, {ask: own}]
  # A person only: gets through do not disturb in CIRIS. One switch, as the two it is.
  - id: own_always_turn_on
    present: "own_served and subject = person and not own.always"
    enabled: "not own_saving"
    reason: mobile.settings_saving
    effect:
      - issue: save_own
        on_ok: [{set: {write_result: none}}, {ask: own}]
        on_refused: [{set: {write_result: refused}}, {ask: own}]
        on_fail: [{set: {write_result: not_known}}, {ask: own}]
  - id: own_always_turn_off
    present: "own_served and subject = person and own.always"
    enabled: "not own_saving"
    reason: mobile.settings_saving
    effect:
      - issue: save_own
        on_ok: [{set: {write_result: none}}, {ask: own}]
        on_refused: [{set: {write_result: refused}}, {ask: own}]
        on_fail: [{set: {write_result: not_known}}, {ask: own}]
```

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| this device's notification settings | `GET /v1/self/notifications` and `PUT /v1/self/notifications`, the whole document with its `revision` (`FSD/NOTIFICATIONS.md` §2); both answer `{settings, dnd_on}`. Kept in the device's sealed store, not as a row: unsigned, in no log, on no other device. A stale revision is 409 `notifications.changed_meanwhile` with the present document; a member the device does not know is 400 `notifications.not_settings` | CIRISServer | in CIRISServer 0.7.12, the first release with it; seen on scratch nodes of that release and of `feat/notifications` @ `e4c218e24` before it, 2026-12-30 (§5). No flow yet: gap `notifications-no-flow` |
| what a ring, a message or a request does here | `tell: {show, sound, vibrate, through_dnd}` on `call_ringing`, `call_notice`, `GET /v1/calls/ringing`, and on the events below (§3 of the draft) | CIRISServer | built on the same branch, in no release. The client does it for a ring (`calls/Tell.kt`, `RingAlerts`) and for a message, a request and an invitation (`notifications/IncomingAlerts.kt`) |
| a new message, a contact request, an invitation to a room | `GET /v1/self/notifications/events`: `message {room, person, at_ms, tell}` (`person` may be null), `request {person, waiting, tell}`, `invitation {room, person, waiting, tell}` (under the setting for requests; `person` is null until it is proven who invites; `waiting` is how many wait, and each comes at most every 5 seconds), `resync` (read the lists). Nothing of what a message says; none for the person's own words from another device, for a blocked person, for an edit, or for what was written before this device joined. One event per writer and chat when many arrive, so it is no counter. An event with no `tell` is one the device shows nothing for | CIRISServer | built on the same branch (the stream as it is at `ea86ad57d`), in no release; read by the client (`notifications/IncomingWatcher.kt`), so far against a stand-in for the device |
| is the page there | `self:notifications` in `features` of `GET /v1/federation/conformance` | CIRISServer | built on the same branch, in no release; `ShellEntry.feature` reads it |
| the list of sounds | names and the numbers each is made from, in shared code beside `RingPattern`; a build step writes the files a phone's system needs | CIRISClient | built: `sounds/Sounds.kt`, four rings and four message sounds, each made from numbers. The files a phone's system needs are not written yet (step 3) |
| showing and sounding | the app, each platform's own way (`RingSound`, `RingNotifier`, `ScheduledTaskNotifications`) | CIRISClient | ring: built, with the chosen ring on a computer, an Android phone and an iPhone (the two phones' players compile and have not been heard on a phone yet). Message, request and invitation: built (`IncomingAlerts`, below); vibration is not (gap `notifications-vibration-not-built`) |
| waking a closed phone | CIRISServer's gateway, one sealed body for Apple, Google and Web Push (§4, §5 of its FSD). The app's half: `PUT /v1/self/notifications/push {platform: apns \| fcm \| web, token, sandbox?, p256dh?, auth?}` at every start and for every new address, `DELETE` to take it back, `GET` → `{on, state, platform, gateways, devices_told, handles}` with `state` one of `off`, `not_announced`, `no_token`, `waiting`, `registered`; 400 `notifications.not_a_push_address` for an address no service would take. For the open standard also `GET /v1/self/notifications/push/gateways`: who wakes phones, and the key a subscription is made with | CIRISServer; the apps' half CIRISClient and CIRISAgent | the device's half: in CIRISServer 0.7.12. The app's half: the hand-over, the switch and the state are built and run against that build with invented addresses. Android's source and receiver are built and have not woken a phone yet: that needs the publisher's Firebase settings and a gateway that runs 0.7.12. The iPhone and the open standard: gaps `notifications-iphone-not-woken`, `notifications-open-standard-not-woken` |

An app acts on `tell` where it is there and does what it does today where it is
not; the page is drawn where the feature word is there. Neither is tied to a version.

## 4. Flow (how)

1. Me › Notifications: the page asks this device for its settings and draws them.
2. The person turns Calls to "Silent". The device stores it and answers; the choice
   reads "Silent" and the list of rings goes, since a silent call has none.
3. They choose another sound for messages: it plays once, and is saved.
4. They begin do not disturb "until tomorrow morning": the page says until when,
   and offers to turn it off.
5. In a second window the same person changes something. The first window's next
   press is not saved: the page says so, and draws the settings as they are now.

## 5. QA plan

**Observed on a node** (a scratch node of CIRISServer `feat/notifications` @
`e4c218e24`, on its own, 2026-12-30; the calls of this page made by hand, not by
the app): the feature word; the owner gate (401 `auth.owner_gate.missing_bearer`
without a session); the document a device nobody changed sends; a save and its
answer; 409 `notifications.changed_meanwhile` with the present document; 400
`notifications.not_settings` naming the member; a document with only `v` and
`revision`, taken and filled in; a person's and a chat's settings kept; `dnd.now`
by hand; the names of sounds the device takes.

**The app on that node** (the desktop app built from this page's branch, the same
build of the server, on its own, 2026-12-30; each press compared with what the
device then answered): the row under Me; the rows of a device nobody changed;
calls set to silent and back; a ring chosen, heard once and held; do not disturb
for an hour, until turned off, and ended; the second call's switch; a change made
by another session of the same person, after which the next press was not saved,
said so in the device's words and drew the present settings; everything turned
off and on again. By a script kept outside the repository, not by a flow: the
no flow drives it yet (gap `notifications-no-flow`).

**A message between two apps** (two desktop apps, each on a scratch device of that
build, and a relay, joined only to each other, 2026-12-30). One wrote, and what the
other's app did was read from its own log, since a test run makes no sound and
tells the system nothing: the stream opened; a message made the device's sound
once and the notice; after another sound was chosen, that one; with messages set
to silent, no sound and the notice; with do not disturb in CIRIS, the same; with
notifications off, nothing at all. The stream there was the one of `e4c218e24`,
whose `message` is the same as today's.

**One person's page between the same two apps** (the same day). From the chat's
menu, Notifications opened the other person's page, every row "Like everything
else". A sound of their own was held by the device under that person and nowhere
else, and their next message made that sound and not the general one. The general
page listed them by the name the contact has, and the row opened the same page.
Muted, their message made no sound. With do not disturb in CIRIS on, their message
was silent, and after "Always gets through" it made their sound. Set back to "Like
everything else", nobody was left in the document and the list was gone.

**"Also when CIRIS is closed" in the app** (the desktop app of this branch on a
scratch device of CIRISServer 0.7.12, announced and joined to nothing, 2026-12-30;
a test run gives the app an invented address, which a computer otherwise never
has). Before the person said anything the device held no address. The switch on:
the device held `push.on` and the address (`waiting`, since no gateway was within
reach), and the page said so in the sentence for that word. The address taken away
behind the app's back, and the app started again: it was handed over again with no
page opened. The switch off: the address was taken back and the page said what off
means. Notifications off as a whole took it back too, and on again handed it over
again. The address stood in no log of the app or of the device. Not done: a real
address of Apple's or Google's, and a phone that is woken. Android's receiver
compiles and its rule is tested (`WakeNoticeTest`); it has not run on a phone.

**Read from source or from tests here**: every `where:` of §2.1; the page itself,
drawn and pressed against a stand-in for the device (`NotificationsPageDrawnTest`,
`NotificationSettingsViewModelTest`, `NotificationSettingsTest`); the ring doing
what `tell` says (`RingAlertsTest`); what comes in, as the device frames it, and what
the app then does (`IncomingAlertsTest`, `IncomingWatcherTest`); the desktop's sound
written once and whole to a recorder in place of the loudspeaker
(`DesktopOnceSoundTest`); requests set to "Off" (`WaitingRequestsViewModelTest`);
the line for what the phone allows against a stand-in for the phone, and Android's
rule for which of the three it says (`NotificationsPageDrawnTest`); the switch for a
closed CIRIS against a stand-in for the device and for the push service, with a
hand-over and a take-back that are refused or get no answer (the same test, and
`PushRegistrarTest`); one person's and
one chat's page, drawn and pressed against the same stand-in for the device
(`NotificationsOwnPageDrawnTest`).

**Not done.** A ring between two devices with the machine as the ear (a test must
hear what the loudspeaker plays). Then:

* a call with Calls on "Ring", "Silent" and "Off": rings, shows without a sound,
  shows nothing; the caller's screen is the same each time;
* do not disturb in CIRIS: a first call is silent, a second within three minutes
  rings; a person set to silent stays silent on the second call;
* a person's own ring on a call, and their own sound in a group that makes a sound
  (in a chat of two it was heard, above); a chat of more than two, muted;
* a message with the app in front: nothing in the open chat, the sound alone on
  another page (in tests here; a run cannot say which window a desk has in front);
  a muted chat; a request and an invitation on the candidate's stream, with `waiting`;
* the sound out of a loudspeaker, by a machine that hears it;
* the chosen ring and a message's sound on an Android phone and on an iPhone, heard;
* the phone's own question and the way to its settings on an Android phone and on an
  iPhone: both compile, and neither was pressed on a phone. The question is the
  system's, so a person answers it and no test does.

## 6. Status and asks

Building: the general page, and the page of one person or one chat, are drawn and modelled (§2.1), on a device that serves them; what comes in is told while CIRIS runs; the switch "Also when CIRIS is closed" and the hand-over of the address are built for every push service at once, and Android's receiver with them; six gaps say what is not built (CIRISClient#759). Open, each with who decides:

1. **Do "Start over" and "Erase everything" take the settings along?** They lie in
   the store both empty, so they should. Decides: CIRISServer, which tests it before
   it says so.
2. **When the phone's own permission is asked.** From this page, by the button
   beside the switch, and never at the first start of the app, where a person cannot
   yet know what for. CIRISServer reads it the same way. Decided: the client lead.
   Built so (`btn_notifications_system_ask`). After a no the button is the way to the
   phone's settings and not the question again: Android would put its question a
   second time, and a button that reads as the first would be the one that ends it
   for good.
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
4. **The sounds.** Built (`sounds/Sounds.kt`). Names: for calls `default` (today's two tones), `bell`,
   `pulse`, `soft`; for messages `default`, `chime`, `tick`, `soft`; `none` for
   vibration only. Made from numbers, so no file comes from anywhere else. Decides:
   the client lead; the owner hears them before they ship.
5. **The doors.** The line in a chat's menu (CSD-091) is built. A row on a person's
   page on People (CSD-005) is not (gap `notifications-no-door-on-people`): a change
   to a gated card whose model is the largest here. Decides: the client lead.
6. **Where the row stands under Me.** After My devices, an entry of its own.
   Decided: the client lead, in CSD-149's map (§2.7, §2.11).

Asks, one repo each:

* **CIRISServer**: the answer to question 1; then step 1 of its draft.
* **CIRISAgent**: when step 2 is near, the parts only an app project can hold: the
  iPhone extension's target, the push entitlement and the shared container, Google's
  library and its config file (CIRISAgent#1495).
