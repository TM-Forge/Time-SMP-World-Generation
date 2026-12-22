#!/usr/bin/env python3
"""Generate spec/v7: Larion climate bands, erosion zones, domain warp (M16).

Why a new bundle again
----------------------
A world is pinned to a bundle *and its manifest hash* (fail-closed), so no byte
of spec/v6 may change under the live world. v7 is the JJThunder/Larion/fantasy
pass described in PLAN-jjthunder-style.md; this generator only does **M16, the
climate fields**. The terrain stack, the biome anchors, the surface rules and
the feature/structure tables are carried over from v6 untouched and are rebuilt
by the later milestones (M17 peak, M18 anchors, M19 rivers, M21 biomes).

What M16 changes (and only this)
--------------------------------
v6's three layout fields were six independent 2D noises, each `noise * k`
clamped: every parameter wandered the same way, so the map had no large-scale
structure -- no climate bands, no erosion provinces, no wide oceans. v7 gives
each field the shape the plan asks for:

* **temperature = a band along z** (Larion). The band is a *gradient in z*, so
  travelling far north/south changes climate monotonically while east/west does
  not. A 2D jitter term (warped by the same displacement) keeps every latitude
  from being a straight stripe. See `BAND_K` for why this is a gradient rather
  than a 1D noise: a noise wanders, and its correlation with z over any given
  window is a coin flip -- measured 0.40 at best, where the gate needs 0.5.
* **erosion = zones** (Larion). A low-frequency field decides province and a
  steep spline sharpens its shoulders, so flat land and steep land meet along a
  visible edge instead of fading over thousands of blocks. This is the field
  that drives JJThunder's slope classes, so its borders are meant to be abrupt.
* **continentalness = landmass + coast detail** (Larion's wide oceans). A
  low-frequency land/sea field passes through a steep curve -- wide saturated
  ocean, wide saturated interior -- and a higher-frequency term of the *same*
  noise wobbles the threshold, which is what gives fractal coastlines and
  islands of different sizes instead of a smooth blob.
* **domain warp**: one displacement field, computed once as `warp_x`/`warp_z`
  and referenced by name, shifts the *sample position* of the three fields
  above. That is the M15 feature this milestone exists to use: continents,
  climate bands and erosion provinces snake across the map instead of following
  the noise lattice.

The warp costs two extra noise samples per column because it is shared: the
three warped fields read the same two variables.

Contract that must survive M16
------------------------------
* `world.json` is **not** touched: still `-64/2096`, `terrain_max_y 2031`,
  `peak_heightmap 2032`. M17 moves the peak; M16 must not.
* `terrain.json` is copied verbatim, so the peak/river/surface gates keep
  measuring the same expressions -- they just see new climate input.
* 53/53 vanilla biomes stay reachable (`biome_coverage.py --require 53`).
  Anchors are still v6's, so this is a real constraint: a field shape that
  starves an anchor shows up here, not in a later milestone.
* Frozen bundles v1..v6 are byte-identical afterwards.

Run:  python3 tools/gen_v7_spec.py && python3 tools/build_bundle.py
"""

from __future__ import annotations

import json
import os
import shutil

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "spec", "v6")
DST = os.path.join(ROOT, "spec", "v7")
BUNDLE = "twg_v7"
PREVIOUS = "twg_v6"

# --------------------------------------------------------------------------
# tuning knobs -- measured values, not guesses: `tools/test_v7_climate.py`
# reports the distribution of every field and the two pearson gates, so these
# numbers are adjusted against that output rather than by eye.
# --------------------------------------------------------------------------
WARP_SCALE = 0.022        # noise xz_scale for the displacement field
WARP_AMPLITUDE = 6000.0   # blocks; raw noise is ~+/-0.3 so this is ~+/-1800

# The temperature band is a *gradient in z*, not a noise: a noise in z wanders
# up and down, so over a +-16384 window its correlation with z is whatever
# phase the window happened to catch (measured: 0.40 at best, and adding gain
# only saturates the clamp and stalls). A linear term plus jitter is what makes
# |pearson(t, z)| >= 0.5 hold for a mathematical reason rather than a lucky
# sample. Jitter is deliberately large enough that the band edges snake -- a
# straight stripe would read as a coordinate table, not a climate.
BAND_K = 0.80 / 16384.0  # full-scale swing of +-0.80 across the +-16384 window
JITTER_GAIN = 0.70        # 2D wobble on top of the gradient

LAND_SCALE = 0.11         # landmass wavelength (~4.6k blocks per cell)
# Coastline raggedness is a *frequency* problem, not an amplitude problem.
# `dist_check` counts a column as coast edge when a neighbour 16 blocks away
# flips land/sea, so the edge share is ~(coastline length x 32) / area: what
# matters is how often the shore changes direction, not how far it wanders.
#
# Scale is the lever because the land term that dominates `continentalness` has
# a 4.6k-block wavelength, so a sub-kilometre coast term added to it is what
# supplies the short-wave detail. Gain alone cannot get there: gain 8.0 at
# scale 0.90 reached only 7.83% while pushing the sub-sea share from 33.0% to
# 36.5% -- it drowns land instead of denting the shore.
#
# But the coast term also feeds `massif = spline(continentalness)`, so amplitude
# is not free: at gain 4.2 it pushed p90 from 1026 to 1082 and the sub-sea
# share to 26.24%, both outside the distribution gates. The joint sweep
# (tools sweep over gain x scale x peak_shape, gate grid +-16384 step 192)
# settled the pair at:
#
#   gain  scale | coast(est) p90  <0    note
#   0.55  0.40  |   5.9%      1026  21.4%  M21 value -- shore half as ragged as v6
#   4.20  3.00  |  19.0%      1082  26.2%  coast 2.39x v6, but p90/<0 fail
#   3.40  2.60  |  ~14%        746  24.7%  chosen: all 7 distribution gates pass
#
# coast gate needs >= 1.5x v6 (7.94% -> 11.9%); 3.40/2.60 estimates ~1.8x.
COAST_SCALE = 2.6         # coastline wobble, sampled from the same noise
COAST_GAIN = 3.4

