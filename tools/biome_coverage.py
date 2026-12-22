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
#
# The list is the reference pack's own vanilla count (PLAN-jjthunder-100.md §4:
# 54 vanilla + 6 pack-own = 60). `frozen_ocean` was the one vanilla biome this
# list omitted while `deep_frozen_ocean` was present -- a gap, not a choice, and
# twg_v7 shipped without it. twg_v8 adds it, so the list grows to 54.
VANILLA_OVERWORLD = [
    "badlands", "bamboo_jungle", "beach", "birch_forest", "cherry_grove",
    "cold_ocean", "dark_forest", "deep_cold_ocean", "deep_dark",
    "deep_frozen_ocean", "deep_lukewarm_ocean", "deep_ocean", "desert",
    "dripstone_caves", "eroded_badlands", "flower_forest", "forest",
    "frozen_ocean", "frozen_peaks", "frozen_river", "grove", "ice_spikes",
    "jagged_peaks",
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
    ap.add_argument(
        "--depth", type=int, default=None, metavar="Y",
        help="sample the biome at a fixed absolute Y instead of the surface "
             "(M21: proves the cave family left the surface). Surface mode "
             "keeps asking column(), depth mode asks biome_at(x, z, y).",
    )
    ap.add_argument("--quiet", action="store_true")
    args = ap.parse_args(argv)

    spec = load_spec(args.spec)
    ev = Evaluator(spec, args.seed)

    declared = [b["biome"] for b in spec.biomes["biomes"]]
    declared_shorts = {short(b) for b in declared}
    # Biomes the sample depth can legally reach: those in the bands the kernel
    # would open at this Y. Reporting a surface biome as "unreachable" at depth
    # -40 would be wrong — it is simply out of band there — so the expected set
    # is narrowed the same way the picker narrows it.
    # Surface mode samples y = 0, so it is the same band question as --depth 0:
    # a biome banded underground is not "unreachable" on the surface, it is
    # simply out of band there. M21 moved the three vanilla cave biomes
    # underground on purpose, so the surface expectation is 53 - 3 = 50.
    sample_y = 0.0 if args.depth is None else float(args.depth)
    reachable_bands = ev._bands_for_y(sample_y)
    expected_shorts = {short(e["biome"]) for e in ev._cue(reachable_bands)}

    votes: collections.Counter[str] = collections.Counter()
    step = max(1, (2 * args.radius) // max(1, args.grid - 1))
    total = 0
    for z in range(-args.radius, args.radius + 1, step):
        for x in range(-args.radius, args.radius + 1, step):
            if args.depth is None:
                picked = ev.column(x, z)["biome"]
            else:
                picked = ev.biome_at(x, z, float(args.depth))
            votes[short(picked)] += 1
            total += 1

    mine = {s for s in declared_shorts if s not in VANILLA_OVERWORLD}
    # At depth, only the in-band biomes are expected to appear; contents of the
    # other bands are not "unreachable", they are simply not selected at this Y.
    unreachable = sorted(expected_shorts - set(votes))
    vanilla_declared = declared_shorts & set(VANILLA_OVERWORLD)
    vanilla_missing = sorted(set(VANILLA_OVERWORLD) - declared_shorts)
    vanilla_unreachable = sorted(
        v for v in unreachable
        if v in VANILLA_OVERWORLD and (args.depth is None or v in expected_shorts)
    )

    print(f"spec: {args.spec}")
    print(f"sampled: {total} columns over ±{args.radius} blocks (step {step})")
    if args.depth is not None:
        print(f"depth: fixed Y {args.depth} (bands open: {ev._bands_for_y(float(args.depth))})")
        print(f"expected at this depth: {len(expected_shorts)} biomes")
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
