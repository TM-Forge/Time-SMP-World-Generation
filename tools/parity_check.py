#!/usr/bin/env python3
"""
Gate G9 — parity check: compares a candidate world capture against the
Larion v4.3.0 reference fixture, per system, and reports every delta.

    python3 tools/parity_check.py spec/reference/<ref>.json \
        /tmp/opencode/sample.json --out docs/parity-report.md

Comparison policy (user decision): nothing is auto-accepted. Geometry and
geology must match exactly; every mismatch is listed as evidence for a
case-by-case decision (see plan PLAN-parity-4.3.md §P2).

  ground   exact  — solid-top height (geology, ignores vegetation)
  surface  exact  — first solid/fluid block below ground
  soil     exact  — count of soil blocks before stone
  top[]    exact  — first N geology blocks (feature/plant blocks filtered)
  biome    exact  — biome id at ground-1
  height   info   — WORLD_SURFACE (vegetation-dependent; mismatch = note)
  air      warn   — air cells below surface (cave carving), tolerance below

Exit code: 0 = no exact-field mismatches, 1 = mismatches (report written).
"""

import argparse
import json
import sys
from pathlib import Path

# blocks placed by features/weather — excluded from exact `top` comparison
FEATURE_BLOCKS_PREFIX = (
    "minecraft:short_grass", "minecraft:tall_grass", "minecraft:fern",
    "minecraft:large_fern", "minecraft:vine", "minecraft:glow_lichen",
    "minecraft:mushroom", "minecraft:brown_mushroom", "minecraft:red_mushroom",
    "minecraft:dead_bush", "minecraft:seagrass", "minecraft:kelp",
    "minecraft:lily_pad", "minecraft:snow", "minecraft:small_dripleaf",
    "minecraft:big_dripleaf", "minecraft:torchflower", "minecraft:spore_blossom",
    "minecraft:hanging_roots", "minecraft:rooted_dirt_plant",
    "minecraft:sugar_cane", "minecraft:bamboo", "minecraft:cactus",
    "minecraft:flower", "minecraft:dandelion", "minecraft:poppy",
    "minecraft:blue_orchid", "minecraft:allium", "minecraft:azure_bluet",
    "minecraft:red_tulip", "minecraft:orange_tulip", "minecraft:white_tulip",
    "minecraft:pink_tulip", "minecraft:oxeye_daisy", "minecraft:cornflower",
    "minecraft:lily_of_the_valley", "minecraft:wither_rose",
    "minecraft:torchflower_crop", "minecraft:cake",
)
FEATURE_EXACT = ("minecraft:snow_layer",)


def is_feature(block):
    if block is None:
        return False
    if block in FEATURE_EXACT:
        return False
    return any(block.startswith(p) for p in FEATURE_BLOCKS_PREFIX) or \
        block.endswith("_sapling") or block.endswith("_leaves") or \
        block.endswith("_log") or block.endswith("_wood") or \
        block.endswith("_roots") or block == "minecraft:air" or \
        block == "minecraft:cave_air"