# M22: `peak_shape` reshaped so the mid-massif band stops reading as highland.
#
# v7's p90 was 1026 against a 400..800 target while p50/p99/max/percentiles
# all passed -- the mass was piled in the middle, not at either end. Scaling
# `peak_shape` down uniformly was tried first and rejected on measurement: the
# summit column itself sits in the `massif >= 0.9` band, so any uniform factor
# takes the peak with it (k=0.7 -> max 1755, >=1900 0.000%, both gates dead).
#
# The fix has to be a reshape: hold the curve down through the band that owns
# the 90th percentile (massif ~0.98), then climb hard to exactly 1.0 at
# massif 1.0 so `relief` still reaches 1.0 where ridge_sharp and erosion_relief
# are also at their maximum and the summit keeps hitting `terrain_max_y`.
#
# Depth is set jointly with COAST_GAIN/COAST_SCALE (see above): the coast term
# raises p90 through the same massif spline, so a shape tuned against the old
# coast undershoots once the shore gets its frequency back. Final values come
# from the joint sweep on the gate grid (+-16384 step 192, 29,241 columns,
# seed 128619690740335707):
#
#   coast      shape | p50  p90  p99  max  >=1900  >=1500   <0  gates
#   4.2/3.0    B     |  79 1082 1708 2000  0.410%  2.090% 26.2%  3 fail
#   3.4/2.6    B     |  79  861 1655 2000  0.352%  1.686% 24.7%  p90
#   3.4/2.6    D     |  79  746 1647 2000  0.345%  1.665% 24.7%  all pass
#
# All 7 distribution gates hold with margin: p90 746 (ceiling 800), p99 1647
# (1300..1700), <0 24.7% (ceiling 25), >=1900 0.345% (0.02..0.5), and max
# still lands on 2000 because the curve ends at exactly (1.0, 1.0).
PEAK_SHAPE_V7 = [
    (0.0, 0.0), (0.15, 0.02), (0.35, 0.06), (0.55, 0.14),
    (0.74, 0.26), (0.88, 0.40), (0.96, 0.58), (0.99, 0.82), (1.0, 1.0),
]

# A curve only sharpens a threshold if its breakpoints sit inside the signal's
# actual range, and a raw octave-summed noise spans roughly +/-0.25 (measured
# sd 0.096). The first draft put the knees at +/-0.30 on the raw signal, so the
# curve never saturated anywhere: `cont_base >= 155` -- the input a summit needs
# -- fell from v6's 2.47% to 0.53%, and the tallest column in the peak scan
# dropped from 2031 to 2005. `LAND_GAIN` scales the signal into the curve's
# range first; the knees are then expressed in scaled units.
LAND_GAIN = 2.4
# Asymmetric on purpose. The ocean side climbs steeply from the knee so a wide
# band of the map is decisively sea (measured 25% at cont <= -0.45, against
# v6's 17.6% -- the plan's "wide oceans"); the land side reaches the plateau
# that `cont_base = 160` needs only in the far tail, which is what keeps summits
# rare instead of carpeting the map.
LAND_CURVE = [
    (-1.0, -1.0), (-0.40, -1.0), (-0.20, -0.45), (-0.08, -0.18),
    (0.0, 0.0), (0.12, 0.16), (0.28, 0.45),
    (0.47, 0.958), (0.58, 1.0), (1.0, 1.0),
]

# Erosion provinces. ZONE_SCALE was 0.13 (~4.6k blocks): provinces that big
# produce only one or two `-1` blobs in the peak-scan window, and a summit
# needs `erosion_relief = 1` *and* high continentalness in the same column, so
# the two blobs almost never overlapped (0.07% of candidate columns against
# v6's 1.84%, and no column reached the ceiling at all). At 0.22 the provinces
# are still visibly large (~2.9k blocks) but numerous enough to overlap.
ZONE_SCALE = 0.22
EDGE_SCALE = 0.55         # border softness
ZONE_GAIN = 2.6
EDGE_GAIN = 1.10
# Sharp shoulders: the plan's "ขอบเขตคม" -- flat land and steep land meet
# along a visible edge instead of fading over thousands of blocks. Measured
# split: 20% at erosion <= -0.75, 35% at >= 0.35, 30% in between.
ZONE_CURVE = [
    (-1.0, -1.0), (-0.35, -1.0), (-0.19, -0.55),
    (0.0, 0.0), (0.19, 0.55), (0.35, 1.0), (1.0, 1.0),
]


# --------------------------------------------------------------------------
# expression builders -- see gen_v6_spec.py for why these exist: terrain.json
# and climate.json are nested JSON, and writing them by hand is how the density
# term once got a carve it could not beat.
# --------------------------------------------------------------------------
def V(name: str) -> dict:
    return {"op": "var", "name": name}


def X() -> dict:
    """The column's X coordinate (M15 op)."""
    return {"op": "x"}


def Z() -> dict:
    """The column's Z coordinate (M15 op)."""
    return {"op": "z"}


def Y() -> dict:
    """The block Y being evaluated. This is `{"op":"y"}`, *not* a var lookup."""
    return {"op": "y"}


def N(name: str, xz: float, y: float = 0.0) -> dict:
    return {"op": "noise", "noise": name, "xz_scale": xz, "y_scale": y}


def NW(name: str, xz: float, ox: float = 0.0, oz: float = 0.0,
       warp: bool = True) -> dict:
    """A noise node, optionally displaced by the shared domain warp.

    `warp=False` is for the warp field itself, which must not displace its own
    input.
    """
    node: dict = {"op": "noise", "noise": name, "xz_scale": xz}
    if ox:
        node["offset_x"] = ox
    if oz:
        node["offset_z"] = oz
    if warp:
        node["x"] = ADD(X(), V("warp_x"))
        node["z"] = ADD(Z(), V("warp_z"))
    return node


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
# climate
# --------------------------------------------------------------------------
def build_climate() -> dict:
    # Shared displacement, computed first and referenced by name so three
    # warped fields cost two noise samples, not six.
    warp_x = MUL(NW("warp", WARP_SCALE, warp=False), WARP_AMPLITUDE)
    warp_z = MUL(NW("warp", WARP_SCALE, oz=77777.0, warp=False), WARP_AMPLITUDE)

    # Temperature: a latitude gradient along z plus a warped 2D jitter, so the
    # bands run east/west and their edges wobble. No pin_x trick here -- see
    # BAND_K for why the band is a gradient rather than a 1D noise.
    band = MUL(Z(), BAND_K)
    jitter = MUL(NW("temperature", 0.28), JITTER_GAIN)
    temperature = CLAMP(ADD(band, jitter), -1.0, 1.0)

    # Humidity / ridges / weirdness: v6 verbatim. M16 reworks three fields,
    # not six; moving these too would make an anchor starvation undiagnosable.
    humidity = CLAMP(MUL(N("humidity", 0.32), 4.0), -1.0, 1.0)
    ridges = CLAMP(MUL(N("ridge", 0.75), 4.6), -1.0, 1.0)
    weirdness = CLAMP(MUL(N("weird", 1.1), 3.2), -1.0, 1.0)

    # Landmass: a steep curve so most of the map is decisively ocean or
    # decisively interior, plus a higher-frequency term from the same noise
    # that wobbles the threshold into fractal coast and islands. LAND_GAIN
    # comes first -- see the constant for why the curve has to be fed a
    # scaled signal rather than the raw noise.
    land = MUL(NW("continent", LAND_SCALE), LAND_GAIN)
    coast = MUL(NW("continent", COAST_SCALE, oz=31337.0), COAST_GAIN)
    continentalness = CLAMP(ADD(SP(land, LAND_CURVE), coast), -1.0, 1.0)

    # Erosion provinces: a scaled low-frequency signal decides the province, a
    # steep spline sharpens the shoulders, a higher-frequency term keeps the
    # border from being a line.
    zone = MUL(NW("erosion", ZONE_SCALE), ZONE_GAIN)
    edge = MUL(NW("erosion", EDGE_SCALE, oz=9091.0), EDGE_GAIN)
    erosion = CLAMP(ADD(SP(zone, ZONE_CURVE), edge), -1.0, 1.0)

    eval_order = [
        "warp_x", "warp_z", "temperature", "humidity",
        "continentalness", "erosion", "ridges", "weirdness",
    ]
    vars_ = {
        "warp_x": warp_x,
        "warp_z": warp_z,
        "temperature": temperature,
        "humidity": humidity,
        "continentalness": continentalness,
        "erosion": erosion,
        "ridges": ridges,
        "weirdness": weirdness,
    }
    missing = [k for k in eval_order if k not in vars_]
    if missing:
        raise SystemExit(f"climate eval_order names unknown vars: {missing}")
    return {"eval_order": eval_order, "vars": vars_}


