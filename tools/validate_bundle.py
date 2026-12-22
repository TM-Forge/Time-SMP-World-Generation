#!/usr/bin/env python3
"""Validate the Time WorldGen bundle (spec + generated files).

Checks:
  1. world lock numbers (min_y, height, terrain_max_y, peak_heightmap, build_top_y)
  2. expression / spline / noise references and ranges
  3. biome table (parameters, unique ids, own defaults present)
  4. surface rules reference real biomes and minecraft: blocks
  5. bundle.json manifest hashes match every file (and no extra files)
  6. verifyNoForeignData: no file hash or forbidden biome name comes from the
     reference datapack (tools/foreign_hashes.json stores hashes only)
  7. the bundle checked in under src/main/resources is up to date with spec/v1

Exit code 0 = pass, 1 = failures (printed).
"""

from __future__ import annotations

import hashlib
import json
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
# Baseline bundle the historical helpers below refer to (tools/gen_golden.py and
# the emitted-biome checks). Every bundle in spec/bundles.txt is validated too.
SPEC_DIR = os.path.join(ROOT, "spec", "v1")
BUNDLE_DIR = os.path.join(ROOT, "src", "main", "resources", "twg", "spec", "twg_v1")

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import build_bundle  # noqa: E402

GENERATION_STEPS = build_bundle.GENERATION_STEPS

# "x"/"z" read the column coordinate (M15, twg_v7): they make the Larion
# temperature band and the domain warp expressible. Frozen bundles v1..v6
# never emit them, so adding them here cannot change a released spec.
OPS = {"const", "var", "x", "y", "z", "noise", "add", "sub", "mul", "min", "max", "abs", "neg", "clamp", "mix", "spline", "derivative", "divergence"}
ID_RE = re.compile(r"^[a-z0-9_.-]+:[a-z0-9_/.-]+$")
BIOME_SHORT_RE = re.compile(r"^[a-z0-9_]+$")
FORBIDDEN_NAMES = ["molten_peaks", "sulfur_caves", "underground_deep", "underground"]

# twg_v8 is the 100%-JJThunder parity bundle (PLAN-jjthunder-100.md). Its biome
# table is the reference pack's own 60-name list, so the four names above stop
# being forbidden *for that bundle only*: released bundles v1..v7 must keep
# refusing them, which is why this is a per-bundle exception and not a deletion.
FORBIDDEN_NAMES_EXEMPT = {"twg_v8"}

# Terrain peaks, per bundle. The peak used to be derived from the world shape
# (2096 tall -> must fill 2031), which was right while every bundle used the
# whole ceiling. twg_v7 deliberately stops short of it: a summit at 2000 inside
# a world that still builds to 2031 is the vanilla relationship (a 384-tall
# dimension whose mountains top out near 320) and is what makes a summit read
# as rare instead of as the top of a wall. The registry is by name so that a
# bundle cannot silently change its peak: an id missing here, or a peak that
# disagrees with the bundle's own world.json, is a failure.
PEAK_REGISTRY = {
    "twg_v1": 2047,
    "twg_v2": 2047,
    "twg_v3": 2047,
    "twg_v4": 2047,
    "twg_v5": 2047,
    "twg_v6": 2031,
    "twg_v7": 2000,
    "twg_v8": 2000,
}

# Tokens that are legitimate vanilla worldgen *vocabulary* rather than biome
# ids. They have to be excluded from the foreign-name scan because a structure
# may legally contain e.g. {"placement": "underground"}, and rejecting vanilla
# enum values as "foreign biome data" makes the check unusable the moment a
# bundle ships structures. A biome genuinely named `underground` is still caught
# by the biome-table check above, which looks at declarations, not prose.
STRUCTURAL_VOCABULARY = {
    "underground",
    "underground_structures",
    "underground_decoration",
    "surface_structures",
    "strongholds",
}

failures: list[str] = []


def fail(msg: str) -> None:
    failures.append(msg)


def load_bundle(bundle_dir: str = BUNDLE_DIR) -> dict[str, dict]:
    out = {}
    for name in build_bundle.FILES:
        with open(os.path.join(bundle_dir, name), "r", encoding="utf-8") as fh:
            out[name] = json.load(fh)
    return out


