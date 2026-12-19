# `client/ceg/` — the namespace is the design system

`namespace_registry.json` and `namespace_match_vectors.json` are byte copies of
`manifests/` in CIRISAI/CIRISConstitution at the commit `packaging/model/PIN.tsv`
names, the same commit as the formal model: tag **`v1.0-rc24-pre3`**
(commit `6fb9daefa4905d32c003c3f150749ca4ab4496df`, registry draft 7), re-vendored from rc24-pre2
(`a6405c2c`, registry draft 6) on 2026-12-19, from rc24-pre1
(`ac10449b`) on 2026-12-13, and from rc23 (`c9e0360c`) on 2026-12-12 (rc22 -> rc23 was 2026-12-07; rc6 -> rc22 was 2026-11-25, CIRISClient#150).
rc24-pre3, like rc24-pre2 before it, moves only `_meta.source_sha256` here (a Part 3 wording edit): the families and the grammar hash are unchanged, so no card's `registry_sha256:` moves.
**The pin is a gate, not this table**: `python3 packaging/check_csd_model.py --verify-pin`
(gates.sh and build.yml) fails on a one-byte difference in either file, and
`model-drift.yml` fails daily while the pin is not CIRISConstitution's newest `v1.0-rc*` tag.
Neither file is ever edited here.

| pin | value |
|---|---|
| repo / tag / commit | `CIRISAI/CIRISConstitution` / `v1.0-rc24-pre3` / `6fb9daefa4905d32c003c3f150749ca4ab4496df` |
| `cc_version` | `1.0-rc24` |
| families | 195 (rc23 had 194; rc24-pre1 adds `provenance:file_manifest:{target}` and retires none. rc22 had 187; rc6 had 158; rc22 retired 16 and folded 11 of them into rows with a closed final segment) |
| `_meta.registry_sha256` — **what every CSD `registry_sha256:` pins** (CIRISConstitution#112: sha256 of the grammar, i.e. canonical JSON of `families` + `_meta` minus the two hashes and `cc_version`; a Part 3 wording edit does not move it) | `462942f4c48584e0a5f9e73195a1fbee93c05bb3b0da7f93c71c69b86113b4a0` |
| `_meta.source_sha256` (hash of `constitution/part_3_the_namespace.md`; the CSD pin until rc5, now informational) | `edca96b6947a482705a062d9422a291ba8fbb0fa575df1acee6d6b1e298ffa97` |
| sha256 of `namespace_registry.json` | `b4056c24b4a4b8664bb3d2db76f1de6c7b93b7839a4a490ed72cdac8a0c5654b` |
| sha256 of `namespace_match_vectors.json` (1391 dimension vectors, 310 admitted; `_meta.registry_sha256` = the above) | `a93904e1ab3006e5c95a9176e38bdf3415e5e7a5cac3ffc90024bc69dfe7c111` |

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
