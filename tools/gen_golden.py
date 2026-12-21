#!/usr/bin/env python3
"""Generate golden fixtures for the Java kernel from the Python reference evaluator.

tools/speceval.py is an independent pure-Python implementation of the kernel
math. The golden file it produces is checked into src/test/resources/golden and
compared bit-for-bit against the Java kernel in CI (GoldenFixtureTest).

Usage: python3 tools/gen_golden.py [--check]
"""

from __future__ import annotations

import json
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(ROOT, "tools"))
import speceval  # noqa: E402

SPEC_DIR = os.path.join(ROOT, "spec", "v1")
OUT_DIR = os.path.join(ROOT, "src", "test", "resources", "golden", "twg_v1")
OUT_FILE = os.path.join(OUT_DIR, "26.3.json")

SEEDS = [0, 12345, -4172144997902289642]
YS = [-60, 0, 40, 63, 200, 600, 1200, 1800, 2031, 2040, 2047, 2048]
SAMPLES_PER_SEED = 12
COORD_SPAN = 30000


def lcg(state: int) -> int:
    return (state * 6364136223846793005 + 1442695040888963407) & ((1 << 64) - 1)


def sample_coords(seed: int, count: int) -> list[tuple[int, int]]:
    state = (seed ^ 0x5EED5EED5EED5EED) & ((1 << 64) - 1)
    out = []
    for _ in range(count):
        state = lcg(state)
        x = ((state >> 16) & 0xFFFFFF) / 0xFFFFFF * COORD_SPAN * 2 - COORD_SPAN
        state = lcg(state)
        z = ((state >> 16) & 0xFFFFFF) / 0xFFFFFF * COORD_SPAN * 2 - COORD_SPAN
        out.append((int(x), int(z)))
    return out


def find_peak(ev: speceval.Evaluator, seed: int) -> tuple[int, int, int]:
    """Coarse grid over a 80k x 80k block region, then refine to an exact 2047 summit."""
    best = None
    step = 500
    for x in range(-40000, 40001, step):
        for z in range(-40000, 40001, step):
            h = ev.column(x, z)["height"]
            if best is None or h > best[2]:
                best = (x, z, h)
    x, z, h = best
    step = 250
    while step >= 4 and h < 2047:
        improved = False
        for dx, dz in ((step, 0), (-step, 0), (0, step), (0, -step), (step, step), (step, -step), (-step, step), (-step, -step)):
            nh = ev.column(x + dx, z + dz)["height"]
            if nh > h:
                x, z, h = x + dx, z + dz, nh
                improved = True
        if not improved:
            step //= 2
    return x, z, h


def build() -> dict:
    spec = speceval.load_spec(SPEC_DIR)
    climate_keys = list(spec.climate["eval_order"])
    seeds = {}
    for seed in SEEDS:
        ev = speceval.Evaluator(spec, seed)
        samples = []
        for x, z in sample_coords(seed, SAMPLES_PER_SEED):
            col = ev.column(x, z)
            ctx = col["ctx"]
            densities = []
            for y in YS:
                d = ev.density(x, float(y), z, ctx)
                densities.append(d)
            samples.append(
                {
                    "x": x,
                    "z": z,
                    "climate": {k: ctx[k] for k in climate_keys},
                    "height": col["height"],
                    "biome": col["biome"],
                    "densities": densities,
                    "surface_top": ev.surface_block(col, col["height"] - 1, 0),
                    "surface_filler": ev.surface_block(col, col["height"] - 2, 1),
                    "biome_at_y0": ev.pick_biome(ctx),
                }
            )
        px, pz, ph = find_peak(ev, seed)
        if ph != 2047:
            raise SystemExit(f"no 2047 peak found for seed {seed} (best {ph} at {px},{pz})")
        peak_ctx = ev.column(px, pz)["ctx"]
        # density just above/below the cap must confine natural blocks to Y 2047
        cap_2047 = ev.density(px, 2047.0, pz, peak_ctx)
        cap_2048 = ev.density(px, 2048.0, pz, peak_ctx)
        seeds[str(seed)] = {
            "samples": samples,
            "peak": {"x": px, "z": pz, "height": ph, "density_2047": cap_2047, "density_2048": cap_2048, "biome": ev.column(px, pz)["biome"]},
        }
    return {
        "schema": 1,
        "bundle": "twg_v1",
        "mc": "26.3",
        "ys": YS,
        "seeds": seeds,
    }


def main(argv: list[str]) -> int:
    fixture = build()
    data = (json.dumps(fixture, sort_keys=True, indent=1) + "\n").encode("utf-8")
    if "--check" in argv:
        if not os.path.exists(OUT_FILE) or open(OUT_FILE, "rb").read() != data:
            print("golden fixture is stale; run python3 tools/gen_golden.py")
            return 1
        print("golden fixture up to date")
        return 0
    os.makedirs(OUT_DIR, exist_ok=True)
    with open(OUT_FILE, "wb") as fh:
        fh.write(data)
    print(f"wrote {OUT_FILE} ({len(data)} bytes)")
    for seed, info in fixture["seeds"].items():
        p = info["peak"]
        print(f" seed {seed}: peak height {p['height']} at ({p['x']},{p['z']}) biome {p['biome']} density@2047={p['density_2047']:.4f} density@2048={p['density_2048']:.4f}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
