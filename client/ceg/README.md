# `client/ceg/` — the namespace is the design system

`namespace_registry.json` and `namespace_match_vectors.json` are byte copies of
`manifests/` in CIRISAI/CIRISConstitution at the commit `packaging/model/PIN.tsv`
names, the same commit as the formal model: tag **`v1.0-rc25`**
(commit `18e06e3a46b933669158fc1f6210173a09b6b9b4`, registry draft 8), re-vendored from rc24-pre3
(`6fb9daef`, registry draft 7) on 2027-01-01, from rc24-pre2
(`a6405c2c`, registry draft 6) on 2026-12-19, from rc24-pre1
(`ac10449b`) on 2026-12-13, and from rc23 (`c9e0360c`) on 2026-12-12 (rc22 -> rc23 was 2026-12-07; rc6 -> rc22 was 2026-11-25, CIRISClient#150).
rc25 adds seven families and changes three rows, so the grammar hash moves and every card's `registry_sha256:` moves with it (rc24-pre2 and rc24-pre3 had moved only `_meta.source_sha256`, a Part 3 wording edit).
**The pin is a gate, not this table**: `python3 packaging/check_csd_model.py --verify-pin`
(gates.sh and build.yml) fails on a one-byte difference in either file, and
`model-drift.yml` fails daily while the pin is not CIRISConstitution's newest `v1.0-rc*` tag.
Neither file is ever edited here.

| pin | value |
|---|---|
| repo / tag / commit | `CIRISAI/CIRISConstitution` / `v1.0-rc25` / `18e06e3a46b933669158fc1f6210173a09b6b9b4` |
| `cc_version` | `1.0-rc25` |
| families | 202 (rc24 had 195; rc25 adds `study:statement`, `study:link`, `study:comparison`, `study:use`, `ballot:moderator_decline`, `duty_seat:end` and `observation:result:{kind}`, and retires none. rc23 had 194; rc24-pre1 added `provenance:file_manifest:{target}`. rc22 had 187; rc6 had 158; rc22 retired 16 and folded 11 of them into rows with a closed final segment) |
| `_meta.registry_sha256` — **what every CSD `registry_sha256:` pins** (CIRISConstitution#112: sha256 of the grammar, i.e. canonical JSON of `families` + `_meta` minus the two hashes and `cc_version`; a Part 3 wording edit does not move it) | `2143184473b97c5f807422276788a54a78a41798e68b720decd4dea968e125da` |
| `_meta.source_sha256` (hash of `constitution/part_3_the_namespace.md`; the CSD pin until rc5, now informational) | `c029c8cce7c37d379fd608f087d89ad2385ead1a25894dd7b55904a91f33ed3d` |
| sha256 of `namespace_registry.json` | `13de1fc6a03a54546ec2733843869ac937c04459ac1925e0e12314c0a9d80def` |
| sha256 of `namespace_match_vectors.json` (1437 dimension vectors, 319 admitted; `_meta.registry_sha256` = the above) | `e7724a53ed1c9bd888cbf9d32ce70fd0b3cdf6fdca3032a8e62382c467664196` |

`gen_dimension_table.py` and `packaging/check_csd_v3.py` both RECOMPUTE
`registry_sha256` from the file and refuse a registry that misstates it.

**A row in the registry is something the client can draw, not something it may write.** `Dim` is a
lookup for rendering (`Dim.forWire`); nothing enumerates it to offer or emit a family.
`provenance:file_manifest:{target}` is pipeline-signed and never client-authored, like
`provenance:build_manifest:{target}` beside it.

Refresh (from a tag, with the model, in one commit):

```
python3 packaging/check_csd_model.py --vendor <commit the tag points at>
python3 packaging/check_csd5.py --vendor <the same commit>
python3 client/tools/gen_dimension_table.py --write
```

then update this table, every `FSD/CSD/*.md` `registry_sha256:` pin (and CSD.md's example) and
`DimensionsTest`, re-record the vendoring digest (`python3 packaging/check_vendoring.py --print`),
and re-run `packaging/gates.sh`.

**What the vectors are used for.** `MatchVectorReplayTest` (desktopTest)
replays every vector the reference matcher ADMITS through `Dim.forWire` and
requires the same family. The refusal vectors are not replayed: `forWire`
resolves for rendering and is deliberately lenient; refusing malformed forms
needs the reference matcher ported into `check_csd_v3`, which is
CIRISClient#114.

**rc22, what moved for the client.** `holds_bytes:sha256:{prefix}` is retired: a
file's receipt names `file:{version}` and a holding claim is `custody:{kind}`
(`custody:ack:v1`). `delivery_receipt:{stream_id}` is now `delivery_ack:{stream_id}`.
Rows that differed only in their last segment (`capacity:*`, `detection:*`,
`accord:lifecycle:*`, the credits subject) are one row each with a closed list, so
their old wire strings still resolve, to the folded row. `forWire` now checks a closed
list's values and a segment's pattern, which is how it agrees with every admitted
vector. A value off a closed list is no row: CIRISConstitution ruled (2026-11-26)
that persist v61's `objection:upheld|dismissed|overruled` are unregistered and are
shown as rows the registry does not admit, never as objections; an act's outcome is
read from the count and a `window:{state}` landing. The three `transparency_log:*` families and `lineage_witness:{stage}` are gone
with no replacement row.

## What is generated from it

`client/tools/gen_dimension_table.py` joins the registry with `glosses.json`
(plain-English label + gloss per family the UI touches) and `renderers.json`
(renderer overrides) and emits
`client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ceg/Dimensions.kt`:
one `Dim.<name>` per family, `Envelope.<member>` for the five CC 2.1 envelope
members the receipt shows, and the pins above as constants.

**A screen names `Dim.consentKind`; there is no string constructor in UI code.**
A family with no registry row cannot be rendered because it cannot be named —
that is the "nothing renders an unregistered family" gate (CC 3.1.7 R2: an
unregistered family admits under an authority nobody chose).

## Polarity → renderer

The registry's ten polarity strings normalise to `Polarity`; the renderer
defaults by polarity and `renderers.json` overrides by prefix. The generator
refuses an override that contradicts polarity (a `-1 only` family can only be
a `VIOLATION_MARKER`, and only such families can be one; a `positive-only`
family is never a signed score). Discrepancies with the design handoff's
sketch, recorded here so nobody "fixes" them back:

- `non_maleficence:{aspect}` is `signed` in the registry, so it is a
  `SIGNED_SCORE`, not the violation marker the handoff grouped it with.
- `+1.0 only` (rc6: the accord invocations and heartbeat, CC 3.4.1) is
  `PLUS_ONE_ONLY` and defaults to `STATE_PILL`: the row is asserted or absent,
  so it is never a score, never an accrual and never the minus-only marker
  (the generator refuses all three). That default is a judgment, recorded so
  it can be argued with; the polarity string itself is mapped exactly.
- `external_content:*`, `settlement:*`, `delegates_to`, `supersedes` are not
  registry families (the last two are CC 2.4 structural row types). rc6 adds
  `image:*` and `topical_relation:{kind}`. `CONTENT_REFERENCE` today covers
  `holds_bytes`; `SETTLEMENT_RECEIPT` covers `delivery_receipt`.