def validate_world(world: dict) -> None:
    min_y = world["min_y"]
    height = world["height"]
    if min_y != -64:
        fail(f"world.min_y must be -64, got {min_y}")
    if height % 16 != 0:
        fail(f"world.height must be a multiple of 16, got {height}")
    if world["logical_height"] != height:
        fail("world.logical_height must equal height")
    if world["logical_height"] % 16 != 0 or world["logical_height"] > height:
        fail("world.logical_height must be a multiple of 16 and <= height")
    if world["build_top_y"] != min_y + height - 1:
        fail(f"world.build_top_y must be min_y+height-1 = {min_y + height - 1}, got {world['build_top_y']}")
    if world["peak_heightmap"] != world["terrain_max_y"] + 1:
        fail("world.peak_heightmap must equal terrain_max_y + 1")
    # Engine limits for Minecraft 26.3 (verified against the 26.3 classes):
    #   BlockPos packs Y into 12 signed bits -> absolute max block Y is 2047.
    #   A saved chunk stores each section's Y as TAG_Byte (-128..127), so with
    #   min_y=-64 the last section a chunk can name is 127 and its top block is
    #   Y 2031. Anything higher is unwritable, whatever the dimension type says.
    #   DimensionType additionally rejects min_y + height > 2032.
    #
    # Shape and peak are checked separately, which is the whole point of the
    # PEAK_REGISTRY split. Shape is a hard engine constraint: the world must
    # build to a block Y a client can address, and -64 + height must not exceed
    # vanilla's own guard unless the dimension type widens it.
    if min_y + height - 1 > 2047:
        fail(f"world: min_y+height-1 = {min_y + height - 1} is above the 2047 BlockPos ceiling")
    if min_y + height > 2032 and height > 2112:
        fail(f"world: min_y+height = {min_y + height} exceeds vanilla's 2032 and the "
             f"2112 that TwgDimensionTypeMixin widens to")

    # Peak is per bundle and must agree with the registry exactly. Deriving it
    # from the shape (the old rule: a 2096-tall world had to fill 2031) is what
    # twg_v7 breaks on purpose, so the two are no longer coupled: a bundle
    # states its peak by name and this table is the fail-closed record of it.
    expected = PEAK_REGISTRY.get(world.get("id"))
    if expected is None:
        fail(f"world.id {world.get('id')!r} is not in PEAK_REGISTRY "
             f"(known: {sorted(PEAK_REGISTRY)})")
    else:
        if world["terrain_max_y"] != expected:
            fail(f"{world['id']}: terrain_max_y must be {expected}, "
                 f"got {world['terrain_max_y']}")
        if world["build_top_y"] != min_y + height - 1:
            fail(f"{world['id']}: build_top_y must be min_y+height-1 = "
                 f"{min_y + height - 1}, got {world['build_top_y']}")
        # A peak above the buildable top would be clipped by the last section
        # instead of being shaped, which is the defective summit v5 fixed.
        if world["terrain_max_y"] > world["build_top_y"]:
            fail(f"{world['id']}: terrain_max_y {world['terrain_max_y']} is above "
                 f"build_top_y {world['build_top_y']}")
    if world["sea_level"] != 63:
        fail("world.sea_level must be 63")
    st = world["spawn_target"]
    if st["height"][0] < 60 or st["height"][1] > 160:
        fail("spawn_target.height must stay in the low range (60..160)")


