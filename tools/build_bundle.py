#!/usr/bin/env python3
"""Build the Time WorldGen spec bundle from spec/v1.

spec/v1/*.json  ->  src/main/resources/twg/spec/twg_v1/*.json + bundle.json

The bundle is pure data in our own schema (not vanilla worldgen JSON).
Output is deterministic: keys sorted, fixed indentation, trailing newline.

Usage:
    python3 tools/build_bundle.py           # write bundle
    python3 tools/build_bundle.py --check   # verify bundle is up to date
"""

from __future__ import annotations

import hashlib
import json
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SPEC_DIR = os.path.join(ROOT, "spec", "v1")
OUT_DIR = os.path.join(ROOT, "src", "main", "resources", "twg", "spec", "twg_v1")
BIOME_DIR = os.path.join(ROOT, "src", "main", "resources", "data", "twg_v1", "worldgen", "biome")
FEATURE_DIR = os.path.join(ROOT, "src", "main", "resources", "data", "twg_v1", "worldgen", "feature")
PLACED_DIR = os.path.join(ROOT, "src", "main", "resources", "data", "twg_v1", "worldgen", "placed_feature")
GENERATION_STEPS = 11

FILES = [
    "world.json",
    "noise.json",
    "climate.json",
    "terrain.json",
    "biomes.json",
    "surface.json",
    "features.json",
    "structures.json",
]

MC_TESTED = "26.3"


def canonical(obj) -> bytes:
    return (json.dumps(obj, sort_keys=True, indent=2, ensure_ascii=False) + "\n").encode("utf-8")


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def hex_color(value: int) -> str:
    return "#%06x" % (value & 0xFFFFFF)


def spawn_entry(entry: list) -> dict:
    entity, count, weight = entry
    if isinstance(count, dict):
        count_obj = {
            "type": "minecraft:uniform",
            "min_inclusive": count["min"],
            "max_inclusive": count["max"],
        }
    else:
        count_obj = count
    return {"type": entity, "count": count_obj, "weight": weight}


def spawn_attributes(profiles: dict, profile_name: str) -> list:
    if profile_name not in profiles:
        raise SystemExit(f"unknown spawn_profile {profile_name!r}")
    profile = profiles[profile_name]
    by_category = {}
    for category, entries in profile.items():
        by_category[category] = [spawn_entry(e) for e in entries]
    return [
        "minecraft:gameplay/natural_mob_spawns",
        {"argument": {"spawn_costs": {}, "spawns_by_category": by_category}, "modifier": "overlay"},
    ]


def load_features() -> dict:
    with open(os.path.join(SPEC_DIR, "features.json"), "r", encoding="utf-8") as fh:
        return json.load(fh)


def build_feature_files(features: dict) -> tuple[dict[str, bytes], dict[str, bytes]]:
    """Emit own-namespace configured/placed feature JSONs from spec/v1/features.json.

    Configured features land in data/twg_v1/worldgen/feature/<name>.json and
    placed features in data/twg_v1/worldgen/placed_feature/<name>.json, which is
    where 26.3 loads them from. Nothing is written into the minecraft namespace:
    the jar must never ship vanilla worldgen data (rule 3).
    """
    configured: dict[str, bytes] = {}
    placed: dict[str, bytes] = {}
    for name, body in features.get("configured", {}).items():
        configured[f"{name}.json"] = canonical(body)
    for name, entry in features.get("placed", {}).items():
        if entry["feature"] != f"twg_v1:{name}":
            raise SystemExit(f"placed feature {name} must point at twg_v1:{name}")
        placed[f"{name}.json"] = canonical({"feature": entry["feature"], "placement": entry["placement"]})
    referenced = {n for steps in features.get("biomes", {}).values() for names in steps.values() for n in names}
    missing = referenced - set(features.get("placed", {}))
    if missing:
        raise SystemExit(f"biomes reference unknown placed features: {sorted(missing)}")
    unconfigured = set(features.get("placed", {})) - set(features.get("configured", {}))
    if unconfigured:
        raise SystemExit(f"placed features without a configured feature: {sorted(unconfigured)}")
    return configured, placed


def biome_feature_steps(short: str, features: dict) -> list[list[str]]:
    """Feature lists per generation step, as ids in our own namespace."""
    steps: list[list[str]] = [[] for _ in range(GENERATION_STEPS)]
    for step, names in features.get("biomes", {}).get(short, {}).items():
        index = int(step)
        if not 0 <= index < GENERATION_STEPS:
            raise SystemExit(f"biome {short}: feature step {index} is out of range")
        steps[index] = [f"twg_v1:{n}" for n in names]
    return steps


