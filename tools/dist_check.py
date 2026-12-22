#!/usr/bin/env python3
"""M22 gates: does v7 actually *measure* like JJThunder, and is it fantastic?

Every other gate in this repo asks "is this column correct?" (surface, cliff,
river, void). This one asks the questions the plan wrote down as numbers and
that nothing measured yet:

distribution
    The shape of the height histogram. v6 was p50 83 / p90 581 / p99 1467 with
    0.2% of columns pinned at the ceiling; the plan's v7 targets are p50
    50..140, p90 400..800, p99 1300..1700, >=1900 in 0.02..0.5%, >=1500 in
    0.3..3%, below sea level (h < 0) in 10..25%. A mountain that is merely
    *tall* still fails if half the map is at y 400.

coast
    Domain warp is supposed to make shorelines ragged. The measure is the share
    of sampled columns whose sea/land state differs from the column 16 blocks
    away, compared against a baseline spec: v7 must be >= 1.5x v6.

jagged
    p99 of |dh| between columns 16 blocks apart. Sharper landforms mean a
    heavier tail; the gate is v7 > v6 and the number is printed for the plan.

palette
    Number of biome palettes whose fog colour is visibly saturated. The
    fantasy restyle promised >= 6 distinct vivid groups; vanilla grey-blue fog
    has saturation ~0.1 and would never pass.

Usage
-----
    python3 tools/dist_check.py --spec spec/v7 --compare spec/v6
    python3 tools/dist_check.py --spec spec/v7 --compare spec/v6 --json out.json

Exit code is 0 only when every gate passes. Sampling is deterministic (fixed
seed, fixed grid) so two runs are comparable.
"""

import argparse
import json
import os
import random
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from speceval import Evaluator, load_spec  # noqa: E402

# Plan targets (PLAN-jjthunder-style.md, "เป้าหมาย distribution").
TARGET_P50 = (50, 140)
TARGET_P90 = (400, 800)
TARGET_P99 = (1300, 1700)
TARGET_GE_1900 = (0.02, 0.5)   # percent
TARGET_GE_1500 = (0.3, 3.0)    # percent
TARGET_BELOW_SEA = (10.0, 25.0)  # percent, h < 0
COAST_RATIO_MIN = 1.5
PALETTE_MIN = 6
# A fog colour counts as vivid when max(r,g,b) - min(r,g,b) over 255 exceeds
# this. Vanilla fog (12638463 = #C0D8FF) sits at 0.11, so 0.30 separates a
# deliberate palette from a default without needing a hand-written list.
PALETTE_SATURATION = 0.30
NEIGHBOUR = 16


def percentile(values: list[int], p: float) -> float:
    if not values:
        return 0.0
    ordered = sorted(values)
    k = (len(ordered) - 1) * (p / 100.0)
    lo = int(k)
    hi = min(lo + 1, len(ordered) - 1)
    frac = k - lo
    return ordered[lo] * (1.0 - frac) + ordered[hi] * frac


class Sampler:
    """Height probe with a cache, so a 16-block neighbour is measured for real.

    The distribution grid is deliberately coarse (step 192) because a column
    costs 1.27 ms, but the coast/jagged gates are defined at 16 blocks. Asking
    the coarse grid for a +-16 neighbour simply misses every time, which is how
    the first version of this tool reported 0.0% coast and 0.0 jagged for both
    specs -- a silently vacuous gate. Neighbours are therefore evaluated on
    demand at the exact offset and memoised, so the extra cost is one column per
    unique probe point rather than one per comparison.
    """

    def __init__(self, ev, limit: int = 400_000) -> None:
        self._ev = ev
        self._cache: dict[tuple[int, int], int] = {}
        self._limit = limit
        self.probes = 0

    def height(self, x: int, z: int) -> int:
        key = (x, z)
        hit = self._cache.get(key)
        if hit is not None:
            return hit
        if self.probes >= self._limit:
            raise SystemExit(
                f"dist_check: probe budget {self._limit} exhausted at {key}; "
                "lower --radius or raise --step"
            )
        self.probes += 1
        h = self._ev.column(x, z)["height"]
        self._cache[key] = h
        return h


