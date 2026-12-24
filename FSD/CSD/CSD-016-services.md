# CSD-016 — Services (what the AI assistant is running, under This AI assistant)

**CSD**: CSD-016 · **Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`, §2.1) · **Origin**: the Locked Spec, wave 1
**Flow**: unwritten — the tags below are the contract the flow will drive

```yaml csd:stage
stage: building
owner: CIRISClient
```

## 1. Mission (why)

**The owner can see which of the AI assistant's services are up, which are
failing, and — when the answer cannot be had — that the answer could not be
had.** Serves CC 3.4.5's self-report discipline: *a node's running
configuration is a self-report; a third-party assertion of what you are running
is a rumour.* The client is a third party to the AI assistant it reads, so
everything on this screen must be traceable to a read, and a value the client
invented is the rumour that rule names.

The falsifiable claim: **every value on this screen was read from the AI
assistant.** The mapper no longer supplies constants: `getServices` keeps each
service's `name` and `healthy`, grouped by its `type`, and leaves priority,
priority group, strategy, breaker state and capabilities empty
(`CIRISApiClient.kt:14161-14171`), so an opened row says they are not reported
(`mobile.services_details_not_reported`). The handler section is never drawn
(`handlers = emptyMap()`, `:14176-14181`). Two places still break the claim:
the overview's fourth figure is a verdict this device computes, with thresholds
of its own (`ServicesViewModel.kt:249-254`), under the label "All systems
operational" whatever it says (gap `overview-verdict-invented`); and a type the
AI assistant could not place is drawn as "Adapter Services" (gap
`unknown-type-named-adapters`). One more draws a read value in the wrong words:
`healthy` is drawn as Online or Offline (gap `health-drawn-as-online-offline`).

**This is the AI assistant's screen, and a device with no AI assistant does not
list it** (§2). The reading this card had before, that Services was "a node-infra
keeper" offered on a bare node, where its read 404ed and the screen said "No
Services Found", is gone: a 404 draws `services_not_on_this_node`.

## 2. Surface (what)

```yaml csd:surface
surface: services
screen: Services
```

`nav_map` derives `destination_more -> nav_more_agent -> nav_epistemic_services`
under the destinations shell (CSD-149 §2.11, the row "More: the agent", whose
label is "This AI assistant", `nav.instrument.this_agent`). The shell's entry
lists it only where an AI assistant is attached: every card of
`ShellEntry.MORE_AGENT` is agent-only (`cards(hasAgent)`, `ShellDestination.kt`). The comment above `NavSurface.Services` still calls it "a node-infra
keeper" (`ui/nav/EpistemicNav.kt:72`); that is stale.

```yaml csd:shows
registry_sha256: 462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0
fields:
  - ceg: health:liveness:{version}
    bind: {version: v1}
    use: display-only
    type: bool
    example: true
    renders: "the chip on each service's row, from the answer's `healthy`: Healthy or Unhealthy (mobile.services_healthy, mobile.services_unhealthy). Drawn today as Online / Offline (gap health-drawn-as-online-offline)"
    tag: "proposed:chip_services_health"
  - ceg: x_private:service_name
    use: display-only
    type: string
    example: "MemoryService"
    renders: "the row's title under its type's card: the `name` the AI assistant sent, made readable by DisplayNames (MemoryService is drawn Memory), in English in every language"
    tag: "proposed:row_services_service"
  - ceg: x_private:service_type
    use: display-only
    type: string
    example: "graph"
    renders: "a type's card and its title: the services are grouped by the `type` the AI assistant sent (`getServices`, CIRISApiClient.kt:14161). The title is an English label written in DisplayNames ('Graph Services'), and `unknown` is drawn as 'Adapter Services' (gap unknown-type-named-adapters)"
    tag: "proposed:card_services_group"
  - ceg: x_private:total_services
    use: display-only
    type: int
    example: 22
    renders: "the overview's first count (stat_services_total), labelled All: how many services the answer listed, which is the answer's own total_services (services.py:116)"
    tag: "proposed:stat_services_total"
  - ceg: x_private:healthy_service_count
    use: display-only
    type: int
    example: 20
    renders: "the overview's healthy count (stat_services_healthy): the listed services whose `healthy` is true, which is the answer's own healthy_services (services.py:117). Labelled Online today (gap health-drawn-as-online-offline)"
    tag: "proposed:stat_services_healthy"
  - ceg: x_private:unhealthy_service_count
    use: display-only
    type: int
    example: 2
    renders: "the overview's unhealthy count (stat_services_unhealthy): the listed services whose `healthy` is false. The answer has no member of its own for it. Labelled Offline today"
    tag: "proposed:stat_services_unhealthy"
  - ceg: x_private:circuit_breaker_state
    use: display-only
    type: "enum[closed,open,half_open]"
    example: "closed"
    renders: "NOT DRAWN. `GET /v1/system/services` carries no breaker state (schemas.py:240-258); an opened row says so (txt_services_details, mobile.services_details_not_reported). The agent reports one per service on GET /v1/system/services/health, which this screen does not call (section 3)"
    tag: "proposed:txt_services_details"
  - ceg: config:{scope}
    bind: {scope: runtime}
    use: display-only
    type: unconfirmed
    example: "unconfirmed"
    renders: "PRIORITY, PRIORITY GROUP, STRATEGY, CAPABILITIES — NOT DRAWN: the route carries none of them, and an opened row says so (txt_services_details). The constants the mapper used to put in their place (NORMAL, 0, FALLBACK, none) are gone"
    tag: "proposed:txt_services_details"
    blocked_by: CIRISAgent#1208