def load(path):
    d = json.loads(Path(path).read_text())
    return d, {(c["x"], c["z"]): c for c in d["columns"]}


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("reference")
    ap.add_argument("candidate")
    ap.add_argument("--out", type=Path, default=None)
    ap.add_argument("--air-tolerance", type=int, default=12,
                    help="max |air_ref - air_cand| per column before WARN")
    ap.add_argument("--max-list", type=int, default=60)
    args = ap.parse_args()

    ref, ref_cols = load(args.reference)
    cand, cand_cols = load(args.candidate)

    shared = sorted(set(ref_cols) & set(cand_cols))
    only_ref = sorted(set(ref_cols) - set(cand_cols))
    only_cand = sorted(set(cand_cols) - set(ref_cols))

    mismatches = {k: [] for k in ("ground", "surface", "soil", "biome", "top")}
    height_notes = []
    air_warns = []
    matched = 0

    for key in shared:
        r, c = ref_cols[key], cand_cols[key]
        bad = False
        if r.get("ground") != c.get("ground"):
            mismatches["ground"].append(
                (key, r.get("ground"), c.get("ground")))
            bad = True
        if r.get("surface") != c.get("surface"):
            mismatches["surface"].append(
                (key, r.get("surface"), c.get("surface")))
            bad = True
        if r.get("soil") != c.get("soil"):
            mismatches["soil"].append((key, r.get("soil"), c.get("soil")))
            bad = True
        if r.get("biome") != c.get("biome"):
            mismatches["biome"].append(
                (key, r.get("biome"), c.get("biome")))
            bad = True
        rtop = [b for b in r.get("top", []) if not is_feature(b)]
        ctop = [b for b in c.get("top", []) if not is_feature(b)]
        if rtop != ctop:
            mismatches["top"].append((key, rtop[:8], ctop[:8]))
            bad = True
        if not bad:
            matched += 1
        if r.get("height") != c.get("height"):
            height_notes.append((key, r.get("height"), c.get("height")))
        ra, ca = r.get("air"), c.get("air")
        if ra is not None and ca is not None and abs(ra - ca) > args.air_tolerance:
            air_warns.append((key, ra, ca))

    exact_total = len(shared) * len(mismatches)
    exact_bad = sum(len(v) for v in mismatches.values())

    lines = []
    lines.append("# Parity report (G9)")
    lines.append("")
    lines.append(f"- reference: `{ref['meta'].get('label')}` "
                 f"(seed {ref['meta'].get('seed')}, {ref['meta']['columns']} cols)")
    lines.append(f"- candidate: `{cand['meta'].get('label')}` "
                 f"(seed {cand['meta'].get('seed')}, {cand['meta']['columns']} cols)")
    lines.append(f"- shared columns: {len(shared)} "
                 f"(only-ref {len(only_ref)}, only-cand {len(only_cand)})")
    lines.append(f"- fully matching columns: {matched}/{len(shared)}")
    lines.append("")
    lines.append("| field | mismatches | status |")
    lines.append("|---|---|---|")
    for field, rows in mismatches.items():
        status = "PASS" if not rows else "**FAIL — needs decision**"
        lines.append(f"| {field} | {len(rows)} | {status} |")
    lines.append(f"| height (info, vegetation) | {len(height_notes)} | note |")
    lines.append(f"| below-surface air (cave ±{args.air_tolerance}) "
                 f"| {len(air_warns)} | warn |")
    lines.append("")

    for field, rows in mismatches.items():
        if not rows:
            continue
        lines.append(f"## {field} mismatches ({len(rows)})")
        for key, rv, cv in rows[:args.max_list]:
            lines.append(f"- `{key}`: reference `{rv}` vs candidate `{cv}`")
        if len(rows) > args.max_list:
            lines.append(f"- ... and {len(rows) - args.max_list} more")
        lines.append("")

    if height_notes:
        lines.append(f"## height notes ({len(height_notes)})")
        for key, rv, cv in height_notes[:args.max_list]:
            lines.append(f"- `{key}`: ref {rv} vs cand {cv}")
        lines.append("")

    if air_warns:
        lines.append(f"## below-surface air warnings ({len(air_warns)})")
        for key, rv, cv in air_warns[:args.max_list]:
            lines.append(f"- `{key}`: ref {rv} vs cand {cv}")
        lines.append("")

    report = "\n".join(lines)
    if args.out:
        args.out.parent.mkdir(parents=True, exist_ok=True)
        args.out.write_text(report + "\n")
        print(f"report -> {args.out}")
    print(report.splitlines()[6] if len(report.splitlines()) > 6 else report)
    print(f"\nexact mismatches: {exact_bad}/{exact_total} "
          f"over {len(shared)} shared columns")
    return 1 if exact_bad else 0


if __name__ == "__main__":
    sys.exit(main())
