# Translating CIRIS strings by hand

For the strings the pipeline cannot render acceptably. It is not a fallback for
"the model was slow" — it is what happens when the **evaluate lane rejects every
rung of the ladder**, which so far has meant one thing: a low-resource language
where no reachable model produced text a reviewer would accept.

**§3 is also live configuration.** `localize.py` parses those bullets into the
translate, review and repair system prompts, and refuses to start if it cannot —
so a lesson learned by hand here is a lesson the models get on the next run,
rather than one that stays in a document nobody re-reads.

That is not a rare edge. CIRIS ranks languages by **inverse model support**
(Meta-Goal M-1: need, not market size), so the languages at the top of the
priority list are exactly the ones models are worst at. Amharic, Hausa, Burmese
and Yoruba are Tier 0. Expect to be here.

---

## 1. The corpus is the reference, not a dictionary

**~3,853 keys are already translated in all 29 languages.** That is a parallel
corpus of this product's own vocabulary, written for these screens, and it beats
any external glossary for one reason: it is what users are already reading. A
new string that disagrees with it is wrong even when it is defensible.

Read it with a concordance rather than by guessing:

```python
# how does this product already say "key" in Yoruba?
import sys, re, pathlib
sys.path.insert(0, "client/tools")
import check_localization_sync as g

CANON = pathlib.Path(g.CANONICAL_BUNDLE)
EN  = g.flat_values(g.load_json(CANON / "en.json"))
TGT = g.flat_values(g.load_json(CANON / "yo.json"))

rx = re.compile(r"\bkey\w*\b", re.I)
for k, v in EN.items():
    if len(str(v)) < 95 and rx.search(str(v)) and TGT.get(k):
        print(f"{v}\n  -> {TGT[k]}\n")
```

Sort by source length and read the SHORT strings first: `Key`, `Key ID`,
`Revoke`, `Delete` are label-length and unambiguous, so they show the term
without a sentence's worth of noise around it.

### What that produced for the four Tier 0 languages

| concept | `yo` | `ha` | `am` | `my` |
|---|---|---|---|---|
| key | `kọ́kọ́rọ́` | `maɓalli` | `ቁልፍ` | `key` / `သော့` |
| signing | `ìfọwọ́sí` | `sa hannu` | `መፈረም` | `လက်မှတ်ထိုးခြင်း` |
| identity | `ìdánimọ̀` | `shaida` ¹ | `ማንነት` | `အထောက်အထား` |
| peer | `ẹlẹ́gbẹ́` | `abokai` | `አጋሮች` | `peer` |
| refuse | `kọ̀` | `ƙi` | `ተከልክሏል` | `ငြင်းပယ်` |
| attestation | `ẹ̀rí` | `tabbatarwa` | `አረጋገጥ` | `attestation` |
| register | `forúkọsílẹ̀` | `rajista` | `መመዝገብ` | `မှတ်ပုံတင်` |
| replace | `rọ́pò` | `maye gurbi` | `ተካ` | `အစားထိုး` |
| node | `node` | `kumburi` | `ኖድ` | `node` |

¹ **Hausa *Identity*.** The corpus renders *Identity* as `Asali`,
but `asali` means *origin / essence*, not a
credential. Confirmed against the language: `shaida` (< Arabic *shahāda*,
"testimony") is the credential sense — `katin shaida` is an identity **card**,
`takardar shaida` is a certificate. A federation identity is a signed credential,
so `shaida` is right and `Asali` is the imprecise incumbent.

² **Bengali *recant*, for a message.** The corpus renders *recant* as
`অস্বীকার` (deny) and *recanted* as `অস্বীকৃত`. Recanting a message is its
author saying their own statement was false, which is a retraction, not a
denial; the reviewer rejected every `অস্বীকার` rendering of it on that ground.
`ভুল স্বীকার` ("acknowledge as wrong") carries the retraction, and matches the
confirm's own fact line ("you say it was false"). Chat uses `ভুল স্বীকৃত` and
`এই বার্তাটি ভুল বলে স্বীকার করবেন?`; the Accord badge and op keep the corpus
words until they are reviewed in their own context.