```

**`config:{scope}` is reserved and `display-only` here on purpose.** CC 3.4.5
makes `config:{scope}` self-or-owner, so the client may render it and may never
emit it. It stays `unconfirmed` because no route this screen calls carries it,
and whether `GET /v1/system/services/selection-logic` carries per-service values
or only the policy was not settled for this card (§3). The node's own substrate
health is not this screen's: it is CSD-025's (This device › System), read from
the node's `GET /v1/system/health`.

```yaml csd:states
populated: {tag: "proposed:state_services_list__populated", renders: "the overview's three counts, then one card per type the AI assistant sent, a row per service with its health chip. Nothing marks this state today: services_list is the scroll list of the whole page (gap list-state-not-said)"}
empty:     {tag: services_empty, renders: "'No Services Found' (mobile.services_no_services), under the overview's zeros: a 200 whose list is empty. A v3.0.13 agent answers so also when it could not read its own registry (section 3), and the screen cannot tell the two apart"}
loading:   {tag: services_loading, renders: "a spinner in place of the page. Drawn today only while a press of Refresh is out and nothing was read or failed before it: the first read of a visit draws an empty page, and a refresh keeps the last answer drawn (gap loading-not-drawn)"}
error:     {tag: services_error, renders: "'Couldn't read this' and its second line (mobile.state_read_failed, mobile.state_read_failed_body), from ReadFailureBlock: no answer, a 5xx, the node's 502, or a body that does not decode. Under them, in muted type, the failure's own English text ('API error: HTTP 502'), which the shared StateBlock draws for every read failure (StateBlock.kt:159-160)"}
not_on_this_node: {tag: services_not_on_this_node, renders: "'This device doesn't list AI assistant services.' (mobile.services_not_on_this_node): a bare 404, from a node with no AI assistant or a brain that does not serve the route"}
refused:   {tag: "proposed:state_services_list__refused", renders: "the AI assistant answered no: the owner's stop (notice.stop.text), a 401 (auth.not_signed_in when no session was sent, auth.session_expired when one was and the node refused it too; one the node still holds live has no sentence yet), or its rate limiter's 429 (a sentence the bundle does not hold yet). Not built: each is drawn today as the error block (gap refusals-drawn-as-failed)"}
idle:      {tag: "proposed:state_services_list__idle", renders: "before the screen's first ask. The read is asked as the screen opens, so nothing rests here"}
```

`empty` and `error` are drawn differently, and the difference is reachable: a
read that fails draws `services_error`, a 404 draws `services_not_on_this_node`,
and the empty card waits for a read that succeeded. What is still drawn as
something else is declared in §2.2.

### 2.1 The screen as a function of its inputs (CSD/5)

One read, one block. The screen asks `GET /v1/system/services` when it opens and
every 10 s while it is drawn, and Refresh asks it again. What the answer can be
is the agent's, at CIRISAgent v3.0.13, and the host's, at CIRISServer v0.7.5;
the comments in `csd:inputs` cite both.

**The screen does not read `mode`.** The shell offers it only where the app's
probed mode says an AI assistant is attached (`hasAgent`, §2), and the code asks
the same read whatever the mode is. A device with no AI assistant reaches the
screen only some other way (the test server's `/navigate`, or a mode that
changed while the screen was open), and there the node has nothing to pass the
read to and answers a bare 404: the `not_here` answer. So the install with no AI
assistant is in the model as that answer, not as a context. (A `where:` cannot
tie an answer to a context value: the gate works out each read's possible
answers once, from the card's starting values, so a clause such as `mode = agent
or services.answer = not_here` leaves only the answers of the first mode.)

```yaml csd:inputs
local:
  # A service's row is open (ServicesViewModel._expandedServiceIds, the app's, so a row opened on one visit is open on
  # the next). The model checks one row (CSD5 section 6, item 3).
  expanded: {type: bool}
