# Filming the main paths

Clips of the app for people who have not seen it: the first run, a chat, a group. They are harness runs with
`capture: clips`, so the footage is the app the gate drives, on a real node, and a clip whose run failed is not
used. The harness films and cuts nothing: it leaves the clip, a cut list and a contact sheet, and editing is
someone else's job (ciris-harness `capture.py`).

## The three specs

| spec | what it films | the app's first run |
|---|---|---|
| `marketing_first_run` | setup from its first screen to Chats, with the AI assistant's item on the left once it answers (CSD-149 §2.2) | the clip itself |
| `marketing_chat` | Chats as the app opens, the chat with the seeded person, a reply sent | unfilmed, before the clip |
| `marketing_group` | People, a group, a member invited | unfilmed, before the clip |

The chat and the group are journeys (`testing/gate/case_overlays/destinations/`): the leg takes the app through a
first run to an owned app, unfilmed, then films the journey. The seeded person, the message they sent and the reply
typed are the journeys' own (`chat_with_person.yaml`, `group_member_invited.yaml`).

## Filming on a runner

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
| desk | `CIRIS_CLIP_FPS` | the desktop recorder's rate, 1 to 30. A runner's dispatch does not carry it |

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
6. A journey's leg names the owner by the run's test label, not by `display_name`: ciris-harness 0.14.0 applies the
   name in `first_run run` and not in `journey run`, so a group's founder and moderator rows read `gate-<hex>`
   (CIRISHarness#95, `evidence/blocked_upstream.tsv`). Until it ships, at a desk, post the name to the app's test
   server while the journey runs (`POST /display-name` on `127.0.0.1:9091`, `{"name": "..."}`, again after each
   restart of the app), or cut the rows that name the owner.
