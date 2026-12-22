#!/usr/bin/env python3
"""Reference evaluator for Time WorldGen spec bundles.

Pure-Python mirror of the Java kernel in
src/main/java/studio/timeandtime/worldgen/kernel/. Every noise sample,
density evaluation, biome pick and surface block must agree bit-for-bit
with the Java implementation; golden fixtures are produced here and
checked against the Java kernel in CI.
"""

from __future__ import annotations

import json
import math
import os

MASK = (1 << 64) - 1
TWO64 = 1 << 64

# Gradient tables (must match NoiseSampler.java).
GRAD2 = [
    (1.0, 0.0), (-1.0, 0.0), (0.0, 1.0), (0.0, -1.0),
    (0.7071067811865476, 0.7071067811865476),
    (-0.7071067811865476, 0.7071067811865476),
    (0.7071067811865476, -0.7071067811865476),
    (-0.7071067811865476, -0.7071067811865476),
]

GRAD3 = [
    (1, 1, 0), (-1, 1, 0), (1, -1, 0), (-1, -1, 0),
    (1, 0, 1), (-1, 0, 1), (1, 0, -1), (-1, 0, -1),
    (0, 1, 1), (0, -1, 1), (0, 1, -1), (0, -1, -1),
    (1, 1, 0), (-1, 1, 0), (1, -1, 0), (0, -1, -1),
]


def _u64(v: int) -> int:
    return v & MASK


def _signed(v: int) -> int:
    v &= MASK
    return v - TWO64 if v >= (1 << 63) else v


def splitmix64(z: int) -> int:
    """Matches KernelMath.splitmix64(long) (unsigned 64-bit wrap)."""
    z = _u64(z + 0x9E3779B97F4A7C15)
    z = _u64((z ^ (z >> 30)) * 0xBF58476D1CE4E5B9)
    z = _u64((z ^ (z >> 27)) * 0x94D049BB133111EB)
    return _u64(z ^ (z >> 31))


def fnv1a64(text: str) -> int:
    h = 0xCBF29CE484222325
    for b in text.encode("utf-8"):
        h ^= b
        h = _u64(h * 0x100000001B3)
    return h


def fade(t: float) -> float:
    return t * t * t * (t * (t * 6.0 - 15.0) + 10.0)


def lerp(t: float, a: float, b: float) -> float:
    return a + t * (b - a)


def clamp(v: float, lo: float, hi: float) -> float:
    return lo if v < lo else (hi if v > hi else v)