reads:
  # GET /v1/system/services (CIRISAgent v3.0.13, routes/system/services.py:77; require_observer, the lowest role, so
  # any signed-in session). The app sends it to the node, which passes every route it does not serve to its AI
  # assistant (CIRISServer v0.7.5, src/compose.rs:1612-1626).
  #   listed: 200 {data: {services: [{name, type, healthy, available, uptime_seconds, metrics}], total_services,
  #     healthy_services, timestamp}} (services.py:113-120; routes/system/schemas.py:240-270). The agent also answers so,
  #     with an empty list, when it has no runtime control service or reading its registry throws (services.py:89-97,
  #     :121-127): an empty list cannot say which.
  #   refused: 423 {detail: {kind: stopped_by_owner, message, since}}, the owner's stop, to a caller with a valid
  #     session (middleware/held_allowlist.py:68-81; the route is not on the allowlist, :31). `kind` is the id.
  #   declined: 401 {detail: "Missing authorization header" | "Invalid authorization format" | "Invalid session
  #     token"} (dependencies/auth.py:169-185, :338), when the client's session gate lets it stand (SessionGate.kt). A
  #     sentence and no id, so it is not named `refused` and nothing is keyed on it. The 403 of require_observer cannot
  #     be reached: every role is at least OBSERVER.
  #   limited: 429 {detail: "Too many requests. Please wait N seconds...", error: rate_limit_exceeded, retry_after}, the
  #     agent's rate limiter (middleware/rate_limiter.py:300-316). Its id is `error`; the read is asked again.
  #   not_here: a bare 404. A node with no AI assistant mounts no fallback, so the path is no route there
  #     (src/compose.rs:1619-1626), and a brain that does not serve it is answered 404 "no such route on this node or
  #     its brain" (src/proxy.rs:126-129). Neither carries an id.
  # Any other status is `failed`: a 5xx (the agent's 503 "Identity verification unavailable" when the node could not
  # judge the session, dependencies/auth.py:440-444), the node's 502 when its AI assistant does not answer
  # (src/proxy.rs:281-284), as are a timeout and a body that does not decode.
  services:
    via: {verb: GET, path: /v1/system/services}
    of: []
    carries:
      answer: {type: enum, values: [listed, refused, declined, limited, not_here], keyed_on: kind, served_by: agent}
      # The answer lists at least one service.
      rows: {type: bool, facet: data}
    where:
      # Rows come with a 200 only (services.py:113-120).
      - "services.answer = listed or not services.rows"
defs:
  listed:   "services = ok and services.answer = listed"
  has_rows: "services = ok and services.answer = listed and services.rows"
```

```yaml csd:view
kotlin:
  - client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ServicesScreen.kt
instances:
  # The page: the scroll list that holds everything below (ServicesScreen.kt:126-135).
  - {id: page, primitive: CardShell, was: services_list}
  # The list's one block. `refused` is the AI assistant's no: the owner's stop (keyed on detail.kind), a 401, or the
  # rate limiter's 429; each draws its own sentence (section 2, csd:states).
  - id: list
    primitive: StateBlock
    of: services
    states:
      idle:             "services = idle"
      loading:          "services = pending"
      error:            "services = failed"
      refused:          "services = ok and services.answer in [refused, declined, limited]"
      not_on_this_node: "services = ok and services.answer = not_here"
      empty:            "listed and not services.rows"
      populated:        has_rows
    was:
      loading: services_loading
      error: services_error
      not_on_this_node: services_not_on_this_node
      empty: services_empty
  # The overview: three counts of what the answer listed, drawn for any answer that is a list, an empty one included.
  - {id: overview, primitive: CardShell, of: services, present: listed}
  - {id: total, primitive: Metric, of: services, present: listed, shown: listed}
  - {id: healthy, primitive: Metric, of: services, present: listed, shown: listed}
  - {id: unhealthy, primitive: Metric, of: services, present: listed, shown: listed}
  # One card per type the answer names, with the number of services under it.
  - {id: group, primitive: CardShell, of: services, per: service_type, present: has_rows}
  - {id: providers, primitive: Metric, of: services, per: service_type, present: has_rows, shown: has_rows}
  # One row per service, its health, and what an opened row says.
  - {id: service, primitive: ItemRow, of: services, per: service, present: has_rows}
  - {id: health, primitive: Chip, of: services, per: service, present: has_rows}
  - {id: details, primitive: FieldRow, of: services, per: service, present: "has_rows and expanded", was: services_details_not_reported}
