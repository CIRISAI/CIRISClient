"""The package's own tests run against this tree's source, installed or not (`pip install -e .` also works)."""

import sys
from pathlib import Path

SRC = str(Path(__file__).resolve().parents[1] / "src")
if SRC not in sys.path:
    sys.path.insert(0, SRC)
