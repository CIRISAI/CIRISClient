"""The cards bundle (packaging/cards_bundle.py, CIRISClient#431): the card runner's inputs as one release asset.

The claim the asset makes is that a consumer can plan a first run from the unpacked zip ALONE. So the planning here
runs in a separate interpreter (`-I`: no PYTHONPATH, no user site, no script directory on the path), with the
unpacked directory as its working directory and a manifest built from the bundle's own fragment, through the same
entry the harness uses (ciris_harness.card_plan over csd_engine). It must load the card model from the unpacked
directory and no module of this checkout.
"""

from __future__ import annotations

import json
import subprocess
import sys
import zipfile
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "packaging"))
import cards_bundle as cb  # noqa: E402

# `model`: Next on Your agent waits for one (harness run 50896525601); a with-AI leg gives it (`mock-model` on the mock).
TEXTS = {"username": "qaadmin", "password": "QaAdmin!2345", "label": "gate", "name": "gate", "import_dir": "/media/usb",
         "model": "mock-model"}

PLAN = r"""
import json, sys
from pathlib import Path
from ciris_harness import harness_config as hc, card_plan as cp
here = Path.cwd().resolve()
cfg = hc.HarnessConfig.resolve(manifest=here / "ciris-harness.json", search=False)
hc.use(cfg)
j = cp.Journey(cfg=cfg)
out = {}
for end in ("new_id", "new_id_with_agent"):
    t = cp.plan(j, end, texts=json.loads(sys.argv[1]))
    out[end] = {"cards": t.cards, "steps": len(t.steps), "text_keys": t.text_keys}
files = sorted(str(Path(m.__file__).resolve()) for m in list(sys.modules.values()) if getattr(m, "__file__", None))
out["model"] = str(Path(sys.modules["check_csd5"].__file__).resolve())
out["repo_modules"] = [f for f in files if f.startswith(sys.argv[2])]
out["bundle_modules"] = [f for f in files if f.startswith(str(here))]
print(json.dumps(out))
"""


@pytest.fixture(scope="module")
def built(tmp_path_factory) -> Path:
    out = tmp_path_factory.mktemp("bundle") / "cards.zip"
    cb.build(ROOT, out, allow_dirty=True)
    return out


def test_the_card_runner_plans_new_id_from_the_unpacked_zip_alone(built: Path, tmp_path: Path) -> None:
    unpacked = tmp_path / "unpacked"
    with zipfile.ZipFile(built) as z:
        z.extractall(unpacked)
    fragment = json.loads((unpacked / cb.FRAGMENT).read_text())
    assert set(fragment) == set(cb.MEMBERS)
    (unpacked / "ciris-harness.json").write_text(json.dumps({"harness": 2, "host": "bundle-test", **fragment}))
    assert not str(unpacked.resolve()).startswith(str(ROOT.resolve()))
    r = subprocess.run([sys.executable, "-I", "-c", PLAN, json.dumps(TEXTS), str(ROOT.resolve()) + "/"],
                       cwd=unpacked, capture_output=True, text=True, timeout=600)
    assert r.returncode == 0, r.stderr[-4000:]
    out = json.loads(r.stdout.strip().splitlines()[-1])
    assert out["model"] == str((unpacked / cb.MEMBERS["card_model"]).resolve())
    assert out["repo_modules"] == [], "a module of this checkout was loaded: " + ", ".join(out["repo_modules"])
    for end in ("new_id", "new_id_with_agent"):
        assert out[end]["cards"] == ["CSD-083", "CSD-147"], out[end]
        assert out[end]["steps"] > 0
    assert out["new_id_with_agent"]["text_keys"] == ["confirm", "model", "name", "password", "username"]