```

```yaml csd:acts
acts:
  # Not a press: the screen asks when it opens (CIRISApp.kt, Screen.Services -> startPolling, whose first cycle asks
  # at once).
  - {id: entry, present: "services = idle", effect: [{ask: services}]}
  # Not a press: every 10 s while the screen is drawn (POLL_INTERVAL_MS) the read is asked again.
  - {id: poll, present: "services in [ok, failed]", effect: [{ask: services}]}
  # The top bar's refresh. Disabled while the read is out, and it says why.
  - {id: refresh, enabled: "services != pending", reason: mobile.state_loading, effect: [{ask: services}]}
  # A row's tap opens or closes it.
  - {id: toggle, per: service, present: has_rows, effect: [{toggle: expanded}]}
```

**Reading the blocks.** Nothing on this screen writes: it reads one route and
draws what came back. The overview is drawn for any answer that is a list, so
an empty list shows three zeros, which are what the agent said, above "No
Services Found". A type's card, a row and its chip need a list with something
in it. A row opened stays open across reads and visits, as the view model keeps
it. While the read is out nothing of an earlier answer is drawn: the block is
loading, and Refresh is disabled with the reason. The 10 s read is modelled as
the same ask, and the model's ask drops the answer first. The code keeps the
last answer drawn while a timed read is out, which is right for a timed read
and which the model cannot say yet (gap `poll-keeps-answer`).

`refused` is one state for three answers, each with its own sentence. The
owner's stop is keyed on the 423's `detail.kind`. A 401 has no id, so what the
screen says follows from whether this device sent a session: `auth.not_signed_in`
when it sent none, `auth.session_expired` when it sent one the node refused too.
By then the client's session gate has put the session to the node
(`SessionGate.kt`, `exchangeFor`): when the node refuses it, the gate trades the
kept remember token for a new session and sends the read once more, and when
that token is dead the sign-in shows. A 401 for a session the node still holds
live, which the gate lets stand, has no sentence in the bundle. The 429
carries `error: rate_limit_exceeded` and a `Retry-After`, and the client's own
pacing holds the next timed read until that pause is over, for up to a minute
(`AgentRateGovernor.kt`, `UNCLASSIFIED_MAX_WAIT_MS`: the poll is not marked as
background traffic). It has no sentence either. A 5xx, the node's 502 and a
timeout are `error`, never a refusal.

**The back arrow is a draft.** The fence below is not checked by the gate, which
reads only the `id:` it names.

```yaml csd5-draft
acts:
  # ServicesScreen.kt:75-94: the arrow is ScreenTopBar's navigationIcon, on a window that is not compact. Inside the
  # shell ScreenTopBar draws no navigationIcon (ui/shell/ScreenTopBar.kt:84-106), and this screen is drawn only inside
  # the shell (CIRISApp.kt:6503-6507, :6556-6560; only Startup, Login, MeshUpgraded, Setup and ServerConnection are
  # drawn without it, `showSidebar`, :2590-2594), so the arrow is never drawn. The shell's own back leaves.
  - {id: back, effect: [{leave: true}]}
```

*Why it is a draft.* `btn_services_back` is in the Kotlin, so the model must
account for it, and it is drawn in no state a person can reach: as a gated act
it would be an instance that is never present. *Whose the mismatch is.* The
client's: the arrow is code that cannot run. *What moves it.* Nothing moves it
into the gated blocks. Deleting the arrow from `ServicesScreen.kt` deletes this
fence with it.

### 2.2 Where the code is behind the card

Each entry is a place where the Kotlin does something other than what §2 and
§2.1 say, with a pattern that holds while it is so. `check_csd_code_gaps.py`
fails when an entry's pattern stops holding, so closing a gap means deleting its
entry in the same commit.

```yaml csd:code_gaps
- id: list-state-not-said
  card: 'the list is in exactly one state and says which (state_services_list, whose value is the state): idle before the first ask, loading while a read is out, then error, refused, not_on_this_node, empty or populated'
  code: 'no tag carries the list''s state: services_list is the scroll list of the whole page (card_services_page here), drawn in every state but the spinner, with no value, so a page that lists services, and the empty page before the first answer, have no tag of their own'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ServicesScreen.kt
  open_until: '"state_services_list"'
