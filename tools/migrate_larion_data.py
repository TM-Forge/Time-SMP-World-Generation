#!/usr/bin/env python3
"""
One-shot migration: Larion v4.3.0 datapack (MC 1.21.1 schema) -> MC 26.3 schema.

Every transformation here is either:
  - a mechanical field rename forced by the 26.3 codecs (documented in
    docs/larion-modifications.md), or
  - a copy of vanilla 26.3 structure with Larion's values kept 1:1.

Idempotent: each step detects whether it already ran.

Usage:  python3 tools/migrate_larion_data.py
Requires: /tmp/opencode/x/vdata/data/minecraft  (extracted vanilla 26.3 datapack)
"""

import json
import math
import shutil
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DATA = ROOT / "src/main/resources/data"
VANILLA = Path("/tmp/opencode/x/vdata/data/minecraft")

errors = []


def log(msg):
    print(f"[m3] {msg}")


def fail(msg):
    errors.append(msg)
    print(f"[m3][ERROR] {msg}")


# --------------------------------------------------------------------------
# 1. Density-function transform
# --------------------------------------------------------------------------

UNARY_INPUT = {
    "abs", "square", "cube", "sqrt", "half_negative", "quarter_negative",
    "reciprocal", "negate", "squeeze", "log", "sign",
    "blend_density", "interpolated", "cache",
    "cache_2d", "flat_cache", "cache_once",
}
BINARY_SIDES = {"add", "sub", "mul", "div", "min", "max"}
CACHE_ALIASES = {"cache_2d", "flat_cache", "cache_once"}
LARION_DF_TYPES = {
    "larion:div", "larion:sine", "larion:signum", "larion:sqrt",
    "larion:x", "larion:z", "larion:flat_domain_warp",
}


def split_type(t):
    """bare type -> minecraft namespace (ResourceLocation default)."""
    if ":" in t:
        ns, name = t.split(":", 1)
    else:
        ns, name = "minecraft", t
    return ns, name


def transform_df(node):
    """Recursively migrate a density-function tree to 26.3 field names.

    - strips `note` keys
    - minecraft unary:      argument  -> input
    - minecraft binary:     argument1/argument2 -> left/right
    - cache_2d/flat_cache/cache_once -> cache
    - y_clamped_gradient    -> gradient(axis y, from_coordinate, ...)
    - interpolated:         + cell_size_xz 4 / cell_size_y 4 (1.21.1 sampled
                            the marker on the NoiseChunk 4x4 grid)
    larion:* custom types keep their own codec field names untouched.
    """
    if isinstance(node, list):
        return [transform_df(x) for x in node]
    if not isinstance(node, dict):
        return node

    t = node.get("type")
    out = {k: transform_df(v) for k, v in node.items() if k != "note"}

    if isinstance(t, str):
        ns, name = split_type(t)
        if ns == "minecraft":
            if name in CACHE_ALIASES:
                out["type"] = "minecraft:cache"
                if "argument" in out:
                    out["input"] = out.pop("argument")
            elif name == "y_clamped_gradient":
                out = {
                    "type": "minecraft:gradient",
                    "axis": "y",
                    "from_coordinate": out["from_y"],
                    "to_coordinate": out["to_y"],
                    "from_value": out["from_value"],
                    "to_value": out["to_value"],
                }
            elif name in UNARY_INPUT:
                if "argument" in out:
                    out["input"] = out.pop("argument")
                if name == "interpolated":
                    # 26.3 requires explicit cell sizes. 1.21.1's
                    # `interpolated` was a parameterless Marker sampled on the
                    # NoiseChunk grid: cellWidth/cellHeight =
                    # QuartPos.toBlock(size_horizontal/vertical = 1) = (4, 4).
                    # Vanilla 26.3's own final_density uses (4, 8) — that is
                    # ITS choice, not 1.21.1 behaviour (G9 caught this).
                    out.setdefault("cell_size_xz", 4)
                    out.setdefault("cell_size_y", 4)
            elif name in BINARY_SIDES:
                if "argument1" in out:
                    out["left"] = out.pop("argument1")
                if "argument2" in out:
                    out["right"] = out.pop("argument2")

    # 26.3 BlockState full form is {"id": ..., "properties": {...}}
    # (1.21.1 used {"Name": ..., "Properties": {...}}); a plain string means
    # "block default state" and is what vanilla material rules use.
    rs = out.get("result_state")
    if isinstance(rs, dict):
        if "Name" in rs:
            props = rs.get("Properties")
            out["result_state"] = (
                {"id": rs["Name"], "properties": props} if props else rs["Name"]
            )
        elif "id" not in rs:
            fail(f"result_state has neither Name nor id: {rs}")
    return out


