#!/usr/bin/env python3
"""Generate spec/v8: the 100%-JJThunder pass (M23 scaffold).

Why a new bundle
----------------
A world is pinned to a bundle *and its manifest hash* (fail-closed), so no byte
of spec/v7 may change under the live v7 world. v8 is the pass described in
PLAN-jjthunder-100.md: mountains rebuilt as seven slope classes, every
structure at the reference pack's own placement numbers, and a biome table of
exactly the pack's 60 entries with nothing added.

What M23 does (and only this)
----------------------------
Nothing but a rebrand. M23 exists to prove the pipeline before any behaviour
moves:

* `spec/v8` is a byte-for-byte copy of `spec/v7` with `twg_v7` -> `twg_v8`
  substituted, so the *only* difference between the two bundles is the id.
  Every gate that is green on v7 must therefore still be green on v8; if one
  is not, the regression belongs to the pipeline (registry, manifest, pin
  writer), not to terrain, and this milestone localises it.
* `spec/v1` .. `spec/v7` are hashed before and after and must be unchanged.
  Those bundles are released; a silently rewritten frozen spec would let a
  live world's manifest stop matching its own source.

Later milestones rewrite the parts they own (M24 biomes, M25 depth, M26 slope
classes, M27 river split, M28 surface rule, M29 structures). Each one starts
from this known-good clone, so a gate failure always has a single owner.

Run:  python3 tools/gen_v8_spec.py && python3 tools/build_bundle.py
"""

from __future__ import annotations

import hashlib
import json
import os
import shutil

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SPEC = os.path.join(ROOT, "spec")
SRC = os.path.join(SPEC, "v7")
DST = os.path.join(SPEC, "v8")
BUNDLE = "twg_v8"
PREVIOUS = "twg_v7"

# Everything already released. These are hashed around the copy; a change here
# means a live world can no longer be rebuilt from its own source.
FROZEN = ["v1", "v2", "v3", "v4", "v5", "v6", "v7"]

# v8 inherits v7's terrain peak. M26 may move it, and if it does this constant
# moves with it *and* PEAK_REGISTRY in tools/validate_bundle.py, otherwise the
# validator refuses the bundle rather than letting the peak drift silently.
TERRAIN_PEAK_Y = 2000

# --------------------------------------------------------------------------
# M24: the biome table becomes exactly the reference pack's 60 names.
# --------------------------------------------------------------------------
# The pack declares 60 `minecraft:` multi_noise entries and nothing else (measured
# in PLAN-jjthunder-100.md §4): 54 vanilla plus six names that exist only in that
# pack -- `underground`, `underground_deep`, `molten_peaks`, `molten_peaks_frozen`,
# `molten_peaks_mild`, `sulfur_caves`. v7 shipped 65 entries: 53 vanilla plus 12
# own biomes that are not in the pack at all. "100%, nothing added" therefore
# means *remove our 12* and *add the pack's 7* (six names plus the vanilla
# `frozen_ocean` that v7 was missing).
#
# The six pack-own names are emitted as our own biomes (`twg_v8:<name>`, type
# "own") with our own colours and surface palettes: the pack's *names* are
# structure, its biome JSON is ARR and is never copied (PLAN §8 rule 1).
#
# Bands: the pack separates these by a `depth` climate parameter; our selector
# separates by band + absolute Y (tools/speceval.py, UNDERGROUND_TOP_Y = -32).
# M24 maps the pack's depth ranges onto our three bands -- caves and `underground`
# above -32, `underground_deep` below -- and M25 replaces that mapping with a real
# depth parameter. Doing it in this order keeps the table reachable at every step
# instead of declaring six biomes the picker can never select.
# M25: the pack's `depth` bands, as the midpoint of each range in
# PLAN-jjthunder-100.md 4.1 (`underground`/caves 0.02..1 -> 0.5, the deep pair
# 1..2 -> 1.5). Our evaluator derives depth from absolute Y with the same split
# (tools/speceval.py pick_biome), so an anchor declares which band it belongs to.
DEPTH_BY_BAND = {"surface": 0.0, "underground": 0.5, "deep": 1.5}

OWN_BIOMES_REMOVED = [
    "summit", "peaks", "highlands", "frost_ridge", "lush_basin", "ash_flats",
    "ember_caldera", "basalt_spires", "scoria_fields", "crystal_hollow",
    "fungal_deeps", "ember_underlands",
]