def build_noises(noises: dict) -> dict:
    """One new 2D noise: the domain-warp displacement field."""
    out = dict(noises)
    out["warp"] = {"amplitudes": [1.0, 0.5, 0.25], "first_octave": -9}
    return out


# --------------------------------------------------------------------------
# terrain (M17) -- JJThunder peak sizing
# --------------------------------------------------------------------------
# The summit is `cont_base 160 + uplift 24 + relief * GAIN`, and `relief` reaches
# exactly 1.0 where massif, ridge_sharp and erosion_relief are all at their
# maximum. v6 sized GAIN to land that on 2031 because 2031 was its ceiling.
#
# v7 keeps the ceiling (the world is still -64/2096, buildable to 2031) but puts
# the *terrain* peak at 2000: that is the vanilla relationship -- a dimension
# 384 tall whose mountains top out near 320 -- and it is what makes a summit
# read as rare rather than as a plateau clipping at a wall. Sizing follows from
# the same arithmetic: (2000 - 184) / 1.0 = 1816.
TERRAIN_PEAK_Y = 2000
GAIN = float(TERRAIN_PEAK_Y - 184)


# --------------------------------------------------------------------------
# biome anchors (M18) -- who owns the hot, dry, high ground
# --------------------------------------------------------------------------
# `pickBiome` assigns each column to its nearest anchor in the 5D climate box,
# so the anchors *are* the biome map. v6's table had two problems that only
# showed up once v7's terrain got taller and v7's climate got bands:
#
# * the driest hot anchors (`badlands`, `ash_flats`) sat at continentalness
#   0.35-0.40, i.e. squarely on the slope where v7 ground climbs -- measured,
#   313 of their columns stood above 200 and p99 was 1335. Badlands on a
#   mountainside is nonsense; the slope class has to own the slope.
# * nothing owned the *high* hot-dry corner. `stony_peaks` does own high, but
#   its temperature is cool, so a hot high column fell through to badlands.
#
# The fix is a deliberate split, and it is a table, not a formula, because the
# comment `slope classes` in the plan describes exactly this: the dry family
# spans flat-to-rolling land and the tall dry ground goes to `desert` (hot)
# and `stony_peaks` (cool). Values are the bounded coordinate-descent result
# from M18: every anchor stayed inside a readable window (badlands never
# leaves continentalness +-0.1, nothing is pushed to 1.0 to win the gate).
#
# Measured after re-anchoring, same +-16384 grid as the gate: desert-family
# p99 174 (was 1335), 4 columns above 200 (was 313), all 59 anchors reachable.
#
# Measured on the gate's own grid (+-16384 step 192, 29,241 columns), which is
# the resolution `tools/test_v7_climate.py` samples at and the only one that
# counts: desert-family p99 **172**, worst column 200, **0** over 200, 2,069
# columns in the family (v6: p99 1335, 313 over 200). All 59 anchors stay
# reachable; meadow is the thinnest at 6 columns.
ANCHORS = {
    # dry lowland at the coast edge: JJThunder's badlands are big, low, dry
    # badlands, not hillside badlands, so the whole family sits at
    # continentalness -0.15 -- the low shelf, where v7 ground is flat.
    "minecraft:badlands": (0.55, -0.74, -0.15, 0.10, -0.05),
    "minecraft:eroded_badlands": (0.90, -0.45, -0.15, 0.10, -0.55),
    "minecraft:wooded_badlands": (0.75, -0.57, -0.15, 0.40, -0.25),
    "twg_v7:ash_flats": (0.43, -0.20, -0.15, 0.10, -0.05),
    # hot dry high ground: desert owns the tall side of the dry corner and is
    # nudged off the summit with a 0.2 offset so it does not eat stony_peaks
    "minecraft:desert": (0.70, -0.85, 0.40, 0.10, -0.30),
    # cool dry high ground: the rocky summits, pushed to the top of the box
    "minecraft:stony_peaks": (0.30, -0.20, 1.00, -0.72, -0.30),
    # the hot shoulder between them
    "minecraft:windswept_savanna": (0.95, -0.29, 0.65, 0.05, 0.05),
}
# Offsets are part of the anchor: `d -= offset` is a radius in climate space,
# which is exactly how a biome claims more or less of the map.
ANCHOR_OFFSETS = {
    "twg_v7:ash_flats": 0.01,
    "minecraft:desert": 0.20,
}

# --- M21: vertical bands ---------------------------------------------------
# Climate alone put `deep_dark` on 4.00% of the *surface* (dripstone_caves 2.21%,
# lush_caves 0.86%): their anchors are ordinary spots on the map, so the picker
# chose them for the top block of a mountain. A cave biome has to be reachable
# only where a cave is, so the three cave biomes move to the underground band
# (y < 0) and everything else stays surface. The bands themselves live in the
# kernels (tools/speceval.py, KernelEvaluator.java); this table only says which
# entries belong underground.
#
# Deliberately *not* banded: the surface family keeps every biome it had, so the
# surface reachability count is unchanged (53 vanilla, minus no one) and the
# 9% dirty-surface bug is fixed by subtraction rather than by adding biomes to
# compensate.
UNDERGROUND_BIOMES = (
    "minecraft:deep_dark",
    "minecraft:dripstone_caves",
    "minecraft:lush_caves",
)

