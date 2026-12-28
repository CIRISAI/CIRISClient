# Filming the main paths

Clips of the app for people who have not seen it: the first run, a chat, a group. What to film, with which people and
photographs, and what is usable is `docs/marketing-clips.md`; this page is how. They are harness runs with
`capture: clips`, so the footage is the app the gate drives, on a real node, and a clip whose run failed is not
used. The harness films and cuts nothing: it leaves the clip, a cut list and a contact sheet, and editing is
someone else's job (ciris-harness `capture.py`).

## The specs

| spec | what it films | the app's first run |
|---|---|---|
| `marketing_first_run` | setup from its first screen to Chats, with the AI assistant's item on the left once it answers (CSD-149 §2.2) | the clip itself |
| `marketing_chat` | Chats as the app opens, the chat with the seeded person, a reply sent | unfilmed, before the clip |
| `marketing_photos_chat` | four photographs sent in a chat, looked through one by one, and a reply | unfilmed, before the clip |
| `marketing_group` | People, a group, a member invited | unfilmed, before the clip |
| `marketing_call` | a video call between two people: the chat, the call, both pictures, the hang-up; from both sides | unfilmed, before the clip |
| `marketing_photos` | cat photographs shown from one person's screen in a call, and a line about them in the chat after it | unfilmed, before the clip |

The chat and the group are journeys (`testing/gate/case_overlays/destinations/`): the leg takes the app through a
first run to an owned app, unfilmed, then films the journey. The seeded person, the message they sent and the reply
typed are the journeys' own (`chat_with_person.yaml`, `group_member_invited.yaml`). The call and the photographs are journeys too, in `video_call.yaml`, and need a second
app: see "A call, with two people" below.

`testing/gate/film_group.py` films four people in one group, which no spec can: their chat (`--scene chat`), and a video
call with a shared screen (`--scene call`).

## Filming on a runner

**The released app, on Linux and Windows:** `.github/workflows/film.yml` (`gh workflow run film.yml`, or a push to a
`film/` branch). It installs the app and the node from PyPI, films each scene in a job of its own and keeps the clips as
artifacts. A call of four is too much for a runner's four processors, so that scene is filmed at a desk.

**Android, and a first run with the AI assistant:** the harness.

```sh
gh workflow run harness-five-platform.yml -f spec=marketing_first_run -f model=mock:llm -f platforms=linux \
   -f capture=clips -f duration_minutes=30
```

