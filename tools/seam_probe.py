#!/usr/bin/env python3
"""Measure the real seam from region files on disk.

This is the on-disk counterpart to `CrossBundleMigrationTest`: the unit test
proves the blend arithmetic on columns the kernel computes now, while this reads
the heightmaps Minecraft actually saved, so it can catch the failure mode a unit
test cannot — a generator that blends in a test but writes unblended terrain in a
real chunk.

How the seam is measured
------------------------
A chunk is 16 blocks wide, so two adjacent chunks share an edge of 16 columns. The
only blocks whose heights are constrained by adjacency are those edge columns, so
that is what this compares: chunk A's x=15 column against chunk B's x=0 column,
column by column. Comparing chunk *peaks* instead (an earlier version did) reports
a 250-block "step" wherever a mountain happens to sit next to a valley, which is
terrain, not a seam.

An earlier version also treated frontier step 0 as "band". Step 0 is the old
terrain BFS started from and is never regenerated, so that bug reported mountain
relief inside old terrain as a boundary step and hid the real pairs.

Three numbers come out:

  old step       worst per-column |Δheight| between two adjacent old chunks: what
                 the terrain did before the migration. This is the baseline, and
                 it is measured in this world, not assumed.
  band step      worst per-column |Δheight| inside the migration band.
  boundary step  worst per-column |Δheight| across the seam, old chunk to band
                 chunk. A wall here is exactly the failure this check exists for.

The pass condition is `boundary step <= old step + ramp`, where the ramp is the
same 1.5*delta/band smoothstep bound the Java planner uses, floored at 2 blocks.

Usage:
    python3 tools/seam_probe.py <world> [--band N] [--json]

Exit codes:
    0  seam measured and within the limit
    1  seam measured and worse than the limit
    3  no seam yet: no band chunk shares an edge with an old chunk
"""

from __future__ import annotations

import glob
import json
import math
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from verify_world import (  # noqa: E402
    MIN_Y,
    WORLD_HEIGHT,
    parse_nbt,
    read_chunk_nbt,
    unpack_long_array,
)

MAX_STEP_PER_16 = 2.0
SMOOTHSTEP_PEAK_SLOPE = 1.5


def read_heights(world: str) -> tuple[dict[tuple[int, int], list[int]], list[str]]:
    """Map chunk (x, z) -> 256 `WORLD_SURFACE` heights (index = local z*16 + x)."""
    regions = sorted(glob.glob(os.path.join(world, "dimensions/minecraft/overworld/region/*.mca")))
    if not regions:
        raise SystemExit(f"no region files under {world}")
    hm_bits = max(1, math.ceil(math.log2(WORLD_HEIGHT + 1)))
    out: dict[tuple[int, int], list[int]] = {}
    for region in regions:
        for index in range(1024):
            raw = read_chunk_nbt(region, index)
            if raw is None:
                continue
            root = parse_nbt(raw)
            heightmaps = root.get("Heightmaps") or {}
            if "WORLD_SURFACE" not in heightmaps:
                continue
            values = unpack_long_array(heightmaps["WORLD_SURFACE"], hm_bits, 256)
            out[(root["xPos"], root["zPos"])] = [v + MIN_Y for v in values]
    return out, regions


def load_frontier(world: str) -> dict:
    path = os.path.join(world, "data/twg/frontier.json")
    if not os.path.exists(path):
        raise SystemExit(f"no migration frontier at {path}; start one with /twg migrate <bundle>")
    with open(path, encoding="utf-8") as fh:
        return json.load(fh)


def steps_map(frontier: dict) -> dict[tuple[int, int], int]:
    """Chunk (x, z) -> BFS distance from old terrain.

    Step 0 is the old terrain itself, not the band: those chunks are the seed set
    the BFS started from, and they are never regenerated. Only step > 0 is a
    blended chunk.
    """
    return {(c[0], c[1]): int(c[2]) for c in frontier.get("band", [])}