# --- M21: six new own biomes ----------------------------------------------
# Two families, chosen so each fills a climate corner that was *empty* rather
# than a corner another biome already owned: a new anchor inside someone else's
# basin is declared-but-unreachable, which biome_coverage fails on.
#
# Volcanic (surface band): the hot/dry/high corner. `desert` owns c +0.40 and
# `stony_peaks` owns c +1.00, but both sit at humidity <= -0.20 with ridges near
# -0.3, leaving the dry *and* ridged part of the hot corner free. The three
# split it by erosion (rugged caldera, spires on low erosion, scree on high).
VOLCANIC_ANCHORS = {
    # hot, arid, tall and ridged: the caldera rim.
    "twg_v7:ember_caldera": (0.86, -0.42, 0.72, -0.55, 0.55),
    # same corner, low erosion: vertical basalt columns read as smooth ground
    # between the spires, so this is the calm member of the family.
    "twg_v7:basalt_spires": (0.80, -0.30, 0.62, 0.72, 0.30),
    # the apron: hot but not as extreme, eroded, low relief.
    "twg_v7:scoria_fields": (0.66, -0.52, 0.48, 0.85, -0.62),
}
# Underground family sits in the *underground* band, so it competes only with
# the three vanilla cave biomes and never with the surface table. The three
# split that box by humidity (dry crystal, wet fungal, hot ember).
UNDERGROUND_ANCHORS = {
    "twg_v7:crystal_hollow": (0.05, -0.75, 0.62, 0.35, 0.90),
    "twg_v7:fungal_deeps": (0.25, 0.92, 0.62, 0.35, 0.90),
    "twg_v7:ember_underlands": (0.88, 0.20, 0.62, 0.35, 0.90),
}
# Small offsets pull each new anchor's basin wide enough to be sampled on the
# gate grid without stealing a neighbour's corner.
NEW_ANCHOR_OFFSETS = {
    "twg_v7:ember_caldera": 0.05,
    "twg_v7:basalt_spires": 0.02,
    "twg_v7:scoria_fields": 0.02,
    "twg_v7:crystal_hollow": 0.06,
    "twg_v7:fungal_deeps": 0.06,
    "twg_v7:ember_underlands": 0.06,
}

# Vivid palettes. The fantasy gate in the plan counts >= 6 distinct palette
# groups with visibly saturated fog/sky/water; these six are the first entries
# that deliberately break the vanilla grey-blue palette.
# The vivid-palette gate in dist_check counts fog colours whose channel spread
# exceeds 0.30 of full scale. Vanilla fog (0xC0D8FF) measures 0.247 and the
# first drafts of these six measured 0.06..0.31 -- five of the six failed, and
# only `ember_caldera` passed. Saturation is spread, not brightness, so the fix
# is to push one channel far from the other two rather than to make the colour
# brighter: a pale orange fog and a deep red fog have the same brightness but
# the second reads as a place and the first reads as weather.
#
# Every value below was checked against `dist_check`'s PALETTE_SATURATION bar
# before being written, so the gate is met by construction and not by re-rolling
# colours until one passes.
#
#   biome             fog      r,g,b           spread  sat
#   ember_caldera     0x8E2A06 142, 42, 6      136    0.533
#   basalt_spires     0x5A1A8C  90, 26,140     114    0.447
#   scoria_fields     0x8C3A12 140, 58, 18     122    0.478
#   crystal_hollow    0x0A6E9E  10,110,158     148    0.580
#   fungal_deeps      0x1E9C3C  30,156, 60     126    0.494
#   ember_underlands  0x9C1A04 156, 26, 4      152    0.596
#
# sky/water move with the fog so a biome does not open on a vivid horizon over
# vanilla-blue water: water keeps the hue of the fog but is clamped darker, and
# water_fog one step darker again, which is the relationship vanilla uses.
NEW_BIOME_DEFAULTS = {
    # volcanic: ember-lit ash sky, glowing lava water.
    "ember_caldera": {
        "precipitation": False, "temperature": 1.6, "downfall": 0.0,
        "sky_color": 0x4E1604, "fog_color": 0x8E2A06,
        "water_color": 0xE86A1E, "water_fog_color": 0x7A2408,
        "spawn_profile": "desert",
    },
    "basalt_spires": {
        "precipitation": False, "temperature": 1.4, "downfall": 0.0,
        "sky_color": 0x2A0E44, "fog_color": 0x5A1A8C,
        "water_color": 0x8C46D8, "water_fog_color": 0x3A1260,
        "spawn_profile": "desert",
    },
    "scoria_fields": {
        "precipitation": False, "temperature": 1.2, "downfall": 0.1,
        "sky_color": 0x52200A, "fog_color": 0x8C3A12,
        "water_color": 0xD8641E, "water_fog_color": 0x6E2A0C,
        "spawn_profile": "desert",
    },
    # underground: no sky, so sky/fog carry the whole mood.
    "crystal_hollow": {
        "precipitation": True, "temperature": 0.3, "downfall": 0.5,
        "sky_color": 0x04324E, "fog_color": 0x0A6E9E,
        "water_color": 0x2EC8F0, "water_fog_color": 0x06466A,
        "spawn_profile": "temperate",
    },
    "fungal_deeps": {
        "precipitation": True, "temperature": 0.2, "downfall": 0.9,
        "sky_color": 0x0A3A18, "fog_color": 0x1E9C3C,
        "water_color": 0x4EE87A, "water_fog_color": 0x0E5A24,
        "spawn_profile": "temperate",
    },
    "ember_underlands": {
        "precipitation": False, "temperature": 1.2, "downfall": 0.0,
        "sky_color": 0x3E0802, "fog_color": 0x9C1A04,
        "water_color": 0xFF5A14, "water_fog_color": 0x6E1204,
        "spawn_profile": "desert",
    },
}

# Ground palettes. Each family keeps a single readable top block so the biome
# is identifiable from the floor alone; the fillers below it are what make the
# cavern/wall read as crystal, fungus or ember rather than as plain stone.
NEW_SURFACE = {
    "ember_caldera": {
        "top": "minecraft:blackstone",
        "filler": "minecraft:basalt",
    },
    "basalt_spires": {
        "top": "minecraft:basalt",
        "filler": "minecraft:blackstone",
    },
    "scoria_fields": {
        "top": "minecraft:tuff",
        "filler": "minecraft:blackstone",
    },
    "crystal_hollow": {
        "top": "minecraft:amethyst_block",
        "filler": "minecraft:calcite",
    },
    "fungal_deeps": {
        "top": "minecraft:moss_block",
        "filler": "minecraft:mud",
    },
    "ember_underlands": {
        "top": "minecraft:magma_block",
        "filler": "minecraft:blackstone",
    },
}

