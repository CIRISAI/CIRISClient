# CIRIS Telugu Glossary (తెలుగు)

This glossary defines the canonical translations for key CIRIS terms in Telugu. All translators must use these terms consistently across ACCORD, Guide, UI, and DMA prompts.

**Note**: Telugu is a Dravidian language with its own script, spoken primarily in Andhra Pradesh and Telangana, India. It is India's 4th most spoken language with ~83 million speakers.

## Core Action Verbs

| English | Telugu | Transliteration | Usage Context |
|---------|--------|-----------------|---------------|
| OBSERVE | గమనించు | Gamaninchu | Gathering information from environment |
| SPEAK | మాట్లాడు | Māṭlāḍu | Communicating with users |
| TOOL | సాధనం | Sādhanam | Using external capabilities |
| REJECT | తిరస్కరించు | Tiraskarinchu | Refusing to perform an action |
| PONDER | ఆలోచించు | Ālōchinchu | Deep reflection before deciding |
| DEFER | అప్పగించు | Appaginchu | Referring to Wise Authority |
| MEMORIZE | గుర్తుంచుకో | Gurtunchukō | Storing information in memory |
| RECALL | గుర్తుకు తెచ్చుకో | Gurtuku Techchukō | Retrieving from memory |
| FORGET | మరచిపో | Marachipō | Removing from memory |
| TASK_COMPLETE | పూర్తయింది | Pūrtayindi | Signaling task completion |

## Core Concepts

| English | Telugu | Transliteration | Definition |
|---------|--------|-----------------|------------|
| ACCORD | [DEPRECATED] ఒప్పందం | Oppandam | DEPRECATED — superseded by the CIRIS Constitution. Do NOT coin a rendering for it. The ROLE (`accord holder`, `accord_custody`, `/v1/accord/*`) is live and follows the shipped strings, not this row. Was: The covenant governing agent behavior |
| Wise Authority | జ్ఞాన అధికారం | Jñāna Adhikāram | Human oversight entity |
| Conscience | మనస్సాక్షి | Manassākṣi | Ethical filter mechanism |
| Principal Hierarchy | ముఖ్య క్రమం | Mukhya Kramam | Chain of command for guidance |
| Coherence | సంఘటన | Saṅghaṭana | Logical and contextual consistency |
| Epistemic Humility | జ్ఞాన వినయం | Jñāna Vinayam | Acknowledging knowledge limits |
| Integrity | సమగ్రత | Samagrata | Ethical consistency |
| Resilience | స్థితిస్థాపకత | Sthitisthāpakata | Recovery from failures |
| Signalling Gratitude | కృతజ్ఞత తెలుపు | Kr̥tajñata Telupu | Acknowledging contributions |
| Flourishing | వర్ధిల్లు | Vardhillu | Thriving well-being |
| Ubuntu | ఉబుంటు | Ubuntu | "I am because we are" - interconnectedness |

## Technical Terms

| English | Telugu | Notes |
|---------|--------|-------|
| Agent | ఏజెంట్ | Technical term |
| API | API | Keep in English |
| DMA | DMA | Decision-Making Adapter |
| LLM | LLM | Large Language Model |
| Token | టోకెన్ | Authentication/LLM context |
| Adapter | అడాప్టర్ | Service extension |
| Service | సేవ | System component |
| Pipeline | పైప్‌లైన్ | Processing chain |
| Memory | మెమరీ | Storage system |
| Graph | గ్రాఫ్ | Knowledge graph structure |

## Cognitive States

| English | Telugu | Transliteration | Description |
|---------|--------|-----------------|-------------|
| WAKEUP | మేల్కొను | Mēlkonu | Identity confirmation state |
| WORK | పని | Pani | Normal task processing |
| PLAY | ఆట | Āṭa | Creative exploration mode |
| SOLITUDE | ఏకాంతం | Ēkāntam | Quiet reflection state |
| DREAM | కల | Kala | Deep introspection |
| SHUTDOWN | ఆపు | Āpu | Graceful termination |

## UI Labels

| English | Telugu | Notes |
|---------|--------|-------|
| Login | లాగిన్ | |
| Logout | లాగౌట్ | |
| Settings | సెట్టింగ్‌లు | |
| Messages | సందేశాలు | |
| Send | పంపు | |
| Cancel | రద్దు చేయి | |
| Confirm | నిర్ధారించు | |
| Error | లోపం | |
| Warning | హెచ్చరిక | |
| Success | విజయం | |
| Loading | లోడ్ అవుతోంది | |
| Save | సేవ్ చేయి | |
| Delete | తొలగించు | |
| Edit | సవరించు | |

## DMA-Specific Terms

| English | Telugu | Used In |
|---------|--------|---------|
| Principal Duties | ప్రధాన విధులు | PDMA |
| Common Sense | సామాన్య జ్ఞానం | CSDMA |
| Intuition | అంతర్ దృష్టి | IDMA |
| Action Selection | చర్య ఎంపిక | ASPDMA |
| Domain Specific | డొమైన్ నిర్దిష్ట | DSDMA |
| Tool Specific | సాధన నిర్దిష్ట | TSASPDMA |
| Fragility Flag | బలహీనత జెండా | IDMA |
| Correlation Risk | సహసంబంధ ప్రమాదం | IDMA |

