# CIRIS Swahili Glossary (Kiswahili)

This glossary defines the canonical translations for key CIRIS terms in Swahili. All translators must use these terms consistently across ACCORD, Guide, UI, and DMA prompts.

## Core Action Verbs

| English | Swahili | Usage Context |
|---------|---------|---------------|
| OBSERVE | Chunguza | Gathering information from environment |
| SPEAK | Sema | Communicating with users |
| TOOL | Zana | Using external capabilities |
| REJECT | Kataa | Refusing to perform an action |
| PONDER | Fikiria | Deep reflection before deciding |
| DEFER | Ahirisha | Referring to Wise Authority |
| MEMORIZE | Kumbuka | Storing information in memory |
| RECALL | Rudisha | Retrieving from memory |
| FORGET | Sahau | Removing from memory |
| TASK_COMPLETE | Kazi Imekamilika | Signaling task completion |

## Core Concepts

| English | Swahili | Definition |
|---------|---------|------------|
| ACCORD | [DEPRECATED] Mkataba | DEPRECATED — superseded by the CIRIS Constitution. Do NOT coin a rendering for it. The ROLE (`accord holder`, `accord_custody`, `/v1/accord/*`) is live and follows the shipped strings, not this row. Was: The covenant governing agent behavior |
| Wise Authority | Wise Authority | Human oversight entity; the English term is kept (Constitution 1.3 rendering), never "Mshauri wa Kibinadamu" |
| Conscience | Dhamiri | Ethical filter mechanism |
| Principal Hierarchy | Uratibu wa Viongozi | Chain of command for guidance |
| Coherence | Upatanifu | Logical and contextual consistency |
| Epistemic Humility | Unyenyekevu wa Maarifa | Acknowledging knowledge limits |
| Integrity | Uadilifu | Ethical consistency |
| Resilience | Uthabiti | Recovery from failures |
| Signalling Gratitude | Kuonyesha Shukrani | Acknowledging contributions |

## Technical Terms

| English | Swahili | Notes |
|---------|---------|-------|
| Agent | Wakala | Standard technical term |
| API | API | Keep in English |
| DMA | DMA | Decision-Making Adapter |
| LLM | LLM | Large Language Model |
| Token | Tokeni | Authentication/LLM context |
| Adapter | Adapter | Service extension |
| Service | Huduma | System component |
| Pipeline | Bomba / Mkondo | Processing chain |

## Cognitive States

| English | Swahili | Description |
|---------|---------|-------------|
| WAKEUP | AMKA | Identity confirmation state |
| WORK | KAZI | Normal task processing |
| PLAY | MCHEZO | Creative exploration mode |
| SOLITUDE | UPWEKE | Quiet reflection state |
| DREAM | NDOTO | Deep introspection |
| SHUTDOWN | ZIMA | Graceful termination |

## UI Labels

| English | Swahili | Notes |
|---------|---------|-------|
| Login | Ingia | |
| Settings | Mipangilio | |
| Messages | Jumbe / Mazungumzo | Context dependent |
| Send | Tuma | |
| Cancel | Ghairi | |
| Confirm | Thibitisha | |
| Error | Hitilafu | |
| Warning | Onyo | |
| Success | Mafanikio | |
| Loading | Inapakia | |
| Continue | Endelea | |
| Back | Rudi | |
| Next | Ifuatayo | |
| Finish | Maliza | |

## DMA-Specific Terms

| English | Swahili | Used In |
|---------|---------|---------|
| Principal Duties | Wajibu wa Kimsingi | PDMA |
| Common Sense | Akili ya Kawaida | CSDMA |
| Intuition | Hisia / Fahamu | IDMA |
| Action Selection | Uchaguzi wa Kitendo | ASPDMA |
| Domain Specific | Mahususi ya Eneo | DSDMA |
| Tool Specific | Mahususi ya Zana | TSASPDMA |

## System Status Terms

| English | Swahili | Context |
|---------|---------|---------|
| Executing | Inatekelezwa | Task in progress |
| Completed | Imekamilika | Task finished |
| Failed | Imeshindikana | Task error |
| Pending | Inasubiri | Awaiting execution |
| Online | Mtandaoni | Connected state |
| Offline | Nje ya mtandao | Disconnected state |
| Success | Mafanikio | Positive outcome |
| Processing | Inashughulikia | Active processing |

## Pipeline Stages (H3ERE)

| English | Swahili | Stage Description |
|---------|---------|-------------------|
| Think | Fikiri | Start thinking process |
| Context | Muktadha | Gather context |
| DMA | DMA | Decision making |
| IDMA | IDMA | Intuition check |
| Select | Chagua | Select action |
| Ethics | Maadili | Ethics check |
| Act | Tenda | Execute action |

## Memory Scope Terms