def main(argv: list[str]) -> int:
    if not argv:
        print(__doc__)
        return 2
    world = argv[0]
    band = 2048
    if "--band" in argv:
        band = int(argv[argv.index("--band") + 1])
    as_json = "--json" in argv

    frontier = load_frontier(world)
    steps = steps_map(frontier)
    band = int(frontier.get("band_blocks", band))
    heights, regions = read_heights(world)

    band_pairs: list[tuple[int, tuple, tuple]] = []
    boundary_pairs: list[tuple[int, tuple, tuple]] = []
    old_pairs: list[tuple[int, tuple, tuple]] = []

    def record(a: tuple[int, int], b: tuple[int, int], d: int) -> None:
        # old = absent from the frontier or step 0; band = step > 0.
        a_band = (steps.get(a) or 0) > 0
        b_band = (steps.get(b) or 0) > 0
        entry = (d, a, b)
        if a_band and b_band:
            band_pairs.append(entry)
        elif a_band or b_band:
            boundary_pairs.append(entry)
        else:
            old_pairs.append(entry)

    for (x, z), left in heights.items():
        # East neighbour: this chunk's x=15 column against its x=0 column.
        east = heights.get((x + 1, z))
        if east is not None:
            worst = max(abs(left[lz * 16 + 15] - east[lz * 16]) for lz in range(16))
            record((x, z), (x + 1, z), worst)
        # South neighbour: this chunk's z=15 row against its z=0 row.
        south = heights.get((x, z + 1))
        if south is not None:
            worst = max(abs(left[15 * 16 + lx] - south[lx]) for lx in range(16))
            record((x, z), (x, z + 1), worst)

    generated_band = sum(1 for key in heights if (steps.get(key) or 0) > 0)
    band_cells = len(steps)

    def worst(pairs):
        return max(pairs) if pairs else (0, None, None)

    band_worst = worst(band_pairs)
    boundary_worst = worst(boundary_pairs)
    old_worst = worst(old_pairs)

    # Ramp the planner would allow for the measured delta across this band.
    delta = float(frontier.get("migration", {}).get("band_blocks", band))
    ramp = SMOOTHSTEP_PEAK_SLOPE * delta * 16.0 / band
    allowed = (old_worst[0] or 0) + max(MAX_STEP_PER_16, ramp)

    report = {
        "chunks": len(heights),
        "regions": len(regions),
        "band_cells": band_cells,
        "band_chunks_generated": generated_band,
        "band_step_worst": band_worst[0],
        "band_step_at": band_worst[1],
        "boundary_step_worst": boundary_worst[0],
        "boundary_step_at": boundary_worst[1],
        "boundary_pairs": len(boundary_pairs),
        "old_step_worst": old_worst[0],
        "old_step_at": old_worst[1],
        "old_pairs": len(old_pairs),
        "allowed": allowed,
        "ok": bool(boundary_pairs) and boundary_worst[0] <= allowed,
    }

    if as_json:
        print(json.dumps(report, indent=2))
    else:
        print(f"chunks decoded        : {report['chunks']} in {report['regions']} region file(s)")
        print(f"band                  : {band_cells} cells, {generated_band} generated")
        print(f"old step (baseline)   : {report['old_step_worst']} at {report['old_step_at']}"
              f" over {report['old_pairs']} column pair(s)")
        print(f"band step             : {report['band_step_worst']} at {report['band_step_at']}")
        print(f"boundary step         : {report['boundary_step_worst']} at {report['boundary_step_at']}"
              f" over {report['boundary_pairs']} pair(s)")
        print(f"allowed               : {allowed:.2f} (old + max(2.0, ramp {ramp:.2f}))")
        if not boundary_pairs:
            print("result                : NO SEAM YET — no band chunk shares an edge with an old chunk")
        elif report["ok"]:
            print("result                : OK — the seam is within the terrain's own step")
        else:
            print("result                : FAILED — the boundary steps further than the terrain allows")

    if not boundary_pairs:
        return 3
    return 0 if report["ok"] else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
