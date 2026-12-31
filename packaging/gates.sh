#!/usr/bin/env bash
# THE RELEASE GATES, RUNNABLE BEFORE THE TAG EXISTS.
#
#     bash packaging/gates.sh              # clones the pinned emitters if needed
#     bash packaging/gates.sh .emitters    # use an existing emitter checkout (CI)
#
# WHY THIS FILE. 0.5.204 and 0.5.205 were tagged, built every wheel, and
# published nothing: the `Gates` step in publish.yml failed on the vendoring
# digest, because `client/` had changed in three commits without
# `client/VENDORING.md` §1 being re-recorded. main's own CI had said so since
# the first of them, and nobody read it before tagging. The gates lived only
# in the workflow, so "run the gates" was not a thing a person could do at the
# keyboard. Now it is, and publish.yml runs THIS file, so the list cannot
# drift between the two.
#
# The emitter checkout is CIRISServer at the ref VENDORING.md §1 records as
# the last merged state -- the Rust that emits the ids our bundles must
# define. It is pinned there, not to main, so the grade is against what this
# tree was reconciled with.
#
#     GATES_KEEP_GOING=1 bash packaging/gates.sh   # every failure in one run, not only the first
set -euo pipefail
if [ -n "${GATES_KEEP_GOING:-}" ]; then
    set +e
    failed=0
    trap 'failed=$((failed + 1)); echo "GATE-FAIL: $BASH_COMMAND"' ERR
    trap '[ "$failed" = 0 ] || { echo "[FAIL] $failed gate(s) failed"; exit 1; }' EXIT
fi
cd "$(dirname "$0")/.."

EMITTERS="${1:-${CIRIS_EMITTERS:-${TMPDIR:-/tmp}/ciris-emitters}}"
ref="$(python3 packaging/check_vendoring.py --merged-ref CIRISServer)"

# `--merged-ref` is a commit sha, so this fetches the sha itself (GitHub serves
# reachable commits by sha) rather than guessing a tag name for it.
fetch_pin() {
    git -C "$EMITTERS" fetch -q --depth 1 origin "$ref"
    git -C "$EMITTERS" checkout -q --detach FETCH_HEAD
}
if [ ! -e "$EMITTERS/.git" ]; then
    echo "emitters: fetching CIRISAI/CIRISServer@$ref -> $EMITTERS"
    mkdir -p "$EMITTERS"
    git -C "$EMITTERS" init -q
    git -C "$EMITTERS" remote add origin https://github.com/CIRISAI/CIRISServer
    fetch_pin
elif [ -z "${1:-}" ] && [ "$(git -C "$EMITTERS" rev-parse HEAD)" != "$ref" ]; then
    echo "emitters: $EMITTERS is not at the pin $ref -- refetching"
    fetch_pin
fi

python3 packaging/check_vendoring.py
python3 compat/validate.py
python3 packaging/check_pins.py
python3 client/tools/check_row_layout.py
python3 client/tools/check_poll_overlap.py --self-test
python3 client/tools/check_poll_overlap.py
python3 client/tools/check_safe_call_reads.py --self-test
python3 client/tools/check_safe_call_reads.py
python3 client/tools/check_reading_direction.py --self-test
python3 client/tools/check_reading_direction.py
python3 client/tools/check_disabled_press.py --self-test
python3 client/tools/check_disabled_press.py
python3 client/tools/check_string_values.py --self-test
python3 client/tools/check_string_values.py
python3 client/tools/check_test_vm_stop.py --self-test
python3 client/tools/check_test_vm_stop.py
python3 client/tools/check_test_rate_reset.py --self-test
python3 client/tools/check_test_rate_reset.py
python3 client/tools/check_test_page_thread.py --self-test
python3 client/tools/check_test_page_thread.py
python3 client/tools/check_colour_literals.py
python3 client/tools/gen_dimension_table.py --check
python3 client/tools/gen_glyphs.py --check
python3 client/tools/gen_ios_push.py --self-test
python3 client/tools/gen_ios_push.py --check
for f in FSD/CSD/CSD-*.md; do
    python3 packaging/check_csd_v3.py "$f" --registry client/ceg/namespace_registry.json