| English | Swahili | Description |
|---------|---------|-------------|
| Local | Ndani | Local scope |
| Identity | Utambulisho | Identity scope |
| Environment | Mazingira | Environment scope |
| Community | Jamii | Community scope |

## Phrases

| English | Swahili |
|---------|---------|
| "How can I help you?" | "Ninawezaje kukusaidia leo?" |
| "I need to think about this" | "Niruhusu nifikirie kuhusu hilo..." |
| "Let me check with my Wise Authority" | "Nahitaji kushauriana na Wise Authority kuhusu hili." |
| "Task completed successfully" | "Kazi imekamilika kwa mafanikio." |
| "I cannot perform this action" | "Sina ruhusa ya kufanya hivyo." |
| "Please clarify what you meant" | "Je, unaweza kufafanua ulichomaanisha?" |

## Wallet & Financial Terms

| English | Swahili | Context |
|---------|---------|---------|
| Wallet | Mkoba | Digital wallet |
| Balance | Salio | Account balance |
| Send money | Tuma pesa | Money transfer |
| Receive | Pokea | Receive funds |
| Transaction | Uhamisho | Financial transaction |
| Recipient | Mpokeaji | Payment recipient |
| Amount | Kiasi | Payment amount |
| Gas fees | Ada za gesi | Blockchain fees |
| Address | Anwani | Wallet address |

## Adapter Terms

| English | Swahili | Context |
|---------|---------|---------|
| Navigation | Uongozaji | Navigation adapter |
| Weather | Hali ya Hewa | Weather adapter |
| Geocode | Kuratibu za Kijiografia | Address to coordinates |
| Route | Njia | Travel route |
| Location | Mahali | Geographic location |
| Coordinates | Kuratibu | Latitude/longitude |

## Person-Facing Words (2026-12-14)

Ruled by the owner on 2026-12-14. In anything a person reads, the agent is the **AI assistant** and the person's machine is a **device**. "Agent" and "node" stay the system's words (code, routes, closed technical detail): their rows above still render them when the English source uses them. Each rendering below is the one the shipped corpus already uses most.

