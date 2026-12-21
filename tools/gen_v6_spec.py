#!/usr/bin/env python3
"""Generate spec/v6: lower the ceiling to the tallest encodable world (2032).

Why a new bundle again
----------------------
A world is pinned to a bundle *and its manifest hash* (fail-closed), so no byte
of spec/v5 may change under the live world. Everything v5 earned -- the biome
table, structures, features, and the terrain realism pass -- is carried over
verbatim and only `world.json` plus the three ceiling constants in
`terrain.json` are rebuilt.

Why 2096 and not something taller
---------------------------------
A saved chunk stores each section's `Y` as TAG_Byte, so the section number has
to fit a signed byte (-128..127). With `min_y = -64` the last usable section is
127, whose highest block is `127 * 16 + 15 = 2031`. v5 asked for height 2112,
which needs section 131 -- four sections past what a byte can name -- and only
worked because a mixin widened Minecraft's own `min_y + height <= 2032` guard.

2096 is the tallest shape that needs no widening at all: `-64 + 2096 = 2032`,
which is exactly vanilla's own limit. The two reference packs land in the same
place: JJThunder ships `-64..2031` (height 2096) and Terrain Diffusion ships
`min_y=-64, height=2032`. So v6 drops the mixin from the load path entirely and
the summit becomes Y 2031, heightmap 2032.

To keep the summit a summit rather than a truncation, the mountain gain is sized
so `h0` peaks exactly at the ceiling: v5's `max h0` was 2055 with 16 of 2401
summit-box columns above it, and `(2031 - 184) / 1.0 = 1847` lands the same
relief shape on 2031 with no clipping.

What v5 changed (carried over unchanged)
----------------------------------------
v5 fixed four defects, each with a number behind it:

1. **Floating land.** `density = a - b` where
   `a = clamp((height + jag*detail - y + 1)/64, -1, 1.2)` grows only 1/64 per
   block below the surface, while `b = cave * spline_y * spline_h * 1.6` can
   reach 1.6. Near the surface `a` is ~0.016 and `b` can be ~1.5, so the carve
   wins and the surface block ends up sitting on air. Measured: 46.7% of
   columns had their top solid block above the declared `height` (median +3,
   max +12) and 0.2% had >=8 blocks of air directly beneath the top block --
   the island in the screenshot.

2. **One variable drives the whole world.** `relief = peak_shape(massif) * ...`
   and `massif = spline(continentalness)` is 0 for continentalness <= -0.05, so
   relief was forced to exactly 0 on 68.9% of columns. R^2 of height against
   massif was 0.912, against erosion 0.003 and ridges 0.000: erosion and ridges
   had no authority over terrain at all.

3. **No rivers.** `river`/`frozen_river` were declared biomes with nothing in
   `terrain.json` carving them -- 58% of river-biome columns sat above sea
   level, some at Y 1490. A river label with no channel and no valley. The
   first fix, an independent noise line, only reached 54%: the line and the
   anchor's Voronoi cell are unrelated signals. v5 carves the cell itself.

4. **Featureless sea floor.** Because relief was 0 below continentalness -0.05,
   the ocean was a pure monotone ramp of `cont_base`: no seamounts, no trenches,
   no varied island sizes near the coast.

What v6 keeps from v5
---------------------
* `height` *is* the surface: `jag_amp * detail` is folded into it, so the
  rules that read `height` (snow line, rock line, spawn target) see the block
  the player actually stands on.
* The cave carve is gated by **depth below the surface** (`depth_gate`), zero
  for the first 24 blocks. The top 24 blocks of every column are therefore
  solid by construction, which is what makes a floating fragment impossible
  rather than merely unlikely.
* `relief` keeps its mountain term (that is what reaches the ceiling) and
  gains a signed `roll_term` that exists everywhere -- hills above, valleys
  below -- with real authority from erosion and ridges.
* `band` gives the ocean and the coast a non-zero share of that roll, so the
  sea floor has shape and the coastline gets islands of varying size.
* `river_cut` incises the **exact Voronoi cell of the river anchors**: a
  linear-in-climate margin that is >= 0 precisely where the biome is `river` or
  `frozen_river`, so every river column is cut to a floor below sea level and
  no non-river biome is carved at full strength. A channel line inside the
  valley decides how deep, not whether.

Contract that must survive: `peak_heightmap` 2032, `terrain_max_y` 2031, and
53/53 vanilla biomes still reachable (biome choice is climate-only, so terrain
cannot move it -- `biome_coverage.py` re-proves it anyway).

Why the ceiling is 2031 and not 2047
------------------------------------
A saved chunk stores each section's `Y` as TAG_Byte, so section numbers must
fit a signed byte (-128..127). With `min_y = -64` the last usable section is
127, whose highest block is `127 * 16 + 15 = 2047`: `height = 2112` is already
the tallest column a chunk can describe, and anything above it (3008 needs
section 183) overflows the byte and collides with existing sections.

v5 used that full 2112 by widening Minecraft's own `min_y + height <= 2032`
guard with a mixin. v6 keeps the same encodable top but stops four sections
short, at `-64 + 2096 = 2032` -- vanilla's own limit, so the guard needs no
widening at all and every shipped client can load the world as declared. The
two reference packs land in the same place: JJThunder ships `-64..2031` (2096)
and Terrain Diffusion ships `min_y=-64, height=2032`.

Run:  python3 tools/gen_v6_spec.py && python3 tools/build_bundle.py
"""