- id: loading-not-drawn
  card: 'while a read the screen or the person asked is out the block is loading, and nothing of an earlier answer or failure is drawn as the answer (CSD/5 L3)'
  code: 'the spinner (services_loading) is drawn only while isLoading is set and nothing was read or failed before, and only a press of Refresh sets isLoading: the first read of the first visit draws an empty page under the top bar, and a refresh keeps the last list, or the last failure, drawn until it lands, with nothing but a greyed Refresh to say a read is out'
  issue: 'CIRISClient#704'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ServicesScreen.kt
  open_while: 'if \(isLoading && !servicesData\.hasReading && servicesData\.readFailure == null\)'
- id: poll-keeps-answer
  card: 'the 10 s read is an `ask`, and the model''s `ask` drops the old answer first (CSD/5 L3): as modelled the list goes and the block is loading on every timed read'
  code: 'startPolling asks every POLL_INTERVAL_MS (10 s) and keeps the last list, or the last failure, drawn while the read is out; the answer replaces it, so a timed read that fails draws the error block and one that succeeds draws the list again, and Refresh stays enabled while a timed read is out. The code is right for a timed read; the model cannot say so (CSD5 section 6, as CSD-005 and CSD-084 have it)'
  issue: 'CIRISClient#735'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ServicesViewModel.kt
  open_while: 'pace\.pause\(POLL_INTERVAL_MS\)'
  blocked_on: 'CIRISConstitution: a timed read that keeps its answer cannot be written in CSD/5 yet'
- id: answer-outlives-visit
  card: 'each time the screen opens it has asked nothing yet, and draws no list and no failure until the read of this visit answers (`services = idle`, then `pending`)'
  code: 'the view model is the app''s (CIRISApp.kt, `viewModel { ServicesViewModel(apiClient) }`) and leaving the screen only stops the poll, so the screen opening again draws the last visit''s list, or its failure, as the answer until the first read of this visit lands'
  issue: 'CIRISClient#701'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels/ServicesViewModel.kt
  open_until: '_servicesData\.value = ServicesData\(\)'
- id: refusals-drawn-as-failed
  card: 'the AI assistant''s no is the list''s refused state, each with its own sentence: the owner''s stop (423, detail.kind stopped_by_owner) with notice.stop.text; a 401 with auth.not_signed_in when the read carried no session and auth.session_expired when it carried one; the rate limiter''s 429 (error: rate_limit_exceeded) with a sentence the bundle does not hold yet'
  code: 'getServices throws on every status but 2xx with the status alone in the message and never reads the body, so each of them is drawn as a read that failed: "Couldn''t read this", with "API error: HTTP 423" (or 401, or 429) under it'
  issue: 'CIRISClient#699'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt
  open_while: 'getServicesStatusV1SystemServicesGet\(authHeader\(\)\)\s*logDebug\(method, "Response: status=\$\{response\.status\}"\)\s*if \(!response\.success\) \{\s*logError\(method, "API returned non-success status: \$\{response\.status\}"\)\s*throw RuntimeException\("API error: HTTP \$\{response\.status\}"\)'
- id: overview-verdict-invented
  card: 'the overview draws the three counts of what the AI assistant listed (stat_services_total, stat_services_healthy, stat_services_unhealthy) and no verdict of this device''s own (CC 3.4.5)'
  code: 'ServiceHealthOverviewCard draws a fourth figure, the view model''s overallHealth upper-cased: HEALTHY, DEGRADED while fewer than half are unhealthy, CRITICAL otherwise, UNKNOWN for an empty list. The thresholds are this device''s, the word is English in every language, and its label is status.all_operational ("All systems operational") whatever it says. The agent''s own verdict is overall_health on GET /v1/system/services/health, which this screen does not call'
  issue: 'CIRISClient#704'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ServicesScreen.kt
  open_while: 'status\.all_operational'
- id: health-drawn-as-online-offline
  card: 'a service''s health is the AI assistant''s `healthy`, drawn as Healthy or Unhealthy (mobile.services_healthy, mobile.services_unhealthy) on its chip and as the labels of the overview''s two counts'
  code: 'the chip and the overview say Online and Offline (status.online, status.offline), words for whether a thing can be reached, which the route does not say: a service the agent counts unhealthy is still registered'
  issue: 'CIRISClient#704'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ServicesScreen.kt
  open_while: 'status\.offline'