def validate_expr(node, ctx: set[str], path: str, allow_y: bool = False) -> None:
    if isinstance(node, (int, float)) and not isinstance(node, bool):
        return
    if not isinstance(node, dict):
        fail(f"{path}: expression node must be an object or number")
        return
    op = node.get("op")
    if op not in OPS:
        fail(f"{path}: unknown op {op!r}")
        return
    if op == "const":
        if not isinstance(node.get("value"), (int, float)):
            fail(f"{path}: const.value must be numeric")
    elif op == "var":
        name = node.get("name")
        if name not in ctx and name != "y":
            fail(f"{path}: unknown var {name!r}")
    elif op in ("x", "z"):
        # Coordinate readers: always legal, in any context. They carry no y
        # dependency, so allow_y does not apply to them.
        pass
    elif op == "y":
        if not allow_y:
            fail(f"{path}: column variables must not depend on y (use op 'y' only inside terrain.density)")
    elif op == "noise":
        n = node.get("noise")
        if not isinstance(n, str) or not n:
            fail(f"{path}: noise.name missing")
        if not isinstance(node.get("xz_scale", 0), (int, float)):
            fail(f"{path}: xz_scale must be numeric")
        if "y_scale" in node:
            if not isinstance(node["y_scale"], (int, float)):
                fail(f"{path}: y_scale must be numeric")
            elif not allow_y and node["y_scale"] != 0:
                fail(f"{path}: column variables must not use 3D noise (y_scale != 0); use it only inside terrain.density")
        # Optional coordinate expressions (domain warp): they replace the
        # sampled x/z, so they obey the same context rules as everything else.
        for key in ("x", "z"):
            if key in node:
                validate_expr(node[key], ctx, f"{path}.noise.{key}", allow_y)
    elif op in ("add", "sub", "mul", "min", "max"):
        validate_expr(node.get("a"), ctx, f"{path}.{op}.a", allow_y)
        validate_expr(node.get("b"), ctx, f"{path}.{op}.b", allow_y)
    elif op in ("abs", "neg"):
        validate_expr(node.get("a"), ctx, f"{path}.{op}.a", allow_y)
    elif op == "clamp":
        validate_expr(node.get("a"), ctx, f"{path}.clamp.a", allow_y)
        lo, hi = node.get("min"), node.get("max")
        if not isinstance(lo, (int, float)) or not isinstance(hi, (int, float)) or lo > hi:
            fail(f"{path}: clamp needs numeric min <= max")
    elif op == "mix":
        for k in ("a", "b", "t"):
            validate_expr(node.get(k), ctx, f"{path}.mix.{k}", allow_y)
    elif op in ("derivative", "divergence"):
        # M26: finite-difference slope / Laplacian. Both wrap one expression, so
        # the wrapped node obeys exactly the same context rules as its parent.
        validate_expr(node.get("a"), ctx, f"{path}.{op}.a", allow_y)
        if "eps" in node:
            eps = node["eps"]
            if not isinstance(eps, (int, float)) or isinstance(eps, bool) or eps <= 0:
                fail(f"{path}: {op}.eps must be a positive number")
        if op == "derivative":
            axis = node.get("axis", "x")
            if axis not in ("x", "z"):
                fail(f"{path}: derivative.axis must be 'x' or 'z'")
    elif op == "spline":
        validate_expr(node.get("input"), ctx, f"{path}.spline.input", allow_y)
        pts = node.get("points")
        if not isinstance(pts, list) or len(pts) < 2:
            fail(f"{path}: spline needs at least 2 points")
            return
        prev = None
        for i, pt in enumerate(pts):
            at = pt.get("at")
            if not isinstance(at, (int, float)):
                fail(f"{path}.spline[{i}]: 'at' must be numeric")
            elif prev is not None and at <= prev:
                fail(f"{path}.spline[{i}]: 'at' must be strictly increasing ({prev} -> {at})")
            prev = at
            validate_expr(pt.get("value"), ctx, f"{path}.spline[{i}].value", allow_y)


def validate_noise(noises: dict, refs: set[str]) -> None:
    for name, n in noises.items():
        if not re.match(r"^[a-z0-9_]+$", name):
            fail(f"noise {name!r}: bad name")
        amps = n.get("amplitudes")
        if not isinstance(amps, list) or not amps:
            fail(f"noise {name}: amplitudes must be a non-empty list")
            continue
        if any(not isinstance(a, (int, float)) or a < 0 for a in amps):
            fail(f"noise {name}: amplitudes must be non-negative numbers")
        if not any(a > 0 for a in amps):
            fail(f"noise {name}: at least one amplitude must be > 0")
        fo = n.get("first_octave")
        if not isinstance(fo, int) or fo < -24 or fo > 4:
            fail(f"noise {name}: first_octave out of range")
    for r in sorted(refs):
        if r not in noises:
            fail(f"expression references unknown noise {r!r}")


