# `client/ceg/` — the namespace is the design system

`namespace_registry.json` and `namespace_match_vectors.json` are byte copies of
`manifests/` in CIRISAI/CIRISConstitution at tag **`v1.0-rc23`**
(commit `c9e0360c94a27dc1b71b18c2c97bdef8c1e09bd6`), re-vendored from rc22
(`f4671933`) on 2026-12-07 (rc6 -> rc22 was 2026-11-25, CIRISClient#150). Vendored from the TAG, not a branch: `~/CIRISConstitution`
`main` is already past it.

| pin | value |
|---|---|
| repo / tag / commit | `CIRISAI/CIRISConstitution` / `v1.0-rc23` / `c9e0360c94a27dc1b71b18c2c97bdef8c1e09bd6` |
| `cc_version` | `1.0-rc23` |
| families | 194 (rc22 had 187; rc23 adds 7 and retires none. rc6 had 158; rc22 retired 16 and folded 11 of them into rows with a closed final segment) |
| `_meta.registry_sha256` — **what every CSD `registry_sha256:` pins** (CIRISConstitution#112: sha256 of the grammar, i.e. canonical JSON of `families` + `_meta` minus the two hashes and `cc_version`; a Part 3 wording edit does not move it) | `0feab08ca3ce4e907fbbcb812b0686b730ca653a7d515ebfa0cf4459af004b04` |
| `_meta.source_sha256` (hash of `constitution/part_3_the_namespace.md`; the CSD pin until rc5, now informational) | `d359e487b4452a3c57fa5b4350f708bd9d567a4db317aa16633cbd554c3d1b69` |
| sha256 of `namespace_registry.json` | `fca88dbbfa3f9c7961243f40a9b08400e15a05fb0a09fa92b69c1ad1075205f7` |
| sha256 of `namespace_match_vectors.json` (1385 dimension vectors, 309 admitted; `_meta.registry_sha256` = the above) | `a8a997faf49232cd58192ba39f669c6100fe7751070f06e271f830e74b38a6b1` |

`gen_dimension_table.py` and `packaging/check_csd_v3.py` both RECOMPUTE
`registry_sha256` from the file and refuse a registry that misstates it.

Refresh (from a tag):

```
C=<commit the tag points at>
for f in namespace_registry.json namespace_match_vectors.json; do
  curl -sSfL https://raw.githubusercontent.com/CIRISAI/CIRISConstitution/$C/manifests/$f -o client/ceg/$f
done
python3 client/tools/gen_dimension_table.py --write
```

then update this table, every `FSD/CSD/*.md` `registry_sha256:` pin and
`DimensionsTest`, and re-run `packaging/gates.sh`.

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
