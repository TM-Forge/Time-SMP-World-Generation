#!/usr/bin/env python3
"""Build Time WorldGen spec bundles.

spec/<id>/*.json  ->  src/main/resources/twg/spec/<id>/*.json + bundle.json
                      src/main/resources/data/<id>/worldgen/{biome,feature,placed_feature}/

The bundle is pure data in our own schema (not vanilla worldgen JSON).
Output is deterministic: keys sorted, fixed indentation, trailing newline.

Bundles are declared in spec/bundles.txt (one id per line). twg_v1 is the
baseline; twg_v2 exists so a real cross-bundle migration can be run.

Usage:
    python3 tools/build_bundle.py                 # write every bundle
    python3 tools/build_bundle.py --check         # verify they are up to date
    python3 tools/build_bundle.py --bundle twg_v1 # only one
"""

from __future__ import annotations

import hashlib
import json
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
GENERATION_STEPS = 11


def bundle_ids() -> list[str]:
    """Bundles declared in spec/bundles.txt, in order (last one is 'latest')."""
    path = os.path.join(ROOT, "spec", "bundles.txt")
    with open(path, "r", encoding="utf-8") as fh:
        ids = [line.strip() for line in fh if line.strip() and not line.startswith("#")]
    if not ids:
        raise SystemExit("spec/bundles.txt lists no bundles")
    return ids


class Paths:
    """Filesystem layout for one bundle id."""

    def __init__(self, bundle_id: str):
        self.id = bundle_id
        self.spec_dir = os.path.join(ROOT, "spec", self.spec_slug())
        self.out_dir = os.path.join(ROOT, "src", "main", "resources", "twg", "spec", bundle_id)
        data = os.path.join(ROOT, "src", "main", "resources", "data", bundle_id, "worldgen")
        self.biome_dir = os.path.join(data, "biome")
        self.feature_dir = os.path.join(data, "feature")
        self.placed_dir = os.path.join(data, "placed_feature")
        self.structure_dir = os.path.join(data, "structure")
        self.structure_set_dir = os.path.join(data, "structure_set")

    def spec_slug(self) -> str:
        """spec/twg_v2 lives in spec/v2; spec/twg_v1 lives in spec/v1."""
        return self.id.rsplit("_", 1)[-1] if "_v" in self.id else self.id


# Kept for the historical import surface: tools/gen_golden.py and
# validate_bundle.py reference these names for the baseline bundle.
SPEC_DIR = Paths("twg_v1").spec_dir
OUT_DIR = Paths("twg_v1").out_dir
BIOME_DIR = Paths("twg_v1").biome_dir
FEATURE_DIR = Paths("twg_v1").feature_dir
PLACED_DIR = Paths("twg_v1").placed_dir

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


def load_features(paths: "Paths") -> dict:
    with open(os.path.join(paths.spec_dir, "features.json"), "r", encoding="utf-8") as fh:
        return json.load(fh)


def load_structures(paths: "Paths") -> dict:
    with open(os.path.join(paths.spec_dir, "structures.json"), "r", encoding="utf-8") as fh:
        return json.load(fh)


def build_structure_files(structures: dict, paths: "Paths") -> tuple[dict[str, bytes], dict[str, bytes]]:
    """Emit own-namespace structure and structure_set JSONs.

    Vanilla gates structure placement on `minecraft:has_structure/*` biome tags,
    so a bundle cannot reuse the vanilla definitions: the tag is minecraft data
    and rule 3 forbids shipping it. Each entry therefore carries an explicit
    biome list in our own namespace, which is also the only way a structure can
    generate in a twg biome that vanilla has never heard of.

    The structure *type* and any template pool are still referenced from
    minecraft: — referencing is not shipping, and the jigsaw pieces only exist
    there.
    """
    out: dict[str, bytes] = {}
    sets: dict[str, bytes] = {}
    for name, body in structures.get("structures", {}).items():
        entry = dict(body)
        entry["biomes"] = [b if ":" in b else f"{paths.id}:{b}" for b in body["biomes"]]
        entry.setdefault("spawn_overrides", {})
        out[f"{name}.json"] = canonical(entry)
    for name, body in structures.get("structure_sets", {}).items():
        entry = dict(body)
        entry["structures"] = [
            {"structure": s["structure"] if ":" in s["structure"] else f"{paths.id}:{s['structure']}",
             "weight": s.get("weight", 1)}
            for s in body["structures"]
        ]
        sets[f"{name}.json"] = canonical(entry)
    return out, sets


def build_feature_files(features: dict, paths: "Paths") -> tuple[dict[str, bytes], dict[str, bytes]]:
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
        if entry["feature"] != f"{paths.id}:{name}":
            raise SystemExit(f"placed feature {name} must point at {paths.id}:{name}")
        placed[f"{name}.json"] = canonical({"feature": entry["feature"], "placement": entry["placement"]})
    referenced = {n for steps in features.get("biomes", {}).values() for names in steps.values() for n in names}
    missing = referenced - set(features.get("placed", {}))
    if missing:
        raise SystemExit(f"biomes reference unknown placed features: {sorted(missing)}")
    unconfigured = set(features.get("placed", {})) - set(features.get("configured", {}))
    if unconfigured:
        raise SystemExit(f"placed features without a configured feature: {sorted(unconfigured)}")
    return configured, placed


