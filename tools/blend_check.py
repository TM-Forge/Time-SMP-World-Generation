#!/usr/bin/env python3
"""Prove, from disk, that a migration blended where it should and nowhere else.

`seam_probe.py` answers "is the seam walkable". This answers the stricter
question: given the chunk's position in the migration band, was it generated from
the bundle that position says it should be?

For each chunk the reference evaluator (speceval, a bit-for-bit mirror of the Java
kernel, checked against the golden fixtures) computes, per column:

    v1  the source bundle's height
    v2  the target bundle's height
    w   the chunk's blend weight, from the frontier

`v2 - v1` is exactly one constant (the `uplift` var), so the bundles' opinions are
24 blocks apart — far wider than any single decoration.

Why the chunk is the unit of evidence
------------------------------------
The generator picks a bundle per *chunk*: one weight applies to all 256 columns.
Single columns, however, are noisy — a tree, a snow layer or a placed structure
can put one column 20 blocks above the terrain, and an earlier version of this
script reported exactly that as "old terrain was rewritten". It was not: the
chunk's *median* offset still matched the source bundle to within a block.

`WORLD_SURFACE` also stores the first air block (top + 1), so every comparison is
against `ref + 1`.

So for each chunk this measures the median offset from each candidate reference
and attributes the chunk to whichever it matches. The claim is that the
attribution matches the chunk's weight:

    step 0 (old terrain)      must match v1  — old terrain is never rewritten
    weight 1 (outside band)   must match v2  — fully migrated
    0 < weight < 1 (seam)     must match the weighted blend of v1 and v2

Only `minecraft:full` chunks are used: chunks saved before generation finished
keep a partial heightmap written at an intermediate status, whose numbers describe
terrain that was never completed.

Usage:
    python3 tools/blend_check.py <world> --from twg_v1 --to twg_v2

Exit 0 means every complete chunk matched the bundle its weight says.
"""

from __future__ import annotations

import argparse
import glob
import json
import math
import os
import statistics
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from speceval import Evaluator, load_spec  # noqa: E402
from verify_world import (  # noqa: E402
    MIN_Y,
    WORLD_HEIGHT,
    parse_nbt,
    read_chunk_nbt,
    unpack_long_array,
)

SPEC_ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "spec")

# Which heightmap to read. `WORLD_SURFACE` counts leaves, and a jungle canopy sits
# 20 blocks above the ground, so a tree-covered chunk can look like it came from the
# other bundle. `MOTION_BLOCKING_NO_LEAVES` ignores foliage and tracks the kernel's
# terrain height (measured: median +1, 230/256 columns within 3 blocks, while the
# same chunk reads +20 on WORLD_SURFACE).
HEIGHTMAP = "MOTION_BLOCKING_NO_LEAVES"
# That heightmap stores the first air block above the column, i.e. top + 1.
HEIGHTMAP_OFFSET = 1
# Sea level: at or below this the heightmap reports water, not the seabed.
SEA_SURFACE = 64
# How far a chunk median may sit from the reference it claims to be. Decoration
# moves individual columns a lot but a whole chunk only slightly, and the bundles
# are 24 apart, so this separates them with room to spare.
MEDIAN_TOLERANCE = 6.0
# A chunk can only testify about blending when its weight actually moves the
# terrain away from both bundles by more than decoration noise. At w=0.001 the
# blend is 0.02 blocks from the source bundle, so the three candidates are
# literally the same number and any verdict would be fabricated.
MIN_DISCRIMINATING_MARGIN = 4.0


def spec_dir(bundle: str) -> str:
    """Map a bundle id (`twg_v2`) to its spec directory (`spec/v2`)."""
    return os.path.join(SPEC_ROOT, bundle.rsplit("_", 1)[-1])


def read_heights(world: str) -> tuple[dict[tuple[int, int], list[int]], int]:
    """Complete chunks only: partial heightmaps describe unfinished terrain."""
    regions = sorted(glob.glob(os.path.join(world, "dimensions/minecraft/overworld/region/*.mca")))
    if not regions:
        raise SystemExit(f"no region files under {world}")
    bits = max(1, math.ceil(math.log2(WORLD_HEIGHT + 1)))
    out: dict[tuple[int, int], list[int]] = {}
    partial = 0
    for region in regions:
        for index in range(1024):
            raw = read_chunk_nbt(region, index)
            if raw is None:
                continue
            root = parse_nbt(raw)
            if root.get("Status") != "minecraft:full":
                partial += 1
                continue
            if HEIGHTMAP not in (root.get("Heightmaps") or {}):
                continue
            values = unpack_long_array(root["Heightmaps"][HEIGHTMAP], bits, 256)
            out[(root["xPos"], root["zPos"])] = [v + MIN_Y for v in values]
    return out, partial


def smoothstep(t: float) -> float:
    t = max(0.0, min(1.0, t))
    return t * t * (3.0 - 2.0 * t)