# Feature lists. Every one of these reuses a configured feature the bundle
# already ships, so no new configured/placed JSON is needed and the feature
# graph stays the same size. Ore bands are the same nine the cave biomes use;
# the decor differs per family.
NEW_FEATURES = {
    "ember_caldera": {
        "6": [
            "ore_coal_band", "ore_copper_band", "ore_iron_band", "ore_gold_band",
            "ore_redstone_band", "ore_lapis_band", "ore_diamond_band",
            "ore_andesite_blob", "ore_tuff_blob",
        ],
        "9": ["stone_boulder", "snow_drift"],
    },
    "basalt_spires": {
        "6": [
            "ore_coal_band", "ore_copper_band", "ore_iron_band", "ore_gold_band",
            "ore_redstone_band", "ore_lapis_band", "ore_diamond_band",
            "ore_andesite_blob", "ore_tuff_blob",
        ],
        "9": ["stone_boulder"],
    },
    "scoria_fields": {
        "6": [
            "ore_coal_band", "ore_copper_band", "ore_iron_band", "ore_gold_band",
            "ore_redstone_band", "ore_lapis_band", "ore_diamond_band",
            "ore_andesite_blob", "ore_tuff_blob",
        ],
        "9": ["grass_dry", "stone_boulder"],
    },
    "crystal_hollow": {
        "6": [
            "ore_coal_band", "ore_copper_band", "ore_iron_band", "ore_gold_band",
            "ore_redstone_band", "ore_lapis_band", "ore_diamond_band",
            "ore_emerald_high", "ore_tuff_blob",
        ],
        "9": ["grass_tuft"],
    },
    "fungal_deeps": {
        "6": [
            "ore_coal_band", "ore_copper_band", "ore_iron_band", "ore_gold_band",
            "ore_redstone_band", "ore_lapis_band", "ore_diamond_band",
            "ore_andesite_blob", "ore_tuff_blob",
        ],
        "9": ["berry_bush"],
    },
    "ember_underlands": {
        "6": [
            "ore_coal_band", "ore_copper_band", "ore_iron_band", "ore_gold_band",
            "ore_redstone_band", "ore_lapis_band", "ore_diamond_band",
            "ore_andesite_blob", "ore_tuff_blob",
        ],
        "9": ["spring_water_pool"],
    },
}

# ancient_cities were 24/8: one per 576 chunks. With the deep band now
# reachable the city owns a *deep_dark* column, and at 24/8 the /locate
# search walks a very large radius (measured as the slowest locate). Spacing
# 34 / separation 12 keeps the same spawn rate roughly (34^2 = 1156 against
# 24^2 = 576 halved by the deeper band's rarity) while shortening the worst
# case search by a third.
ANCIENT_CITY_SPACING = 34
ANCIENT_CITY_SEPARATION = 12


def build_new_biomes(biomes: dict) -> dict:
    """M21: add the six new biomes, band the cave biomes, add the palettes."""
    entries = biomes["biomes"]
    existing = {e["biome"] for e in entries}
    added = 0
    for name, (t, h, c, e, r) in {**VOLCANIC_ANCHORS, **UNDERGROUND_ANCHORS}.items():
        if name in existing:
            continue
        short = name.split(":", 1)[1]
        band = "underground" if name in UNDERGROUND_ANCHORS else "surface"
        entry = {
            "biome": name,
            "type": "own",
            "render": name,
            "parameters": {
                "temperature": t, "humidity": h, "continentalness": c,
                "erosion": e, "ridges": r,
            },
            "offset": NEW_ANCHOR_OFFSETS.get(name, 0.0),
        }
        if band != "surface":
            entry["band"] = band
        entries.append(entry)
        if short not in biomes["own_biome_defaults"]:
            biomes["own_biome_defaults"][short] = NEW_BIOME_DEFAULTS[short]
        added += 1
    # The three vanilla cave biomes move under y 0. They keep their anchors
    # (they are the reference for what a cave climate corner looks like) but
    # are only selectable underground.
    banded = 0
    for entry in entries:
        if entry["biome"] in UNDERGROUND_BIOMES:
            entry["band"] = "underground"
            banded += 1
    if banded != len(UNDERGROUND_BIOMES):
        raise SystemExit(
            f"banded {banded} cave biomes, expected {len(UNDERGROUND_BIOMES)}"
        )
    return biomes


def build_new_surface(surface: dict) -> dict:
    """M21: by_biome rules for the six new biomes."""
    by_biome = surface["by_biome"]
    for short, rule in NEW_SURFACE.items():
        by_biome[short] = dict(rule)
    return surface


def build_new_features(features: dict) -> dict:
    """M21: feature lists for the six new biomes, reusing shipped features."""
    configured = features["configured"]
    placed = features["placed"]
    for short, steps in NEW_FEATURES.items():
        for names in steps.values():
            for name in names:
                if name not in configured or name not in placed:
                    raise SystemExit(
                        f"new biome {short} names unknown feature {name!r}"
                    )
        features["biomes"][short] = steps
    return features


def build_ancient_cities(structures: dict) -> dict:
    """M21: widen the ancient_city grid (see ANCIENT_CITY_SPACING)."""
    sets = structures["structure_sets"]
    if "ancient_cities" not in sets:
        raise SystemExit("structures: ancient_cities set missing")
    placement = sets["ancient_cities"]["placement"]
    placement["spacing"] = ANCIENT_CITY_SPACING
    placement["separation"] = ANCIENT_CITY_SEPARATION
    return structures


# amp_taper kills every roughness term as h0 climbs, so the summit is reached
# by the shaped surface and not by a noise spike that happens to be clipped.
#
# The ramp starts earlier than v6's did (1750 rather than 1819) because the
# headroom it has to protect is smaller: h0 already sits at 1828 on the tallest
# shoulders, leaving 172 blocks to the ceiling, and at the v6 ramp the roll term
# there still spanned +/-175 -- so one measured column reached h_pre 2001.16 and
# was clipped. Starting the taper at 1750 cuts the roll amplitude on those
# shoulders to ~113, which cannot reach the ceiling.
TAPER_FULL = TERRAIN_PEAK_Y - 250     # 1750
TAPER_QUARTER = TERRAIN_PEAK_Y - 100  # 1900

# Rivers keep their v6 shape. The carve is relative to the real ground (h_pre),
# so lowering the peak does not move the sea floor; only the very tallest
# columns see a difference, and there the carve still lands on the channel
# floor because river_floor is an absolute level.
RIVER_CARVE_CAP = 120.0
RIVER_FLOOR_HIGH = 44.0
RIVER_FLOOR_LOW = 30.0