from __future__ import annotations

import json
import os
import shutil

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "spec", "v5")
DST = os.path.join(ROOT, "spec", "v6")
BUNDLE = "twg_v6"
PREVIOUS = "twg_v5"


# --------------------------------------------------------------------------
# expression builders -- terrain.json is nested JSON, writing it by hand is
# how the density term ended up with a carve it could not beat.
# --------------------------------------------------------------------------
def V(name: str) -> dict:
    return {"op": "var", "name": name}


def Y() -> dict:
    """The block Y being evaluated. This is `{"op":"y"}`, *not* a var lookup."""
    return {"op": "y"}


def N(name: str, xz: float, y: float = 0.0) -> dict:
    return {"op": "noise", "noise": name, "xz_scale": xz, "y_scale": y}


def SP(inp: dict, points: list[tuple[float, float]]) -> dict:
    return {
        "op": "spline",
        "input": inp,
        "points": [{"at": a, "value": v} for a, v in points],
    }


def OP(op: str, a, b=None) -> dict:
    node = {"op": op, "a": a}
    if b is not None:
        node["b"] = b
    return node


def ADD(a, b):
    return OP("add", a, b)


def SUB(a, b):
    return OP("sub", a, b)


def MUL(a, b):
    return OP("mul", a, b)


def CLAMP(a, lo, hi):
    return {"op": "clamp", "a": a, "min": lo, "max": hi}


def CONST(v: float) -> dict:
    return {"op": "const", "value": float(v)}


# --------------------------------------------------------------------------
# terrain
# --------------------------------------------------------------------------
# Dimensions `river` and `frozen_river` share; they differ only in temperature.
SHARED = ("continentalness", "erosion", "humidity", "ridges")


def river_margin(biomes_path: str) -> dict:
    """min over every non-river anchor of (d_b^2 - d_river^2).

    `pickBiome` awards a column to the nearest anchor, so this value is >= 0
    exactly on the columns whose biome is `river` or `frozen_river`. Carving by
    it therefore cannot miss a river column and cannot spill onto a biome that
    is not a river -- which is the whole problem with the first attempt, an
    independent noise line that had nothing to do with where the `river` anchor
    actually wins (54% of river columns ended up above sea level).

    A distance *ball* around the anchor is not a substitute: the cell is a thin
    sliver, so a ball wide enough to hold it covers a third of the world --
    measured 33.6% of the surface at 11% purity.

    It works as an expression because the difference of two squared distances
    is linear in climate, the c_k^2 terms cancelling:

        (c-b)^2 - (c-r)^2 = 2*c_k*(r_k - b_k) + (b_k^2 - r_k^2)

    so each competitor costs five precomputed constants rather than a full
    quadratic. `river` and `frozen_river` share four coordinates, so only
    temperature has to stay out of the linear part; it is subtracted once at the
    end as min((T - t_river)^2).
    """
    with open(biomes_path, encoding="utf-8") as fh:
        raw = json.load(fh)["biomes"]
    anchors = {e["biome"]: (e["parameters"], float(e.get("offset", 0.0))) for e in raw}
    rivers = sorted(k for k in anchors if k.endswith(":river") or k.endswith(":frozen_river"))
    if len(rivers) != 2:
        raise SystemExit(f"expected river + frozen_river, got {rivers}")
    ref = anchors[rivers[0]][0]
    for name in rivers[1:]:
        for dim in SHARED:
            if anchors[name][0][dim] != ref[dim]:
                raise SystemExit(f"river anchors disagree on shared dim {dim}")

    terms = []
    for name, (p, off) in sorted(anchors.items()):
        if name in rivers:
            continue
        const = -off
        for dim in SHARED:
            const += p[dim] ** 2 - ref[dim] ** 2
        lin = None
        for dim in SHARED:
            node = MUL(2.0 * (ref[dim] - p[dim]), V(dim))
            lin = node if lin is None else ADD(lin, node)
        dt = SUB(V("temperature"), p["temperature"])
        terms.append(ADD(ADD(lin, MUL(dt, dt)), CONST(const)))

    margin = terms[0]
    for term in terms[1:]:
        margin = OP("min", margin, term)

    best_t = None
    for name in rivers:
        dt = SUB(V("temperature"), anchors[name][0]["temperature"])
        node = MUL(dt, dt)
        best_t = node if best_t is None else OP("min", best_t, node)
    return SUB(margin, best_t)