# Pack continentalness ladder (PLAN §4.2), transcribed as *anchors*: the pack
# ranges are what the reference does, the point values here are where our own
# climate space actually resolves each name. Anchors are 5-tuples in the bundle's
# parameter order: temperature, humidity, continentalness, erosion, ridges.
NEW_BIOMES = {
    # vanilla that v7 never shipped. `frozen_ocean` is the cold shallow ocean:
    # same basin as `ocean` but at the frozen end of the temperature band.
    "minecraft:frozen_ocean": {
        "type": "vanilla",
        "parameters": (-0.80, 0.0, -0.62, 0.10, -0.25),
        "offset": 0.0,
    },
    # --- the six pack-own names -------------------------------------------
    # `underground` is the pack's shallow-wide cave filler (depth 0.02..1) with
    # weirdness pinned at -1.5; ours is the band that opens above -32.
    "underground": {
        "type": "own",
        "band": "underground",
        "parameters": (0.15, -0.55, -0.10, 0.55, 0.30),
        "offset": 0.0,
    },
    # `underground_deep` (depth 1..2) is the deeper half of the same idea.
    "underground_deep": {
        "type": "own",
        "band": "deep",
        "parameters": (-0.35, -0.30, 0.10, 0.75, -0.60),
        "offset": 0.0,
    },
    # The molten trio is the pack's top continentalness band (1.8..2) split by
    # temperature. They must be *reachable*, so they sit just past `stony_peaks`
    # (c = 1.0 in v7) rather than at an unreachable 2.0.
    "molten_peaks": {
        "type": "own",
        "parameters": (0.55, -0.45, 1.00, -0.60, 0.20),
        "offset": 0.10,
    },
    "molten_peaks_mild": {
        "type": "own",
        "parameters": (0.05, -0.50, 1.00, -0.55, -0.05),
        "offset": 0.10,
    },
    "molten_peaks_frozen": {
        "type": "own",
        "parameters": (-0.60, -0.40, 1.00, -0.60, -0.40),
        "offset": 0.10,
    },
    # `sulfur_caves` is the pack's third cave family (depth 0.05..1) selected on
    # erosion 0..1, i.e. the eroded side where `dripstone_caves` is not.
    "sulfur_caves": {
        "type": "own",
        "band": "underground",
        "parameters": (0.10, 0.55, 0.35, 0.45, 0.10),
        "offset": 0.0,
    },
}

# Own-biome render defaults for the six new entries: precipitation, temperature,
# downfall, sky/fog/water colours and a spawn profile. Colours are ours; the
# molten three read as volcanic (red-black sky), `underground`/`_deep` as the
# dark cave palette, `sulfur_caves` as the yellow-green cave palette.
NEW_OWN_DEFAULTS = {
    # `frozen_ocean` is vanilla, but v7 kept a render-defaults block for every
    # biome in the table (65 blocks for 65 entries), so it gets one too. Values
    # follow `ocean` with the frozen water/sky palette.
    "frozen_ocean": {
        "precipitation": True, "temperature": 0.0, "downfall": 0.5,
        "sky_color": 0x7A9BC8, "fog_color": 0xC0D8FF,
        "water_color": 0x3938C9, "water_fog_color": 0x050533,
        "spawn_profile": "ocean",
    },
    "underground": {
        "precipitation": False, "temperature": 0.5, "downfall": 0.0,
        "sky_color": 0x04324E, "fog_color": 0x0A6E9E,
        "water_color": 0x2F4F6B, "water_fog_color": 0x141E2B,
        "spawn_profile": "cold",
    },
    "underground_deep": {
        "precipitation": False, "temperature": 0.5, "downfall": 0.0,
        "sky_color": 0x3E0802, "fog_color": 0x9C1A04,
        "water_color": 0x22384D, "water_fog_color": 0x0D141C,
        "spawn_profile": "cold",
    },
    "molten_peaks": {
        "precipitation": False, "temperature": 1.6, "downfall": 0.0,
        "sky_color": 0x4E1604, "fog_color": 0x8E2A06,
        "water_color": 0x3F7FBF, "water_fog_color": 0x1E3F60,
        "spawn_profile": "desert",
    },
    "molten_peaks_mild": {
        "precipitation": False, "temperature": 1.2, "downfall": 0.0,
        "sky_color": 0x52200A, "fog_color": 0x8C3A12,
        "water_color": 0x3F7FBF, "water_fog_color": 0x1E3F60,
        "spawn_profile": "desert",
    },
    "molten_peaks_frozen": {
        "precipitation": False, "temperature": 0.9, "downfall": 0.0,
        "sky_color": 0x2A0E44, "fog_color": 0x5A1A8C,
        "water_color": 0x2E5F8F, "water_fog_color": 0x16304A,
        "spawn_profile": "cold",
    },
    "sulfur_caves": {
        "precipitation": False, "temperature": 0.9, "downfall": 0.0,
        "sky_color": 0x0A3A18, "fog_color": 0x1E9C3C,
        "water_color": 0x5A6B2F, "water_fog_color": 0x2A3320,
        "spawn_profile": "cold",
    },
}

# Surface palettes. Vanilla blocks only (PLAN §8 rule 3). The molten trio reads as
# fresh volcanic rock (basalt over blackstone) with magma under the frozen one;
# the cave pair reads as stone with a tuff/tuff-shelf split; sulfur gets the
# yellow-tinted shelves the reference uses without inventing a block.
NEW_SURFACE = {
    "frozen_ocean": {"top": "minecraft:gravel", "filler": "minecraft:gravel"},
    "underground": {"top": "minecraft:stone", "filler": "minecraft:stone"},
    "underground_deep": {"top": "minecraft:deepslate", "filler": "minecraft:deepslate"},
    "molten_peaks": {"top": "minecraft:basalt", "filler": "minecraft:blackstone"},
    "molten_peaks_mild": {"top": "minecraft:basalt", "filler": "minecraft:blackstone"},
    "molten_peaks_frozen": {"top": "minecraft:magma_block", "filler": "minecraft:blackstone"},
    "sulfur_caves": {"top": "minecraft:tuff", "filler": "minecraft:tuff"},
}

