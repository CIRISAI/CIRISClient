# CSD-134 — Calls (a room's live streams, and whether this one is saved)

**CSD**: CSD-134 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.2) · **Origin**: Eric's direction, 2026-11-04, via CIRISEdge
**Reads with**: CSD-091 (the room a call starts from), CSD-103 (Chats), CSD-106 (seating a new member: the quorum item), CSD-088 (the first-run rung that says what a watcher sees of a call)
**Design**: CIRISEdge `FSD/AV_CALL_API.md`; CC 5.3.3.2 (group calls), CC 4.5.13 (the choice as data)
**Scope (Eric, 2026-11-10)**: calls with N participants, audio and video, with every option the routes expose. The routes in §3 are CIRISServer's proposal for 0.5.246 (CIRISServer#859), adopted here with the changes in §6
**Flow**: unwritten. The screen, capture and codecs are built on every platform (§2, Built); no flow file drives a call yet

> **SCOPE.** A card, not a section of CSD-091: a call belongs to a room of any
> size, and CSD-091 is the two-person chat. CSD-091 gains one row, the Call
> action in its header. This card owns the call itself and the save choice.

```yaml csd:stage
stage: sketched
day_one: true
owner: CIRISClient
```

## 1. Mission (why)

**A person in a room can talk and be seen by that room, knows who else is there, and
decides whether their own stream is saved.**

Falsifiable: nobody joins a call without being told, before they publish, whether streams
in this room may be kept; nobody's stream is saved except by them; and a person who asked
to save is never left believing it saved when it did not.

Two rules shape it:

* **CC 5.3.3.2** — a call is each member's `live_stream` in the room. There is no call
  row and no new wire. Joining is presence, not admission: any active member may join.
* **CC 4.5.13** — "save this call" is a `choice` item whose write is the kept stream,
  with benefit, downside and an impact derived from the family model. A saved call has
  `history_on_join: full` (CC 5.1).
* **CC 5.3.3.2.5** — each stream is kept only by its own publisher, because it carries only
  that person's voice and picture. "Save this call" saves YOUR stream and never anyone
  else's. The room's policy may forbid keeping and never requires it. Joining is informed,
  and consents to nothing beyond being in a room where others may keep their own streams.

## 2. Surface (what)

```yaml csd:surface
surface: null
flow_only: true
screen: Call                      # ui/screens/CallScreen.kt; entered from UserChat's btn_chat_call
scopes: [agent, family, local_community, global_communities, global_commons]
entry: "the Call action in a room's header (CSD-091, and the room view of CSD-103)"
exit: "back to the room the call was started from"
```

| Control | What it does | Note |
|---|---|---|
| Start or join | Publishes this device's stream in the room's call (`POST /v1/chat/{room}/call`) | Asks for microphone, and camera for video, at first use. The Call action reads Join while a call is live |
| Tiles | One per person, keyed by their key: everyone in a grid, or one large and the others in a strip (§2.8) | A picture whose frames stop goes, and the initials stand in its place. That someone's video is paused is said in words with their name, so a frozen face is never the only sign |
| Participants | Everyone attending, and who has their camera on, is talking, or is quiet: the People panel (§2.8) | From the call's attendee list and its join and leave events |
| Mute, camera off | Stops sending that source | Local and immediate; nothing is recorded about it |
| Receive quality, per member | Asks for less of one member's video (`POST …/call/layers`) | Changes only what this device receives, never what others get |
| Leave | Ends this device's stream (`DELETE /v1/chat/{room}/call`) | The call goes on for the others. Rejoining starts a new stream |
| Save my stream | A `choice` item, this person's own stream only; absent where the room forbids keeping | **Not offered** until CIRISPersist#1067: More says so in words, and there is no control that can't act |
| Ask others to save | Optional: a request item to each publisher, each answering for their own stream | With saving |

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: x_private:call_participants
    use: display-only
    type: unconfirmed
    example: "Ada, Sam"
    renders: "who is in the call now, from the reachable set (CC 5.3.3.4): node-local, never an attestation, never logged"
    tag: card_call_people_sheet
  - ceg: x_private:call_save_state
    use: display-only
    type: unconfirmed
    example: "not saved"
    renders: "always on screen while in a call: whether MY stream is saved, and which others' are. Never absent, so silence never reads as either"
    tag: txt_call_save_state
    blocked_by: "CIRISPersist#1067"
  - ceg: x_private:call_save_choice
    use: emit
    type: unconfirmed
    example: "dont_save"
    renders: "a choice item with benefit and downside on each option. While unavailable it is not drawn: More says 'Saving calls isn't ready yet.' (txt_call_save_unavailable). A refused keep (`keep_deferred_cirispersist_1067`) is said in words, and the call goes on unsaved"
    tag: "proposed:opt_call_save_mine"
    blocked_by: "CIRISPersist#1067"
  - ceg: x_private:call_room_may_keep
    use: display-only
    type: unconfirmed
    example: "Others in this room may save their own streams"
    renders: "stated before this person publishes: whether streams in this room may be kept. A later joiner reads a kept stream only from the epochs whose keys they hold"
    tag: "proposed:txt_call_room_may_keep"
  - ceg: x_private:call_visible_to_watcher
    use: display-only
    type: unconfirmed
    example: "A watcher can see this call"
    renders: "at Hide when I talk, calls run on unhidden connections: stated before joining, as the first-run list states it"
    tag: "proposed:txt_call_not_hidden"
