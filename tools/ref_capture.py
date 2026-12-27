#!/usr/bin/env python3
"""
Captures a reference fixture from a generated world: per-column height,
surface block, soil depth, top blocks, biome and below-surface air count.

Used for BOTH sides of the parity gate:
  - reference: 1.21.1 + Larion v4.3.0 world (ref-1211 env)
  - candidate: our 26.3 world (dev/trial server)

Usage:
    python3 tools/ref_capture.py <world_root> --out fixture.json \
        [--step 1024] [--radius 2048] [--columns extra.json] \
        [--seed N] [--label TEXT]
"""

import argparse
import json
import sys
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from mcreader import (column_biome, column_blocks, decode_heightmap,
                      find_world_dir, iter_chunk_nbt, bits_for_height)  # noqa: E402
from parity_check import is_feature  # noqa: E402  (feature blocks differ between versions)

MIN_Y = -128
HEIGHT = 640
SOIL = {
    "minecraft:dirt", "minecraft:grass_block", "minecraft:coarse_dirt",
    "minecraft:podzol", "minecraft:mycelium", "minecraft:mud",
    "minecraft:sand", "minecraft:red_sand", "minecraft:gravel",
    "minecraft:rooted_dirt", "minecraft:moss_block", "minecraft:snow_block",
    "minecraft:calcite", "minecraft:terracotta", "minecraft:white_terracotta",
    "minecraft:orange_terracotta", "minecraft:red_sandstone",
    "minecraft:sandstone", "minecraft:packed_ice", "minecraft:ice",
    "minecraft:snow", "minecraft:powder_snow",
}
STONE = {
    "minecraft:stone", "minecraft:deepslate", "minecraft:andesite",
    "minecraft:diorite", "minecraft:granite", "minecraft:tuff",
    "minecraft:calcite",
}


def grid_coords(step, radius):
    return [(x, z) for x in range(-radius, radius + 1, step)
            for z in range(-radius, radius + 1, step)]


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("world", type=Path)
    ap.add_argument("--out", type=Path, required=True)
    ap.add_argument("--step", type=int, default=1024)
    ap.add_argument("--radius", type=int, default=2048)
    ap.add_argument("--columns", type=Path, default=None,
                    help="extra column list JSON [{x,z}, ...]")
    ap.add_argument("--seed", type=int, default=None)
    ap.add_argument("--label", default="")
    ap.add_argument("--soil-walk", type=int, default=16,
                    help="blocks inspected below the surface for soil depth")
    ap.add_argument("--air-walk", type=int, default=0,
                    help="if >0, count air cells from surface down this many "
                         "blocks (cave signal; slow)")
    args = ap.parse_args()

    region = find_world_dir(args.world)
    bits = bits_for_height(HEIGHT)

    wanted = set(grid_coords(args.step, args.radius))
    if args.columns and args.columns.is_file():
        for e in json.loads(args.columns.read_text()):
            wanted.add((int(e["x"]), int(e["z"])))

    # index heightmaps + chunk roots by chunk: only the columns this capture
    # reads - a whole world's chunk NBTs do not fit in memory next to a server.
    wanted_chunks = {(x >> 4, z >> 4) for x, z in wanted}
    chunks = {}
    for cx, cz, root in iter_chunk_nbt(region):
        if (cx, cz) in wanted_chunks:
            chunks[(cx, cz)] = root

    print(f"[capture] {len(chunks)} chunks, {len(wanted)} wanted columns")

    columns = []
    missing = []
    for wx, wz in sorted(wanted):
        cx, cz = wx >> 4, wz >> 4
        root = chunks.get((cx, cz))
        if root is None:
            missing.append((wx, wz))
            continue
        hm_ws = root.get("Heightmaps", {}).get("WORLD_SURFACE")
        hm_gr = root.get("Heightmaps", {}).get("OCEAN_FLOOR_WG")
        if not hm_ws:
            missing.append((wx, wz))
            continue
        values = decode_heightmap(hm_ws, bits, MIN_Y)
        if values is None:
            missing.append((wx, wz))
            continue
        ground_values = decode_heightmap(hm_gr, bits, MIN_Y) if hm_gr else None
        lx, lz = wx & 15, wz & 15
        idx = (lz << 4) | lx
        surface_y = values[idx]
        # geology is measured by walking down from WORLD_SURFACE and skipping
        # feature blocks (leaves, grass, snow layers, ...): tree/flower
        # placement differs between versions, so any feature-contaminated
        # height or surface would be comparison noise, not a worldgen delta
        block_cache = {}
        walk = max(args.soil_walk + 8, 24)
        raw_blocks = column_blocks(root, MIN_Y, lx, lz, surface_y,
                                   walk, cache=block_cache)
        ys = [surface_y - 1 - i for i in range(len(raw_blocks))]
        geology = [(y, b) for y, b in zip(ys, raw_blocks)
                   if not is_feature(b)]
        ground_y = (geology[0][0] + 1) if geology else surface_y
        top_blocks = [b for _, b in geology[:args.soil_walk]]
        soil = 0
        for b in top_blocks:
            if b in STONE:
                break
            if b in SOIL:
                soil += 1
            else:
                break
        air = None
        if args.air_walk > 0:
            deep = column_blocks(root, MIN_Y, lx, lz, ground_y,
                                 args.air_walk, cache=block_cache)
            air = sum(1 for b in deep
                      if b in ("minecraft:air", "minecraft:cave_air",
                               "minecraft:void_air"))
        biome = column_biome(root, lx, lz, max(ground_y - 1, MIN_Y))
        columns.append({
            "x": wx, "z": wz, "height": surface_y, "ground": ground_y,
            "surface": top_blocks[0] if top_blocks else None,
            "soil": soil,
            "top": top_blocks,
            "biome": biome,
            "air": air,
        })

    fixture = {
        "meta": {
            "label": args.label,
            "seed": args.seed,
            "world": str(args.world),
            "contract": {"min_y": MIN_Y, "height": HEIGHT},
            "grid": {"step": args.step, "radius": args.radius},
            "captured": time.strftime("%Y-%m-%dT%H:%M:%S"),
            "columns": len(columns),
            "missing": len(missing),
        },
        "columns": columns,
        "missing_columns": missing,
    }
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(fixture, indent=1))
    print(f"[capture] wrote {args.out}: {len(columns)} columns, "
          f"{len(missing)} missing")
    if missing[:10]:
        print(f"[capture] first missing: {missing[:10]}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
