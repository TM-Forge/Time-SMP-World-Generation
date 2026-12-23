#!/usr/bin/env python3
"""
Regenerate the data-pin manifest inside spec/world.json.

The manifest is the sha256 of every file this mod ships under
src/main/resources/data/** (both namespaces). The runtime guard
(studio.timeandtime.worldgen.guard.DataPin) re-hashes the shipped tree at
mod init and refuses to start on any mismatch, so this script must be run
whenever a data file changes, and the updated spec committed.

Usage:  python3 tools/gen_datapin.py
"""

import hashlib
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DATA = ROOT / "src/main/resources/data"
SPEC = ROOT / "spec/world.json"


def main() -> int:
    if not DATA.is_dir():
        print(f"data directory not found: {DATA}", file=sys.stderr)
        return 2

    files = {}
    for path in sorted(DATA.rglob("*")):
        if not path.is_file():
            continue
        rel = path.relative_to(DATA).as_posix()
        files[rel] = hashlib.sha256(path.read_bytes()).hexdigest()

    if not files:
        print("no data files found — refusing to write an empty manifest", file=sys.stderr)
        return 1

    spec = json.loads(SPEC.read_text())
    spec["manifest"] = {"count": len(files), "files": files}
    SPEC.write_text(json.dumps(spec, indent=2, ensure_ascii=False) + "\n")

    print(f"manifest written: {len(files)} file(s) -> {SPEC.relative_to(ROOT)}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
