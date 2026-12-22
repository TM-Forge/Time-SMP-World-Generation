#!/usr/bin/env python3
"""M20 gate: the Underlands must be real -- deep voids, and nothing floating.

`terrain_check` already proves the *top* of every column is solid and that no
air run reaches the surface. It says nothing about how much rock is left
underneath a 1500-block mountain, and v6 (and v7 before M20) left all of it
solid: the cave carve faded out by y 700, so a mountain was a solid cone.

This tool measures the underside through the same evaluator the game runs:

void       for land columns with `height >= 1500`, the longest run of
           density <= 0 (air) anywhere below the top, expressed in blocks.
           Gate: at least one run >= 300, and the median deep column must have
           a run >= 100 -- a carve that only opens one lucky chimney is not an
           Underlands.

floating   no column may have >= 8 blocks of air directly beneath its top
           block. This is terrain_check's gate re-proved on the *deep* subset,
           because the new term is the only thing that could have broken it.

ceiling    the top 24 blocks of every deep column must be solid (density > 0)
           for the whole 24, which is the M20 top gate: an Underlands hall may
           never scallop the surface it sits under.

Run:  python3 tools/voidscan.py --spec spec/v7
Exit: 0 when every gate passes, 1 otherwise.
"""

from __future__ import annotations

import argparse
import os
import random
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from speceval import Evaluator, load_spec  # noqa: E402

DEEP_HEIGHT = 1500
VOID_GATE = 300
MEDIAN_GATE = 100
CEILING_BLOCKS = 24
FLOAT_RUN = 8


def longest_air_run(ev: Evaluator, col: dict, miny: int, stop: int) -> int:
    """Longest run of density <= 0 strictly below y=`stop`."""
    best = 0
    run = 0
    ctx = col["ctx"]
    x, z = col["x"], col["z"]
    for y in range(stop, miny - 1, -1):
        if ev.density(x, y, z, ctx) > 0:
            run = 0
        else:
            run += 1
            if run > best:
                best = run
    return best


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--spec", default="spec/v7")
    ap.add_argument("--seed", type=int, default=128619690740335707)
    ap.add_argument("--cols", type=int, default=6000)
    ap.add_argument("--grid", type=int, default=96)
    ap.add_argument("--deep", type=int, default=24)
    args = ap.parse_args()

    spec = load_spec(args.spec)
    ev = Evaluator(spec, args.seed)
    miny = spec.world["min_y"]
    tmax = spec.world["terrain_max_y"]

    # Sample on the gate grid so a "deep" column here is a deep column in
    # terrain_check too, then keep scanning until enough of them are tall.
    rng = random.Random(args.seed)
    deep: list[dict] = []
    seen = 0
    while len(deep) < args.deep and seen < args.cols * 40:
        x = rng.randint(-16384, 16384)
        z = rng.randint(-16384, 16384)
        seen += 1
        col = ev.column(x, z)
        if col["height"] >= DEEP_HEIGHT:
            deep.append(col)

    if not deep:
        print(f"void     : no column reached height {DEEP_HEIGHT} in {seen} samples")
        return 1

    runs: list[int] = []
    ceiling_bad = 0
    floating = 0
    for col in deep:
        top = min(col["height"], tmax)
        runs.append(longest_air_run(ev, col, miny, top - 1))
        ctx = col["ctx"]
        for y in range(top - CEILING_BLOCKS + 1, top + 1):
            if ev.density(col["x"], y, col["z"], ctx) <= 0:
                ceiling_bad += 1
                break
        first = None
        for y in range(top, miny - 1, -1):
            if ev.density(col["x"], y, col["z"], ctx) > 0:
                first = y
                break
        if first is not None:
            run = 0
            y = first - 1
            while y >= miny and ev.density(col["x"], y, col["z"], ctx) <= 0:
                run += 1
                y -= 1
            if run >= FLOAT_RUN:
                floating += 1

    runs.sort()
    n = len(runs)
    p50 = runs[n // 2]
    p90 = runs[min(n - 1, int(n * 0.90))]
    worst = runs[-1]
    have_void = sum(1 for r in runs if r >= VOID_GATE)

    failures: list[str] = []
    print(f"deep     : {n} columns at height >= {DEEP_HEIGHT} (scanned {seen})")
    print(f"void     : longest air run  p50 {p50}  p90 {p90}  max {worst}"
          f"  >= {VOID_GATE}: {have_void}/{n} ({100.0 * have_void / n:.1f}%)"
          f"           [gate: max >= {VOID_GATE}, p50 >= {MEDIAN_GATE}]")
    print(f"ceiling  : {n - ceiling_bad}/{n} columns solid for the top "
          f"{CEILING_BLOCKS} blocks           [gate: all]")
    print(f"floating : {floating}/{n} deep columns with >= {FLOAT_RUN} air under the top"
          f"           [gate 0]")

    if worst < VOID_GATE:
        failures.append(f"no {VOID_GATE}-block void found (max {worst})")
    if p50 < MEDIAN_GATE:
        failures.append(f"median void only {p50} blocks (< {MEDIAN_GATE})")
    if ceiling_bad:
        failures.append(f"{ceiling_bad} deep columns are not solid for the top {CEILING_BLOCKS}")
    if floating:
        failures.append(f"{floating} deep columns have floating tops")

    print(f"\nresult: {'OK' if not failures else 'FAIL'}")
    for f in failures:
        print(f"  - {f}")
    return 0 if not failures else 1


if __name__ == "__main__":
    sys.exit(main())