def validate_biomes(biomes: dict, surface: dict, bundle_id: str = "twg_v1") -> None:
    entries = biomes["biomes"]
    seen = set()
    params = ("temperature", "humidity", "continentalness", "erosion", "ridges")
    for e in entries:
        bid = e["biome"]
        if not ID_RE.match(bid):
            fail(f"biome id {bid!r} is not a valid namespaced id")
        if bid in seen:
            fail(f"duplicate biome id {bid}")
        seen.add(bid)
        p = e.get("parameters", {})
        for k in params:
            if k not in p or not isinstance(p[k], (int, float)) or not (-1.0 <= p[k] <= 1.0):
                fail(f"biome {bid}: parameter {k} must be in [-1, 1]")
        if e.get("type") not in ("own", "vanilla"):
            fail(f"biome {bid}: type must be 'own' or 'vanilla'")
        # every climate entry renders through an own twg_v1 biome: the jar never
        # ships minecraft: biome data (rule 3) and vanilla biome features would
        # not be frozen across MC updates.
        render = e.get("render", bid)
        if not ID_RE.match(render):
            fail(f"biome {bid}: render id {render!r} is not a valid namespaced id")
        if not render.startswith(f"{bundle_id}:"):
            fail(f"biome {bid}: render id must use the {bundle_id} namespace, got {render!r}")
        short = render.split(":", 1)[1]
        defaults = biomes.get("own_biome_defaults", {})
        if short not in defaults:
            fail(f"biome {bid}: missing own_biome_defaults[{short}]")
        else:
            d = defaults[short]
            for k in ("precipitation", "temperature", "downfall", "sky_color", "fog_color", "water_color", "water_fog_color"):
                if k not in d:
                    fail(f"own_biome_defaults[{short}]: missing {k}")
        for short in [bid.split(":", 1)[1]]:
            if short in FORBIDDEN_NAMES and bundle_id not in FORBIDDEN_NAMES_EXEMPT:
                fail(f"biome {bid}: forbidden name taken from reference pack")
    if len(entries) < 12:
        fail(f"biome table too small ({len(entries)})")
    shorts = {e["biome"].split(":", 1)[1] for e in entries}
    by_biome = surface.get("by_biome", {})
    for key in by_biome:
        if key not in shorts:
            fail(f"surface.by_biome[{key}] does not match any biome")
    for s in shorts:
        if s not in by_biome:
            fail(f"surface.by_biome is missing biome {s}")
    block_re = re.compile(r"^[a-z0-9_.-]+:[a-z0-9_/.-]+$")
    for key, rule in by_biome.items():
        for k in ("top", "filler", "top_snow"):
            if k in rule and not block_re.match(rule[k]):
                fail(f"surface.by_biome[{key}].{k}: bad block id {rule[k]!r}")
        if "top" not in rule or "filler" not in rule:
            fail(f"surface.by_biome[{key}]: needs top and filler")
    d = surface.get("default", {})
    if "top" not in d or "filler" not in d or not isinstance(d.get("depth"), int) or d["depth"] < 1:
        fail("surface.default needs top, filler and integer depth >= 1")
    for k, v in surface.get("underwater", {}).items():
        if not block_re.match(v):
            fail(f"surface.underwater.{k}: bad block id {v!r}")


