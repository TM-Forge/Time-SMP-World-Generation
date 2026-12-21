#!/usr/bin/env python3
"""Tune the twg_v3 mountain gate and report the three numbers that matter.

The v2 terrain put its peak where three independent noises (continentalness,
erosion, ridges) all saturated at once. That construction can only produce a
needle: the region that is simultaneously extreme in three unrelated fields is
a point, not a massif. v3 replaces it with one low-frequency gate that says
"this region is mountainous" and lets ridges/erosion shape the interior.

Two mistakes are easy to make here and this script exists to catch both:

  amplitude  the raw noise is not in [-1, 1]. At these scales it spans roughly
             -0.35..0.32, so a spline authored for [-1, 1] never reaches its
             high points and every mountain silently flattens. The gate input is
             therefore scaled and clamped, and the measured span is printed.
  frequency  perlin lattice cell is ~1024 blocks divided by the scale, so scale
             0.045 means features tens of thousands of blocks wide (no mountain
             ever completes) and scale 1.0 means noise, not terrain.

Reported per candidate:
  summit   highest h0 found on a coarse grid. Must reach ~2047, since `height`
           clamps at 2047 and a summit that only reaches 1400 is a low hill.
  reach    distance at which height falls to half of summit relief above sea.
           This is the number that separates a mountain from a needle; v2
           measured 117 blocks.
  cover    share of the grid above Y 500, i.e. how much of the world is actually
           mountainous. Too high and the world has no plains left.
"""

from __future__ import annotations

import argparse
import copy
import heapq
import math
import os
import statistics
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from speceval import Evaluator, load_spec  # noqa: E402

SEED = -3058590939856937209
GRID_R = 16384
GRID_STEP = 512


def _noise(name, scale):
    return {"op": "noise", "noise": name, "xz_scale": scale, "y_scale": 0.0}


def _spline(inp, pts):
    return {"op": "spline", "input": inp, "points": [{"at": a, "value": v} for a, v in pts]}


def build(base, scale, amp, gain, gate_pts=None):
    """Return a spec with the massif gate at (scale, amp) and the relief gain."""
    s = copy.deepcopy(base)
    tv = s.terrain["vars"]
    if gate_pts is None:
        gate_pts = [
            (-1.00, 0.00), (-0.55, 0.00), (-0.20, 0.02), (0.10, 0.10),
            (0.40, 0.34), (0.68, 0.66), (0.88, 0.93), (1.00, 1.00),
        ]
    tv["massif"] = _spline(
        {"op": "clamp", "a": {"op": "mul", "a": _noise("continent", scale), "b": float(amp)},
         "min": -1, "max": 1},
        gate_pts,
    )
    tv["gain"] = {"op": "mul", "a": {"op": "var", "name": "relief"}, "b": float(gain)}
    return s


def measure(ev):
    best = []
    over500 = total = 0
    for z in range(-GRID_R, GRID_R + 1, GRID_STEP):
        for x in range(-GRID_R, GRID_R + 1, GRID_STEP):
            h = ev.column(x, z)["ctx"]["h0"]
            total += 1
            if h > 500:
                over500 += 1
            heapq.heappush(best, (h, x, z))
            if len(best) > 8:
                heapq.heappop(best)
    summit, sx, sz = max(best)
    rows = []
    for d in (0, 64, 128, 256, 512, 1024, 2048, 4096):
        hs = [ev.column(int(sx + d * math.cos(k * 2 * math.pi / 16)),
                        int(sz + d * math.sin(k * 2 * math.pi / 16)))["ctx"]["h0"] for k in range(16)]
        rows.append((d, statistics.mean(hs)))
    half = 63 + (summit - 63) / 2
    reach = None
    for (d0, m0), (d1, m1) in zip(rows, rows[1:]):
        if m0 >= half > m1:
            reach = d0 + (m0 - half) / max(1e-9, m0 - m1) * (d1 - d0)
            break
    return {
        "summit": summit, "at": (sx, sz), "reach": reach,
        "cover_pct": over500 / total * 100, "rows": rows,
    }


def main(argv):
    ap = argparse.ArgumentParser()
    ap.add_argument("--spec", default="spec/v2", help="spec supplying the v3 base shape")
    ap.add_argument("--scale", type=float, nargs="+", default=[0.06, 0.10, 0.16, 0.24])
    ap.add_argument("--amp", type=float, nargs="+", default=[2.5, 3.5])
    ap.add_argument("--gain", type=float, nargs="+", default=[1520.0])
    args = ap.parse_args(argv)

    base = load_spec(args.spec)
    print(f"{'scale':>6s} {'amp':>5s} {'gain':>6s} {'summit':>8s} {'reach':>7s} {'cover%':>7s}  location")
    for scale in args.scale:
        for amp in args.amp:
            for gain in args.gain:
                ev = Evaluator(build(base, scale, amp, gain), SEED)
                m = measure(ev)
                reach = f"{m['reach']:.0f}" if m["reach"] else ">4096"
                print(f"{scale:6.3f} {amp:5.2f} {gain:6.0f} {m['summit']:8.1f} {reach:>7s} "
                      f"{m['cover_pct']:7.1f}  {m['at']}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