- id: refresh-reason
  card: 'Refresh, disabled while the read is out, says why (mobile.state_loading)'
  code: 'the refresh glyph is disabled while a press of Refresh is out, with no words'
  issue: 'CIRISClient#700'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ServicesScreen.kt
  open_until: 'mobile\.state_loading'
- id: parts-untagged
  card: 'the overview is card_services_overview with stat_services_total, stat_services_healthy and stat_services_unhealthy; a type''s card is card_services_group.<type> with stat_services_providers.<type>; a service is row_services_service.<service> with chip_services_health.<service>, and its tap is btn_services_toggle.<service>'
  code: 'ServiceHealthOverviewCard, ServiceTypeCard and ServiceProviderRow register no tag, and a row''s tap is a bare clickable, so a flow can neither count the services nor open one'
  issue: 'CIRISClient#702'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ServicesScreen.kt
  open_until: '(?s)\A(?=.*card_services_overview)(?=.*stat_services_total)(?=.*stat_services_healthy)(?=.*stat_services_unhealthy)(?=.*card_services_group)(?=.*stat_services_providers)(?=.*row_services_service)(?=.*chip_services_health)(?=.*btn_services_toggle)'
- id: words-built-in-code
  card: 'every word the screen draws or speaks is in the person''s language, from the bundle'
  code: 'a type''s count is English built in code ("1 provider", "3 providers"), the chevron''s spoken label is English ("Collapse", "Expand") though mobile.common_collapse and mobile.common_expand exist, and the opened row''s labels are English literals (Priority, Priority Group, Strategy, Circuit breaker; none is drawn today, as the route sends none of them)'
  issue: 'CIRISClient#704'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ServicesScreen.kt
  open_while: 'provider\$\{if \(providers\.size != 1\) "s" else ""\}|if \(isExpanded\) "Collapse" else "Expand"|DetailRow\(label = "'
- id: unknown-type-named-adapters
  card: 'a type''s card is titled with the type the AI assistant sent; a type it could not place (`unknown`) is drawn as that, and not as a guess'
  code: 'DisplayNames.humanizeCategory draws `unknown` as "Adapter Services", and every type as an English label written in code, in every language; the agent sends `unknown` for a service key it could not place (helpers.py:673, :720, :797), and sends its adapters as `adapter`, which the map does not name'
  issue: 'CIRISClient#704'
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/utils/DisplayNames.kt
  open_while: '"unknown" to "Adapter Services"'
