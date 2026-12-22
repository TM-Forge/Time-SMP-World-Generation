#!/usr/bin/env python3
"""Generates the twg_v7 surface fixture that the Java cliff parity test reads.

Why a fixture and not a property test
-------------------------------------
The cliff rule lives in two hand-written copies -- `tools/speceval.py` and
`KernelEvaluator.surfaceProfile` -- and a rule that only "looks right" in one of
them is exactly the bug `stone_above_y` hid for months. So this tool records
what the Python reference answers for a set of real columns and the Java test
asserts the same block ids. Any divergence in the neighbour probe, in the rule
order (biome -> treeline -> cliff -> snow) or in the sea-level guard fails CI.

What it pins
------------
* `top` and `filler` at depth 0 and 1 for every sampled column.
* `changed`: whether removing the `cliff` rule would change the top block. The
  Java test asserts that *only* these columns differ when the rule is
  suppressed, which is what proves the rule cannot spill onto flat ground.
* `step`: the measured 1-block neighbour difference, so the test can check the
  rule fired exactly where the published threshold says it must.

Sampled columns are deliberately enriched: every cliff column in the grid is
included (there are only a few) plus an even spread of ordinary ground, so a
regression on the rare case is not diluted by the common one.

Run:  python3 tools/gen_v7_surface_fixture.py
Check: python3 tools/gen_v7_surface_fixture.py --check
"""

from __future__ import annotations

import copy
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import speceval

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SPEC_DIR = os.path.join(ROOT, "spec", "v7")
OUT = os.path.join(ROOT, "src", "test", "resources", "golden", "twg_v7", "surface.json")
SEED = 4860724894031800476
STEP = 192
HALF = 8192
NEIGHBOURS = ((1, 0), (-1, 0), (0, 1), (0, -1))


def suppressed(spec: speceval.Spec) -> speceval.Spec:
    """The same spec with the cliff rule removed -- the baseline to diff against."""
    base = copy.deepcopy(spec)
    surface = dict(spec.surface)
    surface.pop("cliff", None)
    base.surface = surface
    return base


def step_of(ev: speceval.Evaluator, x: int, z: int, h: int) -> int:
    return max(abs(ev.column(x + dx, z + dz)["height"] - h) for dx, dz in NEIGHBOURS)


def build() -> dict:
    spec = speceval.load_spec(SPEC_DIR)
    ev = speceval.Evaluator(spec, SEED)
    base = suppressed(spec)
    sea = int(spec.world["sea_level"])
    min_step = int(spec.surface["cliff"]["min_step"])

    changed, plain = [], []
    for x in range(-HALF, HALF + 1, STEP):
        for z in range(-HALF, HALF + 1, STEP):
            col = ev.column(x, z)
            h = col["height"]
            if h < sea:
                continue
            top = ev.surface_block(col, h, 0)
            without = speceval.surface_rule(base, col, h, 0, None)
            row = {
                "x": x,
                "z": z,
                "height": h,
                "biome": col["biome"],
                "step": step_of(ev, x, z, h),
                "top": top,
                "filler": ev.surface_block(col, h, 1),
                "baseline_top": without,
            }
            (changed if top != without else plain).append(row)

    # The cliff columns are rare, so they are all kept; the baseline only needs
    # enough ordinary ground to catch a rule that fires where it should not.
    sampled = changed + plain[:: max(1, len(plain) // 220)]
    sampled.sort(key=lambda r: (r["x"], r["z"]))
    return {
        "schema": 1,
        "bundle": "twg_v7",
        "seed": SEED,
        "grid": {"step": STEP, "half": HALF},
        "sea_level": sea,
        "min_step": min_step,
        "counts": {"changed": len(changed), "sampled": len(sampled)},
        "columns": sampled,
    }


def main() -> int:
    data = build()
    text = json.dumps(data, indent=4, sort_keys=True) + "\n"
    if "--check" in sys.argv:
        try:
            with open(OUT, encoding="utf-8") as fh:
                current = fh.read()
        except FileNotFoundError:
            print(f"gen_v7_surface_fixture: missing {OUT}")
            return 1
        if current != text:
            print("gen_v7_surface_fixture: fixture is stale -- regenerate it")
            return 1
        print("gen_v7_surface_fixture: up to date")
        return 0
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", encoding="utf-8") as fh:
        fh.write(text)
    print(f"wrote {OUT}: {data['counts']['changed']} cliff columns, "
          f"{data['counts']['sampled']} sampled, min_step {data['min_step']}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
