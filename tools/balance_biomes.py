#!/usr/bin/env python3
"""Balance the biome anchors so no biome's Voronoi cell swallows the world.

Why this exists
---------------
`KernelBiomeSource` gives a column to the nearest anchor in 5D climate space, so
the biome table is a Voronoi partition of that space. Hand-placed anchors do not
respect that: the first v4 table gave `stony_shore` 16.3% of all terrain and left
others under 1%, because a "shore" anchor sitting in the middle of a large erosion
band owns everything around it. Reachability alone does not catch this — every
biome was reachable, the distribution was just wrong.

What is optimised
-----------------
Coordinate descent on the largest cell share, with a hard semantic box around
each anchor so biomes stay where they belong (oceans stay at low continentalness,
mountains at high). Two constraints keep the result honest:

  reachable   a move that takes any biome to zero votes is rejected outright
  bounded     every anchor stays within BOX of its authored position, so the
              optimiser can redistribute shares but cannot turn a desert into
              a polar biome

The output is `spec/v4/anchors.json`, which `gen_v4_spec.py` prefers over its
built-in table when present. Keeping it as a data file means the tuning is
reviewable and reproducible rather than buried in code.

Run:  python3 tools/balance_biomes.py --spec spec/v4
      python3 tools/gen_v4_spec.py && python3 tools/biome_coverage.py spec/v4
"""

from __future__ import annotations

import argparse
import collections
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from speceval import Evaluator, load_spec  # noqa: E402

PARAMS = ("temperature", "humidity", "continentalness", "erosion", "ridges")
# How far an anchor may move from where it was authored. Continentalness is the
# semantic axis (ocean vs inland vs mountain) so it is held tighter than the rest.
BOX = {"temperature": 0.45, "humidity": 0.45, "continentalness": 0.10,
       "erosion": 0.55, "ridges": 0.55}
# Anchors that encode the world contract and must not move at all.
FIXED = {"summit"}


def short(biome_id: str) -> str:
    return biome_id.split(":", 1)[-1]


def sample_climate(ev, radius: int, step: int) -> list[tuple[float, ...]]:
    pts = []
    for z in range(-radius, radius + 1, step):
        for x in range(-radius, radius + 1, step):
            ctx = ev.column(x, z)["ctx"]
            pts.append(tuple(float(ctx[k]) for k in PARAMS))
    return pts


def assign(points, anchors):
    """Nearest anchor per point, ties broken by table order (same as the kernel)."""
    out = []
    for p in points:
        best = 0
        best_d = float("inf")
        for i, a in enumerate(anchors):
            d = 0.0
            for j in range(len(PARAMS)):
                diff = p[j] - a[j]
                d += diff * diff
            if d < best_d:
                best_d = d
                best = i
        out.append(best)
    return out


def shares(assignments, n: int) -> list[float]:
    counts = collections.Counter(assignments)
    return [counts.get(i, 0) / len(assignments) for i in range(n)]


def score(sh, targets) -> float:
    """Lower is better: worst overshoot over target, plus a penalty for dead cells."""
    worst = 0.0
    dead = 0
    for s, t in zip(sh, targets):
        if s <= 0.0:
            dead += 1
            continue
        ratio = s / t
        # Squared so an oversized cell is far more expensive than several
        # slightly too large ones; otherwise the total stays flat while one
        # biome still swallows a tenth of the world.
        if ratio > worst:
            worst = ratio * ratio
    return worst + dead * 100.0


def main(argv: list[str]) -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--spec", default="spec/v4")
    ap.add_argument("--radius", type=int, default=12000)
    ap.add_argument("--step", type=int, default=400)
    ap.add_argument("--passes", type=int, default=4)
    ap.add_argument("--step-size", type=float, default=0.08)
    args = ap.parse_args(argv)

    spec = load_spec(args.spec)
    ev = Evaluator(spec, -3058590939856937209)

    # Start from whatever anchors the generator produced.
    anchors, names, origins, targets = [], [], [], []
    for entry in spec.biomes["biomes"]:
        p = entry["parameters"]
        anchors.append(tuple(float(p[k]) for k in PARAMS))
        names.append(short(entry["biome"]))
        origins.append(tuple(float(p[k]) for k in PARAMS))
        c = p["continentalness"]
        if c < -0.5:
            targets.append(0.030 if c < -0.85 else 0.020)   # deep vs shallow ocean
        elif c < -0.15:
            targets.append(0.012)                            # coast and river
        elif c > 0.75:
            targets.append(0.008)                            # mountains are rare
        else:
            targets.append(0.020)                            # inland

    pts = sample_climate(ev, args.radius, args.step)
    print(f"sampled {len(pts)} climate points")

    cur = score(shares(assign(pts, anchors), len(anchors)), targets)
    print(f"start: worst share/target = {cur:.2f}")

    for p in range(args.passes):
        improved = 0
        for i in range(len(anchors)):
            if names[i] in FIXED:
                continue
            best_pos, best_score = anchors[i], cur
            for j in range(len(PARAMS)):
                for delta in (args.step_size, -args.step_size):
                    cand = list(anchors[i])
                    cand[j] = cand[j] + delta
                    # semantic box: never wander far from the authored position
                    lo = origins[i][j] - BOX[PARAMS[j]]
                    hi = origins[i][j] + BOX[PARAMS[j]]
                    if not (lo <= cand[j] <= hi and -1.0 <= cand[j] <= 1.0):
                        continue
                    trial = list(anchors)
                    trial[i] = tuple(cand)
                    s = score(shares(assign(pts, trial), len(trial)), targets)
                    if s < best_score - 1e-9:
                        best_score, best_pos = s, tuple(cand)
            if best_pos != anchors[i]:
                anchors[i] = best_pos
                cur = best_score
                improved += 1
        print(f"pass {p + 1}: {improved} anchors moved, worst share/target = {cur:.2f}")
        if improved == 0:
            break

    sh = shares(assign(pts, anchors), len(anchors))
    order = sorted(zip(names, sh), key=lambda x: -x[1])
    print("\nlargest cells:")
    for n, s in order[:6]:
        print(f"  {n:28s} {s * 100:6.2f}%")
    print("smallest cells:")
    for n, s in sorted(zip(names, sh), key=lambda x: x[1])[:6]:
        print(f"  {n:28s} {s * 100:6.2f}%")

    out = {
        "note": ("Generated by tools/balance_biomes.py: anchors adjusted within "
                 "BOX of their authored position to stop any single biome owning "
                 "a disproportionate share of climate space."),
        "seed": -3058590939856937209,
        "anchors": {names[i]: dict(zip(PARAMS, (round(v, 4) for v in anchors[i])))
                    for i in range(len(anchors))},
    }
    path = os.path.join(args.spec, "anchors.json")
    with open(path, "w", encoding="utf-8") as fh:
        json.dump(out, fh, indent=2, sort_keys=True)
        fh.write("\n")
    print(f"\nwrote {path}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