```

**Strings these need that the English bundle does not hold.** The 429's
sentence (the AI assistant is answering too many requests just now, and this is
asked again shortly). A sentence for a 401 on a session the node still holds
live (the AI assistant did not accept this device's session). A word for a type
the AI assistant could not place. A plural-aware count of services under a
type. Strings that exist and fit: `notice.stop.text` for the owner's stop,
`auth.not_signed_in` and `auth.session_expired` for the 401,
`mobile.state_read_failed` and `mobile.state_read_failed_body` for `error`,
`mobile.state_loading` for `loading` and Refresh's reason,
`mobile.services_not_on_this_node` for `not_on_this_node`,
`mobile.services_no_services` for `empty`, `mobile.services_healthy` and
`mobile.services_unhealthy` for a service's health, `mobile.common_collapse` and
`mobile.common_expand` for the chevron. `mobile.services_unavailable`
("Services information is currently unavailable") is in the bundle and drawn
nowhere; it would fit an answer that said the registry could not be read, which
the agent does not send (§3).

## 3. Contracts (who)

| value | endpoint | owner | state |
|---|---|---|---|
| the service list | `GET /v1/system/services` | CIRISAgent (`routes/system/services.py:77`, OBSERVER; v3.0.13) | called: `getServices` (`CIRISApiClient.kt:14142`), from `ServicesViewModel.fetchServicesInternal` (`ServicesViewModel.kt:213`), on open, every 10 s and on Refresh. Reached through the node, which passes it to its AI assistant (CIRISServer v0.7.5, `src/compose.rs:1612-1626`) |
| priority, priority group, strategy | `GET /v1/system/services/selection-logic` — "priority groups, priorities, strategies, and circuit breaker behavior" | CIRISAgent (`routes/system_extensions.py:475`, OBSERVER) | **not called**. Its answer (`ServiceSelectionExplanation`, `schemas/services/core/runtime.py:134-148`) explains the policy: priority groups, strategies, examples; whether it names each service's own priority was not settled for this card, which is why `config:{scope}` stays `unconfirmed` (§2) |
| change a provider's priority / group / strategy | `PUT /v1/system/services/{provider_name}/priority` | CIRISAgent (`routes/system_extensions.py:386`, ADMIN) | **not called**; the screen offers no such control (§6, question 3) |
| handler-specific services | **no route** | — | **missing**; `handlers = emptyMap()` (`getServices`, `CIRISApiClient.kt:14176-14181`), so `HandlerServicesCard` is never drawn |
| real circuit-breaker state, and the agent's own verdict | `GET /v1/system/services/health` — "circuit breaker states, error rates, and recommendations" | CIRISAgent (`routes/system_extensions.py:350`, OBSERVER) | **not called**. Its answer (`ServiceHealthStatus`, `core/runtime.py:123-131`) has `overall_health`, healthy and unhealthy counts, per-service details and recommendations. The list route's own handler reads the same status (`services.py:101`) and keeps only each service's `healthy` |
| reset a circuit breaker | `POST /v1/system/services/circuit-breakers/reset` (all, or one service type) | CIRISAgent (`routes/system_extensions.py:442`, ADMIN) | **not called**. The screen offers no reset (§6, question 3) |
| diagnostics | **no route** | CIRISAgent | **missing**. The screen offers none: re-counting the list already drawn would only restate the unhealthy count |
| the node's own substrate health | `GET /v1/system/health` | CIRISServer (`src/health.rs:614`) | **not called by this screen**; it is CSD-025's |

**What the list route answers, and what the screen draws.** The comments in
`csd:inputs` carry the citations; in short:

| answer | when | the value | drawn today |
|---|---|---|---|
| 200 with services | the agent read its registry | `listed`, with rows | the overview, the types, the rows |
| 200 with an empty list | no service listed, **or** the agent has no runtime control service, **or** reading it threw (`services.py:89-97, 121-127`) | `listed`, no rows | the overview's zeros and "No Services Found" |
| 423 `{detail: {kind: stopped_by_owner, …}}` | the owner's stop stands and the caller has a valid session | `refused` | the error block (gap `refusals-drawn-as-failed`) |
| 401 `{detail: "<sentence>"}` | no session, a malformed header, or a session the node judged invalid | `declined` | the error block |
| 429 `{detail, error: rate_limit_exceeded, retry_after}` | the agent's rate limiter | `limited` | the error block |
| 404, no body or "no such route on this node or its brain" | a node with no AI assistant, or a brain without the route | `not_here` | `services_not_on_this_node` |
| 5xx, the node's 502 `upstream …: …`, a timeout | no answer about the services | `failed` | the error block |

**Which host.** The app sends every route to the node's own address
(`platform/NodeRoutes.kt`). The node serves `/v1/system/services` only by passing
it to the AI assistant folded into it: with one, every route the node does not
serve itself goes to the brain (`src/compose.rs:1612-1626`, the brain fallback
of 0.7.4), and with none there is no fallback and the path is no route. The
node's own `routes.tsv` does not list it. That is why the screen is under This
AI assistant and why a 404 is `not_here`, not a failure.

## 4. Flow (how)

More › This AI assistant › Services, on a device with an AI assistant.

```yaml
expect:
  state: populated
  visible: [btn_services_refresh, "proposed:state_services_list__populated"]
  absent: [btn_services_diagnose, btn_reset_all]
  count: {of: "proposed:row_services_service.*", min: 1}
```

No diagnostics and no breaker reset are offered (§3).

Open a row: `btn_services_toggle.<service>` draws `txt_services_details.<service>`,
which says priority, strategy and circuit-breaker state are not reported.

With the owner's stop standing (CSD-145), open the screen.

```yaml
expect:
  state: refused
  visible: ["proposed:state_services_list__refused"]
  absent: [services_error, services_empty]
