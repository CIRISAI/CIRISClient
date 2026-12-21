# The cards bundle: the card runner's inputs per client tag

Every client release from v0.6.8 carries `ciris-client-<VERSION>-cards.zip`
(CIRISClient#431). It holds what CIRISHarness's card runner reads to plan and
drive this client's first run: the cards, the registry, the card model and the
modules it imports, the cases, the case overlays (with `destinations/`), the
flows and the dials. A consumer (CIRISServer, CIRISAgent) fetches it for the
client tag it pins, so it does not have to vendor the cards.

## Using it

```sh
gh release download v0.6.8 --repo CIRISAI/CIRISClient --pattern 'ciris-client-*-cards.zip'
python3 packaging/cards_bundle.py --verify ciris-client-0.6.8-cards.zip   # optional; the format below is checkable without it
unzip -q ciris-client-0.6.8-cards.zip -d harness/cards
```

Then point your `ciris-harness.json` at the unpacked directory. The zip's
`ciris-harness.fragment.json` gives the card members with paths relative to the
zip root, so each is `<unpack dir>/<fragment path>`:

```json
{
  "harness": 2,
  "host": "CIRISAgent",
  "cards": "harness/cards/FSD/CSD",
  "registry": "harness/cards/packaging/csd5/ui_primitives.json",
  "card_model": "harness/cards/packaging/check_csd5.py",
  "overlays": "harness/cards/testing/gate/case_overlays",
  "destinations": "harness/cards/testing/gate/case_overlays/destinations/first_run.yaml",
  "cases": "harness/cards/packaging/csd5/cases.json",
  "dials": "harness/cards/testing/gate/dials"
}
```

Keep the unpacked tree whole: the card model finds its data relative to its own
path, and loading a card reads the client Kotlin under `client/` in the zip (the
route map behind every `via:`). Do not commit the unpacked directory; fetch it.

## The format (bundle 1)

Every file sits at its path in this repository. At the zip root:

- `manifest.json`: `{"bundle": 1, "client_version": "<VERSION>", "commit": "<sha of the tagged commit>", "files": {"<path>": "<sha256 hex>", ...}}`. `files` lists every other entry of the zip, and nothing else is in it.
  A preview prerelease (`preview.yml`, tag `preview-<label>`) carries `ciris-client-<VERSION>+preview.g<sha>-cards.zip`, and its `client_version` is that same stamped string (`--client-version`).
- `ciris-harness.fragment.json`: exactly the members `cards`, `registry`, `card_model`, `overlays`, `destinations`, `cases`, `dials`.

To check a bundle without this repo: every `files` entry's sha256 matches, no
entry is unlisted, and every fragment path is a file or a directory prefix in
the zip. The zip is deterministic (sorted entries, fixed timestamps), so the same
commit always gives the same bytes.

## What it does not carry

What only the full card gate reads: the baselines, `formal/`, and the rest of
`client/` for the tag scan. `check_csd5.py` with no arguments does not pass from
the zip. Planning, covering, chaos and the explorer do; `testing/test_cards_bundle.py`
plans `new_id` and `new_id_with_agent` from an unpacked bundle alone, in an
isolated interpreter.
