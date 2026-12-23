#!/usr/bin/env python3
"""
Cave / carving parity (completes gate G9 for the cave system).

For every chunk that contains a wanted column, decodes the cave band
(min_y .. sea band) cell-by-cell in BOTH worlds and compares:

  - air fraction per world and per chunk (carved volume)
  - micro Jaccard of air cells (do the same cells cave?)
  - water cells in the band (aquifer flooding)
  - lava cell Y distribution (documented O8 delta: 1.21.1 carver lava
    level above_bottom 8 = -120 vs 26.3 aquifer picker = minY+10 = -118)

Usage:
    python3 tools/cave_parity.py <reference.json> <candidate.json>
        [--band-top 64] [--out report.md]
"""

import argparse
import collections
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from mcreader import (find_world_dir, iter_chunk_nbt,  # noqa: E402
                      section_block_names)

MIN_Y = -128
AIR = {"minecraft:air", "minecraft:cave_air", "minecraft:void_air"}
LAVA = {"minecraft:lava"}
WATER = {"minecraft:water"}


def chunk_set(fixture):
    cols = json.loads(Path(fixture).read_text())["columns"]
    return {(c["x"] >> 4, c["z"] >> 4) for c in cols}


def band_cells(world_root, wanted, band_top):
    """Returns per-chunk sets of air/lava/water cells + lava Ys in the band."""
    region = find_world_dir(Path(world_root))
    out = {}
    for cx, cz, root in iter_chunk_nbt(region):
        if (cx, cz) not in wanted:
            continue
        sections = {s.get("Y"): s for s in root.get("sections", [])}
        air, lava, water = set(), set(), set()
        lava_ys = collections.Counter()
        for sec_y in range(MIN_Y >> 4, ((band_top - 1) >> 4) + 1):
            section = sections.get(sec_y)
            if section is None:
                # absent section = all air in this band
                for i in range(4096):
                    y = (sec_y << 4) + (i >> 8)
                    if MIN_Y <= y < band_top:
                        air.add((cx, cz, y, i))
                continue
            names = section_block_names(section)
            if names is None:
                continue
            for i, n in enumerate(names):
                y = (sec_y << 4) + (i >> 8)
                if not (MIN_Y <= y < band_top):
                    continue
                key = (cx, cz, y, i)
                if n in AIR:
                    air.add(key)
                elif n in LAVA:
                    lava.add(key)
                    lava_ys[y] += 1
                elif n in WATER:
                    water.add(key)
        out[(cx, cz)] = {"air": air, "lava": lava, "water": water,
                         "lava_ys": lava_ys}
    return out


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("reference")
    ap.add_argument("candidate")
    ap.add_argument("--ref-world", required=True)
    ap.add_argument("--cand-world", required=True)
    ap.add_argument("--band-top", type=int, default=64)
    ap.add_argument("--out", type=Path, default=None)
    args = ap.parse_args()

    wanted = chunk_set(args.reference) & chunk_set(args.candidate)
    print(f"[cave] comparing {len(wanted)} shared chunks "
          f"(band {MIN_Y}..{args.band_top})")

    ref = band_cells(args.ref_world, wanted, args.band_top)
    cand = band_cells(args.cand_world, wanted, args.band_top)

    inter = union = 0
    ref_air = cand_air = ref_water = cand_water = 0
    ref_lava = cand_lava = 0
    ref_carved = cand_carved = ref_flood = cand_flood = 0
    per_chunk_j = []
    ref_lava_ys = collections.Counter()
    cand_lava_ys = collections.Counter()
    worst = []
    for key in sorted(wanted):
        r = ref.get(key)
        c = cand.get(key)
        if r is None or c is None:
            continue
        # "carved" = any non-solid cell (air, water or lava): the tube the
        # carvers/aquifers opened. Comparing air alone conflates carving with
        # flooding (a flooded cave has water where a dry one has air).
        rc = r["air"] | r["water"] | r["lava"]
        cc = c["air"] | c["water"] | c["lava"]
        ref_air += len(r["air"])
        cand_air += len(c["air"])
        ref_water += len(r["water"])
        cand_water += len(c["water"])
        ref_lava += len(r["lava"])
        cand_lava += len(c["lava"])
        ref_carved += len(rc)
        cand_carved += len(cc)
        ref_flood += len(r["water"] | r["lava"])
        cand_flood += len(c["water"] | c["lava"])
        ref_lava_ys.update(r["lava_ys"])
        cand_lava_ys.update(c["lava_ys"])
        i = len(rc & cc)
        u = len(rc | cc)
        inter += i
        union += u
        if u:
            j = i / u
            per_chunk_j.append((j, key, len(rc), len(cc)))
            worst.append((j, key, len(rc), len(cc)))

    cells_per_chunk = (args.band_top - MIN_Y) * 256
    total_cells = cells_per_chunk * len(wanted)
    frac_r = ref_air / total_cells
    frac_c = cand_air / total_cells
    jaccard = inter / union if union else 1.0
    worst.sort()

    lines = []
    lines.append("## Cave / carving parity (cell-level)")
    lines.append("")
    lines.append(f"- chunks compared: {len(wanted)}, band {MIN_Y}..{args.band_top} "
                 f"({cells_per_chunk} cells/chunk)")
    frac_cr = ref_carved / total_cells
    frac_cc = cand_carved / total_cells
    flood_r = ref_flood / ref_carved if ref_carved else 0.0
    flood_c = cand_flood / cand_carved if cand_carved else 0.0
    lines.append(f"- **carved fraction** (air+water+lava): reference "
                 f"{frac_cr:.4f} vs candidate {frac_cc:.4f} "
                 f"(Δ {abs(frac_cr - frac_cc):.4f})")
    lines.append(f"- **micro Jaccard of carved cells**: **{jaccard:.4f}** "
                 f"({inter}/{union})")
    lines.append(f"- **flood share within carved**: reference {flood_r:.3f} "
                 f"vs candidate {flood_c:.3f}")
    lines.append(f"- air fraction: reference {frac_r:.4f} vs candidate {frac_c:.4f}")
    lines.append(f"- water cells in band: reference {ref_water} vs candidate {cand_water}")
    lines.append(f"- lava cells in band: reference {ref_lava} vs candidate {cand_lava}")
    if ref_lava_ys:
        ry = ref_lava_ys.most_common(3)
        lines.append(f"- reference lava Y: {ry} (top modes)")
    if cand_lava_ys:
        cy = cand_lava_ys.most_common(3)
        lines.append(f"- candidate lava Y: {cy} (top modes) "
                     f"[expected O8 delta: 1.21.1 carver -120 vs 26.3 aquifer -118]")
    lines.append("")
    if per_chunk_j:
        js = sorted(j for j, *_ in per_chunk_j)
        med = js[len(js) // 2]
        lines.append(f"- per-chunk Jaccard: min {js[0]:.3f}, median {med:.3f}, "
                     f"max {js[-1]:.3f}")
        lines.append(f"- worst chunks: "
                     + ", ".join(f"{k}: {j:.2f} (air {a}→{b})"
                                 for j, k, a, b in worst[:5]))
    lines.append("")
    verdict = ("PASS — carved volume and carved positions agree"
               if abs(frac_cr - frac_cc) < 0.01 and jaccard > 0.85
               else "REVIEW — see numbers above")
    lines.append(f"**verdict: {verdict}**")
    report = "\n".join(lines)
    print(report)
    if args.out:
        with args.out.open("a") as f:
            f.write("\n---\n\n" + report + "\n")
        print(f"[cave] appended to {args.out}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