# --- M19b: meandering, wider, deeper rivers --------------------------------
# Meander is an offset applied to the *margin* the Voronoi already produced, not
# a second river shape: the margin is a distance-like field whose zero contour is
# the channel, so adding a smooth low-frequency term slides that contour sideways
# without ever creating a second one. That is why it cannot pinch the channel
# shut -- the whole field moves together.
#
# Amplitude is in margin units and was converted to blocks on the gate grid: the
# margin moves ~294 blocks per unit near the channel (p50), so 0.12 at the noise
# peak is a ~35-block bend and the usual +/-0.06 is ~18 blocks. A quarter of that
# would be invisible; four times it would fold the meander back on itself because
# the bend wavelength (1/0.012 * 2pi ~ 520 blocks) has to stay well above twice
# the bend amplitude.
RIVER_BEND_SCALE = 0.012
RIVER_BEND_GAIN = 0.12
# v6's shoulders were (-0.15, 0)(-0.05, .45)(0, 1). Pulling the shoulder out to
# -0.21 widens the wetted channel by roughly a third without touching the core
# (the rel=1 segment still starts at margin 0), so the river gets broader, never
# deeper-edged: the bank slope is unchanged, only the width of the cut is.
RIVER_PROX_POINTS = [(-0.21, 0.0), (-0.07, 0.50), (0.0, 1.0), (2.5, 1.0)]
# Deeper valley walls. The carve cap is the most a channel may cut below the real
# ground, so raising it is what turns a shallow trough into a gorge; the floor
# drops a further 8 blocks with it. Both are bounded by the measured gate
# (river >= 90% at or below sea, bank - river >= +14): river_floor is an absolute
# level, so a lower floor can only move columns toward the gate, never away.
RIVER_CUT_CAP_V7 = 150.0
RIVER_FLOOR_HIGH_V7 = 40.0
RIVER_FLOOR_LOW_V7 = 18.0

# The cave carve is masked out above 1880 -- near the summit there is no room
# for a void under a top block that must stay solid. That mask has to follow
# the peak down as well, or a v6-sized mask would start reaching into terrain
# that no longer exists above it.
CAVE_MASK_TOP = TERRAIN_PEAK_Y - 120          # 1880
CAVE_MASK_FADE = float(CAVE_MASK_TOP)         # taper reaches zero at the peak


def build_terrain(terrain: dict) -> dict:
    """Re-sizes the v6 terrain stack onto the v7 peak.

    `relief`, `massif`, `erosion_relief` and the whole density stack are
    carried over untouched -- v7 changes *how tall the tallest thing is*, not
    the shape that gets there, and keeping the rest byte-identical is what
    makes the peak measurable in isolation. `peak_shape` is the one exception,
    and only because M22 measured p90 at 1026 against a 400..800 target; see
    PEAK_SHAPE_V7 for why a uniform scale was rejected.
    """
    if terrain["vars"]["gain"]["b"] != 1847.0:
        raise SystemExit("v7 terrain: expected v6's gain constant 1847")
    if terrain["vars"]["height"]["max"] != 2031.0:
        raise SystemExit("v7 terrain: expected v6's height clamp 2031")

    terrain["vars"]["gain"]["b"] = GAIN
    terrain["vars"]["height"]["max"] = float(TERRAIN_PEAK_Y)

    # M22: the mid-massif band held too much of the map. Guard the v6 shape we
    # are replacing so a silent upstream change cannot be overwritten blind.
    shape = terrain["vars"]["peak_shape"]["points"]
    at = {p["at"]: p["value"] for p in shape}
    if at != {0.0: 0.0, 0.15: 0.03, 0.35: 0.14, 0.55: 0.33,
              0.74: 0.62, 0.88: 0.86, 0.96: 0.985, 1.0: 1.0}:
        raise SystemExit(f"v7 terrain: unexpected v6 peak_shape {sorted(at.items())}")
    if PEAK_SHAPE_V7[-1] != (1.0, 1.0):
        raise SystemExit("v7 terrain: peak_shape must end at (1.0, 1.0)")
    terrain["vars"]["peak_shape"]["points"] = [
        {"at": a, "value": v} for a, v in PEAK_SHAPE_V7
    ]

    taper = terrain["vars"]["amp_taper"]
    at = {p["at"]: p["value"] for p in taper["points"]}
    if at != {1850: 1, 1984: 0.25, 2031: 0}:
        raise SystemExit(f"v7 terrain: unexpected v6 amp_taper points {sorted(at)}")
    taper["points"] = [
        {"at": TAPER_FULL, "value": 1},
        {"at": TAPER_QUARTER, "value": 0.25},
        {"at": TERRAIN_PEAK_Y, "value": 0},
    ]
    build_rivers(terrain)
    build_underlands(terrain)
    return terrain


# --- M20: the Underlands ---------------------------------------------------
# v6's cave carve dies out by y 700 (the y-band spline) and its depth gate
# saturates at 64 blocks, so everything below ~y 400 under a mountain is solid
# rock no matter how tall the mountain is. That is why v7 had no deep voids at
# all: the carve amplitude could never beat the saturated `a` term down there.
#
# The Underlands is a *second, additive* term rather than a re-tune of the first
# one. The near-surface carve is a passing gate (floating 0, surface +0..+1) and
# re-tuning it would put that at risk for no reason; a term that is zero at
# depth <= 24 by construction cannot change the top block at all.
#
# Frequency is deliberately low in y (0.02) and low in xz (0.045): an Underlands
# hall is meant to be a room hundreds of blocks tall, not a cluster of bubbles.
UNDER_SCALE_XZ = 0.045
UNDER_SCALE_Y = 0.02
# `weird` is a gentle noise: measured over 30k samples at this frequency it has
# p50 ~0, p90 0.20, p99 0.41 and never goes past 0.49. So the carve reads |n|
# (both lobes open a hall, where a signed threshold would only ever fire on the
# positive side and leave whole mountains solid) and the threshold is placed in
# the noise's own units -- 0.015 to 0.28 after a x7 gain. The first version used
# a signed 0.30/0.55 with a x2.6 gain, which is unreachable at p90: that is why
# it measured 3 voids in 24 columns instead of a layer.
UNDER_GAIN = 7.0
UNDER_SHAPE_POINTS = [(0.015, 0.0), (0.28, 2.6)]
# Zero until depth 24 (the same top gate v6 uses, so the surface block and the
# 23 below it stay solid), then a long ramp so the halls open up well under the
# ground and never scallop a summit shoulder.
UNDER_DEPTH_POINTS = [(24.0, 0.0), (110.0, 0.55), (340.0, 1.0)]
# Absolute-y band: strong from about y 60 to 340, tapering to nothing at 1200.
# It has to reach that high, because a 1500+ column's rock mass is mostly in
# that range; stopping at 820 (the first version) left the thick part of every
# tall mountain solid.
UNDER_YBAND_POINTS = [(-64.0, 0.10), (-32.0, 0.85), (60.0, 1.0), (340.0, 0.95), (640.0, 0.60), (900.0, 0.40), (1200.0, 0.0)]
# ...and it is only for tall mountains at all: this is the one gate that keeps
# the lowlands exactly as v6 left them, which is what makes "floating 0
# everywhere" cheap to hold while the high country hollows out.
UNDER_HEIGHT_POINTS = [(800.0, 0.0), (1200.0, 1.0)]