def migrate_density_functions():
    count = 0
    for f in sorted(DATA.glob("*/worldgen/density_function/**/*.json")):
        old = json.loads(f.read_text())
        new = transform_df(old)
        text = json.dumps(new, indent=2, ensure_ascii=False) + "\n"
        if text != f.read_text():
            f.write_text(text)
            count += 1
    log(f"density_function files rewritten: {count}")


# --------------------------------------------------------------------------
# 2. Noise parameter transform (NormalNoise.Parameters 1.21.1 -> 26.3)
# --------------------------------------------------------------------------
#
# 1.21.1: {"firstOctave": n, "amplitudes": [a0, a1, ...]}
# 26.3:   {"base_octave", "base_amplitude", "octave_count",
#          "amplitude_modifiers", "normalize"}
#
# 26.3 ships NormalNoise.createParity(firstOctave, amplitudes) as the official
# converter for exactly this field set; we replicate its math bit-for-bit:

def parity_base_amplitude(first_octave, amplitudes):
    n = len(amplitudes)
    # buildOctaves(base=1.0, normalize=true)
    norm_scale = math.pow(0.5, -(n - 1)) / (math.pow(0.5, -n) - 1.0)
    amp = 1.0 * norm_scale
    mods = []  # |modified amplitude| for non-zero modifiers, octave order
    for a in amplitudes:
        if a != 0.0:
            mods.append(abs(amp * a))
        amp *= 0.5
    target = sum(mods)
    # computeNormalizationFactor
    variance = 0.0
    for m in mods:
        d = 0.2702247831245211 * m
        variance += d * d
    input_dev = math.sqrt(variance)
    if input_dev == 0.0:
        new_norm = 0.0
    else:
        input_sum = input_dev * math.sqrt(2.0)
        target_dev = target * 0.3333333333333333
        new_norm = target_dev / input_sum
    if new_norm == 0.0:
        return 1.0
    # computeParityNormalizationFactor(baseAmplitude=1.0, ...)
    idx = [i for i in range(n) if amplitudes[i] != 0.0]
    span = max(idx) - min(idx)
    parity_dev = 0.1 * (1.0 + 1.0 / (span + 1))
    old_norm = 1.0 * 0.5 * 0.3333333333333333 / parity_dev
    return old_norm / new_norm


def migrate_noise_params():
    count = 0
    for f in sorted(DATA.glob("*/worldgen/noise/**/*.json")):
        d = json.loads(f.read_text())
        if "firstOctave" not in d:
            continue
        amps = d["amplitudes"]
        fo = d["firstOctave"]
        if not (1 <= len(amps) <= 32):
            fail(f"{f}: octave count {len(amps)} out of range")
            continue
        if not (-32 <= fo <= 32):
            fail(f"{f}: firstOctave {fo} out of 26.3 range -32..32")
            continue
        if any(not (0.0 <= a <= 1000000.0) for a in amps):
            fail(f"{f}: amplitude outside 26.3 codec range 0..1e6")
            continue
        base = parity_base_amplitude(fo, amps)
        if not (1.0e-5 <= base <= 1000000.0):
            fail(f"{f}: computed base_amplitude {base} out of range")
            continue
        new = {
            "base_amplitude": base,
            "base_octave": fo,
            "octave_count": len(amps),
            "amplitude_modifiers": amps,
        }
        f.write_text(json.dumps(new, indent=2, ensure_ascii=False) + "\n")
        count += 1
    log(f"noise parameter files migrated (createParity): {count}")