def biome_feature_steps(short: str, features: dict, paths: "Paths") -> list[list[str]]:
    """Feature lists per generation step, as ids in our own namespace."""
    steps: list[list[str]] = [[] for _ in range(GENERATION_STEPS)]
    for step, names in features.get("biomes", {}).get(short, {}).items():
        index = int(step)
        if not 0 <= index < GENERATION_STEPS:
            raise SystemExit(f"biome {short}: feature step {index} is out of range")
        steps[index] = [f"{paths.id}:{n}" for n in names]
    return steps


def build_biome_files(paths: "Paths") -> dict[str, bytes]:
    """Generate own-namespace biome JSONs (data/twg_v1/worldgen/biome) from spec/v1/biomes.json.

    Only own biomes are emitted. Vanilla-namespaced biomes are never written by
    the mod jar (rule 3: mod jars must not override minecraft worldgen data);
    the world pin datapack is what carries minecraft: dimension data for a pin.
    """
    with open(os.path.join(paths.spec_dir, "biomes.json"), "r", encoding="utf-8") as fh:
        biomes = json.load(fh)
    features = load_features(paths)
    defaults = biomes.get("own_biome_defaults", {})
    profiles = biomes.get("spawn_profiles", {})
    out: dict[str, bytes] = {}
    seen = set()
    for entry in biomes["biomes"]:
        render = entry.get("render", entry["biome"])
        ns, short = render.split(":", 1)
        if ns != paths.id:
            raise SystemExit(f"biome {entry['biome']} must render through a {paths.id} biome, got {render}")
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
            "features": biome_feature_steps(short, features, paths),
            "has_precipitation": d["precipitation"],
            "temperature": d["temperature"],
        }
        out[f"{short}.json"] = canonical(biome)
    return out


def build(paths: "Paths") -> dict[str, bytes]:
    out: dict[str, bytes] = {}
    manifest_files: dict[str, str] = {}
    for name in FILES:
        with open(os.path.join(paths.spec_dir, name), "r", encoding="utf-8") as fh:
            data = canonical(json.load(fh))
        out[name] = data
        manifest_files[name] = sha256(data)

    with open(os.path.join(paths.spec_dir, "world.json"), "r", encoding="utf-8") as fh:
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


def targets_for(paths: "Paths") -> list[tuple[str, dict[str, bytes]]]:
    """Every directory this bundle emits into, with its files."""
    out = build(paths)
    biome_out = build_biome_files(paths)
    configured, placed = build_feature_files(load_features(paths), paths)
    targets = [
        (paths.out_dir, out),
        (paths.biome_dir, biome_out),
        (paths.feature_dir, configured),
        (paths.placed_dir, placed),
    ]
    # Only bundles that actually declare structures get the directories. v1-v3
    # carry a note instead of a table, and emitting empty dirs there would make
    # `--check` report them as EXTRA on every run.
    structures = load_structures(paths)
    if structures.get("structures") or structures.get("structure_sets"):
        structure_out, set_out = build_structure_files(structures, paths)
        targets.append((paths.structure_dir, structure_out))
        targets.append((paths.structure_set_dir, set_out))
    return targets


def main(argv: list[str]) -> int:
    check = "--check" in argv
    only = None
    if "--bundle" in argv:
        index = argv.index("--bundle")
        if index + 1 >= len(argv):
            print("--bundle needs an id")
            return 2
        only = argv[index + 1]

    ids = bundle_ids()
    if only is not None:
        if only not in ids:
            print(f"unknown bundle {only!r}; declared: {ids}")
            return 2
        ids = [only]

    failures = 0
    for bundle_id in ids:
        paths = Paths(bundle_id)
        if not os.path.isdir(paths.spec_dir):
            print(f"MISSING spec directory {paths.spec_dir}")
            failures += 1
            continue
        targets = targets_for(paths)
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
                counts = ", ".join(
                    f"{len(files)} files in {os.path.basename(os.path.dirname(d)) or d}"
                    for d, files in targets
                )
                print(f"bundle {bundle_id} up to date ({counts})")
            else:
                failures += 1
            continue

        pruned = 0
        for directory, files in targets:
            os.makedirs(directory, exist_ok=True)
            for name, data in files.items():
                with open(os.path.join(directory, name), "wb") as fh:
                    fh.write(data)
            # The spec is the only source of truth for these directories, so a
            # file the spec no longer declares is a leftover from an earlier
            # build rather than something to keep. `--check` already reports
            # such a file as EXTRA (a failure), so removing it here keeps the
            # two modes agreeing instead of leaving a stale biome that passes
            # the writer and fails the validator.
            for name in sorted(set(os.listdir(directory)) - set(files)):
                path = os.path.join(directory, name)
                if os.path.isfile(path):
                    os.remove(path)
                    pruned += 1
        parts = [f"{len(t[1])} files in {os.path.basename(t[0])}" for t in targets]
        if pruned:
            parts.append(f"{pruned} stale removed")
        print(f"wrote {bundle_id}: " + ", ".join(parts))

    if check and failures:
        print("run: python3 tools/build_bundle.py")
        return 1
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
