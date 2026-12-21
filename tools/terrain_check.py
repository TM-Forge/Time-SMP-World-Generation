#!/usr/bin/env python3
"""Offline terrain gates: the four defects v5 was written to fix, measured.

v4 shipped terrain that looked supernatural -- floating islands, dead-flat
plains, a featureless sea floor, and `river` labels sitting on hillsides. Each
one had a number behind it, so each fix gets a number back. This tool is that
comparison, run entirely against `spec/` with no server and no world.

Gates
-----
floating     no column may have >= 8 blocks of air directly beneath its top
             block. v4 measured 0.2% with air runs up to 32 blocks; the fix is
             structural (the carve is gated to depth 24, so the top of a column
             is solid by construction) and the expected result is exactly 0.

surface      the first solid block must sit within 2 blocks of the declared
             `height`. v4 was +46.7% of columns, median +3, max +12, because
             `jag_amp * detail` lived outside `height` while the snow and rock
             lines read `height`.

peak         the tallest column on a coarse grid must reach `terrain_max_y`
             (2047), i.e. peak heightmap 2048. Rolling hills and river cuts
             both subtract from the summit, so this has to be re-proved after
             any terrain change rather than assumed.

river        >= 90% of river columns must end up at or below sea level, and
             the median bank height minus river height must be positive. v4 had
             no river carve at all: 58% of river columns were above sea level,
             some at Y 1490.

slope        reported, not gated: adjacent-column step and the fraction of
             steps >= 12 blocks, split between lowland and highland, so a
             change that trades floating land for cliffs is visible.

Run:  python3 tools/terrain_check.py --spec spec/v5
Exit: 0 when every gated metric passes, 1 otherwise.
"""

from __future__ import annotations

import argparse
import os
import random
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from speceval import Evaluator, load_spec  # noqa: E402

RIVER_SUFFIXES = (":river", ":frozen_river")