- `model=mock:llm` makes it a with-AI leg on the agent's mock model, with no key. It is also what makes a first run
  `new_id_with_agent` (the caller's `target`); with `mock` the first run is `new_id`, where the person answers No
  to the assistant, and no assistant item is drawn.
- `platforms` takes one platform or several. A phone films with its own recorder: Android `screenrecord`, in 180 s
  segments; iOS `simctl io recordVideo`, on a local simulator (`docs/local-ios.md`), not on the CI leg.
- The clip is in the run's artifacts, under the leg's `capture/clips/`, beside `cuts.json`, `cuts.csv` and
  `contact.html`.

## The knobs

| where | knob | what it does |
|---|---|---|
| spec | `pace: {step_s, end_s}` | seconds held after each step the person takes, and on the screen the run ends on, so a viewer can follow and the end is not a cut. Held only when the run films |
| spec, device | `display_name` | the name the app shows for its owner, in test mode only (Me, the owner's own messages): `TestDisplayName`. Never sent to the node |
| desk, `film.yml` | `CIRIS_CLIP_FPS` | the desktop recorder's rate, 1 to 30. The harness's dispatch does not carry it |
| desk, `film.yml` | `CIRIS_FILM_SCALE` | how many pixels a point is: `2` films the window at 2400 × 1600 |
| desk, `film.yml` | `CIRIS_FILM_ONE_SIDE` | films the caller only, on a machine too small to film two windows of a call |

The school of fish in the first run's band is held still in test mode, so two runs of one build take the same
stills (`UxVariants.holdsStill`). A clip is better with it swimming, and `CIRIS_VARIANT_MOTION=on` lets it swim:

- at a desk, put it in the environment of the run; the desktop app inherits it;
- on a runner, the caller passes a variant only to an A/B run's arm B: add `-f ab_variant=CIRIS_VARIANT_MOTION=on`
  to the dispatch, and use arm B's clip. Arm A is the same run held still.

One school swims through the whole first run (`FirstRunBand`): from the review to the apply step and into "You're
all set" the band stays where it is and the fish swim on, and a step's words fade in under it.

The desktop recorder reads the window's own pixels (`GET /screenshot?format=raw`, BGRA, piped to ffmpeg as raw
video) at 10 frames a second, and falls back to PNG frames at 5 when the app serves no raw frame
(`testing/gate/capture_parts.py`). The window is the app's own size, 1200 × 800, at 1x.

## Before a clip is used

1. The run passed, its `clips` row passed, and the clip's `manifest.json` says `verified: true` with no `notes`. A
   note says the recorder fell back to PNG frames, or that the window changed size and the frames of the other
   size were left out.
2. The You step types the run's test name, and the review step reads it back. That is the harness's rule on every
   run (ciris-harness `card_dial`: a test device is named as one wherever it is named), so the first-run clip
   shows it. Cut those two steps, or blur the name.
3. A field is typed where the viewer can see it: in test mode a control the harness types into or presses is
   scrolled into view first (`TestAutomationState.requestReveal`), with room for its label.
4. The AI assistant's item is drawn only where an assistant is attached and has answered; a node-only leg has none.
5. "Stop everything" is at the end of the top bar in every destination. That is the design (CSD-149 §2.1: the
   stop is CSD-145's, in the same place everywhere), not a stray control.
6. In a call: both pictures are there, each has the right name under it, and nobody is cut off by the window's edge.

## The media

A call needs faces, and a photograph needs a photograph. `testing/gate/marketing_media.json` names each one: its page,
its file, the file's sha256, its licence and where that is written, when it was checked, who made it, what it is for and
how it is converted. The files themselves are never committed, because this repository is public.

```sh
python3 -m testing.gate.marketing_media check      # the manifest alone, no network
python3 -m testing.gate.marketing_media fetch      # download, check, convert; a filmed run does this by itself
```

They go into `$CIRIS_MARKETING_MEDIA`, or a directory under the system's temporary one. The script refuses a clip whose
page no longer says it is free (Mixkit has a Restricted licence, which marketing may not use), a file that is not the one
in the manifest, a cache inside this repository, and a photograph that still says where it was taken.

The people in the clips are real, so four rules hold:

- Their footage is cut, scaled and looped, and nothing else. No change to a face, a voice, clothes or a background.
- The microphones are silent. Nobody is given words they did not say.
- Nothing in a scene may read as them recommending the app. Everyday small talk only.
- Adults only, under the scene's invented names (Maya Chen, Sam Rivera).

Mixkit's terms also forbid offering a clip by itself, as stock. Use it inside a scene, and credit Mixkit where there is
room for it.

A photograph's `url` is Commons' own 1920 px rendering (`/thumb/.../1920px-…`): Wikimedia refuses a runner that asks for
the originals.

To add an item: read its licence, write it down in the manifest with the date, and run `fetch`. A licence that is not
one of the two there needs a rule in `marketing_media.py` first.

## A call, with two people

A journey drives one app, and a call needs somebody to answer. So the seed of these two scenes starts the other person's
app as well: a second desktop app, on that person's own node, which answers the ring and shows a screen by pressing the
same buttons a person would (`testing/gate/two_apps.py`). In test mode an app plays a supplied file where its camera,
microphone or screen would be, so no device of the machine is opened. The caller does not hang up until the other person
is done (`hold` in `video_call.yaml`).

```sh
python3 -m pip install -r testing/requirements.txt ciris-client==<version>     # the desktop jar is in the wheel
python3 -m pip install --require-hashes --only-binary :all: -r testing/gate/ffmpeg-requirements.txt
CIRIS_CLIP_FPS=15 python3 -m testing.gate.film_local marketing_call --node-binary <ciris-server> --jar <the jar> --out <dir>
```

`film_local` films any of the journey specs on this machine's desktop, on nodes it makes, which dial nobody, and deletes
afterwards. It leaves the caller's clip at `capture/clips/app.mp4`, the other person's at `capture/other_side/sam.mp4`,
and a contact sheet beside each. A run takes about two minutes. The other person's clip starts before the caller's and
runs on after the hang-up, so cut both ends: after it, their app says "Someone left the call." with no name.

What does not film yet:

- **A call on a phone.** The second app is a desktop app, and only a desktop leg has one to start.