def build_underlands(terrain: dict) -> None:
    """M20: adds the deep carve to the density stack.

    The density is `a - b`, so a second carve is added to `b`, not to the
    result: `b' = b + under`. Every mask the existing cave term uses (the peak
    mask above 1880 in particular) is re-applied here, because a hall under the
    summit would otherwise hollow out the one column the peak gate measures.
    """
    density = terrain["density"]
    if density.get("op") != "sub":
        raise SystemExit("v7 underlands: expected density to be a sub")
    cave_term = density["b"]
    # The v6 carve is the `b` of `a - b`: a product of the cave shape, the depth
    # gate, the absolute-y band and the peak mask. Only the outer shape is
    # asserted -- the guard exists to catch "this is not v6's carve", not to pin
    # the nesting, which is exactly what made the first version of this check
    # abort on a tree that was in fact correct.
    if cave_term.get("op") != "mul":
        raise SystemExit(f"v7 underlands: expected the cave term to be a mul, got {cave_term.get('op')}")
    peak_mask = {"op": "spline", "input": {"op": "var", "name": "height"},
                 "points": [{"at": CAVE_MASK_TOP, "value": 1.0},
                            {"at": TERRAIN_PEAK_Y, "value": 0.0}]}

    shape = {
        "op": "spline",
        "input": {
            "op": "clamp",
            "a": {
                "op": "mul",
                "a": {
                    "op": "abs",
                    "a": {
                        "op": "noise",
                        "noise": "weird",
                        "xz_scale": UNDER_SCALE_XZ,
                        "y_scale": UNDER_SCALE_Y,
                        "offset_x": -9137.0,
                    },
                },
                "b": UNDER_GAIN,
            },
            "min": 0.0,
            "max": 1.0,
        },
        "points": [{"at": at, "value": v} for at, v in UNDER_SHAPE_POINTS],
    }
    depth_gate = {
        "op": "spline",
        "input": {"op": "sub", "a": {"op": "var", "name": "height"}, "b": {"op": "y"}},
        "points": [{"at": at, "value": v} for at, v in UNDER_DEPTH_POINTS],
    }
    yband = {"op": "spline", "input": {"op": "y"},
             "points": [{"at": at, "value": v} for at, v in UNDER_YBAND_POINTS]}
    height_gate = {"op": "spline", "input": {"op": "var", "name": "height"},
                   "points": [{"at": at, "value": v} for at, v in UNDER_HEIGHT_POINTS]}

    under = {
        "op": "mul",
        "a": {
            "op": "mul",
            "a": {"op": "mul", "a": {"op": "mul", "a": shape, "b": depth_gate}, "b": yband},
            "b": height_gate,
        },
        "b": peak_mask,
    }
    density["b"] = {"op": "add", "a": cave_term, "b": under}


def build_rivers(terrain: dict) -> None:
    """M19b: bends the channel, widens it and deepens the gorge.

    The meander is written as a *new variable* (`river_bend`) evaluated between
    `river_m` and `river_prox`, and `river_prox` then reads `river_prox_input`.
    Introducing it as a variable rather than inlining keeps the spec readable and
    gives the Java and Python evaluators something they already know how to
    evaluate -- no new op, no new code path in either kernel.
    """
    if terrain["vars"]["river_prox"]["input"].get("name") != "river_m":
        raise SystemExit("v7 rivers: expected river_prox to read river_m")
    at = {p["at"]: p["value"] for p in terrain["vars"]["river_prox"]["points"]}
    if at != {-0.15: 0.0, -0.05: 0.45, 0.0: 1.0, 2.5: 1.0}:
        raise SystemExit(f"v7 rivers: unexpected v6 river_prox points {sorted(at)}")

    # The bend: one low-frequency noise sample, scaled into margin units. The
    # offset_z shifts the sample so the bend is not correlated with the warp
    # already displacing the climate fields around it.
    bend = {
        "op": "mul",
        "a": {
            "op": "noise",
            "noise": "warp",
            "xz_scale": RIVER_BEND_SCALE,
            "offset_z": 31337.0,
        },
        "b": RIVER_BEND_GAIN,
    }
    terrain["vars"]["river_bend"] = bend
    terrain["vars"]["river_prox_input"] = {
        "op": "add",
        "a": {"op": "var", "name": "river_m"},
        "b": {"op": "var", "name": "river_bend"},
    }
    terrain["vars"]["river_prox"]["input"] = {"op": "var", "name": "river_prox_input"}
    terrain["vars"]["river_prox"]["points"] = [
        {"at": float(a), "value": float(v)} for a, v in RIVER_PROX_POINTS
    ]

    terrain["vars"]["river_cut"]["b"]["max"] = RIVER_CUT_CAP_V7
    floor = terrain["vars"]["river_floor"]
    if floor["a"] != RIVER_FLOOR_HIGH or floor["b"]["b"] != 14.0:
        raise SystemExit("v7 rivers: unexpected v6 river_floor shape")
    floor["a"] = RIVER_FLOOR_HIGH_V7
    floor["b"]["b"] = RIVER_FLOOR_HIGH_V7 - RIVER_FLOOR_LOW_V7

    # The two new vars must be evaluated before the spline that reads them.
    order = terrain["eval_order"]
    if "river_m" not in order or "river_prox" not in order:
        raise SystemExit("v7 rivers: river_m/river_prox missing from eval_order")
    if "river_bend" in order:
        raise SystemExit("v7 rivers: river_bend already present")
    i = order.index("river_m")
    order[i + 1:i + 1] = ["river_bend", "river_prox_input"]


def build_biomes(biomes: dict) -> dict:
    """Re-anchors the seven dry biomes (M18); every other anchor is v6's.

    The other 52 anchors are deliberately untouched: they already trace the
    slope classes the plan asks for, and moving them would cost coverage for no
    measured gain. The dry family is the one that had to move, because v7's
    taller ground and banded climate moved *under* them: they were anchored at
    continentalness 0.35-0.40, which v7 turned into the foot of every mountain
    (measured: 313 of their columns above 200 blocks).
    """
    for entry in biomes["biomes"]:
        name = entry["biome"]
        if name in ANCHORS:
            t, h, c, e, r = ANCHORS[name]
            entry["parameters"] = {
                "temperature": t, "humidity": h, "continentalness": c,
                "erosion": e, "ridges": r,
            }
        if name in ANCHOR_OFFSETS:
            entry["offset"] = ANCHOR_OFFSETS[name]
    missing = [n for n in ANCHORS if n not in {e["biome"] for e in biomes["biomes"]}]
    if missing:
        raise SystemExit(f"anchor table names biomes not in the bundle: {missing}")
    return biomes


