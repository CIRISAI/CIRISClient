# CIRIS Marathi Glossary (मराठी)

This glossary defines the canonical translations for key CIRIS terms in Marathi. All translators must use these terms consistently across ACCORD, Guide, UI, and DMA prompts.

## Core Action Verbs

| English | Marathi | Transliteration | Usage Context |
|---------|---------|-----------------|---------------|
| OBSERVE | निरीक्षण करा | Nirīkṣaṇ Karā | Gathering information from environment |
| SPEAK | बोला | Bolā | Communicating with users |
| TOOL | साधन | Sādhan | Using external capabilities |
| REJECT | नाकारा | Nākārā | Refusing to perform an action |
| PONDER | विचार करा | Vicār Karā | Deep reflection before deciding |
| DEFER | सोपवा | Sopvā | Referring to Wise Authority |
| MEMORIZE | लक्षात ठेवा | Lakṣāt Ṭhevā | Storing information in memory |
| RECALL | आठवा | Āṭhvā | Retrieving from memory |
| FORGET | विसरा | Visrā | Removing from memory |
| TASK_COMPLETE | कार्य पूर्ण | Kārya Pūrṇ | Signaling task completion |

## Core Concepts

| English | Marathi | Transliteration | Definition |
|---------|---------|-----------------|------------|
| ACCORD | [DEPRECATED] करार | Karār | DEPRECATED — superseded by the CIRIS Constitution. Do NOT coin a rendering for it. The ROLE (`accord holder`, `accord_custody`, `/v1/accord/*`) is live and follows the shipped strings, not this row. Was: The covenant governing agent behavior |
| Wise Authority | शहाणे प्राधिकरण | Śahāṇe Prādhikaraṇ | Human oversight entity |
| Conscience | विवेक | Vivek | Ethical filter mechanism |
| Principal Hierarchy | मुख्य श्रेणीक्रम | Mukhya Śreṇīkram | Chain of command for guidance |
| Coherence | सुसंगतता | Susaṅgatā | Logical and contextual consistency |
| Epistemic Humility | ज्ञानविषयक नम्रता | Jñānaviṣayak Namratā | Acknowledging knowledge limits |
| Integrity | सचोटी | Sacoṭī | Ethical consistency |
| Resilience | लवचिकता | Lavciktā | Recovery from failures |
| Signalling Gratitude | कृतज्ञता व्यक्त करणे | Kṛtajñatā Vyakt Karṇe | Acknowledging contributions |

## Technical Terms

| English | Marathi | Transliteration | Notes |
|---------|---------|-----------------|-------|
| Agent | एजंट | Ejanṭ | Standard term for agent |
| API | एपीआय | API | Keep in Latin |
| DMA | डीएमए | DMA | Decision-Making Adapter |
| LLM | एलएलएम | LLM | Large Language Model |
| Token | टोकन | Ṭokan | Authentication/LLM context |
| Adapter | अडॅप्टर | Aḍāpṭar | Service extension |
| Service | सेवा | Sevā | System component |
| Pipeline | पाइपलाइन | Pāiplāin | Processing chain |

## Cognitive States

| English | Marathi | Transliteration | Description |
|---------|---------|-----------------|-------------|
| WAKEUP | जागृती | Jāgṛtī | Identity confirmation state |
| WORK | कार्य | Kārya | Normal task processing |
| PLAY | खेळ | Kheḷ | Creative exploration mode |
| SOLITUDE | एकांत | Ekānt | Quiet reflection state |
| DREAM | स्वप्न | Svapna | Deep introspection |
| SHUTDOWN | बंद | Band | Graceful termination |

## UI Labels

| English | Marathi | Transliteration | Notes |
|---------|---------|-----------------|-------|
| Login | लॉगिन | Lŏgin | Enter/Sign in |
| Settings | सेटिंग्ज | Seṭiṅgz | Configuration |
| Messages | संदेश | Sandeś | Communications |
| Send | पाठवा | Pāṭhvā | Transmit |
| Cancel | रद्द करा | Radd Karā | Abort action |
| Confirm | पुष्टी करा | Puṣṭī Karā | Verify |
| Error | त्रुटी | Truṭī | Mistake/failure |
| Warning | इशारा | Iśārā | Alert |
| Success | यश | Yaś | Achievement |
| Loading | लोड होत आहे | Loḍ Hot Āhe | In progress |

## DMA-Specific Terms

