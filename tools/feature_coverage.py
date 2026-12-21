#!/usr/bin/env python3
"""Prove every biome in a spec actually gets features, not just a JSON entry.

M11's gate: each declared biome must either have placed features in at least one
generation step, or be water (oceans, rivers, beaches) where zero features is the
correct answer. The failure this catches is a biome that exists on the map but
generates as a flat, empty surface forever — a hole in the world that no
validator looking at structures or heights would ever see.

A biome is "covered" when features.json gives its short name at least one step.
The check is deliberately per-biome rather than per-feature: a spec with 22
features all assigned to one biome would pass a feature count and still leave 57
barren biomes.

Usage:
    python3 tools/feature_coverage.py spec/v4
"""

from __future__ import annotations

import json
import os
import sys

# Biomes where an empty feature list is correct: their surface rule already
# places sand/gravel/water and a tree or tuft would land in the sea.
WATER = {
    "ocean", "deep_ocean", "cold_ocean", "deep_cold_ocean",
    "lukewarm_ocean", "deep_lukewarm_ocean", "warm_ocean",
    "deep_frozen_ocean", "river", "frozen_river",
}


def main(argv: list[str]) -> int:
    spec_dir = argv[1] if len(argv) > 1 else "spec/v4"
    with open(os.path.join(spec_dir, "biomes.json"), encoding="utf-8") as fh:
        biomes = json.load(fh)
    with open(os.path.join(spec_dir, "features.json"), encoding="utf-8") as fh:
        features = json.load(fh)

    per_biome = features.get("biomes", {})
    declared = []
    for entry in biomes["biomes"]:
        render = entry.get("render", entry["biome"])
        short = render.split(":", 1)[-1]
        if short not in declared:
            declared.append(short)

    covered, barren_water, barren_land = [], [], []
    for short in declared:
        steps = per_biome.get(short, {})
        has = any(names for names in steps.values())
        if has:
            covered.append(short)
        elif short in WATER:
            barren_water.append(short)
        else:
            barren_land.append(short)

    print(f"spec: {spec_dir}")
    print(f"declared biomes: {len(declared)}")
    print(f"with features:   {len(covered)}")
    print(f"water, empty ok: {len(barren_water)}")
    if barren_water:
        print("  " + ", ".join(sorted(barren_water)))
    print(f"BARREN (fail):   {len(barren_land)}")
    for short in barren_land:
        print(f"  - {short}")

    ok = not barren_land
    print("\nresult:", "OK" if ok else "FAIL")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv))