```

```yaml csd:states
loading:   {tag: state_call_connecting, renders: "the room's name with 'Joining the call…' under it, Back and Leave. Not built: the two facts a joiner must see before publishing (whether streams here may be kept, and whether a watcher can see this call)"}
empty:     {tag: state_call_alone, renders: "'Waiting for others to join.' Joining alone is valid; others in the room see the call on their Call action"}
error:     {tag: call_microphone_denied, renders: "the named refusal in words: no microphone permission, not a member, or this device's privacy setting has no calls"}
populated: {tag: call_screen, renders: "the stage (§2.8): the people, one line under the name, one notice at a time, the controls and the save state"}
```

| State | Behaviour |
|---|---|
| Always hide when I talk, or an anonymous identity | Calls do not exist there: no Call action, and no empty shape where it would go. A refusal token from a stale route is said in words |
| Hide when I talk | Calls run, unhidden; the line above says so |
| Traffic limit, or the service ladder shedding | Video drops before audio. That their video is paused is said in words with their name, so a frozen face is never the only sign |
| A receiver asks for less | `set_layer_policy` per member; never changes what others receive |
| Member removed mid-call | The room's Remove rolls every stream's key: that person's tiles stop, and they are told |
| Late joiner | Joins a call already live and sees every current publisher's tile; earlier frames are not replayed |
| Member added mid-call | The room seats them (CSD-106; in a room of three or more, a majority of current members must approve), the epoch rolls, and nobody sees a gap |
| A leaver rejoins | A new stream: a new tile, never the old one resumed |
| Somebody joins or leaves | A voice that arrives is played, whoever comes or goes. The call's key rolls when somebody comes into the call for the first time (not when a person who left comes back), and Edge then numbers every stream from 0 again, so a repeat is told by epoch and `chunk_seq` together; and a voice whose packets are all refused for a second is taken again, with a line in the log (`CallAudio`) |
| Service tier changes | Video drops before audio, person by person, and is said as above. The tier itself is not shown: no node since 0.6 says it (§3) |
| The phone is locked, or another app comes to the front: iPhone, in an app whose `Info.plist` names `audio` under `UIBackgroundModes` (this app's does) | A call this person has started or joined goes on with its sound (that entry beside the call's own audio session). iOS shows its own sign that the microphone is in use, and nothing hides it. A muted microphone stays muted. The camera is let go, as iOS stops it anyway: its picture goes on the other side within 3 seconds and the initials stand in its place, as for a camera turned off, never a frozen face. On coming back it opens again by itself if it was on. The call ends as always, when the person leaves or the other side does; then the microphone, the loudspeaker and the audio session are let go, so the app is not kept awake without a call. Ringing while the app sleeps is not part of this |
| The app goes to the background: Android, a browser, and an iPhone app without that entry | The client is also built into other apps, and iOS stops one without the entry after some seconds, call and node with it: so there the call is left at once, as on Android, and does not break off without a word. The entry is read from the running app, once (`hostBackgroundModes`); missing, or not a list with `audio` in it, counts as without. The call is left, and the others see `attendee_left` with `left: backgrounded` (agreed by CIRISServer and CIRISEdge, 2026-11-10). Before joining, the screen says so; coming back to the call's page offers Call again, which is a new stream. Android would need a service of its own to go on. **Not built: no host app calls the node's `ciris_server.enter_background(deadline)`; the app's own leave carries the word** |
| A desktop window loses focus or is minimised | Not the background: the call goes on, and nobody is told anything. A desktop app leaves a call only when the person presses Leave or the app quits (a quit with no leave reads as `lost`, as below). The background rule is Android's, a browser's and an iPhone app's without the entry above (CIRISClient#584: switching windows on Windows logged `[leave] reason=BACKGROUNDED`, and the other side saw the leg go down) |
| Why someone left | `attendee_left.left` is `left` (chose to), `backgrounded`, `removed` (taken out of the room: the epoch rolls, their tiles stop) or `lost` (links died with no leave seen, about 160–240 ms on real links). `left`, `backgrounded` and `removed` are said in words, with the person's name, in the notice (§2.8), and so is a word this client does not know, which reads as lost. The node's own `lost` is not a departure: the node keeps that person on the call, so their tile stays and reads "Reconnecting…" (§2.4). For the others, their media tile goes when they do: on 0.6 `attendee_left.member` is the person's key while their media came from their node, so the tiles of that person's nodes go with it, and no "connecting" tile stands in for them while `in_call` catches up; an `attendee_joined` from them clears the departure. **Who is who, and who is named (0.6, CIRISServer 2026-12-05):** every call event's `member` is the person's room key, the same string as `in_call.people[].room_key`; node keys ride only in `node`/`nodes`. Tiles, departures and who was rung are keyed by that room key. `person` is their fed-ID, sent only when the node has opened that room key's binding (or the room is public), and is used for the name alone, matched against contacts; absent, the tile reads "someone in this room" and nothing is guessed. A node that sends no `room_key` is keyed as before, by `person`, else `member`. This device's own leave carries the same value as the socket's close reason, so "you were removed" is never shown as "you left" |
| App killed before its callback | Nobody says anything; the others see `lost` once the links close, and that person's tile reads "Reconnecting…" until the call ends or they leave (§2.4). `backgrounded` is the polite path, `lost` the floor |
| The link to someone drops | "Reconnecting…" (`txt_call_tile_reconnecting.<member>`), under the name where they are the only other person and on their tile where there are more, while the node is trying again, and stops saying it when the link is back. They are not removed and nobody is told they left (§2.4) |
| Remote client (the node is elsewhere) | Not backgrounded by its app: its node sees the socket close and reports `left` for a clean close, otherwise `lost` |
| Remote client (the node is elsewhere) | Works over the same route, on that connection's bandwidth; labelled if it is the limit |
| No camera or denied | Audio-only, stated; the call is not refused |
| The screen would turn itself off during a call | Kept on while the call's page is in front and the call goes on, from the join to its end. **Android:** with voice alone too, because a screen that turns off is the background there, and the background ends the call. **iPhone:** only while a picture is there, this person's own camera or somebody's picture or screen; with voice alone the phone may sleep and the sound goes on. In an iPhone app without `audio` under `UIBackgroundModes` a phone that sleeps ends the call, so there voice alone keeps it on too, as on Android. **A computer and a browser:** nothing is kept. Given back at once when the page goes, the call ends, or on an iPhone the last picture does. On another page the call bar keeps nothing on (`keepsScreenOn`). It asks for no permission, and the button that turns the screen off works as ever |

**Where on the screen each of these stands is §2.8.** The paragraphs from here to §2.7 were written for the screen before
the stage and keep what each line says and when.

**Built (client 0.5.241, for CIRISServer 0.5.246 on Edge v45.0.0).** The Call action in a
room's header (`btn_chat_call`), shown only when the node declares `chat:call`
(`Capability.CHAT_CALL`). The screen offers a voice or a video call (`btn_call_voice`,
`btn_call_video`) and asks for what that call needs at that moment, never at launch
(`platform/CallMedia.kt`, `callPermissionStep`):

| Call | Asks for | If refused |
|---|---|---|
| Voice | Microphone | No call: `call_microphone_denied`, with how to turn it on and `btn_call_try_again` |
| Video | Microphone, then camera | Microphone refused: no call. Camera refused or missing: a voice call, said (`txt_call_audio_only`) |

| Platform | Microphone | Camera |
|---|---|---|
| Android | `RECORD_AUDIO`, in the library manifest, `android.hardware.microphone` not required | `CAMERA`, already declared for QR |
| iOS | `NSMicrophoneUsageDescription` | `NSCameraUsageDescription`, now naming video calls |
| Desktop | No permission to ask for: the step checks that a microphone line exists (none: `call_unavailable`, `no_device`). macOS shows its own prompt when the device is first opened | Opened only when its picture is sent; none or refused: `txt_call_video_unavailable` |
| Web | `getUserMedia` is the prompt: the microphone is opened once before the call and let go. Refused: no call, and Try again asks again | Asked by the browser when it is first opened to send; refused: `txt_call_video_unavailable` |

A second refusal in one attempt counts as a refusal, because Android reports a
once-refused permission as still askable. Until 0.5.241 desktop and web answered "no
capture on this platform" at this step, so the capture behind it was unreachable from the
screen. An agent build's own iOS host (`apps/ios`) needs the same two Info.plist keys.

**The call itself.** Joining shows `state_call_connecting`, then the call: one tile per
person (`row_call_tile.<member>`, inside `card_call_tiles`) with their picture, or their
initials, and their name; one picture per stream (`media_call_video_<stream>`), a member's
camera and their screen being two; `state_call_alone` while nobody else is there;
`btn_call_mute`, `btn_call_camera` (only in a video call the node carries video for, and
only while this device has a camera), `btn_call_leave`. A refused join is the server's reason
in words (`state_call_refused`). A join with no answer that can be read (no answer, or an
error with no reason id) is not said as a refusal: "The call couldn't start. Try again."
(`txt_call_not_started`), with Call again. The person who presses Leave is back in the
room's chat at once (§2.8). A call that ended in any other way says why on its page
(`state_call_left`), with Call again (`btn_call_rejoin`) unless this person was removed;
each other member who left is named in a notice (`row_call_departed.<member>`). No
microphone or speaker once in the call: `txt_call_audio_unavailable`, with Try again ("A
camera or a microphone that does not start", below). Leaving the screen while joining or
joined keeps the call,
which is then the call bar on every other screen (§2.3, CIRISClient#500). On Android and
in a browser the app going to the background leaves the call, from any screen; on an iPhone the
call goes on with its sound and the camera rests where the app's `Info.plist` allows it (§2: `UIBackgroundModes`
with `audio`) and is left like on Android where it does not; and on a desktop a window losing focus or being
minimised changes nothing (`ActiveCalls.backgroundLeavesCall`, `cameraRestsAway`, CIRISClient#584).

**Capture and codecs.** Audio is Opus on every platform. Video:

| Platform | Capture | Sends | Decodes |
|---|---|---|---|
| Android | Camera2, MediaProjection for the screen | AV1: a hardware encoder that runs this size and rate, else libaom in software. H.264 (MediaCodec) only where libaom does not load | AV1: hardware, else libaom, else the platform's software decoder (Android 10+); H.264 |
| iOS | AVFoundation; ReplayKit for the screen, this app only | H.264 (VideoToolbox). **Being built:** AV1 by libaom, as on Android | H.264; AV1 where the device has a hardware decoder. **Being built:** AV1 by libaom |
| Desktop | The bundled FFmpeg: camera, a screen or one window. No screen share on Wayland | AV1 (SVT-AV1); H.264 only with Cisco's library, below | AV1; H.264 only with Cisco's library |
| Web | `getUserMedia`, `getDisplayMedia` | AV1 where WebCodecs encodes it here, otherwise H.264 | Both, where WebCodecs has them |

**AV1 both ways (Eric, 2026-11-26).** A desktop sends AV1 and shows H.264 only with
Cisco's opt-in library, so a phone that sent H.264 was shown as no picture on a desktop,
and a phone without hardware AV1 showed no picture from one (the call check against
0.5.254, run 45832940789: Android and the Linux desktop, frames both ways, no picture
either way). Phones therefore send and show AV1 whatever their hardware: libaom 3.15.3,
real-time and 8-bit only, built from the signed release by `packaging/aom/build_libaom.sh`
and linked into `libciris_aom.so` (Android: about 2.3 to 3.2 MB per ABI). Every client
must decode AV1 (CC 5.3.3.2.1), and now every one does. H.264 is still decoded where a
device can, for clients before 0.5.243.

**A phone's picture gets the bits it is asked for (2026-12-26).** Up to 0.8.0 every phone whose
AV1 comes from libaom sent about a tenth of its target, at the coarsest quantizer: the shared C
(`ciris_aom.h`) told the encoder that a picture lasts one microsecond, and it shares the bits
out by that alone. A camera asked for 400 kbit/s at 480x640 sent 39, and the other person saw
smeared blocks. An Android phone with a hardware AV1 encoder, desktops and the web do not go
through it. Now the length is that of the rate aimed for; a camera that gives fewer pictures
sends less than its target. `AomIosTest` holds it in the `ios-kotlin` job with a picture that
moves and has noise; on Android the same C is compiled and not run by a check.

**What pictures at today's size are asked for, and when** (0.8.2; `CallBitrate` is the one place).

| In this call | Camera | Shared screen |
|---|---|---|
| The node has sent no `video_limits` yet, or its server sends none (0.7.9 and older) | 80 kbit/s from a phone, 70 from a computer, and nothing changes it: the voice comes first | 50 from a phone, 800 from a computer |
| From the first `video_limits` on | §2.9: at most 400, down in steps by the node's word, and larger pictures with their own start | §2.9: at most 800, the same |
| `large_frames: false` while somebody is linked: an older device is in the call | as in the first row, until it says `true` | as in the first row |

The first event decides and no version. What has been said stands for as long as the socket does: a rate that is not
named any more is not a reason to jump. A new socket (a new join, a call that was replaced) begins in the first row again.

The third row is a safety net. A device on 0.7.9 throws away for good sound that comes late, and the node is to see to that by
itself: while such a device is in the call, `target_bps` stays as low as is safe for it: 130 kbit/s, which are the voice's 50 and a
phone's 80, on every way there (CIRISServer, 2026-12-26; from 0.7.10). It counts the app's bits. The app then goes by `target_bps`, and it takes the voice off that first (`SendSplit`, §2.9). In this row a stream is
paused only where less is left for it than it asks for here, and not under §2.9's 150 and 100: those are for the picture of 400.
With nobody linked (`path: null`) `large_frames` says nothing about anybody: the row stays the one before. `member_older` comes
about 20 s after the link and is for the notice alone (§2.7).

**The keyframe limit of phones holds at these rates too** (`CIRIS_AOM_KEYFRAME_PCT`, 480x640, 15 pictures a second, 20 s, on a
Mac, 2026-12-26). At 150, 250 and 400 kbit/s the picture as a whole is as good with it as without (32.5, 33.4 and 34.0 dB for
an ordinary film). Its largest keyframe is 1.4, 2.3 and 3.7 kB, and without the limit 3.7, 6.3 and 11.0. In the busiest film, at a
hard cut, it is 3.9, 6.7 and 11.3 kB, and the first picture without it 85 kB at 400. The keyframes themselves are softer (30.5 dB
for 33.4 at 400), and the pictures after them make up for it. Not measured: a phone's speed at 400, and faces.

**Voice first: where nothing follows the line.** A phone's
camera is asked for 80 kbit/s, a computer's for 70. On CIRISServer 0.7.9 with both sides sending
over 0.6 Mbit/s, 60, 100 and 150 from each stayed whole and 200 silenced the call for both, so a
computer that sent 400 silenced the phone it talked to. There a picture costs 2.4 to 3.6 times
its size on the line: 100 needs 520 to 540 of the 600 with the voice, 80 about 450, and the
voice needs that room. The picture is clearly better than what phones sent before (a moving film
at 480x640: 30.8 dB from a phone, 32.1 from a computer, 28.0 before; 34.1 at 400), and a
computer's is softer than it was. A large keyframe is what a slow line chokes on. A phone's is
limited (`CIRIS_AOM_KEYFRAME_PCT`): 0.9 kB in that film, 1.8 at a hard cut in the busiest one
tried. A computer's (SVT-AV1, `SVT_SMALL_LINE`) is 1.3 kB for the first picture and at most 2.3
later, 3.2 in the busiest film, where it also sends 138 kbit/s for the 70 asked; up to 0.8.0 its
first picture was over 20 kB.

**A shared screen.** A computer's is asked for 800 kbit/s: text needs it, and one person chooses
it. A phone's is asked for 50, which gives what phones sent before, to the eye and by number, no
better and no worse: a page full of small text cannot go below about 330 kbit/s, a film in a
window about 240, because the encoder is at its coarsest long before. So a phone's shared screen
stays coarse where the node says nothing about the line. **Either can silence a call on a line of 0.6 to 1 Mbit/s, a phone's
too, in 0.8.0 and in 0.8.1**: camera and share together do not stay within the 150 kbit/s that
line carries beside the voice. An iPhone shares only this app's own pictures (ReplayKit).

**Pictures are dropped, never lined up.** A picture that takes longer than its
turn is dropped before the encoder: both phones encode on the camera's own thread and take only
the newest picture, so none line up and the voice is not held up (`SlowEncoderTest`, with an
encoder that needs 150 ms; the phones' own dropping is by reading). **Not measured yet:** the
encoder and its heat on a real phone, and a slow line with a real phone.

**The camera is open while the person has it on in a video call (Eric, 2026-11-26).** It
opens at the join, and the person sees their own picture (`media_call_self`, "You") while
the call connects; frames go out only once the node says `ready`, and the first one sent
is a keyframe. Until `ready` the screen says it is connecting (`txt_call_connecting`); after 20 s with no `ready` and no `media_path_failed`, it says the call has reached no one and the other device may be offline (`txt_call_not_reached`), since a call that never connected must not look like one that did (Eric, 2026-11-26).
Camera off, a call over the video limit, no encoder, leaving, and closing the screen each
release the device, so its light is on only when someone, the person included, can see the
picture. Found on Eric's first real call (2026-11-26): no route to the other node, so no
`ready`, and a screen that read "Your microphone and camera are ready" over a call that
sent nothing. Tiles are named from the join answer's `attendee_people` (each node's owner,
through contacts), not "Someone". Turning the camera back on opens it again
(a browser may ask again), and the first frame sent is a keyframe.

**A camera or a microphone that does not start says so, with Try again (CIRISClient#633).**
A call on a Linux desktop had its camera held by another program
(`/dev/video0: Device or resource busy`): the log said so, and the screen said only that
video "isn't available on this device yet", with no way to ask again (`btn_call_camera`
is not drawn while there is no camera). The line is the same one, `txt_call_video_unavailable`,
and its words and its value now follow what the platform's own error said:

| What the platform said | The line | The tag's value |
|---|---|---|
| A camera is there and its error is "in use" | "The camera couldn't be started because another program is using it. Close that program, then try again." (`mobile.call_camera_in_use`) | `in_use` |
| A camera is there and did not open, for any other error | "The camera couldn't be started, so the others can't see you." (`mobile.call_camera_not_started`) | `not_started` |
| No reason: no camera, no encoder, or a platform that gives none | The line as it was (`mobile.call_video_unavailable_here`) | empty |

**"In use" is said only where the platform's error is that, never as a guess.** Today that
is Linux alone: a V4L2 device another program is streaming from answers `EBUSY`, which
FFmpeg hands back as its own code, and the reason is read from that code, not from the
text (`cameraFailureOf`, `DesktopCapture.kt`). One device answering `EBUSY` is the camera
in use whatever the other nodes said, since a camera's metadata node is listed beside it
and never opens. Windows (`dshow`) and macOS (`avfoundation`) give no code that means it,
so the same fault reads there as "couldn't be started"; Android, iOS and the web hand
back no reason at all and keep the general line. In test mode the value is still the
supplied file's refusal (§6). **Try again** (`btn_call_camera_retry`) is under the line
whichever it says, and asks the device once more; the line goes when the camera opens.
**A camera that stops during the call is closed, and says the same** (`not_started`, with Try again): the device gave an
error, or no picture for five seconds (desktop, `FfmpegCaptureSource`). The person's own picture goes with it, since one that stands
still looks as if the others saw it. A shared screen whose device gives an error is no longer shared; one that only gives no picture
is, since nothing may move on it. "No picture yet" is neither: macOS says it between any two pictures, and the app reads on.
Sharing a camera another program holds is not built: a direct V4L2 open cannot, and it
would need PipeWire's camera portal, which is its own question.

The microphone is the same line as before, `txt_call_audio_unavailable`. A microphone
that is there and does not start when the call's audio does (desktop: Java Sound opens
the line at that moment, and throws) reads "The microphone couldn't be started, so the
others can't hear you." (`mobile.call_microphone_not_started`, value `not_started`);
the call goes on and the others are still heard. That failure was not caught before: it
ended the watcher of the call's state, so the call had no sound either way and nothing
said so. No platform's error says another program has the microphone, so that is never
said of it. **Try again** (`btn_call_microphone_retry`) asks for the microphone and the
speaker once more. It is not drawn where the platform has no Opus codec, which no press
brings.

**Run:** the reason's rule and the two Try agains by unit test (`DesktopCaptureFailureTest`,
`CallViewModelTest`, with devices that do not open in place of real ones). **Not run:** a
real camera held by another program on any desktop, and a real microphone line that
will not open.

**A microphone that is open and gives nothing says so too.** It opens, no error comes, and
no sound does. Where the platform's microphone gives a piece every 20 ms as long as it
works (`AudioSource.steady`; iOS today), two seconds without one put the same line up,
`txt_call_audio_unavailable` with `not_started` and Try again, and the node is told that
this device sends no sound. The line goes when sound comes. Mute is not that: a muted
microphone still gives its pieces, and they are not sent. On the other platforms a silent
microphone is not told yet.

**The sound on an iPhone starts, and starts again when the system stops it.** Microphone and
loudspeaker are one engine (AVAudioEngine with Apple's voice processing, which takes the echo
out). On an iPhone 14 with iOS 27.2.1 the system changes the engine's configuration a tenth of a
second after its start and stops it, and the start itself reports success. The app did not
listen for that, so a call had no sound either way and nothing said so; this way of starting is
in every version from the first with calls to 0.8.0. Now the engine has its player and the
microphone's tap in place before it starts, and it is put together and started again after a
change of configuration or of route, the end of an interruption, the app coming to the front,
and a reset of the system's sound: once the system's changes have been still for a tenth of a
second, and if that does not hold after 0.3, 1 and 2 seconds and then every five, for as long as
the call lasts (`RestartPace`). It never gives up, since that is a silent call; while it stands
still the page says so, with Try again (above). A call that ends in the middle of that gives the
audio session back. Other iPhones and other versions of iOS were not measured. **Run on that
iPhone:** the engine as it was, six calls, nothing either way, and the page now says so; the
engine as it is, calls started from either side, muted from the start, after being in another
app, and two minutes long, all with sound both ways. At opening iOS sends five changes in a
bunch within a tenth of a second; an engine started again after each one of them needed up to
five starts, and with one start after the bunch each of eight calls needed one. A video call
from either side showed pictures on both pages, with sound beside it, and let the camera and the
microphone go at the end; how good the picture is was not looked at, and this app sends the
front camera only.

**What the sound really does can be read.** Counting the pieces that arrive says nothing
about the loudspeaker. `CallMediaDevices.sound()` gives what is behind it (`SoundFacts`:
whether the engine runs, how many pieces were played and how many the microphone gave,
restarts, rate and channels, route, volume; in test mode also how loud the mix is). A line
of it goes to the log when the sound starts, every ten seconds, and when it stops, in the
released app too: numbers, no sound and no name. In test mode it is also on the tile.

**Video is for two people, and for up to four where every device says so** (Eric, 2026-11-10; CIRISServer `fe0a93ec`; the
second half settled with CIRISServer 2026-12-26, in its 0.7.10).
The node says whether a call carries video and shared screens: `video_allowed` and `video_max_people` in the join's answer, the
`video_allowed` event on each change, and a refusal (`publish_refused`, or of a share) if the event was lost. While it doesn't,
this device sends audio only, releases its camera, ends its share and says why. When it does again and the camera is still on,
it sends again without being asked (Eric did not rule on that; the server's commit describes it). A share does not come back by
itself: the person presses again.

* **What this device says:** `"video_people": N` in every join: it shows the video of a call of that many people, itself counted, and
  goes by `target_bps` (§2.9). An older node reads past it. The smallest number in the call counts, and a device that says none counts
  as 2. N stands in one place per platform (`videoPeople`): **4 on an iPhone, on Android and on a computer, 2 in a browser.** Four
  is what was played: two calls of four people on 2026-12-27, each of ten minutes, with a Mac, an iPhone, an Android phone and a
  Linux laptop, everybody linked directly (Eric the same day: "We can do up to 4 person video calls"). A call of four in a browser was
  never tried, so a browser says 2, and a call with one in it carries video for two. Not tried either: a weak or a 32-bit Android
  phone in a call of four, Windows in a real call, and four people who don't all reach each other directly.
* **Somebody joins:** the node waits up to 5 s for their number, and the pictures go on. Then it says `allowed: false` once, and
  `true` again when that device leaves.

| The node says | The page says, always a sentence and never an id (`txt_call_video_limited`) |
|---|---|
| `cause: call.video_all_must_update`: a device said no number | "Somebody in this call needs to update CIRIS. Until then, it's voice only." Once `member_older` names who (§2.7), only that line stands, with "Video is off until then, too." after it |
| `call.video_two_people_only`, with the cause `call.video_device_limit` or none: more people than somebody's device or the node takes | with `max_people` 2 and no cause the sentence there always was, "between two people for now"; with `max_people` 2 and the cause `call.video_device_limit`: "One device in this call can show video and shared screens only between two people, for example because CIRIS runs in a browser there. This call has more, so it's voice only." (`mobile.call_video_device_two`; one such device turns the pictures off for everybody, and no version is blamed for it); over 2 "Video and screen sharing work in this call with up to {count} people. More are here, so it's voice only." |
| any other `reason_id` | "This call isn't taking video right now, so yours isn't sent." |

* **A refusal with a `reason_id` stops the camera and the share, whatever the reason.** One without is about a single frame (too
  large, not readable), and sending goes on; `call.not_joined` is about a call that is over.
* **Nothing is stuck.** Of the first two rows the node takes itself back. Of the third it may never: there the camera's control and Share
  stay, the camera's reads "Start video", and a press asks once more by sending.
* **A share the node ends:** the mark and its Stop go at once. Where the sentence names no screen sharing, "This call isn't taking a
  shared screen right now, so yours isn't shown." stands for 8 s before it. The same sentence stands for a refused start whose reason this app
  has no words for.


**H.264 on desktop comes from Cisco, and is the person's choice.** The desktop app does
not use the H.264 code inside the bundled FFmpeg. A switch in More
(`state_call_h264`: `txt_call_h264_state`, `btn_call_h264_on`, `btn_call_h264_off`) is off
until the person turns it on. Turning it on downloads Cisco's OpenH264 2.7.0 library for
this machine from `ciscobinary.openh264.org`, checks it against the SHA-256 Cisco
publishes, and loads it; turning it off deletes it. The request carries nothing about the
person. Cisco's binary licence sets three conditions this screen meets: the person can
turn the codec on and off here; Cisco's sentence is shown beside the switch, in English
in every language (`txt_call_h264_attribution`); and the licence can be read in full
(`btn_call_h264_licence`, `txt_call_h264_licence`). With the switch off a desktop still
sends and shows AV1. It shows no picture from a member who sends H.264, and says so with
their name for as long as their frames come: "{who} is sending H.264 video. Turn on H.264
video to see it." (`txt_call_h264_needed.<member>`), with More beside it, where the switch
is. It names those who have a tile on the stage: frames from anybody else would have no place to be seen. Not run:
loading the library on macOS or Windows.

**Sharing.** `btn_call_share` lists what can be shared (`btn_call_share_pick_<id>`; phones
and the browser use the system's own picker), `txt_call_sharing` and `btn_call_share_stop`
while sharing. CIRISServer 0.5.246 refuses a share by name (`call.share_unavailable`,
shown at `txt_call_share_refused`) until Edge 45.1. Where this device cannot share:
`txt_call_share_unavailable_here`.
**In a call of three people or more one shares at a time:** while somebody else does, Share is not offered, and More says "One person
shares at a time. You can share when {who} has stopped." (`txt_call_share_one`; of the person's own other device only the first half). The
node has no such limit, so two can begin at the same moment: the first stands large, and the other is a tile that is
picked by a press (`btn_call_show_share.<stream>`). Where the strip has too few places one's own picture gives way to it.
A stop with nothing live is stopped, not an error: 0.6.0 answers 200 `{stopped: null,
already_stopped: true}` (CIRISServer), and the earlier 0.6 wheel's 409 `call.no_share` is
read the same way. A 0.6 node ends the share when its frames socket closes, and this device
closes that socket before the DELETE, so the DELETE often finds nothing live.
A picture (`media_call_video_<stream>`) is drawn only while its stream lives: it goes when
the node says the stream ended (`stream_ended`, `share_stopped`, a leave or a replace naming
it), and when no frame has reached it for 3 s, so a stopped share or a camera turned off is
never left on screen as a frozen last frame. A share's frames never stand in for the
member's own stream on their tile.

**0.6.0, as CIRISServer states it (2026-12-06).** A call carries audio for up to the node's
`max_people` (four on 0.6.0) and video and screen share for up to its `video_max_people`
(two on 0.6.0); the client reads both from the node and never from this card. A
`POST …/call` made without a ring having been heard joins the room's newest recent call
rather than opening a second one. `GET /v1/chat/{room}/call` lists no streams on 0.6.0:
streams are learned only from `stream_added` on the frames socket, which the node also
sends to a member who joins while a share is live, so a late joiner learns of the share
without a list. Tiles and pictures are named the way the chat names a sender: the
contact's name, else "Member {key}" with the short key of the person's fed-ID (the scheme stripped), so that a key is
never a name by itself and two members this device doesn't know yet are told apart; "Someone
in this room" only when the call names no key at all.

**Ringing (CIRISServer 0.5.255; Eric, 2026-11-27).** Someone who joins a call in a room
with nobody else in it rings every other person in the room. While signed in to a node
that declares the feature `chat:call:ring`, the client holds `GET /v1/calls/events`.
A node without it (0.5.254) rings nobody, so the client offers no alert choice there
and holds no ring stream. A ring shows as a banner
over whatever screen is open, never a dialog (`card_call_incoming`,
`row_call_incoming_<room>`, with `video` or `voice`): "{who} is calling", Answer
(`btn_call_answer_<room>`, which opens this room's call and joins it at once, voice or
video as the caller asked) and Decline (`btn_call_decline_<room>`). A ring that names an older
room of the same two people is joined by that room, and the way back is their one chat (CSD-091 §2.3). Already in another
call, the banner says answering leaves it (`txt_call_incoming_leaves_current`), there is
no sound, and Decline tells the caller "busy". Otherwise the ring sounds (below). A ring
that is answered on another of the person's devices, cancelled or timed out leaves the
banner by the node's `call_ring_ended`. The caller sees each person rung (`row_call_rung.<person>`, with the
node's state): "Ringing {who}…", in another call, declined, can't be reached right now,
or their device couldn't take the call. It is the line under the name, for one of them at a time, and
People lists every one who is not in the call. While someone is still ringing, the 20-second
"hasn't reached anyone" line waits. Nobody answering is `txt_call_no_answer`
(`declined`, `timeout` or `unreachable`), and it stays on the screen after the node ends the call at
45 s, which the node reports as `call_ended {ended: no_answer}` ("Nobody answered.").
`unreachable` is a ring that never reached anyone: its envelope found no route, the node
resent it while ring time remained, and nobody was reached (CIRISServer#1010). It reads
"Couldn't reach anyone.", never as a decline; a `why` this client does not know still
reads as `declined`.

**Whether it rings is the opener's choice (Eric, 2026-11-27; CIRISServer 0.5.255 `alert`).**
Before a call starts, `opt_call_alert` offers Ring them (`btn_call_alert_ring`), Let them
know (`btn_call_alert_notify`) and Just start (`btn_call_alert_open`), with one line saying
what the choice does (`txt_call_alert_says`). The node's default is picked to begin with:
a room of at most four people rings, a bigger one is told. Answering a ring or joining a
call already going alerts nobody, whatever is picked. Told rather than rung, the others
see a quieter notice, "{who} started a call", with Join and Not now
(`row_call_notice_<room>`, `btn_call_notice_join_<room>`, `btn_call_notice_dismiss_<room>`).
It has no sound, sends nothing back, and is put away after two minutes. The caller sees
"{who} was told". For a call the room was told of, or not told of, the 20-second "hasn't
reached anyone" line does not show: nobody is expected yet.

**Not built:** a receiver lowering an alert for themselves (ring to notify to nothing, per
room or per caller). That is local policy and needs nothing from the node.

**The ring's sound and the system's notice (CIRISClient#510; Eric, 2026-12-16).** One
rule, in `RingAlerts`, with the platform behind two seams (`RingSound`, `RingNotifier`):

* **The sound** plays while something rings on this device and this device is not in a
  call, and stops when nothing rings any more: answered, declined, timed out, the caller
  gave up, answered on another of the person's devices, or the ring stream reopening with
  nothing ringing. It is made in code (440 and 480 Hz together, 2 s on, 4 s off, faded in
  and out; `RingPattern`), so there is no audio file and no licence to clear.
* **A system notice** is also given for a ring that arrives while the app is not in
  front, once per ring, and taken back when that ring ends: "{who} is calling" and "Open
  CIRIS to answer or decline." It has no Answer or Decline of its own. A notice that says
  someone is calling after they stopped is untrue, so how it is taken back is stated per
  platform in the table below, and the one place it is not (macOS) is a declared gap.
* **The banner says which.** The caller's line (`txt_call_incoming_<room>`) carries
  `sound` or `quiet`: what `RingAlerts` asked of the sound seam, for a run that reads the page.
  It is not drawn, and it does not say that anybody heard it: a phone may be set to silent.
* **In test mode the sound seam is silent and nothing is given to the system**
  (`QuietRingSound`): a run rings nobody's room. The tag still says `sound`, which is what
  a flow asserts. `RingAlertsTest` holds each stop above through the seam, with the ring
  coming and going through a real `RingWatcher`.

| Platform | The sound | The system's notice |
|---|---|---|
| Desktop (Windows, Linux) | The pattern on the default output device, on a thread of its own (`DesktopRingSound`). No device: the banner rings without a sound | When none of the app's windows is the active one: a tray icon of the ring's own, with the caller's line as its tooltip, and the notice shown from it. **Taken back by removing that icon when the ring ends** (`TrayRingNotifier`): the toolkit can show a tray message and has no call to withdraw one, so the notice is tied to an icon that lives only as long as the ring. On Linux the toolkit draws the message itself, closes it after 10 s and disposes it with its icon (JDK 17 `XTrayIconPeer`, `InfoWindow.Balloon`); on Windows the message belongs to the icon it was posted from and goes when the icon is deleted (the system's contract; **not run on Windows**). No tray on this desktop: none |
| Desktop (macOS) | The same sound | When none of the app's windows is the active one: a Notification Centre notice, posted from the app's menu-bar icon; a ring that is the first notice of a run sets that icon up and is said as soon as it is there, not lost. **Not taken back** (`csd:code_gaps`, `ring-notice-stays-macos`): the banner goes by itself after a few seconds, and its entry stays in Notification Centre until the person clears it, so it can say "{who} is calling" after the ring ended. The toolkit hands the notice to the system and has no call to withdraw it, and removing the icon it came from does not (JDK 17 `CTrayIcon`). Closing it needs the system's own notification interface |
| Android | The pattern as a ringtone (`USAGE_NOTIFICATION_RINGTONE`): the loudspeaker, at the ring volume, silent when the phone is on silent or vibrate. Before this it went out as a voice call, through the earpiece | A notification on its own silent channel ("Calls"), only where notifications are already allowed: a ring never asks for the permission. Tapping it opens the app |
| iOS | A player of the ring's own, for playing only, while the app is open, silent when the phone is on silent (`IosRingSound`). Up to 0.8.0 it went through the call's engine and was not heard | None |
| Web | Through the call speaker, while the page is open | None |

**No microphone before this person has accepted (iOS, 2026-12-26).** The call's engine takes
the microphone for its echo canceller, whether or not anybody reads it. While the ring went
through it, iOS showed the microphone as in use with nobody having answered (seen on an
iPhone 14, iOS 27.2.1). So the ring has its own player and a session that only plays. The
audio session is one for the whole app: the ring is let go before the call's engine opens, a
ring told to stop after that leaves the call's session alone, and no ring sounds while a call
has the sound. A second room's ring that is asked for in the moment after hanging up, while the
call still lets its sound go, waits for that and is heard then (`RingInTurn`; not run on a phone). **The ring follows the phone's silent switch (Eric, 2026-12-26)**, as on
Android: a phone set to silent does not ring aloud. The sound of a call does not follow it.
iOS does not tell an app where the switch stands, so nothing on the screen says that the ring
is heard. Whoever played music before the ring is told that it can go on.

**What a ring does not do, on any platform.** It does not reach a device where the app
is not running, or a phone where the app has been in the background for more than 30
seconds (after that its requests wait for the app to return, `AppVisibility.GRACE_MS`). So the opener is told before choosing: the Ring choice's line ends "A
device rings only while CIRIS is open on it." Not built, each needing more than this
client:

* **iOS: ringing a closed or suspended app.** A push and CallKit (CIRISClient#458); the
  wake itself is CIRISServer#24, where it carries nothing but "wake".
* **Android: ringing a closed app, the lock screen, a full-screen incoming call.** A
  wake as above, a foreground service and the full-screen intent permission.
* Answer and Decline on the notice itself; a ringback tone for the caller; a missed-call
  notice after a ring nobody saw; a person's own choice of sound or of no sound.

**Run:** the rule and the desktop sound's thread by unit test (`RingAlertsTest`,
`DesktopRingSoundTest`, a recorder in place of the line). **Not run:** the sound on any
real speaker, the Android ringtone and notification on a phone, the tray notice on any
desktop (its giving and taking back are held through the tray seam by
`TrayRingNotifierTest`, with a recorder in place of the tray). **Run on iOS (iPhone 14, iOS
27.2.1, 2026-12-26, test mode with the real devices, §6):** rings accepted, declined, given up
by the caller, and with another app in front for a while; the player plays, iOS shows no
microphone in use while it rings, and each call after it had sound both ways. Another app's
music is told that it may go on. A ring from a second room while the phone is in a call: the
banner alone, `quiet`, and the call's sound goes on. **Heard by a person on that phone (Eric,
2026-12-26):** the ring stops when the switch goes to silent, and the voice in the call is clear
with the phone still on silent. By the measure the ring's player went on for its 38 s (iOS mutes
it, and the app cannot tell), and the call's sound opened with one start again and played its
first piece after 278 ms. The ring has the media volume, a call has its own. What he was listening
to in another app came back by itself after a declined ring (iOS's log: told that it may go on,
and playing again 0.2 s later).

**Open: a ring told to stop while its output line is starting (CIRISClient#633).**
Measured on a hosted Linux runner (PulseAudio's null sink through ALSA, OpenJDK 17), not
yet on a real sound card: a newly opened output line took its first 0.4 s of samples and
then none until about 1.8 s after it was opened. If a real card does the same, a ring is
silent for about its first 1.8 s, and a ring told to stop inside that time ends only when
the line starts, because the ring's thread is inside the line's `write` until then (told
to stop after 0.06 s, gone 1.76 s later). The stop flag of CIRISClient#632 works; the
write does not return sooner. Not changed yet. To look at, after measuring a real
PulseAudio line and a real PipeWire line: closing the line from the stop itself, which
ends the write at once, and opening the line before the first ring, so the ring is heard
from its start.

**Not built.** Receive quality per member (`…/call/layers`), the two facts before joining,
and saving (`txt_call_save_unavailable` says so, until CIRISPersist#1067).
Desktop brings its own echo cancellation, since Java Sound has none: a partitioned frequency-domain adaptive filter with Valin's double-talk step (the filter SpeexDSP and Mumble use), a per-bin residual-echo suppressor that never sends a bin louder than the microphone heard it, and a delay estimator that finds the speaker-to-microphone lag from the two energy envelopes (`EchoCanceller.kt`). The speaker is one line the app mixes, so the canceller knows exactly what was played. Measured on a simulated room (`EchoCancellerTest`): 41.5 dB of echo removed after 6 s, 26.4 dB by the third second, the near end kept at 0.85 of its amplitude while both talk. On the Linux runner's virtual device (`DesktopAudioLoopbackTest`) it must take 25 dB off. Not measured: real rooms, real laptop speakers, Bluetooth latency. Headphones still beat any canceller.

### 2.1 A call that can't connect says why

**Ruling (Eric, 2026-11-22, for the LTS calls cut, relayed by CIRISServer):** when the media
path to someone cannot be set up, the person is told the actual reason, not a silent
failure and not a generic leave. The facts are edge's: the token set frozen for 45.x in
edge 45.2.0 (`docs/calls_relay_tokens.md`; later 45.x only adds tokens, and an unknown one
is shown as the generic case). CIRISServer 0.5.254 forwards them on the frames socket (§3).
The event fires only when there is neither a direct leg nor a member relaying, and only
about people actually in the call.

| What happens | What the screen shows |
|---|---|
| No path to a member | A panel for that member (`row_call_path.<member>`, value = the cause): a headline naming them, then the relay clause, both networks, a port held on this router if there is one, and what the person can do. The member is **not** removed from the call; a leg can still come up |
| The same member again, with changed facts | The panel is replaced: the latest report per member stands |
| The path comes up | The panel goes; a short line says how (`row_call_path_restored.<member>`, value = `via`): "Connected to Ada through Ben." when another member relays it (`via: peer_relay`, `through` named from the node's `through_person` or the attendee map, else "another member"); every other path kind reads "directly", `direct_lan` as "over your local network". Re-sent when the relaying member changes |
| Edge says trying again could help (`retryable`) | **Try again** (`row_call_path__act.<member>`) leaves and rejoins, as a new stream; the join waits for the node's answer to the leave (§2.2). Never offered where edge says it cannot help |
| Rate-limited (`budget_refused`) | "Try again in {seconds} s." from `retry_after_s`, or "Try again shortly." when edge gives none |
| Details | The node's tokens, verbatim and untranslated (cause, `detail`, relay, both NAT reports axis by axis, each attempt with its counts), in More under the sentence that says who could not be reached, and in the call log. Where trying again cannot help, the notice's own act is **Details**, which opens More |

**The sentences are built from translated parts, never from the node's English**
(`calls/MediaPathText.kt`, each key written out literally): one headline per cause, one
clause per relay value, one word per network class, one line of advice. A cause or class
this client does not know reads as the generic one ("Couldn't connect to {person}." /
"unknown"), with the raw token still under Details, so nothing is dropped silently.

**What the words may and may not claim:**

- **The other person's network is their own claim.** `peer_nat.source` is
  `self_reported`, on the peer's clock, so it reads "as they report it". With no claim
  it reads "The network type of {person} isn't known", never a guess.
- **A refusal is never worded as the person's choice.** Edge cannot tell a person's
  choice from their node's policy, so `refused_by_peer_policy` reads "Direct connections
  aren't accepted by the node of {person}" and `peer_unsupported` "their app doesn't
  support it". No sentence says "{person} isn't accepting direct calls".
- **`refused_by_policy` is the canonical's rule, and only the canonical's** (Eric,
  2026-11-22: "we are only denying relaying on canonicals"): "Calls aren't relayed through
  the CIRIS public servers", not "this node". "The CIRIS public servers" is the
  person-facing name for any canonical seat (glossary row, all 28 languages), never a
  family's canonical node. A member who can't reach another directly gets media through a
  third member; only when none could is there a panel, and `no_member_could_relay` says so
  ("…and no one else in the call could pass the connection along"), with `relay:
  none_available` as its second line. `peer_relay_in_use` is reserved and never on a
  failure, so it, and any standing this client does not know, adds no line.
- **Anonymous mode is the reason, not the network** (`anonymous_no_direct`): anonymous mode
  never connects directly, because a direct path reveals the address, so the panel gives
  no network advice.
- **Advice is about the side that blocks.** This network is symmetric or port-restricted:
  "Try a different network, for example Wi-Fi instead of mobile data." Only theirs: "The
  network of {person} blocks direct calls", with nothing to press. The router
  switch is a setting on This device (CSD-150, `/v1/self/network/port-mapping`), and a
  call never offers it. A held router mapping is said only when `router_mapping` is
  `held_*`, which is always `not_tried` on the LTS.
- `nat_undetermined` says plainly that this network's type couldn't be fully
  determined; `both_nats_random` says at once that a direct call isn't possible
  between these two networks.

**A setting that refuses calls** (edge 45.2.0). Anonymous mode (`call.anonymous_mode`) and
"Always hide when I talk" (`call.shaped_only`, the CSD-088 rung-3 option, named as the
person chose it; "shaped" never reaches the screen) refuse a join before anything starts.
Turning either on mid-call ends the call: `call_ended {ended, reason_id}`, then the socket
closes with the bare token, and the screen says what the join refusal says, with no
Rejoin. `ended: hung_up | revoked | expired` read as "you left", "you were removed" and
`call.end.expired`. The close that follows never blurs a stated reason to "lost". The ends
a node with per-device calls names by `reason_id`, each with a sentence of its own, are in
§2.7.

**Relaying for others (Eric, 2026-11-22; per node, 2026-11-25).** Relay is meant on by
default on a desktop, a home node and a phone on Wi-Fi; a phone on metered or mobile data
does not relay unless the person turns it on. A device is a node, so the choice belongs to
**the node that carries the call** (`calls/RelayChoice.kt`, `RelayNode`): normally this
device's own, and another where the person switched the app to a different node or uses a
browser. Every loopback address is this device's one node; any other is kept by its address.

| The call runs on | What the client says |
|---|---|
| a phone's own node | always `relay`: the person's choice, else `true` where the network is **known** not to be metered or mobile, else `false`. A network not known yet, a choice not read yet, and a choice that could not be read are all `false` |
| any other node (a desktop's own, a home node, the node behind a browser) | `relay` only where the person chose for that node; else nothing, and the node decides (CIRISServer 0.5.254: never on a CIRIS public server; on elsewhere, except a phone's node). This device's network is not that node's and is not read |

The join waits up to 3 s for the stored choice; one that comes later is sent then. A phone
watches its network for the whole call, and a change is sent with
`POST /v1/chat/{room}/call/relay {relay}`, one request at a time, newest first. A request
that fails is repeated (2 s, doubling to 30 s) until the node answers, refuses, or the call
ends: a lost "off" must not leave a phone relaying over mobile data. A refusal is not
repeated. The switch (`row_call_relay__act.self`) reads "Help others in this call connect
through this device", or "…through the node that runs the call" where that is another; the
node's answer, not the ask, sets it, from the join answer's `relay` object on, and a
`serve_seat: true` answer removes it. While relaying for anyone, `relay_status.relaying_for`
(people, mapped by the node; `relaying_for_nodes` is diag) shows as "People connected
through this device: N" (`row_call_relay.self`), or through the node that runs the call.
Metered is per platform: Android's default network (cellular, or without
`NET_CAPABILITY_NOT_METERED`), iOS `NWPathMonitor` (`isExpensive`, `isConstrained`, or over
cellular); a desktop and a browser are never asked.

**The sent picture follows the source's size, by one rule on every platform.** Before the
encoder sees a frame it is brought to the size `VideoSizing.sentSize` gives for it
(`calls/media/VideoSize.kt`): turned upright, the largest size inside its stream's box
(`VideoBox.CAMERA`, `VideoBox.SHARE`) that keeps its shape, never larger than it came,
even on both sides. The boxes and the table of sizes are in that file and its test
(`VideoSizeTest`), and are not repeated here. The camera's encoder opens at the camera's
box and the share's at the size asked for; a frame of another size closes it and opens
one at that size, and that frame is a keyframe (`ResizingVideoEncoder`), as is the first
frame after a cut (`SceneCut`, CIRISClient#399). A frame
that still will not encode is dropped, logged once, and never ends the stream. Found by
the call check's first run against 0.5.254 (run 45810495792): the runner's 320x180 test
pattern was refused by an encoder opened at 640x480, the exception ended the sending
loop, and no picture crossed on any desktop leg.

**A full call (CIRISServer 0.5.254).** A call carries at most `max_people` people
(four at 0.5.254; a room still seats more). A join into a full call is refused 409 `call.full` with `max_people` and
`people`; a join that made the call too big, learned in its first seconds, ends with
`call_ended {ended: call_full, reason_id: call.full, max_people, people}` and then a close
`call_full`, and the people already there stay. Both read the server's own sentence for `call.full`, "This call already has 4 people, the
most a call can have.": a server id's English equals what the server sends, so the cap
is in the text and a new cap is a new sentence. `state_call_refused` / `state_call_left`
carry `call.full` / `call_full`. Rejoin stays offered after the second: two who joined in
the same seconds can both be turned away. Not observed on a node yet; 0.5.254 was tagged 2026-11-26.

**Built (client 0.5.243), not observed on a node:** CIRISServer 0.5.254 and edge 45.2.0
are not released. The parser, the state and the sentence choice are read from the frozen
token set and the server's wire shapes (`MediaPathFailedTest`: 45.1.11's top-level form
and 0.5.254's `diag` form, a sparse event, latest per member, restore direct and through a
member, one sentence per cause, retry only where edge says, advice by side and none for
anonymous mode, the peer's claim, relay standings, Details, `relay_status`, `call_ended`
and the close after it, the end tokens, the switch's answer; `RelayChoiceTest`: whose node,
what is said to it, the mid-call network, the late, unread and tapped choice, the retry). The
Android and iOS network watches are compiled in CI and not observed on a device. A
node that never sends these events changes nothing: an unknown event type is skipped.

**CSD/5:** adopted below (§2.2), for the screen as it behaves on a CIRISServer 0.6
(edition 2) node. The ring banner is not in the model (§2.2, "What the model leaves out").

### 2.2 The screen as a function of its inputs (CSD/5)

The three blocks below are the call screen: what it holds, what it draws from that,
and what the person can do (`FSD/CSD5.md`, `FSD/CSD5_GUIDE.md`). `packaging/check_csd5.py`
derives every tag from them, walks every state they allow, and checks the thirteen laws
in each; `formal/csd5/CSD134.tla` is the same model. The card has no surface, so its
tags take the flow id `call`. Every `where:` below is **read from source**
(CIRISServer-06 `feat/0.6-calls` @ `070ac99e`); none was observed on a node, and no
flow drives a call yet.

**One write puts a row down.** On 0.6 every join that does not answer a ring opens
a new call (`opened` is true unless this node is answering, `src/call_routes.rs:621-637`)
and writes the opener's `chat:call:v1` row, sealed to the room
(`src/call_routes.rs:664-680`). That row is `chat:*` attest at the room's scope, and
CC's cell for it is `confirm: if_widens` with `widens: by_scope`. At the pinned commit
(`packaging/model/PIN.tsv`) `by_scope` is read from where the row is entered: a row
placed at the scope of the surface it is entered on does not widen (the table's
`widens_when`, CC 4.5.13; L6). The call screen is opened from the room and names it,
and the row goes to that room, so the write says `scope: community` and
`entered_at: community`, it does not widen, and it takes one step. So Voice, Video, Call
again and Rejoin send the join themselves, with no sheet, as the Kotlin does. What each
keeps is L12: the kind of call and how the room is alerted are drawn at the press.
Call again and Rejoin send both again, and say both: "Video call · Ring them", under Call
again (`txt_call_rejoin_sends`) and on the Rejoin button itself. Where the node offers no
choice of alert, only the kind is said, and the node decides. The scope is written `community`: which circle a private room
is has no ruling, and the gate compares circles, so that the row lands in the room the
screen names is this card's claim. Leave, share and stop sharing put no row down ("End
and leave are not rows", `FSD/SERVER_0_6_REV7_CALLS.md` §2) and take one step.

**The join is an ordinary one-step write, not a write in flight** (CIRISConstitution,
2026-12-02; §2.3). It names no `observed_by`: the read asked after it, `call`, says
what the session is doing, and the opener's row itself shows in the room's transcript,
which is CSD-091's read.

**The join is sent at the microphone grant, not at the press.** Voice or Video is the
press that causes it, and what is sent (the kind, the alert) is drawn at that press
(L12: what is sent is drawn at the press that causes it). The system's permission
prompt is the system's step in between, and the join goes out when it is granted.

```yaml csd:inputs
context: [window]
local:
  # Where the flow is: the room it starts from (CSD-091) or this screen.
  screen:   {type: enum, values: [room, call]}
  # The call's kind and alert live while the call does: on its screen, or held as the bar (§2.3).
  kind:     {type: enum, values: [voice, video], lives_while: "screen = call or bar"}
  # The opener's choice (CIRISServer `alert`, src/call_ring.rs:100-131). The node's
  # default is ring for a room of at most four, else notify; the model starts at ring.
  alert:    {type: enum, values: [ring, notify, open], lives_while: "screen = call or bar"}
  licence:  {type: bool, lives_while: "in_call and panel = more"}
  # The one panel beside or over the call (§2.8): the room's chat, People, More, or the list of what can be shared. One
  # value, so never two.
  panel:    {type: enum, values: [none, chat, people, more, share], lives_while: in_call}
  # The three alert choices, folded under one row before a call until the person opens them.
  alerts_open: {type: bool, lives_while: "screen = call and access = idle"}
  # The person's own arrangement of the stage. Until they choose, this device picks (§2.8) and the tag's own value is
  # `auto`: where there are more people than a page holds it picks Focus, so the model starts there.
  layout:   {type: enum, values: [focus, everyone], lives_while: "in_call and call.tiles"}
  # Someone the person picked holds the large place until they let go. The model holds that one is picked, not whose.
  pinned:   {type: bool, lives_while: "in_call and call.tiles"}
  # What is typed in the People sheet's search. The app offers it from ten other people on; the model's nearest input is
  # `crowd`.
  find:     {type: text, lives_while: "in_call and panel = people"}
  shared:   {type: enum, values: [none, live, refused, not_known, stop_unconfirmed], lives_while: "video_ok or away"}
  # The call goes on while the person is elsewhere in the app: it is the call bar (§2.3).
  bar: {type: bool, lives_while: joined_dev}
  # A Leave the node did not answer, or refused. This device is out all the same: it stops sending and closes its socket
  # before the node answers (`CallSession.leave`), so only the node's record is unknown. The person is back in the chat by
  # then, so it is said there, where the bar stood, until they put it away or call again.
  left_unconfirmed: {type: bool, lives_while: "screen = room"}