class Noise:
    """Octave gradient noise. Mirrors NoiseSampler.java."""

    def __init__(self, seed: int, first_octave: int, amplitudes: list[float]):
        self.seed = _u64(seed)
        self.first_octave = first_octave
        self.amplitudes = list(amplitudes)
        # Explicit sequential accumulation (matches Java): Python's builtin
        # sum() uses compensated summation since 3.12, which differs by 1 ulp.
        amp_sum = 0.0
        for a in amplitudes:
            amp_sum += abs(a)
        self.amp_sum = amp_sum if amp_sum != 0.0 else 1.0

    def _hash(self, ix: int, iy: int, iz: int) -> int:
        h = self.seed
        h ^= _u64(_signed(ix) * 0x9E3779B97F4A7C15)
        h ^= _u64(_signed(iy) * 0xC2B2AE3D27D4EB4F)
        h ^= _u64(_signed(iz) * 0x165667B19E3779F9)
        return splitmix64(h)

    def _perlin2(self, x: float, z: float) -> float:
        x0 = math.floor(x)
        z0 = math.floor(z)
        xf = x - x0
        zf = z - z0
        u = fade(xf)
        w = fade(zf)

        def grad(ix: int, iz: int, dx: float, dz: float) -> float:
            g = GRAD2[self._hash(ix, 0, iz) & 7]
            return g[0] * dx + g[1] * dz

        n00 = grad(x0, z0, xf, zf)
        n10 = grad(x0 + 1, z0, xf - 1.0, zf)
        n01 = grad(x0, z0 + 1, xf, zf - 1.0)
        n11 = grad(x0 + 1, z0 + 1, xf - 1.0, zf - 1.0)
        return lerp(w, lerp(u, n00, n10), lerp(u, n01, n11))

    def _perlin3(self, x: float, y: float, z: float) -> float:
        x0 = math.floor(x)
        y0 = math.floor(y)
        z0 = math.floor(z)
        xf = x - x0
        yf = y - y0
        zf = z - z0
        u = fade(xf)
        v = fade(yf)
        w = fade(zf)

        def grad(ix: int, iy: int, iz: int, dx: float, dy: float, dz: float) -> float:
            g = GRAD3[self._hash(ix, iy, iz) & 15]
            return g[0] * dx + g[1] * dy + g[2] * dz

        n000 = grad(x0, y0, z0, xf, yf, zf)
        n100 = grad(x0 + 1, y0, z0, xf - 1.0, yf, zf)
        n010 = grad(x0, y0 + 1, z0, xf, yf - 1.0, zf)
        n110 = grad(x0 + 1, y0 + 1, z0, xf - 1.0, yf - 1.0, zf)
        n001 = grad(x0, y0, z0 + 1, xf, yf, zf - 1.0)
        n101 = grad(x0 + 1, y0, z0 + 1, xf - 1.0, yf, zf - 1.0)
        n011 = grad(x0, y0 + 1, z0 + 1, xf, yf - 1.0, zf - 1.0)
        n111 = grad(x0 + 1, y0 + 1, z0 + 1, xf - 1.0, yf - 1.0, zf - 1.0)
        nx00 = lerp(u, n000, n100)
        nx10 = lerp(u, n010, n110)
        nx01 = lerp(u, n001, n101)
        nx11 = lerp(u, n011, n111)
        nxy0 = lerp(v, nx00, nx10)
        nxy1 = lerp(v, nx01, nx11)
        return lerp(w, nxy0, nxy1)

    def sample2(self, x: float, z: float) -> float:
        total = 0.0
        for i, amp in enumerate(self.amplitudes):
            if amp == 0.0:
                continue
            freq = 2.0 ** (self.first_octave + i)
            total += amp * self._perlin2(x * freq, z * freq)
        return total / self.amp_sum

    def sample3(self, x: float, y: float, z: float) -> float:
        total = 0.0
        for i, amp in enumerate(self.amplitudes):
            if amp == 0.0:
                continue
            freq = 2.0 ** (self.first_octave + i)
            total += amp * self._perlin3(x * freq, y * freq, z * freq)
        return total / self.amp_sum


# --- M21: vertical biome bands ----------------------------------------------
# A biome table that only knows climate cannot tell a meadow from the roof of a
# cavern. Vanilla solves this with a separate noise biome source for caves; we
# keep one table and give each entry an optional `band`, then split the pick on
# absolute Y. The thresholds are the plan's: surface from sea level up, the
# shallow cave family just under it, and the deep family below -32.
BAND_SURFACE = 0
BAND_UNDERGROUND = 1
BAND_DEEP = 2
BAND_NAMES = ("surface", "underground", "deep")
UNDERGROUND_TOP_Y = -32.0


class Spec:
    """Loaded spec/v1 directory."""

    def __init__(self, spec_dir: str):
        def load(name: str):
            with open(os.path.join(spec_dir, name), "r", encoding="utf-8") as fh:
                return json.load(fh)

        self.world = load("world.json")
        self.noises = load("noise.json")["noises"]
        self.climate = load("climate.json")
        self.terrain = load("terrain.json")
        self.biomes = load("biomes.json")
        self.surface = load("surface.json")
        self.features = load("features.json")
        self.structures = load("structures.json")

    def world_noises(self, seed: int) -> dict[str, Noise]:
        out = {}
        for nid, n in self.noises.items():
            nseed = splitmix64(_u64(seed) ^ fnv1a64(nid))
            out[nid] = Noise(nseed, int(n["first_octave"]), n["amplitudes"])
        return out