done
# CSD/4: each plant red, the clean card green; the vendored catalogue matches its pin.
python3 packaging/check_csd4.py --self-test
python3 packaging/check_csd4.py --verify-pin
# The CSD roster is current, and no card sits on a reserved or retired number.
python3 packaging/gen_csd_roster.py --self-test
python3 packaging/gen_csd_roster.py --check
# The feature status page (docs/index.html) is what the cards, cases, flows and recorded runs produce.
python3 packaging/gen_status_page.py --self-test
python3 packaging/gen_status_page.py --check
# Every place a card and the code are known to disagree is declared in the card
# (csd:code_gaps) and still true of the tree; a closed gap must be deleted.
python3 packaging/check_csd_code_gaps.py --self-test
python3 packaging/check_csd_code_gaps.py
# Cards cite the mesh's formal model (CIRISConstitution, pinned in packaging/model/);
# a card's states, signers, policies and confirms must equal the pin's.
python3 packaging/check_csd_model.py --self-test
python3 packaging/check_csd_model.py --verify-pin
python3 packaging/check_csd_model.py
# Every route the client calls is SERVED by the server, for the edition it is called on
# (check_csd_routes joins card <-> code only; a route both agree on and the server lacks
# slipped through: POST /v1/self/age on 0.6). The route list is the pinned server's own,
# python/ciris_server/routes.tsv in the emitter checkout. Another one can be named instead:
# CIRIS_SERVER_WHEEL_DIR (a site-packages or unpacked wheel holding ciris_server/routes.tsv),
# CIRIS_SERVER_ROUTES (a `VERB /path` file), CIRIS_SERVER_OPENAPI, or, as a HEURISTIC strings scan,
# CIRIS_SERVER_BINARY (a native .so); and CIRIS_NODE_EDITION_ROUTES=1|2 (default 2).
python3 packaging/check_server_routes.py --self-test
ed="${CIRIS_NODE_EDITION_ROUTES:-2}"
if [ -n "${CIRIS_SERVER_WHEEL_DIR:-}" ]; then
    python3 packaging/check_server_routes.py --wheel-dir "$CIRIS_SERVER_WHEEL_DIR" ${CIRIS_SERVER_BINARY:+--binary "$CIRIS_SERVER_BINARY"} --edition "$ed"
elif [ -n "${CIRIS_SERVER_ROUTES:-}" ]; then
    python3 packaging/check_server_routes.py --routes "$CIRIS_SERVER_ROUTES" --edition "$ed"
elif [ -n "${CIRIS_SERVER_OPENAPI:-}" ]; then
    python3 packaging/check_server_routes.py --openapi "$CIRIS_SERVER_OPENAPI" --edition "$ed"
elif [ -n "${CIRIS_SERVER_BINARY:-}" ]; then
    python3 packaging/check_server_routes.py --binary "$CIRIS_SERVER_BINARY" --edition "$ed"
else
    python3 packaging/check_server_routes.py --routes "$EMITTERS/python/ciris_server/routes.tsv" --edition "$ed"
fi
# Every route a screen calls is cited in a CSD on that screen, and no two
# screens newly share a mutating route (the same card under two names).
python3 packaging/check_csd_routes.py --self-test
python3 packaging/check_csd_routes.py
python3 client/tools/check_localization_sync.py --self-test --server-src "$EMITTERS"
python3 client/tools/check_localization_sync.py --server-src "$EMITTERS" --strict
# The four below ran only in build.yml. PR #291 passed this file at the keyboard
# and failed CI on the string inventory, which is the gap this file exists to close.
python3 packaging/check_english_fragments.py --self-test
python3 packaging/check_english_fragments.py
# The localization lanes' red paths: a cut-off, unparseable or partial reply, a value still in
# English, a refusal and a rejection each fail the run with the keys named (CIRISClient#527).
# No call is made and nothing is written; .github/workflows/i18n-lane.yml runs it before every lane.
python3 localization/localize.py --self-test
# A person reads "this device" and "AI assistant"; "node" and "agent" stay only where
# packaging/person_words_technical.tsv says why (CIRISClient#381). Ratchet: packaging/person_words_baseline.tsv.
python3 packaging/check_person_words.py --self-test
python3 packaging/check_person_words.py
python3 packaging/check_issue_refs.py --self-test
python3 packaging/check_issue_refs.py
# A person is shown a name, "your <device>" or a stated fallback; a urn, key id or row hash never
# fills a title, a header or a sentence (CIRISClient#406). Ratchet: packaging/raw_ids_baseline.json.
python3 packaging/check_no_raw_ids.py --self-test
python3 packaging/check_no_raw_ids.py
python3 packaging/gen_string_inventory.py --self-test
python3 packaging/gen_string_inventory.py --server-src "$EMITTERS" --check
python3 client/tools/check_ui_drivable.py
# Every screen body scrolls on every branch, in a container /scroll can drive (heuristic; 0.6.15's
# People over an empty list). Ratchet: packaging/scroll_reach_baseline.json.
python3 packaging/check_scroll_reach.py --self-test
python3 packaging/check_scroll_reach.py
# CSD/5 without TLC: the model check needs a JVM and a jar, and stays build.yml's.
python3 packaging/check_csd5.py --self-test
python3 packaging/check_csd5.py
# A card whose screen is not built is a whole-card draft (`yaml csd5-draft:inputs|view|acts`), which the
# gate above does not read. The same Model and Explorer walk it here, with no baseline to excuse anything.
python3 packaging/check_csd5_drafts.py --self-test
python3 packaging/check_csd5_drafts.py
# The card -> test join. cases.json is what the gated cards generate (drift fails, like the TLA
# modules); every `csd-case:` marker in a test names a case a card declares (a test for something
# no card says is a card failure); cases no test covers are a ratchet (uncovered_cases_baseline.json).
python3 packaging/check_csd5.py --cases-check
python3 packaging/check_csd_cases.py --self-test
python3 packaging/check_csd_cases.py
[ "${failed:-0}" != 0 ] || echo "[OK] every release gate passed (emitters: CIRISServer@$ref)"