# --------------------------------------------------------------------------
# 3. noise_settings/overworld.json + preliminary_surface_level.json
# --------------------------------------------------------------------------

def build_spawn_target(old_entries):
    """Climate parameter maps keyed by the DF the router actually uses.

    depth/offset scalars are dropped (26.3 SpawnTargetPoint = DF -> Parameter
    only). Values come straight from Larion's original spawn_target.
    """
    out = []
    for e in old_entries:
        out.append({
            "minecraft:overworld/continents": e["continentalness"],
            "minecraft:overworld/erosion": e["erosion"],
            "minecraft:overworld/ridges": e["weirdness"],
            "larion:overworld/temperature": e["temperature"],
            "larion:overworld/vegetation": e["humidity"],
        })
    return out


def migrate_noise_settings():
    f = DATA / "minecraft/worldgen/noise_settings/overworld.json"
    old = json.loads(f.read_text())
    if "material_rule" in old:
        # already migrated earlier - re-apply the (idempotent) transform so
        # late fixes such as the 26.3 result_state shape still land
        new_mr = transform_df(old["material_rule"])
        if new_mr != old["material_rule"]:
            old["material_rule"] = new_mr
            f.write_text(json.dumps(old, indent=2, ensure_ascii=False) + "\n")
            log("noise_settings material_rule re-transformed")
        else:
            log("noise_settings already migrated - skip")
        return None

    vanilla_ns = json.loads((VANILLA / "worldgen/noise_settings/overworld.json").read_text())
    router = old["noise_router"]

    material_rule = transform_df(old["surface_rule"])
    assert material_rule.get("type") == "minecraft:sequence", material_rule.get("type")
    seq = material_rule["sequence"]
    if "minecraft:overworld/copper_ore_vein" not in seq:
        # vanilla 26.3 puts the two ore-vein rules right after bedrock_floor:
        #   [bedrock_floor, copper_ore_vein, iron_ore_vein, surface, underground]
        seq[1:1] = ["minecraft:overworld/copper_ore_vein",
                    "minecraft:overworld/iron_ore_vein"]

    new = {
        "aquifers": {
            "barrier": transform_df(router["barrier"]),
            "fluid_level_floodedness": transform_df(router["fluid_level_floodedness"]),
            "fluid_level_spread": transform_df(router["fluid_level_spread"]),
            "lava": transform_df(router["lava"]),
            # vanilla 26.3 adds these two; values copied verbatim
            "exclusion": vanilla_ns["aquifers"]["exclusion"],
            "surface_level": vanilla_ns["aquifers"]["surface_level"],
        },
        "default_block": "minecraft:stone",
        "default_fluid": "minecraft:water",
        "disable_mob_generation": old["disable_mob_generation"],
        "legacy_random_source": old["legacy_random_source"],
        "material_rule": material_rule,
        "noise": {
            "height": old["noise"]["height"],
            "min_y": old["noise"]["min_y"],
        },
        "noise_router": {
            "chunk_surface_level": "minecraft:overworld/chunk_surface_level",
            "continents": router["continents"],
            "depth": router["depth"],
            "erosion": router["erosion"],
            "final_density": router["final_density"],
            "ridges": router["ridges"],
            "temperature": router["temperature"],
            "vegetation": router["vegetation"],
        },
        "sea_level": old["sea_level"],
        "spawn_target": build_spawn_target(old["spawn_target"]),
    }

    # preliminary_surface_level: Larion's initial_density_without_jaggedness,
    # rewritten with 26.3 field names and wrapped in find_top_surface.
    #
    # Parity with 1.21.1 (NoiseChunk.computePreliminarySurfaceLevel, verified
    # from decompiled 1.21.1 sources — see docs/larion-modifications.md 4.6):
    #   - 1.21.1 scans from minY+height (512) down in steps of
    #     getCellHeight() = QuartPos.toBlock(size_vertical) = 4 blocks,
    #     at 16-aligned corners bilinearly lerped by chunk_surface_level's
    #     interpolated(16, 1) — so cell_height must be 4, not 8;
    #   - 1.21.1 accepts the first probe where density > 0.390625 while
    #     find_top_surface tests > 0 — subtracting the constant makes the
    #     two tests exactly equivalent (both strict).
    initial = transform_df(router["initial_density_without_jaggedness"])
    prelim = {
        "type": "minecraft:find_top_surface",
        "density": {
            "type": "minecraft:sub",
            "left": initial,
            "right": 0.390625,
        },
        "upper_bound": 512,
        "lower_bound": -128,
        "cell_height": 4,
    }
    pf = DATA / "minecraft/worldgen/density_function/overworld/preliminary_surface_level.json"
    pf.parent.mkdir(parents=True, exist_ok=True)
    pf.write_text(json.dumps(prelim, indent=2, ensure_ascii=False) + "\n")
    log(f"wrote {pf.relative_to(DATA)}")

    f.write_text(json.dumps(new, indent=2, ensure_ascii=False) + "\n")
    log("noise_settings/overworld.json rewritten (26.3 schema)")
    return new