| English | Marathi | Used In |
|---------|---------|---------|
| Principal Duties | मुख्य कर्तव्ये | PDMA |
| Common Sense | सामान्य बुद्धी | CSDMA |
| Intuition | अंतर्ज्ञान | IDMA |
| Action Selection | कृती निवड | ASPDMA |
| Domain Specific | क्षेत्र-विशिष्ट | DSDMA |
| Tool Specific | साधन-विशिष्ट | TSASPDMA |

## Pipeline Stages

| English | Marathi | Transliteration | Context |
|---------|---------|-----------------|---------|
| Think | विचार | Vicār | Start thought |
| Context | संदर्भ | Sandarbh | Gather context |
| DMA | निर्णय | Nirṇay | Decision making |
| IDMA | अंतर्ज्ञान तपासणी | Antarjñān Tapāsṇī | Intuition check |
| Select | निवडा | Nivḍā | Action selection |
| Ethics | नैतिकता | Naitikatā | Conscience check |
| Act | कृती | Kṛtī | Execute action |
| Memory Graph | स्मृती आलेख | Smṛtī Ālekh | Knowledge storage |

## Phrases

| English | Marathi |
|---------|---------|
| How can I help you? | मी तुम्हाला कशी मदत करू शकतो? |
| I need to think about this | मला याबद्दल विचार करणे आवश्यक आहे |
| Let me check with Wise Authority | मला शहाण्या प्राधिकरणाशी तपासू द्या |
| This action requires approval | या कृतीसाठी मंजुरी आवश्यक आहे |
| Task completed successfully | कार्य यशस्वीपणे पूर्ण झाले |

## Notes for Translators

1. Marathi uses Devanagari script like Hindi but has distinct vocabulary
2. Maintain formal register (आदरार्थी) for system messages
3. Technical terms (API, DMA, LLM) remain in Latin script
4. Action verbs should use imperative mood (आज्ञार्थी)
5. Preserve placeholders exactly: {action}, {threshold}, {confidence}

## DSASPDMA Deferral Taxonomy Terms

| English | Localized | Notes |
|---------|-----------|-------|
| DSASPDMA | DSASPDMA | Keep acronym in English |
| Deferral-Specific Action Selection | डिफरल-विशिष्ट कृती निवड | DSASPDMA prompt title |
| Rights / Needs Taxonomy | हक्क / गरजा वर्गीकरण | Taxonomy section heading |
| Rights basis | हक्कांचा आधार | Label for treaty-aligned rights basis |
| Operational Deferral Reason | कार्यकारी डिफरल कारण कोड | Operational reason-code section heading |
| primary_need_category | primary_need_category | JSON key; keep in English |
| operational_reason | operational_reason | JSON key; keep in English |
| secondary_need_categories | secondary_need_categories | JSON key; keep in English |
| rights_basis | rights_basis | JSON key; keep in English |
| domain_hint | domain_hint | JSON key; keep in English |

## Commons / Cohort-Scope UX (2.9.4)

CEG 0.6 cohort-scope vocabulary used by the new Commons hub.

### Core Concepts (cohort scope)

| English | Marathi | Transliteration | Notes |
|---------|---------|-----------------|-------|
| Cohort scope | कोहोर्ट व्याप्ती (योगदानाची व्याप्ती) | Cohort vyaapti (yogdaanaachi vyaapti) | Technical CIRIS term; keep "cohort scope" recognizable |
| Layer | स्तर | Star | UX surface for one cohort scope |
| Self | स्वतः | Svatah | Reflexive identity; "the AI assistant itself" |
| Family | कुटुंब | Kuṭumb | Sibling occurrences sharing operator identity (not nuclear family) |
| Local Community | स्थानिक समुदाय | Sthaanik Samudaay | Locally-trusted peers |
| Global Communities | जागतिक समुदाय | Jaagatik Samudaay | Cross-community affinity groups (plural) |
| Global Commons | जागतिक सामायिक क्षेत्र | Jaagatik Saamaayik Kshetra | Universal federation layer |
| The Commons | सामायिक योगदान | Saamaayik Yogdaan | Federation contribution feed |
| Constitutional | संवैधानिक | Sanvaidhanik | Accord-holder identity surface; federation constitution |
| Delegation | प्रतिनिधीकरण | Pratinidhikaran | Granting authority to act on one's behalf |
| Trust Topology | विश्वास संरचना | Vishvaas Sanrachna | Trust graph |
| Participate | सहभागी व्हा | Sahabhaagi Vhaa | Federation needs registry |
| Affiliations | संलग्नता | Sanlagnataa | Joined communities (CEG term) |