def validate_bundle_files(bundle: dict[str, dict], paths) -> None:
    bundle_dir = paths.out_dir
    # 1. manifest hashes
    manifest_path = os.path.join(bundle_dir, "bundle.json")
    with open(manifest_path, "r", encoding="utf-8") as fh:
        manifest = json.load(fh)
    expected_names = set(build_bundle.FILES) | {"bundle.json"}
    actual_names = set(os.listdir(bundle_dir))
    if actual_names != expected_names:
        fail(f"bundle dir files mismatch: extra={sorted(actual_names - expected_names)} missing={sorted(expected_names - actual_names)}")
    for name in build_bundle.FILES:
        with open(os.path.join(bundle_dir, name), "rb") as fh:
            digest = hashlib.sha256(fh.read()).hexdigest()
        if manifest.get("files", {}).get(name) != digest:
            fail(f"bundle.json hash mismatch for {name}")
    if manifest.get("origin") != "own":
        fail("bundle.json must declare origin=own")
    if manifest.get("id") not in build_bundle.bundle_ids():
        fail(f"bundle.json id {manifest.get('id')!r} is not declared in spec/bundles.txt")
    w = bundle["world.json"]
    mw = manifest.get("world", {})
    for k in ("min_y", "height", "logical_height", "terrain_max_y", "peak_heightmap", "build_top_y"):
        if mw.get(k) != w.get(k):
            fail(f"bundle.json world.{k} != world.json")

    # 2. verifyNoForeignData
    with open(os.path.join(ROOT, "tools", "foreign_hashes.json"), "r", encoding="utf-8") as fh:
        foreign = set(json.load(fh)["files"])
    for base in (bundle_dir, paths.spec_dir):
        for name in sorted(os.listdir(base)):
            path = os.path.join(base, name)
            if not os.path.isfile(path):
                continue
            with open(path, "rb") as fh:
                raw = fh.read()
            if hashlib.sha256(raw).hexdigest() in foreign:
                fail(f"verifyNoForeignData: {path} is byte-identical to a reference pack file")
            text = raw.decode("utf-8", errors="replace").lower()
            # Whole-token match, not a substring: the point is to catch biome ids
            # copied from the reference pack (twg must not ship molten_peaks etc),
            # not to reject vanilla vocabulary. A raw `in` test flagged the vanilla
            # generation step `underground_structures` because it contains
            # "underground", which is a legitimate value, not foreign biome data.
            tokens = set(re.findall(r"[a-z0-9_]+", text))
            for bad in FORBIDDEN_NAMES:
                if bad in tokens and bad not in STRUCTURAL_VOCABULARY:
                    # FORBIDDEN_NAMES_EXEMPT bundles declare these names as
                    # their own biomes (twg_v8 ships the reference pack's 60-name
                    # list); the hash check above still proves no reference file
                    # was copied, which is what this rule exists to guarantee.
                    if paths.id in FORBIDDEN_NAMES_EXEMPT:
                        continue
                    fail(f"verifyNoForeignData: {path} mentions forbidden reference name {bad!r}")