**Overruling the corpus is a decision that gets written down, here.** It is not
a licence to prefer your own taste; it took an independent reviewer's finding
plus a checkable etymology to justify one word.

---

## 2. Read the MQM findings before you write anything

The evaluate lane says exactly what it rejected and why. Download the report:

```bash
gh run download <run-id> -n i18n-report-translate
```

Every finding carries `category`, `severity`, `span`, `note`, `suggestion`. The
notes are specific and usually correct — treat them as the brief.

**Findings cluster two ways, and the difference decides who fixes it:**

- **Many languages, one key** → the ENGLISH is broken. Fix the source; do not
  hand-translate around it. When `identity_repair_needs` drew 20 findings across
  11 languages, the cause was `"Minting a fresh one"` — `one` had no antecedent,
  and Persian, Marathi and Urdu each resolved it *differently and wrongly*.
  Divergent wrong guesses are the signature of an ambiguous source.
- **One language, several keys** → that language needs a hand. This guide.

---

## 3. The failure modes that actually occur

<!-- PIPELINE-RULES: localize.py parses the bullets in this section verbatim into
     the translate, review and repair system prompts. One source, two consumers —
     edit here and the agents change with it. Keep the shape:
     `- **Name.** one or two sentences.` -->

Drawn from three production runs, in order of how often they bit. **These are
also the rules the pipeline injects into every agent** — see the comment above,
so a lesson learned here reaches the models that would otherwise repeat it.

- **Direction reversal.** Check who is doing what to whom in the target's own
  word order. "Every peer it reaches refuses it" became "it refuses every peer
  that reaches it" in Yoruba, then again in Arabic and Japanese — two
  participants, one verb, and the sentence survives the swap looking fine. If
  you are WRITING the English: a reduced relative clause hides the subject, so
  say "it is refused by every peer that receives it" and name the agent.
- **Dangling referent.** A quantifier or pronoun must still attach to its head
  noun after translation. "Both of its signing keys" needs *both* to attach to
  *keys*; languages that mark number or repeat the head will strand it if you go
  word-for-word.
- **Half-loan compounds.** Do not build a term from one translated word plus one
  loanword. Amharic's reviewer called exactly that word-salad for "registration
  envelope". Take the whole term as a loan, or express the whole concept
  natively — and if the source's metaphor has no idiom in the target, drop the
  metaphor and say what it means.
- **Terms of art read as ordinary words.** "Minted" is issuance, not choosing
  (`am`) and not merely creating (`my`). Prefer the language's word for ISSUED.
  The same trap waits on "scrub", "fold", "attest" and "anchor".
- **Register drift.** The formality the glossary's standing rules specify is
  binding, not advisory: Amharic formal `እርስዎ` and never `አንተ/አንቺ`, Bengali
  `আপনি`, Yoruba respectful forms.
- **Who is speaking decides the register.** When the agent addresses the person
  (`prompts.*`, safety and care exemplars, replies), use the language's formal
  address: `usted`, `Lei`, `Sie`, `vous`, `Вы`, `Ви`, `siz`, `आप`, `آپ`, `Anda`.
  A glossary's conversational rule covers interface labels only. Spanish safety
  exemplars came back in `tú` and passed review at MQM 100; a reviewer flags it.
- **The AI assistant is not a person.** Render "AI assistant" by its glossary
  row, keeping "AI" in it, and refer back to it by repeating the noun, never by
  a pronoun that gives it a gender. Never add "personal", "friend", a name or a
  feeling the source does not have. Render "device" and "this device" by their
  rows, never with the word for "node".
- **Orthography is meaning.** Yoruba tone marks and sub-dots disambiguate words
  (`okun` is beach, rope or strength by marks alone), so unmarked text is
  ambiguous rather than merely informal. Amharic takes `።` and `፣`; Hausa keeps
  `ɓ ɗ ƙ`.
