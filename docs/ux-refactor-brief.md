# CIRIS client UX refactor: design brief

As of 2026-12-13. Written for the owner (Eric Moore) by the client session, from the cards, the CSD/5 registry and the
published documentation of thirteen open-source projects. This file is the copy of record in the repository; it is
kept with the cards it cites (CSD-149 is the shell's card). The refactor's issue is #385.

**How to use it.** A change to a screen starts from that screen's card (AGENTS.md, "End to end"). This brief says
which established practice a change borrows and what the mission holds fixed; the card says what is built. Where the
two disagree, the card and the model win, and this file is corrected.

## What this brief is for

The client's shell is a grid of five circles by seven tabs. A person picks a circle and a tab before they see anything, and the same thing (a contact, a chat, a member list) shows up in several cells or in none. The refactor replaces the grid with destinations by task.

**The decision (Eric, 2026-12-10, confirmed 2026-12-13): the circle is a label, not a destination.** Each row shows its circle and the circle can filter a list. CIRISConstitution ruled the registry question on #278 on 2026-12-13, as registry draft 6 (rc24, `a6405c2c`).

**The bar:** best in class to use, which means a simple design that follows established practice. The ambition is to stand in for Discord, Slack, YouTube, Reddit and Wikipedia.

**The measure.** CIRISClient#385 says the refactor is done when a new person can do four things without reading a help page, each recorded on a real node on at least one phone and one desktop:

1. finish setup;
2. add a second device;
3. find a chat with a person;
4. add someone to a group.

This brief looks at how established open-source apps handle those four tasks, sets ours beside them, and says what to take.

## The references

Thirteen open-source projects cover every product the client aims to stand in for. Each was studied from its own help pages, blog, design-system site or source, read on 2026-12-13; nothing here comes from using the apps hands-on.

| Project | Stands in for | Why it is here |
| --- | --- | --- |
| [Element X](https://element.io/blog/deep-dive-into-element-x) (Matrix) | Slack, Discord | Decentralised, end-to-end encrypted, several devices per person: the closest problem to ours |
| [Zulip](https://zulip.com/help/introduction-to-topics) | Slack | Every channel message carries a topic; the strongest design for catching up |
| Signal | Messaging | The reference for restraint, and for linking a second device |
| Telegram's open clients | Discord, YouTube | Folders, topics in groups, and channels with a discussion per post |
| SimpleX, Delta Chat, Briar | Our architecture | No account on a server; identity lives on the device |
| [Discourse](https://www.discourse.org/about) | Reddit, forums | Trust levels and visible moderation |
| [Lemmy](https://join-lemmy.org/) | Reddit | A public moderation log; federation shown on every row |
| [PeerTube](https://joinpeertube.org/faq) | YouTube | Federated video, redesigned in 2024 to fix "where am I" |
| [Wikipedia](https://doc.wikimedia.org/codex/latest/) | Wikipedia | History, citations and a published design system |
| [Jitsi Meet](https://jitsi.org/jitsi-meet/) | Calls | A call is a link |

Licences differ across these projects, and several are copyleft. This brief takes design, not code.

## Task 1: finish setup

The apps whose identity lives on the device ask for one thing, a name, and put everything else after the first message. Ours asks for five answers across four steps.

| App | What the person gives before the first message | What waits until later |
| --- | --- | --- |
| [Delta Chat](https://delta.chat/en/help) | "Create New Profile", a name, "Agree & Create Profile" | Everything else |
| [SimpleX](https://simplex.chat/faq/) | A profile name. The screen says "No account. No phone. No email. No ID." | Linking a desktop |
| [Signal](https://support.signal.org/hc/en-us/articles/360007318691-Register-a-phone-number) | Terms, phone number, SMS code, a first name, a PIN | Photo, username; the PIN can be turned off from that screen |
| Telegram | Phone number, code, "First name (required)" | Last name, username, two-step verification, contacts ("Not now") |
| [Zulip](https://zulip.com/help/set-up-your-account) | Organisation address, email, name, password: about 3 screens | Apps, profile, preferences, channels, notifications |
| [Element X](https://element.io/blog/deep-dive-into-element-x) | "Create account", a provider, then that provider's form: about 4 to 6 screens | A banner, "Back up your chats", leads to "Create recovery key" |
| **Ours today** | Age, name, username, password, password again, then Next on three steps and Apply | Nothing: the Secure and Private steps sit in the path |

### Ours today, from the cards

The first run to a new ID is four steps, You, Secure, Private and Review, with nine actions by the person (plan `new_id`, cards CSD-083 and CSD-147). The Secure and Private steps are passed with Next on their defaults. Review then shows six progress lines, from "Make your CIRIS ID" to "Save your privacy choices".

### What to take

1. **One screen: age, then a name.** The age answer stays first, since only declared adults may use rooms. The name is the only other thing a first message needs.
2. **Say the model in one sentence, where the name is typed.** Delta Chat: "A profile lives on your device(s) only". Briar: "Your Briar account is stored encrypted on your device, not in the cloud."
3. **Move Secure and Private behind the first screen.** Their defaults already apply. They become settings under Me, and a banner offers them once, as Element does with backup.
4. **Decide whether a password belongs in setup.** The design answer is no: the username and password leave the first-run path, and a lock is offered once afterwards, as Signal and Element do. A forgotten password locked the owner out of their own node in December 2026, which is the cost of asking early. One part is not a design question: on a desktop other programs can reach the node, so whether an owner with no password is acceptable there is a security ruling for the server's owner.
5. **One progress line, with the six behind it.** No reference app shows its setup mechanism. The six lines stay available, closed, for when one fails.

Signal's contributor guide states the stance behind all five: "The answer is not more options." and "The user doesn't know what a key is." ([source](https://github.com/signalapp/Signal-Android/blob/main/CONTRIBUTING.md))

## Task 2: add a second device

Every reference that supports a second device does it the same way: the new device shows a code, the old device scans it, and the old device then asks one question about history. Ours has the new device type a code and then walk the whole setup wizard again.

| App | New device | Device you already have | After the scan |
| --- | --- | --- | --- |
| [Signal](https://support.signal.org/hc/en-us/articles/360007320551-Linked-Devices) | Shows a QR code | Settings, "Linked devices", "Link a new device", scan | "Transfer Message History" or "Don't Transfer" |
| Telegram | "Scan From Mobile Telegram" | Settings, Devices, "Link Desktop Device" | Signed in. "Active sessions" lists every device, with "Terminate all other sessions" |
| [Element X](https://docs.element.io/latest/element-support/device-verification/how-to-verify-devices/) | "Sign in with QR code" | "Link new device", then "Enter the number shown on your other device" | Verified. Without the other device: "Use recovery key" |
| [Delta Chat](https://delta.chat/en/help) | "Add as Second Device" | "Add Second Device" shows a QR code | The profile is copied over; both must be on one network |
| SimpleX | Desktop: "Link a mobile" | Mobile: "Use from desktop" | The desktop drives the phone's profile; same network |
| Briar | Not offered: "No, that's not possible" |  |  |
| **Ours today** | Press "add a device", type a name and the code, send; then Next on three wizard steps and Apply | Open the add-device window and approve | Signed in as the owner; history as the node holds it |

### What the references warn about

- **Limits are stated.** Signal allows 5 linked devices and needs the phone online every 30 days. Telegram's QR token lasts about 30 seconds.
- **The irreversible choice is said plainly.** Choosing "Don't Transfer" in Signal can only be undone by reinstalling. Element's reset says "You'll lose any encrypted chat history that's stored only on the server".
- **A new device is announced to the others.** Telegram's alert has two answers: "Yes, it's me" and "No, it's not me!".
- **Warnings wear out.** Element found its shield warnings desensitised people, and is making verification a required step of signing in instead ([Element, 2025](https://element.io/blog/verifying-your-devices-is-becoming-mandatory-2/)).

### Ours today, from the cards

The new device takes seven actions (plan `add_device`, cards CSD-083, CSD-093 and CSD-147): press add a device, type a device name, type the code, send, then Next on You, Secure and Private, and Apply. The first device opens a window and approves. On 2026-12-13 a retried request was approved on the first device and never reached the new one (CIRISServer#996).

### What to take

1. **The new device shows a QR code; the old device scans it.** Typing a code stays as the fallback for a device with no camera.
2. **No wizard on the second device.** It inherits the person's answers. The only question is the device's name, with a default filled in.
3. **One list, "Your devices", under Me**, with each device's name, when it was last seen, and Remove. Telegram's "Active sessions" is the model.
4. **Tell the other devices.** A new device appears on the others with "Yes, it's me" or "No, it's not me".
5. **Say the limit and the wait.** How long the code lasts, and what to do when the approval does not arrive.

## Task 3: find a chat with a person

Every reference opens on one list of all conversations, newest first, and treats grouping as a filter over that list. In ours a chat with a person is not under Chats at all.

| App | The home list | Grouping | Catching up |
| --- | --- | --- | --- |
| Element X | One list, "Chats" | Filters: "Unread", "People", "Rooms", "Favourites", "Invites". Spaces are a tab and "a quick filter at the top of the chat list" ([2026](https://element.io/blog/spaces-has-landed-on-element-x/)) | "Mark as read" |
| [Signal](https://support.signal.org/hc/en-us/articles/8323539335578-Chat-Folders) | One list | Folders as a tab row above it, with a fixed "All chats" | Pull down for "Filtered by unread"; pin; archive at the bottom |
| [Telegram](https://telegram.org/blog/folders) | One list | "Folders" tabs that include or exclude kinds of chat | An archived chat returns when a new message arrives |
| [Zulip](https://zulip.com/help/inbox) | "Inbox" shows only unread conversations | Channels hold topics; direct messages are their own section | "Go to next unread topic"; "Recent conversations" filtered to "Participated" |
| **Ours today** | None. The person picks a circle, then a tab | The circle and tab are the grouping, chosen first | No unread view |

### Ours today

From CIRISClient#382, read off the shell's placement table:

- A chat with a person is not placed under Chats. It opens from a contact row under People.
- The Chats tab holds the agent chat and Notes in one circle, nothing in Family, and community chats in another.
- Contacts are listed under People in all five circles.

So "message my sister" starts in People, "message the household" has no home, and "message my agent" is under Chats in one circle only.

### What to take

1. **Chats is the first screen, and it holds every conversation:** people, groups, the household, the agent. Newest first.
2. **The circle is a filter row above the list and a label on each row.** This is Element's Spaces filter and Signal's folder tabs. It is also the decision already made for this refactor.
3. **A fixed "All" comes first** and cannot be removed, as Signal's "All chats".
4. **Unread is one tap.** Either a filter or Zulip's stronger form, where the inbox lists only what is unread.
5. **New chat starts from Chats:** pick a person or a group. Picking a contact under People opens the same chat.
6. **Search finds people and conversations from one field.** Element's "Search for someone" leads straight to an invitation.

### The one idea to consider beyond this

Zulip requires a topic on every channel message, so a busy channel reads as a list of named conversations. Its own users say the habit "does take a bit of getting used to" ([2022](https://news.ycombinator.com/item?id=31573041)). Telegram offers the same thing as an option a group turns on, with a fixed "General" topic. Optional per group is the safer form for us, and it needs a registry part we do not have.

## Task 4: add someone to a group

In every reference a person opens the group and adds people there, by name or by a link. Ours manages members in five places, chosen by the kind of group.

| App | Where | By name | By link | Who may | What the invited person sees |
| --- | --- | --- | --- | --- | --- |
| [Signal](https://support.signal.org/hc/en-us/articles/360051086971-Group-Link-or-QR-code) | The group's page | Pick contacts | "Group Link" with a QR code and "Reset Link" | Admins; optional "Approve New Members" | A message request or invitation to accept |
| Telegram | The group's page, "Add Members" | Pick contacts | "Invite to Group via Link", with "Limit number of uses" | An admin right, "Add Users" | "Request to Join Group", then a line saying admins will approve |
| Element X | The room, "Invite people" | "Search for someone" | "Share room" | A role setting: Member, Moderator or Admin | The "Invites" filter, with "Join" or "Decline and block" |
| [Zulip](https://zulip.com/help/subscribe-users-to-a-channel) | The channel, "Add subscribers" | Or mention them and choose "Subscribe them" | An organisation "Invitation link" | A setting | They are added; a bot tells them |
| **Ours today** | One of five places, by kind of group |  | Invites live on a separate screen |  |  |

### How the references say who can come in

Element X puts a room's access in four plain choices: "Private", "Ask to join", "Space members", "Anyone". A person outside sees "You need an invite in order to join" or "Send request to join".

Telegram says why an add failed: "Sorry, you can't add this user to groups because of user's privacy settings." That is our fifth law, a refusal with its reason, in another product.

### Ours today

From CIRISClient#383, members are managed in:

- Family, People: household members;
- Communities, People: the community's members;
- Communities, People: affiliation members;
- My things, Devices and keys: the person's own devices;
- a chat's details panel.

Invites are on a further screen. Eighteen screen files refer to a "roster", which is a ledger word.

### What to take

1. **Every group has one page, reached by picking the group.** Members, add, invite and remove are there and nowhere else. A chat's details link to it.
2. **Two ways in, side by side: pick a person, or share a link** with a QR code. The link can be reset and can require approval.
3. **Four words for access**, as Element's: private, ask to join, members of the parent group, anyone.
4. **The invited person gets one row with two answers**, join or decline, in the same Chats list under an Invites filter.
5. **Say "members".** "Roster" stays in the technical section.
6. **A person's own devices are not a group** and stay under Me.

## Beyond chat: forum, video, wiki and calls

The four products that are not chat share one skeleton with it: a list, the picked item, and a composer. They differ in the unit (post, video, article, call) and in how the list is ordered.

| Project | Stands in for | How its list is ordered | What is worth taking |
| --- | --- | --- | --- |
| [Discourse](https://meta.discourse.org/t/discourse-new-user-guide/96331) | Reddit, forums | "Latest" by default, then "Top"; "Hot" is optional | Replies in time order with a timeline scrollbar. A composer that stays open and saves a draft while you keep reading |
| [Lemmy](https://join-lemmy.org/docs/users/03-votes-and-ranking.html) | Reddit | Subscribed, Local or All, with sorts such as Hot, Active, New and Top | Every row names where it comes from (community@instance). The front page reads without an account |
| [PeerTube](https://joinpeertube.org/news/release-7.0) | YouTube | One "Browse videos" page with quick filters, since version 7 | It merged three lists into one because people could not tell where they were or where videos came from. It says "platform", not "instance" |
| [Wikipedia](https://en.wikipedia.org/wiki/Help:Page_history) | Wikipedia | Search and links, not a feed | An article has two fixed companions, "Talk" and "View history". Reading never needs an account |
| [Jitsi Meet](https://jitsi.github.io/handbook/docs/user-guide/user-guide-join-jitsi-meeting/) | Calls | None: a call is a link | One pre-join screen: camera preview, a name field, "Join meeting". The toolbar shows two to eight buttons by width and puts the rest under "More actions" |

### What a person may do grows with what they have done

Discourse gives a new account limits it states outright: no private messages or flags, 1 image, 2 links, 3 topics and 10 replies. Entering 5 topics, reading 30 posts and 10 minutes of reading lifts them ([trust levels](https://blog.discourse.org/2018/06/understanding-discourse-trust-levels/)). Wikipedia does the same with page protection, shown as a padlock, with "View source" where Edit would be ([protection policy](https://en.wikipedia.org/wiki/Wikipedia:Protection_policy)).

### Moderation is a record people can read

- Lemmy publishes a [moderation log](https://lemmy.world/modlog) to everyone, signed in or not: time, action, target and reason. The acting moderator shows only as "mod" or "admin".
- Discourse hides a flagged post, messages its author, and lets the author edit to unhide it. Only moderators see who flagged ([flags](https://meta.discourse.org/t/what-happens-when-you-flag-a-post/275)).
- Wikipedia's page history shows every change with its author, size and summary, and "citation needed" is a visible request anyone can answer.
- PeerTube's mute has two plain choices: hide this account's content, or hide its whole platform ([mute](https://docs.joinpeertube.org/use/mute)).

### Two cautions from their own users

- Discourse's tutorial bot annoyed people; one wrote "I tried writing 'stop' to the bot but it kept going" ([thread, 2024](https://meta.discourse.org/t/does-anyone-use-the-discourse-narrative-bot-for-new-users/314242)). A tutorial must be easy to leave.
- Wikipedia's 2022 redesign drew a rollback vote over fixed width and white space ([RfC, 2023](https://en.wikipedia.org/wiki/Wikipedia:Requests_for_comment/Rollback_of_Vector_2022)). A layout change for people who already use the product needs a way back while they adjust.

## Principles to adopt

Nine rules, each one something a reference project does and says.

| # | Principle | Where it comes from |
| --- | --- | --- |
| 1 | The first screen is the person's own conversations, newest first. Nothing is chosen before something is shown | Element X, Signal, Telegram |
| 2 | Grouping is a filter over one list and a label on each row | Element's Spaces filter, Signal and Telegram folders, Lemmy's community@instance on every row |
| 3 | Ask only what the next message needs; offer the rest once, afterwards | Delta Chat's one-field setup; Element's "Back up your chats" banner |
| 4 | "The answer is not more options." A setting is a cost, added only when a default cannot serve | Signal's contributor guide |
| 5 | "The user doesn't know what a key is." Safety is said in plain words, with the mechanism one level down | Signal; Element's stated aim of encryption that is "invisible and friction-free" |
| 6 | A thing has one home. One page per group, one list of devices, one composer | Telegram's group page; PeerTube merging three lists into one |
| 7 | A refusal says why, and what a person may do grows with what they have done, in stated steps | Telegram's add-member refusal; Discourse trust levels; Wikipedia's padlocks |
| 8 | Moderation leaves a record that the people affected can read | Lemmy's public log; Discourse flags; Wikipedia page history |
| 9 | A small closed set of parts, with content before chrome | Wikimedia Codex: 39 components, and the principles "Content First" and "Trustworthy" |

### Where our own rules already go further

The CSD/5 registry holds 24 parts and 13 laws. Three of the laws are stricter than anything in the references:

- **An honest zero** (law 3): an empty state is shown only when the node answered that there is nothing.
- **An honest number** (law 4): a figure is drawn only from a read that was answered.
- **Media is never drawn bare** (law 10): an image or video needs alt text and an AI disclosure, or it is not drawn.

The references reach principle 7 by convention. Ours is a law (law 5), checked on every card.

### Where our surface breaks these today

CIRISClient#381 measured the English strings at version 0.6.5. Of 6,544 strings, 720 say what something does not do, 344 use ledger words such as attestation, roster and quorum, and 325 run past 150 characters. That is principle 5 broken at scale, and it is separate work from the shell.

## What the mission holds fixed

Simple is the bar, and the mission sets where simple stops. The Constitution's Meta-Goal M-1 rejects order and efficiency bought at the expense of human dignity, justice or autonomy. Six things follow for the design, and none of the references is a licence to drop them.

| Fixed point | What it means on screen | Where a reference app would tempt us |
| --- | --- | --- |
| Nothing is written for a person before they agree | Setup ends in one explicit act. The setup card's mission is that "nothing is written for them before they say Apply" | One-tap onboarding that creates an identity on launch |
| The stop is always in reach | The button that stops every agent stays on every screen, in the same place | Hiding rare controls under "More" |
| Who signed, who can see, whether it still stands | Each message, file and member has a receipt one level down. The surface gets shorter; the receipt does not go away | Removing detail to look clean |
| The most vulnerable person decides the design | The age question stays first, and a refused person still sees how to get help | Deferring every question until later |
| An AI says it is an AI | The agent's rows and messages are marked, and generated media carries its disclosure | A single undifferentiated chat list |
| No ordering a person cannot inspect | A list is ordered by time or by a rule the screen can state | Engagement ranking. Lemmy states the same aim: no "secret algorithms" |

The setup card records a lesson in the same direction. Google Play rejected Android 3.0.4 because a reviewer could not get past step 1: a required question sat below the fold behind a disabled Next. Cutting steps is not the goal by itself; a person always seeing what is asked and why is.

### How each change stays tied to the mission

Every screen has a card, and each card opens with its mission in one sentence. The order of work for any change in this brief is:

1. change the card first, starting with its mission sentence;
2. let the card checks run, which hold the screen to the registry's thirteen laws and to the Constitution's model;
3. build the change behind a variant;
4. compare it with the current app on real devices.

A design idea that cannot be written as a card that passes those checks is not built.

## The proposed shell, built from our own parts

The five destinations in CIRISClient#385 can be built almost entirely from parts the CSD/5 registry already has. The registry lacks one thing the shell needs and three things the wider ambition needs.

| Destination | Holds | Registry parts it uses | Reference |
| --- | --- | --- | --- |
| **Chats** | Every conversation: people, groups, the household, the agent; invitations | ItemRow with a ScopePill per row, Chip for filters, Transcript, Media | Element X "Chats" |
| **People** | Contacts, and groups each with one page for its members | ItemRow, CardShell, Action, ConfirmSheet, QrCode | Telegram's group page |
| **Files** | Files across every circle | ItemRow, ScopePill, Media, ReceiptSheet |  |
| **Me** | The ID, "Your devices", safety, privacy | FieldRow, QrCode, CodeCompare, Choice | Telegram "Active sessions", Signal "Linked devices" |
| **More** | The node, the agent, rules, the record | Document, PolicyLens, LineageChain, Metric | Lemmy's moderation log |

Two parts matter more than their names suggest. **QrCode and CodeCompare** already exist, so the scan-to-link flow in Task 2 needs no new part. **PolicyLens** has a slot for how many items a rule hid, which is the readable moderation record of principle 8.

### What the registry lacks

These are read from the registry's list of parts, slots and states. Each needs checking against its full text before it becomes a proposal to CIRISConstitution; the client does not add parts of its own.

| Gap | Why it is needed | Seen in | Status |
| --- | --- | --- | --- |
| A list that spans circles, and a top level that is not a circle | The Chats and People lists have no single circle; the registry names the shell's top level "a circle" | Element X, Signal | Ruled 2026-12-13, draft 6 at a6405c2c (CIRISConstitution#278). A list of several circles reads no circle, and a write on it is entered at `self`; a top level that is not a circle is a `destination` |
| An unread marker and an unread filter | Catching up is the main use of a chat list | All four chat apps | To ask. ItemRow's `flag` slot may already serve |
| Topics inside a conversation | Long group conversations, and the forum shape | Zulip; Telegram's optional topics | To ask, as optional per group |
| A ranked ordering | The Reddit and YouTube shapes order by votes or activity, not time | Lemmy, Discourse "Top" | To ask, after the chat shell |
| One composer part | Text, emoji, file and voice in the same place on every screen | Discourse's composer | To ask. Cards assemble one from Field and Action today |

### Order of work

1. Chats as the first screen, with the circle as a filter and a label. This is Task 3. It depended on #278, which is now ruled.
2. One page per group. This is Task 4.
3. Setup cut to one screen, and scan-to-link for a second device. These are Tasks 1 and 2 and never depended on #278.
4. Wording, measured by the check in CIRISClient#381, alongside each of the above.

The registry now allows steps 1 and 2 (since draft 6 at `a6405c2c`; the client pinned draft 7 at `6fb9daef` on 2026-12-19 and pins draft 8 at `18e06e3a` since 2027-01-01). They can still be built behind a variant and compared first.

## The cards this touches, and the mission each states

Seventeen cards cover the four tasks and the shell, and each already names the principle it serves. The shell itself has no card, so the thing being redesigned has no stated mission. Writing that card is the first piece of work.

| Task | Cards | Principle the cards name | What that demands of the redesign |
| --- | --- | --- | --- |
| Setup | CSD-083, CSD-147 | The age band is what the person said (CC 3.4.11); nothing reaches the node before Apply | One explicit act ends setup, and each thing says what became of it |
| Second device | CSD-093, 094, 095, 133 | Integrity: a device joins "only after the other device consents to a code both screens show" | Scan-to-link keeps the code both screens show, and the confirm sheet that says what the act does |
| Find a chat | CSD-091, 110, 010, 005 | Contextual Integrity: the transcript says "who signed it, who wrote it, who can see it, and whether it still stands" | One list is allowed only if each row, and the composer, say who can see |
| Add to a group | CSD-101, 103, 121, 106 | Contextual Integrity; a person is added "only by accepting an invitation themselves" | One page per group; an invitation the person answers; a refusal that says who can |
| On every screen | CSD-145 | Autonomy and Transparency: the stop is "always in the same place, so it is there when it is needed" | The stop stays in the top bar of every destination |

### What the circle is for

The cards answer the question the shell decision turned on. A circle is a rule about who can see: the client's own notes call a circle's line of copy "a visibility rule and nothing else". That is why it can be a label. It is also why the label cannot be decoration.

**The design rule that follows:** wherever a person can write, send or share, the screen states who will be able to see it, before the act. In a merged list that means a label on every row and on the composer, not only a filter above the list. This is the one place the redesign must be stricter than Element, Signal or Telegram, none of which mix audiences in one list the way five circles do.

### What has no card today

- **The shell:** the circle bar, the tab row, the circle's name and its line of copy. A test pins that nothing is orphaned or placed twice, but no card said why the shell is the shape it is. That card now exists: CSD-149, merged on 2026-12-13, with the mission, the five destinations and where each of today's 59 placed screens goes (Chats 4, People 8, Files 1, Me 11, More 32 behind six rows, 2 with no row, and the wallet removed by the owner's ruling).
- **The notice on every screen** (a halt, an owner's stop, a ringing call): it is cited as CSD-146. The number is reserved (2026-12-19) and the card is drafted in PR #358; the registry has the shell `notice` for it since draft 7 (CIRISConstitution#251).

### How much moves

Of 105 cards, 33 sit in a circle and a tab today and 31 sit under "My things". Those 64 get a new place. The 22 flow-only cards, such as setup, do not move.

### Things waiting for the person

The grid gave Decisions its own tab in every circle. Under five destinations, a ballot, an invitation or a device asking to join would be easy to lose. The design call: anything waiting for the person's answer appears at the top of Chats, under a "Waiting for you" filter, and keeps its permanent home in People, Me or More. Element does the same for invitations.

## How we will know

Each change is built behind a variant and compared with the current app on real devices by the card-driven harness (CIRISHarness). The same run drives both builds against one server and one seed, and gives three things per task.

| Measure | What it says |
| --- | --- |
| Actions by the person to reach the destination | Setup is 9 today and add-a-device is 7. The designs in Tasks 1 and 2 need about 3 each: age, name and start; show the code, scan it, confirm the device's name |
| Seconds to the destination | Read from the run record, per platform |
| Stills side by side, with a noise floor | Whether a screen changed, told apart from a blinking caret |

Before any change, the four tasks are recorded on the current app as paced scenes, so there is a "before" to set beside every "after".

### Where the harness stands on 2026-12-13

- **Proven on real apps:** stills compared across two arms on Linux; clips on all five platforms, each read back and checked by the engine; a paced clip of 41 to 94 seconds on each.
- **Fixed, not yet proven:** pacing that pauses only after a step the person takes (the first paced run failed at its last step; the fix is in harness 0.9.0 and its run is under way); a background-and-return check; a device reporting its own facts to the plan.
- **Not yet run:** a comparison against a different build of the app, on phones; the noise floor measured on real apps; two devices in one recording, which no longer needs a token; scripted scenes.

The refactor starts when the third line is empty.

### What these measures do not say

A shorter path is not always a clearer one, and the harness drives the app by its cards, not by a person's judgment. The acceptance in CIRISClient#385 is a new person finishing each task without a help page. That needs people, at least a handful per task, and nothing above replaces it.

## Sources

Pages opened on 2026-12-13. On-screen wording for Element X, Telegram, SimpleX, Delta Chat and Briar is quoted from each app's own strings file.

**Chat apps**

- [Element X iOS strings](https://raw.githubusercontent.com/element-hq/element-x-ios/develop/ElementX/Resources/Localizations/en.lproj/Localizable.strings); [Deep dive into Element X](https://element.io/blog/deep-dive-into-element-x); [Spaces has landed on Element X](https://element.io/blog/spaces-has-landed-on-element-x/); [How to verify devices](https://docs.element.io/latest/element-support/device-verification/how-to-verify-devices/); [Verifying your devices is becoming mandatory](https://element.io/blog/verifying-your-devices-is-becoming-mandatory-2/); [Compound](https://github.com/element-hq/compound)
- Zulip: [Getting started](https://zulip.com/help/getting-started-with-zulip); [Introduction to topics](https://zulip.com/help/introduction-to-topics); [Inbox](https://zulip.com/help/inbox); [Set up your account](https://zulip.com/help/set-up-your-account); [Logging in](https://zulip.com/help/logging-in); [Invite new users](https://zulip.com/help/invite-new-users); [Subscribe users to a channel](https://zulip.com/help/subscribe-users-to-a-channel)
- Signal: [Register a phone number](https://support.signal.org/hc/en-us/articles/360007318691-Register-a-phone-number); [Linked Devices](https://support.signal.org/hc/en-us/articles/360007320551-Linked-Devices); [A synchronized start for linked devices](https://signal.org/blog/a-synchronized-start-for-linked-devices/); [Chat Folders](https://support.signal.org/hc/en-us/articles/8323539335578-Chat-Folders); [Group Link or QR code](https://support.signal.org/hc/en-us/articles/360051086971-Group-Link-or-QR-code); [Safety numbers](https://support.signal.org/hc/en-us/articles/360007060632-What-is-a-safety-number-and-why-do-I-see-that-it-changed); [Signal-Android CONTRIBUTING](https://github.com/signalapp/Signal-Android/blob/main/CONTRIBUTING.md)
- Telegram: [Android strings](https://github.com/DrKLO/Telegram/blob/master/TMessagesProj/src/main/res/values/strings.xml); [Desktop strings](https://github.com/telegramdesktop/tdesktop/blob/dev/Telegram/Resources/langs/lang.strings); [FAQ](https://telegram.org/faq); [QR login](https://core.telegram.org/api/qr-login); [Discussion groups](https://core.telegram.org/api/discussion); [Forum topics](https://core.telegram.org/api/forum); [Folders](https://telegram.org/blog/folders)
- [SimpleX FAQ](https://simplex.chat/faq/); [Delta Chat help](https://delta.chat/en/help); [Briar FAQ](https://code.briarproject.org/briar/briar/-/wikis/FAQ)

**Forum, video, wiki, calls**

- Discourse: [New User Guide](https://meta.discourse.org/t/discourse-new-user-guide/96331); [Trust levels](https://blog.discourse.org/2018/06/understanding-discourse-trust-levels/); [What happens when you flag a post](https://meta.discourse.org/t/what-happens-when-you-flag-a-post/275); [About](https://www.discourse.org/about); [Narrative bot thread](https://meta.discourse.org/t/does-anyone-use-the-discourse-narrative-bot-for-new-users/314242)
- Lemmy: [Votes and ranking](https://join-lemmy.org/docs/users/03-votes-and-ranking.html); [Moderation](https://join-lemmy.org/docs/users/04-moderation.html); [lemmy.world modlog](https://lemmy.world/modlog); [Getting started](https://join-lemmy.org/docs/users/01-getting-started.html)
- PeerTube: [Version 7](https://joinpeertube.org/news/release-7.0); [Report](https://docs.joinpeertube.org/use/report); [Mute](https://docs.joinpeertube.org/use/mute); [FAQ](https://joinpeertube.org/faq)
- Wikipedia: [Page history](https://en.wikipedia.org/wiki/Help:Page_history); [Talk pages](https://en.wikipedia.org/wiki/Help:Talk_pages); [Protection policy](https://en.wikipedia.org/wiki/Wikipedia:Protection_policy); [Why create an account?](https://en.wikipedia.org/wiki/Wikipedia:Why_create_an_account%3F); [Codex design principles](https://doc.wikimedia.org/codex/latest/style-guide/design-principles-overview.html); [Codex components](https://doc.wikimedia.org/codex/latest/components/overview.html); [Vector 2022 rollback RfC](https://en.wikipedia.org/wiki/Wikipedia:Requests_for_comment/Rollback_of_Vector_2022)
- Jitsi Meet: [Start a meeting](https://jitsi.github.io/handbook/docs/user-guide/user-guide-start-a-jitsi-meeting/); [Join a meeting](https://jitsi.github.io/handbook/docs/user-guide/user-guide-join-jitsi-meeting/); [config.js](https://raw.githubusercontent.com/jitsi/jitsi-meet/master/config.js)

**Ours**

- CIRISClient issues #385 (the refactor), #381 (wording), #382 (conversations), #383 (group members); CIRISConstitution#278 (the registry ruling)
- The CSD/5 registry, `packaging/csd5/ui_primitives.json`, draft 8 (draft 6 when this was written); plans `new_id` and `add_device` from cards CSD-083, CSD-093 and CSD-147

## Decisions and follow-ups, 2026-12-13

**Ruled by the owner**

- The circle is a label and a filter, not a destination (2026-12-10, confirmed 2026-12-13).
- The bar: "best in class usable, which means a simple UX implementing best practices". Design judgment is delegated
  to the client lead, held to the mission through the cards.
- The wallet feature is removed ("it was never fully enabled and no funds sat in them"); a wallet adapter may return
  "once appropriate technology exists". Client: #453. Agent: CIRISAgent#1457.
- On-device model inference is offered disabled everywhere, "needs more testing, coming soon or use BYOK"; an
  install already on it keeps running. "The screen is enough": the agent does not refuse it. Client 0.6.11, CSD-083
  and CSD-021.
- A phone's node sleeps 30 seconds after the app is backgrounded; a live call holds the sleep off; it stays awake on
  power, and the Android foreground service and a quiet notification stay while the node sleeps. The harness proves
  resume, not restart (#451, CIRISHarness#47).
- A startup sequence replayed over a backend that is already serving is a bug (#459).

**Ruled by CIRISConstitution on #278, 2026-12-13 (registry draft 6, rc24 at a6405c2c)**

- `context.circle: mixed` is refused. A list of several circles reads no circle, and a write entered on it is
  entered at `self`. A filter over the list is the client's own grouping and never what a pill draws.
- An act on a row is entered at that row's scope, on conditions: the row and its pill are drawn wherever the act is,
  and the act sends nothing chosen or typed off the row. An act on the wrong row goes to that row's room in one press,
  and a reply typed on the list is confirmed.
- A pick places a row and decides nothing else. A pick is never the confirm. A share or a forward is entered where
  the thing was chosen, so a share into another room is confirmed. Starting a chat with a new person always meets a
  sheet, and that sheet says who will see it. Adding a contact by code takes one step.
- The shell's five places are `destination`, "a top-level place of the shell that is not a circle".
- CSD-149 follows the ruling, and a CSD/5 model of the shell is unblocked, not yet written. Unread is still open and
  not filed with CC.
- The ruling found CSD-005 and CSD-091 disagreeing on the scope of a two-person chat's acceptance. The server puts it
  at `community` (CIRISServer `src/rooms.rs`, `GroupKind::Community`), so CSD-005 was corrected.

**What the harness needs from the standard (queued by CIRISConstitution as registry draft 7)**

Each item came from a real run that broke on 2026-12-13. The Constitution chooses the shapes.

1. Who performs an act: the person, or the app by itself. Getting it wrong broke the five-platform gate (CSD-147's
   `run_link` read as a press) and pacing (a hold after the app's own steps).
2. A surface that leaves by itself, when the app's own last act opens another surface.
3. Facts of the device: an input kind that is neither a choice nor a read of the node (CSD-083's `device.on_device`).
4. A product-level switch while a ruling holds (the on-device ruling needed a card-level literal).
5. Reading a write back: the read that observes what a write became, so a runner checks the row landed by the card.
6. A law on what a harness may observe: only what is drawn and what the node answers on cited routes.

With the owner, not queued: whether the standard should describe a run across devices (adding a device, adding a
contact, a call), which today lives in the client's dial files. Continuity across a background stays with CSD-149.

**Design calls made by the client lead, each written into a card or an issue**

- Five destinations: Chats, People, Files, Me, More. More opens on six rows (the agent, this node, rules, decisions,
  the record, help). CSD-149.
- "Waiting for you": anything that needs the person's answer appears at the top of Chats and keeps its permanent
  home. An agent's deferral is one of them. CSD-149.
- Wherever a person can write, send or share, the screen says who will see it before the act: on the row and on the
  composer. CSD-149.
- Billing sits under Me; moderation on the group's own page; a group's child-safety watchlist on that group's page.
- The username and password leave first-run setup and a lock is offered afterwards. Open, and not a design
  question: whether a desktop owner may have no password (the server's owner).
- Setup tells "on this device" from "a server you run"; which is drawn is the device's own fact. CSD-083, #452.
- A backend that is already serving is not a startup: no lights, and the person returns to the screen they were on.
  #459, #461.

**Follow-ups filed, sequenced after the refactor's first A/B against the current app**

- Comparing screens: CIRISHarness#42 (a perceptual tolerance), CIRISHarness#45 (a review record, held).
- Usability without watching people: CIRISHarness#43 (contrast, target size, labels, wording, above the fold),
  CIRISHarness#44 (a reviewer pass against the card's mission, labelled heuristic).
- In the client: #447 (single-screen screenshot tests), #448 (feedback a person chooses to send; needs a ruling),
  #449 (people per task).
- Resume judged by the screen, not only the process: CIRISHarness#53.
- iOS cannot keep a call up in the background: #458.

**Proven on real apps, 2026-12-13**

- A paced, filmed first run passed on Linux, macOS, Windows, Android and iOS at CIRISHarness v0.9.0 against
  ciris-server v0.6.11 (CIRISClient run 49167905480): pace holds only after a step the person takes, and every clip
  was read back and verified.
- A run across runners passes values through the run's own artifacts with no token (CIRISHarness self-test, four
  green runs).

**Not yet true, and the refactor waits on it**

- A comparison of two different builds on phones has not run.
- The noise floor's thresholds are chosen, not measured.
- Two devices in one recording, and a scripted scene, have not run on a real app.
- Sleep and resume (`cycles`) and a device's own facts (`facts`) have run against fakes only; their first real runs
  are CIRISAgent's phone legs on 3.0.9.
- The four acceptance tasks have no recorded "before".