def build_terrain(biomes_path: str) -> dict:
    # --- landform -------------------------------------------------------
    # Base elevation. Unchanged from v4: this is the ramp that sets how high a
    # band of continentalness sits, and moving it moves the coast.
    cont_base = SP(V("continentalness"), [
        (-1.0, -58), (-0.6, -48), (-0.35, 0), (-0.2, 34), (-0.1, 52),
        (0.0, 62), (0.2, 78), (0.45, 100), (0.7, 126), (0.9, 148), (1.0, 160),
    ])

    # How jagged the ridges are where ridges is extreme.
    ridge_sharp = SP(OP("abs", V("ridges")), [
        (0, 0), (0.3, 0.02), (0.55, 0.15), (0.75, 0.5), (0.9, 0.85), (1, 1),
    ])

    # Erosion, read as "how much of the original sharpness survives": 1 at
    # erosion -1 (sharp) down to 0 at erosion +1 (worn flat).
    erosion_relief = SP(V("erosion"), [
        (-1.0, 1.0), (-0.5, 0.92), (0.0, 0.7), (0.4, 0.42), (0.8, 0.1), (1.0, 0.0),
    ])

    # Mountain gate: 0 for ocean and coast, 1 at the highest continentalness.
    massif = SP(V("continentalness"), [
        (-1.0, 0.0), (-0.05, 0.0), (0.1, 0.05), (0.35, 0.22), (0.6, 0.52),
        (0.8, 0.8), (0.93, 0.96), (1.0, 1.0),
    ])
    peak_shape = SP(V("massif"), [
        (0.0, 0.0), (0.15, 0.03), (0.35, 0.14), (0.55, 0.33), (0.74, 0.62),
        (0.88, 0.86), (0.96, 0.985), (1.0, 1.0),
    ])
    ridge_relief = MUL(V("ridge_sharp"), SP(V("massif"), [
        (0.0, 0.0), (0.3, 0.25), (0.6, 0.6), (1.0, 1.0),
    ]))

    # Mountain amplitude only. SIZED TO THE CEILING: v5 used 1871, which put
    # `max h0` at 2055 and left the top 8 blocks to be clipped off 16 of 2401
    # summit-box columns. The summit is `cont_base 160 + uplift 24 + gain`, so
    # `(2031 - 184) / 1.0 = 1847` lands the same relief shape exactly on 2031
    # with nothing to truncate.
    relief = MUL(
        MUL(V("peak_shape"), ADD(0.62, MUL(V("ridge_relief"), 0.38))),
        ADD(0.78, MUL(V("erosion_relief"), 0.22)),
    )
    gain = MUL(V("relief"), 1847.0)
    uplift = CONST(24.0)
    h0 = ADD(ADD(V("cont_base"), V("gain")), V("uplift"))

    # --- roughness ------------------------------------------------------
    # Tapers every roughness term to zero as h0 approaches the ceiling, so the
    # summit is reached by h0 itself and not by a noise spike clipped at 2031.
    amp_taper = SP(V("h0"), [(1850, 1), (1984, 0.25), (2031, 0)])
    jag_amp = MUL(V("amp_taper"), ADD(4.0, MUL(V("erosion_relief"), 9.0)))
    detail = CLAMP(MUL(N("detail", 0.18), 2.6), -1.0, 1.0)

    # --- signed local relief: hills AND valleys, everywhere -------------
    # v4 had none of this: relief was 0 below continentalness -0.05, so two
    # thirds of the world was a featureless ramp. `band` is deliberately
    # non-zero over the sea so the ocean floor gets seamounts and trenches and
    # the coast gets islands of different sizes instead of one smooth slope.
    band = SP(V("continentalness"), [
        (-1.0, 0.20), (-0.6, 0.26), (-0.35, 0.34), (-0.2, 0.44), (-0.1, 0.58),
        (0.0, 0.66), (0.2, 0.76), (0.45, 0.86), (0.7, 0.94), (0.9, 1.0), (1.0, 1.0),
    ])
    # Signed: +1 is a hill, -1 is a valley. Multiplied by 3.0 before clamping
    # because raw octave-summed noise spans roughly +/-0.33 and would never
    # reach either extreme.
    roll = CLAMP(MUL(N("roll", 0.55), 3.0), -1.0, 1.0)
    # Erosion now has a real lever: sharp terrain (erosion -1) gets the full
    # amplitude, worn terrain (erosion +1) still gets 30% so plains keep
    # rolling ground instead of going dead flat.
    roll_amp = MUL(
        MUL(V("band"), V("amp_taper")),
        MUL(ADD(0.30, MUL(V("erosion_relief"), 0.70)), 190.0),
    )
    roll_term = MUL(V("roll"), V("roll_amp"))

    # --- rivers ---------------------------------------------------------
    # The exact Voronoi cell of the two river anchors, see `river_margin`.
    # >= 0 means "this column's biome is a river", so the carve below lands on
    # every river column and on nothing else at full strength.
    river_m = river_margin(biomes_path)
    # Soft edge. The margin field is shallow -- walking out of a river cell to
    # margin -0.5 takes a median of 176 blocks -- so the ramp is kept short and
    # steep: full carve inside the cell, fading over 0.15 of margin so the bank
    # slopes instead of stepping at the Voronoi boundary.
    river_prox = SP(V("river_m"), [(-0.15, 0.0), (-0.05, 0.45), (0.0, 1.0), (2.5, 1.0)])

    # A meandering channel floor inside the valley. Both levels sit below sea
    # level (63), so the valley holds water whether or not the line crosses it;
    # the line only decides how deep.
    river_channel = SP(OP("abs", N("river", 0.55)), [
        (0.0, 1.0), (0.12, 0.6), (0.30, 0.0),
    ])
    river_floor = SUB(44.0, MUL(V("river_channel"), 14.0))

    # The surface as it would be without a river: everything `height` used to
    # be, computed first so the carve can cut relative to the real ground.
    h_pre = ADD(ADD(V("h0"), V("roll_term")), MUL(V("jag_amp"), V("detail")))
    # Cap 120: a river column at h_pre <= 164 is brought exactly to its floor,
    # and 95% of sampled river columns sit at or below sea level after the cut.
    river_cut = MUL(
        V("river_prox"),
        CLAMP(SUB(V("h_pre"), V("river_floor")), 0.0, 120.0),
    )

    # --- the surface ----------------------------------------------------
    # `height` is now the block the player stands on: the detail term that used
    # to sit *outside* it is folded in, so snow line / rock line / spawn target
    # all read the real surface instead of something 3-12 blocks below it.
    height = CLAMP(SUB(V("h_pre"), V("river_cut")), -64.0, 2031.0)

    # --- density --------------------------------------------------------
    # `a` rises 1/64 per block below the surface. `b` is the carve and can
    # reach 1.6, which is more than `a` ever reaches near the top -- that is
    # the whole floating-island bug. `depth_gate` is the fix: it is exactly 0
    # for the first 24 blocks below the surface, so `b` cannot touch them and
    # the top 24 blocks of every column are solid by construction.
    depth = SUB(V("height"), Y())
    depth_gate = SP(depth, [(0.0, 0.0), (24.0, 0.0), (64.0, 1.0)])
    cave_mask = SP(
        CLAMP(MUL(N("cave", 0.35, 0.55), 2.8), -1.0, 1.0),
        [(0.3, 0.0), (0.52, 1.0)],
    )
    # Vertical band: caves belong between roughly Y -64 and Y 700, and taper
    # out inside the very highest terrain.
    cave_band = SP(Y(), [
        (-64.0, 0.55), (-20.0, 1.0), (180.0, 0.8), (420.0, 0.25), (700.0, 0.0),
    ])
    cave_roof = SP(V("height"), [(1880.0, 1.0), (2000.0, 0.0)])
    carve = MUL(MUL(MUL(cave_mask, depth_gate), cave_band), MUL(cave_roof, 1.6))

    density = SUB(
        CLAMP(MUL(ADD(depth, 1.0), 0.015625), -1.0, 1.2),
        carve,
    )

    eval_order = [
        "cont_base", "ridge_sharp", "erosion_relief", "massif", "peak_shape",
        "ridge_relief", "relief", "gain", "uplift", "h0", "amp_taper",
        "jag_amp", "detail", "band", "roll", "roll_amp", "roll_term",
        "h_pre", "river_m", "river_prox", "river_channel", "river_floor",
        "river_cut", "height",
    ]
    vars_ = {
        "cont_base": cont_base,
        "ridge_sharp": ridge_sharp,
        "erosion_relief": erosion_relief,
        "massif": massif,
        "peak_shape": peak_shape,
        "ridge_relief": ridge_relief,
        "relief": relief,
        "gain": gain,
        "uplift": uplift,
        "h0": h0,
        "amp_taper": amp_taper,
        "jag_amp": jag_amp,
        "detail": detail,
        "band": band,
        "roll": roll,
        "roll_amp": roll_amp,
        "roll_term": roll_term,
        "h_pre": h_pre,
        "river_m": river_m,
        "river_prox": river_prox,
        "river_channel": river_channel,
        "river_floor": river_floor,
        "river_cut": river_cut,
        "height": height,
    }
    missing = [k for k in eval_order if k not in vars_]
    if missing:
        raise SystemExit(f"terrain eval_order names unknown vars: {missing}")
    return {"eval_order": eval_order, "vars": vars_, "density": density}