# --------------------------------------------------------------------------
# 4. dimension_type: copy vanilla 26.3, apply world contract (D1)
# --------------------------------------------------------------------------

def migrate_dimension_types():
    for name in ("overworld.json", "overworld_caves.json"):
        src = VANILLA / "dimension_type" / name
        dst = DATA / "minecraft/dimension_type" / name
        d = json.loads(src.read_text())
        d["min_y"] = -128
        d["height"] = 640
        d["logical_height"] = 640
        dst.parent.mkdir(parents=True, exist_ok=True)
        dst.write_text(json.dumps(d, indent=2, ensure_ascii=False) + "\n")
        log(f"dimension_type/{name}: vanilla 26.3 copy + height contract")


# --------------------------------------------------------------------------
# 5. carvers: configured_carver (1.21.1 wrapper) -> carver (26.3 flat)
#    Base = vanilla 26.3 files, then apply Larion's values (plan 5.1).
# --------------------------------------------------------------------------

def migrate_carvers():
    old_dir = DATA / "minecraft/worldgen/configured_carver"
    new_dir = DATA / "minecraft/worldgen/carver"
    if not old_dir.exists():
        log("carvers already migrated - skip")
        return
    new_dir.mkdir(parents=True, exist_ok=True)

    patches = {
        "cave.json": {
            "probability": 0.20,
            "count_max": 39,
            "h_max": 1.9,
            "v_max": 1.8,
            "y": {"type": "minecraft:uniform",
                  "min_inclusive": {"absolute": 0},
                  "max_inclusive": {"absolute": 448}},
        },
        "cave_extra_underground.json": {
            "probability": 0.12,
            "count_max": 39,
            "h_max": 1.9,
            "v_max": 1.8,
            # y identical to vanilla 26.3 (above_bottom 8 .. absolute 47)
            "y": None,
        },
    }
    for name, p in patches.items():
        d = json.loads((VANILLA / "worldgen/carver" / name).read_text())
        d["probability"] = p["probability"]
        d["count"]["max_inclusive"] = p["count_max"]
        d["horizontal_radius_multiplier"]["max_exclusive"] = p["h_max"]
        d["vertical_radius_multiplier"]["max_exclusive"] = p["v_max"]
        if p["y"] is not None:
            d["y"] = p["y"]
        (new_dir / name).write_text(json.dumps(d, indent=2, ensure_ascii=False) + "\n")
        log(f"carver/{name}: vanilla 26.3 base + Larion values")

    shutil.rmtree(old_dir)
    log("removed worldgen/configured_carver/")


# --------------------------------------------------------------------------
# 6. delete orphan overrides (removed by Larion 4.2.0, invalid in 26.3)
# --------------------------------------------------------------------------

def delete_orphans():
    for rel in (
        "minecraft/worldgen/density_function/overworld/caves/noodle.json",
        "minecraft/worldgen/density_function/overworld/caves/spaghetti_2d.json",
    ):
        p = DATA / rel
        if p.exists():
            p.unlink()
            log(f"deleted orphan {rel}")


