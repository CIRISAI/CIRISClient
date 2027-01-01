# CSD-083 — First run: You, Secure, Private, Your agent

**CSD**: CSD-083 · **Standard**: CSD/5 (`CSD5.md`; the model is §2.1) · **Origin**: the Locked Spec, B10 (the setup wizard); rebuilt for CIRISClient#384 (2026-12-10)
**Pairs with**: CSD-147 (Review and apply, the page this card hands its answers to), CSD-093 (adding this device to a CIRIS ID the person already has, entered from step 1), CSD-088 (the order of first run and what every choice gives and costs), CSD-081 (sign-in after first run, and the "Require sign-in every time" row)
**Folds in**: CSD-082 (the with-AI pass) and CSD-148 (the privacy step), both retired in `numbers.tsv`
**Flow**: the card-driven run, `python3 -m testing.gate.first_run plan new_id` (destinations in `testing/gate/case_overlays/destinations/first_run.yaml`); the old drafts under `testing/flows/drafts/` drive the screens this card replaced and do not run

```yaml csd:stage
stage: building
day_one: true
owner: CIRISClient
```

## 1. Mission (why)

**A person with one phone and no account can finish first run, and nothing is written for them
before they say Apply.** Google Play rejected Android 3.0.4 because a reviewer could not get past
step 1: "Local Login" read as signing in to an account they did not have, a required age question
sat below the fold behind a disabled Next, and "add this device" was an equal first choice and a
dead end. This card is the rebuilt first run: four steps that each ask one thing, a Next that is
never greyed out, and one change set that only Apply (CSD-147) sends.

Three constitutional rules shape it. **CC 3.4.11**: the age band is what the person said. **CC
3.2**: a binding whose owner a row on record places in a minor band counts for nothing, and an owner
with no band on record counts. **CC 4.5.13**: a choice shows what each answer gives and costs before
it is made; visible to the network starts on and says what turning it off costs; sending traces
starts unanswered.