```

**That step fails today**: the 423 is drawn as `services_error` (gap
`refusals-drawn-as-failed`).

On a device with no AI assistant, More does not list Services (§2). Reached
there anyway (the test server's `/navigate`), the read is a bare 404 and the
screen draws `services_not_on_this_node`, never `services_empty`.

## 5. QA plan

**Platforms.** All five, on a device with an AI assistant. The case of a device
without one is a single check that More does not offer the row, plus the 404
above.

**Read from source, not observed on a node.** Everything in §2.1 and §3 was read
from source for this card: CIRISAgent v3.0.13-stable (`bd6021bb`) —
`routes/system/services.py:77-127`, `routes/system/helpers.py:663-811`,
`routes/system/schemas.py:240-270`, `routes/system_extensions.py:350-490`,
`dependencies/auth.py:169-185, 304-444, 707-760`,
`middleware/held_allowlist.py:1-129`, `middleware/rate_limiter.py:300-316`,
`schemas/services/core/runtime.py:104-148`; CIRISServer v0.7.5 (`d8beb4f8`) —
`src/compose.rs:1605-1626`, `src/proxy.rs:91-129, 281-284`; and the client's
`ServicesScreen.kt`, `ServicesViewModel.kt`, `ReadFailure.kt`, `StateBlock.kt`,
`ScreenTopBar.kt`, `SessionGate.kt`, `CIRISApiClient.kt` (`getServices`) and
`CIRISApp.kt` (`Screen.Services`). None of the `where:` clauses, none of the
answers in §3's second table and none of the drawings were observed on a node
for this card. A flow that drives §4 on a real node is what moves them from
read to seen.

**Not tested here.** That a reset does anything: the screen offers none. That a
service's priority and strategy match the agent's bus: the screen draws none.

**Upstream asks.**
CIRISAgent — answer something other than a 200 with an empty list when the
runtime control service is missing or reading the registry throws
(`services.py:89-97, 121-127`), so that an empty list means none (not yet
filed: CIRISAgent#1208 asks for the missing fields, not this). Give the 401s a
reason id, as the node's own owner gate does (`auth.owner_gate.*`). Carry each
service's priority, priority group, strategy, capabilities and breaker state on
`ServiceStatus` (`blocked_by: CIRISAgent#1208`), and the agent's
`overall_health`, on the list route, whose handler already reads them
(`services.py:101`), or say the client must read `/services/health`.
CIRISClient — the gaps in §2.2.

## 6. Open questions

1. **Does an opened row read the agent's other two routes?** `GET
   /v1/system/services/health` has each service's breaker state and the agent's
   own verdict; `GET /v1/system/services/selection-logic` has the selection
   policy. Two more reads, both OBSERVER, would let the opened row and the
   overview draw what the agent says instead of "not reported" and a verdict of
   this device's. *Who decides:* the owner (CIRISClient), with CIRISAgent on
   whether the list route should carry them instead.
2. **What an empty list means.** On v3.0.13 it means none, or that the agent
   could not read its registry, and the screen draws both as "No Services
   Found". *Who decides:* CIRISAgent (the route's answer); the card follows it.
3. **Breaker reset and priority change.** Both routes are live and ADMIN, and
   the screen offers neither. Whether it should, and whether either takes a
   confirm, is not settled: neither signs a row, and CIRISConstitution's
   transition table has no cell for a runtime write. *Who decides:* the owner,
   with CIRISConstitution for the confirm.
4. **The words for the AI assistant's refusals that have none** (§2.2): a 401 on
   a session the node holds live, and the 429. *Who decides:* the owner, through
   the translate lane.

## 7. Review — runtime group

Card checked against CIRISAgent v3.0.13-stable and CIRISServer v0.7.5. Tests:
`client/shared/src/desktopTest/.../viewmodels/RuntimeGroupReviewTest.kt`.

**Checked:** `GET /v1/system/services` (OBSERVER) matches the model except
`available`, `uptime_seconds`, `metrics` and `timestamp`, which are dropped;
`available` is `healthy` restated (`helpers.py:808`), `uptime_seconds` is always
null and `metrics` always empty (`:809-810`). The mapper's constants are gone:
`getServices` maps `name` and `healthy` and nothing else.

**Still open**
- The agent answers **200 with an empty list** when runtime control is missing or
  throws (`services.py:89-97, 121-127`), so "none" and "failed" are
  indistinguishable from the client. No issue asks for this yet (CIRISAgent#1208
  is the missing fields: priority, strategy, capabilities, breaker state).
- `GET /v1/system/services/health` (breakers, the agent's verdict),
  `/selection-logic`, `PUT /services/{p}/priority` and `POST
  /services/circuit-breakers/reset` exist and are not called (§6, questions 1
  and 3).
- The gaps in §2.2: the refusals drawn as failures, the overview's verdict, the
  health words, the loading state, the untagged parts.

**Stage:** building → building.