# --------------------------------------------------------------------------
# 7. uncarvable tags (replaceable whitelist -> 26.3 blacklist)
# --------------------------------------------------------------------------
#
# 1.21.1 carvers carved only blocks in #overworld_carver_replaceables.
# 26.3 carvers carve everything except #UNCARVABLE.
# Equivalent blacklist = (blocks the material rules place pre-carve)
#                        minus (old whitelist)  +  bedrock  +  lava(aquifer).
# air is deliberately NOT listed (aquifers must still fill air pockets).

UNCARVABLE = [
    "minecraft:bedrock",
    "minecraft:coarse_dirt",
    "minecraft:dirt",
    "minecraft:grass_block",
    "minecraft:gravel",
    "minecraft:ice",
    "minecraft:lava",
    "minecraft:mud",
    "minecraft:mycelium",
    "minecraft:orange_terracotta",
    "minecraft:podzol",
    "minecraft:powder_snow",
    "minecraft:red_sand",
    "minecraft:sand",
    "minecraft:snow_block",
    "minecraft:terracotta",
    "minecraft:white_terracotta",
]


def write_uncarvable():
    payload = json.dumps(
        {"replace": True, "values": UNCARVABLE}, indent=2, ensure_ascii=False
    ) + "\n"
    for sub in ("tags/block", "tags/blocks"):  # keep both paths (plan: test at boot)
        p = DATA / "minecraft" / sub / "uncarvable.json"
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(payload)
        log(f"wrote {p.relative_to(DATA)}")


# --------------------------------------------------------------------------
# 8. Gates: G2 registry audit + G3 reference reachability
# --------------------------------------------------------------------------

DF_TYPES = {
    "constant", "noise", "end_outer_islands", "distance_to_point", "gradient",
    "shift_a", "shift_b", "shift", "abs", "square", "cube", "sqrt",
    "half_negative", "quarter_negative", "reciprocal", "negate", "squeeze",
    "log", "sign", "add", "sub", "mul", "div", "min", "max", "pow", "spline",
    "lerp", "clamp", "range_choice", "interval_select", "cache",
    "blend_density", "interpolated", "slice", "find_top_surface",
    "old_blended_noise", "floor", "round", "ceil", "truncate",
    "blend_alpha", "blend_offset", "beardifier", "y",
} | {split_type(t)[1] for t in LARION_DF_TYPES}

MR_RULE_TYPES = {
    "block", "bandlands", "sequence", "condition", "ore_vein",
}
MR_CONDITION_TYPES = {
    "biome", "noise_threshold", "vertical_gradient", "y_above", "water",
    "temperature", "steep", "not", "hole", "above_preliminary_surface",
    "stone_depth", "somewhat_steep",
}
PROVIDER_TYPES = {
    "uniform", "constant", "very_biased_to_bottom", "trapezoid",
    "weighted_list", "clamped",
}
CARVER_TYPES = {"cave", "canyon", "nether_cave"}
ALLOWED_TYPES = (
    DF_TYPES | MR_RULE_TYPES | MR_CONDITION_TYPES | PROVIDER_TYPES | CARVER_TYPES
)

# DF-reference positions
DF_REF_KEYS = {
    "input", "left", "right", "argument", "argument1", "argument2",
    "when_in_range", "when_out_of_range", "density", "richness", "filler_gap",
    "coordinate", "upper_bound",
}
MR_REF_KEYS = {"then_run"}
NOISE_REF_KEYS = {"noise"}
BIOME_REF_KEYS = {"biome_is"}