class Evaluator:
    """Column evaluator: climate vars, terrain height, density, biome, surface."""

    def __init__(self, spec: Spec, seed: int):
        self.spec = spec
        self.seed = seed
        self.noises = spec.world_noises(seed)
        self.sea_level = spec.world["sea_level"]
        self.terrain_max_y = spec.world["terrain_max_y"]
        # Band index built once: the pick runs per column and the table is
        # scanned in full, so grouping by band here keeps the inner loop to a
        # list iteration with no per-entry `band` lookup.
        banded: list[list[dict]] = [[] for _ in BAND_NAMES]
        for entry in spec.biomes["biomes"]:
            banded[self._band_index(entry.get("band", "surface"))].append(entry)
        self._band_entries = banded

    @staticmethod
    def _band_index(name: str) -> int:
        try:
            return BAND_NAMES.index(name)
        except ValueError:
            raise ValueError(f"unknown biome band {name!r}; expected one of {BAND_NAMES}") from None

    # --- expression language -------------------------------------------
    def eval(self, node, ctx: dict, x: float, y: float, z: float) -> float:
        if isinstance(node, (int, float)):
            return float(node)
        op = node["op"]
        if op == "const":
            return float(node["value"])
        if op == "var":
            return ctx[node["name"]]
        if op == "y":
            return y
        if op == "x":
            return x
        if op == "z":
            return z
        if op == "noise":
            noise = self.noises[node["noise"]]
            xs = node.get("xz_scale", 1.0)
            ys = node.get("y_scale", 0.0)
            ox = node.get("offset_x", 0.0)
            oz = node.get("offset_z", 0.0)
            # Optional coordinate expressions: when present they warp the sampled
            # position (domain warp). Mirrors KernelEvaluator's noise case.
            sx = self.eval(node["x"], ctx, x, y, z) if "x" in node else x
            sz = self.eval(node["z"], ctx, x, y, z) if "z" in node else z
            if ys == 0.0:
                return noise.sample2(sx * xs + ox, sz * xs + oz)
            return noise.sample3(sx * xs + ox, y * ys, sz * xs + oz)
        if op == "add":
            return self.eval(node["a"], ctx, x, y, z) + self.eval(node["b"], ctx, x, y, z)
        if op == "sub":
            return self.eval(node["a"], ctx, x, y, z) - self.eval(node["b"], ctx, x, y, z)
        if op == "mul":
            return self.eval(node["a"], ctx, x, y, z) * self.eval(node["b"], ctx, x, y, z)
        if op == "min":
            return min(self.eval(node["a"], ctx, x, y, z), self.eval(node["b"], ctx, x, y, z))
        if op == "max":
            return max(self.eval(node["a"], ctx, x, y, z), self.eval(node["b"], ctx, x, y, z))
        if op == "abs":
            return abs(self.eval(node["a"], ctx, x, y, z))
        if op == "neg":
            return -self.eval(node["a"], ctx, x, y, z)
        if op == "clamp":
            v = self.eval(node["a"], ctx, x, y, z)
            return clamp(v, float(node["min"]), float(node["max"]))
        if op == "mix":
            a = self.eval(node["a"], ctx, x, y, z)
            b = self.eval(node["b"], ctx, x, y, z)
            t = clamp(self.eval(node["t"], ctx, x, y, z), 0.0, 1.0)
            return a + (b - a) * t
        if op == "derivative":
            # M26: finite-difference slope, the "realism" derivative trick. The
            # pack derives original_x/original_z and a divergence per column and
            # drives its slope classes from them (PLAN-jjthunder-100.md 6.2).
            # Central difference keeps the op symmetric; `eps` is a block, so a
            # spec can choose the scale a landform should be read at.
            a = node["a"]
            eps = float(node.get("eps", 1.0))
            axis = node.get("axis", "x")
            if axis == "x":
                return (self.eval(a, ctx, x + eps, y, z)
                        - self.eval(a, ctx, x - eps, y, z)) / (2.0 * eps)
            if axis == "z":
                return (self.eval(a, ctx, x, y, z + eps)
                        - self.eval(a, ctx, x, y, z - eps)) / (2.0 * eps)
            raise ValueError(f"derivative axis must be 'x' or 'z', got {axis!r}")
        if op == "divergence":
            # M26: the Laplacian, d2/dx2 + d2/dz2, which is what the pack calls
            # `divergence`. Positive where the field curves down (ridge crests),
            # negative in hollows, so a spline on it can pick ridge vs valley.
            a = node["a"]
            eps = float(node.get("eps", 1.0))
            inv = 1.0 / (eps * eps)
            here = self.eval(a, ctx, x, y, z)
            dxx = (self.eval(a, ctx, x + eps, y, z)
                   - 2.0 * here
                   + self.eval(a, ctx, x - eps, y, z)) * inv
            dzz = (self.eval(a, ctx, x, y, z + eps)
                   - 2.0 * here
                   + self.eval(a, ctx, x, y, z - eps)) * inv
            return dxx + dzz
        if op == "spline":
            inp = self.eval(node["input"], ctx, x, y, z)
            pts = node["points"]
            if inp <= pts[0]["at"]:
                return float(self._value(pts[0]["value"], ctx, x, y, z))
            last = pts[-1]
            if inp >= last["at"]:
                return float(self._value(last["value"], ctx, x, y, z))
            for i in range(len(pts) - 1):
                p0 = pts[i]
                p1 = pts[i + 1]
                if inp <= p1["at"]:
                    t = (inp - p0["at"]) / (p1["at"] - p0["at"])
                    v0 = float(self._value(p0["value"], ctx, x, y, z))
                    v1 = float(self._value(p1["value"], ctx, x, y, z))
                    return v0 + t * (v1 - v0)
            return float(self._value(last["value"], ctx, x, y, z))
        raise ValueError(f"unknown op {op}")

    def _value(self, v, ctx, x, y, z):
        if isinstance(v, (int, float)):
            return float(v)
        return self.eval(v, ctx, x, y, z)

    # --- column evaluation ----------------------------------------------
    def column(self, x: float, z: float) -> dict:
        ctx: dict[str, float] = {}
        for name in self.spec.climate["eval_order"]:
            ctx[name] = self.eval(self.spec.climate["vars"][name], ctx, x, 0.0, z)
        ctx["y"] = 0.0
        for name in self.spec.terrain["eval_order"]:
            ctx[name] = self.eval(self.spec.terrain["vars"][name], ctx, x, 0.0, z)
        biome = self.pick_biome(ctx)
        ctx["biome"] = 0.0
        top = int(math.floor(ctx["height"]))
        top = max(-64, min(self.terrain_max_y, top))
        return {"ctx": ctx, "x": x, "z": z, "height": top, "biome": biome}

    def _with_y(self, ctx: dict, y: float) -> dict:
        out = dict(ctx)
        out["_y"] = y
        return out

    def biome_at(self, x: float, z: float, y: float) -> str:
        """Biome at absolute Y without building a full column (M21).

        Used by `biome_coverage --depth` and by the parity tests: the surface
        biome is `column(x, z)["biome"]` (picked at y=0), so this must return
        that same id for `y >= 0` and only diverge underground.
        """
        ctx: dict[str, float] = {}
        for name in self.spec.climate["eval_order"]:
            ctx[name] = self.eval(self.spec.climate["vars"][name], ctx, x, 0.0, z)
        return self.pick_biome(ctx, y)

    def pick_biome(self, ctx: dict, y: float = 0.0) -> str:
        """Biome at (ctx, y), split into vertical bands (M21).

        Climate alone cannot say whether a column is a mountain meadow or the
        roof of a cavern, so `deep_dark` used to win 4% of the *surface*: its
        climate anchor is a perfectly ordinary spot on the map. Each entry may
        therefore declare `"band": "surface" | "underground" | "deep"`
        (default surface), and the band is chosen from absolute Y:

            y >= 0          surface family
            -32 <= y < 0    underground family
            y < -32         underground + deep families

        The surface row is exactly the v1..v6 pick, so bundles whose table has
        no band keys behave bit-for-bit as before.
        """
        bands = self._bands_for_y(y)
        best = None
        best_d = float("inf")
        # M25: depth is the sixth climate parameter, exactly like vanilla's
        # multi_noise (temperature, humidity, continentalness, erosion, depth,
        # weirdness). The reference pack selects its underground family with
        # `weirdness = -1.5` *and* `depth` (PLAN-jjthunder-100.md §4.1), where
        # depth runs 0.02..1 for `underground` and the shallow caves and 1..2 for
        # `underground_deep`/`deep_dark`. We derive it from absolute Y with the
        # same two-band split the pack uses, so the two agree by construction:
        #
        #     y >= 0   depth 0        (surface)
        #     y = -32  depth 1        (band boundary, UNDERGROUND_TOP_Y)
        #     y <= -64 depth 2
        #
        # Bundles v1..v7 declare no `depth` on any entry, so every anchor is 0.0
        # and the extra term is the same constant for all of them: their ranking
        # is unchanged, which is why this cannot disturb a released world.
        depth = 0.0 if y >= 0.0 else min(2.0, -y / 32.0)
        for entry in self._cue(bands):
            p = entry["parameters"]
            d = 0.0
            for i, key in enumerate(("temperature", "humidity", "continentalness", "erosion", "ridges")):
                diff = ctx.get(key, 0.0) - float(p[key])
                d += diff * diff
            diff = depth - float(p.get("depth", 0.0))
            d += diff * diff
            d -= float(entry.get("offset", 0.0))
            if d < best_d:
                best_d = d
                best = entry["biome"]
        return best

    def _bands_for_y(self, y: float) -> tuple[int, ...]:
        if y >= 0.0:
            return (BAND_SURFACE,)
        if y >= UNDERGROUND_TOP_Y:
            return (BAND_UNDERGROUND,)
        return (BAND_UNDERGROUND, BAND_DEEP)

    def _cue(self, bands: tuple[int, ...]) -> list[dict]:
        """Entries in the requested bands, surface fallback when there are none.

        The fallback is what keeps old bundles honest: v1..v6 declare no
        underground biome, and a world without one must keep picking its
        surface biome rather than return `None` deep underground.
        """
        out: list[dict] = []
        for band in bands:
            out.extend(self._band_entries[band])
        if not out:
            out = self._band_entries[BAND_SURFACE]
        return out

    def density(self, x: float, y: float, z: float, ctx: dict) -> float:
        return self.eval(self.spec.terrain["density"], ctx, x, y, z)

    def surface_block(self, col: dict, y: int, depth: int) -> str | None:
        """Returns block id for (x,y,z) at `depth` blocks below the top, or None for default stone."""
        return surface_rule(self.spec, col, y, depth, self)

    def step_below_cliff(self, col: dict, min_step: int) -> bool:
        """True when a 1-block neighbour's top differs from this column's by >= min_step.

        The neighbours are probed on the *same* evaluator, so a height here and a
        height one block away come from one set of noise samples each -- this is
        the exact predicate `KernelEvaluator.isCliff` mirrors. Sampling at a
        coarser radius would answer a different question: v7's height field moves
        several blocks per block on a wall and almost nothing on a shoulder.
        """
        x = col["x"]
        z = col["z"]
        h = col["height"]
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            if abs(self.column(x + dx, z + dz)["height"] - h) >= min_step:
                return True
        return False