reads:
  # GET /v1/chat/{room}/call, its `reach`: one row per other voice on the room's
  # roster, `reach_state` live|unknown, `last_heard_ms_ago` null (src/call_routes.rs:1025-1048).
  reach:
    of: []
    carries:
      members: {type: bool}
  # The same GET asked again after a leave or a share write got no answer (CallViewModel `reread` and `rereadAfterLeave`,
  # CallSession.kt). The call screen draws nothing from it (ReachLines is the pre-call branch only), so it carries no
  # values: the lines the failed write left stay until the person acts again, whatever it answers.
  reach_recheck:
    of: []
    via: {verb: GET, path: "/v1/chat/{community_id}/call"}
  # Not the node: whether this app leaves a call when it goes to the background (`ActiveCalls.backgroundLeavesCall`): a
  # phone with Android, a browser and an iPhone app without `audio` under `UIBackgroundModes` do; an iPhone app with it (this
  # one) and a computer, however narrow its window is, do not (CIRISClient#584).
  host:
    of: []
    via: local
    carries:
      leaves_away: {type: bool, facet: data}
  # Not the node: this device's answer to the permission prompt and what its
  # hardware can do (`callPermissionStep`, platform/CallMedia.kt). One limit at a time.
  access:
    of: [kind]
    carries:
      step:   {type: enum, values: [mic_denied, no_device, ready]}
      device: {type: enum, values: [full, audio_only, no_share, lacks_audio, lacks_video]}
    where:
      - "access.step = ready or access.device = full"
  # POST /v1/chat/{room}/call, then WS …/call/frames: the join's answer and what the
  # socket has said since. Events that only add a line are one enum, `line`.
  call:
    of: [kind, alert]
    carries:
      phase:     {type: enum, values: [refused, in_call, left]}
      # 409 `call_room_has_no_key` for a public room (src/call_routes.rs:507-514, 313-318);
      # every other refusal is a `call.*` id with its sentence (src/call_routes.rs:276-340).
      refusal:   {type: enum, values: [none, no_key, other]}
      # `call_ended {ended, reason_id}` then the close (src/call_routes.rs:1669-1690);
      # `no_answer` is the node's own end at 45 s (src/call_routes.rs:114-117, src/call_ring.rs:753-758).
      # The ends a node with per-device calls names (§2.7) are these same values, each with its own
      # sentence: `removed` is final; `not_let_in`, `lost`, `not_started` and `backgrounded` are rejoinable.
      left:      {type: enum, values: [none, rejoinable, final, no_answer]}
      # `ringing` / `notified` members are ringing|unreachable, then declined|busy after a
      # decline (src/call_ring.rs:640-681, 700-712, 576-597); `refused` and `in_call` are
      # not member states on 0.6.
      rung:      {type: enum, values: [none, ringing, notified, declined, unreachable]}
      # `no_answer {why: declined|timeout}` (src/call_ring.rs:740-758); `unreachable` when the
      # ring never reached anyone (CIRISServer#1010).
      no_answer: {type: enum, values: [none, declined, timeout, unreachable]}
      # Another person in the call: `in_call` (src/call_routes.rs:1657-1666), `attendee_joined` (563).
      tiles:     {type: bool}
      # More people than one page of the stage holds, which this device works out from the list and its own window.
      crowd:     {type: bool}
      # connecting = the node has not said `ready` (§2, "The camera is open"). Not the node's: this device's own word for
      # what it has not heard yet.
      # stranded = the node's `{type: stranded}`: it has had people to reach in the call and a link
      # to none of them for 5,000 ms (CIRISServer v0.7.6 `src/call_routes.rs`; edge v47.5.4
      # `src/call/core.rs`, `STRANDED_AFTER_MS`; read by the server's session, 2026-12-22), as this
      # client draws it (§2.4): not while waiting to be let in, not while a link is up, and until
      # the next `leg_up`. video_limited = `video_allowed {allowed: false}`
      # (src/call_routes.rs:1646-1655); picture = a decoded frame; departed = `attendee_left` (868, 902);
      # h264_needed = a member's frames are H.264 and this device has no decoder.
      # path_failed, path_restored, relaying_for and paused are sent only by a 0.5.x node
      # (no `edition` member): 0.6 has no emitter for media_path_failed, media_path_restored,
      # relay_status or video_paused (FSD/SERVER_0_6_REV7_CALLS.md §3), and its join answer
      # says `relaying_for: 0` (src/call_routes.rs:916-940). They stay in the model because
      # the client still serves 0.5.x nodes.
      # reconnecting = `leg_down {node, cause: link_closed}` for a node of someone in the call, or
      # `attendee_left {left: lost}` for them, until `leg_up` (or `leg_path_changed`) names a node of
      # theirs again, they join again, or they leave (CIRISServer v0.7.1 `src/call_routes.rs:1218-1270`;
      # the cause tokens are edge's, CIRISClient#500).
      # What a node with per-device calls says while the call goes on (§2.7; CIRISServer `next/0.7.2`
      # at ee4717bd, `src/call_routes.rs` `on_wire_event`, `on_call_event`, `group_waits`), a line each:
      # waiting = `call_waiting` until `call_started`; new_call_wanted = `start_a_new_call`;
      # own_withheld = `own_media_withheld` until `own_media_resumed`; must_update =
      # `member_must_update`, in_other_call = `member_in_other_call` and member_waits = `member_waits`
      # naming a member, each until that person joins; members_wait = `member_waits {member: null}`.
      # A 0.7.1 node sends none of them.
      # talking_muted: not the node's either. This device's microphone hears speech while Mute is on.
      # older_device: `member_older` with `joins_out_of_turn` of a device `in_call` lists, with three devices or more in the call
      # (§2.7; CIRISServer#1136, from 0.7.10).
      # nobody_can_show: read from `video_limits {shows, silent}` (§2.9): nothing this device could send fits everybody.
      line:      {type: enum, values: [none, connecting, stranded, video_limited, picture, departed, h264_needed,
                                       path_failed, path_restored, relaying_for, paused, reconnecting,
                                       waiting, new_call_wanted, own_withheld, must_update,
                                       in_other_call, member_waits, members_wait,
                                       talking_muted, nobody_can_show, older_device]}
    where:
      - "call.phase = refused or call.refusal = none"
      - "call.phase != refused or call.refusal != none"
      - "call.phase = left or call.left = none"
      - "call.phase != left or call.left != none"
      - "call.phase = in_call or (call.rung = none and not call.tiles and call.line = none)"
      - "call.phase != refused or call.no_answer = none"
      # `no_answer {why: declined}` only once every target declined or was busy (src/call_ring.rs:742-750).
      - "call.phase != in_call or call.no_answer != declined or call.rung = declined"
      # `no_answer {why: unreachable}` only when the ring reached nobody (CIRISServer#1010).
      - "call.phase != in_call or call.no_answer != unreachable or call.rung = unreachable"
      - "call.line != paused or call.tiles"
      - "call.tiles or not call.crowd"
      # A link is to someone in the call: no tile, nobody to reconnect to.
      - "call.line != reconnecting or call.tiles"
      # THE MODEL'S BOUND, NOT THE NODE'S. A node may say any of the lines while a ring's states are also on screen:
      # someone busy is also "in another call", and a ring goes on before the node says ready. They are walked here with
      # no ring beside them, because a ring is said in the status line and most of these in the notice (§2.8), two places
      # that do not depend on each other, and the product would take a part of the card past the checker's budget. Which
      # of a ring and `connecting` is said is `statusLine(...)`'s, and its test's.
      - "call.line in [none, picture, stranded, reconnecting] or (call.rung = none and call.no_answer = none)"
  # Cisco's OpenH264 download on a desktop (calls/media H264Download): not the node.
  h264:
    of: []
    carries:
      got: {type: enum, values: [loaded, check_failed, load_failed]}
writes:
  # The opener's join: a new call and its `chat:call:v1` row, sealed to the room
  # (src/call_routes.rs:578-680). Rejoin sends the same kind and alert.
  # Entered on the room's own surface, at the room's scope: it does not widen, so one step (L6).
  open_call:   {sends: [kind, alert], row: {family: "chat:*", verb: attest, scope: community}, entered_at: community, confirm: false}
  # DELETE …/call: no row; `{left: not_in_call}` when there is no call (src/call_routes.rs:1394-1415).
  leave:       {via: {verb: DELETE, path: "/v1/chat/{community_id}/call"}, sends: [], row: null, confirm: false, observed_by: reach_recheck}
  # POST / DELETE …/call/share: a track, no row; refused while the call carries no video (src/call_routes.rs:1750-1828).
  share_start: {via: {verb: POST, path: "/v1/chat/{community_id}/call/share"}, sends: [], row: null, confirm: false, observed_by: reach_recheck}
  share_stop:  {via: {verb: DELETE, path: "/v1/chat/{community_id}/call/share"}, sends: [], row: null, confirm: false, observed_by: reach_recheck}
defs:
  on_screen: "screen = call"
  # The devices were granted: true on the call screen and, while the call goes on, away from it.
  joined_dev: "access = ok and access.step = ready"
  ready_dev: "screen = call and joined_dev"
  # Asked to join, and no answer yet: the stage is there already, with nobody on it.
  joining:   "ready_dev and call = pending"
  in_call:   "ready_dev and call = ok and call.phase = in_call"
  video_ok:  "in_call and call.line != video_limited"
  # Elsewhere in the app while the call goes on: the call bar. The model's only other screen is the room.
  away:      "screen = room and bar"
  before:    "screen = call and access = idle and call = idle"
  over:      "ready_dev and call = ok and call.phase = left"
  # Where another call can be started from the page: the join got no answer that can be read, or the call is over and the
  # end is not one a press undoes.
  again:     "ready_dev and (call = failed or (call = ok and call.phase = left and call.left != final))"
  # This device's camera is the call's: a video call the node carries video for, whose camera was not refused.
  has_camera: "video_ok and kind = video and access.device != audio_only"
  # THE LINE UNDER THE NAME (§2.8), one at a time. A link that is down is said there while one other person is in the
  # call, and on that person's own tile with more: `crowd` is certainly more. Then a ring that goes on.
  link_line:    "call.line = reconnecting and not call.crowd"
  ringing_line: "call.rung = ringing and call.no_answer = none and not link_line"
  # THE NOTICE (§2.8), one at a time over the picture; every other that is true is counted, and is in More. The order,
  # from the first: the call does not work (first_line); a device that did not start (device_fault); the call's own two
  # that ask for something (asks_line); what a share did (share_notice); H.264 needed; a video call without its camera
  # (audio_only); the rest of the call's (late_line).
  first_line:   "call.line in [stranded, path_failed]"
  device_fault: "access.device = lacks_audio or (access.device = lacks_video and call.line != video_limited)"
  asks_line:    "call.line in [new_call_wanted, talking_muted]"
  share_notice: "shared in [refused, not_known, stop_unconfirmed]"
  late_line:    "call.line in [video_limited, nobody_can_show, own_withheld, older_device, must_update, in_other_call, member_waits, members_wait, paused, path_restored, departed]"
  device_shown: "not first_line or panel = more"
  asks_shown:   "not device_fault or panel = more"
  share_shown:  "not (first_line or device_fault or asks_line) or panel = more"
  h264_shown:   "not (device_fault or share_notice) or panel = more"
  audio_only_shown: "not (first_line or asks_line or share_notice or call.line = h264_needed) or panel = more"
  late_shown:   "not (device_fault or share_notice or access.device = audio_only) or panel = more"
  call_notice:   "first_line or asks_line or late_line or call.line = h264_needed"
  device_notice: "device_fault or access.device = audio_only"
```

`access` and `h264` are reads of the device and of Cisco's server, not of the node:
CSD/5 has no other input that an answer can fill. `access` answering `failed` is in
the model because every read can fail; the platform's prompt has no such branch, and
the Kotlin stays at `call_asking`.

```yaml csd:view
flow: call
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/CallScreen.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/CallStage.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/CallBar.kt
instances:
  - {id: screen, primitive: CardShell, present: on_screen, was: call_screen}
  # The call bar (§2.3): on every screen but the call's own while the call goes on. It names
  # the room and how many are in the call, and has Mute, Camera and Leave; it has no close.
  - {id: bar, primitive: CardShell, present: away}
  # Where the bar stood, after a Leave on the call's page or on the bar that the node did not confirm.
  - {id: left_unconfirmed, primitive: FieldRow, present: "screen = room and left_unconfirmed"}
  # The room's own chat screen (CSD-091) for the call's room: beside the call on a wide window and on a
  # phone on its side, below it elsewhere (the tag's value says which). Its contents are CSD-091's.
  - {id: chat, primitive: CardShell, present: "in_call and panel = chat"}
  - id: devices
    primitive: StateBlock
    of: access
    present: on_screen
    states:
      idle:             "access = idle"
      loading:          "access = pending"
      error:            "access = failed"
      refused:          "access = ok and access.step = mic_denied"
      not_on_this_node: "access = ok and access.step = no_device"
      populated:        "access = ok and access.step = ready"
    was: {loading: call_asking, refused: call_microphone_denied, not_on_this_node: call_unavailable, populated: call_ready}
  - {id: reach, primitive: ItemRow, of: reach, per: person, present: "screen = call and access = idle and reach = ok and reach.members", was: "row_call_reach_${m.person}"}
  - id: alert
    primitive: Choice
    var: alert
    present: "before and alerts_open"
    was: [opt_call_alert, "btn_call_alert_${a.wire}"]
  - {id: alert_says, primitive: FieldRow, present: "before and alerts_open"}
  # Said before joining, in one short line and only where it is true: on Android, in a browser and in an iPhone app without `audio` under
  # `UIBackgroundModes` the call ends when the app leaves the screen.
  # Who may keep what is sent waits for the node (§2.8, "Asked, and not drawn until a node has it").
  - {id: ends_away, primitive: FieldRow, of: host, present: "before and host = ok and host.leaves_away"}

  - id: join
    primitive: StateBlock
    of: call
    present: ready_dev
    states:
      loading:   "call = pending"
      error:     "call = failed"
      refused:   "call = ok and call.phase = refused"
      ended:     "call = ok and call.phase = left"
      empty:     "call = ok and call.phase = in_call and not call.tiles"
      populated: "call = ok and call.phase = in_call and call.tiles"
    was: {loading: state_call_connecting, error: call_not_connecting, refused: state_call_refused, ended: state_call_left, empty: state_call_alone}
  # The join got no answer that can be read: the node gave no reason, so none is said, and it can be asked again. On a
  # node without the call routes there is no call to ask for, and the page says that instead (`call_not_connecting`).
  - {id: not_started, primitive: FieldRow, present: "ready_dev and call = failed"}
  # What Call again sends, under it (L12): the kind of call and, where the node offers the choice, how the others hear of it.
  - {id: rejoin_sends, primitive: FieldRow, present: again}
  - {id: no_answer, primitive: FieldRow, of: call, present: "ready_dev and call = ok and call.no_answer != none and ((call.phase = in_call and not call.tiles) or (call.phase = left and call.left != no_answer))"}

  # THE LINE UNDER THE NAME (§2.8): one of these at a time.
  - {id: connecting, primitive: FieldRow, of: call, present: "in_call and call.line = connecting", was: [txt_call_connecting, txt_call_not_reached], was_why: "one line in the call, until the node says ready: the code draws it as \"Connecting\u2026\" and, after 20 s with no ready and no path failure, as \"has not reached anyone\", under two tags; the model keeps the one fact both say, that a call not yet connected says so, and does not hold the timer"}
  # "Waiting to be let into the call…" is why nothing is connected yet, so it is said in place of `connecting` (§2.7).
  - {id: waiting, primitive: FieldRow, of: call, present: "in_call and call.line = waiting"}
  # Who was rung and what came of it: on that line while a ring goes on or nobody is here, and in People for whoever is
  # not in the call.
  - {id: rung, primitive: ItemRow, of: call, per: person, present: "in_call and call.rung != none and (panel = people or ringing_line or (call.no_answer = none and not call.tiles))", was: row_call_rung.$person}
  # The running time: the line when there is nothing else to say there.
  - {id: clock, primitive: FieldRow, of: call, present: "in_call and call.tiles and not ringing_line and not link_line and not (call.line in [waiting, connecting])"}
  # "Reconnecting…" of a person the link to whom dropped (§2.4). They stay in the call.
  - {id: tile_reconnecting, primitive: FieldRow, of: call, per: member, present: "in_call and call.line = reconnecting", was: txt_call_tile_reconnecting.$member}

  # THE NOTICE (§2.8), in its order. "2 more" is the act `more_notices`.
  # "This device can't reach the others in this call." (§2.4). `call.line = stranded` is this
  # client's own value, computed from the socket ("What the model leaves out").
  - {id: stranded, primitive: FieldRow, of: call, present: "in_call and call.line = stranded"}
  - {id: path, primitive: ItemRow, of: call, per: member, slots: [act], present: "in_call and call.line = path_failed", was: {root: row_call_path.$member, act: row_call_path__act.$member}}
  - {id: audio_unavailable, primitive: FieldRow, of: access, present: "in_call and access.device = lacks_audio and device_shown"}
  - {id: video_unavailable, primitive: FieldRow, of: access, present: "has_camera and access.device = lacks_video and device_shown"}
  - {id: new_call_wanted, primitive: FieldRow, of: call, present: "in_call and call.line = new_call_wanted and asks_shown"}
  - {id: talking_muted, primitive: FieldRow, of: call, present: "in_call and call.line = talking_muted and asks_shown"}
  - {id: share_refused, primitive: FieldRow, present: "video_ok and shared = refused and share_shown"}
  - {id: share_not_known, primitive: FieldRow, present: "video_ok and shared = not_known and share_shown"}
  - {id: share_stop_unconfirmed, primitive: FieldRow, present: "video_ok and shared = stop_unconfirmed and share_shown"}
  - {id: h264_needed, primitive: FieldRow, of: call, per: member, present: "in_call and call.line = h264_needed and h264_shown", was: txt_call_h264_needed.$member}
  - {id: audio_only, primitive: FieldRow, of: access, present: "in_call and access.device = audio_only and audio_only_shown"}
  - {id: video_limited, primitive: FieldRow, of: call, present: "in_call and call.line = video_limited and late_shown"}
  - {id: nobody_can_show, primitive: FieldRow, of: call, present: "in_call and call.line = nobody_can_show and late_shown"}
  # What a node with per-device calls says while the call goes on (§2.7). None of these has a control.
  - {id: own_withheld, primitive: FieldRow, of: call, present: "in_call and call.line = own_withheld and late_shown"}
  # One line for all of them, whoever they are (§2.7).
  - {id: older_device, primitive: FieldRow, of: call, present: "in_call and call.line = older_device and late_shown"}
  - {id: must_update, primitive: FieldRow, of: call, per: member, present: "in_call and call.line = must_update and late_shown", was: txt_call_must_update.$member}
  - {id: in_other_call, primitive: FieldRow, of: call, per: member, present: "in_call and call.line = in_other_call and late_shown", was: txt_call_in_other_call.$member}
  - {id: member_waits, primitive: FieldRow, of: call, per: member, present: "in_call and call.line = member_waits and late_shown", was: txt_call_member_waits.$member}
  - {id: members_wait, primitive: FieldRow, of: call, present: "in_call and call.line = members_wait and late_shown"}
  - {id: tile_paused, primitive: FieldRow, of: call, per: member, present: "in_call and call.line = paused and late_shown", was: txt_call_tile_paused.$member}
  - {id: path_restored, primitive: ItemRow, of: call, per: member, present: "in_call and call.line = path_restored and late_shown", was: row_call_path_restored.$member}
  - {id: departed, primitive: ItemRow, of: call, per: member, present: "in_call and call.line = departed and late_shown", was: row_call_departed.$member}

  # THE STAGE (§2.8). What is large, what is small and in which order is `stage(...)`, a function with its own test.
  - {id: tiles, primitive: CardShell, of: call, present: in_call}
  # Everyone or Focus: over the controls, or at their start on a very wide window; on a phone in More. Choosing lets go of
  # a pick.
  - {id: layout, primitive: Choice, var: layout, present: "in_call and call.tiles and (window = wide or panel = more)", on_change: [{set: {pinned: false}}], was: opt_call_layout}
  - {id: pinned, primitive: FieldRow, present: "in_call and pinned"}
  - {id: pages, primitive: FieldRow, of: call, present: "in_call and call.crowd and layout = everyone and not pinned"}
  - {id: tile, primitive: ItemRow, of: call, per: member, present: "in_call and call.tiles", was: row_call_tile.$member}
  - id: self
    primitive: Media
    per: stream
    was: media_call_self
    present: "has_camera and access.device != lacks_video"
    alt: mobile.call_you
    ai_disclosure: "this device's own camera, never generated (CC 3.4.14); the Kotlin draws none (code gap media-no-disclosure)"
  - id: picture
    primitive: Media
    of: call
    per: stream
    present: "in_call and call.line = picture"
    alt: "the publisher's name from contacts, or mobile.call_someones_screen for a share"
    ai_disclosure: "a member's camera or screen, never generated (CC 3.4.14); the Kotlin draws none (code gap media-no-disclosure)"
    was: media_call_video_$stream
  # Never displaced by a notice and never in a panel: on the top line, with Stop beside it, and on the call bar elsewhere.
  - {id: sharing, primitive: FieldRow, present: "video_ok and shared = live"}
  - {id: bar_sharing, primitive: FieldRow, present: "away and shared = live"}
  - {id: bar_share_unconfirmed, primitive: FieldRow, present: "away and shared = stop_unconfirmed"}
  - {id: controls, primitive: CardShell, present: in_call}
  # Always on screen in a call: silence never reads as either answer.
  - {id: save_state, primitive: FieldRow, present: in_call}

  # THE PANELS. One at a time (`panel`), each with its name and a close; the call stays in sight beside it or above it.
  - {id: more_sheet, primitive: CardShell, present: "in_call and panel = more"}
  - {id: people_sheet, primitive: CardShell, present: "in_call and panel = people"}
  - {id: share_sheet, primitive: CardShell, present: "video_ok and shared != live and panel = share"}
  - {id: person, primitive: ItemRow, of: call, per: person, present: "in_call and call.tiles and panel = people", was: row_call_person.$person}
  - {id: find, primitive: Field, var: find, present: "in_call and call.crowd and panel = people"}
  # What is an option or a detail and not the state of the call now is in More.
  - {id: share_unavailable_here, primitive: FieldRow, present: "video_ok and access.device = no_share and panel = more"}
  # While somebody else shares, in a call of three or more (§2, "Sharing"). The model has no word for whose pictures arrive, so `picture`
  # stands for it, as for the press on the second shared screen; Share itself is modelled as if nobody else shared.
  - {id: share_one, primitive: FieldRow, present: "video_ok and call.line = picture and panel = more"}
  # The size this device's camera goes out in, while it is larger than today's (§2.9). The model has no size: it is walked wherever a camera may go out.
  - {id: sent_size, primitive: FieldRow, present: "has_camera and access.device != lacks_video and panel = more"}
  # The relay switch and, while this device carries the call for somebody, for how many. Not on a CIRIS public server.
  - {id: relay, primitive: ItemRow, of: call, per: node, slots: [act], present: "in_call and panel = more", was: {root: row_call_relay.self, act: row_call_relay__act.self}}
  # Saving waits on CIRISPersist#1067: said, with no control that can't act (L9).
  - {id: save_unavailable, primitive: FieldRow, present: "in_call and panel = more"}
  - id: h264
    primitive: StateBlock
    of: h264
    present: "in_call and panel = more"
    states:
      idle:      "h264 = idle"
      loading:   "h264 = pending"
      error:     "h264 = failed"
      populated: "h264 = ok and h264.got = loaded"
      refused:   "h264 = ok and h264.got in [check_failed, load_failed]"
  - {id: h264_state, primitive: FieldRow, present: "in_call and panel = more"}
  - {id: h264_attribution, primitive: FieldRow, present: "in_call and panel = more"}
  - {id: h264_licence, primitive: FieldRow, present: licence}

  # After a call the person did not end: how long it was, where somebody else was ever in it, beside why it ended where
  # that is not simply that somebody left.
  - {id: lasted, primitive: FieldRow, present: over}