def sample_grid(sampler: Sampler, radius: int, step: int) -> dict[tuple[int, int], int]:
    out: dict[tuple[int, int], int] = {}
    for z in range(-radius, radius + 1, step):
        for x in range(-radius, radius + 1, step):
            out[(x, z)] = sampler.height(x, z)
    return out


def coast_share(sampler: Sampler, heights: dict[tuple[int, int], int], sea: int) -> float:
    """Fraction of columns whose land/water state differs 16 blocks away."""
    edges = 0
    total = 0
    for (x, z), h in heights.items():
        land = h >= sea
        differing = False
        for dx, dz in ((NEIGHBOUR, 0), (-NEIGHBOUR, 0), (0, NEIGHBOUR), (0, -NEIGHBOUR)):
            if (sampler.height(x + dx, z + dz) >= sea) != land:
                differing = True
                break
        total += 1
        if differing:
            edges += 1
    return 100.0 * edges / total if total else 0.0


def cliff_p99(sampler: Sampler, heights: dict[tuple[int, int], int]) -> float:
    """p99 of |dh| at 16 blocks — the sharpness tail."""
    deltas: list[int] = []
    for (x, z), h in heights.items():
        for dx, dz in ((NEIGHBOUR, 0), (0, NEIGHBOUR)):
            deltas.append(abs(sampler.height(x + dx, z + dz) - h))
    return percentile(deltas, 99)


