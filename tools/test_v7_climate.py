#!/usr/bin/env python3
"""M16 gates for spec/v7's climate fields.

Two things are measured here, and neither can be eyeballed off a map:

1. **The temperature band.** The plan's target is a *Larion-style* climate:
   temperature has to run along one axis so hot and cold biomes line up in
   bands instead of scattering as random blobs. The measurable form of that is
   a correlation: `|pearson(t, z)| >= 0.5` on a +-16384 grid, with
   `|pearson(t, x)| <= 0.2` to prove the band really is a band -- a field that
   correlated with *both* axes would just be noise in a different direction.
   v6 scores -0.02 on the same measurement, which is what "no bands" looks
   like; the number is printed for both bundles so the gate can be seen to be
   saying something.

2. **Deserts stay low.** badlands and ash_flats are anchored as lowland,
   dry biomes. A field rework that pushes them up a mountainside would be a
   silent regression: the anchors still exist, coverage still passes, but the
   biome now generates somewhere nonsensical. Their column heights are
   sampled directly and p99 must stay at or below 200 blocks.

   This second check is *measured from M16 but enforced from M18*, and the
   reason is a dependency, not a sliver of slack: `pickBiome` assigns a column
   to its nearest anchor, and with the v6 anchor table the driest hot anchor
   also happens to be the nearest one to a high, dry, hot column (measured:
   159 desert columns above 400 blocks, p99 1354, worst 1934). No choice of
   climate field fixes that -- the fix is M18's re-anchor, which the plan
   assigns slope classes so `erosion <= -0.35` land belongs to windswept and
   peaks rather than to badlands. M16 is not allowed to touch `biomes.json`
   (it reworks `climate.json`), so the number is printed here as INFO until
   M18 flips `ENFORCE_DESERTS`. Leaving it unenforced but *visible* is the
   point: the moment the anchors land, this test turns red if they regress.

Run:  python3 tools/test_v7_climate.py     (exit 0 = pass)
"""

from __future__ import annotations

import math
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(ROOT, "tools"))
import speceval  # noqa: E402

SEED = 4860724894031800476
GRID = 192            # blocks between samples on each axis
HALF = 16384          # grid runs -HALF..HALF inclusive
DESERT_BIOMES = ("minecraft:badlands", "twg_v7:ash_flats",
                 "minecraft:eroded_badlands", "minecraft:wooded_badlands")
DESERT_P99_MAX = 200
# Flipped by M18, the milestone that re-anchors the biome table. See the
# module docstring for why M16 cannot enforce this itself.
ENFORCE_DESERTS = False
FAILURES: list[str] = []


def pearson(a: list[float], b: list[float]) -> float:
    n = len(a)
    ma, mb = sum(a) / n, sum(b) / n
    num = sum((i - ma) * (j - mb) for i, j in zip(a, b))
    da = math.sqrt(sum((i - ma) ** 2 for i in a))
    db = math.sqrt(sum((j - mb) ** 2 for j in b))
    return num / (da * db) if da and db else 0.0


def percentile(values: list[float], q: float) -> float:
    ordered = sorted(values)
    return ordered[int(q * (len(ordered) - 1))]


def check(name: str, ok: bool, detail: str) -> None:
    print(f"  {'PASS' if ok else 'FAIL'}  {name}: {detail}")
    if not ok:
        FAILURES.append(f"{name}: {detail}")


def scan(spec_path: str, label: str) -> dict:
    ev = speceval.Evaluator(speceval.load_spec(spec_path), SEED)
    temps: list[float] = []
    xs: list[float] = []
    zs: list[float] = []
    heights: list[float] = []
    desert_heights: list[float] = []
    for x in range(-HALF, HALF + 1, GRID):
        for z in range(-HALF, HALF + 1, GRID):
            col = ev.column(x, z)
            ctx = col["ctx"]
            temps.append(ctx["temperature"])
            xs.append(float(x))
            zs.append(float(z))
            heights.append(col["height"])
            if col["biome"] in DESERT_BIOMES:
                desert_heights.append(col["height"])
    r_z = pearson(temps, zs)
    r_x = pearson(temps, xs)
    print(
        f"[{label}] n={len(temps)}  pearson(t,z) {r_z:+.3f}  pearson(t,x) {r_x:+.3f}  "
        f"height p50 {percentile(heights, 0.5)}  p99 {percentile(heights, 0.99)}"
    )
    return {
        "label": label,
        "r_z": r_z,
        "r_x": r_x,
        "desert_n": len(desert_heights),
        "desert_p99": percentile(desert_heights, 0.99) if desert_heights else None,
        "desert_max": max(desert_heights) if desert_heights else None,
    }


def info(name: str, detail: str) -> None:
    print(f"  INFO  {name}: {detail}")


def main() -> int:
    v7 = scan(os.path.join(ROOT, "spec", "v7"), "v7")
    v6 = scan(os.path.join(ROOT, "spec", "v6"), "v6 (frozen, no band)")
    print()

    check(
        "temperature band along z",
        abs(v7["r_z"]) >= 0.5,
        f"|pearson(t,z)| {abs(v7['r_z']):.3f} >= 0.5 (v6 reference {abs(v6['r_z']):.3f})",
    )
    check(
        "band does not run along x",
        abs(v7["r_x"]) <= 0.2,
        f"|pearson(t,x)| {abs(v7['r_x']):.3f} <= 0.2 (v6 reference {abs(v6['r_x']):.3f})",
    )
    desert = (
        f"badlands/ash_flats p99 {v7['desert_p99']} max {v7['desert_max']} "
        f"over {v7['desert_n']} columns <= {DESERT_P99_MAX}"
    )
    desert_ok = (
        v7["desert_n"] > 0
        and v7["desert_p99"] is not None
        and v7["desert_p99"] <= DESERT_P99_MAX
    )
    if ENFORCE_DESERTS:
        check("deserts stay lowland", desert_ok, desert)
    else:
        info("deserts stay lowland (enforced from M18)", desert)

    if FAILURES:
        print(f"\nFAIL ({len(FAILURES)})")
        for line in FAILURES:
            print("  " + line)
        return 1
    print("\ntest_v7_climate: all checks passed")
    return 0


if __name__ == "__main__":
    sys.exit(main())
