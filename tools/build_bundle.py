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


def build_biome_files() -> dict[str, bytes]:
    """Generate own-namespace biome JSONs (data/twg_v1/worldgen/biome) from spec/v1/biomes.json.

    Only own biomes are emitted. Vanilla-namespaced biomes are never written by
    the mod jar (rule 3: mod jars must not override minecraft worldgen data);
    the world pin datapack is what carries minecraft: dimension data for a pin.
    """
    with open(os.path.join(SPEC_DIR, "biomes.json"), "r", encoding="utf-8") as fh:
        biomes = json.load(fh)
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
            "features": [[] for _ in range(GENERATION_STEPS)],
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

    if check:
        ok = True
        for directory, files in ((OUT_DIR, out), (BIOME_DIR, biome_out)):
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
            existing = set(os.listdir(directory)) if os.path.isdir(directory) else set()
            for extra in sorted(existing - set(files)):
                print(f"EXTRA   {os.path.join(directory, extra)}")
                ok = False
        if ok:
            print(f"bundle up to date: {len(out)} files + {len(biome_out)} biome files")
            return 0
        print("run: python3 tools/build_bundle.py")
        return 1

    os.makedirs(OUT_DIR, exist_ok=True)
    for name, data in out.items():
        with open(os.path.join(OUT_DIR, name), "wb") as fh:
            fh.write(data)
    os.makedirs(BIOME_DIR, exist_ok=True)
    for name, data in biome_out.items():
        with open(os.path.join(BIOME_DIR, name), "wb") as fh:
            fh.write(data)
    print(f"wrote {len(out)} files to {OUT_DIR} and {len(biome_out)} biome files to {BIOME_DIR}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