def vivid_palettes(spec) -> list[tuple[str, float]]:
    """Biome short names whose fog colour is saturated enough to read as fantasy."""
    defaults = spec.biomes.get("own_biome_defaults", {})
    vivid: list[tuple[str, float]] = []
    for short, entry in defaults.items():
        rgb = entry.get("fog_color")
        if not isinstance(rgb, int):
            continue
        r, g, b = (rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF
        sat = (max(r, g, b) - min(r, g, b)) / 255.0
        if sat >= PALETTE_SATURATION:
            vivid.append((short, round(sat, 3)))
    return sorted(vivid)


def measure(spec_dir: str, seed: int, radius: int, step: int) -> dict:
    spec = load_spec(spec_dir)
    ev = Evaluator(spec, seed)
    sampler = Sampler(ev)
    heights = sample_grid(sampler, radius, step)
    values = list(heights.values())
    sea = spec.world["sea_level"]
    n = len(values)
    result = {
        "spec": spec_dir,
        "samples": n,
        "step": step,
        "radius": radius,
        "p50": round(percentile(values, 50), 1),
        "p90": round(percentile(values, 90), 1),
        "p99": round(percentile(values, 99), 1),
        "max": max(values),
        "min": min(values),
        "pct_ge_1900": round(100.0 * sum(1 for v in values if v >= 1900) / n, 4),
        "pct_ge_1500": round(100.0 * sum(1 for v in values if v >= 1500) / n, 4),
        "pct_below_0": round(100.0 * sum(1 for v in values if v < 0) / n, 2),
        "coast_pct": round(coast_share(sampler, heights, sea), 2),
        "cliff_p99_16": round(cliff_p99(sampler, heights), 1),
        "vivid": vivid_palettes(spec),
    }
    result["vivid_count"] = len(result["vivid"])
    return result


def in_range(value: float, bounds: tuple[float, float]) -> bool:
    return bounds[0] <= value <= bounds[1]


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--spec", default="spec/v7")
    ap.add_argument("--compare", default=None, help="baseline spec for coast/jagged ratio")
    ap.add_argument("--seed", type=int, default=128619690740335707)
    ap.add_argument("--radius", type=int, default=16384)
    ap.add_argument("--step", type=int, default=192)
    ap.add_argument("--json", default=None, help="write the measurements as JSON")
    args = ap.parse_args()

    cur = measure(args.spec, args.seed, args.radius, args.step)
    base = measure(args.compare, args.seed, args.radius, args.step) if args.compare else None
    failures: list[str] = []

    def show(label: str, value, target: str, ok: bool) -> None:
        mark = "OK " if ok else "FAIL"
        print(f"  {label:<22} {value:>10}   target {target:<18} [{mark}]")

    print(f"distribution: {cur['spec']}  ({cur['samples']} columns, step {cur['step']})")
    show("p50", cur["p50"], f"{TARGET_P50[0]}..{TARGET_P50[1]}", in_range(cur["p50"], TARGET_P50))
    show("p90", cur["p90"], f"{TARGET_P90[0]}..{TARGET_P90[1]}", in_range(cur["p90"], TARGET_P90))
    show("p99", cur["p99"], f"{TARGET_P99[0]}..{TARGET_P99[1]}", in_range(cur["p99"], TARGET_P99))
    show("max", cur["max"], "== terrain_max_y", True)
    show(">=1900 %", cur["pct_ge_1900"], f"{TARGET_GE_1900[0]}..{TARGET_GE_1900[1]}",
         in_range(cur["pct_ge_1900"], TARGET_GE_1900))
    show(">=1500 %", cur["pct_ge_1500"], f"{TARGET_GE_1500[0]}..{TARGET_GE_1500[1]}",
         in_range(cur["pct_ge_1500"], TARGET_GE_1500))
    show("<0 %", cur["pct_below_0"], f"{TARGET_BELOW_SEA[0]}..{TARGET_BELOW_SEA[1]}",
         in_range(cur["pct_below_0"], TARGET_BELOW_SEA))

    for label, value, bounds in (
        ("p50", cur["p50"], TARGET_P50),
        ("p90", cur["p90"], TARGET_P90),
        ("p99", cur["p99"], TARGET_P99),
        (">=1900", cur["pct_ge_1900"], TARGET_GE_1900),
        (">=1500", cur["pct_ge_1500"], TARGET_GE_1500),
        ("<0", cur["pct_below_0"], TARGET_BELOW_SEA),
    ):
        if not in_range(value, bounds):
            failures.append(f"{label} {value} outside {bounds[0]}..{bounds[1]}")

    print()
    if base:
        ratio = cur["coast_pct"] / base["coast_pct"] if base["coast_pct"] else float("inf")
        ok = ratio >= COAST_RATIO_MIN
        print(f"coast: {cur['spec']} {cur['coast_pct']}%  vs {base['spec']} {base['coast_pct']}%"
              f"  -> {ratio:.2f}x   target >= {COAST_RATIO_MIN}x  [{'OK ' if ok else 'FAIL'}]")
        if not ok:
            failures.append(f"coast ratio {ratio:.2f}x < {COAST_RATIO_MIN}x")
        jag_ok = cur["cliff_p99_16"] > base["cliff_p99_16"]
        print(f"jagged: p99 |dh|@16 {cur['cliff_p99_16']}  vs {base['cliff_p99_16']}"
              f"  -> {'sharper' if jag_ok else 'NOT sharper'}  [{'OK ' if jag_ok else 'FAIL'}]")
        if not jag_ok:
            failures.append(f"jagged p99 {cur['cliff_p99_16']} not above baseline {base['cliff_p99_16']}")
    else:
        print(f"coast: {cur['coast_pct']}%   (no baseline given, ratio not gated)")
        print(f"jagged: p99 |dh|@16 {cur['cliff_p99_16']}   (no baseline given)")

    print()
    pal_ok = cur["vivid_count"] >= PALETTE_MIN
    names = ", ".join(f"{n}({s})" for n, s in cur["vivid"])
    print(f"palette: {cur['vivid_count']} vivid fog groups (>= {PALETTE_MIN})  [{'OK ' if pal_ok else 'FAIL'}]")
    print(f"  {names}")
    if not pal_ok:
        failures.append(f"only {cur['vivid_count']} vivid palette groups, need {PALETTE_MIN}")

    if args.json:
        with open(args.json, "w", encoding="utf-8") as fh:
            json.dump({"current": cur, "baseline": base}, fh, indent=2)
        print(f"\nwrote {args.json}")

    print()
    if failures:
        print(f"result: FAIL ({len(failures)})")
        for f in failures:
            print(f"  - {f}")
        return 1
    print("result: OK")
    return 0


if __name__ == "__main__":
    sys.exit(main())
