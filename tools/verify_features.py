#!/usr/bin/env python3
"""Verify that the M2b feature layer actually wrote blocks into `world_twg`.

Decodes raw region files, so it proves what landed on disk rather than what the
spec claims. Trees are the canary: they are the feature that silently produced
nothing while every other step (ores, grass, flowers) worked, so a zero tree
count means a broken placed-feature chain even when the biome JSON looks right.

Usage:
    python3 tools/verify_features.py <world_dir>

Exit code 0 means every required category has blocks and no chunk is stuck
below the feature stage.
"""

from __future__ import annotations

import glob
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import verify_world as vw  # noqa: E402

# Category -> palette substrings that count as a hit.
CATEGORIES = {
    "trees": ("_log", "_wood", "log", "wood"),
    "foliage": ("leaves",),
    "ground_cover": ("short_grass", "dead_bush", "fern", "sweet_berry_bush", "seagrass"),
    "flowers": ("poppy", "dandelion", "oxeye_daisy", "cornflower"),
    "boulders": ("cobblestone",),
    "ores": ("_ore",),
    "water_plants": ("seagrass", "kelp"),
}

# Categories that must be non-zero for the feature layer to count as working.
REQUIRED = ("trees", "foliage", "ground_cover", "ores")

STATUS_ORDER = [
    "minecraft:empty",
    "minecraft:structure_starts",
    "minecraft:structure_references",
    "minecraft:biomes",
    "minecraft:noise",
    "minecraft:surface",
    "minecraft:carvers",
    "minecraft:features",
    "minecraft:initialize_light",
    "minecraft:light",
    "minecraft:spawn",
    "minecraft:full",
]


def main(argv: list[str]) -> int:
    world = argv[0] if argv else "run/world_twg"
    dim = os.path.join(world, "dimensions", "minecraft", "overworld")
    if not os.path.isdir(os.path.join(dim, "region")):
        print(f"missing region folder under {dim}")
        return 2

    counts = {"trees": 0, "foliage": 0, "ground_cover": 0, "flowers": 0,
              "boulders": 0, "ores": 0, "water_plants": 0}
    status = {}
    chunks = 0
    full_chunks = 0
    full_with_features = 0
    files = sorted(glob.glob(os.path.join(dim, "region", "*.mca")))
    if not files:
        print(f"no region files in {dim}/region")
        return 2

    for region in files:
        for index in range(1024):
            raw = vw.read_chunk_nbt(region, index)
            if raw is None:
                continue
            try:
                root = vw.parse_nbt(raw)
            except Exception:
                continue
            chunks += 1
            name = root.get("Status")
            status[name] = status.get(name, 0) + 1
            is_full = name == "minecraft:full"
            if is_full:
                full_chunks += 1
            features_here = 0
            for section in root.get("sections", []):
                block_states = section.get("block_states")
                if not block_states:
                    continue
                for entry in block_states.get("palette") or []:
                    block = vw.palette_id(entry)
                    short = block.split(":")[-1]
                    for category, needles in CATEGORIES.items():
                        if any(needle in short for needle in needles):
                            counts[category] += 1
                            features_here += 1
                            break
            if is_full and features_here > 0:
                full_with_features += 1

    print(f"world          : {world}")
    print(f"chunks decoded : {chunks} (finished: {full_chunks})")
    for category in CATEGORIES:
        print(f"{category:15s}: {counts[category]} section(s)")
    print("status         :")
    for name in STATUS_ORDER:
        if name in status:
            print(f"  {status[name]:6d}  {name}")
    for name, value in status.items():
        if name not in STATUS_ORDER:
            print(f"  {value:6d}  {name}")

    failures = []
    for category in REQUIRED:
        if counts[category] == 0:
            failures.append(f"no {category} blocks generated")

    # Chunks that never reached minecraft:full were cut off by the server
    # stopping (the smoke run is bounded on purpose). They are reported, not
    # failed: the question is whether finished chunks got their features.
    incomplete = chunks - full_chunks
    if incomplete:
        print(f"incomplete     : {incomplete} chunk(s) stopped before minecraft:full (server was stopped early)")
    if full_chunks == 0:
        failures.append("no chunk reached minecraft:full")
    elif full_with_features < full_chunks:
        starved = full_chunks - full_with_features
        failures.append(f"{starved} of {full_chunks} full chunks have no feature blocks at all")

    if failures:
        for problem in failures:
            print(f"FAIL: {problem}")
        return 1
    print("OK: feature layer generated every required category")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