def surface_rule(spec: Spec, col: dict, y: int, depth: int, ev=None) -> str | None:
    rules = spec.surface
    biome = col["biome"]
    sea = spec.world["sea_level"]
    top = col["height"]
    short = biome.split(":", 1)[1] if ":" in biome else biome

    # M28: when the spec carries the ordered step list, walk it. Before M28 the
    # order lived in this function; now it lives in the data, and the shipped
    # kernel walks the same list (KernelEvaluator.surfaceProfile), so the gates
    # and the jar cannot drift.
    steps = rules.get("surface_rules")
    if steps:
        top_block = None
        filler_block = None
        snow_top = None
        filler_depth = int(rules["default"]["depth"])
        for step in steps:
            kind = step.get("kind")
            if kind == "underwater":
                if top < sea - 1 and depth < int(step.get("depth", 3)):
                    under = rules.get("underwater", {})
                    band = "shallow" if top >= sea - int(step.get("shallow_below_sea", 6)) else "deep"
                    return under.get(band, "minecraft:gravel")
            elif kind == "biome_set":
                if short in step.get("biomes", ()):
                    blocks = step["blocks"][short]
                    top_block, filler_block = blocks["top"], blocks["filler"]
            elif kind == "by_biome":
                b = (rules.get("by_biome", {}).get(short)
                     or rules.get("by_biome", {}).get(biome)
                     or rules["default"])
                top_block, filler_block = b["top"], b["filler"]
                snow_top = b.get("top_snow")
            elif kind == "above_y":
                limit = int(rules.get(step["field"], 1 << 31))
                if top >= limit:
                    if step.get("use_top_snow"):
                        if depth == 0 and snow_top is not None:
                            return snow_top
                    elif "top" in step:
                        # Rock replaces soil whatever the biome asked for.
                        top_block, filler_block = step["top"], step["filler"]
            elif kind == "cliff":
                cliff = rules.get(step.get("field", "cliff"))
                # Altitude cannot express steepness: this gate makes a wall read
                # as rock while the shoulder next to it keeps its soil.
                if (cliff and top >= sea and ev is not None
                        and ev.step_below_cliff(col, int(cliff["min_step"]))):
                    top_block, filler_block = cliff["top"], cliff["filler"]
            elif kind == "filler_depth":
                filler_depth = int(rules[step.get("field", "default")]["depth"])
        if top_block is None:
            top_block, filler_block = rules["default"]["top"], rules["default"]["filler"]
        if depth == 0:
            return top_block
        if depth < filler_depth:
            return filler_block
        return None

    if top < sea - 1 and depth <= 2:
        under = rules.get("underwater", {})
        return under.get("shallow" if top >= sea - 6 else "deep", "minecraft:gravel")
    b = rules.get("by_biome", {}).get(short) or rules.get("by_biome", {}).get(biome) or rules["default"]
    top_block, filler_block = b["top"], b["filler"]
    stone = int(rules.get("stone_above_y", 1 << 31))
    if top >= stone:
        # Above the treeline rock replaces soil whatever the biome asked for.
        # Applied before the snow test so one rule covers every biome on the
        # mountain; mirrors KernelEvaluator.surfaceProfile exactly.
        top_block, filler_block = "minecraft:stone", "minecraft:stone"
    cliff = rules.get("cliff")
    # Altitude cannot express steepness: this gate is what makes a wall read as
    # rock while the shoulder next to it keeps its soil. Checked after the biome
    # and treeline rules, before snow, so a snowy cliff still caps white.
    if cliff and top >= sea and ev is not None and ev.step_below_cliff(col, int(cliff["min_step"])):
        top_block, filler_block = cliff["top"], cliff["filler"]
    snow = int(rules.get("snow_above_y", 999999))
    if top >= snow and depth == 0:
        return b.get("top_snow", top_block)
    if depth == 0:
        return top_block
    if depth < int(rules["default"]["depth"]):
        return filler_block
    return None


def load_spec(spec_dir: str) -> Spec:
    return Spec(spec_dir)