def validate_features(features: dict, bundle_id: str = "twg_v1") -> None:
    """Guard the M2b contract.

    * every id a biome list or a placed feature points at must exist locally;
    * a biome feature list may only name our own namespace, so vanilla worldgen
      data can never be pulled into the jar (rule 3);
    * the configured-feature graph must be acyclic, because 26.3 resolves
      nested features (e.g. weighted selectors) at load time and a cycle hangs
      the registry instead of failing loudly.
    """
    configured = features.get("configured", {})
    placed = features.get("placed", {})
    biomes = features.get("biomes", {})

    if not configured or not placed:
        fail("features.configured and features.placed must both be non-empty")

    id_re = re.compile(r"^[a-z0-9_.-]+:[a-z0-9_/.-]+$")
    for name, body in configured.items():
        if not id_re.match(f"{bundle_id}:{name}"):
            fail(f"configured feature {name!r} is not a valid id")

    for name, entry in placed.items():
        if entry.get("feature") != f"{bundle_id}:{name}":
            fail(f"placed feature {name}: feature must be {bundle_id}:{name}")
        if not isinstance(entry.get("placement"), list):
            fail(f"placed feature {name}: placement must be a list")
            continue
        for step in entry["placement"]:
            if not isinstance(step, dict) or "type" not in step:
                fail(f"placed feature {name}: every placement entry needs a type")

    for biome, steps in biomes.items():
        if not isinstance(steps, dict):
            fail(f"features.biomes[{biome}] must map step -> list")
            continue
        for step, names in steps.items():
            try:
                index = int(step)
            except ValueError:
                fail(f"features.biomes[{biome}]: step {step!r} is not an integer")
                continue
            if not 0 <= index < GENERATION_STEPS:
                fail(f"features.biomes[{biome}]: step {index} outside 0..{GENERATION_STEPS - 1}")
            if not isinstance(names, list):
                fail(f"features.biomes[{biome}][{step}] must be a list")
                continue
            for feature in names:
                # the spec lists bare names; build_bundle adds the bundle prefix
                if not isinstance(feature, str) or not feature:
                    fail(f"features.biomes[{biome}]: feature name must be a string")
                    continue
                if ":" in feature:
                    fail(f"features.biomes[{biome}]: {feature!r} must be a bare name, not namespaced")
                    continue
                if feature not in placed:
                    fail(f"features.biomes[{biome}]: unknown placed feature {feature!r}")

    # cycle detection over feature -> feature references inside configured bodies
    edges: dict[str, set[str]] = {name: set() for name in configured}

    def walk(node, owner: str) -> None:
        if isinstance(node, dict):
            for key, value in node.items():
                if key in ("feature", "features") and isinstance(value, str) and value.startswith(f"{bundle_id}:"):
                    edges[owner].add(value.split(":", 1)[1])
                walk(value, owner)
        elif isinstance(node, list):
            for value in node:
                walk(value, owner)

    for name, body in configured.items():
        walk(body, name)

    state: dict[str, int] = {}

    def visit(node: str, path: list[str]) -> None:
        if state.get(node) == 2:
            return
        if state.get(node) == 1:
            cycle = " -> ".join(path + [node])
            fail(f"features: feature-order cycle detected: {cycle}")
            return
        state[node] = 1
        for nxt in sorted(edges.get(node, ())):
            if nxt in edges:
                visit(nxt, path + [node])
        state[node] = 2

    for name in sorted(configured):
        visit(name, [])


def validate_emitted_biomes(paths) -> None:
    """Every feature id actually shipped in our biome JSONs must be our own.

    This is the rule-3 guard at the artifact level: the spec is allowed to name
    bare ids, but the emitted data/twg_v1/worldgen/biome files must never
    reference minecraft-namespaced features, because that would pull vanilla
    worldgen content into the jar and break the frozen-kernel promise.
    """
    if not os.path.isdir(paths.biome_dir):
        fail(f"missing generated biome directory {paths.biome_dir}")
        return
    for name in sorted(os.listdir(paths.biome_dir)):
        if not name.endswith(".json"):
            continue
        path = os.path.join(paths.biome_dir, name)
        data = json.load(open(path, encoding="utf-8"))
        steps = data.get("features")
        if not isinstance(steps, list) or len(steps) != GENERATION_STEPS:
            fail(f"{name}: features must be {GENERATION_STEPS} steps")
            continue
        for index, step in enumerate(steps):
            for feature in step:
                if not isinstance(feature, str) or not feature.startswith(paths.id + ":"):
                    fail(f"{name}: step {index} references non-own feature {feature!r}")
                    continue
                short = feature.split(":", 1)[1]
                placed_path = os.path.join(paths.placed_dir, short + ".json")
                feature_path = os.path.join(paths.feature_dir, short + ".json")
                if not os.path.exists(placed_path):
                    fail(f"{name}: step {index} references missing placed feature {feature}")
                if not os.path.exists(feature_path):
                    fail(f"{name}: step {index} references missing configured feature {feature}")