```

```yaml csd:acts
acts:
  # The room's Call action, drawn by CSD-091 as `btn_chat_call` (ChatScreen.kt).
  # During a call the room's Call goes back to that call, as the bar's room name does (bar_return).
  - {id: open, present: "screen = room and not bar", effect: [{set: {screen: call}}, {drop: [reach_recheck]}, {ask: reach}, {ask: host}]}
  # The shell's arrow (`btn_nav_back`, CSD-149) and the system's back, before a call and after one, on every window.
  - id: back
    present: "screen = call and not in_call and not joining"
    effect: [{drop: [access, call, reach, host, reach_recheck]}, {set: {screen: room}}]
  # After a call, and where there will be none: back to the room's chat, on every window.
  - id: to_chat
    present: "over or (screen = call and (access = failed or (access = ok and access.step = no_device))) or (ready_dev and (call = failed or (call = ok and call.phase = refused)))"
    effect: [{drop: [access, call, reach, host, reach_recheck]}, {set: {screen: room}}]
  # On the stage, back goes to the room and the call goes on, as the call bar (§2.3; CIRISClient#500), on every window
  # and before the node has answered the join too.
  # The app holds the call (ActiveCalls), so the call screen leaving composition does not end it.
  # Away from its screen the model does not follow the call's events: leaving drops the call
  # read, and coming back reads it again (bar_return). The H.264 read and the re-read are the call
  # screen's, which the model opens with both absent, so leaving drops them too.
  - {id: back_in_call, present: "in_call or joining", effect: [{drop: [call, h264, reach_recheck]}, {set: {screen: room, bar: true}}]}
  # The quiet row under the two buttons: it names the alert that is picked, and opens the three choices.
  - {id: alerts, present: "before and not alerts_open", shows: [alert], effect: [{set: {alerts_open: true}}]}
  # Voice and Video say their kind themselves; the alert is on the row beside them, or in its open choices (L12).
  - id: voice
    present: before
    shows: [kind, alert]
    effect:
      - set: {kind: voice}
      - drop: [reach, host]
      - ask: access
      - issue: open_call
        on_ok:      [{ask: call}]
        on_refused: [{ask: call}]
        on_fail:    [{ask: call}]
  - id: video
    present: before
    shows: [kind, alert]
    effect:
      - set: {kind: video}
      - drop: [reach, host]
      - ask: access
      - issue: open_call
        on_ok:      [{ask: call}]
        on_refused: [{ask: call}]
        on_fail:    [{ask: call}]
  - {id: try_again, present: "screen = call and access = ok and access.step = mic_denied", effect: [{drop: [access, call]}, {ask: reach}, {ask: host}]}
  # Call again. It sends the same kind and alert, and the line under it states both at the press (L12, `rejoin_sends`).
  - id: rejoin
    present: again
    shows: [kind, alert]
    effect:
      - issue: open_call
        on_ok:      [{ask: call}]
        on_refused: [{ask: call}]
        on_fail:    [{ask: call}]
  # Rejoin, under the line that says this device can't reach the others: the same, and the button says both itself.
  - id: rejoin_stranded
    present: "in_call and call.line = stranded"
    shows: [kind, alert]
    effect:
      - issue: open_call
        on_ok:      [{ask: call}]
        on_refused: [{ask: call}]
        on_fail:    [{ask: call}]
  # Local and immediate: nothing goes to the node (§2, the controls table).
  - {id: camera, present: "has_camera and access.device != lacks_video", effect: []}
  - {id: mute, present: in_call, effect: []}
  - {id: unmute, present: "in_call and call.line = talking_muted and asks_shown", effect: []}
  # Try again under the line that says the camera, or the call's audio, did not start
  # (CIRISClient#633): the device is asked once more. Local: nothing goes to the node. Whether
  # it opens this time is the device's answer, which the model does not hold beyond `access`.
  - {id: camera_retry, present: "has_camera and access.device = lacks_video and device_shown", effect: []}
  - {id: microphone_retry, present: "in_call and access.device = lacks_audio and device_shown", effect: []}
  # Leave: this device is out at once and the person is back in the room's chat, whatever the node answers. No answer, or
  # a refusal, is said there (`left_unconfirmed`), and the call is read again.
  - id: leave
    present: "in_call or joining"
    effect:
      - set: {screen: room}
      - drop: [access, call, h264, reach, reach_recheck]
      - issue: leave
        on_ok:      []
        on_refused: [{set: {left_unconfirmed: true}}, {ask: reach_recheck}]
        on_fail:    [{set: {left_unconfirmed: true}}, {ask: reach_recheck}]
  - {id: left_close, present: "screen = room and left_unconfirmed", effect: [{set: {left_unconfirmed: false}}]}
  # The panels' own acts. Opening one puts away the other, since there is one `panel`. Local: nothing goes to the node.
  - {id: chat, present: in_call, effect: [{set: {panel: chat}}, {drop: [h264]}]}
  - {id: people, present: in_call, effect: [{set: {panel: people}}, {drop: [h264]}]}
  - {id: more, present: in_call, effect: [{set: {panel: more}}]}
  - {id: panel_close, present: "in_call and panel != none", effect: [{set: {panel: none}}, {drop: [h264]}]}
  # "2 more": the notices behind the one that is said. They are listed in More, so it is not there while More is open.
  - {id: more_notices, present: "in_call and panel != more and ((call_notice and (device_notice or share_notice)) or (device_notice and share_notice))", effect: [{set: {panel: more}}]}
  # Two notices' own act opens More, where the rest of what they say is: why a connection failed and what each network is;
  # and the H.264 switch, with Cisco's sentence beside it.
  - {id: path_details, present: "in_call and call.line = path_failed and panel != more", effect: [{set: {panel: more}}]}
  - {id: h264_show, present: "in_call and call.line = h264_needed and h264_shown and panel != more", effect: [{set: {panel: more}}]}
  # The strip's last tile, "+30": the people it has no place for.
  - {id: people_rest, present: "in_call and call.crowd and (layout = focus or pinned)", effect: [{set: {panel: people}}, {drop: [h264]}]}
  # A tap on a tile, or on a person in People, gives them the large place; the same tap again lets go. With one picked the
  # other tiles can still be picked in the app, which moves the pick; the model has no second person to move it to.
  - {id: pin, per: member, present: "in_call and call.tiles and not pinned", effect: [{set: {pinned: true}}], was: btn_call_pin.$member}
  - {id: unpin, present: "in_call and pinned", effect: [{set: {pinned: false}}]}
  # A shared screen that is not the large one, pressed: it takes the place of the person picked, whom this lets go.
  - {id: show_share, per: stream, present: "in_call and call.line = picture", effect: [{set: {pinned: false}}], was: btn_call_show_share.$stream}
  - {id: pin_person, per: person, present: "in_call and call.tiles and panel = people", effect: [{toggle: pinned}], was: btn_call_pin_person.$person}
  # Pages go round, so neither button is ever dead.
  - {id: page_next, present: "in_call and call.crowd and layout = everyone and not pinned", effect: []}
  - {id: page_back, present: "in_call and call.crowd and layout = everyone and not pinned", effect: []}
  # On a phone Share is in More; on a wide window it is a control.
  - {id: share, present: "video_ok and shared != live and access.device != no_share and (window = wide or panel = more)", effect: [{set: {panel: share}}, {drop: [h264]}]}
  - id: share_pick
    per: source
    present: "video_ok and shared != live and panel = share"
    effect:
      - set: {panel: none}
      - issue: share_start
        on_ok:      [{set: {shared: live}}]
        on_refused: [{set: {shared: refused}}]
        on_fail:    [{set: {shared: not_known}}, {ask: reach_recheck}]
    was: "btn_call_share_pick_${c.id}"
  - id: share_stop
    present: "video_ok and shared = live"
    effect:
      - issue: share_stop
        on_ok:      [{set: {shared: none}}]
        on_refused: [{set: {shared: stop_unconfirmed}}, {ask: reach_recheck}]
        on_fail:    [{set: {shared: stop_unconfirmed}}, {ask: reach_recheck}]
  - id: bar_share_stop
    present: "away and shared = live"
    effect:
      - issue: share_stop
        on_ok:      [{set: {shared: none}}]
        on_refused: [{set: {shared: stop_unconfirmed}}, {ask: reach_recheck}]
        on_fail:    [{set: {shared: stop_unconfirmed}}, {ask: reach_recheck}]
  # The call bar's own controls (§2.3). Its room name goes back to the call; Mute and Camera are
  # local, as on the call screen; Leave leaves as on the call's page, and the bar goes.
  - {id: bar_return, present: away, effect: [{set: {screen: call, bar: false}}, {ask: call}]}
  - {id: bar_mute, present: away, effect: []}
  - {id: bar_camera, present: "away and kind = video and access.device in [full, no_share, lacks_audio]", effect: []}
  - id: bar_leave
    present: away
    effect:
      - drop: [access, reach, reach_recheck]
      - issue: leave
        on_ok:      []
        on_refused: [{set: {left_unconfirmed: true}}, {ask: reach_recheck}]
        on_fail:    [{set: {left_unconfirmed: true}}, {ask: reach_recheck}]
  - {id: h264_on, present: "in_call and panel = more and h264 != pending and not (h264 = ok and h264.got = loaded)", effect: [{ask: h264}]}
  - {id: h264_off, present: "in_call and panel = more and h264 = ok and h264.got in [loaded, load_failed]", effect: [{drop: [h264]}]}
  - {id: h264_licence, present: "in_call and panel = more", effect: [{toggle: licence}]}