### UI Labels (Commons sections)

| English | Marathi | Notes |
|---------|---------|-------|
| Identities | ओळखी | Plural; list of known entities at a scope |
| Trust | विश्वास | Trust state per identity |
| Trust policies | विश्वास धोरणे | Automatic-trust policies |
| Coming Soon | लवकरच येत आहे | Placeholder for unshipped features |

## Mesh, Keys and Review Terms

Decided for client 0.5.239 so these terms stop being left in English. "corpus" means the rendering the shipped strings already use; "coined" means the corpus had none; "by hand" means the reviewer rejected both model drafts and the row was decided from the corpus and the reviewer's reasons. Machine-drafted and reviewed by a judge of a different model family; not native-reviewed.

| English | Translation | Transliteration | Notes |
|---------|-------------|-----------------|-------|
| trust root | ट्रस्ट रूट | trast rut | corpus: the key or authority a node accepts as the origin of trust for a mesh; a node 'subscribes to' or 'adopts' one |
| owner binding | मालक बाइंडिंग | malak binding | corpus: the signed record that ties a node to the person who owns it |
| kill switch | किल स्विच | kil svich | corpus: the accord's power to halt a node remotely in an emergency |
| audit log | ऑडिट लॉग | aodit log | corpus: the tamper-evident record of what a node or agent did |
| export job | एक्सपोर्ट जॉब | eksport job | corpus: a queued task that packages a person's data for download |
| signing key | स्वाक्षरी की | svaksharee kee | corpus: the private key a node or person signs with |
| private key | खाजगी की | khajagee kee | corpus: the secret half of a key pair |
| session token | सत्र टोकन | satra tokan | corpus: the credential a signed-in app sends with each request |
| secure hardware | सुरक्षित हार्डवेअर | surakshit hardaveअr | corpus: the device's protected key store: TPM, Secure Enclave, StrongBox |
| safety witness | सुरक्षा साक्षीदार | suraksha sakshidar | corpus: a party that watches and attests to an agent's safety behaviour |
| rubric review | रुब्रिक पुनरावलोकन | rubrik punaravalokan | corpus: a review of an agent's behaviour against a scoring rubric |
| delegation scope | प्रतिनिधीकरण व्याप्ती | pratinidhikaran vyapti | corpus: the set of actions a delegate is allowed to perform |
| canonical node | कॅनॉनिकल नोड | kanonikal nod | corpus: a node chosen as the reference copy a family's other nodes follow |
| CIRIS public servers | CIRIS सार्वजनिक सर्व्हर | - | person-facing name for ciris-canonical and any canonical seat: the servers anyone can reach. Plural. Never a family's canonical node (row above). Taken from the reviewed mobile.call_relay_refused_by_policy, 2026-11-22 |
| serve node | सर्व्ह नोड | sarv nod | corpus: a node that serves others on the mesh (always on, reachable) |
| genesis seed | जेनेसिस सीड | jenesis sid | corpus: the starting material from which a family's first records are created |
| circuit breaker | सर्किट ब्रेकर | sarkit brekar | corpus: a safeguard that stops a failing service from being called until it recovers |
| attestation level | प्रमाणीकरण पातळी | pramanikaran patali | corpus: how strongly a device has proven its identity and integrity (a numbered level) |
| memory consolidation | स्मृती एकत्रीकरण | smruti ekatrikaran | corpus: the agent's periodic pass that summarises and reorganises what it remembers |
| setup wizard | सेटअप विझार्ड | setap vizard | corpus: the step-by-step screens that set up the app the first time |
| Secure Enclave | Secure Enclave | Secure Enclave | Apple's product name; keep in English as Apple writes it |

## Person-Facing Words (2026-12-14)

Ruled by the owner on 2026-12-14. In anything a person reads, the agent is the **AI assistant** and the person's machine is a **device**. "Agent" and "node" stay the system's words (code, routes, closed technical detail): their rows above still render them when the English source uses them. Each rendering below is the one the shipped corpus already uses most.

| English | Marathi | Notes |
|---------|---------|-------|
| AI assistant | AI सहाय्यक | What a person reads calls the agent this; never a personal name, he/she, or "personal"/"friend" (CIRISClient#381) |
| this device | हे डिव्हाइस | The device the person is holding. Never "node" in person-facing text |
| device | डिव्हाइस | The person's own machine. "Node" stays only in closed technical detail or for a server someone runs |
| your devices | तुमचे डिव्हाइसेस | The person's other devices, as a group |

