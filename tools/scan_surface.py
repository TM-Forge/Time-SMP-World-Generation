#!/usr/bin/env python3
"""
P0 bug hunt: scan a world's surface to find columns matching the two bug
screenshots (bare-stone high ground, grass-over-stone-terraces) and print a
candidate coordinate set for /twg probe and the reference capture.

Usage:
    python3 tools/scan_surface.py <world_root> [--min-high 180] [--top 40]
"""

import argparse
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from mcreader import (column_blocks, decode_heightmap, find_world_dir,
                      iter_chunk_nbt)  # noqa: E402

SOIL = {
    "minecraft:dirt", "minecraft:grass_block", "minecraft:coarse_dirt",
    "minecraft:podzol", "minecraft:mycelium", "minecraft:mud",
    "minecraft:sand", "minecraft:red_sand", "minecraft:gravel",
    "minecraft:rooted_dirt", "minecraft:moss_block", "minecraft:snow_block",
    "minecraft:calcite", "minecraft:terracotta", "minecraft:white_terracotta",
    "minecraft:orange_terracotta", "minecraft:red_sandstone",
    "minecraft:sandstone", "minecraft:packed_ice", "minecraft:ice",
}
STONE_FAMILY = {
    "minecraft:stone", "minecraft:deepslate", "minecraft:andesite",
    "minecraft:diorite", "minecraft:granite", "minecraft:tuff",
    "minecraft:calcite", "minecraft:snow_block",
}


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("world", type=Path)
    ap.add_argument("--min-high", type=int, default=180,
                    help="columns above this Y are candidates for the bare-stone bug")
    ap.add_argument("--top", type=int, default=40, help="candidates per class")
    ap.add_argument("--out", type=Path, default=None)
    args = ap.parse_args()

    region = find_world_dir(args.world)
    min_y = -128
    height = 640
    bits = 1
    while (1 << bits) < height + 1:
        bits += 1

    bare = []      # (height, x, z, surface, soil_depth, slope)
    terraces = []  # grass top with steep slope nearby (pic 1 flavour)
    control = []   # normal grassland
    total = 0
    missing_hm = 0

    for cx, cz, root in iter_chunk_nbt(region):
        block_cache = {}  # decoded sections shared by all 256 columns
        hm = root.get("Heightmaps", {}).get("WORLD_SURFACE")
        if not hm:
            missing_hm += 1
            continue
        values = decode_heightmap(hm, bits, min_y)
        if values is None:
            missing_hm += 1
            continue
        # local coords: value index is z-major (z * 16 + x)
        for i, surface_y in enumerate(values):
            total += 1
            lx, lz = i % 16, i // 16
            wx, wz = cx * 16 + lx, cz * 16 + lz
            blocks = column_blocks(root, min_y, lx, lz, surface_y, 24,
                                    cache=block_cache)
            top = blocks[0]
            # soil depth: how many of the top blocks are non-stone
            soil = 0
            for b in blocks:
                if b in STONE_FAMILY and b != "minecraft:snow_block":
                    break
                if b in SOIL:
                    soil += 1
                else:
                    break
            # slope: max |dh| over 4 neighbours (same chunk only, cheap)
            slope = 0
            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                nx, nz = lx + dx, lz + dz
                if 0 <= nx < 16 and 0 <= nz < 16:
                    slope = max(slope, abs(surface_y - values[nz * 16 + nx]))

            if surface_y > args.min_high and soil == 0 and top in STONE_FAMILY:
                bare.append((surface_y, wx, wz, top, slope))
            elif (surface_y > 140 and top in SOIL and slope >= 6
                  and "minecraft:stone" in blocks[:12]):
                terraces.append((surface_y, wx, wz, top, slope))
            elif 62 < surface_y < 160 and soil >= 3 and top in (
                    "minecraft:grass_block", "minecraft:dirt"):
                control.append((surface_y, wx, wz, top, slope))

    bare.sort(reverse=True)
    terraces.sort(key=lambda t: -t[4])
    control.sort()

    print(f"scanned {total} columns ({missing_hm} without heightmap) in {region}")
    print(f"bare-stone high  : {len(bare)}")
    print(f"steep+soil+stone : {len(terraces)}")
    print(f"control grassland: {len(control)}")

    def show(label, rows):
        print(f"\n== {label} ==")
        for y, x, z, top, slope in rows[:args.top]:
            print(f"  ({x}, {z})  y={y}  top={top.split(':')[-1]}  slope={slope}")

    show("bare stone (bug pic 2 style)", bare)
    show("steep soil over stone (bug pic 1 style)", terraces)
    show("control", control[:10])

    result = {
        "world": str(args.world),
        "bare_stone": [{"x": x, "y": y, "z": z, "top": t, "slope": s}
                       for y, x, z, t, s in bare[:args.top]],
        "terraces": [{"x": x, "y": y, "z": z, "top": t, "slope": s}
                     for y, x, z, t, s in terraces[:args.top]],
        "control": [{"x": x, "y": y, "z": z, "top": t, "slope": s}
                    for y, x, z, t, s in control[:10]],
    }
    out = args.out or Path("/tmp/opencode/bug_candidates.json")
    out.write_text(json.dumps(result, indent=2))
    print(f"\nwrote {out}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
