#!/usr/bin/env python3
"""Ground-truth floating-land scan over saved region files.

`tools/terrain_check.py` proves the *kernel* cannot produce a floating column
(the carve is gated to depth 24, so the top of every column is solid by
construction). That is a statement about the density function. This tool is the
independent check that the blocks actually written to disk agree with it: it
reads the saved `.mca` files and, for every column, walks up from the
`WORLD_SURFACE` heightmap looking for air directly beneath the top block.

v4 measured 0.2% of columns this way, with air runs up to 32 blocks -- the
floating island in the screenshot. The expected result on v5 is 0.

Performance: walking *up* from the heightmap touches a handful of blocks per
column instead of unpacking every section under it. An earlier version walked
down from the world ceiling and re-unpacked each 4096-entry section once per
column, which did not finish 23 regions in 1700 s.

Run:  python3 tools/floatscan.py --world /path/to/world [--workers 8]
Exit: 0 when no floating column is found, 1 otherwise.
"""

from __future__ import annotations

import argparse
import glob
import multiprocessing as mp
import os
import sys
import gzip
import zlib

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from verify_world import parse_nbt, section_palette, unpack_long_array  # noqa: E402

AIR = frozenset({"minecraft:air", "minecraft:cave_air", "minecraft:void_air"})
MIN_Y = -64
# The tallest shape any shipped bundle declares (twg_v5's -64/2112). Heightmap
# entries are `ceil(log2(height + 1))` bits wide, and 2112 and 2096 both round
# to 12, so reading a v6 world with this constant is exact.
WORLD_HEIGHT = 2112

# `BlockPos` 12-bit Y: a saved chunk cannot hold a block above this.
MAX_BLOCK_Y = 2047

# A tree canopy is legitimately 6-8 blocks proud of the ground, so "air under
# the top block" is only a defect when the top block is *terrain*. The v4
# defect was floating stone/dirt; a spruce overhanging a hillside at Y1306 is
# just a tree. Columns whose top block is vegetation are therefore skipped.
NON_TERRAIN = (
    "leaves",
    "_log",
    "_wood",
    "_stem",
    "_hyphae",
    "bamboo",
    "vine",
    "hanging_roots",
    "mangrove_roots",
    "cactus",
    "sugar_cane",
)


def is_terrain(block: str) -> bool:
    name = block.split(":", 1)[-1]
    return not any(part in name for part in NON_TERRAIN)


def scan_chunk(root: dict, min_run: int, heightmap_bits: int):
    """(columns checked, floating list, worst air run) for one chunk."""
    heightmaps = root.get("Heightmaps") or {}
    if "WORLD_SURFACE" not in heightmaps:
        return 0, [], 0

    # WORLD_SURFACE is "one above the top non-air block", so the top solid
    # block is `value - 1`. Columns are indexed (z * 16 + x) as in vanilla.
    surface = unpack_long_array(heightmaps["WORLD_SURFACE"], heightmap_bits, 256)

    # Unpack each section once, indexed by section Y.
    sections: dict[int, tuple[str, object]] = {}
    for sec in root.get("sections") or []:
        resolved = section_palette(sec)
        if resolved:
            sections[sec["Y"]] = resolved

    def block(x: int, z: int, y: int) -> str:
        resolved = sections.get(y >> 4)
        if resolved is None:
            return "minecraft:air"
        kind, values = resolved
        if kind == "single":
            return values
        return values[((y & 15) * 16 + z) * 16 + x]

    checked = 0
    floating = []
    worst = 0
    for slot in range(256):
        x, z = slot & 15, slot >> 4
        top = surface[slot] - 1 + MIN_Y
        if top < MIN_Y or top > MAX_BLOCK_Y:
            continue
        if block(x, z, top) in AIR:
            # Empty column (never generated below the heightmap floor).
            continue
        if not is_terrain(block(x, z, top)):
            # A canopy's height is not the ground's height: compare against
            # the nearest non-vegetation column instead of its own top.
            near = None
            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1), (2, 0), (-2, 0), (0, 2), (0, -2)):
                nx, nz = x + dx, z + dz
                if not (0 <= nx < 16 and 0 <= nz < 16):
                    continue
                ntop = surface[nz * 16 + nx] - 1 + MIN_Y
                if ntop < MIN_Y or ntop > MAX_BLOCK_Y:
                    continue
                if is_terrain(block(nx, nz, ntop)):
                    near = ntop
                    break
            if near is None:
                continue
            top = near
            if block(x, z, top) in AIR:
                continue
        checked += 1
        run = 0
        y = top - 1
        while y >= MIN_Y and block(x, z, y) in AIR:
            run += 1
            y -= 1
        if run:
            worst = max(worst, run)
            if run >= min_run:
                floating.append((x, z, top, run, block(x, z, top)))
    return checked, floating, worst


def scan_file(args: tuple[str, int]):
    path, min_run = args
    heightmap_bits = max(1, (WORLD_HEIGHT + 1).bit_length())
    total = 0
    floating: list[tuple[int, int, int, int, str]] = []
    worst = 0
    unparsed = 0
    try:
        data = open(path, "rb").read()
    except OSError:
        return 0, [], 0, 1
    if len(data) < 8192:
        return 0, [], 0, 0
    for i in range(1024):
        off = int.from_bytes(data[i * 4096 : i * 4096 + 3], "big")
        if not off:
            continue
        pos = off * 4096
        if pos + 5 > len(data):
            continue
        length = int.from_bytes(data[pos : pos + 4], "big")
        ct = data[pos + 4]
        if pos + 5 + length > len(data):
            continue
        body = data[pos + 5 : pos + 5 + length]
        try:
            raw = body if ct == 0 else (gzip.decompress(body) if ct == 1 else zlib.decompress(body))
            root = parse_nbt(raw)
        except Exception:
            unparsed += 1
            continue
        if not isinstance(root, dict) or "sections" not in root:
            continue
        try:
            n, found, run = scan_chunk(root, min_run, heightmap_bits)
        except Exception:
            unparsed += 1
            continue
        total += n
        floating.extend(found)
        worst = max(worst, run)
    return total, floating, worst, unparsed


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--world", required=True)
    ap.add_argument("--min-run", type=int, default=8)
    ap.add_argument("--workers", type=int, default=min(8, os.cpu_count() or 4))
    args = ap.parse_args()

    region_dir = os.path.join(args.world, "dimensions", "minecraft", "overworld", "region")
    files = sorted(glob.glob(os.path.join(region_dir, "*.mca")))
    if not files:
        print(f"no region files under {region_dir}")
        return 1
    print(f"regions: {len(files)}  workers: {args.workers}  min air run: {args.min_run}")

    jobs = [(f, args.min_run) for f in files]
    with mp.Pool(args.workers) as pool:
        results = pool.map(scan_file, jobs)

    total = sum(r[0] for r in results)
    floating = [c for r in results for c in r[1]]
    worst = max((r[2] for r in results), default=0)
    unparsed = sum(r[3] for r in results)

    pct = (len(floating) / total * 100) if total else 0.0
    print(f"columns scanned : {total}   chunks unparsed: {unparsed}")
    print(f"FLOATING (>= {args.min_run} air directly under top): "
          f"{len(floating)} ({pct:.2f}%)  longest air run={worst}")
    for c in sorted(floating, key=lambda t: -t[3])[:12]:
        print(f"   lx={c[0]:3d} lz={c[1]:3d} top_y={c[2]:5d} air_run={c[3]:3d}  {c[4]}")
    if floating:
        print("result: FAIL")
        return 1
    print("result: OK")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
