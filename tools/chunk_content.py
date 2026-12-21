#!/usr/bin/env python3
"""Compare chunk *terrain content* between two snapshots, ignoring volatile NBT.

Byte-comparing a chunk proves the file changed, not that the world changed:
Minecraft rewrites a chunk whenever it is loaded and re-saved (status upgrade,
lighting, entity ticks), so every chunk near spawn can change bytes while every
block stays exactly where the player left it.

What must not change is the terrain a player stands on:

  * the four heightmaps (WORLD_SURFACE, OCEAN_FLOOR, MOTION_BLOCKING, ...)
  * every section's block-state palette and packed indices
  * the section Y levels that exist

That is what this hashes. Entity, ticking, block-entity and light data are
deliberately excluded, because a migration is not allowed to move those either
but they change on every save for reasons that have nothing to do with it.

Usage:
    python3 tools/chunk_content.py <world> > before.txt
    ... migrate ...
    python3 tools/chunk_content.py <world> > after.txt
    python3 tools/chunk_content.py --compare before.txt after.txt
"""

from __future__ import annotations

import glob
import hashlib
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from verify_world import parse_nbt, read_chunk_nbt  # noqa: E402


def content_digest(root: dict) -> str:
    """Hash only the parts of a chunk that describe terrain."""
    h = hashlib.sha256()
    heightmaps = root.get("Heightmaps") or {}
    for name in sorted(heightmaps):
        values = heightmaps[name]
        h.update(name.encode())
        # Long arrays are the packed heightmap content, which is the actual data.
        h.update(repr(values if not isinstance(values, bytes) else values).encode())
    for section in sorted(root.get("sections", []), key=lambda s: s.get("Y", 0)):
        h.update(f"Y{section.get('Y')}".encode())
        states = section.get("block_states")
        if states:
            h.update(repr(states.get("palette")).encode())
            data = states.get("data")
            h.update(repr(data).encode())
    return h.hexdigest()


def snapshot(world: str) -> dict[tuple[int, int], str]:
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
            out[(root["xPos"], root["zPos"])] = content_digest(root)
    return out


def load(path: str) -> dict[tuple[int, int], str]:
    out: dict[tuple[int, int], str] = {}
    with open(path, encoding="utf-8") as fh:
        for line in fh:
            parts = line.split()
            if len(parts) == 3:
                out[(int(parts[0]), int(parts[1]))] = parts[2]
    return out


def main(argv: list[str]) -> int:
    if not argv:
        print(__doc__)
        return 2
    if argv[0] == "--compare":
        before = load(argv[1])
        after = load(argv[2])
        changed = [k for k in before if k in after and after[k] != before[k]]
        missing = [k for k in before if k not in after]
        new = [k for k in after if k not in before]
        print(f"before : {len(before)} chunk(s)")
        print(f"after  : {len(after)} chunk(s)")
        print(f"new    : {len(new)} chunk(s)")
        print(f"changed terrain: {len(changed)} chunk(s)")
        print(f"missing: {len(missing)} chunk(s)")
        for k in changed[:15]:
            print(f"  CHANGED {k[0]},{k[1]}")
        for k in missing[:10]:
            print(f"  MISSING {k[0]},{k[1]}")
        if changed or missing:
            print("result: FAILED — pre-existing terrain content changed")
            return 1
        print("result: OK — every pre-existing chunk's terrain is identical")
        return 0

    for (x, z), digest in sorted(snapshot(argv[0]).items()):
        print(f"{x} {z} {digest}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