- **Bare demonstratives.** "This", standing alone, forces gendered languages to
  invent agreement with a noun that is not there — Italian did. Name the noun.
- **Elliptical terms of art.** Server English drops the head noun a term of art
  stands for: "a genesis seats at least one canonical" means a canonical NODE
  (the serve node the genesis seats). Restoring that noun — "canonical node" —
  is the meaning, not an addition, and a reviewer must not count it as one;
  rendering the bare adjective as a noun most languages cannot use is the error.
  (0.5.220: 19 of 28 locales rejected on every rung over exactly this.) The
  plural noun "the canonicals" is the same ellipsis, for the canonical nodes;
  judges in four locales rejected it again in 0.6.14.
- **The corpus outranks your instinct.** A rendering that disagrees with the
  shipped anchors is wrong even when it is defensible, because the anchors are
  what users are already reading. Say so if you think the corpus is wrong;
  do not quietly diverge from it.
- **A dated ruling outranks the corpus.** The glossary's "Person-Facing Words
  (2026-12-14)" rows replace the corpus words for "node" and "agent" wherever
  the English now says "device", "this device", "your devices" or "AI
  assistant". Strings shipped before that date still use the old words, and so
  do anchors taken from them; they are what is being repaired, not a precedent.
  In 0.6.14, judges in five languages (bn, mr, pt, sw, zh) rejected correct
  repairs because they wanted the old word for "node" or "agent" back, and
  passed 10,476 values in 28 languages, about half of that pass, that still
  said it under English that no longer did. Such a value now carries a terminology
  finding from `localization/old_words.py` whatever the review said: render
  what the English says now. If the word renders something else in that
  English (Vietnamese "nút" is also "button"), return the value unchanged and
  give the reason in "refusals"; the judge then decides.
- **Check the glossary before calling a term wrong.** A reviewer rejected
  Turkish "token" for "Token" and asked for "jeton", claiming the shipped
  strings use it; the tr glossary says "Token → Token" and every shipped
  Turkish string writes "token'ı". Before flagging terminology, the glossary
  row and the anchors are the evidence, not a guess at what the corpus says.

- **"Found" in a button is the verb "to establish".** "Found a community" and
  "Found a local room" are imperatives: set one up. A reviewer in two languages
  read them as the past tense of "find" and rejected correct translations.
- **No English left in the value.** Translate every clause, including technical
  phrases ("owner binding", "trust root", "not available"); keep in English only
  names and terms the glossary keeps. An anchor that still carries an English
  clause is a defect, not a precedent. 0.5.239 found about 1,600 such values in 20
  languages, whole sentences among them, every one past review;
  `packaging/check_english_fragments.py` now fails the build on them. A value
  that is the whole English string is ACCURACY critical, never a locale nit:
  the 0.6.14 wording pass left the English of 51 keys in all 28 languages, and
  a judge graded "Choose a device" under Chinese as minor. A value stays the
  same as the English only if `localization/english_identical_allow.tsv` lists
  it with its reason. If you believe another value is right in English, return
  it unchanged and give the reason in "refusals".
- **Placeholders go where the grammar puts them.** Keep every placeholder
  exactly as written, but put it where the target language's word order needs
  it: Hausa, Yoruba and Swahili put "{count}" after the noun, Japanese and
  Turkish put a verb's object before it. A placeholder's English position is
  never a finding. In #527 a judge rejected correct Hausa on every rung because
  "{count}" or "{have}" had moved, because the prompts themselves had said a
  placeholder must not move. The one fixed order: two or more unnumbered `%s` or `%d` fill in
  English order, so they keep their order relative to each other.
- **A terminology finding quotes its glossary row.** Name the row, English and
  target, as the glossary writes it ("Affiliations → Mambobi"). A finding that
  cites a row the glossary does not have is void, and a repair must not act on
  it. In #527 a judge rejected Hausa because "the glossary specifies that
  Delete must be rendered as Share"; no glossary has that row.
