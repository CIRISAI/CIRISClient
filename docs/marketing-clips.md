# The marketing clips: what to film, with whom, and where

The plan for the clips of client 0.8.2. How a clip is made is `docs/filming.md`; the people and photographs are named,
with their licences, in `testing/gate/marketing_media.json`. The cut clips are
on the site, https://cirisai.github.io/CIRISClient/clips.html (`docs/clips.html`, `docs/clips/`, at most 1280 wide); the
stock footage they are made from is never committed.

## The story

Four friends plan a weekend hike. **Maya Chen** is the one whose screen we see, **Sam Rivera** is her friend with the cat,
**Ben Carter** picks the route and **Ana Torres** drives. The names are invented. One story runs through every clip, so
they can be cut together or used alone.

## The scenes

| # | scene | what a viewer sees | the point | length to use | filmed on |
|---|---|---|---|---|---|
| 1 | `film_group --scene call` | four faces, then Ben's hiking photographs on a shared screen, then the faces | video calls with friends | 15 to 25 s | desk (Mac) |
| 2 | `film_group --scene chat` | the group plans the hike: a photograph arrives, Maya answers | a group of friends | 15 to 20 s | desk, Linux, Windows |
| 3 | `marketing_photos_chat` | Sam's cat in four photographs; Maya looks through them and replies | photographs in a chat | 15 to 20 s | desk, Linux, Windows, Android |
| 4 | `marketing_call` | Maya calls Sam from their chat | calling one person | 10 to 15 s | Linux, Windows |
| 5 | `marketing_first_run` | the app is set up, and opens on Chats with the AI assistant | starting is easy | 15 to 20 s | Linux, Windows, Android |
| 6 | `marketing_chat` | one message answered | the shortest look at the app | 8 s | Linux, Windows, Android |
| 7 | the assistant is connected to Home Assistant | the app finds the home by itself, Maya signs in on Home Assistant's own page | it is a few presses | 25 to 30 s | Linux |
| 8 | the assistant and the lamp | Maya asks how warm it is, and has the lamp turned on, dimmed and turned off; the room beside the app changes | an AI assistant that does something | 20 to 40 s | Linux |

`marketing_group` films inviting somebody to a group. That page still shows long keys and technical sentences, so its
clip is for tests and not for viewers. `marketing_photos` (cats on a shared screen) is replaced by scene 3.

Scenes 7 and 8 are one recording: the released app 0.8.2, CIRIS Agent 3.1.4 with a real AI model
(`qwen/qwen3.6-35b-a3b`), and a real Home Assistant whose lamp and thermometer are simulated. Say so where the clip is
shown. A recording on the assistant's test model is a rehearsal and is never shown. In 8, each action also leaves a row
"Unknown Tool" in the chat (CIRISClient#753); film it again when that is mended, before it is used in an advertisement.

## The people and the photographs

| who or what | source | licence | used in |
|---|---|---|---|
| Maya Chen | Mixkit 43828 | Mixkit Free | 1, 4 |
| Sam Rivera | Mixkit 10457 | Mixkit Free | 1, 4 |
| Ben Carter | Mixkit 4535 | Mixkit Free | 1 |
| Ana Torres | Mixkit 39798 | Mixkit Free | 1 |
| Sam's cats: slipper, nap, tabby, scholar | Unsplash, by way of Wikimedia Commons | CC0 | 3 |
| the hike: valley, ridge, campfire | Unsplash, by way of Wikimedia Commons | CC0 | 1, 2 |

No credit is required for either licence; credit Mixkit and the photographers where there is room.

## What a cut may and may not do

- Cut, crop, speed up a wait, add a caption or music. Do not change what the app shows.
- Nothing is done to the people's footage beyond cutting, scaling and looping it: no new voice, face, clothes or
  background, and no caption that has one of them recommend the app.
- The clips have no sound. Music goes on in the edit.
- Cut out: the ringing and "Connecting" of a call, waits, and in the first run the You and review steps, which show the
  test device's name.
- Do not promise in a caption: 4K, public groups, that nobody else can ever read a message, or anything the clip does
  not show.
- The assistant is "the AI assistant", and is never shown or counted as a person.

## Before a clip goes out

Look at its contact sheet from the first frame to the last: the right names, no key or code, no error line, no empty
page for longer than a second, nobody cut off by the window's edge.