def build_biome_files() -> dict[str, bytes]:
    """Generate own-namespace biome JSONs (data/twg_v1/worldgen/biome) from spec/v1/biomes.json.

    Only own biomes are emitted. Vanilla-namespaced biomes are never written by
    the mod jar (rule 3: mod jars must not override minecraft worldgen data);
    the world pin datapack is what carries minecraft: dimension data for a pin.
    """
    with open(os.path.join(SPEC_DIR, "biomes.json"), "r", encoding="utf-8") as fh:
        biomes = json.load(fh)
    features = load_features()
    defaults = biomes.get("own_biome_defaults", {})
    profiles = biomes.get("spawn_profiles", {})
    out: dict[str, bytes] = {}
    seen = set()
    for entry in biomes["biomes"]:
        render = entry.get("render", entry["biome"])
        ns, short = render.split(":", 1)
        if ns != "twg_v1":
            raise SystemExit(f"biome {entry['biome']} must render through a twg_v1 biome, got {render}")
        if short in seen:
            continue
        seen.add(short)
        d = defaults[short]
        attributes = {
            "minecraft:visual/fog_color": hex_color(d["fog_color"]),
            "minecraft:visual/sky_color": hex_color(d["sky_color"]),
            "minecraft:visual/water_fog_color": hex_color(d["water_fog_color"]),
        }
        spawn_key, spawn_value = spawn_attributes(profiles, d.get("spawn_profile", ""))
        attributes[spawn_key] = spawn_value
        biome = {
            "attributes": attributes,
            "carvers": [],
            "downfall": d["downfall"],
            "effects": {"water_color": hex_color(d["water_color"])},
            "features": biome_feature_steps(short, features),
            "has_precipitation": d["precipitation"],
            "temperature": d["temperature"],
        }
        out[f"{short}.json"] = canonical(biome)
    return out


def build() -> dict[str, bytes]:
    out: dict[str, bytes] = {}
    manifest_files: dict[str, str] = {}
    for name in FILES:
        with open(os.path.join(SPEC_DIR, name), "r", encoding="utf-8") as fh:
            data = canonical(json.load(fh))
        out[name] = data
        manifest_files[name] = sha256(data)

    with open(os.path.join(SPEC_DIR, "world.json"), "r", encoding="utf-8") as fh:
        world = json.load(fh)

    manifest = {
        "schema": 1,
        "id": world["id"],
        "namespace": world["namespace"],
        "spec_version": 1,
        "origin": "own",
        "mc_tested": MC_TESTED,
        "world": {
            "min_y": world["min_y"],
            "height": world["height"],
            "logical_height": world["logical_height"],
            "terrain_max_y": world["terrain_max_y"],
            "peak_heightmap": world["peak_heightmap"],
            "build_top_y": world["build_top_y"],
        },
        "files": manifest_files,
    }
    out["bundle.json"] = canonical(manifest)
    return out


def main(argv: list[str]) -> int:
    check = "--check" in argv
    out = build()
    biome_out = build_biome_files()
    configured, placed = build_feature_files(load_features())

    targets = [
        (OUT_DIR, out),
        (BIOME_DIR, biome_out),
        (FEATURE_DIR, configured),
        (PLACED_DIR, placed),
    ]

    if check:
        ok = True
        for directory, files in targets:
            if not os.path.isdir(directory):
                print(f"MISSING {directory}")
                ok = False
                continue
            for name, data in files.items():
                path = os.path.join(directory, name)
                if not os.path.exists(path):
                    print(f"MISSING {path}")
                    ok = False
                    continue
                with open(path, "rb") as fh:
                    if fh.read() != data:
                        print(f"STALE   {path}")
                        ok = False
            existing = set(os.listdir(directory))
            for extra in sorted(existing - set(files)):
                print(f"EXTRA   {os.path.join(directory, extra)}")
                ok = False
        if ok:
            print(
                f"bundle up to date: {len(out)} files + {len(biome_out)} biome files"
                f" + {len(configured)} configured + {len(placed)} placed features"
            )
            return 0
        print("run: python3 tools/build_bundle.py")
        return 1

    for directory, files in targets:
        os.makedirs(directory, exist_ok=True)
        for name, data in files.items():
            with open(os.path.join(directory, name), "wb") as fh:
                fh.write(data)
    print(
        f"wrote {len(out)} files to {OUT_DIR}, {len(biome_out)} biome files to {BIOME_DIR},"
        f" {len(configured)} configured + {len(placed)} placed features"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