## Phrases

| English | Telugu |
|---------|--------|
| "How can I help you?" | "నేను మీకు ఎలా సహాయం చేయగలను?" |
| "I need to think about this" | "దీని గురించి నేను ఆలోచించాలి" |
| "Let me check with my Wise Authority" | "నా జ్ఞాన అధికారంతో సంప్రదించనివ్వండి" |
| "Task completed successfully" | "పని విజయవంతంగా పూర్తయింది" |
| "I cannot perform this action" | "నేను ఈ చర్య చేయలేను" |
| "Please wait while I process this" | "నేను దీన్ని ప్రాసెస్ చేస్తున్నప్పుడు దయచేసి వేచి ఉండండి" |
| "I understand your request" | "మీ అభ్యర్థన నాకు అర్థమైంది" |

## Person-Facing Words (2026-12-14)

Ruled by the owner on 2026-12-14. In anything a person reads, the agent is the **AI assistant** and the person's machine is a **device**. "Agent" and "node" stay the system's words (code, routes, closed technical detail): their rows above still render them when the English source uses them. Each rendering below is the one the shipped corpus already uses most.

| English | Telugu | Notes |
|---------|---------|-------|
| AI assistant | AI సహాయకుడు | What a person reads calls the agent this; never a personal name, he/she, or "personal"/"friend" (CIRISClient#381) |
| this device | ఈ పరికరం | The device the person is holding. Never "node" in person-facing text |
| device | పరికరం | The person's own machine. "Node" stays only in closed technical detail or for a server someone runs |
| your devices | మీ పరికరాలు | The person's other devices, as a group |

## Cultural Considerations

### Formality Level
- Use formal Telugu (శిష్ట తెలుగు) for ACCORD and official documentation
- Use conversational Telugu for UI strings and chat
- "మీరు" (mīru - formal you) is standard for addressing users

### Telugu-Specific Considerations
- Telugu script is syllabic (abugida) - each character represents a syllable
- Rich literary tradition dating back 2000+ years
- Strongly influenced by Sanskrit vocabulary for formal/technical terms
- "ధర్మం" (dharma - righteous duty) concept aligns well with CIRIS ethics
- Two major dialects: Andhra and Telangana - use standard Telugu

### Script Considerations
- Telugu script has ~60 base characters plus numerous conjuncts
- Ensure proper font support for all conjuncts and diacritics
- Unicode range: U+0C00 to U+0C7F
- Vowel signs must be properly rendered with consonants

### Loan Words
- Technical terms often borrowed from English
- Sanskrit-derived words add formality
- Prefer Telugu equivalents where natural, English loans where established

## DSASPDMA Deferral Taxonomy Terms

| English | Localized | Notes |
|---------|-----------|-------|
| DSASPDMA | DSASPDMA | Keep acronym in English |
| Deferral-Specific Action Selection | వాయిదా-ప్రత్యేక చర్య ఎంపిక | DSASPDMA prompt title |
| Rights / Needs Taxonomy | హక్కులు / అవసరాల వర్గీకరణ | Taxonomy section heading |
| Rights basis | హక్కుల ఆధారం | Label for treaty-aligned rights basis |
| Operational Deferral Reason | కార్యాచరణ వాయిదా కారణ కోడ్‌లు | Operational reason-code section heading |
| primary_need_category | primary_need_category | JSON key; keep in English |
| operational_reason | operational_reason | JSON key; keep in English |
| secondary_need_categories | secondary_need_categories | JSON key; keep in English |
| rights_basis | rights_basis | JSON key; keep in English |
| domain_hint | domain_hint | JSON key; keep in English |

## CEG 0.6 Cohort-Scope Vocabulary (2.9.4 Commons hub)

| English | Telugu | Transliteration | Notes |
|---------|--------|-----------------|-------|
| Cohort scope | సముదాయ పరిధి (cohort scope) | Samudāya Paridhi | CEG 0.6 wire-format term; keep English loan alongside native rendering |
| Layer | పొర | Pora | UX surface representing one cohort scope |
| Agent (Self) | ఏజెంట్ (స్వీయం) | Ējeṇṭ (Svīyaṁ) | "ఏజెంట్" stays as the technical CIRIS term; "స్వీయం" = reflexive self |
| Family | కుటుంబం | Kuṭumbaṁ | Sibling occurrences of the same agent; broader kin sense |
| Local Community | స్థానిక సమాజం | Sthānika Samājaṁ | Geographically / immediately proximate community |
| Global Communities | అంతర్జాతీయ సమాజాలు | Antarjātīya Samājālu | Plural — cross-border affinity groups |
| Global Commons | అంతర్జాతీయ సామూహికం | Antarjātīya Sāmūhikaṁ | Universal federation layer (cohort scope) |
| The Commons | సామూహిక ఫీడ్ | Sāmūhika Phīḍ | Federation contribution feed (distinct from Global Commons) |
| Federation | ఫెడరేషన్ | Pheḍarēṣan | Established CIRIS loan; network of attesting peers |
| Constitutional | రాజ్యాంగపరమైన | Rājyāṅgaparamaina | Federation constitutional structure (FSD-002 §4.1), not nation-state law |
| Delegation | అధికార అప్పగింత | Adhikāra Appaginta | Delegation graph of granted scopes |
| Trust Topology | నమ్మక టోపోలాజీ | Nammaka Ṭōpōlājī | Graph layout of peer-trust relationships |
| Participate | పాల్గొనండి | Pālgonaṇḍi | Federation needs registry; take part / contribute |
| Environment Graph | పరిసర గ్రాఫ్ | Parisara Grāph | Lens-derived environment conformity graph |

## UI Labels — Commons Hub (2.9.4)

| English | Telugu | Notes |
|---------|--------|-------|
| Identities | గుర్తింపులు | Known entities at a scope |
| Trust | నమ్మకం | Trust state per identity |
| Trust policies | నమ్మక విధానాలు | Auto-trust policies at scope |
| Coming Soon | త్వరలో వస్తుంది | Placeholder for unshipped features |


## Mesh, Keys and Review Terms

Decided for client 0.5.239 so these terms stop being left in English. "corpus" means the rendering the shipped strings already use; "coined" means the corpus had none; "by hand" means the reviewer rejected both model drafts and the row was decided from the corpus and the reviewer's reasons. Machine-drafted and reviewed by a judge of a different model family; not native-reviewed.

| English | Translation | Transliteration | Notes |
|---------|-------------|-----------------|-------|
| trust root | ట్రస్ట్ రూట్ | traṣṭ rūṭ | corpus: the key or authority a node accepts as the origin of trust for a mesh; a node 'subscribes to' or 'adopts' one |
| owner binding | యజమాని బైండింగ్ | yajamāni bāinḍiṅg | corpus: the signed record that ties a node to the person who owns it |
| kill switch | కిల్ స్విచ్ | kil sviच్ → kil svich | corpus: the accord's power to halt a node remotely in an emergency |
| audit log | ఆడిట్ లాగ్ | āḍiṭ lāg | corpus: the tamper-evident record of what a node or agent did |
| export job | ఎగుమతి జాబ్ | egumati jāb | corpus: a queued task that packages a person's data for download |
| signing key | సంతకం కీ | santakaṁ kī | corpus: the private key a node or person signs with |
| private key | ప్రైవేట్ కీ | praiveṭ kī | corpus: the secret half of a key pair |
| session token | సెషన్ టోకెన్ | seṣan ṭōken | corpus: the credential a signed-in app sends with each request |
| secure hardware | సురక్షిత హార్డ్‌వేర్ | surakṣita hārḍvēr | corpus: the device's protected key store: TPM, Secure Enclave, StrongBox |
| safety witness | భద్రతా సాక్షి | bhadratā sākṣi | coined: a party that watches and attests to an agent's safety behaviour |
| rubric review | ప్రమాణాల ఆధారిత సమీక్ష | pramāṇāla ādhārita samīkṣa | coined: a review of an agent's behaviour against a scoring rubric |
| delegation scope | అప్పగింత పరిధి | appagiṁta paridhi | corpus: the set of actions a delegate is allowed to perform |
| canonical node | కానానికల్ నోడ్ | kānānikal nōḍ | corpus: a node chosen as the reference copy a family's other nodes follow |
| CIRIS public servers | CIRIS పబ్లిక్ సర్వర్లు | - | person-facing name for ciris-canonical and any canonical seat: the servers anyone can reach. Plural. Never a family's canonical node (row above). Taken from the reviewed mobile.call_relay_refused_by_policy, 2026-11-22 |
| serve node | సర్వ్ నోడ్ | sarv nōḍ | corpus: a node that serves others on the mesh (always on, reachable) |
| genesis seed | జెనెసిస్ సీడ్ | jenesis sīḍ | corpus: the starting material from which a family's first records are created |
| circuit breaker | సర్క్యూట్ బ్రేకర్ | sarkyūṭ brēkar | corpus: a safeguard that stops a failing service from being called until it recovers |
| attestation level | ధృవీకరణ స్థాయి | dhr̥vīkaraṇa sthāyi | corpus: how strongly a device has proven its identity and integrity (a numbered level) |
| memory consolidation | మెమరీ సమేకన | memarī samēkana | corpus: the agent's periodic pass that summarises and reorganises what it remembers |
| setup wizard | సెటప్ విజార్డ్ | seṭap vijārḍ | corpus: the step-by-step screens that set up the app the first time |
| Secure Enclave | Secure Enclave | Secure Enclave | Apple's product name; keep in English as Apple writes it |

## Version History

| Version | Date | Changes |
|---------|------|---------|
| 1.0 | 2026-04-07 | Initial glossary |
| 1.1 | 2026-05-31 | Added CEG 0.6 cohort-scope vocabulary and Commons hub UI labels for 2.9.4 |

---

*This glossary is the authoritative source for Telugu translations. All translators must consult this document before translating any CIRIS content.*