def validate_structures(structures: dict, biomes: dict, paths) -> None:
    """Check the structure table against what the game will actually accept.

    A structure table is the one part of a bundle that the validator used to
    treat as opaque JSON: it was loaded, confirmed parseable, and then trusted.
    That is how a `preferred_biomes` value without its `#` reached a live world
    and killed registry loading with

        Unbound values in registry ... biome: [minecraft:stronghold_biased_to]

    The game read the intended tag as a biome id. Everything checked here is a
    rule that failure proved worth checking:

      tag prefix     any field that accepts a tag (preferred_biomes) must start
                     with '#' or the game resolves it as a registry id
      biome ids      every name in a structure's biome list must be a biome this
                     bundle declares, or the structure can never generate
      references     a structure_set must reference a structure in this bundle
      placement      random_spread needs spacing >= separation, or the game
                     throws while building the placement grid
    """
    entries = structures.get("structures")
    sets = structures.get("structure_sets")
    if entries is None and sets is None:
        return  # v1-v3 carry a note instead of a table

    declared = {e["biome"].split(":", 1)[-1] for e in biomes["biomes"]}
    declared_full = {b if ":" in b else f"{paths.id}:{b}" for b in declared}

    for name, body in (entries or {}).items():
        biome_refs = body.get("biomes", [])
        if not biome_refs:
            fail(f"{paths.id}: structure {name} has an empty biome list")
        for ref in biome_refs:
            full = ref if ":" in ref else f"{paths.id}:{ref}"
            if full not in declared_full:
                fail(f"{paths.id}: structure {name} names undeclared biome {ref}")
        for field in ("preferred_biomes",):
            value = body.get(field)
            if value is not None and not value.startswith("#"):
                fail(f"{paths.id}: structure {name}.{field} = {value!r} must start "
                     f"with '#' (a bare id is read as a biome, not a tag)")

    for name, body in (sets or {}).items():
        refs = body.get("structures", [])
        if not refs:
            fail(f"{paths.id}: structure_set {name} is empty")
        for ref in refs:
            target = ref["structure"]
            short = target.split(":", 1)[-1]
            if short not in (entries or {}):
                fail(f"{paths.id}: structure_set {name} references unknown structure {target}")
        placement = body.get("placement", {})
        for field in ("preferred_biomes",):
            value = placement.get(field)
            if value is not None and not value.startswith("#"):
                fail(f"{paths.id}: structure_set {name}.placement.{field} = {value!r} "
                     f"must start with '#' (a bare id is read as a biome, not a tag)")
        if placement.get("type") == "minecraft:random_spread":
            spacing = placement.get("spacing", 0)
            separation = placement.get("separation", 0)
            if separation > spacing:
                fail(f"{paths.id}: structure_set {name} separation {separation} > "
                     f"spacing {spacing}")