def audit():
    # ---- collect every JSON node with parent key context ----
    type_hits = {}
    df_refs, mr_refs, noise_refs, biome_refs = set(), set(), set(), set()

    def walk(node, parent_key):
        if isinstance(node, dict):
            t = node.get("type")
            if isinstance(t, str):
                type_hits.setdefault(t, 0)
                type_hits[t] += 1
            for k, v in node.items():
                if k == "noise_router" and isinstance(v, dict):
                    for rv in v.values():
                        if isinstance(rv, str):
                            df_refs.add(rv)
                    continue
                if k == "spawn_target" and isinstance(v, list):
                    for entry in v:
                        for key in entry:
                            df_refs.add(key)
                    continue
                walk(v, k)
        elif isinstance(node, list):
            for v in node:
                # string items inside a material-rule sequence are MR refs
                if isinstance(v, str) and parent_key == "sequence":
                    mr_refs.add(v)
                else:
                    walk(v, parent_key)
        elif isinstance(node, str):
            if parent_key in DF_REF_KEYS:
                df_refs.add(node)
            elif parent_key in MR_REF_KEYS:
                mr_refs.add(node)
            elif parent_key in NOISE_REF_KEYS:
                noise_refs.add(node)
            elif parent_key in BIOME_REF_KEYS:
                if isinstance(node, str):
                    biome_refs.add(node)

    for f in sorted(DATA.glob("**/*.json")):
        if "tags/" in str(f.relative_to(DATA)):
            continue
        walk(json.loads(f.read_text()), None)

    # biome_is can be a list
    def collect_biomes(node):
        if isinstance(node, dict):
            if node.get("type") == "minecraft:biome":
                v = node.get("biome_is")
                vals = v if isinstance(v, list) else [v]
                for x in vals:
                    biome_refs.add(str(x))
            for x in node.values():
                collect_biomes(x)
        elif isinstance(node, list):
            for x in node:
                collect_biomes(x)

    for f in sorted(DATA.glob("**/*.json")):
        if "tags/" in str(f.relative_to(DATA)):
            continue
        collect_biomes(json.loads(f.read_text()))

    # ---- G2: every `type` must exist in a 26.3 registry ----
    for t, n in sorted(type_hits.items()):
        ns, name = split_type(t)
        if name not in ALLOWED_TYPES:
            fail(f"G2: unknown type {t!r} x{n}")
        if ns not in ("minecraft", "larion"):
            fail(f"G2: unexpected namespace in type {t!r}")

    # ---- G3: reference reachability ----
    def has_pack_df(rest):
        return (
            (DATA / "larion/worldgen/density_function" / f"{rest}.json").exists()
            or (DATA / "minecraft/worldgen/density_function" / f"{rest}.json").exists()
            or (VANILLA / "worldgen/density_function" / f"{rest}.json").exists()
        )

    def has_pack_noise(rest):
        return (DATA / "larion/worldgen/noise" / f"{rest}.json").exists()

    def has_mr(rest):
        return (VANILLA / "worldgen/material_rule" / f"{rest}.json").exists()

    # vanilla-known noise ids (bootstrap): seen in vanilla's own JSON
    vanilla_noise_ids = set()
    for f in VANILLA.glob("worldgen/**/*.json"):
        try:
            d = json.loads(f.read_text())
        except Exception:
            continue

        def w(o):
            if isinstance(o, dict):
                n = o.get("noise")
                if isinstance(n, str):
                    vanilla_noise_ids.add(n)
                for v in o.values():
                    w(v)
            elif isinstance(o, list):
                for v in o:
                    w(v)
        w(d)

    for r in sorted(df_refs):
        if r.startswith("larion:"):
            if not has_pack_df(r.split(":", 1)[1]):
                fail(f"G3: dangling DF ref {r}")
        elif r.startswith("minecraft:"):
            if not has_pack_df(r.split(":", 1)[1]) and r != "minecraft:y":
                fail(f"G3: dangling vanilla DF ref {r}")
        else:
            fail(f"G3: un-namespaced DF ref {r!r}")

    for r in sorted(mr_refs):
        if not r.startswith("minecraft:") or not has_mr(r.split(":", 1)[1]):
            fail(f"G3: dangling material-rule ref {r}")

    for r in sorted(noise_refs):
        ns, rest = split_type(r)
        if ns == "larion":
            if not has_pack_noise(rest):
                fail(f"G3: dangling noise ref {r}")
        elif ns == "minecraft":
            if r not in vanilla_noise_ids:
                fail(f"G3: noise ref {r} not known to vanilla (not bootstrap?)")
        else:
            fail(f"G3: un-namespaced noise ref {r!r}")

    for r in sorted(biome_refs):
        if not r.startswith("minecraft:"):
            fail(f"G3: non-vanilla biome ref {r} (biome purity)")

    # ---- registry paths present in the pack ----
    allowed_top = {"worldgen", "dimension_type", "tags"}
    allowed_worldgen = {
        "density_function", "noise", "noise_settings", "carver", "material_rule",
    }
    for ns_dir in sorted(DATA.iterdir()):
        if not ns_dir.is_dir():
            fail(f"G2: unexpected file at data root: {ns_dir.name}")
            continue
        if ns_dir.name not in ("minecraft", "larion"):
            fail(f"G2: unexpected namespace dir data/{ns_dir.name}")
        for sub in sorted(ns_dir.iterdir()):
            if not sub.is_dir():
                continue
            if sub.name not in allowed_top:
                fail(f"G2: unexpected dir data/{ns_dir.name}/{sub.name}")
            elif sub.name == "worldgen":
                for reg in sorted(sub.iterdir()):
                    if reg.is_dir() and reg.name not in allowed_worldgen:
                        fail(f"G2: unexpected registry dir "
                             f"data/{ns_dir.name}/worldgen/{reg.name}")

    log(f"G2 types audited: {len(type_hits)} distinct")
    log(f"G3 refs audited: df={len(df_refs)} mr={len(mr_refs)} "
        f"noise={len(noise_refs)} biome={len(biome_refs)}")