# --------------------------------------------------------------------------
# M26: seven erosion-province slope classes.
# --------------------------------------------------------------------------
# PLAN-jjthunder-100.md 6.1: the pack expresses mountains as seven named classes,
# each contributing `factor/<class>` (height multiplier), `offset/<class>`
# (additive base) and `jagged/<class>` (roughness). We reproduce the *decomposition*,
# never the numbers, and we keep it additive on top of v7's
# `relief * 1816 + 24` so the distribution gates cannot regress while the
# architecture is introduced.
#
# Class selection is measured, not guessed. On the gate grid (radius 16384, step
# 192) land erosion spans -1.0..1.0 with sextiles at the values below, so cutting
# the six land classes at those quantiles gives every class a real share instead
# of the 0.00% that fixed-width guesses produced for `plains` and
# `extreme_mountains`. `ocean` is class seven and is selected on continentalness
# at the ocean edge (-0.19, PLAN 4), where land classes fade out.
CLASS_ORDER = (
    "plains", "hills", "extreme_hills",
    "mountains", "highlands", "extreme_mountains", "ocean",
)
CLASS_EROSION_EDGES = (
    (-9.0, -0.8246),
    (-0.8246, -0.3851),
    (-0.3851, 0.0009),
    (0.0009, 0.3794),
    (0.3794, 0.8199),
    (0.8199, 9.0),
)
OCEAN_CONTINENTALNESS = -0.19
CLASS_SOFT = 0.06        # erosion half-width of each membership ramp
OCEAN_SOFT = 0.03        # continentalness half-width of the ocean fade
# factor multiplies `relief` (0..1, so it reads as "blocks of elevation this
# class may add"), offset is the class's base lift. Tuned conservatively: the
# v7 chain stays in the sum, so these are a modulation, not a replacement.
CLASS_FACTOR = {
    "plains": 4.0, "hills": 12.0, "extreme_hills": 26.0,
    "mountains": 44.0, "highlands": 64.0, "extreme_mountains": 90.0,
    "ocean": 4.0,
}
CLASS_OFFSET = {
    "plains": -10.0, "hills": -2.0, "extreme_hills": 6.0,
    "mountains": 14.0, "highlands": 20.0, "extreme_mountains": 26.0,
    "ocean": 0.0,
}
CLASS_JAGGED = {
    "plains": 0.4, "hills": 1.0, "extreme_hills": 1.8,
    "mountains": 2.6, "highlands": 3.4, "extreme_mountains": 4.2,
    "ocean": 0.3,
}


def _membership(var: str, lo: float, hi: float, soft: float) -> dict:
    """Trapezoid membership in [0,1] with `soft`-wide ramps.

    Classes overlap by `soft` on each side so adjacent memberships sum to 1
    across a boundary; a hard cut would leave columns belonging to no class and
    the class weights would no longer be a partition.
    """
    rise = {"op": "mul", "a": {"op": "sub", "a": {"op": "var", "name": var}, "b": lo - soft},
            "b": 1.0 / (2.0 * soft)}
    fall = {"op": "mul", "a": {"op": "sub", "a": hi + soft, "b": {"op": "var", "name": var}},
            "b": 1.0 / (2.0 * soft)}
    return {"op": "clamp", "a": {"op": "min", "a": rise, "b": fall}, "min": 0.0, "max": 1.0}