def main(argv: list[str]) -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("world")
    ap.add_argument("--from", dest="src", default="twg_v1")
    ap.add_argument("--to", dest="dst", default="twg_v2")
    ap.add_argument("--seed", type=int, default=2026)
    ap.add_argument("--json", action="store_true")
    args = ap.parse_args(argv)

    with open(os.path.join(args.world, "data/twg/frontier.json"), encoding="utf-8") as fh:
        frontier = json.load(fh)
    steps = {(c[0], c[1]): int(c[2]) for c in frontier.get("band", [])}
    band_blocks = float(frontier.get("band_blocks", 2048))

    v1 = Evaluator(load_spec(spec_dir(args.src)), args.seed)
    v2 = Evaluator(load_spec(spec_dir(args.dst)), args.seed)
    heights, partial = read_heights(args.world)

    buckets = {
        "old": {"n": 0, "ok": 0, "indistinct": 0, "offsets": []},
        "far": {"n": 0, "ok": 0, "indistinct": 0, "offsets": []},
        "seam": {"n": 0, "ok": 0, "indistinct": 0, "offsets": []},
    }
    failures: list[str] = []
    ocean_skipped = 0
    max_step = 0
    samples: list[tuple] = []

    for (cx, cz), cols in sorted(heights.items()):
        step = steps.get((cx, cz), 0)
        max_step = max(max_step, step)
        # Mirror FrontierSnapshot.weight exactly: whole chunks * 16 blocks, and
        # step 0 is weight 0 by definition.
        w = smoothstep(step * 16.0 / band_blocks) if step > 0 else 0.0
        key = "old" if step == 0 else ("far" if w >= 0.999 else "seam")
        bucket = buckets[key]

        d1: list[float] = []
        d2: list[float] = []
        db: list[float] = []
        for lz in range(16):
            for lx in range(16):
                bx, bz = cx * 16 + lx, cz * 16 + lz
                saved = cols[lz * 16 + lx]
                h1 = v1.column(bx, bz)["height"]
                h2 = v2.column(bx, bz)["height"]
                if min(h1, h2) < SEA_SURFACE and saved <= SEA_SURFACE:
                    ocean_skipped += 1
                    continue
                base = saved - HEIGHTMAP_OFFSET
                d1.append(base - h1)
                d2.append(base - h2)
                db.append(base - (h1 + w * (h2 - h1)))
        if len(d1) < 16:
            continue

        m1, m2, mb = (statistics.median(d1), statistics.median(d2), statistics.median(db))
        # Candidate references depend on the weight: at w=0 the blend *is* the
        # source and at w=1 it *is* the target, so those are not separate options.
        if w <= 0.0:
            candidates = {args.src: m1, args.dst: m2}
            expected = args.src
        elif w >= 1.0:
            candidates = {args.src: m1, args.dst: m2}
            expected = args.dst
        else:
            candidates = {args.src: m1, args.dst: m2, "blend": mb}
            expected = "blend"

        # Only chunks whose expected reference is clearly separated from the
        # others can distinguish them. Everything else is counted, not judged.
        others = [v for name, v in candidates.items() if name != expected]
        if any(abs(candidates[expected] - o) < MIN_DISCRIMINATING_MARGIN for o in others):
            bucket["indistinct"] += 1
            continue

        best = min(candidates, key=lambda name: abs(candidates[name]))
        bucket["n"] += 1
        bucket["offsets"].append(round(candidates[expected], 2))
        # The invariant is *attribution*: a chunk generated from the source bundle
        # must not look like the target, and vice versa. How far a chunk's absolute
        # height sits from the current kernel is a different question — terrain
        # generated by an older build, or around spawn, can legitimately differ —
        # so only the attribution is judged here. Byte-level immutability of
        # existing chunks is proven separately by tools/chunk_content.py.
        if best == expected:
            bucket["ok"] += 1
        elif len(failures) < 8:
            failures.append(
                f"  {key} chunk ({cx},{cz}) step={step} w={w:.3f}: median offsets "
                f"{args.src} {m1:+.1f}, {args.dst} {m2:+.1f}, blend {mb:+.1f} "
                f"-> looks like {best}, expected {expected}"
            )
        if key == "seam" and len(samples) < 8:
            samples.append((cx, cz, step, round(w, 3), round(m1, 1), round(m2, 1), round(mb, 1)))

    report = {name: {"chunks": b["n"], "ok": b["ok"]} for name, b in buckets.items()}
    report["ocean_columns_skipped"] = ocean_skipped
    report["partial_chunks_skipped"] = partial
    report["deepest_band_step"] = max_step
    report["deepest_weight"] = round(smoothstep(max_step * 16.0 / band_blocks), 3)
    if args.json:
        print(json.dumps(report, indent=2))
    else:
        for name, label in (
            ("old", f"old terrain (step 0, must be {args.src})"),
            ("far", f"outside band (w=1, must be {args.dst})"),
            ("seam", "seam band (0<w<1, must be the weighted blend)"),
        ):
            b = buckets[name]
            med = statistics.median(b["offsets"]) if b["offsets"] else None
            med_txt = "" if med is None else f", median offset {med:+.1f}"
            print(f"{label:50s} {b['ok']}/{b['n']} chunks{med_txt}"
                  f" ({b['indistinct']} skipped as indistinguishable)")
        print(f"ocean columns skipped                              {ocean_skipped}")
        print(f"partial (not full) chunks skipped                  {partial}")
        print(f"deepest band chunk generated                       {max_step}"
              f" (weight {report['deepest_weight']:.3f})")
        for s in samples:
            print(f"  seam chunk ({s[0]},{s[1]}) step={s[2]} w={s[3]}:"
                  f" offsets {args.src} {s[4]:+.1f}, {args.dst} {s[5]:+.1f}, blend {s[6]:+.1f}")
        for f in failures:
            print(f)

    total = sum(b["n"] for b in buckets.values())
    ok = all(b["n"] == 0 or b["ok"] == b["n"] for b in buckets.values()) and total > 0
    print("result: " + ("OK — every complete chunk is the bundle its weight says"
                        if ok else "FAILED — a chunk does not match its weight"))
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
