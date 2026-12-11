"""H0: a run record names the engine that ran, from the installed distribution when it is this package, else
`git describe` of the tree the package sits in, else the declared `__version__`, and says which."""

from __future__ import annotations

import json
from importlib import metadata
from pathlib import Path

import ciris_harness
from ciris_harness import __main__ as cli
from ciris_harness import run_record as rr

HERE = Path(ciris_harness.__file__).resolve().parent


class _Dist:
    def __init__(self, version: str, location: Path, direct_url: dict | None = None):
        self.version, self._loc, self._du = version, location, direct_url

    def locate_file(self, rel):
        return self._loc / rel

    def read_text(self, name):
        return json.dumps(self._du) if name == "direct_url.json" and self._du is not None else None


def _missing(name):
    raise metadata.PackageNotFoundError(name)


def test_an_installed_wheel_of_this_package_names_its_metadata_version():
    d = _Dist("1.2.3", HERE.parent)                    # site-packages/ciris_harness/__init__.py is this file
    v = rr.engine_version(dist_lookup=lambda n: d, describe=lambda p: "never")
    assert (v["version"], v["from"], v["name"]) == ("1.2.3", "metadata", "ciris-harness")


def test_an_editable_install_of_this_tree_names_its_metadata_version():
    root = HERE.parents[1]                              # harness/, which `pip install -e harness` records
    d = _Dist("1.2.4", Path("/nowhere"), {"url": root.as_uri(), "dir_info": {"editable": True}})
    assert rr.engine_version(dist_lookup=lambda n: d, describe=lambda p: "never")["from"] == "metadata"


def test_another_copy_that_shares_the_name_is_not_believed():
    # An older ciris-harness installed elsewhere must not be written as the version of the in-tree engine.
    d = _Dist("0.0.1", Path("/elsewhere/site-packages"), {"url": "file:///elsewhere/src"})
    v = rr.engine_version(dist_lookup=lambda n: d, describe=lambda p: "v0.1.0-3-gabc1234")
    assert (v["version"], v["from"]) == ("v0.1.0-3-gabc1234", "git describe")


def test_not_installed_and_not_in_git_is_the_declared_version_said_so():
    v = rr.engine_version(dist_lookup=_missing, describe=lambda p: "")
    assert (v["version"], v["from"], v["declared"]) == (ciris_harness.__version__, "declared", ciris_harness.__version__)


def test_the_console_entry_prints_the_version(capsys):
    assert cli.main(["--version"]) == 0
    assert capsys.readouterr().out.strip() == f"ciris-harness {ciris_harness.__version__}"


def test_the_pyproject_reads_the_one_version_and_declares_the_entry():
    import re
    text = (HERE.parents[1] / "pyproject.toml").read_text(encoding="utf-8")
    assert 'name = "ciris-harness"' in text
    assert 'version = { attr = "ciris_harness.__version__" }' in text
    assert 'ciris-harness = "ciris_harness.__main__:main"' in text
    assert re.search(r'dependencies = \["PyYAML>=6"\]', text)
    assert 'requires-python = ">=3.10"' in text