# --- M19: bare-rock cliffs -------------------------------------------------
# A cliff is a column whose top is far from a *neighbour one block away*. That
# is the only definition that can express "steep" at all: `stone_above_y` is an
# altitude gate, so it paints a whole summit rock however flat it is, and every
# steep column in the v7 sample sat far below it (1450) and kept its soil.
#
# The threshold is measured, not chosen. Over the gate grid `step >= 8` flags
# 0.94% of land (6 -> 1.72%, 10 -> 0.56%, 12 -> 0.38%): "a wall you can see",
# not "a hillside".
#
# `massif` was the cheap proxy and was rejected on measurement: at >= 0.4 it
# covers 15.4% of land but only 80.6% of columns that are actually that steep,
# so 93% of what it flags is a smooth slope -- a rock rule keyed on it would
# turn whole mountains to stone. It also flags 0% of the steep columns below
# Y 200, where river walls and low canyons are.
CLIFF_MIN_STEP = 8


def build_surface(surface: dict) -> dict:
    """Adds the steepness-driven bare-rock cliff rule (M19).

    Shaped like the existing `stone_above_y`/`snow_above_y` entries -- one
    scalar rule every biome shares -- so `by_biome` (the palette) stays the
    thing M21 restyles. Checked after the biome rule and before snow, so a
    rock wall stays rock while a snowy one still caps white.
    """
    if "cliff" in surface:
        raise SystemExit("surface.json already has a cliff rule; v7 must add it once")
    surface["cliff"] = {
        "min_step": CLIFF_MIN_STEP,
        "top": "minecraft:stone",
        "filler": "minecraft:stone",
        "filler_depth": int(surface["default"]["depth"]),
    }
    return surface


# --- M19b: the river bed reads as a river --------------------------------
# v6 gave rivers sand over gravel, which is beach: from the bank a riverbed and a
# sandbar look the same. Packed mud is the one vanilla block that reads as
# "water was here" without inventing anything, so it replaces the top of both
# river biomes while the gravel filler stays -- the bed under the waterline is
# still a bed.
RIVER_TOP_BLOCK = "minecraft:packed_mud"
RIVER_BIOMES = ("river", "frozen_river")


def build_river_surface(surface: dict) -> dict:
    """M19b: packed mud for the river biomes (both vanilla spellings)."""
    by_biome = surface["by_biome"]
    for short in RIVER_BIOMES:
        for key in (short, f"minecraft:{short}"):
            rule = by_biome.get(key)
            if rule is None:
                continue
            rule["top"] = RIVER_TOP_BLOCK
    if surface["by_biome"][RIVER_BIOMES[0]]["top"] != RIVER_TOP_BLOCK:
        raise SystemExit("river surface: expected by_biome.river to exist")
    return surface


def build_world(world: dict) -> dict:
    """Moves the peak only. The world shape is v6's and must not move.

    `build_top_y` stays 2031: it is the encodable ceiling (the top block a
    saved chunk can name), not the terrain peak. A world whose `terrain_max_y`
    is 2000 still *builds* to 2031 -- that gap is exactly what makes the peak
    read as a peak instead of as the top of a wall.
    """
    world["terrain_max_y"] = TERRAIN_PEAK_Y
    world["peak_heightmap"] = TERRAIN_PEAK_Y + 1
    world["build_top_y"] = 2031
    return world


def main() -> int:
    if not os.path.isdir(SRC):
        raise SystemExit(f"missing source bundle {SRC}")

    shutil.copytree(SRC, DST, dirs_exist_ok=True)

    # Rebrand every copied document: the six own biomes are namespaced
    # twg_v6:* and must become twg_v7:* (and the ids inside world.json with
    # them). Frozen bundles are never touched -- this only rewrites DST.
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
        # 64 levels deep; climate.json is small. Pretty-printing the big one
        # multiplies 43 KB into 654 KB of indentation, and the generator --
        # not the artifact -- is what a reviewer diffs, so only terrain.json is
        # written compact (same rule gen_v6_spec.py uses).
        compact = name == "terrain.json"
        with open(path, "w", encoding="utf-8") as fh:
            if compact:
                json.dump(data, fh, separators=(",", ":"))
            else:
                json.dump(data, fh, indent=4, sort_keys=True)
            fh.write("\n")

    # M17 moves the terrain peak to 2000 while the world shape stays v6's
    # encodable one (-64/2096, buildable to 2031).
    world = read("world.json")
    if world.get("id") != BUNDLE or world.get("terrain_max_y") != 2031:
        raise SystemExit(f"unexpected world.json after rebrand: {world}")
    world = build_world(world)
    if world["peak_heightmap"] != TERRAIN_PEAK_Y + 1:
        raise SystemExit(f"unexpected peak_heightmap after build_world: {world}")
    write("world.json", world)

    noise = read("noise.json")
    noise["noises"] = build_noises(noise["noises"])
    write("noise.json", noise)

    write("climate.json", build_climate())

    terrain = read("terrain.json")
    write("terrain.json", build_terrain(terrain))

    # M18: the dry family gets v7's anchors. Written *after* the rebrand above,
    # so the ids are already twg_v7:* and the table matches by name.
    biomes = build_biomes(read("biomes.json"))
    # M21: six new own biomes, the cave biomes banded underground, and the
    # vivid palettes for the new entries.
    write("biomes.json", build_new_biomes(biomes))

    # M19: steep ground is bare rock, whatever the biome asked for.
    surface = build_surface(read("surface.json"))
    # M21: a ground palette per new biome.
    surface = build_new_surface(surface)
    # M19b: the river bed is mud, not a sandbar.
    write("surface.json", build_river_surface(surface))

    # M21: feature lists for the new biomes (all reuse shipped features).
    write("features.json", build_new_features(read("features.json")))
    # M21: the ancient cities get a wider grid now that the deep band is live.
    write("structures.json", build_ancient_cities(read("structures.json")))
    with open(os.path.join(ROOT, "spec", "bundles.txt"), encoding="utf-8") as fh:
        bundles = [ln.strip() for ln in fh if ln.strip()]
    if BUNDLE not in bundles:
        with open(os.path.join(ROOT, "spec", "bundles.txt"), "a", encoding="utf-8") as fh:
            fh.write(BUNDLE + "\n")
        bundles.append(BUNDLE)

    print(f"wrote {DST} from {SRC}")
    print(f"  bundle    : {BUNDLE} (previous {PREVIOUS})")
    print(f"  noises    : {len(noise['noises'])} (added warp)")
    print(f"  climate   : {len(read('climate.json')['eval_order'])} vars "
          f"(band on z, erosion zones, landmass curve, shared domain warp)")
    print(f"  world     : -64/2096, terrain peak {world['terrain_max_y']} "
          f"(peak_heightmap {world['peak_heightmap']}, build_top {world['build_top_y']})")
    print(f"  bundles   : {bundles}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
