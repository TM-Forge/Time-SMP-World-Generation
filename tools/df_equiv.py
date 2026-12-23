#!/usr/bin/env python3
"""
Numeric equivalence checker for density-function trees (data-side closeness
proof for gate G9).

Evaluates the ORIGINAL 1.21.1 tree (Larion repo + vanilla 1.21.1 jar data)
and OUR SHIPPED 26.3 tree at the same sample points with a deterministic
stub noise. If the trees are value-identical (same constants, same operand
semantics, same structure) every sample matches exactly; any migration
mistake (wrong constant, swapped non-commutative operands, dropped node,
wrong cell/gradient fields) shows up as a numeric difference.

Noise values do not need to be Minecraft-correct — they need to be the same
function of (name, x, y, z, scales) on both sides so structure/constant
differences surface.

Usage:
    python3 tools/df_equiv.py                 # all paired files
    python3 tools/df_equiv.py <relpath> ...    # specific files
"""

import json
import math
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OURS = ROOT / "src/main/resources/data"
LARION_ORIG = Path("/tmp/opencode/larion-world-generation/common/src/main/resources/data")
VAN1211 = Path("/tmp/opencode/van1211")            # extracted vanilla 1.21.1 data/minecraft
VAN263 = Path("/tmp/opencode/x/vdata/data/minecraft")

SAMPLE_POINTS = [
    (0, -120, 0), (0, 63, 0), (0, 319, 0), (1950, 250, 632),
    (-4640, 64, 2732), (1024, -64, -1024), (7777, 400, -3333),
    (-1234, -100, 5678), (30000, 0, -30000), (15, 511, 15),
    (-128, -128, -128), (2048, 184, 2048),
]


def pseudo_noise(name, x, y, z):
    """Deterministic stand-in for NormalNoise: same inputs, both sides."""
    h = 1469598103934665603
    for ch in str(name).encode():
        h = (h ^ ch) * 1099511628211 & 0xFFFFFFFFFFFFFFFF
    for v in (x, y, z):
        h = (h ^ int(v * 1000) & 0xFFFFFFFFFFFFFFFF) * 1099511628211 & 0xFFFFFFFFFFFFFFFF
    return ((h % 20001) / 10000.0) - 1.0


class Corpus:
    """Resolves density-function ids for one side (original or shipped)."""

    def __init__(self, roots):
        self.roots = roots
        self.cache = {}

    def load(self, df_id):
        if df_id in self.cache:
            return self.cache[df_id]
        ns, _, path = df_id.partition(":")
        for root in self.roots:
            # two layout styles: namespace-prefixed roots (mod data dirs) and
            # namespace-scoped roots (already .../data/minecraft)
            for base in (root / ns, root):
                f = base / "worldgen" / "density_function" / f"{path}.json"
                if f.is_file():
                    doc = json.loads(f.read_text())
                    self.cache[df_id] = doc
                    return doc
        raise KeyError(f"unresolved density function {df_id} in {self.roots}")


def _ukey(node):
    """Unary child key: 1.21.1 used `argument`, 26.3 uses `input`."""
    return "input" if "input" in node else "argument"


def _lkey(node):
    return "left" if "left" in node else "argument1"


def _rkey(node):
    return "right" if "right" in node else "argument2"