def _fix_interp(o):
    """Force every `interpolated` node to the 1.21.1 grid (4, 4)."""
    if isinstance(o, dict):
        if o.get("type") == "minecraft:interpolated" and (
                o.get("cell_size_xz") != 4 or o.get("cell_size_y") != 4):
            o["cell_size_xz"] = 4
            o["cell_size_y"] = 4
            return True
        return any(_fix_interp(v) for v in o.values())
    if isinstance(o, list):
        return any(_fix_interp(v) for v in o)
    return False


def ensure_interpolated_cells():
    fixed = 0
    for f in DATA.glob("*/worldgen/density_function/**/*.json"):
        doc = json.loads(f.read_text())
        if _fix_interp(doc):
            f.write_text(json.dumps(doc, indent=2, ensure_ascii=False) + "\n")
            fixed += 1
    if fixed:
        log(f"interpolated cells corrected to (4, 4) in {fixed} file(s)")


def ensure_preliminary_surface():
    """Idempotently enforce the 1.21.1-parity form of the shipped
    preliminary_surface_level (cell step 4, density offset -0.390625).

    Runs on every migration so a file written by an older revision of this
    script is brought up to the researched form (see migrate_noise_settings).
    """
    pf = DATA / "minecraft/worldgen/density_function/overworld/preliminary_surface_level.json"
    if not pf.exists():
        return
    doc = json.loads(pf.read_text())
    changed = False
    if doc.get("cell_height") != 4:
        doc["cell_height"] = 4
        changed = True
    density = doc.get("density")
    is_offset = (isinstance(density, dict)
                 and density.get("type") == "minecraft:sub"
                 and density.get("right") == 0.390625)
    if not is_offset:
        inner = density["left"] if (isinstance(density, dict)
                                    and density.get("type") == "minecraft:sub") else density
        doc["density"] = {"type": "minecraft:sub", "left": inner, "right": 0.390625}
        changed = True
    if changed:
        pf.write_text(json.dumps(doc, indent=2, ensure_ascii=False) + "\n")
        log("preliminary_surface_level brought to 1.21.1-parity form "
            "(cell_height=4, density-0.390625)")


def main():
    if not VANILLA.exists():
        print(f"vanilla 26.3 datapack not found at {VANILLA}", file=sys.stderr)
        sys.exit(2)

    migrate_density_functions()
    migrate_noise_params()
    migrate_noise_settings()
    ensure_interpolated_cells()
    ensure_preliminary_surface()
    migrate_dimension_types()
    migrate_carvers()
    delete_orphans()
    write_uncarvable()
    audit()

    if errors:
        print(f"\n[m3] FAILED with {len(errors)} error(s)")
        sys.exit(1)
    print("\n[m3] OK - migration complete, G2/G3 pass")


if __name__ == "__main__":
    main()
