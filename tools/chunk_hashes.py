#!/usr/bin/env python3
"""Per-chunk content hashes, for proving a migration never rewrites old terrain.

A region file is a 32x32 container, so adding a band chunk rewrites the container
even when every old chunk inside it is untouched. Comparing whole files therefore
proves nothing; comparing chunk payloads proves the thing that matters.

Usage:
    python3 tools/chunk_hashes.py <world> > before.txt
    ... run the migration ...
    python3 tools/chunk_hashes.py <world> > after.txt
    python3 tools/chunk_hashes.py --compare before.txt after.txt

Each line is `<chunkX> <chunkZ> <sha256>`. `--compare` exits 0 only when every
chunk present in the "before" file is present in "after" with the same hash, and
prints any chunk that changed or disappeared.
"""

from __future__ import annotations

import glob
import hashlib
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from verify_world import parse_nbt, read_chunk_nbt  # noqa: E402


def chunk_hashes(world: str) -> dict[tuple[int, int], str]:
    regions = sorted(glob.glob(os.path.join(world, "dimensions/minecraft/overworld/region/*.mca")))
    if not regions:
        raise SystemExit(f"no region files under {world}")
    out: dict[tuple[int, int], str] = {}
    for region in regions:
        for index in range(1024):
            raw = read_chunk_nbt(region, index)
            if raw is None:
                continue
            root = parse_nbt(raw)
            key = (root["xPos"], root["zPos"])
            # Hash the payload Minecraft wrote, not the container: this is exactly
            # "the bytes of this chunk did not change".
            out[key] = hashlib.sha256(raw).hexdigest()
    return out


def load(path: str) -> dict[tuple[int, int], str]:
    out: dict[tuple[int, int], str] = {}
    with open(path, encoding="utf-8") as fh:
        for line in fh:
            parts = line.split()
            if len(parts) != 3:
                continue
            out[(int(parts[0]), int(parts[1]))] = parts[2]
    return out


def main(argv: list[str]) -> int:
    if not argv:
        print(__doc__)
        return 2

    if argv[0] == "--compare":
        if len(argv) < 3:
            print("--compare needs <before> <after>")
            return 2
        before = load(argv[1])
        after = load(argv[2])
        changed = [k for k in before if k in after and after[k] != before[k]]
        missing = [k for k in before if k not in after]
        new = [k for k in after if k not in before]
        print(f"before: {len(before)} chunk(s)")
        print(f"after : {len(after)} chunk(s)")
        print(f"new   : {len(new)} chunk(s)")
        print(f"changed: {len(changed)} chunk(s)")
        print(f"missing: {len(missing)} chunk(s)")
        for k in changed[:10]:
            print(f"  CHANGED {k[0]},{k[1]}  {before[k][:12]} -> {after[k][:12]}")
        for k in missing[:10]:
            print(f"  MISSING {k[0]},{k[1]}")
        if new:
            print("  (new chunks are expected: that is the band being generated)")
        if changed or missing:
            print("result: FAILED — old terrain was rewritten")
            return 1
        print("result: OK — every pre-existing chunk is byte-identical")
        return 0

    for (x, z), digest in sorted(chunk_hashes(argv[0]).items()):
        print(f"{x} {z} {digest}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