def test_the_manifest_names_this_commit_and_version_and_every_file(built: Path) -> None:
    with zipfile.ZipFile(built) as z:
        names = z.namelist()
        manifest = json.loads(z.read(cb.MANIFEST))
    assert names == sorted(names)
    assert manifest["bundle"] == cb.BUNDLE_VERSION
    assert manifest["client_version"] == (ROOT / "VERSION").read_text().strip()
    assert manifest["commit"] == cb.git(ROOT, "rev-parse", "HEAD").strip()
    assert set(manifest["files"]) == set(names) - {cb.MANIFEST}
    for rel in cb.MEMBERS.values():
        assert rel in names or any(n.startswith(rel + "/") for n in names), rel
    assert any(n.startswith("testing/flows/") for n in names)
    assert "packaging/check_csd_routes.py" in names, "check_csd5 imports it; the scan must find it"
    assert cb.verify(built) == []


def test_two_builds_are_byte_identical(built: Path, tmp_path: Path) -> None:
    again = tmp_path / "again.zip"
    cb.build(ROOT, again, allow_dirty=True)
    assert again.read_bytes() == built.read_bytes()


def test_verify_refuses_a_tampered_file(built: Path, tmp_path: Path) -> None:
    bad = tmp_path / "tampered.zip"
    victim = cb.MEMBERS["registry"]
    with zipfile.ZipFile(built) as src, zipfile.ZipFile(bad, "w") as dst:
        for info in src.infolist():
            data = src.read(info)
            dst.writestr(info, data + b" " if info.filename == victim else data)
    problems = cb.verify(bad)
    assert problems == [f"{victim}: sha256 differs from {cb.MANIFEST}"]
    assert cb.main(["--verify", str(bad)]) == 1


def test_verify_refuses_a_stray_file_and_a_missing_fragment_path(built: Path, tmp_path: Path) -> None:
    bad = tmp_path / "stray.zip"
    with zipfile.ZipFile(built) as src, zipfile.ZipFile(bad, "w") as dst:
        for info in src.infolist():
            if not info.filename.startswith("testing/gate/dials/"):
                dst.writestr(info, src.read(info))
        dst.writestr("extra.py", b"print('hi')\n")
    problems = cb.verify(bad)
    assert "extra.py: in the zip, not listed in manifest.json" in problems
    assert any("`dials` names" in p for p in problems), problems


def test_a_dirty_tree_is_refused_without_allow_dirty(tmp_path: Path) -> None:
    tree = tmp_path / "tree"
    tree.mkdir()
    subprocess.run(["git", "init", "-q", str(tree)], check=True)
    (tree / "VERSION").write_text("0.0.0\n")
    subprocess.run(["git", "-C", str(tree), "add", "VERSION"], check=True)
    subprocess.run(["git", "-C", str(tree), "-c", "user.name=t", "-c", "user.email=t@t", "commit", "-qm", "t"], check=True)
    (tree / "mobile").mkdir()
    (tree / "mobile/app.aar").write_text("not the bundle's\n")      # what publish.yml downloads first
    with pytest.raises(cb.BundleError, match="not a client tree"):   # past the dirty check
        cb.build(tree, tmp_path / "x.zip")
    (tree / "VERSION").write_text("0.0.1\n")
    with pytest.raises(cb.BundleError, match="dirty"):
        cb.build(tree, tmp_path / "x.zip")


def test_a_preview_names_its_stamped_version_and_verify_holds_it_to_that(tmp_path: Path) -> None:
    """preview.yml names every asset for `<VERSION>+preview.g<sha>`; the manifest must say the same string."""
    v = (ROOT / "VERSION").read_text().strip() + "+preview.gabc1234"
    out = tmp_path / f"ciris-client-{v}-cards.zip"
    assert cb.build(ROOT, out, allow_dirty=True, client_version=v)["client_version"] == v
    assert cb.verify(out, client_version=v) == []
    assert cb.main(["--verify", str(out), "--client-version", v]) == 0
    wrong = cb.verify(out, client_version=v + "x")
    assert len(wrong) == 1 and "client_version" in wrong[0], wrong
    assert cb.main(["--verify", str(out), "--client-version", v + "x"]) == 1