def apply_slope_classes(terrain: dict) -> dict:
    """M26: inject the seven classes into a v7 terrain document.

    Emits `factor/<class>`, `offset/<class>`, `jagged/<class>` and
    `slopes/<class>` (PLAN 6.1 names), a `class_weights` sum that partitions
    every column, and adds `class_term` to `h0`. It also adds a
    `slope/<magnitude>` var from the new `derivative` op (PLAN 6.2) and drives
    the per-class `jagged` term with it, which is the load-bearing part of the
    pack's roughness model: rough classes get roughness, flat plains do not.
    """
    vars_ = terrain["vars"]
    order = [n for n in terrain["eval_order"]]
    if "slope_mag" in vars_:
        raise SystemExit("M26: terrain already carries slope classes")

    # --- derivative-based slope magnitude of the relief field -------------
    # No sqrt op: max(|dx|, |dz|) is the Chebyshev magnitude, which orders
    # ridges and faces the same way while staying inside the op set.
    relief_node = {"op": "var", "name": "relief"}
    vars_["slope_dx"] = {"op": "derivative", "a": relief_node, "axis": "x", "eps": 8.0}
    vars_["slope_dz"] = {"op": "derivative", "a": relief_node, "axis": "z", "eps": 8.0}
    vars_["slope_mag"] = {
        "op": "clamp",
        "a": {"op": "max", "a": {"op": "abs", "a": {"op": "var", "name": "slope_dx"}},
              "b": {"op": "abs", "a": {"op": "var", "name": "slope_dz"}}},
        "min": 0.0,
        "max": 4.0,
    }

    # --- per-class constants and selectors --------------------------------
    for i, name in enumerate(CLASS_ORDER):
        if name == "ocean":
            sel = {
                "op": "clamp",
                "a": {"op": "mul",
                      "a": {"op": "sub", "a": OCEAN_CONTINENTALNESS,
                            "b": {"op": "var", "name": "continentalness"}},
                      "b": 1.0 / (2.0 * OCEAN_SOFT)},
                "min": 0.0, "max": 1.0,
            }
            # Ocean membership is a fade from the coast outward; the land
            # memberships below multiply by (1 - ocean) so the partition holds.
            sel = {"op": "clamp",
                   "a": {"op": "mul", "a": sel, "b": 2.0},
                   "min": 0.0, "max": 1.0}
        else:
            lo, hi = CLASS_EROSION_EDGES[i]
            sel = _membership("erosion", lo, hi, CLASS_SOFT)
        vars_[f"slopes.{name}"] = sel
        vars_[f"factor.{name}"] = {"op": "const", "value": CLASS_FACTOR[name]}
        vars_[f"offset.{name}"] = {"op": "const", "value": CLASS_OFFSET[name]}
        vars_[f"jagged.{name}"] = {"op": "const", "value": CLASS_JAGGED[name]}

    # Land selectors are gated by (1 - ocean) so coast columns are not counted
    # twice; the seven weights then sum to 1 everywhere.
    vars_["slopes.land_gate"] = {
        "op": "sub", "a": 1.0, "b": {"op": "var", "name": "slopes.ocean"}}

    def rsum(name: str) -> dict:
        """Sum over classes of slopes.c * name.c, land gated."""
        node = None
        for cname in CLASS_ORDER:
            w = {"op": "var", "name": f"slopes.{cname}"}
            if cname != "ocean":
                w = {"op": "mul", "a": w, "b": {"op": "var", "name": "slopes.land_gate"}}
            term = {"op": "mul", "a": w, "b": {"op": "var", "name": f"{name}.{cname}"}}
            node = term if node is None else {"op": "add", "a": node, "b": term}
        return node

    vars_["class_offset"] = rsum("offset")
    vars_["class_factor"] = rsum("factor")
    vars_["class_jagged"] = rsum("jagged")
    vars_["class_relief"] = {"op": "mul", "a": {"op": "var", "name": "class_factor"},
                             "b": {"op": "var", "name": "relief"}}
    # The class term must be tapered near the summit for the same reason v7's
    # roughness is: without it the strongest class stacks on top of the existing
    # peak and the clamp eats the difference. `amp_taper` cannot be used here --
    # it is a spline on `h0`, which this term feeds, so referencing it would make
    # the chain circular (the validator catches that as an unsequenced var). The
    # taper therefore keys off `h0_base`, the v7 height before classes.
    h0_base = vars_["h0"]
    vars_["h0_base"] = h0_base
    vars_["class_taper"] = {
        "op": "spline",
        "input": {"op": "var", "name": "h0_base"},
        "points": [{"at": 1500, "value": 1}, {"at": 1750, "value": 0.55},
                   {"at": 1900, "value": 0.2}, {"at": 2000, "value": 0}],
    }
    vars_["class_term"] = {
        "op": "mul",
        "a": {"op": "var", "name": "class_taper"},
        "b": {"op": "add", "a": {"op": "var", "name": "class_offset"},
              "b": {"op": "var", "name": "class_relief"}},
    }

    # --- wire into the height chain --------------------------------------
    vars_["h0"] = {"op": "add", "a": {"op": "var", "name": "h0_base"},
                   "b": {"op": "var", "name": "class_term"}}

    # Per-class jaggedness: the class's amplitude times the measured slope, so
    # cliff faces at the same class get sharper detail than their flat ground.
    vars_["slope_jag_term"] = {
        "op": "mul",
        "a": {"op": "mul", "a": {"op": "var", "name": "class_jagged"},
              "b": {"op": "var", "name": "slope_mag"}},
        "b": {"op": "mul", "a": {"op": "var", "name": "amp_taper"},
              "b": {"op": "var", "name": "detail"}},
    }
    h_pre = vars_["h_pre"]
    vars_["h_pre"] = {"op": "add", "a": h_pre,
                      "b": {"op": "var", "name": "slope_jag_term"}}

    # Eval order: new vars before their consumers, existing order preserved.
    new_before_h0 = ["slope_dx", "slope_dz", "slope_mag"]
    new_before_h0 += [f"slopes.{c}" for c in CLASS_ORDER]
    new_before_h0 += [f"factor.{c}" for c in CLASS_ORDER]
    new_before_h0 += [f"offset.{c}" for c in CLASS_ORDER]
    new_before_h0 += [f"jagged.{c}" for c in CLASS_ORDER]
    new_before_h0 += ["slopes.land_gate", "class_offset", "class_factor",
                      "class_jagged", "class_relief", "h0_base", "class_taper",
                      "class_term"]
    out: list[str] = []
    for name in order:
        if name == "h0":
            out.extend(new_before_h0)
        out.append(name)
    # slope_jag_term must come after `detail` and before h_pre.
    out.insert(out.index("h_pre"), "slope_jag_term")
    missing = [n for n in vars_ if n not in out]
    if missing:
        raise SystemExit(f"M26: unsequenced terrain vars {sorted(missing)}")
    terrain["eval_order"] = out
    return terrain