The age question has two answers and nothing preselected (Eric's rulings of 2026-12-11,
CIRISClient#357). "18 or older" goes on, and Apply records it (CSD-147); it is the declaration that
opens chats, communities and private rooms. "Under 18" is **refused** on step 1, before anything is
made, signed or sent (§2.5). There is no third answer: "Prefer not to say" is gone, and with it the
steward request. This client is stricter than the constitutional floor here by Eric's ruling: the
text lets a person with no age row own a node, and this client does not let first run finish without
an answer. A person who arrives with no age row some other way (an identity made before the
question was asked, another client) is prompted to declare where an adult is asked for
(CIRISClient#418), and is never shown the refusal. A device that is added to a CIRIS ID asks no
age: the answer is the person's and is on record with that ID, and it is read there (§2.5).

## 2. Surface (what)

```yaml csd:surface
surface: null
screen: Setup
flow_only: true
entry: "a device whose node has no owner opens here, never on Login (`CIRISApp`); Startup under the HA add-on; ServerConnection after a node switch"
exit: "Next on the last step opens Review and apply (CSD-147), which this card hands its answers to"
```

The steps are **You · Secure · Private · Your agent · Review and apply**. Your agent is present only
on a build that can run an agent (`mode = agent`); on a node client the bar counts four steps, not
five, and Next on Private opens Review. A step that does not apply is absent, never greyed.

What the person can do on each step:

* **You.** Say how old they are (first on the page), then sign in. Where the node offers this
  phone's provider, they press "Sign in with Apple" or "Sign in with Google"; the token is held on
  this device and nothing is sent to the node. On a desktop (no native control) whose node offers a
  **held** sign-in (`signin-state` `web_hold`, CIRISServer#980, 0.6.8), they press "Sign in with
  Google", or on a Mac "Sign in with Apple", one button for each the node holds: the browser opens on the node's sign-in, the node verifies them with Google and creates
  nothing (no user, no session, no claim), and the wizard keeps what it hands back (a one-use hold
  value, the ID token, who they are) until Apply presents it (CSD-147), and Apply then links it to the
  owner right after the owner session, on the new-ID path and on the add-a-device path alike
  (CSD-147 `link`, CIRISClient#436). A node with CIRISServer#992 holds a native sign-in made before
  it has an owner too (`POST /v1/auth/native/{provider}` answers 200 held, with no session; "No
  observer should have ever been created", Eric): the client reads that as held, never as signed in
  or failed (`mobile.signin_held_until_owner`), and the node writes it onto the owner at the claim or
  the join. That sign-in is host-local, outside the model (CIRISConstitution, 2026-12-13): host state
  while the node is `unclaimed`, written onto the owner at the owner binding that makes it `claimed`
  (`node.claim`); no new state. The step then reads "Signed in
  with Google", their email and their name, with "Use a different account" to undo it. Which
  provider a platform may offer at all is fixed (CIRISClient#389, `signInProvidersOn`): Sign in with
  Apple on iOS and macOS only, Google everywhere except iOS. The node's `web_hold` is narrowed to
  that, so a node that lists Apple there does not put Apple on Linux, Windows or the web. On a Mac both
  are drawn where a node lists both (CIRISServer#981, 0.7.10), Apple's first, of one size
  (`HostedAiOfferTest`). Where neither
  is offered they type a name, a username and a password twice. Two quiet links sit under the form: "Set up without Apple/Google" and "Already use
  CIRIS on another device?", which opens CSD-093's add-a-device section in place of the form.
  **Under 18: first run is refused.** The sign-in and the form are not drawn. A card says CIRIS does
  not support accounts for people under 18 yet, that the person responsible for a node or an agent
  has to be an adult, and that nothing was created or sent; it carries the link to the documentation.
  It is a refusal, never a failure or a retry: nothing on it tries again. The age question stays
  above it, and answering again in place lets go of the refusal; Next stays on the step meanwhile.
* **Secure.** Turn "Require sign-in every time" on or off. On desktop, on the web and for a node on
  another machine it is on and cannot be changed, and one sentence says why (`SignInLock`, CSD-081).
  Under Advanced: a device name, and one box for a hardware key or a stored identity, whose controls
  appear on Review and nowhere else.
* **Private.** Choose who can find them: visible to the network (on and recommended) or only people
  they add. Each answer says what it gives and costs. The first: "People who know your CIRIS ID can find you without your code.
  Everybody can see that this device belongs to your CIRIS ID, but not your name." (What is public is the link between the device
  and the ID. A name reaches only those who share a chat or a group with the person, and nobody can search by it: CIRISServer,
  2026-12-27.) The second: "This device isn't listed publicly. Only somebody who has
  your code can reach it, directly or through a relay." (CIRISServer, 2026-12-27, for 0.7.10: a relay helps such a device too,
  and a code that was passed on works as well, so the line says "has your code" and not "whom you added"). Then two questions about
  the place, in the open on every build (Eric, 2026-12-28: "we need to ask about location regardless for local
  communities that require your location be shared"). **"Where are you?"** is optional and never holds Next. With an AI
  assistant on this device it searches the assistant's own list of cities, offline, and the place is the city that was
  picked; Apply hands it to the assistant (CSD-147 `complete`). With none there is no list (gap
  `no-city-search-without-assistant`), so it is a name typed and kept on this device. The words under it say what it is for
  and who gets it: the assistant is told it, so the AI provider sees it with the questions, and other services only when
  something that needs it is used (Eric, 2026-12-31: "the assistant needs it"). Right under it, with an assistant on this
  device, stands **what the place gets the person** (Eric, the same day: "enabled by default loudly underneath", "greyed
  out underneath the location opt in to indicate what the opt in gets you"): the free tools that use a place and start
  on, as grey words until a city is picked, then as their switches, on. They are the switches of Your agent, asked in both
  places and answered once. **"Share your rough location with local communities?"** is
  a question of its own, unanswered by default and never read from the place. Nothing is shared by either answer today and the
  words say so (gap `location-sharing-not-served`). Under Advanced: hide
  when I'm active (the node's own choices), help others connect, and on a node
  client the traces question.
* **Your agent.** Say whether they want an assistant. With Yes: CIRIS hosted AI, offered only to a
  person who signed in with Apple or Google (anyone else reads one sentence saying why it is
  absent), or their own provider and key. Next checks that provider before it goes on (CIRISClient#600):
  the wait is drawn with its bound and a way to stop waiting, and a key the provider rejects, an address
  that does not answer, a model it does not have, a rate limit, an exhausted quota or anything else is
  said at the step by its reason, with the provider's own words under it, and the step stays; turning
  the assistant off stays the way through. With Yes, the assistant's **free
  tools** follow in the open, one switch each, drawn from a list the assistant gives and naming the services each one asks
  and what it sends them. An assistant that gives no list has Weather, on (NOAA and Open-Meteo), and Directions, off
  (OpenStreetMap). Nothing goes to any of them before the person asks a question, and none waits for a place given here
  (§2.7). Test runs the same check and moves nothing. The first provider
  offered is the device's own, and it is one of two different things, never both: where the device
  runs a model itself (a phone today), "On this device", with no key, no address and no model to
  type; anywhere else, "Ollama on this computer", a server the person runs, with an address and a
  model. Then "Share reasoning
  traces?" (starts unanswered; "Have them scored too?" appears only after Yes). Under Advanced:
  what the assistant can use.

**The bar.** Back · "2 of 5" · Next, at the bottom of every step. Next is never disabled: pressed
with an answer missing, it scrolls to the first missing answer, marks it and puts one sentence
beside it, and stays on the step.

```yaml csd:shows
registry_sha256: 2143184473b97c5f807422276788a54a78a41798e68b720decd4dea968e125da
fields:
  - ceg: "age_self_declared:band:{band}:{version}"
    bind: {band: adult, version: v1}
    use: emit
    type: "enum[adult,minor]"
    example: "adult"
    renders: "'How old are you?' first on step 1, nothing preselected, two answers: 18 or older, and Under 18 with what it means. 18 or older is held and sent at Apply (CSD-147); Under 18 is refused on the step and never sent"
    tag: opt_setup_you_age
  - ceg: x_private:username
    use: emit
    type: string
    example: "qaadmin"
    renders: "the username of the account on this device, asked only where there is no provider sign-in; held and sent with the claim at Apply"
    tag: input_setup_you_username
  - ceg: x_private:federation_label
    use: emit
    type: string
    example: "Ada Lovelace"
    renders: "the person's name; it names the CIRIS ID. Prefilled from the provider's display name after a provider sign-in, and editable. After a Start over on this device it holds the name of the setup before"
    tag: input_setup_you_name
  - ceg: x_private:federation_label
    use: display-only
    type: "enum[kept,changed]"
    example: "kept"
    renders: "after a Start over on this device only, one line under the name: it is the one used before and keeps the CIRIS ID, or, once another is typed, that another name makes a new CIRIS ID and the people the person knows won't recognize them. Not drawn for a blank name, nor where the app does not know which CIRIS ID the name leads to"
    tag: txt_setup_you_name_before
  - ceg: "consent:{kind}"
    bind: {kind: replication}
    use: display-only
    type: bool
    example: true
    renders: "'Share reasoning traces?', unanswered until picked, on Your agent (or under Private's Advanced on a node client); asked only where the node's consent disclosure carries the replication grant, or could not be read"
    tag: opt_setup_agent_traces
  - ceg: x_private:user_location
    use: emit
    type: string
    example: "Paris, Ile-de-France, France"
    renders: "'Where are you?' on Private, optional: a city searched in the assistant's list and picked (city, region, country, latitude, longitude, timezone go into its setup at Apply), or, on a device with no assistant, a typed name kept on this device only. No log carries it"
    tag: input_setup_private_place
  - ceg: x_private:user_location
    use: display-only
    type: "enum[searching,pick,none,failed]"
    example: "pick"
    renders: "one line under the field while the assistant's city list is asked: that it is out, that a city is to be picked, that none matches, or that the search failed"
    tag: txt_setup_private_place_search
  - ceg: x_private:user_location
    use: display-only
    type: string
    example: "Paris, Ile-de-France, France"
    renders: "one row per city found, its name and how many people live there; a press picks it and closes the list"
    tag: btn_setup_private_place_found
  - ceg: x_private:user_location
    use: display-only
    type: string
    example: "Paris, Ile-de-France, France"
    renders: "the city that was picked; typing again lets it go"
    tag: txt_setup_private_place_picked
  - ceg: x_private:free_tool
    use: emit
    type: bool
    example: true
    renders: "one yes/no per free tool of the assistant's list this app has a name for (Weather, Directions, Web search): the services it asks, as the assistant names them, and whether a question sends them the rough place, the exact place or the question. It starts where the list starts it, web search only with CIRIS hosted AI. No, or not drawn, leaves the adapter out"
    tag: opt_setup_agent_tool
  - ceg: x_private:free_tool
    use: display-only
    type: "enum[waiting,on]"
    example: "waiting"
    renders: "under 'Where are you?', only with an assistant on this device whose list has a tool that uses a place and starts on: 'What your place gets you, with an AI assistant'. waiting, until a city is picked: 'Give your place above, and these are on for you:'. on: 'These use your place and are on. Turn off any you don't want.'"
    tag: state_setup_private_place_gets
  - ceg: x_private:free_tool
    use: display-only
    type: string
    example: "Weather"
    renders: "while waiting: one such tool in grey, its name, the services it asks and what a question sends them; nothing to press"
    tag: row_setup_private_place_gets
  - ceg: x_private:free_tool
    use: emit
    type: bool
    example: true
    renders: "once a city is picked: the same tool's yes/no, on. The same answer as opt_setup_agent_tool on Your agent"
    tag: opt_setup_private_place_tool
  - ceg: x_private:free_tool
    use: display-only
    type: string
    example: "The list of these services couldn't be read, so all of them are off. You can turn them on."
    renders: "over the switches, only while the list could not be read"
    tag: txt_setup_agent_tools_unread
  - ceg: x_private:setup_step
    use: display-only
    type: "enum[you,secure,private,agent,review]"
    example: "private"
    renders: "the bar: Back, 'n of m' counting only the steps present, Next"
    tag: step_setup_you
```

```yaml csd:states
populated: {tag: step_setup_you, renders: "the step's question and answers, with the bar at the bottom"}
empty:     {tag: txt_setup_agent_hosted_absent, renders: "an answer the person cannot have here is absent and says why in one sentence: hosted AI without a provider sign-in"}
loading:   {tag: "proposed:txt_setup_you_checking", renders: "'Checking how you can sign in…' while the node's sign-in providers are read (untagged today)"}
error:     {tag: txt_setup_you_signin_error, renders: "the provider sign-in did not finish: one sentence, and the button again"}
```

**The name after a Start over (CSD-039 section 1.1).** The node files the person's
key under an alias made from the name typed at setup: ASCII letters in lower
case and digits, one dash for anything else (CIRISServer `src/identity.rs`
`slug_alias`). Start over keeps the key, so the same name finds it again (409
`self_identity.alias_held`, `active: true`) and the claim signs with it: the
same CIRIS ID. Another name makes a new one. So:

* the field holds the name typed at that setup, not a name changed since; a
  provider's display name does not replace it, and what the person types does;
* the line compares aliases, so "ada" for "Ada" keeps the CIRIS ID and says so;
* it stays through a restart of the app and is gone once setup has ended with an
  owner on this device, or once the field was cleared by hand. Finished without
  claiming, the device has no owner and setup begins again with it. Erase everything, the sign-in screen's
  erase and a CIRIS on another device leave none;
* where the app knows only the name shown today, or the key came from a folder or
  a token, the name is filled in and no line is drawn;
* **a name with no ASCII letter or digit** has no alias of its own: the node files
  it under one it makes, the same for every such name. The name is filled in and
  no line is drawn, because the app cannot tell which CIRIS ID comes of it. An
  alias per name for these: pending (CIRISServer);
* a held key that is not the one the home signs with (`active: false`, another
  person set up in between) ends the identity step with its sentence, and no claim
  is sent, on a retry either (`heldKeyVerdict`). The line says to choose another
  name, and Back leads to this field with every other answer kept: the node has
  made and claimed nothing, so the next Apply is a first one. Another name, or the
  one that was filled in, then sets up as always (CSD-147 `review_back`).

The line is held in a draft fence, not gated: whether a Start over came before is an
input the model of first run does not have, and one more two-way input would double
its states (gap `name-from-before-start-over`).

```yaml csd5-draft
view:
  - {id: you_name_before, primitive: FieldRow, tag: txt_setup_you_name_before, present: "step = you and path = new and age != minor and signin in [provider, local] and name != blank and started_over"}
  # A device its former owner released (CSD-080 section 3): one more two-way input the model has no room for either.
  - {id: you_released, primitive: FieldRow, tag: txt_setup_you_released, present: "step = you and path = new and released"}
```

Tests: `SetupPreviousNameTest`, `NameBeforeLineTest`.

**The place's list and the assistant's free tools** are held in a draft fence too. The field itself is in the model as one it
does not follow, because no guard reads it: an empty one, a typed one and a picked one all leave Next as it is. Each switch
would double the states of Your agent, which are most of this card's, against a bound of 3,000,000 (gap
`free-tools-not-modelled`).

```yaml csd5-draft
view:
  - {id: private_place_search, primitive: FieldRow, tag: txt_setup_private_place_search, present: "mode = agent and step = private and place != blank and not picked"}
  - {id: private_place_picked, primitive: FieldRow, tag: txt_setup_private_place_picked, present: "mode = agent and step = private and picked"}
  - {id: private_place_gets, primitive: StateBlock, tag: state_setup_private_place_gets, present: "mode = agent and step = private and tools = ok and tools.any(on and uses_place)"}
  - {id: private_place_gets_row, per: tool, primitive: FieldRow, tag: row_setup_private_place_gets, present: "private_place_gets and not picked"}
  - {id: private_place_tool, per: tool, primitive: Choice, starts: "tool.default_on", tag: opt_setup_private_place_tool, present: "private_place_gets and picked"}
  - {id: agent_tools_unread, primitive: FieldRow, tag: txt_setup_agent_tools_unread, present: "mode = agent and step = agent and want = yes and tools = failed"}
  - {id: agent_tool, per: tool, primitive: Choice, starts: "tool.default_on", tag: opt_setup_agent_tool, present: "mode = agent and step = agent and want = yes and tools != loading"}
acts:
  - {id: private_place_found, per: place, tag: btn_setup_private_place_found, present: "mode = agent and step = private and places = ok and places.any and not picked", effect: "keeps the place; sends nothing and answers no other question"}
```

Tests: `SetupPlaceTest`, `FreeToolsTest`, `WhereAreYouDrawnTest`.

**Code gaps.** Where this card and the client code disagree today, each proven against the tree by
`packaging/check_csd_code_gaps.py`. Closing one means deleting its entry in the same commit.

```yaml csd:code_gaps
- id: location-sharing-not-served
  card: 'a yes to "Share your rough location with local communities?" shares the rough place with them, and a no or a later no stops it'
  code: 'the answer is kept on this device (LocalCommunityIntentStore) and sent nowhere: no node serves a route that shares, reads or stops a location (CIRISServer src/location.rs mints a proof and has no route). The words say that nothing is shared yet'
  issue: 'CIRISServer#852'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SetupViewModel.kt
  open_while: 'localCommunityIntentStore\?\.set'
- id: no-city-search-without-assistant
  card: '"Where are you?" is a city picked from a list on every build, so that a rough place can be worked out from it'
  code: 'the list is the AI assistant''s (GET /v1/setup/location-search) and a node serves no location route, so without an assistant a name is typed and kept on this device (PlaceHereStore), with no coordinates'
  issue: 'CIRISDepot#6'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SetupApply.kt
  open_while: 'fun placeKeptHere'
- id: directions-start-off
  card: 'Directions starts on, as Weather does: an assistant is useful from its first day, and nothing is sent before a question'
  code: 'it starts off, while the assistant can only ask OpenStreetMap''s public server, whose limit all of its users share, with no other address, no cache and no attribution (§2.7). An assistant that gives its own list says for itself where Directions starts'
  issue: 'CIRISAgent#1523'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/FreeTools.kt
  open_while: 'FreeTool\("navigation", defaultOn = false'
- id: free-tools-not-modelled
  card: 'every question of a step is one the model follows'
  code: 'the switches of the free tools are drawn once an assistant is wanted and are not followed, nor is the list of cities under "Where are you?": more two-way answers on Your agent do not fit the bound. Your agent as a card of its own would hold them'
  issue: 'CIRISClient#615'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/setup/AgentStep.kt
  open_while: 'fun FreeTools'
- id: held-signin-lapse
  card: 'the model holds no clock: a held sign-in stays held until Apply'
  code: 'Apply does not start on a held sign-in with under five minutes of its thirty left (the node forgets it then); it returns to step 1, lets the sign-in go and says "sign in again" (`HOLD_APPLY_MARGIN_MS`)'
  issue: 'CIRISClient#735'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SetupViewModel.kt
  open_while: 'HOLD_APPLY_MARGIN_MS'
- id: provider-name-prefill
  card: 'a provider sign-in fills the name from the provider''s display name, which the model cannot write (a text is blank or filled), so the model asks the person to type it'
  code: 'holdProviderSignIn prefills the name from the display name when the person has not edited it'
  issue: 'CIRISClient#735'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SetupViewModel.kt
  open_while: 'fun holdProviderSignIn'
- id: name-from-before-start-over
  card: 'after a Start over the name is filled in and a line under it says what the name means for the CIRIS ID; the model has no setup before this one, so its name starts blank and it asks the person to type it'
  code: 'loadPreviousName fills the name and YouStep draws previousNameLine under it'
  issue: 'CIRISClient#735'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/setup/YouStep.kt
  open_while: 's\.previousNameLine'
- id: owner-steps-not-modelled
  card: 'every way into the wizard is one the model follows'
  code: 'a signed-in owner opens it on Your agent, for the assistant alone (`IdentityPath.OWNER`, section 2.6); the model starts at step 1 and knows two paths. A third would come on top of 2,575,464 states of a bound of 3,000,000, and on top of CSD-147; what it takes was not measured. Your agent as a card of its own, which CIRISClient#615 names, would hold both ways in'
  issue: 'CIRISClient#615'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/SetupViewModel.kt
  open_while: 'fun beginForOwner'
- id: named-provider-rows-not-modelled
  card: 'a provider with a key is "Another provider" (`other_provider`, the agent''s `other`): its key, then its address, then its model; the named rows are not answers the model follows. Measured (CIRISClient#615): 2,688,240 states with `openai` as the provider with a key; 6,558,600 with `openai` kept beside a modelled "Another provider"; 3,498,000 with "Another provider" alone and its three fields drawn at once; 2,598,000 as modelled here; over the bound of 3,000,000'
  code: 'the provider question draws four named rows beside "Another provider" (OpenAI, Anthropic, Google AI, OpenRouter, `topProviders`), each its own provider id with a key and a model and no address, and their check goes to the provider''s own address'
  issue: 'CIRISClient#615'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/setup/AgentStep.kt
  open_while: '"openai", "anthropic", "google", "openrouter"'
# The two below moved here from CSD-148 (retired) with the privacy step.
- id: phone-networks-not-drawn
  card: 'on a phone, Wi-Fi and mobile data are separate choices under "Hide when I''m active", and "Always hide" is one setting for both'
  code: 'nothing draws a network control; the build sends one position for both networks'
  issue: 'CIRISClient#698'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/setup/PrivateStep.kt
  open_until: 'PrivacyNetworkChoice'
  blocked_on: 'CIRISEdge#942'
- id: phone-device-state-not-reported
  card: 'a phone reports its network and charging state to the node before the table is read (`shaping_set_device_state`), so the node''s class and the Wi-Fi-while-charging help line are right, and the person may override with the cost stated'
  code: 'the client never calls shaping_set_device_state; a phone is reported phone_wifi whatever the network, and the override is not drawn'
  issue: 'CIRISClient#698'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_until: 'shaping_set_device_state'
  blocked_on: 'CIRISEdge#942'
```

## 2.1 The screen as a function of its inputs (CSD/5)

One card for the four steps, with `mode` as context. The with-AI and without-AI passes used to be
two cards (CSD-082, CSD-083) because they were two screens; they are one screen now, and the only
difference is whether Your agent is present, which `mode` decides. The privacy step used to be its
own card (CSD-148) with its own read; it is one step of this screen now, its read is made when the
wizard opens, and its tags are on this card's surface. Both numbers are retired in `numbers.tsv`.

The flow id is `setup`, so derived tags read `<prefix>_setup_<instance>`, and every instance id
starts with its step (`you_age` → `opt_setup_you_age`). CSD-147 shares the surface and declares the
Review page's instances.

**What the model holds.** Each answer is a local. Next is two acts: `*_next` is present when nothing
is missing and moves on; the `*_next_*` acts are present when something is missing, move nothing,
and set which line is marked (`mark`). Both are the one Next control the bar draws
(`step_setup_<step>__next.<step>`; `testing/gate/case_overlays/destinations/first_run.yaml` says so for
the runner). The missing answers are the code's (`SetupSteps.missing`), in the screen's order: age,
sign-in, name, then the account fields. **Nothing in this card writes to the node**: the only
writes are the provider sign-in (this device's own control, `via: local`) and the held browser
sign-in, which creates nothing. Under 18 neither is offered: `ownership_result` is
`adult_required`, the refusal is drawn, and no act of this card that reaches the node is present
(§2.5).

```yaml csd:inputs
context: [mode]
hands_off: {card: CSD-147, context: {mode: mode}, passes: [path, age, visibility, traces, scored, hardware, want, signin, password]}
terminal: "step = review"
terminal_why: "Next on the last step opens Review and apply, which is CSD-147's (the `hands_off` line above); nothing of this card is drawn there"
local:
  step:      {type: enum, values: [you, secure, private, agent, review]}
  # A new CIRIS ID, or this device added to one ("Already use CIRIS on another device?", CSD-093's section in place of the form).
  path:      {type: enum, values: [new, existing]}
  # How the owner signs in: nothing yet, a provider sign-in held on this device, or the local form. Kept on the add-a-device path
  # too, as the code keeps it (`chooseIdentityPath` changes the path and nothing else): Review and apply reads it, and the password,
  # to know whether there is a sign-in to link (CSD-147 `to_link`, CIRISClient#444), and Your agent offers hosted AI on it.
  signin:    {type: enum, values: [none, provider, local]}
  signin_error: {type: bool, lives_while: "step = you and signin = none"}
  name:      {type: text, lives_while: "path = new"}
  # The local form's fields; they go when the person turns to a provider sign-in (`SignInChoice.Local` is dropped).
  username:  {type: text, lives_while: "path = new and signin = local"}
  password:  {type: text, lives_while: "signin = local"}
  confirm:   {type: text, lives_while: "path = new and signin = local"}
  age:       {type: enum, values: [unanswered, adult, minor], lives_while: "path = new"}
  # Whether this person may become the owner here. `adult_required` is the app's own refusal of a person who answered Under 18
  # (CC 3.2; Eric 2026-12-11, CIRISClient#357). It is not the node's answer: nothing is asked of the node, and CIRISConstitution
  # has not named it (section 2.5). It goes when the answer changes: the question stays drawn and may be answered again.
  ownership_result: {type: enum, values: [none, adult_required], lives_while: "path = new and age = minor"}
  # Which line Next marked, for the answers the parts do not mark themselves (a Choice or a Field draws its own mark).
  mark:      {type: enum, values: [none, signin, contact], lives_while: "step = you"}
  secure_open:  {type: bool, lives_while: "step = secure"}
  # The answers below are kept by the code until Apply; the model keeps each only while the part that asks it is drawn,
  # because no guard reads it anywhere else (Review shows them: CSD-147).
  require_signin: {type: enum, values: ["no", "yes"], lives_while: "step = secure"}
  hardware:  {type: enum, values: ["no", "yes"]}
  # Visible to the network is ON and recommended (Eric 2026-12-05; CC 4.5.13 "Announcing starts on, its cost on screen").
  visibility: {type: enum, values: [visible, only_added]}
  private_open: {type: bool, lives_while: "step = private"}
  shaping:   {type: enum, values: [none, "off", offering, shaped_only], lives_while: "step = private and private_open and options = ok"}
  # An answer about sharing, never read from the place (`private_place` is not followed: no guard reads it).
  location:  {type: enum, values: [unanswered, "yes", "no"], lives_while: "step = private"}
  relay:     {type: enum, values: ["yes", "no"], lives_while: "step = private and private_open and options = ok"}
  traces:    {type: enum, values: [unanswered, "yes", "no"]}
  scored:    {type: enum, values: [unanswered, "yes", "no"], lives_while: "traces = yes"}
  # The assistant's answers. The code keeps them until Apply; the model keeps them from Your agent to the hand-off, and lets them go
  # when the person goes Back from Your agent, because no guard on an earlier step reads them. Coming back, the model draws them
  # unanswered where the code draws them as they were.
  want:      {type: enum, values: [unanswered, "yes", "no"], lives_while: "step in [agent, review]"}
  # Where the assistant runs. Hosted only with a provider sign-in (`SetupChanges.normalized` drops it otherwise).
  llm:       {type: enum, values: [none, hosted, own], lives_while: "step in [agent, review] and (signin = provider or llm != hosted)"}
  # Two keyless answers that are different things (client lead, 2026-12-13). `on_device` is the model on this device: no key, no
  # address, no model to type. `local` is a server the person runs: an address and a model; it stands for every other provider
  # that needs no key. `other_provider` ("Another provider", the code's provider id `other`) is THE provider with a key in the
  # model: an OpenAI-compatible endpoint the person names, its key, address and model typed. The named rows the code draws
  # beside it (OpenAI, Anthropic, Google AI, OpenRouter) and the chips under it are drawn and not followed (code gap
  # `named-provider-rows-not-modelled`: a second keyed branch does not fit the bound, CIRISClient#615).
  # Which of the first two is an answer here is the device's fact and not a choice (`device` below): one of them, never both, and
  # neither until the device has said. A Choice offers every value of its local, so the answer the device does not offer is not
  # kept: that is how the model says which one is on screen. Review reads the answer as it was given.
  # `on_device` is CLOSED by the owner's ruling of 2026-12-13 (`on_device_enabled` below): drawn, disabled, with its reason beside
  # it (`agent_on_device_not_yet`), and never kept, so never picked. It stays a value so that re-opening is one line.
  provider:  {type: enum, values: [none, on_device, local, other_provider],
              lives_while: "step = review or (step = agent and (provider != on_device or on_device_open) and (provider != local or server_offered))"}
  api_key:   {type: text, lives_while: "step in [agent, review] and provider = other_provider"}
  # The address of "Another provider" (`other_provider`). The agent sends the key to the address it is given, and with none
  # to OpenAI's, so Next waits for it (`agent_ready`). It is asked once the key is typed, and the model once the address is
  # (one field at a time, in screen order); emptying the key lets the address go in the model, where the code keeps it
  # hidden. A run types the leg's `base_url` text (an OpenRouter leg: `https://openrouter.ai/api/v1`). Ollama's usual address
  # is filled in, so the model keeps none for `local`; emptied, it is a missing answer too (section 2.3).
  base_url:  {type: text, lives_while: "step = agent and provider = other_provider and api_key != blank"}
  # The model the assistant will use: the model field of a server the person runs and of a provider with a key. The agent
  # checks that exact model, refuses a blank one without a call and guesses none (CIRISClient#600), so Next waits for it
  # (`agent_ready`). The app fills it from the provider's own list when the field is empty and the list arrives; the person
  # sees it there before Next. A run types it (the leg's `model` text; under the mock, `mock-model`).
  model:     {type: text, lives_while: "step = agent and (provider = local or (provider = other_provider and base_url != blank))"}
  agent_open: {type: bool, lives_while: "step = agent"}
  # Next asked for the check (CIRISClient#600): the step goes on by itself when the answer is `valid`. Test, or a changed
  # answer, lets it go; a check Next did not ask moves nothing.
  next_asked: {type: bool, lives_while: "step = agent"}
reads:
  # GET /v1/auth/signin-state: which providers the node offers. `offered`: this phone's own provider is listed and the platform
  # has its native control. On desktop and the web there is none; the model reads that as `offered` false.
  # `web_hold`: the platform has no native control and the node lists a provider in `web_hold` (CIRISServer#980): a browser
  # sign-in it verifies and HOLDS, creating nothing. Never read from `providers` (that browser flow claims the node).
  signin_read:
    via: {verb: GET, path: /v1/auth/signin-state}
    of: []
    carries:
      offered: {type: bool, facet: data}
      web_hold: {type: bool, facet: data}
  # GET /v1/setup/options (CIRISServer src/setup_options.rs): the node's positions for "hide when I'm active" and its relay facts.
  options:
    via: {verb: GET, path: /v1/setup/options}
    of: []
  # GET /v1/setup/consent-disclosure: `trace`, the disclosure carries the replication grant.
  disclosure:
    via: {verb: GET, path: /v1/setup/consent-disclosure}
    of: []
    carries:
      trace: {type: bool, facet: data}
  # GET /v1/setup/adapters on the agent: `any`, at least one adapter other than `api` can run here.
  adapters:
    via: {verb: GET, path: /v1/setup/adapters}
    of: []
    carries:
      any: {type: bool, facet: data}
  # Whether this device runs a model itself: a fact of the device, read from the platform and from no route
  # (`onDeviceModelOffered`, which `topProviders` asks: Android and iOS today). CSD/5 has no context key for it (CSD-005 open
  # question 7) and the registry's context is not this repo's to extend, so it is a local read, as CSD-005 and CSD-093 read
  # `scanner`. The app has the answer at once and it cannot fail; the model's `failed` and the wait before the answer draw
  # neither keyless answer. A run learns it from the app's own account (`GET /state` `onDeviceModel`), never from the node.
  device:
    via: local
    of: []
    carries:
      on_device: {type: bool, facet: data}
  # POST /v1/setup/validate-llm on the agent: a check of the provider, not a write. One real completion on the asked model
  # (`max_tokens=1`), bounded by the agent with no retries: 10 s for a hosted provider, 30 s for a server the person runs
  # (CIRISClient#600, the contract agreed with CIRISAgent). `failed` is no answer from the agent at all.
  # `kind` is what the answer says. `valid`: that key and that model answered. `refused` is keyed on the answer's
  # `reason` id, one line each: `key_rejected`, `not_reachable` (with the `host`), `model_not_found`, `rate_limited`,
  # `quota`, and `other` with the provider's own words (`detail`) under it. An agent that sends no `reason` member is
  # read as before: `valid` true is `valid`, false is `refused` with `other`, its `error` as the detail. The step gates
  # on the member, never on the agent's version.
  test:
    via: {verb: POST, path: /v1/setup/validate-llm}
    of: [provider, api_key]
    carries:
      kind: {type: enum, values: [valid, refused], keyed_on: reason,
             reasons: [key_rejected, not_reachable, model_not_found, rate_limited, quota, other]}
writes:
  # The platform's own sign-in (Apple on iOS, Google on Android). The token is held on this device; nothing reaches the node.
  # Done is held; refused is the person cancelling; failed is the platform's error.
  signin_flow: {via: local, sends: [], row: null, confirm: false}
  # The held browser sign-in (CIRISServer#980): the browser opens on `GET /v1/auth/oauth/{provider}/login?app_nonce=…&intent=hold`
  # and the app polls the hand-off for that nonce. Done is `status: held` (the hold value, the ID token and who the person is are
  # kept on this device; the node made no user, session or claim); refused is the node's reason id (`auth.oauth.*`); failed is
  # no answer in the poll's budget (`auth.browser_signin.timed_out`, `never_arrived`). Presented at Apply (CSD-147 `session`).
  hold_flow: {via: {verb: GET, path: /v1/auth/oauth/handoff}, sends: [], row: null, confirm: false}
defs:
  # Under 18 on the new-ID path: refused. Nothing of the sign-in or the form is drawn or can be pressed.
  refused:     "path = new and age = minor"
  # The provider surface: the node offers this phone's provider, or (no native control) a held browser sign-in.
  native_offered: "signin_read = ok and signin_read.offered"
  web_offered: "signin_read = ok and signin_read.web_hold and not signin_read.offered"
  offered:     "native_offered or web_offered"
  need_age:    "age = unanswered"
  need_signin: "signin = none"
  need_account: "signin = local and (username = blank or password = blank or confirm = blank)"
  you_ready:   "path = existing or (not need_age and age != minor and not need_signin and name != blank and not need_account)"
  first_signin:  "path = new and not need_age and age != minor and need_signin"
  trace_asked: "not (disclosure = ok and not disclosure.trace)"
  own_drawn:   "want = yes and (llm = own or (signin != provider and llm = none))"
  # The device's own keyless answer: the model on this device, or (a device that runs none) a server the person runs.
  on_device_offered: "device = ok and device.on_device"
  # The owner's ruling, 2026-12-13: "Disable on device LLM inference as an option behind 'needs more testing, coming soon or use
  # BYOK'". `false` on every device, the capability check included; the code's one switch is `ON_DEVICE_INFERENCE_ENABLED`
  # (`SetupRequest.kt`). Re-opening is this line and that one, both `true`.
  on_device_enabled: "false"
  on_device_open: "on_device_offered and on_device_enabled"
  server_offered:    "device = ok and not device.on_device"
  agent_ready: "want = no or (want = yes and (llm = hosted or (own_drawn and (provider = on_device or (provider = local and model != blank) or (provider = other_provider and api_key != blank and base_url != blank and model != blank)))))"
  # The person's own provider is checked before the step goes on (CIRISClient#600); hosted AI and no assistant are not.
  needs_check: "want = yes and own_drawn"
  checked:     "test = ok and test.kind = valid"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/setup/SetupFrame.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/setup/YouStep.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/setup/SecureStep.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/setup/PrivateStep.kt
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/setup/AgentStep.kt
flow: setup
instances:
  # ── the bar, one StepFlow per step, keyed by the step (`step_setup_you.you`, `step_setup_you__next.you`)
  - {id: you,     primitive: StepFlow, per: step, slots: [next, back], present: "step = you", was: step_setup_you}
  - {id: secure,  primitive: StepFlow, per: step, slots: [next, back], present: "step = secure", was: step_setup_secure}
  - {id: private, primitive: StepFlow, per: step, slots: [next, back], present: "step = private", was: step_setup_private}
  - {id: agent,   primitive: StepFlow, per: step, slots: [next, back], present: "mode = agent and step = agent", was: step_setup_agent}

  # ── You, a new CIRIS ID
  - {id: you_age, primitive: Choice, var: age, slots: [cost], present: "step = you and path = new", was: opt_setup_you_age}
  # Under 18: the refusal, under the question. A card with a title and one sentence; its one Action opens the documentation.
  - {id: you_refused, primitive: CardShell, slots: [title], present: "step = you and ownership_result = adult_required"}
  - {id: you_signed_in, primitive: FieldRow, present: "step = you and path = new and age != minor and signin = provider"}
  - {id: you_signin_error, primitive: FieldRow, present: "step = you and path = new and age != minor and signin = none and offered and signin_error"}
  - {id: you_signin_missing, primitive: FieldRow, present: "step = you and mark = signin and first_signin and offered"}
  - {id: you_name, primitive: Field, var: name, present: "step = you and path = new and age != minor and signin in [provider, local]"}
  - {id: you_username, primitive: Field, var: username, present: "step = you and path = new and age != minor and signin = local"}
  - {id: you_password, primitive: Field, var: password, present: "step = you and path = new and age != minor and signin = local"}
  - {id: you_confirm, primitive: Field, var: confirm, present: "step = you and path = new and age != minor and signin = local"}
  # ── You, this device added to a CIRIS ID: CSD-093's section is drawn here; the field it holds is CSD-093's `contact`.
  - {id: you_contact, primitive: Field, untracked: true, present: "step = you and path = existing"}
  - {id: you_contact_missing, primitive: FieldRow, present: "step = you and path = existing and mark = contact"}

  # ── Secure
  - {id: secure_signin, primitive: Choice, var: require_signin, present: "step = secure", was: opt_setup_secure_signin}
  - {id: secure_device_name, primitive: Field, untracked: true, present: "step = secure and secure_open"}
  - {id: secure_hardware, primitive: Choice, var: hardware, present: "step = secure and secure_open", was: opt_setup_secure_hardware}

  # ── Private
  - {id: private_visibility, primitive: Choice, var: visibility, slots: [cost], present: "step = private", was: opt_setup_private_visibility}
  - {id: private_shaping, primitive: Choice, var: shaping, of: options, present: "step = private and private_open and options = ok", was: opt_setup_private_shaping}
  # "Where are you?": the city search with an assistant, a typed name without one. Optional; Next never waits for it.
  - {id: private_place, primitive: Field, untracked: true, present: "step = private"}
  - {id: private_location, primitive: Choice, var: location, present: "step = private", was: opt_setup_private_location}
  - {id: private_relay, primitive: Choice, var: relay, of: options, present: "step = private and private_open and options = ok", was: opt_setup_private_relay}
  - {id: private_traces, primitive: Choice, var: traces, present: "mode = node and step = private and private_open and trace_asked", was: opt_setup_private_traces}
  # "Have them scored too?" is not asked here: scoring is the assistant's, and a device without one refuses the consent (CSD-147).

  # ── Your agent
  - {id: agent_want, primitive: Choice, var: want, present: "mode = agent and step = agent", was: opt_setup_agent_want}
  - {id: agent_mode, primitive: Choice, var: llm, present: "mode = agent and step = agent and want = yes and signin = provider", was: opt_setup_agent_mode}
  - {id: agent_hosted_absent, primitive: FieldRow, present: "mode = agent and step = agent and want = yes and signin != provider"}
  # One keyless answer is the device's: `opt_setup_agent_provider.local` where `server_offered`, the first of them, or `.on_device` where
  # `on_device_offered`, the last, after "Another provider" (§2.3.1); never both (`provider` above). The line under it, what it gives and
  # costs, is the Choice's `cost` slot keyed by the same answer (`opt_setup_agent_provider__cost.local`, and `.on_device` once that is
  # open); no other answer has one.
  - {id: agent_provider, primitive: Choice, var: provider, slots: [cost], present: "mode = agent and step = agent and own_drawn", on_change: [{drop: [test]}, {set: {next_asked: false}}], was: opt_setup_agent_provider}
  # L5: the closed answer names its reason, beside it (`mobile.on_device_not_yet`, the answer's `unavailable` line): "Needs more
  # testing. Coming soon. For now, use your own API key with a provider (BYOK)." The answer itself refuses a press.
  - {id: agent_on_device_not_yet, primitive: FieldRow, present: "mode = agent and step = agent and own_drawn and on_device_offered and not on_device_enabled"}
  - {id: agent_providers, primitive: Chip, per: provider, present: "mode = agent and step = agent and own_drawn and provider = other_provider",
     was: [chip_setup_agent_providers, "${SetupTags.MORE_PROVIDERS}.$id"]}
  - {id: agent_key, primitive: Field, var: api_key, present: "mode = agent and step = agent and own_drawn and provider = other_provider", on_change: [{drop: [test]}, {set: {next_asked: false}}]}
  # A server the person runs has an address and a model to type; a provider with a key has a model. The model on this device has
  # neither (`NEEDS_URL` leaves it out and the model field is skipped for it), so `on_device` is in neither guard.
  # "Another provider" has all three: a key, an address and a model. The address of a server the person runs is prefilled and
  # not tracked; the address of "Another provider" is the `base_url` the check sends.
  - {id: agent_base_url_local, primitive: Field, untracked: true, present: "mode = agent and step = agent and own_drawn and provider = local",
     was: input_setup_agent_base_url}
  - {id: agent_base_url, primitive: Field, var: base_url, present: "mode = agent and step = agent and own_drawn and provider = other_provider and api_key != blank", on_change: [{drop: [test]}, {set: {next_asked: false}}]}
  - {id: agent_model, primitive: Field, var: model, present: "mode = agent and step = agent and own_drawn and (provider = local or (provider = other_provider and base_url != blank))", on_change: [{drop: [test]}, {set: {next_asked: false}}]}
  - {id: agent_test_result, primitive: FieldRow, of: test, present: "mode = agent and step = agent and own_drawn and test = ok and test.kind = valid"}
  # The provider's models (`POST /v1/setup/list-models`), read as soon as the key is typed, or at the address of a server
  # the person runs: one chip per model, and a pick fills the model field. The list is not modelled (section 2.3); the
  # chips are drawn and not followed, and the field is the answer.
  - {id: agent_models, primitive: Chip, per: model, present: "mode = agent and step = agent and own_drawn and (provider = local or (provider = other_provider and base_url != blank))",
     was: [chip_setup_agent_models, "${SetupTags.MODELS}.${m.id}"]}
  # The check while it runs: one line naming its bound (10 s, or 30 s for a server the person runs), and Stop waiting.
  - {id: agent_check_wait, primitive: FieldRow, present: "mode = agent and step = agent and own_drawn and test = pending"}
  # The answer that is not `valid`: the reason's line (`mobile.setup_agent_check_<reason>`), the provider's words under it,
  # and that running without AI for now stays the way through. The step stays.
  - {id: agent_check_refused, primitive: FieldRow, of: test, present: "mode = agent and step = agent and own_drawn and test = ok and test.kind = refused"}
  # No answer from the agent within the bound: said apart from a refusal.
  - {id: agent_check_failed, primitive: FieldRow, present: "mode = agent and step = agent and own_drawn and test = failed"}
  - {id: agent_traces, primitive: Choice, var: traces, present: "mode = agent and step = agent and trace_asked", was: opt_setup_agent_traces}
  - {id: agent_scored, primitive: Choice, var: scored, present: "mode = agent and step = agent and trace_asked and traces = yes", was: opt_setup_agent_scored}
  - {id: agent_adapters, primitive: Chip, per: adapter, of: adapters, present: "mode = agent and step = agent and agent_open and adapters = ok and adapters.any",
     was: [chip_setup_agent_adapters, "${SetupTags.ADAPTERS}.${a.id}"]}
  # Which of the chosen ones have questions of their own (`requires_config`): "<names>: Configure after setup". Which are chosen is not
  # followed, so the line is drawn here wherever the chips are (section 2.3).
  - {id: agent_adapters_later, primitive: FieldRow, of: adapters, present: "mode = agent and step = agent and agent_open and adapters = ok and adapters.any"}
```

```yaml csd:acts
acts:
  # The reads the wizard makes once, when it opens (`SetupWizard`). Not controls.
  # The model asks each when the step that draws it opens, and lets it go when the step closes (§2.1). Not controls.
  - {id: open_signin, present: "step = you and signin_read = idle", effect: [{ask: signin_read}]}
  - {id: open_options, present: "step = private and options = idle", effect: [{ask: options}]}
  - {id: open_disclosure, present: "((mode = node and step = private) or (mode = agent and step = agent)) and disclosure = idle", effect: [{ask: disclosure}]}
  - {id: open_adapters, present: "mode = agent and step = agent and agent_open and adapters = idle", effect: [{ask: adapters}]}
  # The device's own fact, asked of the platform as Your agent opens (`topProviders`). Not a control, and not a route.
  - {id: open_device, present: "mode = agent and step = agent and device = idle", effect: [{ask: device}]}
  # No provider here: the form is the answer, so nobody has to choose it (YouStep's LaunchedEffect). Not a control.
  - {id: use_local, present: "step = you and path = new and age != minor and signin = none and (signin_read = failed or (signin_read = ok and not offered))", effect: [{set: {signin: local}}]}
  # Under 18: the app refuses by itself, as the answer is given. Nothing is asked of the node. Not a control.
  - {id: refuse_minor, present: "step = you and refused and ownership_result = none", effect: [{set: {ownership_result: adult_required}}]}

  # ── You
  - id: you_signin
    present: "step = you and path = new and age != minor and signin = none and native_offered"
    effect:
      - set: {signin_error: false}
      - issue: signin_flow
        on_ok:      [{set: {signin: provider}}]
        on_refused: [{set: {signin_error: false}}]
        on_fail:    [{set: {signin_error: true}}]
  # "Continue with Google" on a desktop: the held browser sign-in. A refusal and a run out of time are both said on the step,
  # each in its own sentence, with the button again. Nothing is written for any of them.
  - id: you_signin_web
    was: [btn_setup_you_signin_web, btn_setup_you_signin_web_apple]
    was_why: "a button for each provider the browser can do here, Google's and Apple's, with the same effect; the model has one"
    present: "step = you and path = new and age != minor and signin = none and web_offered"
    effect:
      - set: {signin_error: false}
      - issue: hold_flow
        on_ok:      [{set: {signin: provider}}]
        on_refused: [{set: {signin_error: true}}]
        on_fail:    [{set: {signin_error: true}}]
  - {id: you_signin_other, present: "step = you and path = new and age != minor and signin = provider", effect: [{set: {signin: none}}]}
  - {id: you_local, present: "step = you and path = new and age != minor and signin = none and offered", effect: [{set: {signin: local}}]}
  - {id: you_provider, present: "step = you and path = new and age != minor and signin = local and offered", effect: [{set: {signin: none}}]}
  # The refusal's link to the documentation, opened in the browser. Nothing is sent to the node.
  - {id: you_refused_help, present: "step = you and ownership_result = adult_required", effect: []}
  - {id: you_add_device, present: "step = you and path = new and age != minor", effect: [{set: {path: existing}}]}
  # Back to a new CIRIS ID. The code disables it while a request to the other device is live (CSD-093's `locked`); the model does not hold that.
  - {id: you_new_id, present: "step = you and path = existing", effect: [{set: {path: new}}]}
  # Next. Moves on only when nothing is missing; otherwise marks the first missing answer and stays.
  - {id: you_next, present: "step = you and you_ready", effect: [{set: {step: secure}}, {drop: [signin_read]}]}
  - {id: you_next_signin, present: "step = you and not you_ready and first_signin", effect: [{set: {mark: signin}}]}
  # Under 18: Next stays, and marks nothing (no answer is missing; the refusal is drawn, and Next scrolls to it).
  - {id: you_next_refused, present: "step = you and refused", effect: []}
  - {id: you_next_other, present: "step = you and not you_ready and not refused and not first_signin", effect: [{set: {mark: none}}]}
  # On the add-a-device path the missing answer is the other device's CIRIS ID, in CSD-093's field: the model does not hold that
  # field, so Next may mark it or move on.
  - {id: you_next_contact, present: "step = you and path = existing", effect: [{set: {mark: contact}}]}

  # ── Secure
  - {id: secure_advanced, present: "step = secure", effect: [{toggle: secure_open}]}
  - {id: secure_next, present: "step = secure", effect: [{set: {step: private}}]}
  - {id: secure_back, present: "step = secure", effect: [{set: {step: you}}]}

  # ── Private
  - {id: private_advanced, present: "step = private", effect: [{toggle: private_open}]}
  - {id: private_retry, present: "step = private and private_open and options = failed", effect: [{ask: options}]}
  - {id: private_next, present: "step = private and mode = agent", effect: [{set: {step: agent}}, {drop: [options, disclosure]}]}
  # On a node client Private is the last step before Review: Next hands the answers to CSD-147.
  - {id: private_next_review, present: "step = private and mode = node", effect: [{set: {step: review}}, {drop: [options, disclosure]}]}
  - {id: private_back, present: "step = private", effect: [{set: {step: secure}}, {drop: [options, disclosure]}]}

  # ── Your agent
  - {id: agent_advanced, present: "mode = agent and step = agent", effect: [{toggle: agent_open}, {drop: [adapters]}]}
  # Next on Your agent (CIRISClient#600). With nothing to check it goes on. With the person's own provider it goes on only
  # once the check said `valid`; otherwise it asks the check and the step waits for it (`agent_go_on`).
  - {id: agent_next, present: "mode = agent and step = agent and agent_ready and (not needs_check or checked)", effect: [{set: {step: review}}, {drop: [disclosure, adapters, test, device]}]}
  - {id: agent_next_check, present: "mode = agent and step = agent and agent_ready and needs_check and not checked and test != pending", effect: [{set: {next_asked: true}}, {ask: test}]}
  # While the check runs Next does nothing more: one check at a time.
  - {id: agent_next_waiting, present: "mode = agent and step = agent and agent_ready and needs_check and test = pending", effect: []}
  - {id: agent_next_missing, present: "mode = agent and step = agent and not agent_ready", effect: []}
  # The check Next asked said `valid`: the step goes on by itself. Not a control.
  - {id: agent_go_on, present: "mode = agent and step = agent and next_asked and agent_ready and needs_check and checked", effect: [{set: {step: review}}, {drop: [disclosure, adapters, test, device]}]}
  # Test is drawn for every answer that names one provider, the model on this device included.
  # Listed after Next on purpose: a person presses Next, and the planner takes the first of two equally short paths, so the
  # with-AI first run goes Next -> the check -> `agent_go_on` and never presses Test (CIRISAgent run 50953197024).
  - id: agent_test
    present: "mode = agent and step = agent and own_drawn and provider in [on_device, local, other_provider]"
    enabled: "test != pending"
    reason: mobile.setup_testing
    effect: [{set: {next_asked: false}}, {ask: test}]
  # Stop waiting: the check is let go, nothing was written, and the step stays as it was before Next.
  - {id: agent_check_stop, present: "mode = agent and step = agent and own_drawn and test = pending", effect: [{set: {next_asked: false}}, {drop: [test]}]}
  - {id: agent_back, present: "mode = agent and step = agent", effect: [{set: {step: private}}, {drop: [disclosure, adapters, test, device]}]}
```

### 2.2 The five defects the card-driven runner found, and what became of each

The runner (`python3 -m testing.gate.first_run destinations`, CIRISClient#393) walked the old cards
and named five defects. Each is now fixed in this model or impossible by construction, and the
destinations check passes with no entry for any of them in `other_ends`.

| defect (old cards) | now |
|---|---|
| the with-AI pass never handed a minor to the chain (CSD-082's steward Next left the wizard) | **gone with the path.** Since 2026-12-11 a person who answers Under 18 is refused on step 1 on both builds (§2.5): there is no steward request and nothing is handed to CSD-147. That state is the wizard's own, reached with and without Your agent, and left by answering again |
| Finish could hand over an unanswered age (CSD-083's Finish did not require it) | **impossible by construction.** Age is a missing answer of step 1 (`need_age`), and Next does not leave the step while anything is missing; Apply also refuses and returns to the step with the gap (`SetupViewModel.apply`) |
| Continue was offered while writes were still pending on an agent build | **impossible by construction**, in CSD-147: Open is drawn only once every listed item has settled (`finished`), and nothing leaves while an item is in flight or can start (`running`). The model then found the opposite defect, a dead end: after the assistant's setup failed, the base link waited for it forever with nothing to press. **Fixed in the code** (`SetupApplyRunner`: the item leaves the list, as it does when there is nothing to approve) and modelled as `drop_anchor`; `SetupWizardTest.aBaseLinkThatCanNoLongerBeApprovedLeavesTheListAndApplyFinishes` covers it |
| `not_served` was declared on the age, the grant and the capture and never set | **impossible by construction.** A bare 404 is a defect of the node, never a state of the model (`CSD5.md` §5.1), so CSD-147 has no `not_served` outcome, and the code draws one as a refusal like any other, with a retry |
| name, username and password were not modelled | **fixed in this model.** `name`, `username`, `password` and `confirm` are text locals, each a missing answer of step 1 in the screen's order, and each a Field the runner types into |

### 2.3 Where the model is coarser than the screen

* A text is blank or filled. The code also refuses a generic name (`ciris-client`), the username
  `admin`, a password under eight characters and a confirmation that differs; each is its own line,
  and none changes what the screen draws beyond that line.
* The marks a Choice or a Field draws itself (`__error`) are the parts'; the model follows only the
  lines the step draws (`txt_setup_you_*_missing`).
* The model asks each read when the step that draws it opens, and lets it go when the step closes;
  the code asks them all once, when the wizard opens, and keeps them. What a step draws from a read
  is the same.
* Answers no later guard reads are kept only while their part is drawn (the Advanced choices, "Require
  sign-in every time", the assistant's answers before Your agent). Back to a step, the model draws
  them unanswered; the code draws them as they were. CSD-147 shows them all on Review.
* The sign-in and the local form's password are kept on the add-a-device path, as the code keeps
  them, because a later guard reads both: CSD-147 links a provider sign-in on either path, and sets a
  typed password on the owner at a join (`to_link`, CIRISClient#444). The username and the
  confirmation are let go there; back on the new-ID form the model draws those two blank where the
  code draws them as they were.
* The provider sign-in is this device's own control, so it is a write `via: local`: done is held,
  refused is cancelled, failed is the platform's error. The held browser sign-in (`hold_flow`) is
  the hand-off the app polls: done is held, refused is the node's reason, failed is no answer; the
  model does not hold the wait in between (the step says "finish signing in in your browser"), nor
  the clock that makes a hold lapse (gap `held-signin-lapse`). The model has no way to fill the name from
  it (gap `provider-name-prefill`). Hosted AI that needs a fresh token (`HOSTED_NEEDS_TOKEN`) is not
  modelled.
* On the add-a-device path the missing answer is the other device's CIRIS ID, in CSD-093's field, so
  Next may mark it or move on (`you_next_contact`, `you_next`). "Make a new CIRIS ID instead" is
  disabled in the code while a request is live; the model draws it always. CSD-093 models that
  section (the request sent from it, the code, Cancel, the lock), and the card runner drives it where
  this card draws it (`embeds:` in `testing/gate/case_overlays/destinations/first_run.yaml`); it is
  not a hand-off, because the wizard goes on from step 1 afterwards.
* `on_device` is the model on this device, `local` a server the person runs (and every other
  provider that needs no key), `other_provider` ("Another provider", the agent's `other`) every
  provider that needs a key, reached at an address the person types; the named rows beside it and
  the chips under it are drawn and not followed (gap `named-provider-rows-not-modelled`). Which of `on_device` and `local` is offered is the
  device's fact (`device.on_device`, a local read): the app has it at once, from the platform
  (`onDeviceModelOffered`); the model asks it as the step opens and draws neither until it is
  answered, and its `failed` is a state the app cannot reach. A Choice offers every value of its
  local, so the model lets go of the answer the device does not offer (`provider`'s `lives_while`)
  in place of not offering it. On a phone a server the person runs is still reachable, as a chip
  under "Another provider" with its address and model; the model does not follow the chips.
* Test and Next ask the agent about the model on this device as about any provider, and draw what it
  answers. Agent 3.1.1 answers `valid` without a call of its own, because there is no endpoint to
  check (`llm_validation.py`); a no, and no answer, are drawn like any other.
* **The check Next runs** (CIRISClient#600). The model holds what the answer says (`test.kind`:
  `valid`, or `refused` keyed on the answer's `reason`) and not the reason itself: each of the six
  reasons is the same state, `agent_check_refused`, drawing its own line (`mobile.setup_agent_check_<reason>`),
  and each is a case (`test.kind=refused:<reason>`). It does not hold the bound either: the wait
  names it (the agent's own `bound_s` once it has said one, before that 10 s, or 30 s for a server
  the person runs, `llmCheckBoundSeconds`), and the client waits five seconds more before it says no
  answer came (`test = failed`, with the agent's `waited_s` where it sent one).
* **A model is in the field before Next checks** (the client lead's ruling on harness run
  50896525601, where Next sent no model). The agent checks that exact model, refuses a blank one
  without a call and guesses none, so `model` is a missing answer of Your agent (`agent_ready`), marked
  under the field like the key. As soon as a key is typed, or for a server the person runs at its
  address, the step reads the provider's list (`POST /v1/setup/list-models`, no tokens, once, bounded
  at 30 s; the field stays editable). Where the person types both a key and an address ("Another
  provider"), the list comes with Test and not by itself: an address that is half typed is somebody
  else's, and the key would go there. A list from the provider fills an empty field with its
  recommended model, else its first, where the person sees it before Next; a saved list
  (`source: static`, which a wrong key gets too) says so with the provider's words, fills nothing and
  is never taken as proof of the key: only the check is. A list that cannot be read says so, and the
  person types. The list, drawn under the field (`chip_setup_agent_models.<id>`), is not in the
  model; the field is. A missing key and a missing model are answered `key_rejected` and
  `model_not_found` with no call, and the step then asks for the field rather than saying the
  provider refused it (`lineKey`).
* **A key goes to the provider it was given for, and to no other** (CIRISClient#744). A provider with an
  address of its own is asked there (`CLOUD_PROVIDERS`, the table the AI settings page uses too), for the
  check, the list of models and the finished setup alike (`providerAddress`), and the step draws no
  address field for it. Every other one (`needsBaseUrl`: "Another provider", Azure OpenAI, OpenAI
  Compatible, and a server the person runs) is asked where the person says: without an address nothing is
  sent, Next and Test mark the field ("Add the provider's address to continue."), and the client's own calls
  refuse too. The agent takes a key without an address to api.openai.com, whoever it is for
  (`llm_validation.py`). Picking another provider starts with an empty key, address and model (Ollama with
  its usual address and model); going back to the one before brings nothing back. With no assistant wanted,
  a key that was typed before is not handed over.
* **An adapter's own questions are asked after setup.** Setup turns adapters on and asks nothing for them: a sign-in, an
  address or a consent of an adapter belongs to the Adapters page (CSD-020), which has the wizard for it. A chosen adapter
  that has such questions (`requires_config`) is named under the chips with "Configure after setup"
  (`agent_adapters_later`); the code draws that line only while one is chosen.
* The check's last points: A check whose answers changed while it ran is dropped; so is one the
  person stops waiting for (`agent_check_stop`), and leaving the step lets it go.

**Open: the named provider rows (CIRISHarness#94, CIRISClient#615).** The app draws four named rows for a provider
with a key (OpenAI, Anthropic, Google AI, OpenRouter, `topProviders`), each with a key and a model
field, and a run should be able to ask for one of them and a model. Until 2026-12-21 the model's `openai`
stood for all four, so a plan could pick only `agent_provider.openai`. Naming the four as values of `provider`
was tried on 2026-12-21 and takes the card to **5,477,160** states (4,580,160 stored) against the
explorer's and TLC's bound of 3,000,000: `provider`, with seven values kept, multiplies the count by
3.84, the provider check `test` by 3.94, the disclosure by 4.75 and the device's fact by 4.21
(`check_csd5.py --where CSD-083`, run with the bound raised). Leaving the provider out of `test`'s
`of:` and letting the provider go at the hand-off did not bring it under, and asking the disclosure
and the device's fact once as the wizard opens made it larger (6,536,280). `--parts CSD-083` finds no
independent parts. Ways that would fit: Your agent as a card of its own that CSD-083 hands off to (its
states no longer multiplied by the four steps' answers), or a context key for the device's fact
(CIRISConstitution's registry). **Decides: the client lead.**

*Decided for now (the client lead, 2026-12-21; measured in CIRISClient#615).* The named providers stay
out of the model as values: with `openai` kept beside a modelled "Another provider" the card is
**6,558,600** states, and the variants tried on the way were about 3.5M to 4.6M. The model's provider
with a key IS "Another provider" (`other_provider`, the agent's `other`): the key, then the address,
then the model, each drawn once the one before it is typed, which keeps the card at **2,598,000**
(2,688,240 before). A run reaches a named provider that speaks the OpenAI protocol through it, typing
the provider's address as its `base_url` text (`openrouter:<id>`: `https://openrouter.ai/api/v1`;
openai and deepinfra likewise; ciris-harness gives the text, CIRISHarness#98). Anthropic and Google AI
are not reachable that way, so a run asking for them fails before any step, by name
(`testing/gate/host_adapters.py` `ai_answers`). The four rows stay drawn and unmodelled (gap
`named-provider-rows-not-modelled`). Your agent as its own card, CIRISClient#615, would make room
for them.

### 2.3.1 The model on this device is closed (the owner's ruling, 2026-12-13)

Eric, verbatim: "Disable on device LLM inference as an option behind "needs more testing, coming
soon or use BYOK"". While the ruling holds:

* **"On this device" stays drawn and is disabled, with its reason beside it** (L5): the answer
  `opt_setup_agent_provider.on_device` refuses a press, and under it `txt_setup_agent_on_device_not_yet`
  reads `mobile.on_device_not_yet`, "Needs more testing. Coming soon. For now, use your own API key
  with a provider (BYOK)."
* **It is the last answer, after "Another provider", and looks closed** (Eric, 2026-12-26, after setting up a
  real iPhone: "Move that to be the last option instead of the first obviously"). First on the list, on a card
  like the others and with "A small model runs here. Private and free, but slower." under it, it was taken for
  a real choice. So while it is closed its own line (`__cost.on_device`) is not drawn, it has no ring to pick
  and no raised card, its words are muted, and the reason stands under it. Open again, it is still the last,
  with its line. The LLM settings keep the same order (CSD-021).
* **On every device that runs a model**, the capability check included: the device's fact
  (`device.on_device`) still says which keyless answer is drawn; the ruling says it cannot be taken.
  In the model it is `on_device_enabled: "false"`, so `provider` never keeps `on_device`
  (`on_device_open`), exactly as it lets go of an answer the device does not offer. The value stays,
  so re-opening is that one line and the code's `ON_DEVICE_INFERENCE_ENABLED` (`SetupRequest.kt`).
* **A phone's first run therefore offers only providers with a key**, and hosted AI where this card
  already allows it (`agent_mode`, a provider sign-in): the "no key needed" first answer is gone on
  phones. A server the person runs is still a chip under "Another provider". A desktop has no such answer:
  its first is `local`, a server the person runs, which is not the model on this device.
* **Nobody can newly pick it; nobody already on it is switched off.** First run sets nothing up
  for an install that has an agent, so the install already running the on-device model meets the
  ruling on the LLM settings screen (CSD-021), where its agent keeps that provider and the screen
  says why it is closed.

### 2.4 Old tags

The screens were rebuilt, so the old tags (`age_band_*`, `trace_consent_*`, `opt_run_with_ai`,
`btn_next`, `input_fedid_label`, `setup_step_indicators` and the rest of CSD-082's and CSD-083's
`was:` lists) are gone from the Kotlin, and the flows under `testing/flows/drafts/` that drive them
do not run. The `was:` entries above name the bare root a part is drawn with (`opt_setup_you_age`
for a Choice whose answers are `opt_setup_you_age.<answer>`), not an older name.

### 2.5 Under 18: the refusal, what it rests on, and what is open

**The rule.** CC 3.2: a binding whose owner a row on record places in a minor band counts for
nothing; an owner with no band on record counts. Eric's ruling of 2026-12-11 (CIRISClient#357): there
is no support for minors today, so first run for a person in a minor band is a refusal, and the
steward-request offer on that path goes. It is drawn where ownership of a node or an agent begins:
here, with and without Your agent (the with-AI setup is where a person becomes an agent's steward,
and this refusal covers it); at Apply (CSD-147, which does not start); and at claim by code
(CSD-085). The third answer, "Prefer not to say", is removed by the same day's ruling: it wrote no
row, and CIRISConstitution reads its removal as consistent with the text.

**A device added to a CIRIS ID** (CIRISClient#684). The row is about the person, so it holds on this
device too, and it is read, not asked again (`GET /v1/self/age`, which answers only the person's own
session). Two checks stand on it:

* the person's other device reads it before it sends the approval, and under 18 sends none and says
  why (CSD-094): this device is not bound;
* an older app on that device approves all the same, so this device reads the band as soon as it has
  the person's session, and again each second for at most 20 s while it has none on record: the row
  comes over the mesh a moment after the join. Under 18, Apply keeps no session, writes nothing more and sets up no AI
  assistant, and says that the person responsible for a device has to be an adult and that this one
  is to be removed in My devices on the other (CSD-147 §2.2).

No age on record in that time, and a read that got no answer, say nothing against the person (CC 3.2:
an owner with no band on record counts). A device that gets no session at the join cannot ask, and one
that the row reaches later doesn't ask again, so there the first check is the only one. The server holds no such rule itself: 0.7.8 reads no age at the join
or at the claim.

**What the refusal is.** `ownership_result = adult_required`, set by the app as the answer is given
(`refuse_minor`), with nothing asked of the node. While it stands the sign-in, the held browser
sign-in, the form and "Already use CIRIS on another device?" are absent, so no act of this card that
reaches the node can be pressed; Next stays (`you_next_refused`); Apply does not start (CSD-147
`review_refused`, and the runner's own check). **It fires only for the answer "Under 18" given on
this screen**, and each time it is given. A person with no answer is never shown it: Next marks the
question, as for any missing answer.

**Answering again, in place** (Eric, 2026-12-11). The age question stays drawn above the refusal.
Choosing "18 or older" lets go of the refusal and first run goes on; choosing "Under 18" again
refuses again. Nothing is signed, sent or kept for an under-18 answer, so the next answer is simply
the answer. **No flag is kept on the device**: a relaunch opens first run and asks the question
afresh, with nothing preselected.

**Help.** The refusal carries the link to the documentation (`you_refused_help`) and not the issue
tracker, which is no place to send a child. CC 3.4.13 Q4 makes the help and report channel a floor
for a minor who is a user; the refusal creates no user, so the floor does not reach this card
(Eric's ruling, 2026-12-11, recorded as his: CIRISConstitution's reading had been that the channel
belongs on the refusal).

**What the device is left with.** Nothing made, claimed, signed or sent: no CIRIS ID, no claim, no
session, **no age row** (no minor row is ever signed here), no stored flag, and the node still has
no owner. The answer is held in memory like every other answer of the wizard and is gone when the
app closes. A provider sign-in made before the answer stays held on this device for the run and is
used only if the answer changes (a held browser sign-in stays on the node until it lapses, having
created nothing).

**The words are the app's own** (`mobile.adult_steward_refused_title`,
`mobile.setup_you_minor_refused_body`). CIRISConstitution has
not named this refusal (CIRISConstitution#249); `minor_appointment_void` is a duty's and is not used.

**The model as pinned** (`packaging/model`). `age.assurance none` sits under `MeshLife.tla:Minors`;
CIRISConstitution's reading (2026-12-11) is that this models the community-scope treatment only (CC
3.4.13, fail-secure) and does not make a person with no row a recorded minor. The claim
(`node.claim`, `self:delegates_to authorize`) carries no age guard in the pin, so this card refuses
more than the pinned model does, and contradicts no pinned transition.

**A person who finished first run with "Prefer not to say" before this revision.** Nothing was
kept for that answer: no band was sent (a decline wrote no row), no claim was made (it was skipped),
and the answer itself lived only in the wizard's memory. Their node still has no owner, so the app
opens first run again and asks the two-answer question. No stored value names the removed answer,
so nothing has to be migrated.

**Open, and who decides.**

| question | who decides |
|---|---|
| The refusal's name, and which act carries it | the CIRISConstitution owner (CIRISConstitution#249) |
| What happens to an existing binding when its owner's band later changes | the CIRISConstitution owner. This card draws nothing for it |

### 2.6 The owner sets up the assistant alone (CIRISClient#743)

A device can have an owner and no assistant: it was set up without one, or its settings were cleared to set it up
again (CSD-022). Its signed-in owner then gets this wizard with two steps, Your agent and Review:

* Your agent asks which AI it uses, about traces, and what it can use. "Set up an AI assistant now" isn't drawn: that is
  what the person pressed. CIRIS hosted AI isn't offered there, because it is paid with a sign-in with Apple or Google made
  on this step, and none is made; the line that says so is drawn.
* Back on the first step leads to where the person came from, with nothing sent.
* Review lists the assistant's lines, and one sentence says that the CIRIS ID, the sign-in and the privacy choices stay as
  they are.
* Apply sends the assistant's setup (`POST /v1/setup/complete`), after scoring and the capture switch where the person said
  yes to them. No CIRIS ID, no claim, no question about the owner, no age and no sign-in.
* After no answer the assistant is asked whether it still waits for its setup (`cognitive_state` in
  `GET /v1/system/health`): `GET /v1/setup/status` is about the device there, which is set up.

The base link's approval is not part of it: a later owner session looks for it once (CSD-147). The model does not follow
this way in (gap `owner-steps-not-modelled`); `AssistantForOwnerTest` holds it.

### 2.7 The place and the free tools

* **The place is one answer and sharing it is another.** Giving a place says nothing about sharing it, and a yes to sharing
  names no place. Review has a line for each (`place`, `share_place`).
* **Both are changed later on Around you**, More's first row (CSD-002, CIRISClient#757), which asks with the same component
  (`WhereAreYou.kt`). Settings has a row that opens it.
* **Only a picked city goes to the assistant**, with its region, country, coordinates and time zone: a typed name could be
  any of several cities. No log carries what is typed, found or picked.
* **The free tools are a list, never fixed rows.** `GET /v1/setup/free-tools`, open during setup and after it, without a
  sign-in, gives per tool an `id` (the adapter that goes into `enabled_adapters`), `default_on`, `asks` (the services, by
  name) and `sends` (`place_rough`, `place_exact`, `question` or `nothing`). Stated by the Agent session 2026-12-28, not
  observed on a released assistant (open below). It is read when Private opens with an assistant on this device, and when
  Your agent opens with Yes.

  | answered | drawn |
  |---|---|
  | a list | the tools this app has a name for (`weather`, `navigation`, `web_search`), each starting where `default_on` says; web search only with CIRIS hosted AI, and off with a provider of the person's own (Eric, 2026-12-31: "web search is only on by default if they are using CIRIS provided services"). Another id is not drawn and not sent |
  | `404`: every assistant released today | `weather`, on, asks NOAA and Open-Meteo, sends the rough place; `navigation`, off, asks OpenStreetMap, sends the exact place; no web search |
  | anything else, or a body that can't be read | the same two, both off, under a line that says the list could not be read. "On" is never guessed. The next visit to the step reads again |

* **The words name nobody.** The services come from the list, one line each, at most 6 of at most 40 characters, so a tool that
  asks others needs no new words in 29 languages. An empty `asks` that sends `nothing` reads "Asks nobody." A `sends` this app
  doesn't know keeps the names, makes no claim about what is sent, and starts off.
* **Only a tool that is drawn and on is sent.** The assistant's list of features may name the same adapters: they are never
  drawn there as well, and never sent from there. Without an assistant none is sent.
* **Directions starts off in the built-in list**, because today's assistant asks OpenStreetMap's public server, whose limit of
  one request a second is shared by everybody who uses CIRIS, and it can't yet be given another address, keep answers or show
  who made the map. An assistant that asks other services, or CIRIS's own, says so in its list, and nothing here changes.
* **Next, not built here:** the same switches after setup. Pending (CIRISAgent, `free-tools/1`; stated by the Agent session
  2026-12-29, in no released assistant), and gated on the answer, never on a version. On is `POST /v1/system/adapters/{id}`
  with `{"config": {"adapter_type": "{id}", "enabled": true}, "auto_start": true, "persist": true}`, `persist` beside
  `config` and not in it. Off is `DELETE /v1/system/adapters/{adapter_id}`, the id read from `GET /v1/system/adapters` by its
  `adapter_type`, because it changes with a restart (`weather_bootstrap`, then `weather` or `weather_<8 hex>`).
* **No switch for what is always on:** reminders, timers and reading a web page.

**Open, and who decides.** The list of free tools: the Agent session (CIRISAgent). It stays open until a released assistant has
answered it as stated above.

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| which providers the node offers, and which it holds a browser sign-in for (`web_hold`) | `GET /v1/auth/signin-state` | CIRISServer | live; `web_hold` from 0.6.8 (CIRISServer#980) |
| the held browser sign-in | `GET /v1/auth/oauth/{provider}/login?app_nonce=…&intent=hold`, then `GET /v1/auth/oauth/handoff?app_nonce=…` | CIRISServer `src/auth/oauth.rs` | 0.6.8, loopback only; creates nothing until Apply |
| the privacy options | `GET /v1/setup/options` | CIRISServer `src/setup_options.rs` | live; the contract is CSD-088 §3.1 |
| what sharing traces grants, in the node's words | `GET /v1/setup/consent-disclosure` | CIRISServer `src/auth/bootstrap.rs`; CIRISAgent `routes/setup/providers.py` on a with-agent install | live |
| what the assistant can use | `GET /v1/setup/adapters`, `GET /v1/setup/tool-disclosure` | CIRISAgent | live |
| a city by its name, for "Where are you?" | `GET /v1/setup/location-search?q=&limit=10` | CIRISAgent `routes/setup/location.py` | live, offline (its own list of cities of 15,000 people and more); asked after a 300 ms pause, from two letters on, and only with an assistant. A node serves none: CIRISDepot#6 plans the place service that will |
| the assistant's free tools, for the switches on Your agent (§2.7) | `GET /v1/setup/free-tools` | CIRISAgent | stated by the Agent session 2026-12-28, not observed on a released assistant; `404` on every one released today, and then the built-in list |
| sharing a rough location with local communities | none | CIRISServer | not served: CIRISServer#852 |
| test the assistant's provider: what Next asks before it goes on | `POST /v1/setup/validate-llm` | CIRISAgent | live. `reason`, `detail`, `host` and the bound (10 s hosted, 30 s a server the person runs, no retries) are the contract agreed in CIRISClient#600; an agent without `reason` is read by `valid` and `error` alone |
| the provider's models, after a valid key or a refused blank model | `POST /v1/setup/list-models` | CIRISAgent | live; `source` says whether the list is the provider's own |
| whether this device runs a model itself (`device.on_device`) | no route: the platform (`onDeviceModelOffered`); reported to a runner on the test server's `GET /state` as `onDeviceModel` | CIRISClient | live: true on Android and iOS, false elsewhere |
| whether the model on this device may be picked | no route: `ON_DEVICE_INFERENCE_ENABLED` (`SetupRequest.kt`), the card's `on_device_enabled` | CIRISClient (the owner's ruling, 2026-12-13) | `false` everywhere: drawn disabled with `mobile.on_device_not_yet` (§2.3.1) |
| everything Apply sends | CSD-147 §3 | | |

### 3.1 Every route this screen calls (generated)

<!-- generated: python3 packaging/check_csd_routes.py --print CSD-083 (screen Setup; heuristic) -->
| value | endpoint | owner | state |
|---|---|---|---|
| `getCredits` | `GET /v1/api/billing/credits` | CIRISAgent (front door) | called — `viewmodels/BillingViewModel.kt:239` |
| `getSigninState` | `GET /v1/auth/signin-state` | CIRISServer | called — `viewmodels/SetupNode.kt:138` |
| `getSetupAdapters` | `GET /v1/setup/adapters` | CIRISAgent (front door) | called — `ui/screens/SetupScreen.kt:47` |
| `getConsentDisclosure` | `GET /v1/setup/consent-disclosure` | CIRISAgent (front door) | called — `ui/screens/SetupScreen.kt:39` |
| `listModels` | `POST /v1/setup/list-models` | CIRISAgent (front door) | called — `ui/screens/SetupScreen.kt:51` |
| `setupOptionsRead`, `read` | `GET /v1/setup/options` | CIRISServer | called — `api/SetupOptionsApi.kt:27` |
| `getOwnedNodes` | `GET /v1/setup/owned-nodes` | CIRISServer | called — `viewmodels/NodeSwitcherViewModel.kt:165` |
| `getSetupToolDisclosure` | `GET /v1/setup/tool-disclosure` | CIRISAgent (front door) | called — `ui/screens/SetupScreen.kt:49` |
| `validateLlmConfiguration` | `POST /v1/setup/validate-llm` | CIRISAgent (front door) | called — `ui/screens/SetupScreen.kt:50` |
| `listAdapters` | `GET /v1/system/adapters` | CIRISAgent (front door) | called — `viewmodels/AdaptersViewModel.kt:219` |

## 4. QA

Read from source, not observed on a node: every `via:` and branch above. Driven from the model by the
card runner: `python3 -m testing.gate.first_run plan new_id --mode node`, `plan new_id_with_agent
--mode agent` give the traces a run drives. (the under-18 refusal stays in the wizard and is no destination of the chain, so the runner has no plan for it; no run drives it on a node yet, and it is covered by `SetupWizardTest` and `SetupScreensTest`); each step a person takes is a tag
the screens draw (`SetupTags`, and the parts' derived tags for Next and Back). The with-AI destination takes the
provider the device can take with the fewest answers: a desktop's plan picks `agent_provider.local`, types no key, and
the address and model fields are drawn. Next now asks `test` and goes on only on `valid` (CIRISClient#600), and the
planner assumes that answer (`first_run.yaml` `node: CSD-083: test`). Next waits for a model too, so every with-AI
plan types the leg's `model` text into `input_setup_agent_model` before Next (the leg gives it: `mock-model` under the
mock); a plan with no model text has no plan (`testing/test_csd083_on_device_provider.py`); a leg whose agent answers otherwise stops at the
step and says which reason. So a with-AI leg needs a check that passes: a server running at that address, or an agent
whose `--mock-llm` answers the check as it answers the completion; a phone's, told `--answers device.on_device=true`, never picks the closed
`agent_provider.on_device` (§2.3.1) and picks `agent_provider.other_provider`, typing the run's `api_key`, `base_url` and
`model` texts (a with-AI leg always has them: its secret, or `api_key=mock` and an address no request reaches on a mock
leg, where the host's `--mock-llm` agent answers whatever the wizard wrote); with no key or no address text a phone has no
plan (`testing/test_csd083_on_device_provider.py`). A run whose model names a provider (`openrouter:<id>`) takes
"Another provider" on every device: the host's `facts` part answers `provider = other_provider` from the run's model
(HARNESS_MODEL), and a provider the form cannot reach (anthropic, google) fails before any step, by name. A run is told which
device it drives; the runner does not yet read it from the app (`first_run.yaml`, `node: CSD-083: device`). The view model is
covered by `SetupWizardTest`, the screens by `SetupScreensTest` and `SetupPreviewTest`; the cases each
covers are named with `csd-case:`, and the rest are in `packaging/csd5/uncovered_cases_baseline.json`.
What a pass does not say: anything about the Kotlin beyond the tags, and nothing observed on a node.