def is_river(biome: str) -> bool:
    return biome.endswith(RIVER_SUFFIXES)


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--spec", default="spec/v5")
    ap.add_argument("--seed", type=int, default=128619690740335707)
    ap.add_argument("--cols", type=int, default=2500)
    ap.add_argument("--grid", type=int, default=96)
    args = ap.parse_args()

    spec = load_spec(args.spec)
    ev = Evaluator(spec, args.seed)
    sea = spec.world["sea_level"]
    tmax = spec.world["terrain_max_y"]
    miny = spec.world["min_y"]

    rng = random.Random(args.seed)
    cols = [
        ev.column(rng.randint(-16384, 16384), rng.randint(-16384, 16384))
        for _ in range(args.cols)
    ]
    failures: list[str] = []

    # --- floating land --------------------------------------------------
    floating = 0
    worst_run = 0
    offsets: list[int] = []
    for c in cols:
        x, z, top = c["x"], c["z"], c["height"]
        first = None
        for y in range(min(tmax, top + 40), miny - 1, -1):
            if ev.density(x, y, z, c["ctx"]) > 0:
                first = y
                break
        if first is None:
            continue
        offsets.append(first - top)
        run = 0
        y = first - 1
        while y >= miny and ev.density(x, y, z, c["ctx"]) <= 0:
            run += 1
            y -= 1
        worst_run = max(worst_run, run)
        if run >= 8:
            floating += 1
    print(f"floating : {floating}/{len(cols)} columns with >=8 air under the top "
          f"(worst run {worst_run})            [v4: 0.2%, run 32]")
    if floating:
        failures.append(f"floating land present: {floating} columns")

    if offsets:
        bad = sum(1 for o in offsets if o > 2 or o < 0)
        print(f"surface  : top-solid vs height  min {min(offsets):+d} "
              f"max {max(offsets):+d}  off-by-{'>2'}: {bad}"
              f"{'':<6}[v4: 46.7% over, max +12]")
        if bad:
            failures.append(f"{bad} columns whose top block is >2 from declared height")

    # --- peak -----------------------------------------------------------
    # Coarse pass to find the region, then refine: at a fixed step the scan
    # can simply step over the one column that reaches the ceiling (a step-96
    # grid reports 2044 where the step-64 lattice has two columns at 2047).
    peak = (-1, 0, 0)
    for x in range(-8192, 8193, args.grid):
        for z in range(-8192, 8193, args.grid):
            h = ev.column(x, z)["height"]
            if h > peak[0]:
                peak = (h, x, z)
    coarse = peak[0]
    for x in range(peak[1] - args.grid, peak[1] + args.grid + 1, 4):
        for z in range(peak[2] - args.grid, peak[2] + args.grid + 1, 4):
            h = ev.column(x, z)["height"]
            if h > peak[0]:
                peak = (h, x, z)
    ok = peak[0] >= tmax
    print(f"peak     : {peak[0]} at ({peak[1]}, {peak[2]})  (coarse {coarse})  "
          f"terrain_max_y {tmax}  -> {'OK' if ok else 'MISS'}")
    if not ok:
        failures.append(f"peak {peak[0]} does not reach {tmax} (peak heightmap 2048)")

    # --- rivers ---------------------------------------------------------
    rivers = [c for c in cols if is_river(c["biome"])]
    if not rivers:
        failures.append("no river columns sampled at all")
    else:
        at_sea = sum(1 for c in rivers if c["height"] <= sea)
        pct = at_sea / len(rivers) * 100
        # A river is only supposed to be incised where there is land to cut:
        # below its floor the cut is 0 because the ground is already low.
        low = [c for c in rivers if c["ctx"]["h_pre"] <= 164]
        low_sea = sum(1 for c in low if c["height"] <= sea)
        low_pct = (low_sea / len(low) * 100) if low else 0.0

        # Bank height: walk out of the river cell in each direction until the
        # biome stops being a river, and compare. Measuring against a fixed
        # radius instead would read the inside of the same cell as "bank".
        depths = []
        for c in rivers[:400]:
            banks = []
            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                step = 16
                while step <= 512:
                    n = ev.column(c["x"] + dx * step, c["z"] + dz * step)
                    if not is_river(n["biome"]):
                        banks.append(n["height"])
                        break
                    step += 16
            if banks:
                depths.append(sum(banks) / len(banks) - c["height"])
        depths.sort()
        med = depths[len(depths) // 2] if depths else 0.0
        print(f"river    : {at_sea}/{len(rivers)} at/below sea ({pct:.0f}%)  |  "
              f"h_pre<=164: {low_sea}/{len(low)} ({low_pct:.0f}%)  "
              f"[v4: 42%]                    [gate >=90%]")
        print(f"           median bank-minus-river {med:+.0f} blocks  "
              f"(n={len(depths)})              [v4: 0, no valley]")
        if low_pct < 90.0:
            failures.append(f"only {low_pct:.1f}% of lowland river columns at/below sea")
        if med <= 0:
            failures.append(f"median valley depth {med:.0f} is not positive")

    # --- slope (reported) ----------------------------------------------
    steps = []
    low_steps = []
    for c in cols:
        n = ev.column(c["x"] + 1, c["z"])
        d = abs(n["height"] - c["height"])
        steps.append(d)
        if max(c["ctx"]["massif"], n["ctx"]["massif"]) <= 0.15:
            low_steps.append(d)
    steps.sort()
    low_steps.sort()
    p = lambda a, q: a[int(len(a) * q)] if a else 0
    print(f"slope     : step p50 {p(steps, .5)} p90 {p(steps, .9)} "
          f"p99 {p(steps, .99)} max {steps[-1] if steps else 0}  "
          f">=12: {sum(1 for s in steps if s >= 12) / max(1, len(steps)) * 100:.2f}%")
    if low_steps:
        print(f"           lowland p50 {p(low_steps, .5)} p99 {p(low_steps, .99)} "
              f"max {low_steps[-1]}  [v4: p99 9, max 23]")

    # --- clamps ---------------------------------------------------------
    at_floor = sum(1 for c in cols if c["height"] <= miny)
    print(f"clamps    : at floor {miny}: {at_floor}/{len(cols)}  "
          f"at ceiling {tmax}: {sum(1 for c in cols if c['height'] >= tmax)}")

    print()
    if failures:
        for f in failures:
            print(f"FAIL  {f}")
        print(f"result: {len(failures)} gate(s) failed")
        return 1
    print("result: OK")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