def apply_river_split(terrain: dict) -> dict:
    """M27: rivered/unrivered height split (PLAN-jjthunder-100.md 6.3).

    v7/v8-before-M27 subtracted a carve from the land height:
    `height = h_pre - river_cut`. That branch can only ever go *down*, so a river
    crossing flat lowland digs a trench instead of re-levelling, and the river
    surface inherits whatever the surrounding terrain happens to be.

    The pack keeps two height branches -- rivered and unrivered -- and blends
    them by a determiner field. We do the same: `h_unrivered` is the land
    surface, `h_rivered` is a bed profile computed from its own terms (band +
    channel depth, never from `h_pre`), and `river_determiner` chooses between
    them. Blending is what gives a valley: the bed wins at the channel centre
    and the land wins at the edge, with the transition smooth in between.
    """
    vars_ = terrain["vars"]
    order = list(terrain["eval_order"])
    if "h_rivered" in vars_:
        raise SystemExit("M27: terrain already carries the river split")
    if vars_["height"].get("op") != "clamp":
        raise SystemExit("M27: unexpected height expression")

    # Bed profile. All terms are independent of h_pre, which is the whole point:
    # a bed must not inherit the trench behaviour of a carve. `band` rises
    # inland so the bed climbs gently upstream, and `river_channel` deepens the
    # middle of the channel. Both stay well below sea level (63).
    vars_["river_bed"] = {
        "op": "sub",
        "a": {"op": "add", "a": 24.0,
              "b": {"op": "mul", "a": {"op": "var", "name": "band"}, "b": 12.0}},
        "b": {"op": "mul", "a": {"op": "var", "name": "river_channel"}, "b": 10.0},
    }
    # The determiner: how strongly this column reads as river. `river_prox` is
    # broad (it fades over 0.21), so it is sharpened toward the channel core --
    # a broad determiner would flatten whole river basins into plateaus.
    vars_["river_determiner"] = {
        "op": "clamp",
        "a": {"op": "mul",
              "a": {"op": "sub", "a": {"op": "var", "name": "river_prox"}, "b": 0.15},
              "b": 1.0 / 0.85},
        "min": 0.0,
        "max": 1.0,
    }
    vars_["h_unrivered"] = {"op": "var", "name": "h_pre"}
    vars_["h_rivered"] = {"op": "var", "name": "river_bed"}

    # Replace the carve: blend the two branches, then clamp as before.
    old_height = vars_["height"]
    inner = old_height["a"]                     # h_pre - river_cut
    if inner.get("op") != "sub":
        raise SystemExit("M27: height is no longer a subtraction")
    vars_["height"] = {
        "op": "clamp",
        "a": {"op": "mix",
              "a": {"op": "var", "name": "h_unrivered"},
              "b": {"op": "var", "name": "h_rivered"},
              "t": {"op": "var", "name": "river_determiner"}},
        "min": old_height["min"],
        "max": old_height["max"],
    }

    # `river_cut` is gone: it was the carve. Keep the river_* inputs the bed
    # needs (river_prox, river_channel) and drop only the carve itself.
    vars_.pop("river_cut", None)
    order = [n for n in order if n != "river_cut"]
    insert_at = order.index("height")
    for name in ("river_bed", "river_determiner", "h_unrivered", "h_rivered"):
        order.insert(insert_at, name)
        insert_at += 1
    missing = [n for n in vars_ if n not in order]
    if missing:
        raise SystemExit(f"M27: unsequenced terrain vars {sorted(missing)}")
    var_missing = [n for n in order if n not in vars_]
    if var_missing:
        raise SystemExit(f"M27: eval_order names absent vars {sorted(var_missing)}")
    terrain["eval_order"] = order
    return terrain


def apply_surface_rules(surface_doc: dict) -> dict:
    """M28: emit the pack's 8-step ordered surface rule list (PLAN 6.4).

    v7/v8-before-M28 resolved the surface with a fixed, hard-coded chain inside
    the kernel: underwater, then `by_biome`, then treeline stone, then cliff,
    then snow, then filler depth. The pack instead expresses the surface as an
    *ordered list of steps*, each of which may override the ones above it --
    which is what lets a molten peak be basalt regardless of altitude and a
    sulfur cave be tuff regardless of its band.

    We keep the existing behaviour exactly and only make the order explicit, so
    the ten distribution gates and `SurfaceCliffParityTest` cannot move. The two
    new steps are `molten` and `sulfur`; both are selected by biome membership
    and are placed *above* the generic `by_biome` step, because that is the pack's
    own precedence: volcanic rock wins over the biome's default palette.

    The list is data, not code: `tools/speceval.py:surface_rule` and
    `KernelEvaluator.surfaceProfile` both walk it, so the Python gates and the
    shipped jar cannot disagree about what the surface is.
    """
    by_biome = surface_doc.get("by_biome", {})
    molten = ("molten_peaks", "molten_peaks_mild", "molten_peaks_frozen")
    sulfur = ("sulfur_caves",)
    missing = [b for b in molten + sulfur if b not in by_biome]
    if missing:
        raise SystemExit(f"M28: molten/sulfur palettes missing for {missing}")

    rules = [
        # 1. Anything under water is seabed, not biome soil.
        {"id": "underwater", "kind": "underwater", "depth": 3,
         "shallow_below_sea": 6},
        # 2. Volcanic rock. Selected by biome, overrides altitude and treeline.
        {"id": "molten", "kind": "biome_set",
         "biomes": list(molten),
         "blocks": {b: dict(by_biome[b]) for b in molten}},
        # 3. Sulfur shelves.
        {"id": "sulfur", "kind": "biome_set",
         "biomes": list(sulfur),
         "blocks": {b: dict(by_biome[b]) for b in sulfur}},
        # 4. The biome's own palette (all 60, including the banded caves).
        {"id": "biome", "kind": "by_biome"},
        # 5. Rock above the treeline, whatever the biome asked for.
        {"id": "treeline", "kind": "above_y", "field": "stone_above_y",
         "top": "minecraft:stone", "filler": "minecraft:stone"},
        # 6. Steep faces read as rock even below the treeline.
        {"id": "cliff", "kind": "cliff", "field": "cliff"},
        # 7. Snow caps, from the biome's optional `top_snow`.
        {"id": "snow", "kind": "above_y", "field": "snow_above_y",
         "use_top_snow": True},
        # 8. Filler depth under the top block.
        {"id": "filler", "kind": "filler_depth", "field": "default"},
    ]
    surface_doc["surface_rules"] = rules
    return surface_doc