def evaluate(node, corpus, x, y, z):
    if isinstance(node, (int, float)):
        return float(node)
    if isinstance(node, str):
        return evaluate(corpus.load(node), corpus, x, y, z)
    t = node.get("type", "?")
    name = t.split(":")[-1] if ":" in t else t

    def ev(key):
        return evaluate(node[key], corpus, x, y, z)

    # unary / passthrough
    if name in ("cache", "cache_2d", "cache_once", "flat_cache",
                "interpolated", "blend_density", "old_blended_noise"):
        return ev(_ukey(node))
    if name == "abs":
        return abs(ev(_ukey(node)))
    if name == "square":
        v = ev(_ukey(node))
        return v * v
    if name == "cube":
        v = ev(_ukey(node))
        return v * v * v
    if name == "sqrt":
        v = ev(_ukey(node)) if "input" in node else ev("argument")  # larion:sqrt
        return 0.0 if v <= 0.0 else math.sqrt(v)
    if name == "half_negative":
        v = ev(_ukey(node))
        return v * 0.5 if v < 0 else v
    if name == "quarter_negative":
        v = ev(_ukey(node))
        return v * 0.25 if v < 0 else v
    if name == "squeeze":
        v = max(-1.0, min(1.0, ev(_ukey(node))))
        return v * (1.0 - abs(v))
    if name == "sine":
        return math.sin(ev(_ukey(node)))
    if name == "signum":
        v = ev(_ukey(node))
        return 0.0 if v == 0 else (1.0 if v > 0 else -1.0)
    if name in ("larion:x", "x"):
        return float(min(max(x, -30_000_000), 30_000_000))
    if name in ("larion:z", "z"):
        return float(min(max(z, -30_000_000), 30_000_000))

    # binary
    if name in ("add",):
        return ev(_lkey(node)) + ev(_rkey(node))
    if name in ("sub",):
        return ev(_lkey(node)) - ev(_rkey(node))
    if name in ("mul",):
        return ev(_lkey(node)) * ev(_rkey(node))
    if name == "div":
        a = ev(_lkey(node))
        b = ev(_rkey(node))
        return 0.0 if b == 0.0 else a / b
    if name == "min":
        return min(ev(_lkey(node)), ev(_rkey(node)))
    if name == "max":
        return max(ev(_lkey(node)), ev(_rkey(node)))

    # clamps / choices
    if name == "clamp":
        return max(float(node["min"]), min(float(node["max"]), ev(_ukey(node))))
    if name == "range_choice":
        v = ev(_ukey(node))
        lo, hi = float(node["min_inclusive"]), float(node["max_exclusive"])
        branch = "when_in_range" if lo <= v < hi else "when_out_of_range"
        return ev(branch)

    # gradients
    if name in ("gradient", "y_clamped_gradient"):
        if name == "gradient":
            if node.get("axis") != "y":
                raise ValueError("only y gradients expected")
            fc, tc = node["from_coordinate"], node["to_coordinate"]
            fv, tv = float(node["from_value"]), float(node["to_value"])
        else:
            fc, tc = node["from_y"], node["to_y"]
            fv, tv = float(node["from_value"]), float(node["to_value"])
        if y <= fc:
            return fv
        if y >= tc:
            return tv
        return fv + (tv - fv) * (y - fc) / (tc - fc)

    # blending markers: fresh chunks have no blend context on either side
    if name in ("blend_alpha",):
        return 0.0
    if name == "blend_offset":
        return 0.0

    # shifted noise: noise sampled at (x+shiftX, y+shiftY, z+shiftZ)
    if name == "shifted_noise":
        sx = ev("shift_x") if "shift_x" in node else 0.0
        sy = ev("shift_y") if "shift_y" in node else 0.0
        sz = ev("shift_z") if "shift_z" in node else 0.0
        xz = float(node.get("xz_scale", 1.0))
        ys = float(node.get("y_scale", 1.0))
        return pseudo_noise(node["noise"], (x + sx) * xz, (y + sy) * ys,
                            (z + sz) * xz)
    if name in ("shift_a", "shift_b"):
        # axis shift markers; consistent stand-in on both sides
        return pseudo_noise(name, x, y, z)
    if name == "shift":
        # axis-specific shift marker: value irrelevant to equivalence as long
        # as both sides agree; return a stable pseudo value
        return pseudo_noise("shift:" + str(node.get("argument", "")), x, y, z)

    # noise (stub)
    if name == "noise":
        return pseudo_noise(node["noise"], x * float(node.get("xz_scale", 1.0)),
                            y * float(node.get("y_scale", 1.0)),
                            z * float(node.get("xz_scale", 1.0)))

    # spline
    if name == "spline":
        sp = node["spline"]
        coord = evaluate(sp["coordinate"], corpus, x, y, z)
        pts = sp["points"]
        locs = [float(p["location"]) for p in pts]
        if coord <= locs[0]:
            return _spline_value(pts, 0, locs, coord, corpus, x, y, z)
        if coord >= locs[-1]:
            return _spline_value(pts, len(pts) - 1, locs, coord, corpus, x, y, z)
        for i in range(len(locs) - 1):
            if locs[i] <= coord <= locs[i + 1]:
                return _spline_value(pts, i, locs, coord, corpus, x, y, z)
        raise ValueError("unreachable")

    # larion flat domain warp: input at (x + (int)warpX, y, z + (int)warpZ)
    if name == "flat_domain_warp":
        wx = int(ev("warp_x"))
        wz = int(ev("warp_z"))
        return evaluate(node["input"], corpus, x + wx, y, z + wz)

    if name == "find_top_surface":
        raise ValueError("find_top_surface not pairable (26.3-only wrapper)")
    raise ValueError(f"unsupported density function type: {t}")