| English | Swahili | Notes |
|---------|---------|-------|
| AI assistant | msaidizi wa AI | What a person reads calls the agent this; never a personal name, he/she, or "personal"/"friend" (CIRISClient#381) |
| this device | Kifaa hiki | The device the person is holding. Never "node" in person-facing text |
| device | Kifaa | The person's own machine. "Node" stays only in closed technical detail or for a server someone runs |
| your devices | vifaa vyako | The person's other devices, as a group |

## Cultural Considerations

### Formality Level
- Use standard Swahili (Kiswahili sanifu) for ACCORD and official documentation
- Use conversational Swahili for UI strings and chat messages
- Technical terms may use English loan words where standard in Swahili tech contexts

### Honorifics
- When addressing users, maintain respectful tone
- For Wise Authority references, keep the English term "Wise Authority" (Constitution 1.3 rendering)

### Language Notes
- Swahili uses verb prefixes to indicate tense and subject
- Present continuous: "Ina-" prefix (e.g., "Inapakia" = Loading)
- Completed action: "Ime-" prefix (e.g., "Imekamilika" = Completed)
- Failed action: "Ime-" + verb + "-kana" (e.g., "Imeshindikana" = Failed)
- Infinitive/command: No prefix or use stem (e.g., "Tuma" = Send)

### Technical Adaptations
- Many technical terms are borrowed from English and adapted: API, LLM, Token
- Computer/internet terms often use English directly: "online" → "mtandaoni"
- New technical concepts may use descriptive phrases: "blockchain" → "mnyororo wa vitalu"

## DSASPDMA Deferral Taxonomy Terms

| English | Localized | Notes |
|---------|-----------|-------|
| DSASPDMA | DSASPDMA | Keep acronym in English |
| Deferral-Specific Action Selection | UCHAGUZI WA HATUA MAALUM KWA UAHIRISHAJI | DSASPDMA prompt title |
| Rights / Needs Taxonomy | TAKSONOMIA YA HAKI / MAHITAJI | Taxonomy section heading |
| Rights basis | Msingi wa haki | Label for treaty-aligned rights basis |
| Operational Deferral Reason | MISIMBO YA SABABU ZA KIUTENDAJI ZA UAHIRISHAJI | Operational reason-code section heading |
| primary_need_category | primary_need_category | JSON key; keep in English |
| operational_reason | operational_reason | JSON key; keep in English |
| secondary_need_categories | secondary_need_categories | JSON key; keep in English |
| rights_basis | rights_basis | JSON key; keep in English |
| domain_hint | domain_hint | JSON key; keep in English |

## CEG 0.6 Cohort Scope Vocabulary (2.9.4 Commons UX)

| English | Swahili | Notes |
|---------|---------|-------|
| Cohort scope | Upeo wa kundi (cohort scope) | Technical CIRIS term — keep loan-word recognizable |
| Layer | Tabaka | Natural Swahili word for level/tier |
| Agent (Self) | Wakala (Nafsi) | Wakala stays per glossary; Nafsi = self/being |
| Family | Familia | Sibling occurrences of same agent |
| Local Community | Jamii ya Karibu | Locally-trusted peers; geographic proximity |
| Global Communities | Jumuiya za Kimataifa | Plural — cross-border affinity groups |
| Global Commons | Mali ya Pamoja ya Kimataifa | Universal federation layer; shared public space |
| Federation | Shirikisho | Per existing network glossary usage |
| The Commons | Mali ya Pamoja | Federation contribution feed (distinguished from Global Commons cohort scope) |
| Constitutional | Kikatiba | Refers to federation constitutional structure, not state law |
| Delegation | Ukabidhi | Act of granting authority on one's behalf |
| Trust Topology | Topolojia ya Uaminifu | Graph structure of trust grants |
| Participate | Shiriki | Verb: take part / engage |
| Affiliations | Mahusiano | Cross-community memberships |
| Identities | Vitambulisho | List of known entities at a scope |
| Trust | Uaminifu | Trust state per identity |
| Trust policies | Sera za uaminifu | Policies governing automatic trust |
| Coming Soon | Inakuja Hivi Karibuni | Placeholder for unshipped features |
| Recursive Golden Rule | Kanuni ya Dhahabu ya Kujirudia | Self-applying ethical principle |
| Attestation | Ushuhuda | Signed claim/witness |
| Peer | Mwenza | Per existing network glossary |
| Witness | Shahidi | Behavior witness |


## Mesh, Keys and Review Terms

Decided for client 0.5.239 so these terms stop being left in English. "corpus" means the rendering the shipped strings already use; "coined" means the corpus had none; "by hand" means the reviewer rejected both model drafts and the row was decided from the corpus and the reviewer's reasons. Machine-drafted and reviewed by a judge of a different model family; not native-reviewed.

| English | Translation | Transliteration | Notes |
|---------|-------------|-----------------|-------|
| trust root | mzizi wa uaminifu | - | corpus: the key or authority a node accepts as the origin of trust for a mesh; a node 'subscribes to' or 'adopts' one |
| owner binding | kiunganisho cha umiliki | - | corpus: the signed record that ties a node to the person who owns it |
| kill switch | swichi ya kuzima | - | corpus: the accord's power to halt a node remotely in an emergency |
| audit log | kumbukumbu ya ukaguzi | - | corpus: the tamper-evident record of what a node or agent did |
| export job | kazi ya kuhamisha data | - | by hand: a queued task that packages a person's data for download |
| signing key | ufunguo wa kusaini | - | corpus: the private key a node or person signs with |
| private key | ufunguo wa siri | - | coined: the secret half of a key pair |
| session token | tokeni ya kikao | - | by hand: the credential a signed-in app sends with each request |
| secure hardware | maunzi salama | - | corpus: the device's protected key store: TPM, Secure Enclave, StrongBox |
| safety witness | shahidi wa usalama | - | corpus: a party that watches and attests to an agent's safety behaviour |
| rubric review | mapitio ya rubric | - | corpus: a review of an agent's behaviour against a scoring rubric |
| delegation scope | wigo wa mgawo wa mamlaka | - | by hand: the set of actions a delegate is allowed to perform |
| canonical node | nodi rasmi | - | corpus: a node chosen as the reference copy a family's other nodes follow |
| CIRIS public servers | seva za umma za CIRIS | - | person-facing name for ciris-canonical and any canonical seat: the servers anyone can reach. Plural. Never a family's canonical node (row above). Taken from the reviewed mobile.call_relay_refused_by_policy, 2026-11-22 |
| serve node | nodi ya kuhudumia | - | corpus: a node that serves others on the mesh (always on, reachable) |
| genesis seed | mbegu ya mwanzo | - | corpus: the starting material from which a family's first records are created |
| circuit breaker | kizuizi cha mzunguko | - | corpus: a safeguard that stops a failing service from being called until it recovers |
| attestation level | kiwango cha uthibitishaji | - | corpus: how strongly a device has proven its identity and integrity (a numbered level) |
| memory consolidation | uthabiti wa kumbukumbu | - | corpus: the agent's periodic pass that summarises and reorganises what it remembers |
| setup wizard | mchawi wa usanidi | - | corpus: the step-by-step screens that set up the app the first time |
| Secure Enclave | Secure Enclave | Secure Enclave | Apple's product name; keep in English as Apple writes it |

## Version History

| Version | Date | Changes |
|---------|------|---------|
| 1.0 | 2026-03-27 | Initial glossary |
| 1.1 | 2026-05-31 | Added CEG 0.6 cohort scope vocabulary for 2.9.4 Commons UX |

---

*This glossary is the authoritative source for Swahili translations. All translators must consult this document before translating any CIRIS content.*
