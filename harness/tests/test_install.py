"""The components a mesh job installs: exactly what `resolve` decided, each into its own venv, checked after (the
version the binary says, the file's sha256). `build:` and `edge:` stay unimplemented by name. No network: every
process is a fake that records what it was asked."""

from __future__ import annotations

import hashlib
import subprocess
from pathlib import Path

import pytest

from ciris_harness import components as comp
from ciris_harness import install as inst


class Fake:
    """subprocess.run, recorded; a venv's pip install drops a ciris-server console script that says `says`."""

    def __init__(self, says="0.6.7", fail=None, wheel=None):
        self.calls, self.says, self.fail, self.wheel = [], says, fail, wheel

    def __call__(self, cmd, **kw):
        self.calls.append([str(c) for c in cmd])
        line = " ".join(str(c) for c in cmd)
        if self.fail and self.fail in line:
            return subprocess.CompletedProcess(cmd, 1, "", f"refused: {self.fail}")
        if cmd[1:3] == ["-m", "venv"]:
            b = Path(cmd[3]) / "bin"
            b.mkdir(parents=True, exist_ok=True)
            (b / "python").write_text("", encoding="utf-8")
        elif "download" in cmd and self.wheel:
            d = Path(cmd[cmd.index("-d") + 1])
            (d / self.wheel[0]).write_bytes(self.wheel[1])
        elif "install" in cmd:
            venv = Path(cmd[0]).parent.parent
            (venv / "bin" / "ciris-server").write_text("", encoding="utf-8")
        elif cmd[-1] == "--version":
            return subprocess.CompletedProcess(cmd, 0, f"ciris-server {self.says}\npersist x\n", "")
        return subprocess.CompletedProcess(cmd, 0, "", "")


def ident(**kw) -> dict:
    return comp.Component(**{"name": "server", "spec": "v0.6.7", "form": "tag", "version": "v0.6.7",
                             "detail": {"pypi": "0.6.7"}, **kw}).as_dict()


def test_a_release_tag_is_pip_installed_at_its_pypi_version_and_checked(tmp_path):
    run = Fake()
    got = inst.install_one(ident(), tmp_path, run=run)
    assert got.status == inst.INSTALLED and got.version == "0.6.7" and got.bin.endswith("bin/ciris-server")
    assert any(c[-1] == "ciris-server==0.6.7" for c in run.calls)
    assert got.detail["says"] == "0.6.7"


def test_an_install_that_says_another_version_failed(tmp_path):
    got = inst.install_one(ident(), tmp_path, run=Fake(says="0.6.6"))
    assert got.status == inst.FAILED and "says 0.6.6" in got.note and "resolved 0.6.7" in got.note


def test_pypi_files_are_checked_against_the_digest_resolve_recorded(tmp_path):
    data = b"wheel bytes"
    good = hashlib.sha256(data).hexdigest()
    c = ident(spec="pypi:0.6.7", form="pypi", version="0.6.7",
              detail={"pypi": "0.6.7", "files": [{"filename": "ciris_server-0.6.7-x.whl", "sha256": good}]})
    assert inst.install_one(c, tmp_path / "a", run=Fake(wheel=("ciris_server-0.6.7-x.whl", data))).status == inst.INSTALLED
    bad = inst.install_one(c, tmp_path / "b", run=Fake(wheel=("ciris_server-0.6.7-x.whl", b"other")))
    assert bad.status == inst.FAILED and "resolve recorded" in bad.note


def test_a_wheel_url_is_fetched_again_and_refused_on_a_digest_change(tmp_path):
    data = b"w"
    c = ident(spec="wheel:...", form="wheel", version="0.6.7",
              detail={"url": "https://h/ciris_server-0.6.7-x.whl", "sha256": hashlib.sha256(data).hexdigest(),
                      "filename": "ciris_server-0.6.7-x.whl"})
    assert inst.install_one(c, tmp_path / "a", run=Fake(), fetch=lambda u: data).status == inst.INSTALLED
    got = inst.install_one(c, tmp_path / "b", run=Fake(), fetch=lambda u: b"moved")
    assert got.status == inst.FAILED and "no longer has the sha256" in got.note


def test_a_candidate_comes_from_its_release_assets_never_an_index_alone(tmp_path):
    run = Fake()
    c = ident(spec="test-0.6.8-ab12cd34", form="candidate", version="test-0.6.8-ab12cd34", detail={"pypi": "0.6.8"})
    got = inst.install_one(c, tmp_path, run=Fake(says="0.6.8"))
    assert got.status == inst.INSTALLED
    run = Fake(says="0.6.8")
    inst.install_one(c, tmp_path / "x", run=run)
    assert run.calls[1][:3] == ["gh", "release", "download"] and "--find-links" in run.calls[2]


@pytest.mark.parametrize("c, status, why", [
    (dict(spec="build:main", form="build", version="ffff", detail={"ref": "main"}), inst.UNIMPLEMENTED,
     "needs a build from source"),
    (dict(name="edge", spec="1af9a23", form="edge", status=comp.UNIMPLEMENTED, note="edge at a rev needs"),
     inst.UNIMPLEMENTED, "edge at a rev needs"),
    (dict(name="client", spec="pin", form="pin"), inst.UNUSED, "platform job"),
    (dict(name="agent", spec="none", form="none", status=comp.UNUSED), inst.UNUSED, ""),
])
def test_what_is_not_installed_here_says_why(tmp_path, c, status, why):
    got = inst.install_one(ident(**c), tmp_path, run=Fake())
    assert got.status == status and why in got.note


def test_a_failed_pip_install_is_failed_by_name(tmp_path):
    got = inst.install_one(ident(), tmp_path, run=Fake(fail="ciris-server==0.6.7"))
    assert got.status == inst.FAILED and "refused" in got.note


def test_a_local_binary_is_recorded_as_local_never_as_the_release(tmp_path):
    got = inst.install({"server": ident()}, tmp_path, local={"server": "/bin/echo"}, run=Fake(says="0.6.7"))
    assert got["server"].status == inst.LOCAL and "not the resolved release" in got["server"].note
    assert (tmp_path / inst.STATE).is_file()