# Re-point map for the released 12 own biomes. Each entry maps a deleted biome to
# the surviving vanilla biome that occupies the same climate/structural role, so
# structures keep spawning where they did instead of quietly losing a biome.
# `None` means "drop it": there is no vanilla equivalent and the structure list
# is already reachable without it.
BIOME_REPOINT = {
    "summit": "stony_peaks",
    "peaks": "stony_peaks",
    "highlands": "meadow",
    "frost_ridge": "snowy_slopes",
    "lush_basin": "meadow",
    "ash_flats": "stony_peaks",
    "ember_caldera": "badlands",
    "basalt_spires": "stony_peaks",
    "scoria_fields": "badlands",
    "crystal_hollow": "dripstone_caves",
    "fungal_deeps": "lush_caves",
    "ember_underlands": "deep_dark",
}

# Features for the seven new biomes. Every placed feature named here already
# exists in the bundle (PLAN §8 rule 3: no new content), so these lists are
# recombinations of shipped ore/plant entries -- the same ore table the vanilla
# biomes use, keyed to what each new biome should carry.
NEW_FEATURES = {
    # A frozen ocean is still an ocean floor: it carries the same ore band the
    # other oceans carry. Leaving it empty made it the only biome in the table
    # with no features at all (feature_coverage BARREN = 1), which is the pack's
    # behaviour only because the pack ships no feature table for it -- not
    # something to reproduce in a bundle that must stay playable.
    "frozen_ocean": {
        "6": ["ore_coal_band", "ore_copper_band", "ore_iron_band",
              "ore_gold_band", "ore_redstone_band", "ore_lapis_band",
              "ore_diamond_band", "ore_andesite_blob", "ore_tuff_blob"],
    },
    "underground": {
        "6": ["ore_coal_band", "ore_copper_band", "ore_iron_band",
              "ore_gold_band", "ore_redstone_band", "ore_lapis_band",
              "ore_diamond_band", "ore_andesite_blob", "ore_tuff_blob"],
        "9": [],
    },
    "underground_deep": {
        "6": ["ore_coal_band", "ore_copper_band", "ore_iron_band",
              "ore_gold_band", "ore_redstone_band", "ore_lapis_band",
              "ore_diamond_band", "ore_andesite_blob", "ore_tuff_blob"],
        "9": [],
    },
    # The molten biomes fill the top of the peak ladder (1.8..2.0), so their
    # surface sits on the clamped summit. `stone_boulder` and `snow_drift` are
    # `block_pile` features: they stack up to two blocks *above* the heightmap
    # position. On a column clamped at y=2000 that turns a WORLD_SURFACE of 2001
    # into 2003 and breaks the world's declared peak (`peak_heightmap` = 2001,
    # which `/twg peakcheck` enforces against saved chunks). Surface decoration
    # is our own recombination, not pack content, so the pile features stay
    # defined for the low biomes that can carry them and are dropped here.
    "molten_peaks": {
        "6": ["ore_coal_band", "ore_iron_band", "ore_gold_band"],
        "9": [],
    },
    "molten_peaks_mild": {
        "6": ["ore_coal_band", "ore_iron_band", "ore_gold_band"],
        "9": [],
    },
    "molten_peaks_frozen": {
        "6": ["ore_coal_band", "ore_iron_band", "ore_gold_band"],
        "9": [],
    },
    "sulfur_caves": {
        "6": ["ore_coal_band", "ore_copper_band", "ore_iron_band",
              "ore_gold_band", "ore_redstone_band", "ore_tuff_blob"],
        "9": [],
    },
}


def hash_tree(path: str) -> dict[str, str]:
    """sha256 of every file under `path`, keyed by relative name."""
    out = {}
    for name in sorted(os.listdir(path)):
        full = os.path.join(path, name)
        if not os.path.isfile(full):
            continue
        with open(full, "rb") as fh:
            out[name] = hashlib.sha256(fh.read()).hexdigest()
    return out