def build_noises(noises: dict) -> dict:
    """Two new2D noises: the rolling hills/valleys and the river network."""
    out = dict(noises)
    out["roll"] = {"amplitudes": [1.0, 0.6, 0.35, 0.2], "first_octave": -8}
    out["river"] = {"amplitudes": [1.0, 0.5, 0.25], "first_octave": -6}
    return out


def main() -> int:
    if not os.path.isdir(SRC):
        raise SystemExit(f"missing source bundle {SRC}")

    shutil.copytree(SRC, DST, dirs_exist_ok=True)

    # Rebrand every copied document. anchors.json carries no bundle ids, but
    # running it through the same pass is cheaper than proving that.
    for name in sorted(os.listdir(DST)):
        if not name.endswith(".json"):
            continue
        path = os.path.join(DST, name)
        with open(path, encoding="utf-8") as fh:
            text = fh.read()
        if PREVIOUS in text:
            with open(path, "w", encoding="utf-8") as fh:
                fh.write(text.replace(PREVIOUS, BUNDLE))

    def read(name: str) -> dict:
        with open(os.path.join(DST, name), encoding="utf-8") as fh:
            return json.load(fh)

    def write(name: str, data: dict) -> None:
        path = os.path.join(DST, name)
        # terrain.json holds a 57-way `min` chain (the river Voronoi margin),
        # 64 levels deep. Pretty-printing it multiplies 43 KB of data into
        # 654 KB of indentation, and the generator script -- not the artifact --
        # is what a reviewer diffs, so only this one file is written compact.
        compact = name == "terrain.json"
        with open(path, "w", encoding="utf-8") as fh:
            if compact:
                json.dump(data, fh, separators=(",", ":"))
            else:
                json.dump(data, fh, indent=4, sort_keys=True)
            fh.write("\n")

    world = read("world.json")
    world["id"] = BUNDLE
    world["namespace"] = BUNDLE
    # The tallest shape that needs no runtime widening: -64 + 2096 = 2032, which
    # is exactly vanilla's own `min_y + height <= 2032` guard. The top block is
    # then section 126's last entry, Y 2031, so the heightmap peak is 2032.
    world["height"] = 2096
    world["logical_height"] = 2096
    world["terrain_max_y"] = 2031
    world["peak_heightmap"] = 2032
    world["build_top_y"] = 2031
    write("world.json", world)

    noise = read("noise.json")
    noise["noises"] = build_noises(noise["noises"])
    write("noise.json", noise)

    write("terrain.json", build_terrain(os.path.join(DST, "biomes.json")))

    with open(os.path.join(ROOT, "spec", "bundles.txt"), encoding="utf-8") as fh:
        bundles = [ln.strip() for ln in fh if ln.strip()]
    if BUNDLE not in bundles:
        with open(os.path.join(ROOT, "spec", "bundles.txt"), "a", encoding="utf-8") as fh:
            fh.write(BUNDLE + "\n")
        bundles.append(BUNDLE)

    print(f"wrote {DST} from {SRC}")
    print(f"  bundle    : {BUNDLE} (previous {PREVIOUS})")
    print(f"  noises    : {len(noise['noises'])} (added roll, river)")
    print(f"  terrain   : {len(read('terrain.json')['eval_order'])} vars, "
          f"depth-gated carve, signed roll_term, river_cut")
    print(f"  bundles   : {bundles}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