def _spline_value(pts, i, locs, coord, corpus=None, x=0, y=0, z=0):
    p = pts[i]
    val = p["value"]
    if isinstance(val, dict):
        # nested spline shares the parent coordinate (MC CubicSpline)
        val = evaluate({"type": "spline", "spline": val}, corpus, x, y, z)
    derivative = float(p.get("derivative", 0.0))
    if i == 0 and coord <= locs[0]:
        return float(val)
    if i == len(pts) - 1 and coord >= locs[-1]:
        return float(val)
    h = locs[i + 1] - locs[i]
    t = (coord - locs[i]) / h
    nxt = pts[i + 1]["value"]
    if isinstance(nxt, dict):
        nxt = evaluate({"type": "spline", "spline": nxt}, corpus, x, y, z)
    p0, p1 = float(val), float(nxt)
    d0 = derivative
    d1 = float(pts[i + 1].get("derivative", 0.0))
    t2, t3 = t * t, t * t * t
    return ((2 * t3 - 3 * t2 + 1) * p0 + (t3 - 2 * t2 + t) * h * d0
            + (-2 * t3 + 3 * t2) * p1 + (t3 - t2) * h * d1)


def pairs_to_check(specific):
    """(ship_rel, original_path) pairs.

    Every shipped density function is compared against its true origin:
    larion/* and minecraft/* overrides that exist in the Larion repo pair
    with the Larion original; other minecraft/* files pair with vanilla
    1.21.1; vanilla DFs reachable but not shipped by us are compared
    vanilla-1.21.1 vs vanilla-26.3.
    """
    pairs = []
    seen_ship = set()

    def add(ship_file, orig_path):
        rel = str(ship_file.relative_to(OURS))
        if rel in seen_ship or not orig_path.is_file():
            return
        seen_ship.add(rel)
        pairs.append((rel, orig_path))

    if specific:
        for rel in specific:
            ship = OURS / rel
            orig = LARION_ORIG / rel
            if not orig.is_file():
                orig = VAN1211 / rel
            pairs.append((rel, orig))
        return pairs

    for ship in sorted((OURS / "larion/worldgen/density_function").rglob("*.json")):
        rel = ship.relative_to(OURS)
        add(ship, LARION_ORIG / rel)
    for ship in sorted((OURS / "minecraft/worldgen/density_function").rglob("*.json")):
        rel = ship.relative_to(OURS)
        orig = LARION_ORIG / rel
        if not orig.is_file():
            orig = VAN1211 / rel
        add(ship, orig)

    # reachable vanilla DFs we do NOT ship: compare the two vanilla versions
    reachable = set()

    def collect(node):
        if isinstance(node, str):
            if node.startswith("minecraft:"):
                reachable.add(node.split(":", 1)[1])
        elif isinstance(node, dict):
            for v in node.values():
                collect(v)
        elif isinstance(node, list):
            for v in node:
                collect(v)

    for f in list((OURS / "larion/worldgen/density_function").rglob("*.json")) + \
            list((OURS / "minecraft/worldgen/density_function").rglob("*.json")):
        collect(json.loads(f.read_text()))
    for rid in sorted(reachable):
        rel = f"worldgen/density_function/{rid}.json"
        if (OURS / "minecraft" / rel).is_file():
            continue  # shipped (already paired above)
        if (VAN263 / rel).is_file() and (VAN1211 / rel).is_file():
            pairs.append((str(Path("minecraft") / rel), VAN1211 / rel))
    return pairs


def main() -> int:
    specific = sys.argv[1:]
    orig_corpus = Corpus([LARION_ORIG, VAN1211])
    ship_corpus = Corpus([OURS, VAN263])
    pairs = pairs_to_check(specific)
    failures = []
    checked = 0
    for ship_rel, orig_path in pairs:
        if not orig_path.is_file():
            print(f"NO-ORIG {ship_rel} (expected at {orig_path})")
            continue
        try:
            orig_doc = json.loads(orig_path.read_text())
            ship_file = OURS / ship_rel
            if not ship_file.is_file():
                ship_file = VAN263 / ship_rel.replace("minecraft/", "", 1)
            ship_doc = json.loads(ship_file.read_text())
            if "shift_a" in json.dumps(ship_doc) or "shift_b" in json.dumps(ship_doc):
                pass
        except Exception as e:
            failures.append((ship_rel, f"parse: {e}"))
            continue
        worst = 0.0
        worst_pt = None
        err = None
        for pt in SAMPLE_POINTS:
            try:
                a = evaluate(orig_doc, orig_corpus, *pt)
                b = evaluate(ship_doc, ship_corpus, *pt)
            except Exception as e:
                err = str(e)
                break
            d = abs(a - b)
            if d > worst:
                worst, worst_pt = d, pt
        if err:
            failures.append((ship_rel, f"eval: {err}"))
            print(f"ERROR {ship_rel}: {err}")
            continue
        checked += 1
        if worst > 1e-9:
            failures.append((ship_rel, f"max|Δ|={worst:.6g} at {worst_pt}"))
            print(f"DIFF {ship_rel}: max|Δ|={worst:.6g} at {worst_pt}")
        else:
            print(f"EQUIV {ship_rel}")
    print(f"\nchecked {checked}/{len(pairs)} pairs, "
          f"{len(failures)} difference(s)")
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