```

**What the model leaves out, and why.**

* **The live-call bar** (`CallLiveBar.kt`: `card_call_live`, `txt_call_live`,
  `txt_call_live_yours`, `btn_call_live_join`; §2.3). It is on the chat's screen, not the
  call's, and is drawn from the ring stream and the room list, both held from sign-in,
  so like the banner it is not a read a press asks for. Join is the room's Call press
  with the kind already chosen, which is modelled.
* **The ring banner** (`IncomingCallBanner.kt`: `card_call_incoming`, Answer, Decline,
  the notice, and `txt_call_incoming_<room>` with `sound` or `quiet`). It is drawn from `GET /v1/calls/events`, which the app holds from
  sign-in, and every CSD/5 read starts `idle` until a press asks it, so a stream that
  is already open cannot be written. Its 0.6 facts are in §3. Answering, which joins
  the caller's call and writes no row (`opened` is false, `src/call_routes.rs:621-628`),
  is therefore not modelled either.
* **Order at the press.** In the model Voice or Video asks for the microphone and
  sends the join together. The screen sends the join once the microphone is granted
  (stated above; the grant is the system's step in between). Try again
  drops the call, so a join the model sent under a refused microphone is not drawn.
  Leaving before the join was answered is one press in the model; the app takes the join
  back as soon as its answer comes, whatever is on screen by then (`CallLeavingTest`).
  Rejoin from a stranded call is one join in the model; the Kotlin leaves, then joins
  (`CallViewModel.rejoinInCall`), and the join goes out only once the node has answered
  the leave, or after 5 s without an answer (`CallSession.LEAVE_WAIT_MS`). Until
  CIRISClient#633 it went out 1 to 3 ms after the leave, so the two raced to the node. A
  second press while that join is on its way does nothing.
* **When the `stranded` line is drawn.** `call.line = stranded` is not the node's event
  but this client's own value, computed from what the socket said (§2.4): the node said
  `stranded`, no link was up when it did, none has come up since (nor a `stranded_over`,
  nor anyone's media, nor the last other person leaving), and this device is not waiting
  to be let in. The blocks need no change to hold that. Waiting to be let in is another
  value of the same `line` (`waiting`), so the model never draws the two together; a link
  is not an input of the model (its only trace is `reconnecting`, one more value of
  `line`). The model walks the line and its Rejoin, present and absent; when it is which
  is `CallStrandedTest`'s.
* **Why a device did not start.** `access.device` holds `lacks_video` and `lacks_audio`
  and not the reason: the reason is the value of the line's tag and picks its words
  ("A camera or a microphone that does not start", §2), and one more value of the
  device for each reason would take the model past the gate's 3,000,000 states. The
  model draws `microphone_retry` wherever the audio line is drawn; the Kotlin leaves it
  out where the platform has no Opus codec, where asking again changes nothing.
* **Time and the platform.** "Connecting…" and "hasn't reached anyone" (`txt_call_connecting`,
  `txt_call_not_reached`) turn on a 20 s timer and are chosen at run time from two
  tags and share the one `connecting` instance; the model does not hold the timer, so it
  draws the line without its two wordings. That the node has not said `ready` is the value
  `connecting` of the same `line` as everything else, so the model walks it with none of the
  others beside it; in the app a notice can stand under it. The model is the desktop
  screen: on a phone `state_call_h264` is absent and Share opens the system's picker
  (no `share_pick`). The system's back does what the arrow on the page does: `back` before and
  after a call, `back_in_call` on the stage.
  The H.264 library is modelled as absent when the screen opens.
* **Back in a call keeps the call** (§2.3, CIRISClient#500). `onBack` goes to the room and the
  app holds the call (`ActiveCalls`, `calls/ActiveCall.kt`): the call screen leaving
  composition lets go only a call that was never joined or has ended. `back_in_call` models
  that; `back` is the shell's own arrow, before a call and after one. The call bar is drawn on EVERY other screen; the
  model has one other screen, the room, so it draws the bar there (`away`, the local `bar`).
* **Away from its screen the model does not follow the call.** Back drops the call read and
  `bar_return` reads it again, so what happens to the call while the person is elsewhere
  (someone joins, the call ends, a share goes on) is read when they come back, not walked.
  Following it kept every value of the call twice over: 8,550,108 states, against the gate's
  3,000,000. In the app the bar watches the call and goes when it ends.
* **A leave the page after a call says itself.** The model's Leave always goes to the chat,
  where `left_unconfirmed` is. The background rule (Android, a browser, an iPhone app without the entry of §2) leaves the call too, and there the
  call's own page is still open when the person comes back: it says that the call ended
  because CIRIS was in the background and, where the node did not confirm it, the same line
  as in the chat (`txt_call_left_unconfirmed`), with Call again.
* **A second call asks first** ("Leave the call in {room} and join this one?",
  `sheet_call_second`): the model has one room, so it never has two calls to choose between.
  The app asks when Call is pressed in another room while this device is in a call, not at
  Voice or Video on the next screen: Call is the press that means joining there. Answering a
  ring leaves the current call without a second question, because the banner already says so
  (`txt_call_incoming_leaves_current`).
* **The background leaves the call from any screen** on Android and in a browser, the app's lifecycle and not a
  press, so it is not an act. It was the call screen's rule; the app holds it now, where it holds
  the call. An iPhone's call goes on with the camera at rest where the app's `Info.plist` allows it (§2), and a desktop window going to the background leaves nothing (CIRISClient#584).
* **The relay switch's press** (`row_call_relay__act.self`, `POST …/call/relay`, no row).
  Its tag is the row's `act` slot, and an ItemRow slot is not an Action the model can
  press. On 0.6 the answer is `relaying` as asked and `relaying_for: 0`
  (`src/call_routes.rs:1429-1457`), so the count line never shows. The 0.5.x path
  panel's Try again (`row_call_path__act`) is the same case.
* **Mute and camera** change only what this device sends, so they hold no state here
  and their label is not a tag.
* **The control of an open panel closes it.** Chat, People and More are each a press that
  opens their panel, and in the app the same press again puts it away; an act here has one
  effect, so the model closes with the panel's own close (`btn_call_panel_close`).
* **Inside the chat panel.** `card_call_chat` is modelled as one of the panels (`panel`).
  What is in it is CSD-091's screen and CSD-091's model, not this one. Whether it is beside
  or below the call is the tag's value, a matter of layout (`CSD5.md` §6).
* **The stage's arithmetic** (§2.8). Who is large, the order, the columns and which page is
  shown are `stage(...)`; the model holds only the person's own arrangement (`layout`), that
  somebody is picked (`pinned`) and whether there is more than one page (`crowd`). Until the
  person chooses, this device picks and `opt_call_layout` says `auto`.
* **The full order of the notices** (§2.8). The model walks the order of the call's line, a
  device that did not start, a video call without its camera and what a share did, because
  those are separate inputs that can be true together. `call.line` has one value at a time
  here, and in the app several can hold at once: their order is `rank(...)` and its test.
* **How many messages came** while the chat was closed (§2.8): the value of `btn_call_chat`,
  counted by `unread(...)` and its test. One more input here would double the states of every
  call, past the gate's 3,000,000.
* **A share on the call bar** is followed only as far as Stop. Back on the call's page the
  model reads the call again and starts with no share; the app keeps it.
* **The H.264 switch is followed only while More is open.** Closing it drops the read, as
  leaving the page did; the library stays on the computer.


### 2.3 The call and the rest of the app: chat beside it, and moving between rooms

**Status:** design, decided in outline by Eric (2026-12-02: "the text/file chat accessible
in the call screen"; "all your rooms you can jump around to"). The chat with the call is
built (2026-12-02): `csd:view` has `chat`, `csd:acts` has `chat`, and the model (§2.2)
walks them. The call bar is built (CIRISClient#500, 2026-12-15): `csd:view` has `bar`,
`csd:acts` has `bar_return`, `bar_mute`, `bar_camera` and `bar_leave`, and back in a call
keeps the call. The room list is not built; it is a `csd:code_gaps` entry below, and
`csd:view`, `csd:acts` and the model gain its instances in the commit that builds it.

**The one rule everything here follows.** A call is never out of sight. While this device
is in a call, something on screen says so, on every screen: which room, who is in it,
whether the microphone and camera are on, and Leave. This keeps the promise "a call never
runs on unseen" and drops the stricter reading of it, that the call needs the whole screen.

**What a person can count on.**

| | |
|---|---|
| One call at a time | A device is in at most one call. A call belongs to one room |
| Looking is not joining | Opening a room never joins its call. A room with a live call says how many are in it and offers Join. Nothing connects a microphone until the person presses Join, Voice or Video |
| The room's chat is with the call | In a call, that room's messages and files are one press away and the call keeps running: beside the call on a wide window and on a phone on its side, below it on a narrower window and on an upright phone; the people and the controls stay in sight (CIRISClient#370) |
| You can go anywhere | Any other room, People, Files: the call goes with you as the call bar. Pressing the bar's room name comes back to the call |
| The bar is the call | The call bar shows the room, the number of people, and controls with words on them: Mute, Stop video or Start video in a video call, Leave; and what this device shares, with Stop sharing. It is on every screen while in a call and cannot be dismissed without leaving |
| A second call asks first | Join in another room while in a call says "Leave the call in <room> and join this one?" Nothing is left until the person answers |
| The background still ends it, on Android and in a browser | The app going to the background leaves the call there, as in §2; on an iPhone the call goes on with its sound where the app's `Info.plist` allows it. The bar is for moving inside the app, not for a call that runs with the app closed. A desktop window that loses focus or is minimised keeps the call; only Leave or quitting ends it (CIRISClient#584) |

**Layout.**

* **Wide window, three parts:** rooms on the left, the open room's chat in the middle, the
  call on the right. Choosing a room on the left changes the middle only. When the open
  room is the call's room, the middle is that room's chat. What is built today is two of
  the three parts: the call, and its room's chat beside it, 420 dp wide. The list of rooms
  on the left is not built.
* **Phone, one part at a time:** the call bar sits above the bottom navigation on every
  screen that has it, and across the top in a chat, whose composer has the bottom edge and the
  keyboard over it (CSD-149 §6.3). The call screen has Chat in its controls; the chat opens below
  the call, or beside it with the phone on its side, and the same control, or the panel's close,
  puts it away.

**The room list while in a call.** One list, not a tree. The room this device is in a call
with is first and marked. Then rooms with a live call, each with its count and Join. Then
the rest by newest message, each with its unread count. There are no separate "voice"
rooms: every private room has one chat and may have one call.

**Why not copy the usual group-chat layout.** In the common layout a person is "in voice"
in a channel that is a different thing from the text channel beside it, the indicator that
they are connected is small and in a corner, and looking at a channel and being heard in
it are easy to mix up. Here a room is one thing; being in a call is a bar across the
screen with the room's name on it; and joining is always a button the person pressed.

**What is built.** `CallScreen.kt` takes the room's chat as a slot, and `CIRISApp.kt`
fills it with `ChatScreen` (CSD-091) for the call's room.

* **`btn_call_chat`** is among the call's controls while this device is in the call. It reads
  Chat (`mobile.call_chat`) whether the panel is open or not, is drawn as on while it is, and
  each press opens or closes the panel. The number of messages that came is on it (§2.8).
* **`card_call_chat`** is the panel (`callChatPlace`, `CallChatPlaceTest`): one of four, of which one
  is open at a time, and none when a call starts (§2.8). On a window that is not compact and at
  least 900 dp wide it is beside the stage, 420 dp wide; the tag's value is `beside`. On a phone on
  its side (a page under 480 dp high and at least 560 dp wide) it is beside the stage too, each half
  of the page: it was under it, where the field to write in left no room for a message. On a narrower
  window and on an upright phone it is under the stage, which keeps 45 % of the height with the
  people and the controls in it; the tag's value is `below` (CIRISClient#370: the panel once covered
  the call on a phone, so that no picture was in view). A phone's keyboard takes its room from the
  whole page and not from the panel alone, so what is written stays in sight over it. Like every
  panel it has its name and a close (`btn_call_panel_close`), which does not leave the call. Where the
  panel is too low for them (a phone on its side with its keyboard open, a small phone with its
  keyboard or with large words) the chat has the whole panel, so that the field to write in and the
  line under it are never cut; Chat among the controls is lit, and closes it (`chatPanelHasHead(...)`).
* **Share screen stays in view.** On a window it is one of the round controls (`btn_call_share`), on
  a phone it is in More; what is being shared and Stop are on the top line (§2.8).
* **The call keeps running.** The stage stays composed above or beside the panel, so
  opening the chat never rejoins and never starts a picture anew.
* **Inside the panel** the chat is the whole of CSD-091's screen, messages and files, with
  two things taken out: it has no Call button (`btn_chat_call`), and no jump to
  Moderation. Both were left out because leaving the call screen ended the call; with the
  call bar it no longer does, and putting them back is a later change.
* **The title is who it is with, now** (`callTitle`): in a contact's chat the contact's name as this device knows it at
  that moment, from what names their tile, on the call's page, on the bar and in the question before a second call; else
  what the room was opened as. A room of more than two people has its own name, as the list of chats has it, also where the
  call was answered from a ring, which knows only who calls. A name that comes during the call takes the place of "Someone you haven't named yet".
* **The call bar** (`card_call_bar`, `ui/screens/CallBar.kt`) is drawn by the app around every
  screen but the call's own while the call is joining or joined: above the navigation where that
  is at the bottom, across the top where it is the rail, and across the top in a chat
  (`callBarOnTop`). It names the room ("In a call:
  {room}") and how many are in the call, this device's person included ("{count} in the
  call"; "Joining the call…" until the join answers), with `btn_call_bar_mute` and
  `btn_call_bar_camera` (the same words as on the call screen, and only where the call screen has
  it) and `btn_call_bar_leave`.
  `btn_call_bar_return` (the room's name) goes back to the call screen, which opens on the
  call again, not on Voice or Video. The camera keeps sending while the person is elsewhere,
  the recommendation below, and the bar says "Stop video" as its action. The call
  (`CallViewModel`) is held by the app (`calls/ActiveCall.kt`, `ActiveCalls`), not by the
  call screen; `ActiveCallsTest` covers what outlives the screen and what does not.
* **Leave, and no answer to it.** Leave on the call's page or on the bar ends the call here at
  once: this device stops sending, closes its socket and tells the node, and the page or the bar
  goes. A leave that got no answer, or was refused, is said where the bar stood, on whatever page
  the person is by then: "This device stopped sending and left. No confirmation came back."
  (`txt_call_left_unconfirmed`), until they put it away (`btn_call_left_close`) or are in a call
  again. The room's call is read again then, and what it answers draws nothing here: the line
  stands. A call is let go only when the node has answered its leave or the wait for it is over,
  so the request is not lost with the page (`CallLeavingTest`, `ActiveCallsTest`).
* **A second call asks first.** Call in another room while this device is in a call opens
  `sheet_call_second`: "Leave the call in {room} and join this one?", with Leave and join
  (`btn_call_second_confirm`) and Stay in the call (`btn_call_second_cancel`). Nothing is
  left until the person answers.
* **Before the call is joined** (asking for the microphone, joining, refused, ended)
  there is no panel and no Chat button. While the join is on its way there are Back and Leave.

The routes the panel calls are CSD-091's, CSD-007's and CSD-005's; §3 lists them. Read
from source; no flow drives the panel yet, and it was not observed on a node.

**Rows.** None of this writes a row. Moving between rooms, opening the chat and showing the
bar are local. Leaving one call to join another is an exit followed by a join: the join is
confirmed or not exactly as §2.2 says for any join.

**Open, with who decides.**

| Question | Who |
|---|---|
| Camera while the person is on another screen: keep sending with the bar offering "Stop video" (recommended: the others do not lose the picture, and the bar is the notice), or stop it until they come back | Eric |
| A small moving picture of the call on other screens (wide windows), or the bar only (recommended for v1: bar only) | Eric |
| Whether the bar follows the person out of the room's circle (into Just me, Files, Settings) or only across rooms (recommended: everywhere, or the rule above has an exception) | Eric |

**A call already in progress in the room on screen (CIRISClient#509; Eric, 2026-12-16).**
A person who was not rung, came to the room after the ring, or is on another of their
devices sees that the room has a call running and can join it. While the room's chat is
on screen and the node says the room has a live call, a bar in the layout (beside the
call bar, never over the chat) says "A call is in progress in this room." (or "A video
call…") with Join (`card_call_live` with `voice` or `video`, `txt_call_live`,
`btn_call_live_join`; `CallLiveBar.kt`). Join opens this room's call and joins it at once,
voice or video as the call is, and alerts nobody. It is the room's Call press with the
kind already chosen, so a call in another room asks first, as everywhere (above).

There is no bar while this device is in that call (the call screen and the call bar say
so), and none while that room is ringing or announced here (the banner has Answer or
Join). A call this person opened themselves says "You started this call."
(`txt_call_live_yours`).

What the client knows is what the node lists. It is drawn from two reads, both held from
sign-in by the ring watcher (`RingWatcher.live`): each room's `call` on `GET
/v1/communities`, read on every connect and reconnect of the event stream, and again when
the stream opens, falls behind or says a call began; and `call_live` and `call_over` on
`GET /v1/calls/events`. The node's stream is silent about a call that began before the
stream opened, so an app opened during a call learns of it from the list. The list is read
on the connect itself, not only on the stream's first frame (CIRISClient#585): a stream held
back by a buffering proxy delivered no frame in 120 s at a time on the owner's Linux and
Windows call (CIRISServer#1041), the list was never read, and the person who came to the
room saw no bar. The same connect reads `GET /v1/calls/ringing` once, so a ring that began
while the stream was down is shown, and one that ended goes; a ring frame that arrives while
that read is in flight is newer, and the read is dropped. The stream says a room's state when it changes between the node's
reads (every 5 s): a call opened seconds after another ended may bring no new
`call_live`, and the bar goes by the last word the stream gave (observed).

| The person needs | What a 0.7.1 node gives | So the screen |
|---|---|---|
| that a call is running in this room | `call.live` and `call_live`, **for 60 s after the call opened** on a device that is not in it; then `call: null` and `call_over`, while the call goes on. Observed on two 0.7.1 nodes, 2026-12-17: listed live at 58 s, gone at 66 s, and a join at 130 s still took the same call id | shows the bar for that minute. After it the bar goes, and the room's Call button still joins the same call for ten minutes (the node's rule, `JOIN_EXISTING_WINDOW_MS`). **For as long as the call lasts: pending (CIRISServer#1019)** |
| how many are in it, and who | `people: null` | gives no number and no names (L4). **Pending (CIRISServer#1019)** |
| that this person is in it on another device | only `opened_by`: it is their own `my_key_id` when they OPENED the call, from any device. Answered or joined on another device: nothing | says "You started this call." when they opened it. **In it on another device without having opened it: pending (CIRISServer#1019)** |
| to join from a second device | not promised: a join from a second node of the same person is not something 0.7.1 defines (CIRISServer#1019) | offers Join on a call this person opened only on a node that lists the feature `chat:call:devices` (each device of a person rings and joins by itself; the Server team's statement from their code, 2026-12-17, not run against this client). On 0.7.1 the bar says the call is theirs and offers nothing. A call this person joined elsewhere without opening it cannot be told from anyone else's on 0.7.1, so it offers Join like any other, which is the same join the room's Call button already sends there |
| to move the call from one device to the other | nothing | **not built; pending (CIRISServer#1019)** |
| the same in the room list | the same `call` member | **not built**: the room list's mark, count and Join are the `csd:code_gaps` entry `call-rooms-not-listed` |

`LiveCallsTest` holds the events, the list's `call` member, what the watcher keeps and
each rule of the bar; `call_scenarios.py` holds the node's side (`join_in_progress`, and
`live_only_a_minute`, which fails on the day a node keeps a call listed, so this table is
then corrected).

**Agreed with CIRISServer (2026-12-02), from its 0.6 code; served by 0.7.1.**

* **Live calls per room (CIRISServer 0.7.1, `src/communities.rs` `call_summary` and
  `src/call_routes.rs` `call_room_watch`, read at v0.7.1).** Each `GET /v1/communities`
  entry carries `"call": null | {live, video, opened_by, since_ms, people, joined_here}`,
  and `GET /v1/calls/events` carries `call_live {room, video, people}` and `call_over
  {room}` for every room the owner is in, re-read every 5 s. For a node not in the call,
  live is the opener's `chat:call:v1` row being under 60 s old. `people` is null until the
  nodes in a call keep a presence row; while it is null the room says a call is live and
  gives no number (L4).
* **A second call** is leave then join; a moment in no call is fine. Join in B while still
  joined in A answers 409 `call.already_in_a_call`, so the client leaves A first and shows
  that refusal in words if it ever arrives. Join in A while in A answers 200 with
  `already_joined: true`.
* **Chat in a call** takes the same road as outside one, with the same interim 1 MiB file
  limit. Chat and media share the device's sending budget, so a file sent in a call can
  make the video drop for a moment; the screen does not hide that.
* **Call stats** are posted every 5 s while joined, whatever screen is showing.

**Agreed with CIRISConstitution (2026-12-02).** The bar and the room list are navigation
and write no rows. Leaving a call is an exit, one step. Joining a room's call from a
surface that names that room is not a widening (CC 4.5.13: a row widens relative to
where the person enters it), so it is one step. The pinned table reads it so
(`packaging/model/PIN.tsv`), and §2.2 sends the join from Voice, Video, Call again and
Rejoin with no sheet. What every join keeps is L12: the room, and what will be published
(microphone, camera), are drawn at the press.

**A call join is not a write in flight, and draft 4 does not mean it to be**
(CIRISConstitution, 2026-12-02). A write is in flight only until its answer. A session
that goes on after the answer is not a write. So:

* The join is an ordinary one-step write (§2.2), followed by the read `call` for what
  the session says.
* Leaving is an exit of the card, not a Stop (L13). Back and Leave work at any time,
  connecting or connected.
* **What leaving leaves:** the opener's `chat:call:v1` row stays. End and leave are
  not rows (`FSD/SERVER_0_6_REV7_CALLS.md` §2), so nothing withdraws it.
* The join is sent at the microphone grant, not at the press (§2.2).

**Open, for after the cut; owner CIRISConstitution:** a write whose life outlasts its
answer, and a write's answer carrying members that the screen branches on (which
refusal a join got is drawn from the read `call` today).

### 2.4 A link that drops and comes back: "Reconnecting"

**Asked for by Eric after a Linux and Windows call on client 0.6.14 and server 0.7.1
(2026-12-16; CIRISClient#500).** Until this, a dropped link showed nothing: the tile went
quiet and the picture went after 3 s, with no word on whether the person had left.

The node reports each link ("leg") on the call socket. A leg is per NODE, not per person:
a person in the call from two devices has two.

| The node says | What the screen shows |
|---|---|
| `leg_down {node, cause: link_closed}` | "Reconnecting…" (`txt_call_tile_reconnecting.<member>`): with one other person in the call it is the line under the name, with more it is on that person's tile (§2.8). The person stays in the call: their tile, their name and the call's count do not change |
| `leg_up {node}` for the same node | The line goes |
| `leg_path_changed {node}` for the same node | The line goes: a link whose path changed is up. The node queues one node's leg events under one key and a later unread event replaces an earlier one (v0.7.1 `EventBox`, key `leg:<node>`), so this can be all that arrives of an up |
| `attendee_left {left: lost}` for that person | **They stay.** The tile stays and reads "Reconnecting…", whether or not a `leg_down` came first. `lost` is the node saying it stopped hearing from them, not that they are off the call: it keeps them on its attendee list until they leave themselves or the call ends, with no time limit, and `in_call` goes on listing them (CIRISServer's statement from its code, 2026-12-18; v0.7.1 `src/call_routes.rs:1222-1228` puts the event and removes nobody). Nobody is said to have left, the call's count does not change, and nothing of theirs is marked ended: the stream they had may be the one that carries on |
| after that, `leg_up` (or `leg_path_changed`) for one of their nodes | The line goes. This is all a 0.7.1 node says when the link returns |
| after that, `attendee_joined {member, node, back: true}`, or `attendee_device_joined {back: true}` | The line goes. 0.7.1: not sent. A node that lists `chat:call:devices` sends it on the `leg_up` of a node it had called lost (`next/0.7.2` at ee4717bd, `src/call_routes.rs` `on_call_event`; read from its code, not seen on a node: no leg came up there, §2.7). Read when a frame carries it, and no version is asked. `attendee_device_joined` without `back: true` is a second device joining: it adds no tile and ends no "Reconnecting…" (§2.7) |
| `attendee_left` with any other word (`left`, `backgrounded`, `removed`, or one this client does not know) | The line goes with the tile; the departed line says why they left |
| `leg_down` with `cause: replaced` | Nothing: another link took this one's place |
| `leg_down` with `cause: roster_dropped` or `call_ended` | Nothing new: `attendee_left` or `call_ended` follows and says it |
| `leg_down {cause: link_closed, member_linked: true}` | Nothing: another device of the same person is still linked. **0.7.1: not sent; pending (CIRISServer)**. A node that lists `chat:call:devices` in `features` on `GET /v1/federation/conformance` sends it (the Server team's statement from their code, 2026-12-17; not run against this client). The client reads the member when the frame carries it and asks no version. Without it, the client reads the same from what it was told: the join answer's `legs` and each `leg_up`, so a person with a second node still linked is not shown as reconnecting |
| `leg_down {cause: link_closed, member_linked: false}` | "Reconnecting…": the node says none of that person's devices is linked, whatever this device was told earlier |
| a `cause` this client does not know, or a leg frame without `node` | Nothing: the call is left as it is, and the frame is named in the call log |

Whose tile it is: the person whose `in_call.people[].nodes` holds the node, else the
`member` the frame names (the room key on 0.7.1; a 0.6.15 or 0.7.0 node names none), else
the node itself. Read from CIRISServer v0.7.1 `src/call_routes.rs:1247-1270` and from the
shapes the server stated on CIRISClient#500; `CallReconnectingTest` holds each row above.

**How long the line stays.** As long as the node says nothing else: there is no timer in
this client, and none is invented. A person whose link does not come back reads
"Reconnecting…" until they leave, are removed, or the call ends; the others can go on
talking or leave. The node is the one that knows whether a person is still on the call, and
it says they are. Whether a call should give up on someone after some time is the node's
ruling to make (CIRISServer), not this screen's.

**Observed on two 0.7.1 nodes (edge 47.4.4) on one machine, 2026-12-17 and 2026-12-18**,
each with a scripted owner on its call socket and no app (`testing/gate/call_scenarios.py`,
`link_drops`): one node's process was stopped and continued. The other node said `leg_down
{cause: link_closed}` and `in_call` with that person `connected: false`; when the process
continued it said `leg_up {path: neighbour}` and `in_call` with them `connected: true`, and
no `attendee_joined`. The stopped node, on waking, said `leg_down {cause: link_closed}` and
`leg_up` one second apart. No `stream_ended` came for the stopped node's stream, at the drop
or at the return, and `GET …/call` during the stop still listed the stopped node among
`attendees`, with `legs: []`.

`attendee_left {left: lost}` came in between in 4 of 11 such runs, each time 5 s after
`leg_down` and together with `stranded`; in the other 7 the node never said either, though it
stayed stopped 8 to 16 s past `leg_down`. Five seconds is edge's own figure
(`ATTENDEE_LOST_AFTER_MS`, edge 47.4 `src/call/core.rs`: once per drop, for someone on its
attendance it holds no signed leave from). What decides it was not found from outside. It is
not how long the node stays stopped, nor when it is stopped: on one pair the room's first
call gave `lost` and the next four did not, stopped at once, 8 s and 20 s after the leg came
up. It is not the call's place in the room alone either: two earlier runs gave `lost` in the
room's fifth call. So the app has to be right both ways, and is: with `lost` the line is the
one `leg_down` already drew, without it nothing is missing, and `leg_up` takes it back in
both. `link_drops` prints which node was stopped, when, for how long and in which call of the
room, so a run that differs can be told apart.

In these runs `leg_down` came about 14 s after that leg's `leg_up` (`up_for_ms` 12,387 to
14,708), whenever in those 14 s the node was stopped: a node stopped 8 s after its leg came
up was reported down 6 s into the stop. A leg between two running nodes also went down and
came back one to two seconds later by itself in calls left open longer. No media flows in
these runs, so this may be a link nobody is sending on reaching its idle limit; whether a
call with audio flowing does the same was not run, and it is why the line is drawn only
after the node says `leg_down`, never on silence.

**"This device can't reach the others in this call": `stranded` (CIRISClient#633).** What
the node means by it, as the server's session read it from the code on 2026-12-22
(CIRISServer v0.7.6 `src/call_routes.rs`; edge v47.5.4 `src/call/core.rs`): the node puts
`{"type": "stranded"}` on the call socket, with no other member, when it has attendees to
reach and a link to none of them, once that has lasted 5,000 ms (`STRANDED_AFTER_MS`).
Once per spell. It has nothing to do with the room's keys: `epoch` and `reason` were an
older edge's members, the node sends neither, and this client reads past them
(`CallStrandedTest`, and the older shape in `call_frames_v1.json`). Up to 0.7.6 nothing
on the socket takes it back; since 0.7.7 `stranded_over` does (below). Inside edge the
spell ends when a leg comes up, and what a client is told then is the ordinary `leg_up`:
edge confirmed that a `leg_up` always follows the end of a spell, and plans no event of
its own for it.

| What the socket says | What the screen shows |
|---|---|
| `stranded`, with this device let in and no link up | "This device can't reach the others in this call." (`txt_call_stranded`, `mobile.call_cannot_reach_others`), and Rejoin beside it (`btn_call_rejoin_stranded`), which says what it sends |
| `stranded` while this device waits to be let in (after `call_waiting`, before `call_started`) | Nothing. It is kept: a device that is not in the call's group yet has no link to expect, and "Waiting to be let into the call…" already says why nothing is connected |
| then `call_started`, and still no link | The line and Rejoin appear, at once: this client waits no time of its own |
| `stranded` while a link is up | Nothing, and it is not kept. By the node's rule a link that comes up ends the spell, so a `stranded` read while one is up is already over |
| `leg_up` or `leg_path_changed` for someone else's node | The line and Rejoin go, and a kept `stranded` is forgotten |
| `stranded_over` | The same. A node sends it since 0.7.7, with the `leg_up` that ends the spell |
| someone's sound or picture arrives | The same: their media reaching this device is this device reaching them |
| the last other person leaves (`attendee_left` with any word but `lost`) | The same: the node's meaning is "has attendees to reach", and with nobody else in the call there is nobody to reach. Someone joining later does not bring the line back; the node says `stranded` again after five seconds if it is so |

**What counts as a link** is a link the node said is up: the join answer's `legs`, `leg_up`
and `leg_path_changed`, until `leg_down` or that person's leaving (`legsUp`,
`CallSession.kt`). A device that has only joined (`attendee_joined` with its `node`) is
counted for who reads "Reconnecting…" and is not a link here: someone who joined and cannot
be reached is the case this line is for.

**It can show briefly in a slow join.** The line is drawn while it is true, and this client
adds no wait of its own. In a join that takes more than five seconds to be let in, the
device that opened the call has someone to reach and no link from its own `stranded` until
the leg comes up: about 1.4 s by the times of the call below. The device that joined keeps
its `stranded` while it waits, and draws it only if `call_started` is read before the first
`leg_up`, for as long as that lasts; a node since 0.7.7 sends it none before it has been
let in (below). Either way the line goes when the link comes up.

**What it was, and the call that showed it.** Until CIRISClient#633 the line was drawn at
every `stranded`, said the call had lost track of the room's keys, and nothing took it
back. In that call (client 0.6.18) the first join took 6.8 s to be let in, so a `stranded`
was due at about 5 s, 1.9 s before the leg came up. The line then stayed over a working
call for as long as it lasted, with Rejoin under it, and both people pressed it: that
press is the leave and the join 1 to 3 ms apart in both logs. No Call or Join control
leaves and rejoins the call this device is in (the room's Call goes back to it, and the
live-call bar is not drawn for it). Why that join took 6.8 s is open with CIRISServer and
CIRISEdge. With a join let in as usual (both legs up 2.6 s after the join) a v0.7.6 node
sends no `stranded` at all (the server's `call_rejoin` run of 2026-12-22, two nodes).

**What makes a `stranded` rarer or shorter.** Three things. The first two are in server
0.7.7 (`src/call_routes.rs:670-731`), the third is in no release yet, and this client's
rule waits for none of them.

* `stranded_over`, sent when a leg comes up after a `stranded` was put: since 0.7.7.
* The node holding a `stranded` that falls due before it has been let in, or less than
  5 s after, and sending it only if it still has no leg 5 s after it was let in: since
  0.7.7. With such a node its rule and this client's agree; with an older one this
  client's rule covers it alone.
* The clock's start. Edge's five seconds run from the first tick the node has other
  attendees and no link, whether or not it holds the call's group yet, so a join let in
  after 5 s raises `stranded` with nothing wrong. Edge plans to start the clock only once
  the node holds the group: **pending (CIRISEdge)**, in a later edge release.

**`stranded` beside `lost`, in the runs above.** In the runs where the node said `lost` it
also said `stranded`, 5 s after the one link closed, and the question was what that meant
in a call of two and whether `leg_up` ends it. Closed: it means what is written above, and
`leg_up` ends it. In such a run the line now shows from the `stranded` until the `leg_up`
that also takes "Reconnecting…" back. Why seven of those eleven runs (0.7.1, edge 47.4.4)
got neither word with the link down 8 to 16 s is as unexplained as it was, and the screen
is right both ways.

**Run:** the rules by unit test (`CallStrandedTest`, frames in place of a node; nine of
its fourteen fail on the client as it was). **Not run:** on a node. No flow drives a call,
and a `stranded` needs a join that takes more than five seconds to be let in.

A person who leaves on purpose got `stream_ended` and `attendee_left {left:
left}` and no `leg_down` within 4 s. `replaced`, `roster_dropped` and `call_ended` as a
leg's cause were not produced by either node in these runs: the app's handling of them is
held by the unit test and by frames a tap adds to the app's socket (§5).

A node that lists `chat:call:devices` says more on the call's socket: who is waiting to be
let in, who must update, who is in another call, and a person's second device joining or
leaving. What each shows and says is §2.7 (the owner's wording, 2026-12-17). A frame this
client has no word for is still skipped and the call goes on (`CallReconnectingTest`).

### 2.5 A call that gives way to another: the person stays in the call

Two calls can open in one room: two people press call in the same seconds, or one presses
before their node has heard of the call already going. The nodes settle it themselves: one
call gives way and its node joins the other. **For the person nothing ended.** They stay on
the call screen, in the call, with the microphone, the camera and a share as they left
them. There is no new line and no new word: while the node moves, the screen reads as a
call that is connecting (the existing `txt_call_connecting`), and then as the call.

| The node says, on the call's socket | What this device does |
|---|---|
| `call_replaced {call_id, why}` | Nothing the person sees. `call_id` is the call that STAYS; `why` is `both_called`, `rung` or `live_call`, and a word this client does not know changes nothing. The call is marked as moving |
| then `call_ended {ended: hung_up}` (0.7.1) or `{ended: replaced, reason_id: call.end.replaced}` (0.7.1: not sent; a 0.7.2 node said it, §2.7), and the socket closes | **Not the end of the call.** The old socket is closed and nothing is sent. The node is asked which call it is in (`GET …/call`, `joined.call_id`) every 300 ms until it names another call than the one that gave way; then the join is asked again (`POST …/call`, answered `already_joined: true` with that call, a new stream id and a new ticket) and the frames socket is opened again at the same address (`/v1/chat/{room}/call/frames`). The call on screen is then that call: its id, its people, its `ready` |
| `call_ended {ended: replaced}` with no `call_replaced` before it | The same move |
| the socket closes after `call_replaced` with no `call_ended` | The same move |
| after `call_replaced`, `call_ended` with any other word (`revoked`, `expired`, …) | The call ends as that word says: the move is dropped |
| `call_replaced`, and the call then goes on for 10 s without ending | The call is the one it was; nothing changed |
| `call_ended {ended: hung_up}` with no `call_replaced` before it | The call ended, as before |

**Bounded, never a hang.** The node is asked for at most 10 s (34 reads). If it names no
other call in that time, if the join is refused, or if the frames socket does not open
(the node's call is then left), the call ends in the ordinary ended state with Call again
(`state_call_left`, reason `lost`): the person did not leave, the call was lost on the way.
Leaving while the move is under way leaves whichever call the node is in by then. The join
is never asked while the node is in no call: that would open a third call.

**What is kept.** Mute, camera on or off, and the camera itself: it is the same opening
of the device's camera, not released and reopened, and its first frame in the other call
is a keyframe. Audio and camera are sent on the call's socket and follow it. A share is
its own stream on its own socket, in the call that gave way: once the move is done it is
started again in the other call as a new stream (`POST …/call/share`, then its socket),
from the same screen or window, with no picker and no question. If that start is refused
the share ends as a refused share does. The relay choice goes with the node, which joins
the other call on the terms of its first join (v0.7.1 `call_ring.rs` `give_way`,
`rejoin_terms`), and the app's own join of the other call says it too: the choice is read
again as the first join read it (§2.1, the relay switch) and sent as `relay`, so a join
that says nothing never hands the choice back to the node, and a choice made during the
call is the one said. A node nobody chose for is still sent nothing.

**Observed on two 0.7.1 nodes, 2026-12-18** (`call_scenarios.py`, `both_press_call`; each
owner pressed call from its own thread in the same instant): two call ids; about 2.5 s
later ONE socket said `call_replaced {call_id: the other's, why: both_called}` (`live_call`
in another run) and then `call_ended {ended: hung_up, reason_id: call.end.hung_up}`, and
closed with reason `hung_up`. That node's `GET …/call` said `joined: null` for up to 0.3 s
and then the other call's id. The join again answered 200 `already_joined: true`, that
call, a new own stream and a ticket; the socket opened with it said `leg_up`,
`stream_added`, `ready` and `in_call`, and first a `declined {reason: busy}` and `ringing`
with the other person `busy`, left from the ring this node's own call had sent: the busy
line is drawn only until `in_call` lists them connected, under a second there. The side
whose call stayed heard `attendee_joined`, `in_call` and `leg_up`, and no end. The share
socket of the call that gave way was left OPEN by the node, on a call it had left; a share
started again answered 200 with a new stream, and the other side heard `stream_added
{kind: share}` for it. Held by `CallReplacedTest` and `CallViewModelTest` on a scripted
socket; **no app has been driven through it**.

**A limit.** A share is started again only after this device's own call has moved. If a
later node closes the share's socket before it says anything on the call's socket, the
share waits 1.5 s to learn whether the call is moving; a node slower than that to say so
would stop the share, and the person would start it again by hand.

`start_a_new_call` is another event and is not this: the call goes on and a line says so
(§2.7).

**Open (CIRISServer): the same press again in the same room, 0.7.1.** The order above is
what the FIRST pair of presses in a room got, in each of four runs. Pressed again at once
in the same room minutes later, on three pairs of nodes (2026-12-18): three times the node
that gave way joined the other call and its socket opened again said `in_call` and no
`leg_up` or `ready` in 20 s, so that person reads "Connecting…" and then that the call has
not reached anyone; and three times BOTH calls were told to give way (`call_replaced
{why: live_call}` on each socket), and 12 s later each node was in the call the other had
opened and left: two people each alone in a call of their own. The app follows each move
as above and ends where its node is; nothing in it can bring the two together, and Leave
and Call again is what a person has. `both_press_call` fails on either and says which.

### 2.6 A keyframe when a link comes up

A person whose link to this device has just come up (they joined, or their link dropped and
came back) can draw nothing of this device's video until a keyframe arrives: every frame
between keyframes builds on the one before. Waiting for the next periodic keyframe is
seconds of a blank or frozen tile after "Reconnecting…" has gone.

So this device sends a keyframe on each of its OWN live video streams, the camera and a
share, when the node says a link came up:

| The node says | What this device does |
|---|---|
| `leg_up {node}` | The next frame of the camera, and of a share, is a keyframe |
| `leg_path_changed {node}` for a node this device did not count as linked | The same: it can be all that arrives of an up (§2.4) |
| `leg_path_changed` for a node that was linked all along, `leg_down`, any other leg frame | Nothing |
| `keyframe_wanted {stream_id}` (edge 45.3; with `why: leg_up` from a node that lists `chat:call:devices`, for each of this device's streams on every `leg_up`; 0.7.1 does not send that one) | As before: the next frame of that stream is a keyframe. A node that says both gets one keyframe, since one asked for twice before the next frame is one |
| the call moved to another call of the room (§2.5) | The same as a link coming up: the people there have no picture yet |

**At most one a second, per stream.** A keyframe is many times the size of an ordinary
frame, and links come up in bursts exactly when the network is at its worst. The first
link's keyframe goes at once. Any number of links that come up in the second after it get
ONE more keyframe between them when that second is over, because the first one left before
their links were up; then nothing until another link comes up. So three `leg_up` in a
second cost two keyframes, not three, and a link that flaps for seconds costs one a second. A
voice call, a camera that is off and a call over its size for video send none: there is no
stream to send one on. Nothing is drawn for any of this.

Held by `KeyframeAsksTest` (the limit, and which leg frames count) and `CallViewModelTest`
(the encoder is asked for a keyframe on the frame after a `leg_up`). **Not run on a real
node**: the scenarios send no media, so that the picture returns sooner was not measured.
The sender's own keyframe entry (`CallVideo.requestKeyframe`) is used as it is.

### 2.7 What a node with per-device calls says (CIRISServer 0.7.2)

A node that lists `chat:call:devices` in `features` on `GET /v1/federation/conformance`
runs each call in a group of its own that every DEVICE joins by itself, and says on the
call's socket what a 0.7.1 node could not: that this device is waiting to be let in, who
else is waiting, who must update, who is in another call, and why the call ended. The app
reads each of these whenever it arrives and asks no version. A 0.7.1 node sends none of
them, and nothing here changes what the app does on one. The wording below is the owner's
(2026-12-17), used as written.

**How the call ended.** `call_ended {ended, reason_id}`: where the call's end is said today
(`state_call_left`), the sentence is the one for the node's `reason_id`.

| `reason_id` | `ended` | The screen says | Call again |
|---|---|---|---|
| `call.end.not_let_in` | `not_let_in` | "This device couldn't be let into the call. Try calling again." | yes |
| `call.end.removed` | `removed` | "This device is no longer in this room, so the call ended." | no: it is not in the room |
| `call.end.start_a_new_call` | `lost` | "This device lost the call. Start a new call to talk again." | yes |
| `call.end.not_started` | `not_started` | "The call couldn't start. Try again." | yes |
| `call.end.backgrounded` | `backgrounded` | "The call ended because CIRIS was in the background." | yes |
| `call.end.replaced` | `replaced` | Nothing: it is no end but the switch of §2.5 | |
| any other id, or none | | The end as `ended` words it today (§2.1). An id is never shown | as today |

The button is the page's own, "Call again" (`btn_call_rejoin`): it presses call in the room
again, with the same kind and alert, and a node whose call is over opens a new call for it. The tag's value is the id's last word (`not_let_in`, `start_a_new_call`),
else the reason as before. `removed` is final in the model (`call.left = final`); the
others are `rejoinable`.

**While the call goes on.** Each is one line. None ends the call and none has a control, so
`csd:acts` gains nothing.

| The node says | The screen says | Until |
|---|---|---|
| `call_waiting {cause}` | "Waiting to be let into the call…" (`txt_call_waiting`), in place of "Connecting…": it is the reason nothing is connected | `call_started` |
| `own_media_withheld {stream}` | "Your connection is slow, so some of what you send is paused." (`txt_call_own_withheld`) | `own_media_resumed` |
| `start_a_new_call {why: group_went_on}` | "This device can't hear everyone in this call. Start a new call to fix it." (`txt_call_new_call_wanted`). The call goes on: the tiles, the sound that does arrive and Leave are as they were | the call ends |
| `member_must_update {member, node}` | "{name} needs to update CIRIS to join this call." (`txt_call_must_update.<member>`) | that person is in this call |
| `member_in_other_call {member, node}` | "{name} is in another call." (`txt_call_in_other_call.<member>`): the sentence the ring's own line has for someone it found busy (`mobile.call_rung_busy`), so it is said once when the ring already says it of that person | that person is in this call |
| `member_waits {member, cause}` | "{name} is waiting to be let into this call." (`txt_call_member_waits.<member>`) | that person is in this call |
| `member_waits {member: null, cause}` | "Some people are waiting to be let into this call." (`txt_call_members_wait`) | anyone joins: it is then no longer known to be true |
| `first_sound {asked_ms, let_in_ms, heard_ms}` | Nothing. One log line, `[call] first_sound asked_ms=… let_in_ms=… heard_ms=…`: three numbers, no id and no name; a step the node did not time is a dash | |
| `target_bitrate {bps}`, `not_alerted {why}`, `call_started` (apart from ending the wait) | Nothing | |
| `attendee_device_joined {member, node}` | No new tile: a person is one tile however many of their devices are in the call. It ends whatever was said of that person above; with `back: true` it also ends "Reconnecting…" (§2.4) | |
| `attendee_device_left {member, node, left}` | Nothing changes for the person: their tile, their name and the call's count stay, and the tile carries on with a device of theirs that is still in the call. Nobody is said to have left, and nothing reads "Reconnecting…": the node says another device of theirs is there | |
| `attendee_joined {back: true}`, `leg_down {member_linked}` | §2.4 | |
| `keyframe_wanted {why: leg_up}` | §2.6 | |

**A device whose CIRIS is too old** (`member_older`, CIRISServer#1136, from 0.7.10). A device of server 0.7.9 joins a call out of turn: in a call of three devices or more some may then
hear nothing, and nobody was told why. The call goes on; one calm line says it, a notice of the second rank (§2.8), with no
sound, no control and nothing to press.

The node says `{"type": "member_older", "member": …, "node": …, "older": true, "what": ["joins_out_of_turn"]}`, once for
each such device, about 20 s after it is linked, in calls of two devices as well.

* **What counts.** To say it, only the word `joins_out_of_turn` in `what`: with another word, or no `what`, nothing is said. To
  take it back no word is needed: `"older": false` always takes it away for that device, whatever `what` holds, or without
  one. An `older` that is no true or false, or a message without a `node`, changes nothing, and nothing in it ever ends or
  disturbs the call. No version is asked for or looked at.
* **When it is drawn.** While three devices or more are in the call, this one with them, and the older one among them. The count is
  `1 + in_call.me.other_devices + every in_call.people[].nodes`, in one place (`devicesInCall`): devices and not people,
  since two people with three devices have the fault as well. `other_devices` counts as none where it is not sent; without
  any `in_call` nothing is counted and nothing drawn.
* **Who it is** is where `in_call` lists the `node`: among this person's own other devices, or with one of the others. Listed
  in neither, nothing is drawn until it is. What `member` says is not needed for it.
* **It goes** when that device leaves, when fewer than three devices are left, and with `older: false`. A device that left and
  comes back is told of anew by the node. After a reconnect nothing is carried over: the page starts without it, and
  the node says it again about 20 s later. Each device judges for itself, so it can stand on one and not yet on another.

| Who | The line (`txt_call_older_device`, one for all) |
|---|---|
| one person | "{name} needs to update CIRIS. Until then, the sound in this call may not reach everyone." |
| two people | "{name} and {other} need to update CIRIS. Until then, …", in the order of their names |
| three people or more | "Several people need to update CIRIS. Until then, …" |
| the reader's own other device | "CIRIS on your other device needs an update. Until then, …" |
| that one, and other people's | "CIRIS on your other device needs an update, and not only there. Until then, …": first what the reader can change themselves |

Where the same device is why the call has no video (`call.video_all_must_update`, §2.2), "Video is off until then, too." follows, and the
line about the video is not there beside it.
A person with two such devices is named once. They are in the call, so they are named as their tile is, never "someone in this
room". "May not reach everyone" names neither people nor devices, because it has to hold for two people with three devices.

**"In this call"** is the node's own word, any of: `attendee_joined` or
`attendee_device_joined` for them, `leg_up` for a device of theirs, or `in_call` listing
them `connected`. A link that is up is in the list because a node says "in another call"
of someone it could make no link to, and was seen to say it of the very person whose call
this device then joined (below): a line that stayed until an `attendee_joined` would then
stay for the whole call.

**Who `{name}` is.** The name this device knows for that person: a contact's, found by the
fed-ID the node sent for their key or by the key itself, else a name learned from the
room. The node sends that fed-ID as `person` beside `member` in the event itself, where it
knows it (CIRISServer 0.7.8); for someone it names so and this device has no name for, the
contacts are read again, once. When it knows none, and when the node names only a device
(`member: null`), the sentence says "Someone in this room" (`mobile.call_someone`). Never a
key, and never the head of one, which a tile's label may fall back to.

**A `cause` is not drawn.** `call_waiting` and `member_waits` carry edge's token for why
(`call_waiting_to_be_let_in`, `call_group_unavailable` and others). The line is the same
for each, and for a token this client has never seen.

**In the model** (§2.2): the seven lines are seven values of `call.line`, each a
`FieldRow`; `connecting` is not drawn while `waiting` is. The ends are values `call.left`
already had. The seven are walked with no ring's states beside them, which is the model's
bound and is said where it is set.

Held by `CallPerDeviceTest`, one test per row: with none of these frames read and no
`reason_id` kept, 16 of its 22 fail.

**On real nodes** (2026-12-17; a build of CIRISServer `next/0.7.2` at ee4717bd, edge
47.4.4, for this Mac; two nodes on one machine, each claimed from its console, one keyed
room between their owners; `call_scenarios.py`, no media). What was said, and what a
person would have read:

* **A join was never let in.** In every call of two, on three pairs of nodes, the one who
  joined said `call_waiting {cause: call_waiting_to_be_let_in}`, `stranded` about 5 s in,
  and `call_ended {ended: not_let_in, reason_id: call.end.not_let_in}` 20 s after its join
  (edge's `LET_IN_WITHIN`), twice within a quarter of a second. No `leg_up` came on either
  socket, so no `ready` either. That person read "Waiting to be let into the call…", from
  5 s also the `stranded` line with Rejoin as it was then drawn, and at 20 s "This device
  couldn't be let into the call. Try calling again." with Rejoin. Today the `stranded` is
  kept and not drawn while the device waits (§2.4), so they read the first and the last.
  Pressing that Rejoin opened a call
  of their own, which gave way to the first (`call_replaced {why: live_call}`, then
  `call_ended {ended: replaced, reason_id: call.end.replaced}`): §2.5's switch, as a 0.7.2
  node words it, and then the same wait again. Waiting 60 s after the room was made before
  the first call changed nothing, and nor did which of the two opened. Both nodes logged
  `catch-up: an owed duty this node does not know duty="EpochGrant"` and `rooms: an
  envelope did not open … to_person=false`, and counted `mesh_device_list_unavailable` and
  `call_leg_other_call`. Whether this is the build or these nodes (each claimed from a
  console, with no device list of its owner's) was not found from outside: **open
  (CIRISServer)**. The same scenarios connect on 0.7.1.
* **The one who opens waits too, for about a second.** The opener's socket said
  `call_waiting {cause: call_group_unavailable}` and `call_started` 0.4 to 2.0 s later in
  most calls, so the person who started the call reads "Waiting to be let into the call…"
  for that long.
* **`stranded` came about 5 s into every call of two**, on both sockets, with nothing lost
  and nobody gone. Closed (§2.4): in these calls no leg came up at all, so each node had
  someone to reach and a link to no one for five seconds, which is what `stranded` says.
  The line it drew then spoke of the room's keys and nothing took it back. Today the one
  who opened, where it had been let in by then, reads "This device can't reach the others
  in this call." with Rejoin, which was true of these calls; the one who joined was still
  waiting, and for them it is kept and not drawn.
* **`member_in_other_call`** came when both pressed call at once: the socket of the call
  that stayed said it of the other person 0.3 s after its join, with their room key as
  `member`, and their `attendee_joined` followed when their call gave way. It also came,
  in later calls of a room, on the socket of a join into that very person's call, with no
  `attendee_joined` after it; "in this call" above is written for that.
* **A 0.7.1 node in a 0.7.2 node's call** got `leg_up` and `ready`, then `leg_down
  {link_closed}` and `leg_up` again about every 14 s; the 0.7.2 node said no
  `member_must_update` in 32 s, no `leg_up`, and its `call_waiting` ended in `call_started`.
  So the older side reads a call that connects and then "Reconnecting…" on and off, and the
  newer side reads nothing about the older one. Edge says `member_must_update` of an
  attendee who left no KeyPackage for the call's group, which a 0.7.1 node is evidently not
  counted as: **open (CIRISServer)**.

**Not produced on a node**, each held by the unit test only: `member_must_update` (above);
`member_waits` (two changes of the room's roster made at once); `start_a_new_call` (the
call's group going on without this device); `own_media_withheld` and `own_media_resumed`
(a slow uplink with media on it); `first_sound`, `target_bitrate` and `keyframe_wanted
{why: leg_up}` (a leg, or sound, which no call here got); `not_alerted`;
`attendee_device_joined` and `attendee_device_left` (a second node of one person: the
fixture claims each node for an owner of its own and has no step that adds a node to a
person, which is CSD-147's ceremony); and the ends `removed`, `start_a_new_call`,
`not_started` and `backgrounded`.

### 2.8 The stage: how a call looks

**Status:** designed 2026-12-23 at the owner's word: "make it look like a proper app", and "we support large rooms, so
it needs to be a proper stage capable of N participants with focus and screen sharing". Built (`ui/screens/CallStage.kt`
draws it from plain values, `ui/screens/CallScreen.kt` fills them from the call, `calls/stage/` decides what goes where).
Not run on a phone, nor with more people than a node carries. Where an earlier paragraph says where something is drawn,
this section replaces it; what each line says, and when, stays as those paragraphs have it.

Sketches, with drawn figures in place of people: `docs/design/call-stage/many-people.html` and `two-people.html` (the
second was drawn before People had its button). Where a sketch and this text differ, the text holds.

**The picture is the screen.** A call fills the page with the people in it, on a dark ground in both themes. There is one
stage for any number of people; two is its smallest case. "A phone" is here a page under 600 dp wide or under 480 dp high,
on whatever device: a phone on its side is one, and so is a window made as small. The page measures itself (`callIsCompact`).

| | |
|---|---|
| **Everyone** | A grid. Its columns follow the page's size: a tile is at least about 150 dp wide, wide in shape on a computer and nearly square on a phone. More people than fit are on further pages: swipe, the arrow keys, or the two page buttons, with "Page 2 of 3" |
| **Focus** | One person large, the others in a strip: at the side on a wide window, at the bottom on a phone. The strip's last tile, "+30", opens People. The large place goes to whoever speaks, or to the person someone picked |
| **A shared screen** | It takes the large place by itself where nobody is picked, fitted whole and never cropped. With a person picked it is the first tile instead, and where this person chose Everyone it is the first tile of the grid, whole there too; a press on that tile gives it the large place. One that brings no picture for about 5 s gives the place back, and the people stand as if nothing were shared; with its next picture it has the place again. If this person picked it, it stays, with its owner's initials in place of a black area, as before its first picture. A pinch or the mouse's wheel brings it closer, and a drag then moves it. The people are in the strip, whoever speaks first. With two shares the first is large, and the other is a tile whose press makes it the large one. When it ends, the arrangement from before comes back |

*To begin with:* alone, there is the room's circle, as on the way in, or one's own picture with the camera on. One other
person has the stage, with one's own picture small beside, under or on theirs (none in a voice
call); two to four others are a grid; five or more are Focus. The person's own choice, Everyone or Focus, wins and lasts
for the call, with a shared screen as without one: in Everyone all are seen at once, the shared screen first, then the
people, then oneself. The two stand over the controls, on a very wide window at the start of their row, and on a phone in More;
neither is on until the person chooses.

*Picking.* A tap on a tile, or on a name in People, gives that person the large place and says "Pinned". The same tap
again lets go, and so does choosing Everyone or Focus. A pick wins: over whoever speaks, and over a shared screen, also over
one that begins later, so nothing jumps. The shared screen is then the first tile, with its name, and has its place before
one's own picture does; a press on it lets go of the person and makes it the large one. When the person is let go or
leaves, the shared screen is large again. Somebody behind "+30" is picked by their name in People.

*Whoever speaks* takes the large place after 1.5 s of speech and keeps it at least 3 s. It is never the person
themselves. While nobody has spoken yet it is the first in the order, so the place is never empty. This device works it out from the sound it plays: it is not sent and not logged. It is drawn as a frame
round the tile, and read out only for the person in the large place.

*Tiles do not jump.* They stand in the order this device first saw the people, and those already there when it joined in
the order of their keys. The node gives no time of joining, so two devices can differ. One's own tile has a fixed place.
Someone who speaks on a further page changes places with whoever on this page has been silent longest, at most once in
3 s. The node sends its list whole, again at most once a second when it changed; it is compared by key, and a tile that
is still there is never drawn anew.

*In a call of two, a picture keeps the way up it was sent.* The tile takes the shape of its picture, from the picture's own
width and height, and the page makes room for tiles of that shape (`pair`). A wide picture on an upright phone is as wide
as the page and as high as it needs, and an upright one in a wide window is an upright tile.

- Never stretched, and never cropped across: a wide picture is not made an upright one. On a page that is the other way up
  all of it is seen. On a page of its own way up at least nine tenths are, trimmed only to fill more of the page, and where
  that covers the page the picture is the page, with the top line and the controls on it. A phone on its side gives a
  picture its whole height, behind the two.
- One's own picture has its own shape too, and is always the smaller one. It stands with the other as one block in the
  middle of the free room, under it or beside it, and in the other's corner where there is no such room. It stands on no
  words and no control, and is smaller or away where a notice needs the place.
- When somebody turns a phone, theirs or one's own, the picture comes in its new shape and the page follows in one step.
  Nothing glides. Until the first picture the place is the page with the circle; the first picture changes it once. A
  camera turned off leaves the tile where it was, with the circle in it.
- Beside a shared screen, in Everyone and where one's own picture is the one picked, a tile has its picture's shape as well.

*With three people and more a camera is cropped to its tile, never stretched, with room kept over the head. Without a
picture, a tile is a calm circle with the initials, and the name.* The circle's colour goes by the name, so a person has the same one on the ring,
before the call and in it; for someone nobody here can name it has a question mark. It stands clear of the name, and a tile
too low for both has the name alone. Every tile has the name on it, except
where one person fills the page and the top line has it. That somebody's microphone is off is not said: muting stops the frames and the node tells nobody, and
frames that stopped can also be a link that is bad.

**`stage(...)` is a function, with no drawing in it:** `(others, self, shares, pinned, speaker, arrangement, size, page) ->
(main, tiles, columns, strip, page, pages, more)`. Its test walks 1, 2, 3, 4, 5, 9, 12, 34 and 200 people on a phone and a
window, both ways round; the reading direction is the drawing's, and turns the arrow keys (`pageAfterArrow`). No number of
people is written in it. How many a call holds, and how many may be seen, is the node's to say (`max_people`,
`video_max_people`).

**The top line** has back, the room's or the person's name, and one line under it, which is the first of these that is
true (`statusLine(...)`, a function with its own test):

1. waiting to be let in;
2. with nobody else in the call: ringing {who}; nobody answered, and why; what came of the ring; waiting for others;
3. connecting, or no one reached;
4. reconnecting, with one other person (with more it is on that person's tile);
5. ringing {who}, while others are already talking;
6. the running time, and with three or more how many are in the call.

A ring comes before "Connecting…" while nobody else is there: it is what the call is waiting for. "Not saved" is always
there while the call is: a small mark at the right, on a phone in the line itself. Stop everything keeps its place
(CSD-149, CSD-145). On the way into the call the line says "Joining the call…", and there is nobody on the stage and no
control but Leave.

**Whoever shares sees it all the time.** While a share lives, a mark on the top line says "You're sharing your whole
screen" or "You're sharing one window", with Stop sharing beside it. On every other page the call bar says the same, with
the same button. No notice takes its place and no panel covers it: a person who has forgotten that they share shows
others what they did not mean to. A phone's system is asked once what to share: while it asks, another press asks nothing.

**The controls** are round, at the bottom, each an icon with its word under it: Mute, Stop video, Share, People, Chat,
More, Leave. The one for the camera is there in a video call the node carries video for, while this device has a camera.
On a phone Share is in More. Leave is red, the only one that is, and always the last. A control says its state in
the icon and in the word: Unmute, Start video. They are at least 48 dp, and they do not hide by themselves. A word is never
cut: at large text or in a long language the row wraps. Where the stage is too low for that (a panel open on a small phone,
a phone's keyboard under the chat), the words go, all of them at once, and the circles stand in one row: nothing stands
over the top line, the notice or a person. A screen reader hears the words all the same, and with the room they are back.
The line with the pages goes in the same way, after them (`stageRoom(...)`, with its own test), and a row of pictures too
low to press is not drawn, nor is anything decoded for it.

**One panel at a time:** Chat, People, More, or what can be shared. On a wide window, and on a phone on its side, it
stands beside the stage; on an upright phone it takes the lower part of the page and the stage the upper (§2.3). The call
stays in sight. Each has its name and a
close, and the control that opened it closes it too. Opening one puts the other away. No panel is
open when a call starts, so a message could go unseen: the Chat control carries the number of messages that came since
the call began or the chat was last on screen, beside the call or on its own page. It is the value of `btn_call_chat`, and
is read out once when it goes from none to one, not for each message. `unread(...)` counts it, with its own test; one's own
messages are not counted, and none is until the room was read once. While the chat is closed only the messages are read,
every 5 s; the room's files are not, since nothing of the call shows them. Opening the chat reads both at once, and from
then on every 5 s.

**One notice at a time,** over the picture under the top line, in words, with its one act beside it. The others are
counted ("2 more", which opens More, where they are listed). It leaves a grid or a strip the room of one row; where one
picture is the page it may reach down to the controls, and one's own small picture gives way to it. What does not fit of
its words is reached by a scroll. Where there is no room for a line of it with its act (a phone's keyboard is open, large
text beside a panel), it waits until there is, and More lists it with the others meanwhile. The order:

1. *The call does not work, or something needs the person:* can't reach the others (Rejoin); can't connect to {who} (Try
   again, where it helps; else More, where the reason is in full); the microphone did not start (Try again); the camera did
   not start (Try again); start a new
   call; you're muted, said when this device hears you speak while Mute is on (Unmute), once until you have been silent;
   sharing was refused, or it is not known whether it started or stopped; H.264 is needed to see {who} (opens the
   switch).
2. *Good to know:* this is a video call without your camera; video is for so many people; not everyone here can show
   your video (§2.9); what you send is paused; somebody's CIRIS is too old for this call to reach everyone (§2.7); {who}
   must update, is in another call, or waits; {who}'s video is paused.
3. *Past:* connected to {who} again; {who} left the call.

An act that opens More is not there while More is open. In a call too big for video nothing is said of a camera that did
not start: it would not be sent.

`rank(...)` is a function too, tested over every value of `call.line`, so a line with no place in the order fails the
test. Whoever is or was in the call is always named. A contact who is not named yet makes the app read the contacts
again, once per person; until then, and for someone who is no contact, the short key stands, as in the chat (§2). It never
says "Someone left". A sentence about someone who is not in the call (must update, is in another call, waits) has a name
in it or "Someone in this room", and no key (§2.7); and that somebody is in another call is said once, by the ring's own
line where it found them so.

**Before a call:** the name, once, in the top line as on every page (CSD-149 §2.1); the room's circle; and two large
buttons, Voice call and Video call, in sight without a scroll on a phone on its side too. Under them is one quiet row with how the
others hear of it ("Ring them"), which opens the three choices. Then, only where it is true, one short line: the call
ends when the app leaves the screen (a phone or a browser, never a computer, whatever the width of its window). Who may
keep what is sent belongs here too, once a node says it (below).

**A ring** is the same banner in the same language: the name, "Video call", and two round buttons, Decline and Answer:
beside the name, or under it where the words need the width, and both there at any text size. Each is pressed once: a
second press in the same breath tells the caller nothing more. Over a call's stage the banner keeps clear of the notch.

**After a call** the page says "Call ended", how long it was where somebody else was in it, Call again, and Back to the
chat. Under Call again stands what it sends, "Video call · Ring them" (L12). Why it ended is said only
where it is more than that somebody left. On a phone on its side the time stands beside "Call ended", so that Call again is
in sight without a scroll. The person who presses Leave is not shown this page: they are back in the chat
at once, as today, because they know it ended.

**Over any picture everything can be read.** Where a picture is the page a dark shade lies under the top line and the
controls, and words over a
picture stand on a dark ground, at 4.5 to 1 against white and black pictures alike. A mouse that rests on the large picture
does not change its colours. The page keeps clear of the notch and
the system's bars and the keyboard, upright and on its side, and works at twice the text size, right to left, and with every row of a
panel reached by scrolling.

**"You're muted" and the microphone.** Muting stops what is sent, at once; it does not close the microphone (`CallAudio`:
the sound is read and thrown away before it is encoded). That is what lets this device notice speech. Only the loudness
is looked at, it stays in memory for a moment, and nothing of it is kept, sent or logged.

**What a picture costs.** This device decodes only what it draws: a tile on another page, a stage behind another screen
and a hidden window decode nothing. A picture that comes back into view waits for the next keyframe, at most 2 s, and
shows the initials until then. Sound is never cut for it. Decoding less saves work on this device and nothing on the
network. The app sets no limit to how many pictures it shows at once: a call carries video for four people at most (§2.2), so
more than three pictures and what is shared do not come. Before a node carries more, the number is measured and
written here (to begin with, 9 on a computer and 6 on a phone), and the rest show initials.

**What today's node carries, said as it is.** Four people with sound, and video and sharing for as many as the node says:
two, and up to four where every device in the call says so (§2.2). Over that number the stage
shows initials and one line with the node's own number. There is no empty grid and no greyed-out button. The stage with
34 people is looked at with a pretend call, which only test mode has, on a computer (`CIRIS_TEST_PRETEND_CALL=34` beside
`CIRIS_TEST_MODE`): it stands in place of the app until it is left, with drawn figures, no sound and no socket. The
picture itself says PREVIEW, every one is marked "preview" where it is kept, and none is used to show what the network
can do.

**Where each thing on the old screen went:**

| Was | Now |
|---|---|
| `call_ready` "Your microphone and camera are ready." | not drawn once in a call; the tag stays on the stage, so a run can read `voice` or `video` |
| `txt_call_waiting`, `txt_call_connecting`, `txt_call_not_reached`, `state_call_alone`, `row_call_rung.*` (it was `row_call_rung_*`), `txt_call_no_answer` | the line under the name, one at a time; who was rung is in People too |
| `txt_call_tile_reconnecting.*` | that line with one other person; that person's tile with more |
| `media_call_self`, `media_call_video_*`, `row_call_tile.*` (it was `row_call_tile_*`), `card_call_tiles` | the stage: a tile is the picture and the name in one |
| `txt_call_stranded`, `row_call_path.*`, `txt_call_audio_unavailable`, `txt_call_video_unavailable`, `txt_call_new_call_wanted`, `txt_call_h264_needed.*` (one for each person, it was one line for all), `txt_call_share_refused`, `txt_call_share_not_known`, `txt_call_share_stop_unconfirmed` | the notice, first rank, each with its act |
| `txt_call_video_limited`, `txt_call_own_withheld`, `txt_call_older_device` (new), `txt_call_must_update.*`, `txt_call_in_other_call.*`, `txt_call_member_waits.*`, `txt_call_members_wait`, `txt_call_tile_paused.*` (it was `txt_call_tile_paused_*`), `txt_call_audio_only` (it was `call_audio_only`) | the notice, second rank |
| `row_call_departed.*` (it was `row_call_departed_*`), `row_call_path_restored.*` | the notice, third rank |
| `btn_call_mute`, `btn_call_camera`, `btn_call_chat`, `btn_call_leave`, `btn_call_share`, `btn_call_share_stop` | the round controls; while something is shared Share is not among them, and Stop sharing stands beside what is shared, on the top line |
| `txt_call_share_one` (new) | More |
| `btn_call_show_share.*` (new) | the tile of a shared screen that is not the large one: a second one, or any while a person is picked or in Everyone |
| `txt_call_sharing` | the top line, with Stop beside it, for as long as the share lives; also on the call bar |
| `btn_call_share_pick_*` | the share panel; a phone opens the system's own |
| `card_call_chat` | the panel; not open to begin with |
| `row_call_relay.self` and its switch, the H.264 switch (`state_call_h264`, it was `card_call_h264`) with Cisco's sentence and the licence, `txt_call_save_unavailable`, a path's details, `txt_call_share_unavailable_here` | More |
| `txt_call_save_state` | the mark "Not saved" |
| `opt_call_save_mine`, a button nothing could press | gone |
| `opt_call_alert`, `txt_call_alert_says` | behind the row that names the choice |
| `row_call_reach_*` | before a call, under the name |
| `btn_call_rejoin` | "Call again" on the page after a call, and where a join got no answer |
| `txt_call_left_unconfirmed` | in the room's chat, or wherever the person is after Leave (§2.3); on the page after a call a phone left by itself |
| `btn_call_back` | on the stage `btn_call_back_in_call`, on its own top line; before a call and after one the shell's arrow, `btn_nav_back` (CSD-149), which was the only one drawn there |

**Asked, and not drawn until a node has it** (read in CIRISServer v0.7.7 and CIRISEdge v47.7.0; the server's session,
2026-12-23):

| What | As it is | Whose |
|---|---|---|
| More than four people | Two constants of the server, `CALL_MAX_PEOPLE` and `VIDEO_MAX_PEOPLE`, which nothing beyond has been measured for. Edge holds at most 16 attendees in a call, counted in devices and not people (`MAX_ATTENDEES`) | CIRISEdge measures, then CIRISServer raises |
| A shared screen in a room of three or more | A share counts as video, so it is refused over the call's number (§2.2): two, or up to four from CIRISServer 0.7.10 on | CIRISEdge, CIRISServer |
| Join and only listen | Every join opens a stream of one's own and counts as a full person. No control says "Listen" until a node names it | CIRISServer |
| Ask for a smaller picture of someone | `POST …/call/layers` passes a limit on to the sender's side. A frame marked as the base layer passes every limit, and this app's encoders mark their frames so, except that Android's H.264 can mark temporal layers. Asking would save next to nothing, so the app does not ask | CIRISClient: encoders with layers. Then CIRISEdge |
| No picture from one person | Not possible: `audio_only` still lets the base picture through. So nothing here is called that | CIRISEdge |
| That somebody's microphone is off | Nothing says it: a mute only stops the frames | CIRISServer, if it should be said |
| Who may keep what is sent, said before joining | The node answers "not yet" (`call.room_may_keep.not_yet`), so the line is not drawn | CIRISServer |
| When each person joined | Not in the node's list | CIRISServer, if the order should be the same for everyone |

### 2.9 Large video: up to 4K

**Status:** designed 2026-12-25, **not built**. Until it is, a camera is sent at 640x480 and a share inside 1280 (§2),
and no line below is drawn. The numbers were measured on one Mac (M4, macOS 26.5) with the tools in `spike/video4k`, a
moving 4K film, H.264 by Apple's encoder. One test call of two apps on that Mac held 2160 lines for three minutes, at a
rate far too low by a fault since mended; nothing of this has run on a phone or with a camera.

**What a person gets.** Where the line carries it a call is as sharp as the camera is, up to 3840x2160 at 30 pictures a second, about 20 seconds
after it began, at home and over the internet alike.
Through somebody else's device it is at most 1280x720, and with an older device in the call it is as today. Nobody chooses a
size: it follows what the line and the devices carry. **The sound comes first**: a picture is made smaller before a word is
late.

**What decides the size.** The node says it on the call's socket, first at joining and again when a value changes:

`{"type":"video_limits","large_frames":false,"frame_budget_bytes":200000,"target_bps":null,"path":"local"}`

| It says | This device |
|---|---|
| no such message | Sends as today: this is an older node |
| `path: local` or `direct` | Climbs up to 2160 lines, at one pace (below). `local` says that nothing is in between, and no more: it can be a home network, and a device dialled directly over the internet (CIRISServer, 2026-12-26) |
| `path: relayed` or `unknown`, or a word this client does not know | Stays at 720 lines and at most 1.5 Mbit/s for camera and shared screen together, whatever `target_bps` says (below): somebody else's line carries it, or may. A direct way between two networks always reads `direct`; `unknown` is a relay, or one network that has no entry for the way (CIRISServer, 2026-12-27) |
| `path: null` | Nobody is linked: today's sizes |
| `large_frames: false` | Today's sizes, at the rate that was asked for before there were limits (`CallBitrate`; nobody linked: as it was). With one side on 0.7.9 a large picture mostly does not arrive (measured by the server's session, 2026-12-25: 4K at 20 Mbit/s 6 of 100 pictures, 1080 at 3 Mbit/s 37 to 68, 720 at 1.5 Mbit/s 95 to 100) |
| `frame_budget_bytes` | No picture over it is given to the node. One that comes out larger is not sent, the size goes a step down, and the next picture is a keyframe |
| `target_bps` | All that this device sends together is at most this, divided as below. A stream's encoder is asked for at most its part, and the size is the largest that still looks right at it. `null` is no limit: on a good line it stays so for the whole call, and a number only comes once something has backed up. So without one the picture climbs. A number is the ceiling at once; when it is lifted the climb goes on from there, without a jump |

**Nobody begins at full rate**, whatever `path` says. With 10 Mbit/s up and a picture of 21, 9 of 100 pieces of the sound
arrived, three seconds late, and in 45 s the node said nothing of it (measured by the server's session, 2026-12-25; the
queue stood in the operating system, and CIRISEdge is to mend it). So every large stream begins at 720 lines and
1.5 Mbit/s (CIRISServer: begin at 1 to 2), and what goes out before the node's first word goes into the line unseen.

**The climb** (`LineRate`): half as much again every 3.5 s, where `path` is `local` or `direct`, as long as nothing complains and no number holds
it back. 3.5 s are longer than the node's warning takes on a slow line (1.1 to 2.8 s, measured 2026-12-25).

| Seconds | 0 | 3.5 | 7 | 10.5 | 14 | 17.5 | 21 | 24.5 |
|---|---|---|---|---|---|---|---|---|
| Mbit/s asked for | 1.5 | 2.3 | 2.5 | 5.1 | 7.6 | 11.4 | 17.1 | 20 |
| Lines | 720 | 720 | 720 | 1080 | 1440 | 1440 | 2160 | 2160 |

Why this pace: it is the one that was run (CIRISServer, 2026-12-26, one call each): whole on a home line, and at 25 Mbit/s with
1 % loss 98 of 100 pictures came. The one before went from 1.5 to 8, 12 and 20 Mbit/s in steps of 3.5 s where `path` was `local`,
and of 10 s elsewhere from 2.5; it was never run on a slow line. It may come back for a line once it has been.
A size is opened once the rate looks good at it (60 % of its whole rate), so there is one new encoder and one keyframe for each
size, and none for a rate. After a number has come or fallen no size goes up for 10 s, and without a number no rate either.
**Where somebody else's line may carry the picture** (`relayed`, `unknown`, a word this client does not know) camera and shared
screen together ask for at most 1.5 Mbit/s (`OTHERS_LINE_BPS`; agreed with CIRISServer, 2026-12-27), the sound beside it, also with `target_bps: null`. A lower number of the node's
stays the limit. It is taken off the total before that is divided, so the size, the rate and both parts go by the same number.
A way that gets worse in the middle of a call counts with the next picture. When it becomes direct, the climb goes on from there at its
usual pace: a limit of our own says nothing bad about the line. A larger rate is not climbed to while
the size may not grow (on battery, beside a share): what was never sent tells nothing about the line. A camera beside a
shared screen gets a quarter of what the screen has got to, 150 kbit/s at least, while there is no number.

The two ends of one link may name its `path` differently: so it
is no proof. A size that has proved itself stays when the word changes, except to one of those three; a
better word is climbed to and never jumped to. A value this client cannot read counts as the careful one: `large_frames` as false, `path` as nobody linked. The
`frame_budget_bytes` in `ready` stays what it is for audio and today's sizes, and does not decide here. The same message
rules a camera and a share.

**One number for everything** (`SendSplit`; CIRISEdge at e395df7f: the measured rate less its own traffic, times 0.92, the
sound counted in and not taken off). So no margin of ours is taken from it, and it is divided in one place: 50 kbit/s for the
sound with its wrapping, then the shared screen, then the camera from what is left. The sum is never more than the number.

* *Beside a share the person's small picture stays while it costs little:* with 1 Mbit/s or more after the sound, 150 kbit/s
  are kept for the camera and the share has the rest; what the share does not ask for is the camera's too. Under 1 Mbit/s
  the share runs alone and the camera is paused, until there are 1.25 for 5 s. Measured with a page of small text through
  Apple's encoder, 1080 lines, five pictures a second (2026-12-25): at 850 kbit/s it reads as at 1,000, standing and
  scrolling. The 150 cost the share a size in two narrow places, 1.2 to 1.35 and 2.0 to 2.15 Mbit/s; the page was read
  there as well.

* *A smaller picture before none* (0.8.2). By what the node names in all, the voice included, with nothing shared:

  | `target_bps` | The camera |
  |---|---|
  | 130 kbit/s and more | the usual picture, asked for at least 80; it comes back from 150 (a computer without the node's word, or beside an older device: 70, from 120 on) |
  | 100 to 130 | 320x240, a phone upright 240x320, asked for 50 (`VideoBox.SMALL_CAMERA`) |
  | under 100 | nothing: the voice alone. The others see the initials, as for a camera turned off, and this person reads "Your connection is slow, so some of what you send is paused." (`txt_call_own_withheld`, the sentence for the node's own withholding) |

  Nobody is told of the small picture: it is the same face, softer. A shared screen has no small one: it is not sent under
  100 of its own, and comes back from 200 while the camera is on, from 100 while it is off. Measured with libaom on a Mac at 50 kbit/s (2026-12-26): 240x320 gives 29.6 dB where
  480x640 gives 29.1 for an ordinary film, 24.6 for 23.8 in the busiest one, and there it keeps to its 50 where the larger one sends 61.
* *What is not sent has no part.* A shared screen with too little to be sent leaves the camera all that is left after the
  sound, by the table above, and one that has given no picture for 5 s does so too. The node's word tells why this has to be:
  while only the voice goes out it is 150 kbit/s at the most, which means that pictures may come back, and it grows only once
  they fill it (CIRISServer and CIRISEdge, 2026-12-28). So whatever was held back has to be able to return at 150, and one of the
  two does: the camera where it is on, else the shared screen, each after the 10 s below. Never both at once: beside a camera
  that is on, the shared screen waits for 200 of its own, and when it is sent again the camera steps back as before. Having
  made room for it does not lengthen the camera's next wait. With a node
  that says its word in this way no one dip leaves a call without a picture, whatever was on (`HeldBackTest`).
* *A computer's shared screen beside an older device is not sent.* With `large_frames: false` the node's number stays at 130 for the
  whole call, so a share has 80 and needs 100. It could be asked for 80, and that was tried and not taken: a page of small text at
  1280x720, five pictures a second, in the AV1 of a computer (2026-12-28), can be read at 80 once it stands, and three seconds after
  a scroll, but the encoder does not keep to it. Asked for 80 it sent 185 kbit/s standing, 278 while scrolling and 647 in its busiest second
  (asked for 150: 196, 308 and 833), and on such a line that is the voice's room. A phone's share is asked for 50 and is sent. Such a call
  is one of two people. The line is not what is slow there, so while only the share is held back the person reads "Somebody in this call
  needs to update CIRIS. Until then, your screen isn't shown." (`txt_call_own_withheld`, value `share_needs_update`). With the camera
  held back too, or the node's own word about the line, "Your connection is slow, …" stands.
* *Off quickly, on slowly.* The word swings: with four people one app got 32 words in 25 s, between 1.1 Mbit/s and 0 (CIRISServer,
  2026-12-26). So a lower word counts once it has stood for 1.5 s without a break, and a 0 of half a second changes nothing. The picture
  becomes larger or comes back only after the word, dips and all, has been a fifth over the limit for 10 s (for the usual picture 150 in all is enough); where that did not last
  30 s, for 20 the next time, and then for 40. Before the first word there is nothing to wait for. An encoder that takes another
  rate while it runs (H.264 for large pictures) follows each word at once. With that row played twice over, the picture changes
  its size not once, and no more than the word allows is sent for longer than 1.5 s (`SwingingTargetTest`, which plays every file in `call-target-rows/`).
  The 1.5 s are tight: in a model of the rule 1.2 s would have changed that row's picture 4.8 times a minute, and 1.3 s not once. The row is
  rounded to 0.1 Mbit/s; with other values inside the rounding, 300 times, the picture never changed its size, and more than the word
  was sent for up to 1.7 s. AV1's encoders take a rate only at their opening, with a keyframe, so their rate waits the 1.5 s as well.
* *Somebody joins:* until their device has said what it shows, the node may say `large_frames: false` or count it as silent. In a call
  that runs, that counts after 2 s, so nobody's picture shrinks at each joining. As the first word of a call it counts at once.
* *At today's size in AV1*, which is what goes out with an older device in the call, the encoder takes a rate only when it is
  opened, and an opening is a keyframe. So from the first `video_limits` on the rate has steps: of 400 kbit/s for a camera 400, 250 and 150; of 800 for a
  share 800, 500, 300, 200 and 100, and a camera's usual picture never under 80. Down after the 1.5 s, up after 10 s with room for the next.
* *Three and more people:* whether each direct copy counts by itself is open (CIRISEdge). Here the number means all that
  this device gives its node.

**What everyone can show** (settled with CIRISServer 2026-12-25; from 0.7.10). Every client shows AV1, but a
computer shows H.264 only where it has a decoder (§2, "Capture and codecs"), and a slow device must be able to say that
4K is too much for it. So each device says what it can show, when it joins and again when that changes, the whole list each
time: `"shows":[{"codec":"h264","max_height":2160},{"codec":"av1","max_height":720}]` in the join, later
`POST …/call/shows` (204). `max_height` is the shorter side. `video_limits` then carries, of all the OTHER devices
together, `shows` (per codec the smallest height, or `null` where nobody named one) and `silent`, how many have said nothing:

| The node says | This device sends |
|---|---|
| no `shows`, or `null` (nobody else yet) | Today's sizes, in AV1 where it sends AV1 today |
| `silent` over 0 | The same, never over a height that is named: an older device is there, or one whose word is on its way |
| `silent: 0` | The best in the list that this device can send, a camera and a share alike, within the frame budget and the rate |
| `silent: 0` and nothing it can send is in the list | Nothing, and the person is told: "Some devices in this call can't show your video, so it isn't sent." (`txt_call_nobody_can_show`, a notice of the second rank, while the camera is on) |

`sendAs(...)` is that table, with its test. It is a wish and not a promise: a device goes a step down by itself when it is
asked for a keyframe again and again. A call begins with AV1 and goes up from there, never the other way round. What a
device says of itself is measured, or read from its system; it is not a table of models in the code.

**The steps** are 2160, 1440, 1080 and 720 lines, then today's size. The rates each asks for are in the code
(`VideoLadder`) and nowhere else. A picture is never made larger than its source.

* *Down at once* when the node asks for a keyframe twice within 5 s because something did not arrive, when a picture was over
  the budget, when a frame found no room on the way to the node, and when `large_frames` or `path` allows less. One keyframe
  asked for is chance: the climb waits, the size stays. One asked for in the first 2 s, or for a link that came up, is no
  loss; and what was on its way when the size changed does not count a second time. `keyframe_wanted` names the stream and
  not who asks, so it is counted per stream.
* *A link that closed* (`leg_down`), when it was the last one: today's size at once, and at the next `leg_up` 720 lines and
  1.5 Mbit/s, climbing slowly: it may have died of the picture (21 Mbit/s into 5 closed one after 9 s; CIRISServer). **Of
  several people one:** nothing changes for the others while that person can't be reached, since one picture goes to all and
  a smaller one would not reach them either. When they are back, everybody's begins at 720 again and climbs as their line
  allows, about half a minute: else the same picture would close the link again.
* *`target_bps`* is what the line carries, and it swings (on 10 Mbit/s between 6.5 and 10, every four seconds or so;
  measured by CIRISEdge). The RATE follows each word at once where the encoder can, and else as above (off quickly, on slowly). The SIZE goes down only when even the best word of 2.5 s is too
  low for it, and up only when the worst word of 10 s is enough: so it does not pump. It is
  a ceiling and nothing else. A lower word is obeyed once it has stood for 1.5 s; a higher one, or `null` after a named rate, is approached at
  the pace of the climb (`LineRate`): where the picture asks for less than the line carries the node's number grows without
  end, and it can be lifted while the line is still full.
* *Down after 2 s* in which the encoder, or the way to the node, needed longer than a picture has. A picture that would only
  wait there is left out: the sound goes the same way, behind it.
* *Up* one step at a time while nothing complains (the table above). The first complaint ends the quick climb for good. A
  step that failed is tried again only after 30 s, then 60, then 120: so a call settles, and does not go up and down by
  turns.
* *Without a jump.* A new size begins with a keyframe, and the receiver keeps the last picture until it is there. The tile
  has the picture's shape and not its size, so nothing on the page moves.
* *On battery, or warm.* A phone or laptop on battery, or one whose system says it is warm, sends at most 1080; one its
  system calls hot, at most 720. It goes up again by the rule above.
* *Camera and share together* use one encoder on a Mac (measured: a 4K picture took 70 ms beside another 4K stream, 17
  alone). The share keeps its size, and the camera goes to at most 720 while something is shared.

**A shared screen** is for reading. Its lines are kept and its pictures get fewer: it goes down in pictures a second, from 30
to 15 to 5, before it goes down in size, and gets the pictures back before the next size (`SharePace`). A page that stands
still is sent once a second and not 30 times; not never, because whoever sees it takes a picture away after three seconds
without one (`StreamPictures`). A share is never smaller than today's.

**A keyframe** comes every 5 s at 1080 lines and more, and whenever the node says `keyframe_wanted` or a link comes up
(§2.6). So a picture that comes back into view (§2.8) is asked for or waits 5 s, no longer 2.

**What is said, and where.** In More, one line while this device's camera goes out larger than today's size: "You · 1080p"
or "You · 4K" (`txt_call_sent_size`, its value the size in pixels). It is the size that goes out: 4K is said
from 2160 lines, only where the camera itself gave them. Most Mac cameras give 1080. Nothing is said on
the stage, and no notice when a step changes: the person can do nothing about it.

**How it is done on a Mac**, so that it stays so:

* *Encoding* is Apple's (VideoToolbox), called directly and not through the bundled FFmpeg, whose encoder keeps every picture
  for two frames: 67 ms, against 17. Whether the app may send H.264 so, beside Cisco's library, is **open (the owner:
  the licence)**. It stands behind one switch, off until that is answered.
* *Decoding* is by hardware, 7 ms at 4K. *Drawing* takes the picture as it comes, brightness and colour apart, and one
  shader makes the colours. Today's way builds a bitmap in Kotlin, 27 ms at 4K of the 33 a picture has. Only pictures larger
  than today's go that way, and only where it works: the window has graphics hardware and the colours come out right,
  which is asked before the first one; then two seconds of the other person's pictures are counted, and where it fails or fewer
  of them are drawn than by the bitmap, the bitmap stays (`PictureWay`). At 2160 lines the bitmap draws about half the pictures,
  half a second late, so a device that ends there says that it shows H.264 up to 1080.
* *Memory* for pictures is used in turns, and each Skia image, shader and paint is closed by hand. Left to the collector they
  took 8.6 GB in 30 s; closed, the same run stayed at 1.2 GB.

**On an iPhone** the same way, behind the same switch and the same open question: the system's encoder and decoder, and the
picture drawn from its two planes by the same shader (`PlaneShaders`). It says that it shows H.264 up to 2160 lines. It SENDS at
most 1080: 2160 only once seen on a real phone. The front camera changes to 1280x720 or 1920x1080, 30 pictures a second, when
the call can use them, and back (`VideoSource.wish`): what is not sent is not taken. **Not proven yet, and a simulator
can't:** the camera, how long a real phone takes for a picture of 2160 lines, and what it does to its warmth and its battery.

**A computer's camera** is asked for 1920x1080 and then 1280x720, 30 pictures a second, before today's 640x480, where the computer can
send large pictures. It stays open at that size and hands over the size and the pace the call can use (`FfmpegCaptureSource.wish`),
because opening it again for each size would show a gap. A wide camera then sends a wide picture at every size.

**When a line starves the sound.** A sender sees only its own way to its node. What becomes of it further on, two others know:

* *The nodes* (CIRISEdge, 2026-12-25; from CIRISServer 0.7.10). The receiving node says several times a second what
  arrived when, and the sender's node reads the queue off it, wherever it stands. From 200 ms on it names a `target_bps`, and
  the sound passes the picture; over 4 of 100 lost it does not let the picture climb, over 10 it takes it down. To the app
  that is `target_bps`, which it obeys as above.
* *The listener* (this client: `SoundLate` measures, `ShowsNow` decides). Each frame carries its sender's time
  (`source_ts_ms`), so what arrives later than the earliest piece so far is late by that much, whatever the two clocks say. A
  device whose sound comes 400 ms late or more says that it can show less (`POST …/call/shows`: 1080, then 720,
  then 480), at most once in 5 s. When it has been well for 30 s it says a step more, up to the whole list.

A word of its own from listener to sender (`hears {of, late_ms, missing_pct}`) stays a wish, until measuring shows that these
two are not enough. **To be measured, on one Mac with a line made slow by hand:** how long a call needs until the sound is
on time again after the app obeyed.

**The other platforms.** iPhone: the same encoder and the same steps; it needs a real phone for camera, heat and battery.
Android: 4K only where the phone's own codec list says it encodes that at 30; by the documents alone, and **untried**. Windows,
Linux and the web stay at today's sizes for sending.


## 3. Contracts (who)

**Every route below goes to the node's read API, never to the AI assistant's port**
(CIRISServer#1041; the owner's decisions of 2026-12-19). That covers the call routes, the call
socket, `GET /v1/calls/events`, `GET /v1/calls/ringing` and the chat beside the call, on a
node-only install and on one with an AI assistant, and the app sends nothing else anywhere else
either: from CIRISServer 0.7.4 the node forwards every route it does not serve to a folded
assistant, streamed, WebSockets included. A ring stream sent through the assistant's proxy never
reached the app (Windows and Linux desktops on CIRISAgent 3.0.12 / CIRISServer 0.7.3:
`ring stream dropped: Socket timeout … url=http://127.0.0.1:8080/v1/calls/events`). One place
decides the base, `NodeRoutes` (`platform/NodeRoutes.kt`): an address on the assistant's :8080,
which CIRISAgent's launcher still names, is its node on the same host at :4243. On an install with
an AI assistant the node must name `node:forwards-agent-routes` in `features`; one that does not is
refused before any screen is drawn. `NodeRoutesTableTest` holds the client to both.

| value | endpoint | owner | state |
|---|---|---|---|
| a picture in the chat beside the call | `GET /v1/chat/{room}/files/{id}/rendition` | CIRISServer | from 0.7.10 (CIRISServer#1004); CSD-091 §2.5, whose screen this is |
| the file of a picture in the chat beside the call, to save it | `GET /v1/chat/{room}/files/{id}` | CIRISServer | CSD-091 section 2.6 |
| join, publish, frames, layer policy, leave | `Edge::join_call` and its PyO3 twins | CIRISEdge | **live** at the v44 candidate; live and unkept only. 2-person calls verified (300/300 frames each way, p50 8–13 ms, direct legs) |
| is a call live, before joining | `GET /v1/chat/{room}/call` → `{live, attendees[], my_state, frame_budget_bytes, service_tier, save_state, room_may_keep: {allowed, says}, visible_to_watcher: {visible, says}}` | CIRISServer | **agreed for 0.5.246** (CIRISServer#859). `live` = a `chat:call:v1` row seen within 60 s, re-issued while attending. Both facts are present before join; each `says` is a `call.*` id with English, localized like the refusals. 0.6.0 carries no stream list here (CIRISServer): streams come from `stream_added` |
| which call this node is in, and a call that gives way | `GET /v1/chat/{room}/call` → `joined: null \| {call_id, stream_id, in_call, attendees, legs, …}`; on the call's socket `call_replaced {call_id, why}` (`call_id` is the call that stays; `why`: `both_called`, `rung`, `live_call`), then `call_ended`; `POST …/call` on a node already in a call answers `already_joined: true` with that call, a new `stream_id` and a new `frames_ticket` | CIRISServer | **live on 0.7.1** (`src/call_ring.rs` `give_way`; `call_scenarios.py` `both_press_call`). The end's word is `hung_up` on 0.7.1 and `replaced` (`call.end.replaced`) on a 0.7.2 node (seen 2026-12-17, §2.7). Read by §2.5 |
| join | `POST /v1/chat/{room}/call {video, relay?, default_layer?}` → `{call_id, stream_id, epoch, frame_budget_bytes, service_tier, attendees[], legs[]}`; refusals `call.not_a_member`, `call.anonymous_mode`, `call.privacy_rung`, `call.room_locked`, `call.keep_refused` (the call goes on unkept), `call.plumbing` | CIRISServer | **agreed for 0.5.246**; the person's signer goes to `join_call_as` |
| what a node with per-device calls says | on the call's socket: `call_waiting {cause}`, `call_started`, `first_sound {asked_ms, let_in_ms, heard_ms}`, `start_a_new_call {why}`, `member_waits {member \| null, cause}`, `member_must_update {member, node}`, `member_in_other_call {member, node}`, `own_media_withheld {stream}`, `own_media_resumed {withheld_ms}`, `target_bitrate {bps}`, `not_alerted {why}`, `attendee_device_joined \| attendee_device_left {member, node}`, and `call_ended {ended, reason_id}` with `call.end.not_let_in \| removed \| start_a_new_call \| not_started \| backgrounded \| replaced` | CIRISServer · CIRISEdge 47.4.4 | **0.7.1: not sent. 0.7.2** (`next/0.7.2` at ee4717bd, `src/call_routes.rs`), promised by `chat:call:devices` in `features`; untagged when this was written. On 0.7.8 each of these has `person`, the fed-ID, beside a `member` it knows (`src/call_routes.rs`, `name_people`). Read by §2.7. On two real nodes a join was not let in (§2.7): **open (CIRISServer)** |
| whose device is too old for a call of three | on the call's socket: `member_older {member, node, older, what: ["joins_out_of_turn"]}`; who is in the call by device: `in_call {me: {node, person, other_devices[]}, people: [{person, nodes[], connected}]}`, where `people` leaves this person out | CIRISServer#1136 | from 0.7.10 (`src/call_routes.rs` `look_for_older` at the tag). `me.other_devices` is there since 0.7.9 at the latest (`src/call_routes.rs:2064` at 991ba05e); read by the client from 0.8.2 |
| leave | `DELETE /v1/chat/{room}/call` | CIRISServer | **agreed for 0.5.246** |
| the room's chat beside the call | `POST /v1/communities/{community_id}/leave` (CSD-091 `leave`) | CIRISServer | **not offered here**: the chat drawn beside a call is CSD-091's screen with `onLeft = null`, so Leave (leaving the ROOM, not the call) is hidden while the call goes on; it is on the room's own chat |
| an encoded frame in and out | `WS /v1/chat/{room}/call/frames` v1. One binary message is one frame, integers big-endian. Out: `ver u8 (=1) \| codec_id u8 \| spatial u8 \| temporal u8 \| quality u8 \| payload`. In: `ver u8 (=1) \| codec_id u8 \| spatial u8 \| temporal u8 \| quality u8 \| pub_len u16 \| publisher (UTF-8 key_id) \| stream_id [32] \| epoch u64 \| chunk_seq u64 \| payload`. A payload over `frame_budget_bytes` is refused by event, never cut. Text events, one JSON object each, members as key ids only (never display names): `attendee_joined {member, stream_id}`, `attendee_left {member, stream_id}`, `epoch_rolled {epoch}`, `tier_changed {tier}`, `video_paused {member, reason}`, `keep_refused {reason_id}`, `publish_refused {reason, budget?}` | CIRISServer | **agreed for 0.5.246**. Golden vectors at CIRISServer `tests/vectors/call_frames_v1.json`, pinned on both sides; a `ver` other than 1 is refused by name |
| what this device receives from one member | `POST /v1/chat/{room}/call/layers {member: key_id, policy: {max_spatial, max_temporal, max_quality} \| "audio_only"}` → Edge's `ReceiverLayerPolicy` | CIRISServer | **agreed for 0.5.246**. Applied on this node's leg only; nothing goes to the member or anyone else |
| this device shares a screen or a window | `POST /v1/chat/{room}/call/share` → `{stream_id, frames_ticket, frame_budget_bytes}`; the sharer's frames go on `WS …/call/share/frames` (above) | CIRISServer · CIRISEdge 45.1 | **agreed for 0.5.246**. A node without it answers 404 or 405: not available, by name |
| this device stops sharing | `DELETE /v1/chat/{room}/call/share` | CIRISServer · CIRISEdge 45.1 | **agreed for 0.5.246**. This device stops sending first; no answer is said as "not confirmed", never as the node having recorded it. With nothing live, 0.6.0 answers 200 `{stopped: null, already_stopped: true}` (an earlier 0.6 wheel: 409 `call.no_share`); both are stopped |
| call stats, every 5 s while joined | `POST /v1/chat/{room}/call/stats` | CIRISServer | the node's log only; a 404 or 405 stops the posts for that call; any other failure costs a log line |
| what this device can show, when it changes | `POST /v1/chat/{room}/call/shows {shows}` → 204 (§2.9) | CIRISServer | from 0.7.10; the app goes on without it |
| the Call action exists at all | capability `chat:call` on the node's served capabilities, once the routes exist | CIRISServer | **agreed for 0.5.246**; the client already gates on it |
| who is here | the attendee list and its events, above | CIRISServer | **agreed for 0.5.246** |
| seating a third member | `GET /v1/self/decisions?circle=`, `POST /v1/self/decisions/{id}/answer`, kind `quorum_cosign` first | CIRISServer | **proposed for 0.5.246**. Without it a third invitee accepts and is never seated; the item belongs to CSD-106 and the served queue (CC 4.5.13) · **0.6: not in 0.6.0** (CIRISServer, 2026-12-05): 501 `self.decisions_not_in_0_6` on the next wheel; a room's queue is `GET /v1/chat/{room}/pending` with `POST /v1/chat/{room}/pending/{attestation_id}/voice` (CSD-106 R7, R8) |
| a call is live in this room, N in it | `join_call` writes this attendee's `chat:call:v1` row at room scope, and the server folds those rows | CIRISEdge **live**; CIRISServer **missing** | the Call action becomes Join. A leaver's row stands and no row marks the end, so "live" needs a server rule (§6) |
| waking a closed app | push-to-wake on that row, content-free | CIRISServer#859 | **missing**: until then a person with the app closed sees nothing |
| keeping a stream | `CallOptions::keep = Kept` | CIRISEdge · CIRISPersist#1067 | **refused by name** today; #1068, #1069 also wait |
| the save choice item, and whether this room forbids keeping | the room's policy row | CIRISServer | **missing** |
| capture, encode, decode, render | platform code in the client (§2, Built) | CIRISClient | **built** on Android, iOS, desktop and web; no call between two real devices has been run |
| video only for two people | `video_allowed`, `video_max_people` on the join answer and the `video_allowed` event; `publish_refused {reason: call.video_two_people_only}` | CIRISServer | **live** on release/0.5.246 (`fe0a93ec`) |
| video for up to four | `video_people` in the join; `cause: call.video_all_must_update \| call.video_device_limit` beside `call.video_two_people_only` in `video_allowed`, `publish_refused` and a refused share; `max_people` 2 to 4 | CIRISServer | settled 2026-12-26; from 0.7.10 |
| why a member can't be reached directly | frames socket text events: `media_path_failed {member, person, cause, reason_id: call.media_path_failed.<cause>, retryable, retry_after_s, relay, relay_reason_id: call.relay_standing.<relay>, diag: {detail, tried: [{kind, outcome, attempts, elapsed_ms, knocks_sent, sockets}], local_nat: NatReport, peer_nat: {report: NatReport, source: self_reported} \| null}}` (45.1.11's top-level diagnostics are still read); `media_path_restored {member, person, via: <path_kind>, direct, through: <node key id> \| null, through_person}`. `cause` ∈ both_nats_random, punch_no_answer, punch_one_way, nat_undetermined, no_facilitator, refused_by_peer_policy, peer_unsupported, budget_refused, not_trusted, no_member_could_relay, anonymous_no_direct, other. `relay` ∈ none_available, refused_by_policy, peer_relay_in_use (reserved). NatReport: RFC 4787 axes plus `legacy_class` ∈ open, full_cone, restricted, port_restricted, symmetric, unknown | CIRISEdge 45.2.0 · CIRISServer 0.5.254 | **frozen for 45.x by edge** (`docs/calls_relay_tokens.md`, release/45.2.0 @60218cf), **not released**; the wire shapes are the server session's (2026-11-23), its vectors in `tests/vectors/call_frames_v1.json` not yet landed |
| relaying for others | `POST …/call {video?, relay?}` (omitted: the node decides) → the join answer's `relay {relaying, relaying_for, relaying_for_nodes, serve_seat}`; `POST /v1/chat/{room}/call/relay {relay}` → 200 `{room, relaying, relaying_for, relaying_for_nodes, serve_seat}`, 409 `call.not_joined`; event `relay_status {relaying, relaying_for, relaying_for_nodes}` on change, at most every ~250 ms | CIRISEdge 45.2.0 (`Call::set_relay`) · CIRISServer 0.5.254 | **not released**; built to the server's shapes (§2.1) |
| the link to each node in the call | frames socket text events `leg_up {member?, node, path: direct\|forwarded\|neighbour\|unknown, opened_ms}`, `leg_down {member?, node, cause: link_closed\|replaced\|roster_dropped\|call_ended, up_for_ms, member_linked?}`, `leg_path_changed {member?, node, from, to}`; the join answer's `legs` (the nodes already linked) | CIRISEdge 47.4 · CIRISServer 0.6.15, 0.7.0 (no `member`), 0.7.1 (`member`) | **live**, read from source at v0.7.1; `member_linked`: 0.7.1 pending (CIRISServer), sent by a node that lists the feature `chat:call:devices`. §2.4 |
| a call running in a room this device holds | `GET /v1/communities`: each entry's `call: null \| {live, video, opened_by, since_ms, people, joined_here}` and `my_key_id`; `GET /v1/calls/events`: `call_live {room, video, people}`, `call_over {room}` | CIRISServer 0.7.1 | **live**, read from source and observed (§2.3). Live for 60 s on a device not in the call, `people` null, this person on another device, a second device's join: pending (CIRISServer#1019) |
| why the call ended | event `call_ended {ended: hung_up \| revoked \| expired \| shaped_only_no_media \| onion_anonymous_no_media, reason_id: call.end.<token> \| call.shaped_only \| call.anonymous_mode}`, then the socket closes with the bare token; join refusal 403 `call.shaped_only` / `call.anonymous_mode` with edge's `token` | CIRISEdge 45.2.0 · CIRISServer 0.5.254 | **not released**; built to the server's shapes |

**Routes the embedded chat pane calls.** `card_call_chat` (§2.3) is the room's own chat
screen, `ChatScreen`, for the call's room. So `Screen.Call` reaches every route that
screen reaches. Each is one action with two doors: the same press, on the same screen,
reached from the room or from the call. The contract for each is the owning card's §3 and
is not repeated here. `packaging/csd_routes_baseline.json` records each mutating one as a
pair or a triple that includes `Call`.

| value | endpoint | owner | state |
|---|---|---|---|
| open the pair room | `POST /v1/chat` | CIRISServer; the card is CSD-091 | called by the embedded chat screen, as CSD-091 §3 states it |
| the request a node keeps, after its Try again or Cancel | `GET /v1/contacts/connect-requests` | CIRISServer; CSD-091 | called by the embedded chat screen, as CSD-091 §3 |
| the transcript, and a send | `GET /v1/chat/{room}/messages`, `POST /v1/chat/{room}/messages` | CIRISServer; CSD-091 | called by the embedded chat screen, as CSD-091 §3 |
| a message's history | `GET /v1/chat/{room}/messages/{attestation_id}/history` | CIRISServer; CSD-091 | called by the embedded chat screen, as CSD-091 §3 |
| replace, withdraw, recant one's own message | `POST /v1/chat/{room}/messages/{attestation_id}/{op}` | CIRISServer; CSD-091 | called by the embedded chat screen, as CSD-091 §3 |
| flag, clear, appeal, rule on, and reveal a message or a file | `POST /v1/chat/{room}/items/{attestation_id}/flag`, `POST /v1/chat/{room}/items/{attestation_id}/clear`, `POST /v1/chat/{room}/items/{attestation_id}/reconsider`, `POST /v1/chat/{room}/items/{attestation_id}/rule`, `POST /v1/chat/{room}/items/{attestation_id}/reveal` | CIRISServer; CSD-091 (the rules are CSD-065's) | called by the embedded chat screen, as CSD-091 §3. The pane has no jump to the Moderation screen (§2.3); the presses on a message stay |
| the room's files panel: list, add, open, render policy | `GET /v1/drive`, `POST /v1/files`, `GET /v1/files/{id}`, `GET /v1/media/policy`; on 0.6 the room's own routes `GET /v1/chat/{room}/files`, `POST /v1/chat/{room}/files` | CIRISServer; the card is CSD-007, reached through CSD-091's panel | called by the embedded chat screen, as CSD-007 §3. On edition 2 the list and the add go to the room's own routes (CSD-007 §3.1) |
| withdraw a file one sent | `DELETE /v1/files/{id}` | CIRISServer; CSD-007 | called by the embedded chat screen, as CSD-007 §3.2. Rename and move are not called: every node answers 501 `files.revision_awaits_persist` |
| a file's details, when its receipt opens | `GET /v1/files/{id}/meta` | CIRISServer: ciris-server 0.6.0 wheel (server commit ebed33ab), `routes.tsv` line 119; CSD-007 | called by the embedded chat screen, as CSD-007 §3.2 |
| the room's row, for who is in it | `GET /v1/communities/{id}` | CIRISServer; CSD-091 | called by the embedded chat screen (`UserChatViewModel.loadRoster`), as CSD-091 §3.1 states it; the call screen reads no roster of its own |
| where a file is | `GET /v1/files/{id}/custody` | CIRISServer; CSD-007 (the sheet is CSD-107's) | called by the embedded chat screen, as CSD-091 §3 |
| contacts, for names | `GET /v1/contacts`, and with it `GET /v1/self/invites` | CIRISServer; the card is CSD-005 | called by the embedded chat screen, as CSD-005 §3, and by the call itself once for each person it has no name for (§2.8). It is the app's one read of the contacts, which asks for the invitations to talk with them; the call shows none |
| (closure only) households and owned nodes | `GET /v1/families`, `GET /v1/setup/owned-nodes` | CIRISServer | **not called in a room**: the Files card reads them only for a family tab; the route checker's closure follows the shared composable (CSD-091 §3 says the same) |

**0.6 (CIRISServer 0.6, edition 2; read from source, CIRISServer-06 `feat/0.6-calls` @
`070ac99e`, `FSD/SERVER_0_6_REV7_CALLS.md`; not observed on a node).**

* **Routes are 0.5.255's** (`src/call_routes.rs:1978-1986`): `POST`/`GET`/`DELETE
  /v1/chat/{room}/call`, `WS …/call/frames`, `POST …/call/decline {reason: declined|busy}`
  answering `{room, declined: true, call_id, reason, caller_told}`, or `{room, declined:
  "not_ringing"}` when nothing rings (`src/call_ring.rs:803`, `src/call_routes.rs:1910-1933`),
  `GET /v1/calls/ringing`, and the SSE `GET /v1/calls/events` (`src/call_routes.rs:1946-1975`).
* **The ring stream** carries `ringing_now`, `call_ringing`, `call_notice`,
  `call_ring_ended {why: answered|answered_elsewhere|declined|cancelled|timeout}` and
  `resync`. A ring times out at 45 s (`src/call_ring.rs:62-85`).
* **On the caller's socket**, `ringing` and `notified` list members as `ringing` or
  `unreachable`, and a decline turns one `declined` or `busy` (`src/call_ring.rs:576-597,
  640-712`); `declined {member, node, person, reason}`, `no_answer {why}` and `call_ended`
  follow. `in_call` is its own event (`src/call_routes.rs:1657-1666`), not a member state,
  and `refused` is not sent.
* **Not sent on 0.6**: `media_path_failed`, `media_path_restored`, `relay_status`,
  `tier_changed`, `keep_refused`, `video_unavailable`, `stream_replaced`. The join answer's
  `epoch` and `service_tier` are null and its `relay` is `{relaying: null, relaying_for: 0,
  relaying_for_nodes: 0, serve_seat: false}` (`src/call_routes.rs:916-940`). So the
  "can't connect" panel (§2.1) and the relay count never show on a 0.6 node; the switch
  does. New events the client skips as unknown: `call_waiting`, `call_started`,
  `target_bitrate`, `not_alerted`.
* **A public room has no call**: the join is refused 409 `call_room_has_no_key`, pending
  moderation (CIRISConstitution#245; `src/call_routes.rs:507-514`). So a public room's header
  has no Call action: the room's own row says `private: false` (`GET /v1/communities/{id}`),
  and until it has been read a room of more than two offers none (`chatCallOffered`,
  `ChatScreen.kt`). A pair, and a room whose row could not be read, keep it, and the refusal
  has its sentence: `en.json` has `call_room_has_no_key`, "Calls in public rooms wait on
  moderation.", which `state_call_refused` draws for that id.
* **Every join that does not answer a ring opens a new call** and writes the opener's
  `chat:call:v1` row with the opener's `alert`, `ring`, `notify` or `open`; with none
  given, a room of at most four rings and a bigger one is told (`src/call_routes.rs:578-680`,
  `src/call_ring.rs:100-131`). Answering a ring joins the caller's call and writes no row.
  This is why opening is confirmed (§2.2).
* **An audio-only join's `ready` has `frame_budget_bytes: null`** (`src/call_routes.rs:1253-1259,
  1693-1700`). The client reads it as ready with no cap on a frame: `CallEvent.parse`
  takes any `ready` that has a `frame_budget_bytes` member, and `frameBudget` reads a JSON null as
  `NO_FRAME_BUDGET` (`calls/CallSession.kt`). A `ready` with no `frame_budget_bytes`
  member at all is still dropped. Read from source; not run on a 0.6 node.

**Where frames run (recommended).** Capture and encode in the client, then encoded frames
over a local server socket to the node, which hands them to Edge.

* Edge's `Frame` is already encoded bytes with a `codec_id`, so Edge never sees a camera.
* It is one path for every platform and for a remote client. A native surface would be
  UniFFI for Swift and Kotlin plus JNI for desktop, and would not serve a remote node.
* Phones already run a node on loopback, so the phone case is a local socket.
* Keys stay at the node, as for chat. Its cost: frames cross one more boundary, and a remote
  client sends them to its node over that link. **Loopback latency is unmeasured; measure it
  before committing, with audio as the test.** If it fails, native surfaces are the fallback.

**Client work.** Built; see §2. Desktop capture and AV1 come from the FFmpeg the wheel
already carries. Desktop H.264 is not in the wheel: it is Cisco's library, downloaded by
the person's choice (§2). JNA, which loads it, adds about 2 MiB to a wheel with a 100 MiB limit.

## 4. Flow (how)

Three members of a room, all online, each with a test source in place of a camera:

```yaml
expect:
  state: populated
  visible: ["proposed:call_screen", "proposed:call_participants", "proposed:txt_call_save_state"]
```

The first two start; the third joins late and sees both tiles; a fourth is seated mid-call and
the others see no gap; the first leaves and the call goes on; the first rejoins as a new tile. A
receiver lowers one member's quality and the others' tiles are unchanged. A person who tries to
save while it is unavailable sees why, and the state stays `Not saved`.

## 5. QA plan

**The call check** (`testing/gate/call_video.py`, `run_platform --call-video`, on every five-platform leg): a call needs two people and a flow drives one client, so it is its own step after the flows. On a node leg, a second node beside the leg's (the two-node fixture's peer) is claimed by a SECOND desktop client in test mode, the two nodes are seeded as `fixture: two_node` seeds them, and both clients join the pair room's call with video. Test mode sends a moving test pattern and a 440 Hz tone, so each side's verdict is a measurement: the other's tile counts frames at about 440 Hz, and a decoded picture of the other (`media_call_video_<stream>`, value = their node key) is on screen. The waits are CIRISServer's av_member harness's (both joined, `ready`, then `joined.legs` on both nodes). **Video is refused below ciris-server 0.5.254**: before it a member join binds no codec map, so edge frames nothing and a video frame cannot fit one chunk (CIRISServer, 2026-11-23); the audio half is still gated. On the with-AI legs the check opens the call-frames WebSocket upgrade through the agent: a 403 from a ciris-agent below 2.23.2 (no WebSocket route; CIRISAgent#1373 adds the forwarding) is an expected failure, shown green as XFAIL; any other failure there, or a 403 from 2.23.2 on, is red. A two-client call through an agent is not run yet. The unit tests cover the session, the codecs, the playout buffer, the camera's holding rule and the frames vectors. For those: three real nodes, mirroring CIRISServer's `av_room` harness
scenario (late join, add mid-call, leave and rejoin), with a test source in place of a camera,
since a CI runner has none. Assert frames arrive decoded, not just connected, and that each tile
is the publisher it claims. Assert video drops before audio when the tier sheds. Assert the save state is
in the tree on every call, and that a refused keep leaves `Not saved` with the words on screen.

**The call check does not run today.** `testing/gate/call_video.py` was retired when the
runner's engine was extracted (`testing/gate/EXTRACTION.md`), so the paragraph above is
what the check did, not what a build runs: no CI job drives a call.

**Call scenarios on two real nodes, no app** (`testing/gate/call_scenarios.py`, with the
socket and stream readers in `testing/gate/call_wire.py`). Two nodes of the run's server on
one machine, each claimed from its console, a keyed room between their owners, and a
scripted owner on each who joins, declines and leaves over the app's routes. It checks
that the node says what this card's client is written against, and it runs from a
keyboard (`python3 -m testing.gate.call_scenarios --node-binary <ciris-server> --work
<dir>`), not in CI:

| Scenario | What it waits for |
|---|---|
| `ring_answered` | `call_ringing` on the callee's stream with the caller's call id; the answer joins that id; `call_ring_ended {why: answered}`; `leg_up` on both sockets |
| `ring_declined` | the decline answers 200; `call_ring_ended {why: declined}`; the caller's socket hears it |
| `ring_caller_gives_up` | the caller leaves first; `call_ring_ended {why: cancelled}` |
| `ring_timed_out` | nobody answers; `call_ring_ended {why: timeout}`; the caller's `call_ended {ended: no_answer}` |
| `join_in_progress` | a call opened with `alert: open`: the other node's `GET /v1/communities` lists `call.live`, its stream says `call_live`, pressing call joins the SAME call id, `joined_here` turns true, and `call_over` follows both leaving (§2.3) |
| `live_only_a_minute` | **0.7.1's limit, held so it is noticed when it goes**: 70 s into a call, the other node's list says `call: null` while the call goes on, and pressing call still joins the same call id. Not run on a node that lists `chat:call:devices` |
| `link_drops` | the second node's process is stopped and continued: `leg_down {cause: link_closed}` then `leg_up` for the same node (§2.4). Whether `attendee_left {left: lost}` came in between is printed, not required, with which node was stopped, when, for how long and in which call of the room |
| `both_press_call` | both press call at once: two call ids; ONE socket says `call_replaced {call_id: the other's}`, then `call_ended {ended: hung_up or replaced}`, then closes; that node's `GET …/call` names the other call within the client's 10 s; the join again answers `already_joined` with it and a ticket; the socket opened again says `ready`; the side that stayed gets `leg_up` and no end; a share started again is heard there (§2.5). Not run when both presses land in one call. FAILED, saying where the two nodes are 12 s later, when BOTH calls are told to give way (§2.5, open) |
| `let_in` | on a node that lists `chat:call:devices`: the opener's socket says `call_waiting` then `call_started`; the one who joins says `call_waiting {cause: call_waiting_to_be_let_in}`, then `call_started` and a `leg_up` follows. FAILED, with what both sockets said, when it ends `call_ended {ended: not_let_in}` instead (§2.7). Not run on 0.7.1 |
| `person_in_other_call` | both press call at once on such a node: a socket says `member_in_other_call` naming the other person's node (§2.7). Not run on 0.7.1, nor when both presses land in one call |
| `stale_build` | with `--peer-binary <an older ciris-server>`: the older node joins the newer node's call, and the newer node's socket says `member_must_update` for it (§2.7). Not run when both nodes are one build |
| `link_replaced`, `second_call`, `second_device` | **not run**, each with its reason printed: nothing makes a real node replace a link on demand; the fixture seeds one room; the fixture has no step that gives one person a second node (CSD-147's ceremony) |

`FrameTap` (`call_wire.py`) is for the frames a real node will not send on demand: it sits
between an app and its node, passes everything, and writes a frame a scenario arms onto
the app's call socket between the node's own messages: never inside a frame, never
between the fragments of one message, never after the node's Close. It reads the whole
request before it decides a connection is the call socket, puts a frame on its record
before the frame is on the wire, and sets no timeout on either socket (CIRISHarness#67
lists what review found in its copy; all four are held here by tests). TLS is not
handled. The engine's case proxy tunnels a WebSocket
and cannot arm one. `testing/test_call_wire.py` holds the tap against a fake node. **No
scenario has driven an app through the tap yet, and it has never run against a real
node**: the app's side of each scenario is held
by unit tests with a scripted socket (`CallReconnectingTest`, `CallReplacedTest`).

**Not tested here.** Call quality on a real network, and battery. Hiding is Edge's to prove.

## 6. Delta — card vs API vs CC

**Audio, agreed with CIRISEdge 2026-11-10.** `0xFF` (Edge's `CODEC_OPAQUE`, `src/transport/realtime_av.rs:181-198` at v44.1.1) carries **Opus, 20 ms frames, 48 kHz mono, VOIP application, VBR, about 24–32 kbit/s**: exactly one Opus packet (RFC 6716) per frame at layer `{0,0,0}`, with no inner header and, in v1, no DTX and no FEC (late frames are dropped by Edge and the app conceals the loss), about 60–80 B, inside the 244 B budget at 50 frames a second. Edge treats `0xFF` as audio (base layer only, audio TTL, kept under shedding) and drops audio older than 300 ms, so packets stay short. The server's frames-v1 vectors pin it in their header as `audio_payload: opus/48000/1/20ms`. Phones encode and decode it with the platform (Android MediaCodec, API 29+; iOS AudioToolbox).

**What a receiver gets (CIRISEdge, `av_call.rs:69-151` at v44.1.1).** Frames come out in `chunk_seq` order: Edge holds a per-stream reorder window that adapts between 40 ms and 400 ms to the measured path skew. A chunk still missing at its deadline is skipped and counted (`frames_skipped`), and nothing re-fills it: live media is never retransmitted (leviculum#94). So the client sees in-order frames with holes. Its jitter buffer stays light, and every gap is concealed locally (Opus PLC). Opus FEC and DTX would soften gaps but stay off in frames v1, as agreed; turning them on is a v2 change both ends make together.

**AV1 SVC layers (`0x01`, CC 5.3.3.2.4).** `ChunkLayer {spatial, temporal, quality}` is a monotonic prefix on each axis: the AV1 operating point's `spatial_id` is `spatial`, its `temporal_id` is `temporal`, and `quality` is 0 unless the encoder makes SNR layers. `{0,0,0}` is the base. One chunk carries one layer's OBUs for one frame, and a receiver rebuilds from every chunk in `0..=s × 0..=t × 0..=q`.

**Video, by device (Eric, with CC, 2026-11-10).** A device that can encode AV1 in real time publishes `0x01`; one that cannot publishes `0x04` (H.264 or kin, temporal layers at spatial 0, the stream's binding naming the codec). Every client MUST decode `0xFF` and `0x01` and SHOULD decode `0x04`. Two resolutions are two streams. Open with CC: whether MUST-decode `0x01` stands, since most phones have no AV1 hardware decoder; and the presence floor, proposed as a separate ~96×96, 1 fps `0x04` stream at about 0.5 kB/s.

**What a video payload is (client, 2026-11-10).** `0x04` H.264: one access unit in Annex B form, SPS and PPS before every keyframe. `0x01` AV1: one temporal unit's low-overhead OBUs for that layer (`obu_has_size_field = 1`), the sequence header OBU before every keyframe. So a late joiner starts at any keyframe. From Edge 45.0.0 a whole frame goes to the node and Edge fragments it (`ready.fragmenting`): at most 4,096 fragments and 1 MiB a frame.

**Sharing (agreed, Edge 45.1).** A share is a second own stream with no `replaces` (`Call::add_stream`, signed `StreamAdded {kind: share}`): `POST /v1/chat/{room}/call/share` → `{stream_id, frames_ticket, frame_budget_bytes}`, `DELETE` to stop, the sharer's frames on `WS …/call/share/frames`. Receivers keep one socket, see `share_started` / `share_stopped` and the share's frames told apart by `stream_id`: a tile for "Ada's screen" beside Ada's camera. Desktop shares a screen or one window; phones share their screen.

**Who a tile is.** A frame's `publisher` and an event's `member` are the sender's NODE key; every event also carries `person`, the node's owner, or null until bound (then "someone in this room"). Tiles are keyed by stream, grouped and named by person from contacts.

**Testing without cameras (five-platform runner).** CI runners have no camera and mostly no microphone, so every platform can take a test source in test mode: a 440 Hz tone and a moving test pattern, pure Kotlin and identical everywhere. On a phone a person's call never gets them: an Android or iOS build that is not debuggable does not enter test mode, whatever is on the device (a file, a property, an environment variable) and whatever the host's own code asks, so a release app sends the camera and the microphone whatever a test run left behind (CIRISClient#473, `TestModeGate`). On desktop the environment variable is the local user's own decision. OS virtual devices are used where a runner has them (PulseAudio virtual sources on Linux, the Android emulator's camera). One leg calls the server's echo node (`POST /v1/qa/call/echo`, frames returned byte-identical); two legs in one room call each other across platforms. **So a run in test mode says nothing about the microphone or the camera of the device, and a report of one has to say that**: an iPhone with no sound either way passed every such run until 2026-12-26. A run on a real device asks for the real ones with `CIRIS_TEST_REAL_MEDIA=1` (read on iOS today, and in test mode only; the ring is then heard too; `plain` also leaves out the measure of the mix, so the sound is put together exactly as in the released app), and judges the loudspeaker by what was played (`SoundFacts`), never by what arrived.

**A computer's real camera in test mode.** `CIRIS_TEST_REAL_CAMERA=1` beside `CIRIS_TEST_MODE` gives the call this computer's
camera and speaker, and what was supplied for the microphone, or the tone. The microphone itself is never opened: a computer and a
phone in one room would hear each other (`RealCameraOnly`). The computer doesn't ring aloud either.

**Supplied media (test mode only, harness H22).** A runner can put its own clip in place of the test pattern for the camera, its own recording in place of the tone for the microphone, and a second clip as a screen to share. The formats are uncompressed so no platform decodes anything: Y4M 4:2:0 for video, looped at the file's own frame rate and scaled down to the size the call sends any picture at: the one rule, `VideoSizing.sentSize` in `calls/media/VideoSize.kt`, with the camera's box (`VideoBox.CAMERA`) or a share's (`VideoBox.SHARE`), exactly as for a real camera or screen, so a portrait clip goes out portrait and the sizes are that file's, not this card's; s16le mono 48 kHz PCM, raw or WAV, looped, for sound. The files are found by name (`camera.y4m`, `microphone.wav` or `microphone.pcm`, `screen.y4m`) in the test-media directory, which is `CIRIS_TEST_MEDIA_DIR` on desktop, `<files dir>/test-media` on Android and `Documents/test-media` on iOS. The automation route `POST /inject-media` (`{kind, path | bytes | clear}`) can also name or write them. The route reads and checks the file before it answers. Only the source changes: frames go through the same encoder, node and decoder as a camera's, and nothing draws into the screen. A supplied file that cannot be read is refused with a named reason, and the call then has no camera or no microphone and says so (`txt_call_video_unavailable` / `txt_call_audio_unavailable`, value = the reason). It never falls back to the pattern or the tone. With a screen clip supplied, the share picker offers it as one more choice (`btn_call_share_pick_supplied_screen`, titled with the file's name), so a runner can share without the OS picker, which no runner can drive. If that clip is refused, `txt_call_share_unavailable_here` carries the reason. None of this is reachable outside test mode: `SuppliedMediaTestModeTest`. No media is committed; the tests make their own.

**Video, the earlier reading.** Edge registers `0x01` AV1 SVC, `0x02` JPEG XS and `0x03` MDC (both reserved) and `0xFF`; it has **no `0x04` and no H.264 or VP8 id**, while the paragraph below, from CC 5.3.3.2.1, names `0x04`. AV1 hardware encode is on few phones. An H.264 or VP8 id with its layer rule is Eric's and CC's to decide; CIRISEdge is raising it. Until then video is not buildable to a wire both ends agree on.

**Codec (CC 5.3.3.2.1, as the card read it).** Audio is `0xFF`, so a call never falls silent. Video is `0x01` where
the device can encode it in real time, otherwise `0x04`, the temporal-layered class
(`ChunkLayer {0, t, 0}`) for H.264, VP8, VP9 and their kind; the stream's binding names the
codec. Every client decodes `0xFF` and `0x01` and SHOULD decode `0x04`. A receiver that can't
decode a stream's video keeps its audio and says so. Shedding reads the layer, never the id,
so Edge's `is_base_or_audio` must agree. Device coverage is unmeasured.

| # | Open question | Whose |
|---|---|---|
| 1 | **When is a call over?** Proposed: `live` = a `chat:call:v1` row seen within 60 s, re-issued while attending | CIRISServer proposed 2026-11-10; adopted |
| 6 | **The frames socket's byte layout.** Agreed 2026-11-10 (§3), with a leading version byte and golden vectors at CIRISServer `tests/vectors/call_frames_v1.json` | Closed; pin the vectors when they ship |
| 7 | **The two facts before publishing.** Agreed 2026-11-10: on the GET, each as a flag and words | Closed |
| 8 | **Frame budget per call.** 244 B on Edge v44.1.1; about 1,140 B on a punched direct link at v45, only if every member runs v45. Read `frame_budget_bytes` per call, never assume | CIRISEdge |
| 11 | **A codec change mid-call.** CC is writing "one codec per stream" (Edge 45.1's v2 binding names a codec per class: `opus` under `0xFF`; `av1`; `h264`, `vp8`, `vp9`). One stream per publisher carries audio and video. Agreed by CC 2026-11-10: a codec change is an in-call stream replacement, the publisher signing which stream it replaces; a second stream that replaces nothing (screen share) stays separate. A codec change is an in-call stream replacement (make-before-break, `Call::replace_stream`), with `stream_replaced {member, old_stream_id, new_stream_id}` on the frames socket, so the tile swaps in place and nobody sees "left" | CC, CIRISEdge 45.1, CIRISServer |
| 10 | **The video codec.** Edge has no `0x04`, H.264 or VP8 id; the CC names `0x04`. Which ids, and their layer rule | Eric, CC, CIRISEdge |
| 9 | **Capture on desktop.** Closed: Java Sound for audio, the bundled FFmpeg for the camera and the screen. Echo cancellation: built in the client (above). Open: screen share on Wayland (needs the PipeWire portal), which waits with share for 45.1 | CIRISClient |
| 2 | Does a saved call count against the room's files and quota, and where does it show? | CIRISServer |
| 3 | Screen sharing is the same wire (CC 5.3.3.2) | Built in the client; refused by CIRISServer 0.5.246 until Edge 45.1 |
| 4 | No ad-hoc call outside a room: `Edge::ring` is documented but not in the code. Ringing inside a room is built (§2, CIRISServer 0.5.255) | Later |
| 5 | Measured on CIRISServer's native harness with a warm link: ring 0.1 s, a busy decline 0.16 s, an answer clears the ring in 0.13 s. A cold first ring adds a path seek, not yet measured | Measure cold |

**Code gaps.** Where the card (§2.2 and the 0.6 note in §3) says one thing and the
Kotlin does another.

```yaml csd:code_gaps
- id: call-rooms-not-listed
  card: '2.3: while in a call the room list is reachable, with the call''s room first and each live call''s count and Join'
  code: 'no room list knows about calls; a live call shows as a ring banner, and as a bar with Join in that room''s chat (CallLiveBar.kt)'
  issue: 'CIRISClient#509'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/CallScreen.kt
  open_until: 'call_rooms'
  owner: 'Eric: the open questions in 2.3'
- id: ring-notice-stays-macos
  card: 'Ringing: the system notice given for a ring while the app is not in front is taken back when that ring ends'
  code: 'on macOS the notice is posted through AWT from the app''s standing menu-bar icon (MacStandingNotifier) and its clear does nothing: Notification Centre keeps the entry after the ring ended, and AWT has no call to withdraw it. Windows and Linux take it back by removing the ring''s own tray icon (TrayRingNotifier)'
  issue: 'CIRISClient#531'
  where: client/shared/src/desktopMain/kotlin/ai/ciris/mobile/shared/calls/RingAlerts.desktop.kt
  open_while: 'class MacStandingNotifier'
- id: media-no-disclosure
  card: 'L10: each picture (media_call_self, media_call_video_<stream>) is drawn with alt text and an AI-generation disclosure (CC 3.4.14): a camera or a screen, never generated'
  code: 'the pictures carry a contentDescription and no disclosure'
  issue: 'CIRISClient#720'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/CallStage.kt
  open_until: 'ai_?[dD]isclosure'
```

**Measured (CIRISServer native harness, 2026-11-10, edge v44.1.1, three standalone nodes, no retries).** Per publisher, delay p50 7–14 ms, p95 18–24 ms; every phase-2 frame received bar about three, 0 forged, 0 unbound; a late joiner's first frame in 2.1 s. The frames socket adds a loopback hop, which the route's own test measures with audio.

**Proposed order.** (1) Measure the frames route with audio. (2) Audio calls on desktop and
phones, unsaved, with the state shown; these can ship even if video lags. (3) Video. (4) Saving, after CIRISPersist#1067.