def validate_one(paths) -> None:
    """Validate one bundle: spec, emitted data, manifest and rule 3."""
    bundle_dir = paths.out_dir
    world = json.load(open(os.path.join(bundle_dir, "world.json"), encoding="utf-8"))
    noises = json.load(open(os.path.join(bundle_dir, "noise.json"), encoding="utf-8"))["noises"]
    climate = json.load(open(os.path.join(bundle_dir, "climate.json"), encoding="utf-8"))
    terrain = json.load(open(os.path.join(bundle_dir, "terrain.json"), encoding="utf-8"))
    biomes = json.load(open(os.path.join(bundle_dir, "biomes.json"), encoding="utf-8"))
    surface = json.load(open(os.path.join(bundle_dir, "surface.json"), encoding="utf-8"))
    features = json.load(open(os.path.join(bundle_dir, "features.json"), encoding="utf-8"))
    structures = json.load(open(os.path.join(bundle_dir, "structures.json"), encoding="utf-8"))

    print(
        f"validate {paths.id}: {len(noises)} noises, {len(biomes['biomes'])} biomes,"
        f" height {world['height']} (blocks {world['min_y']}..{world['build_top_y']}),"
        f" terrain_max_y {world['terrain_max_y']}, peak_heightmap {world['peak_heightmap']}"
    )

    validate_world(world)

    # climate vars (evaluated in eval_order; must list every var exactly once)
    for section_name, section in (("climate", climate), ("terrain", terrain)):
        order = section.get("eval_order")
        if not isinstance(order, list) or sorted(order) != sorted(section["vars"].keys()) or len(set(order)) != len(order):
            fail(f"{paths.id}: {section_name}.eval_order must list every var exactly once")
            order = list(section["vars"].keys())
    climate_ctx: set[str] = set()
    for name in climate["eval_order"]:
        validate_expr(climate["vars"][name], climate_ctx, f"climate.vars.{name}")
        climate_ctx.add(name)
    # terrain vars may use climate vars + earlier terrain vars + y
    terrain_ctx = set(climate_ctx) | {"y"}
    for name in terrain["eval_order"]:
        validate_expr(terrain["vars"][name], terrain_ctx, f"terrain.vars.{name}")
        terrain_ctx.add(name)
    validate_expr(terrain["density"], terrain_ctx, "terrain.density", allow_y=True)

    refs: set[str] = set()

    def collect(node):
        if isinstance(node, dict):
            if node.get("op") == "noise":
                refs.add(node.get("noise"))
            for v in node.values():
                collect(v)
        elif isinstance(node, list):
            for v in node:
                collect(v)

    collect(climate)
    collect(terrain)
    validate_noise(noises, refs)
    validate_biomes(biomes, surface, paths.id)
    validate_features(features, paths.id)
    validate_structures(structures, biomes, paths)
    validate_emitted_biomes(paths)

    bundle = load_bundle(bundle_dir)
    validate_bundle_files(bundle, paths)

    # spec must be canonical and in sync with the bundle
    expected = build_bundle.build(paths)
    for name, data in expected.items():
        path = os.path.join(bundle_dir, name)
        if not os.path.exists(path):
            fail(f"{paths.id}: missing bundle file {name}")
        elif open(path, "rb").read() != data:
            fail(f"{paths.id}: bundle file {name} is stale; run python3 tools/build_bundle.py")

    # own-namespace biome JSONs must be generated from spec and kept in sync
    expected_biomes = build_bundle.build_biome_files(paths)
    biome_dir = paths.biome_dir
    if not os.path.isdir(biome_dir):
        fail(f"{paths.id}: missing generated biome directory {biome_dir}")
    else:
        for name, data in expected_biomes.items():
            path = os.path.join(biome_dir, name)
            if not os.path.exists(path):
                fail(f"{paths.id}: missing generated biome file {name}")
            elif open(path, "rb").read() != data:
                fail(f"{paths.id}: biome file {name} is stale; run python3 tools/build_bundle.py")
        existing = set(os.listdir(biome_dir))
        for extra in sorted(existing - set(expected_biomes)):
            fail(f"{paths.id}: unexpected generated biome file {extra}")


def main() -> int:
    for bundle_id in build_bundle.bundle_ids():
        paths = build_bundle.Paths(bundle_id)
        if not os.path.isdir(paths.spec_dir):
            fail(f"{bundle_id}: missing spec directory {paths.spec_dir}")
            continue
        if not os.path.isdir(paths.out_dir):
            fail(f"{bundle_id}: missing bundle directory {paths.out_dir}; run python3 tools/build_bundle.py")
            continue
        validate_one(paths)

    # rule 3: the mod jar must never ship minecraft-namespaced worldgen data
    data_root = os.path.join(ROOT, "src", "main", "resources", "data")
    minecraft_dir = os.path.join(data_root, "minecraft")
    if os.path.isdir(minecraft_dir) and os.listdir(minecraft_dir):
        fail("rule 3 violation: src/main/resources/data/minecraft must not contain mod-shipped files")
    if os.path.isdir(data_root):
        for ns in os.listdir(data_root):
            if ns == "minecraft":
                continue
            if ns not in build_bundle.bundle_ids():
                fail(f"data/{ns} is not a declared bundle namespace (see spec/bundles.txt)")
                continue
            for dirpath, _dirs, files in os.walk(os.path.join(data_root, ns)):
                for fn in files:
                    if fn.endswith(".json"):
                        try:
                            json.load(open(os.path.join(dirpath, fn), encoding="utf-8"))
                        except Exception as exc:
                            fail(f"invalid json in {os.path.join(dirpath, fn)}: {exc}")

    if failures:
        print(f"validate_bundle: {len(failures)} failure(s)")
        for f in failures:
            print(" -", f)
        return 1
    total = len(build_bundle.bundle_ids())
    print(f"validate_bundle: OK — {total} bundle(s) validated: {build_bundle.bundle_ids()}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
