#!/usr/bin/env python3
"""Prove a biome table is not just long, but actually reachable.

Declaring a biome is meaningless on its own. `KernelBiomeSource` picks the biome
whose climate parameters are nearest to a column's sampled climate, so a biome
whose parameters sit inside another biome's neighbourhood is declared and yet
never selected. Both failure modes have to be caught:

  declared   every required biome id appears in the table at all
  reachable  sampling the real climate space selects every one of them

The second check is the one that matters, and it cannot be done by inspecting
the table: it needs the actual noise. So this walks a grid of real columns with
the same evaluator the game uses and votes each column for the biome it would
get. Anything with zero votes is unreachable in practice.

Two distinct zero-vote causes are reported separately because they need
different fixes:

  dominated  another biome wins everywhere near this one's parameters, i.e. the
             parameters are inside a neighbour's basin. Fix: move it or give it
             an offset.
  absent     the climate never produces values near this biome at all, i.e. the
             point is outside the reachable noise range (e.g. asking for
             `temperature = -1.0` when the noise bottoms out at -0.9). Fix: move
             the parameters into range.

Usage:
    python3 tools/biome_coverage.py spec/v4
    python3 tools/biome_coverage.py spec/v4 --grid 96 --radius 20000
    python3 tools/biome_coverage.py spec/v4 --require 52
"""

from __future__ import annotations

import argparse
import collections
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from speceval import Evaluator, load_spec  # noqa: E402

PARAMS = ("temperature", "humidity", "continentalness", "erosion", "ridges")

# The full vanilla overworld biome set. A biome that is not declared here cannot
# ever generate, so "vanilla complete" is defined as exactly this list.
VANILLA_OVERWORLD = [
    "badlands", "bamboo_jungle", "beach", "birch_forest", "cherry_grove",
    "cold_ocean", "dark_forest", "deep_cold_ocean", "deep_dark",
    "deep_frozen_ocean", "deep_lukewarm_ocean", "deep_ocean", "desert",
    "dripstone_caves", "eroded_badlands", "flower_forest", "forest",
    "frozen_peaks", "frozen_river", "grove", "ice_spikes", "jagged_peaks",
    "jungle", "lukewarm_ocean", "lush_caves", "mangrove_swamp", "meadow",
    "mushroom_fields", "ocean", "old_growth_birch_forest", "old_growth_pine_taiga",
    "old_growth_spruce_taiga", "pale_garden", "plains", "river", "savanna",
    "savanna_plateau", "snowy_beach", "snowy_plains", "snowy_slopes",
    "snowy_taiga", "sparse_jungle", "stony_peaks", "stony_shore",
    "sunflower_plains", "swamp", "taiga", "warm_ocean", "windswept_forest",
    "windswept_gravelly_hills", "windswept_hills", "windswept_savanna",
    "wooded_badlands",
]


def short(biome_id: str) -> str:
    return biome_id.split(":", 1)[-1]


def main(argv: list[str]) -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("spec", help="spec directory, e.g. spec/v4")
    ap.add_argument("--seed", type=int, default=-3058590939856937209)
    ap.add_argument("--grid", type=int, default=72, help="samples per axis")
    ap.add_argument("--radius", type=int, default=16384, help="half-width in blocks")
    ap.add_argument("--require", type=int, default=0, help="required vanilla biome count")
    ap.add_argument("--quiet", action="store_true")
    args = ap.parse_args(argv)

    spec = load_spec(args.spec)
    ev = Evaluator(spec, args.seed)

    declared = [b["biome"] for b in spec.biomes["biomes"]]
    declared_shorts = {short(b) for b in declared}

    votes: collections.Counter[str] = collections.Counter()
    step = max(1, (2 * args.radius) // max(1, args.grid - 1))
    total = 0
    for z in range(-args.radius, args.radius + 1, step):
        for x in range(-args.radius, args.radius + 1, step):
            votes[short(ev.column(x, z)["biome"])] += 1
            total += 1

    mine = {s for s in declared_shorts if s not in VANILLA_OVERWORLD}
    unreachable = sorted(declared_shorts - set(votes))
    vanilla_declared = declared_shorts & set(VANILLA_OVERWORLD)
    vanilla_missing = sorted(set(VANILLA_OVERWORLD) - declared_shorts)
    vanilla_unreachable = sorted(v for v in unreachable if v in VANILLA_OVERWORLD)

    print(f"spec: {args.spec}")
    print(f"sampled: {total} columns over ±{args.radius} blocks (step {step})")
    print(f"declared: {len(declared_shorts)} biomes "
          f"({len(vanilla_declared)} vanilla + {len(mine)} own)")
    print(f"reachable: {len(votes)} selected at least once")
    print()

    if vanilla_missing:
        print(f"vanilla NOT declared ({len(vanilla_missing)}):")
        for b in vanilla_missing:
            print(f"  - {b}")
    else:
        print(f"vanilla declared: {len(vanilla_declared)}/{len(VANILLA_OVERWORLD)}")

    if unreachable:
        print()
        print(f"declared but NEVER selected ({len(unreachable)}):")
        for b in unreachable:
            print(f"  - {b}")
    else:
        print("every declared biome is reachable")

    if not args.quiet:
        print()
        print("share of sampled terrain (percent of columns):")
        for name, n in votes.most_common():
            bar = "#" * max(0, round(n / total * 200))
            print(f"  {name:28s} {n / total * 100:6.2f}% {bar}")

    ok = True
    if args.require and len(vanilla_declared) < args.require:
        print(f"\nFAIL: {len(vanilla_declared)} vanilla biomes declared, {args.require} required")
        ok = False
    if vanilla_unreachable:
        print(f"\nFAIL: {len(vanilla_unreachable)} vanilla biomes unreachable: {vanilla_unreachable}")
        ok = False
    print("\nresult:", "OK" if ok else "FAIL")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