def main() -> int:
    if not os.path.isdir(SRC):
        raise SystemExit(f"missing source bundle {SRC}")

    before = {v: hash_tree(os.path.join(SPEC, v)) for v in FROZEN}

    shutil.copytree(SRC, DST, dirs_exist_ok=True)

    # The rebrand is a plain text substitution on every document, exactly like
    # gen_v7_spec.py does: biome ids, render ids, world.id and world.namespace
    # all carry the bundle name, and missing one leaves a dangling reference the
    # validator catches only far downstream.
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
        # terrain.json is a 64-deep `min` chain; pretty-printing it multiplies
        # 43 KB into hundreds of KB of indentation. Same rule as v6/v7.
        compact = name == "terrain.json"
        with open(os.path.join(DST, name), "w", encoding="utf-8") as fh:
            if compact:
                json.dump(data, fh, separators=(",", ":"))
            else:
                json.dump(data, fh, indent=4, sort_keys=True)
            fh.write("\n")

    world = read("world.json")
    if world.get("id") != BUNDLE:
        raise SystemExit(f"rebrand left world.id {world.get('id')!r}, expected {BUNDLE!r}")
    if world.get("namespace") != BUNDLE:
        raise SystemExit(
            f"rebrand left world.namespace {world.get('namespace')!r}, expected {BUNDLE!r}")
    if world.get("terrain_max_y") != TERRAIN_PEAK_Y:
        raise SystemExit(
            f"v8 world: expected inherited terrain_max_y {TERRAIN_PEAK_Y}, "
            f"got {world.get('terrain_max_y')}")
    write("world.json", world)

    # A clone is only trustworthy if nothing still points at the old bundle.
    for name in sorted(os.listdir(DST)):
        if not name.endswith(".json"):
            continue
        with open(os.path.join(DST, name), encoding="utf-8") as fh:
            text = fh.read()
        if PREVIOUS in text:
            raise SystemExit(f"{name} still references {PREVIOUS}")

    bundles_path = os.path.join(SPEC, "bundles.txt")
    with open(bundles_path, encoding="utf-8") as fh:
        bundles = [ln.strip() for ln in fh if ln.strip() and not ln.startswith("#")]
    if BUNDLE not in bundles:
        with open(bundles_path, "a", encoding="utf-8") as fh:
            fh.write(BUNDLE + "\n")
        bundles.append(BUNDLE)
    if bundles[-1] != BUNDLE:
        raise SystemExit(f"{BUNDLE} must be last in bundles.txt, got {bundles[-1]!r}")

    after = {v: hash_tree(os.path.join(SPEC, v)) for v in FROZEN}
    for v in FROZEN:
        if before[v] != after[v]:
            changed = sorted(set(before[v]) ^ set(after[v])) or [
                k for k in before[v] if before[v][k] != after[v].get(k)]
            raise SystemExit(f"frozen bundle {v} changed during v8 generation: {changed}")

    # --- M24: the biome table becomes the pack's 60 names -----------------
    biomes_doc = read("biomes.json")
    features_doc = read("features.json")
    surface_doc = read("surface.json")
    structures_doc = read("structures.json")

    removed = {f"{BUNDLE}:{n}" for n in OWN_BIOMES_REMOVED}
    before_n = len(biomes_doc["biomes"])
    biomes_doc["biomes"] = [
        e for e in biomes_doc["biomes"] if e["biome"] not in removed]
    if len(biomes_doc["biomes"]) != before_n - len(removed):
        raise SystemExit("M24: not every removed own biome was present")

    # The new entries are appended, not inserted: the picker is nearest-wins on
    # params and ties break by declaration order, so appending keeps every v7
    # biome's position (and therefore its behaviour) untouched.
    for raw_id, spec in NEW_BIOMES.items():
        short = raw_id.split(":", 1)[-1]
        entry = {
            "biome": raw_id if ":" in raw_id else f"{BUNDLE}:{short}",
            "offset": spec["offset"],
            "parameters": dict(zip(
                ("temperature", "humidity", "continentalness", "erosion", "ridges"),
                spec["parameters"])),
            "render": f"{BUNDLE}:{short}",
            "type": spec["type"],
        }
        if "band" in spec:
            entry["band"] = spec["band"]
        # M25: the pack's sixth climate parameter. Depth is what separates
        # `underground` (0.02..1) from `underground_deep` (1..2) and the shallow
        # caves (0.05..1) from `deep_dark` (1..2) in PLAN-jjthunder-100.md 4.1,
        # so each new entry carries the midpoint of its own band's range. Surface
        # entries carry 0.0 and therefore score exactly as they did in v7.
        if "band" in spec:
            entry["parameters"]["depth"] = DEPTH_BY_BAND[spec["band"]]
        biomes_doc["biomes"].append(entry)
        # v7 kept a render-defaults block for every entry in the table, vanilla
        # included, so the new ones follow that: `frozen_ocean` is vanilla and
        # still gets a block (modelled on `ocean`).
        if short in NEW_OWN_DEFAULTS:
            biomes_doc["own_biome_defaults"][short] = NEW_OWN_DEFAULTS[short]

    # M25: every banded entry in the table -- the three cave biomes inherited from
    # v7 as well as the six added above -- must declare the depth its band maps
    # to, otherwise `deep_dark` (band deep) and `underground_deep` (band deep)
    # would score differently against the same sample point.
    # The two members of the deep pair must not be the same depth value, or the
    # picker cannot tell them apart: the pack's own table gives `deep_dark` the
    # whole 1..2 band while `underground_deep` owns the top half, so `deep_dark`
    # takes the lower midpoint (1.25) and `underground_deep` the upper (1.75).
    DEEP_SPLIT = {"deep_dark": 1.25, "underground_deep": 1.75}
    for entry in biomes_doc["biomes"]:
        band = entry.get("band", "surface")
        if band == "surface":
            continue
        short = entry["biome"].split(":", 1)[-1]
        entry.setdefault("parameters", {})["depth"] = DEEP_SPLIT.get(
            short, DEPTH_BY_BAND[band])

    # Re-point every reference to a deleted biome, then drop the old defaults
    # and palettes so a dead name cannot linger in the bundle.
    def repoint(name: str) -> str:
        return BIOME_REPOINT.get(name, name)

    for key in ("structures",):
        for body in structures_doc[key].values():
            refs = body.get("biomes")
            if isinstance(refs, list):
                seen: list[str] = []
                for ref in refs:
                    target = repoint(ref)
                    if target not in seen:
                        seen.append(target)
                body["biomes"] = seen

    # --- M29: the two structure placements v7 had mis-tuned ---------------
    # PLAN-jjthunder-100.md 5: the pack's own numbers are spacing 64 /
    # separation 8 for ancient cities and frequency 0.001 for mineshafts. v7
    # used 34/12 (raised in M21) and 0.004. The salt, type, spacing-1 and
    # separation-0 already matched, so only these two fields move -- and the
    # pre-assert makes sure a future v7 edit cannot silently change the base.
    M29_ANCIENT = {"spacing": 64, "separation": 8, "salt": 20083232}
    M29_MINESHAFT = {"frequency": 0.001, "frequency_reduction_method": "legacy_type_3",
                     "spacing": 1, "separation": 0, "salt": 0}
    ancient = structures_doc["structure_sets"]["ancient_cities"]["placement"]
    if ancient.get("spacing") != 34 or ancient.get("separation") != 12:
        raise SystemExit(
            f"M29: ancient_cities is {ancient.get('spacing')}/{ancient.get('separation')}, "
            "expected v7's 34/12")
    ancient.update(M29_ANCIENT)
    shaft = structures_doc["structure_sets"]["mineshafts"]["placement"]
    if shaft.get("frequency") != 0.004:
        raise SystemExit(f"M29: mineshafts frequency is {shaft.get('frequency')}, expected 0.004")
    shaft.update(M29_MINESHAFT)
    if len(structures_doc["structures"]) != 29 or len(structures_doc["structure_sets"]) != 17:
        raise SystemExit("M29: structure count moved from 29/17")

    # Every biome a structure names must exist in the table that ships with it.
    declared = {e["biome"].split(":", 1)[-1] for e in biomes_doc["biomes"]}
    unknown = sorted({
        ref for body in structures_doc["structures"].values()
        for ref in body.get("biomes", []) if ref not in declared})
    if unknown:
        raise SystemExit(f"M29: structures reference undeclared biomes {unknown}")

    feat_biomes = features_doc["biomes"]
    for dead in OWN_BIOMES_REMOVED:
        feat_biomes.pop(dead, None)
    for short in NEW_BIOMES:
        short = short.split(":", 1)[-1]
        if short in NEW_FEATURES:
            feat_biomes[short] = NEW_FEATURES[short]

    for dead in OWN_BIOMES_REMOVED:
        surface_doc["by_biome"].pop(dead, None)
    for short, rule in NEW_SURFACE.items():
        surface_doc["by_biome"][short] = rule

    # --- M28: ordered surface rule list ----------------------------------
    surface_doc = apply_surface_rules(surface_doc)

    for dead in OWN_BIOMES_REMOVED:
        biomes_doc["own_biome_defaults"].pop(dead, None)

    # `anchors.json` is the M18 tuning table: it records the climate point each
    # biome was moved to. It is not read by the picker, but a released spec that
    # still names a biome the bundle no longer declares is exactly the kind of
    # dangling reference this milestone exists to remove -- and leaving it would
    # make the check below lie. Re-point it through the same map so the table
    # keeps its meaning for the surviving biome.
    anchors_path = os.path.join(DST, "anchors.json")
    if os.path.isfile(anchors_path):
        with open(anchors_path, encoding="utf-8") as fh:
            anchors_doc = json.load(fh)
        table = anchors_doc.get("anchors", anchors_doc)
        if isinstance(table, dict):
            for dead in OWN_BIOMES_REMOVED:
                for key in (dead, f"{BUNDLE}:{dead}", f"minecraft:{dead}"):
                    if key in table:
                        moved = table.pop(key)
                        target = BIOME_REPOINT[dead]
                        # Only fill a gap: an anchor the surviving biome already
                        # has is the measured one and must win.
                        for tkey in (target, f"{BUNDLE}:{target}",
                                     f"minecraft:{target}"):
                            if tkey in table:
                                break
                        else:
                            table[target] = moved
            with open(anchors_path, "w", encoding="utf-8") as fh:
                json.dump(anchors_doc, fh, indent=4, sort_keys=True)
                fh.write("\n")

    # --- M26: seven erosion-province slope classes ------------------------
    terrain_doc = read("terrain.json")
    expect_gain = terrain_doc["vars"]["gain"]
    if expect_gain.get("b") != 1816.0:
        raise SystemExit(
            "M26: terrain.gain is not v7's relief*1816; the additive class term "
            "assumes that baseline is still in place")
    terrain_doc = apply_slope_classes(terrain_doc)
    terrain_doc = apply_river_split(terrain_doc)
    write("terrain.json", terrain_doc)

    write("biomes.json", biomes_doc)
    write("features.json", features_doc)
    write("surface.json", surface_doc)
    write("structures.json", structures_doc)

    # Nothing may still name a removed biome anywhere in the bundle.
    dead_refs = []
    for name in sorted(os.listdir(DST)):
        if not name.endswith(".json"):
            continue
        with open(os.path.join(DST, name), encoding="utf-8") as fh:
            text = fh.read()
        for dead in OWN_BIOMES_REMOVED:
            if f'"{dead}"' in text or f":{dead}\"" in text:
                dead_refs.append(f"{name}:{dead}")
    if dead_refs:
        raise SystemExit(f"M24: dangling references to removed biomes: {dead_refs}")

    shorts = {e["biome"].split(":", 1)[-1] for e in biomes_doc["biomes"]}
    missing = sorted(shorts - set(surface_doc["by_biome"]))
    if missing:
        raise SystemExit(f"M24: no surface palette for {missing}")
    missing = sorted(shorts - set(biomes_doc["own_biome_defaults"]))
    if missing:
        raise SystemExit(f"M24: no render defaults for {missing}")

    biomes = biomes_doc["biomes"]
    print(f"wrote {DST} from {SRC}")
    print(f"  bundle     : {BUNDLE} (previous {PREVIOUS})")
    print(f"  frozen     : {', '.join(FROZEN)} unchanged")
    print(f"  world      : {world['min_y']}/{world['height']}, sea {world['sea_level']}, "
          f"peak {world['terrain_max_y']} (build_top {world['build_top_y']})")
    print(f"  biomes     : {len(biomes)} (-{len(removed)} own, "
          f"+{len(NEW_BIOMES)} from the pack's list)")
    print(f"  structures : {len(structures_doc['structures'])} / sets "
          f"{len(structures_doc['structure_sets'])} (biome refs re-pointed)")
    print(f"  bundles    : {bundles}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