- **A bare "Me" is not "Just me".** "Me" as a navigation label is the
  person's own place, the plain first-person word ("Yo", "Я"); "Just me" is
  the name of a circle. In #543 the drafters wrote the circle's name ("Solo
  yo", "Только я") for "Me" in Spanish and Russian, adding an "only" the
  English does not say, and every rung of the repair kept it.
- **Never promise that nobody else reads it.** A sentence may say where
  something is and for whom it is encrypted; it may not say, or let a word
  like "only", "private" or "secret" say, that nobody else can read it. An
  owner can lend a sign-in that reads chats and notes on their own device,
  and an AI assistant can be a member of a chat. "Encrypted for the two of
  you" stays exactly that, and is not "only the two of you can read it".

## 4. Writing them in

Never hand-edit the JSON. Four mirrors must stay byte-identical and key order
must match `en.json`, so use the pipeline's own writer:

```python
import sys, json, pathlib
sys.path.insert(0, "client/tools"); sys.path.insert(0, "localization")
import check_localization_sync as g, localize as L

canon = pathlib.Path(g.CANONICAL_BUNDLE)
en = json.loads((canon / "en.json").read_text(encoding="utf-8"))
values = {"mobile.some_key": "…"}

bad = L.structural_problems(list(values), g.flat_values(en), values, lang="yo")
assert not bad, bad                      # placeholders, and no value left in English
L.insert("yo", values, en, overwrite=True)   # all four mirrors, correct positions
```

A value that is right in English in this language (a name, a code, a word the
language spells the same way) is not written by hand past that check. It goes
on `localization/english_identical_allow.tsv` with its reason, which the lane
and `packaging/check_english_fragments.py` both read.

`old_words.stale(lang, value, english)` (in `localization/`) names the words
for "node" or "agent" a value still uses where its English names neither. It
is not part of that check, because a word can render something else, but a
hand-written value it flags needs a reason as good as a repair model's.

Then the gates:

```bash
python3 client/tools/check_localization_sync.py --server-src ~/CIRISServer
python3 packaging/check_vendoring.py --print   # re-record the digest in the same commit
```

Hand-written languages drop out of the lane's work automatically — it is
diff-driven, so a key that exists is a key it does not translate. Do these
first, then let the lane fill the rest.

---

## 5. What you may and may not claim

Unchanged from `localization/CLAUDE.md`, and it applies to hand work exactly as
it applies to the pipeline:

**Guaranteed** — terminology consistency, structural completeness, functional
correctness, meaning preservation, placeholder integrity.

**NOT guaranteed** — native fluency, dialect coverage, cultural adaptation of
metaphor, legal review.

Everything stays `status: draft` / `review_status: machine_reviewed`.
That label is the honest one: these are machine translations, reviewed by an
MQM judge from a different model family than the writer, and nothing more.
There is no native-reviewer pipeline behind this project, so nothing may be
labelled as awaiting one: a pending state that can never clear is a worse claim
than a stated limit. What does not change: draft, not native quality, and no output of
this pipeline may be marketed as native quality.

**Hand-translating does not upgrade that status either.** An agent doing the
work by hand is still not a native speaker, and relabelling it would be the
same false claim in a different place. The status describes who checked it,
not how much care went in.

---

## 6. Sources

- The shipped corpus, `client/shared/src/desktopMain/resources/localization/*.json`
  — primary, and the only one that reflects what users read today.
- `localization/glossaries/{code}_glossary.md` — canonical terms and each
  language's standing rules. Deprecated rows (`[DEPRECATED]`) are history, not
  authority: see CIRISClient#5, where one row answered for two concepts and
  produced four strategies across 28 languages.
- MQM findings from the evaluate lane, per run.
- [ISO 704](https://www.iso.org/obp/ui/#iso:std:iso:704:ed-3:en) — one concept,
  one entry; two concepts sharing a designation get two.
- [Microsoft Language Portal](https://www.microsoft.com/en-us/language/Search) —
  covers am/ha/yo; useful for OS-level UI vocabulary the corpus lacks.
- [ANLoc](https://africanlocalisation.net/terminology) — FOSS ICT term lists for
  African languages.
