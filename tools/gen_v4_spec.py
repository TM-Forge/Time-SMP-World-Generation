#!/usr/bin/env python3
"""Generate spec/v4: the full vanilla-overworld biome table on twg climate.

Why a separate bundle instead of editing v3
-------------------------------------------
A world is pinned to a bundle *and its manifest hash*. The live test world is
pinned to `twg_v3`, so changing any byte of spec/v3 makes that world fail to load
(fail-closed by design). Biome completion is therefore a new bundle, `twg_v4`,
exactly like the terrain redesign was.

What "complete" means here
--------------------------
`VANILLA_OVERWORLD` in tools/biome_coverage.py is the definition: 52 ids. Every
one of them has to be declared *and* selected by real columns, which is what the
coverage tool measures. Declaring them is the easy half.

How the anchors were chosen
---------------------------
`KernelBiomeSource` picks the nearest anchor in 5D climate space
(temperature, humidity, continentalness, erosion, ridges), so the table is a
partition problem: 52 anchors have to tile the space without any of them ending
up inside a neighbour's basin. The layout is therefore systematic rather than
hand-picked:

  continentalness  < -0.5 oceans · -0.5..-0.15 coasts and rivers · -0.1..0.7
                   inland · > 0.75 mountains
  erosion          < -0.4 sharp (peaks, stony) · > 0.55 flat (plains, oceans)
  ridges           separates the sharp-and-narrow variants that share T/H/C/E
  temperature      -1 frozen · -0.5 cold · 0 temperate · +0.5 warm · +0.9 hot
  humidity         splits the variants that differ only by wetness

The six own `twg_v4:` biomes keep the summit niche (the 2047 contract lives
there) and are given a small positive offset so they win their own neighbourhood
without displacing the vanilla mountain biomes.

Run:  python3 tools/gen_v4_spec.py && python3 tools/biome_coverage.py spec/v4
"""

from __future__ import annotations

import json
import os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "spec", "v3")
DST = os.path.join(ROOT, "spec", "v4")
BUNDLE = "twg_v4"

# --- own mountain biomes ---------------------------------------------------
# These replace nothing: they hold the summit tier where the 2047 peak lives.
# Humidity is 0.2, not 0.0, and the offset is 0.3, for the four mountain
# anchors. A mountain is defined by *shape* (continentalness, erosion, ridges),
# so its climate anchor cannot sit at one fixed humidity: a humid summit reaches
# H=0.95 and, with H=0.00, the nearest anchor was minecraft:lush_caves - the
# actual 2047 peak generated as a cave biome. Centring humidity halves that
# distance term and the offset makes the own mountain win its own neighbourhood.
# Measured on the real climate distribution: mountain columns resolving to an own
# biome 33% -> 50%, peak column -> twg_v4:summit, no biome lost, max share 7.5%.
OWN = [
    # id            T      H     C     E      R     offset
    ("summit",      0.15,  0.50,  1.00, -1.00,  1.00,  0.50),
    ("peaks",      -0.30,  0.20,  0.92, -0.85,  0.60,  0.30),
    ("highlands",  -0.10,  0.20,  0.78, -0.20,  0.00,  0.30),
    ("frost_ridge",-0.75,  0.20,  0.70,  0.10,  0.00,  0.30),
    ("lush_basin",  0.30,  0.60,  0.30,  0.50,  0.00,  0.01),
    ("ash_flats",   0.70, -0.70,  0.35,  0.20,  0.00,  0.01),
]

# --- the 52 vanilla overworld biomes ---------------------------------------
# Anchors are laid out by the partition rules described in the module docstring.
VANILLA = [
    # id                        T      H      C      E      R
    # deep oceans -----------------------------------------------------------
    ("deep_frozen_ocean",      -0.85,  0.00, -0.92,  0.60, -0.40),
    ("deep_cold_ocean",        -0.55,  0.00, -0.95,  0.60, -0.50),
    ("deep_ocean",              0.00,  0.00, -0.90,  0.65, -0.60),
    ("deep_lukewarm_ocean",     0.45,  0.00, -0.88,  0.60, -0.50),
    # shallow oceans --------------------------------------------------------
    ("cold_ocean",             -0.55,  0.00, -0.62,  0.60, -0.35),
    ("ocean",                   0.00,  0.00, -0.62,  0.62, -0.45),
    ("lukewarm_ocean",          0.45,  0.00, -0.60,  0.60, -0.35),
    ("warm_ocean",              0.88,  0.00, -0.60,  0.60, -0.30),
    # coast -----------------------------------------------------------------
    ("snowy_beach",            -0.78,  0.00, -0.30,  0.50, -0.20),
    ("beach",                   0.10,  0.00, -0.30,  0.50, -0.20),
    ("stony_shore",            -0.20,  0.00, -0.32, -0.60,  0.15),
    # rivers ----------------------------------------------------------------
    ("frozen_river",           -0.82,  0.25, -0.12,  0.72, -0.62),
    ("river",                   0.10,  0.25, -0.12,  0.72, -0.62),
    # mountains (vanilla tier, below the own summit) ------------------------
    ("frozen_peaks",           -0.88,  0.00,  0.95, -0.90, -0.35),
    ("jagged_peaks",           -0.60,  0.00,  0.88, -0.95, -0.15),
    ("stony_peaks",             0.55,  0.00,  0.95, -0.92, -0.35),
    ("snowy_slopes",           -0.72,  0.00,  0.88, -0.72, -0.22),
    ("grove",                  -0.50,  0.30,  0.84, -0.50, -0.30),
    ("meadow",                  0.00,  0.35,  0.82, -0.30, -0.38),
    ("windswept_gravelly_hills", 0.15,  0.00,  0.86, -0.78, -0.45),
    ("windswept_hills",         0.20,  0.00,  0.80, -0.62, -0.42),
    ("windswept_forest",        0.05,  0.35,  0.72, -0.42, -0.52),
    # temperate inland ------------------------------------------------------
    ("plains",                  0.20, -0.10,  0.20,  0.40, -0.20),
    ("sunflower_plains",        0.28,  0.05,  0.12,  0.42, -0.10),
    ("forest",                  0.20,  0.30,  0.35,  0.20, -0.20),
    ("flower_forest",           0.30,  0.38,  0.25,  0.10, -0.25),
    ("birch_forest",            0.22,  0.20,  0.45,  0.05, -0.35),
    ("old_growth_birch_forest", 0.18,  0.15,  0.52, -0.15, -0.40),
    ("cherry_grove",            0.28,  0.25,  0.74, -0.55, -0.46),
    ("dark_forest",             0.30,  0.55,  0.38,  0.05, -0.30),
    ("pale_garden",             0.05,  0.45,  0.55, -0.30, -0.25),
    # cold inland -----------------------------------------------------------
    ("taiga",                  -0.45,  0.30,  0.40,  0.20, -0.10),
    ("old_growth_pine_taiga",  -0.50,  0.25,  0.50,  0.00, -0.20),
    ("old_growth_spruce_taiga",-0.58,  0.40,  0.55, -0.10, -0.28),
    ("snowy_taiga",            -0.78,  0.35,  0.42,  0.10, -0.15),
    ("snowy_plains",           -0.80,  0.00,  0.35,  0.40, -0.30),
    ("ice_spikes",             -0.92, -0.20,  0.30,  0.30, -0.40),
    # hot and dry -----------------------------------------------------------
    ("badlands",                0.80, -0.75,  0.40,  0.10, -0.40),
    ("eroded_badlands",         0.88, -0.85,  0.35, -0.30, -0.30),
    ("wooded_badlands",         0.75, -0.60,  0.48,  0.00, -0.45),
    ("desert",                  0.75, -0.60,  0.30,  0.30, -0.30),
    ("savanna",                 0.65,  0.00,  0.35,  0.20, -0.30),
    ("savanna_plateau",         0.62, -0.05,  0.55,  0.05, -0.20),
    ("windswept_savanna",       0.70,  0.10,  0.62, -0.25, -0.15),
    # tropical --------------------------------------------------------------
    ("jungle",                  0.70,  0.70,  0.45,  0.30, -0.20),
    ("sparse_jungle",           0.72,  0.50,  0.38,  0.42, -0.25),
    ("bamboo_jungle",           0.78,  0.80,  0.50,  0.25, -0.10),
    ("swamp",                   0.40,  0.80,  0.05,  0.50, -0.40),
    ("mangrove_swamp",          0.65,  0.92,  0.00,  0.55, -0.50),
    # cave and special ------------------------------------------------------
    ("dripstone_caves",         0.35,  0.10,  0.60, -0.35,  0.85),
    ("lush_caves",              0.40,  0.85,  0.58, -0.20,  0.70),
    ("deep_dark",              -0.10, -0.20,  0.65,  0.60,  0.95),
    ("mushroom_fields",         0.55,  0.95, -0.75,  0.30,  0.40),
]

# --- surface rules ---------------------------------------------------------
# Grouped so a wrong guess shows up as a wrong-looking biome, not a crash.
SURFACE = {
    "ocean": ("minecraft:gravel", "minecraft:stone"),
    "deep_ocean": ("minecraft:gravel", "minecraft:stone"),
    "cold_ocean": ("minecraft:gravel", "minecraft:stone"),
    "warm_ocean": ("minecraft:sand", "minecraft:sandstone"),
    "lukewarm_ocean": ("minecraft:sand", "minecraft:sandstone"),
    "deep_cold_ocean": ("minecraft:gravel", "minecraft:stone"),
    "deep_lukewarm_ocean": ("minecraft:gravel", "minecraft:stone"),
    "beach": ("minecraft:sand", "minecraft:sandstone"),
    "snowy_beach": ("minecraft:snow_block", "minecraft:sand"),
    "stony_shore": ("minecraft:stone", "minecraft:stone"),
    "river": ("minecraft:sand", "minecraft:gravel"),
    "frozen_river": ("minecraft:sand", "minecraft:gravel"),
    "mountain_stone": ("minecraft:stone", "minecraft:stone"),
    "desert_like": ("minecraft:sand", "minecraft:sandstone"),
    "badlands_like": ("minecraft:red_sand", "minecraft:terracotta"),
    "cold_grass": ("minecraft:grass_block", "minecraft:dirt"),
    "snowy": ("minecraft:snow_block", "minecraft:dirt"),
    "swamp": ("minecraft:grass_block", "minecraft:mud"),
    "mycelium": ("minecraft:mycelium", "minecraft:dirt"),
}
SURFACE_OF = {
    "frozen_peaks": "snowy", "jagged_peaks": "mountain_stone",
    "stony_peaks": "mountain_stone", "snowy_slopes": "snowy",
    "grove": "snowy", "meadow": "cold_grass",
    "windswept_gravelly_hills": "mountain_stone", "windswept_hills": "mountain_stone",
    "windswept_forest": "cold_grass", "plains": "cold_grass",
    "sunflower_plains": "cold_grass", "forest": "cold_grass",
    "flower_forest": "cold_grass", "birch_forest": "cold_grass",
    "old_growth_birch_forest": "cold_grass", "dark_forest": "cold_grass",
    "pale_garden": "cold_grass", "cherry_grove": "cold_grass", "taiga": "cold_grass",
    "old_growth_pine_taiga": "cold_grass", "old_growth_spruce_taiga": "cold_grass",
    "snowy_taiga": "snowy", "snowy_plains": "snowy", "ice_spikes": "snowy",
    "badlands": "badlands_like", "eroded_badlands": "badlands_like",
    "wooded_badlands": "badlands_like", "desert": "desert_like",
    "savanna": "cold_grass", "savanna_plateau": "cold_grass",
    "windswept_savanna": "cold_grass", "jungle": "cold_grass",
    "sparse_jungle": "cold_grass", "bamboo_jungle": "cold_grass",
    "swamp": "swamp", "mangrove_swamp": "swamp",
    "dripstone_caves": "mountain_stone", "lush_caves": "cold_grass",
    "deep_dark": "mountain_stone", "mushroom_fields": "mycelium",
}

# --- biome colours ---------------------------------------------------------
# (sky, fog, water, water_fog, temperature, downfall, precipitation, spawn)
FOG = 12638463
COLOR = {
    "frozen":  (8364543, 0.0, 0.5, True, "cold"),
    "cold":    (8233983, 0.5, 0.5, True, "cold"),
    "temperate": (7907327, 0.8, 0.4, True, "temperate"),
    "warm":    (8625919, 0.9, 0.6, True, "tropical"),
    "snowy":   (8364543, 0.0, 0.5, True, "cold"),
    "dry":     (8437855, 1.4, 0.0, False, "desert"),
    "swamp":   (6975545, 1.2, 0.9, True, "swamp"),
    "mountain": (8233983, 0.1, 0.5, True, "mountain"),
    "ocean":   (8103167, 0.4, 0.5, True, "ocean"),
    "cave":    (7907327, 0.8, 0.4, True, "temperate"),
}
TONE_OF = {
    "frozen_peaks": "snowy", "jagged_peaks": "frozen", "stony_peaks": "mountain",
    "snowy_slopes": "snowy", "grove": "cold", "meadow": "cold",
    "windswept_gravelly_hills": "mountain", "windswept_hills": "mountain",
    "windswept_forest": "cold", "plains": "temperate", "sunflower_plains": "temperate",
    "forest": "temperate", "flower_forest": "temperate", "birch_forest": "temperate",
    "old_growth_birch_forest": "temperate", "dark_forest": "temperate",
    "pale_garden": "cold", "cherry_grove": "temperate", "taiga": "cold", "old_growth_pine_taiga": "cold",
    "old_growth_spruce_taiga": "cold", "snowy_taiga": "snowy",
    "snowy_plains": "snowy", "ice_spikes": "snowy", "badlands": "dry",
    "eroded_badlands": "dry", "wooded_badlands": "dry", "desert": "dry",
    "savanna": "warm", "savanna_plateau": "warm", "windswept_savanna": "warm",
    "jungle": "warm", "sparse_jungle": "warm", "bamboo_jungle": "warm",
    "swamp": "swamp", "mangrove_swamp": "swamp", "dripstone_caves": "cave",
    "lush_caves": "cave", "deep_dark": "cave", "mushroom_fields": "temperate",
}
# Ocean variants differ by temperature, so they are toned from the same palette
# as land but all point at the ocean colour set. Kept as a separate map so the
# "every vanilla biome has a tone" check below cannot be satisfied by accident.
for _ocean in ("ocean", "deep_ocean", "warm_ocean", "lukewarm_ocean",
               "cold_ocean", "deep_lukewarm_ocean", "deep_cold_ocean"):
    TONE_OF[_ocean] = "ocean"
TONE_OF.update({
    "deep_frozen_ocean": "frozen", "snowy_beach": "snowy", "beach": "warm",
    "stony_shore": "mountain", "frozen_river": "frozen", "river": "temperate",
})


# --- features --------------------------------------------------------------
ORES = ["ore_coal_band", "ore_copper_band", "ore_iron_band", "ore_gold_band",
        "ore_redstone_band", "ore_lapis_band", "ore_diamond_band",
        "ore_andesite_blob", "ore_tuff_blob"]
TREES = {
    "cold_grass": {"9": ["tree_oak_birch", "grass_tuft", "flower_temperate"]},
    "forest": {"9": ["tree_oak_birch", "grass_tuft", "flower_temperate", "berry_bush"]},
    "birch": {"9": ["tree_oak_birch", "grass_tuft", "flower_temperate"]},
    "dark": {"9": ["tree_oak_birch", "grass_tuft", "berry_bush"]},
    "taiga": {"9": ["tree_spruce", "grass_tuft", "berry_bush"]},
    "snowy": {"9": ["tree_spruce", "grass_tuft"]},
    "savanna": {"9": ["tree_acacia", "grass_tuft"]},
    "jungle": {"9": ["tree_jungle_tall", "grass_tuft", "flower_temperate"]},
    "desert": {"9": ["grass_dry"]},
    "badlands": {"9": ["grass_dry"]},
    "mountain": {"9": ["grass_tuft"]},
    "bare": {},
}
TREE_OF = {
    "frozen_peaks": "bare", "jagged_peaks": "bare", "stony_peaks": "bare",
    "snowy_slopes": "bare", "grove": "snowy", "meadow": "cold_grass",
    "windswept_gravelly_hills": "bare", "windswept_hills": "mountain",
    "windswept_forest": "forest", "plains": "cold_grass",
    "sunflower_plains": "cold_grass", "forest": "forest",
    "flower_forest": "forest", "birch_forest": "birch",
    "old_growth_birch_forest": "birch", "cherry_grove": "birch", "dark_forest": "dark",
    "pale_garden": "bare", "taiga": "taiga",
    "old_growth_pine_taiga": "taiga", "old_growth_spruce_taiga": "taiga",
    "snowy_taiga": "snowy", "snowy_plains": "bare", "ice_spikes": "bare",
    "badlands": "badlands", "eroded_badlands": "badlands",
    "wooded_badlands": "badlands", "desert": "desert",
    "savanna": "savanna", "savanna_plateau": "savanna",
    "windswept_savanna": "savanna", "jungle": "jungle",
    "sparse_jungle": "jungle", "bamboo_jungle": "jungle", "swamp": "forest",
    "mangrove_swamp": "jungle", "dripstone_caves": "bare",
    "lush_caves": "bare", "deep_dark": "bare", "mushroom_fields": "bare",
}

# Water and coast have no trees: the surface rule already decided sand, gravel or
# rock, and a tree placed on a beach is a tree in the sea.
for _water in ("ocean", "deep_ocean", "warm_ocean", "lukewarm_ocean", "cold_ocean",
               "deep_lukewarm_ocean", "deep_cold_ocean", "deep_frozen_ocean",
               "beach", "snowy_beach", "stony_shore", "river", "frozen_river"):
    TREE_OF[_water] = "bare"
SURFACE_OF.update({
    "ocean": "ocean", "deep_ocean": "deep_ocean", "warm_ocean": "warm_ocean",
    "lukewarm_ocean": "lukewarm_ocean", "cold_ocean": "cold_ocean",
    "deep_lukewarm_ocean": "deep_lukewarm_ocean",
    "deep_cold_ocean": "deep_cold_ocean", "deep_frozen_ocean": "deep_ocean",
    "beach": "beach", "snowy_beach": "snowy_beach", "stony_shore": "stony_shore",
    "river": "river", "frozen_river": "frozen_river",
})


def load(name: str) -> dict:
    with open(os.path.join(SRC, name), encoding="utf-8") as fh:
        return json.load(fh)


def write(name: str, data: dict) -> None:
    path = os.path.join(DST, name)
    with open(path, "w", encoding="utf-8") as fh:
        json.dump(data, fh, indent=2, sort_keys=True)
        fh.write("\n")


def build_structures() -> dict:
    """Structure and structure-set table for twg_v4.

    Rule 3 means these cannot be copies of vanilla: vanilla gates each structure
    on a `minecraft:has_structure/*` biome tag, and shipping that tag would mean
    the jar carries minecraft worldgen data. So every entry names an explicit
    list of our own biomes instead. That is also what lets a structure generate
    in a twg biome that vanilla has never heard of — the mountain biomes in
    particular have no vanilla equivalent to be tagged into.

    Field layout follows the 26.3 definitions exactly (read out of the 26.3 jar,
    not guessed), so the only difference from vanilla is the biome list and the
    namespace.
    """
    VILLAGE_BIOMES = ["plains", "sunflower_plains", "meadow", "forest",
                      "flower_forest", "birch_forest", "highlands"]

    def village(kind: str, biomes: list[str]) -> dict:
        return {
            "type": "minecraft:jigsaw",
            "biomes": biomes,
            "max_distance_from_center": 80,
            "project_start_to_heightmap": "WORLD_SURFACE_WG",
            "size": 6,
            "spawn_overrides": {},
            "start_height": {"absolute": 0},
            "start_pool": f"minecraft:village/{kind}/town_centers",
            "step": "surface_structures",
            "terrain_adaptation": "beard_thin",
            "use_expansion_hack": True,
        }

    def ruined_portal(placements: list[str], can_be_cold: bool = True) -> dict:
        return {
            "type": "minecraft:ruined_portal",
            "biomes": [],
            "setups": [
                {"air_pocket_probability": 1.0, "can_be_cold": can_be_cold, "mossiness": 0.2,
                 "overgrown": False, "placement": "underground",
                 "replace_with_blackstone": False, "vines": False, "weight": 0.5},
                {"air_pocket_probability": 0.0, "can_be_cold": can_be_cold, "mossiness": 0.2,
                 "overgrown": False, "placement": placements[0],
                 "replace_with_blackstone": False, "vines": False, "weight": 0.5},
            ],
            "spawn_overrides": {},
            "step": "surface_structures",
        }

    def jigsaw(pool: str, size: int, start_height, step: str, terrain: str,
               max_distance: int = 80, project: bool = True,
               expansion: bool = False, extra: dict | None = None) -> dict:
        body = {
            "type": "minecraft:jigsaw",
            "biomes": [],
            "max_distance_from_center": max_distance,
            "size": size,
            "spawn_overrides": {},
            "start_height": start_height,
            "start_pool": pool,
            "step": step,
            "terrain_adaptation": terrain,
            "use_expansion_hack": expansion,
        }
        if project:
            body["project_start_to_heightmap"] = "WORLD_SURFACE_WG"
        if extra:
            body.update(extra)
        return body

    structures = {
        # --- villages: one per climate the biome table actually has ----------
        "village_plains": village("plains", VILLAGE_BIOMES),
        "village_desert": village("desert", ["desert", "badlands", "eroded_badlands"]),
        "village_savanna": village("savanna", ["savanna", "savanna_plateau", "windswept_savanna"]),
        "village_snowy": village("snowy", ["snowy_plains", "snowy_taiga", "ice_spikes"]),
        "village_taiga": village("taiga", ["taiga", "old_growth_pine_taiga",
                                           "old_growth_spruce_taiga"]),
        # --- underground -----------------------------------------------------
        "mineshaft": {
            "type": "minecraft:mineshaft", "biomes": [],
            "mineshaft_type": "normal", "spawn_overrides": {},
            "step": "underground_structures",
        },
        "mineshaft_mesa": {
            "type": "minecraft:mineshaft", "biomes": [],
            "mineshaft_type": "mesa", "spawn_overrides": {},
            "step": "underground_structures",
        },
        "stronghold": {
            "type": "minecraft:stronghold", "biomes": [],
            "spawn_overrides": {}, "step": "surface_structures",
            "terrain_adaptation": "bury",
        },
        "ancient_city": jigsaw(
            "minecraft:ancient_city/city_center", 7, {"absolute": -27},
            "underground_decoration", "beard_box", max_distance=116,
            project=False, expansion=False,
            extra={"start_jigsaw_name": "minecraft:city_anchor"}),
        "trial_chambers": jigsaw(
            "minecraft:trial_chambers/chamber/end", 20,
            {"type": "minecraft:uniform",
             "max_inclusive": {"absolute": -20}, "min_inclusive": {"absolute": -40}},
            "underground_structures", "encapsulate", max_distance=116,
            project=False,
            extra={"dimension_padding": 10, "liquid_settings": "ignore_waterlogging"}),
        "trail_ruins": jigsaw(
            "minecraft:trail_ruins/tower", 7, {"absolute": -15},
            "underground_structures", "bury"),
        # --- surface ---------------------------------------------------------
        "pillager_outpost": jigsaw(
            "minecraft:pillager_outpost/base_plates", 7, {"absolute": 0},
            "surface_structures", "beard_thin", expansion=True),
        "woodland_mansion": {
            "type": "minecraft:woodland_mansion", "biomes": [],
            "spawn_overrides": {}, "step": "surface_structures",
        },
        "swamp_hut": {
            "type": "minecraft:swamp_hut", "biomes": [],
            "spawn_overrides": {}, "step": "surface_structures",
        },
        "desert_pyramid": {
            "type": "minecraft:desert_pyramid", "biomes": [],
            "spawn_overrides": {}, "step": "surface_structures",
        },
        "jungle_pyramid": {
            "type": "minecraft:jungle_temple", "biomes": [],
            "spawn_overrides": {}, "step": "surface_structures",
        },
        "igloo": {
            "type": "minecraft:igloo", "biomes": [],
            "spawn_overrides": {}, "step": "surface_structures",
        },
        "ocean_monument": {
            "type": "minecraft:ocean_monument", "biomes": [],
            "spawn_overrides": {}, "step": "surface_structures",
        },
        "ocean_ruin_cold": {
            "type": "minecraft:ocean_ruin", "biomes": [],
            "spawn_overrides": {}, "step": "surface_structures",
            "biome_temp": "cold", "large_probability": 0.3, "cluster_probability": 0.9,
        },
        "ocean_ruin_warm": {
            "type": "minecraft:ocean_ruin", "biomes": [],
            "spawn_overrides": {}, "step": "surface_structures",
            "biome_temp": "warm", "large_probability": 0.3, "cluster_probability": 0.9,
        },
        "shipwreck": {
            "type": "minecraft:shipwreck", "biomes": [],
            "spawn_overrides": {}, "step": "surface_structures", "is_beached": False,
        },
        "shipwreck_beached": {
            "type": "minecraft:shipwreck", "biomes": [],
            "spawn_overrides": {}, "step": "surface_structures", "is_beached": True,
        },
        "buried_treasure": {
            "type": "minecraft:buried_treasure", "biomes": [],
            "spawn_overrides": {}, "step": "underground_structures",
        },
        "ruined_portal": ruined_portal(["on_land_surface"]),
        "ruined_portal_desert": ruined_portal(["on_land_surface"], can_be_cold=False),
        "ruined_portal_jungle": ruined_portal(["on_land_surface"]),
        "ruined_portal_swamp": ruined_portal(["on_land_surface"]),
        "ruined_portal_mountain": ruined_portal(["in_mountain"]),
        "ruined_portal_ocean": ruined_portal(["on_ocean_floor"]),
    }

    # Biome eligibility. Stated per structure rather than shared, because the
    # mountain and ocean biomes differ enough that a single list would put
    # huts on glaciers.
    ALL_LAND = ["plains", "sunflower_plains", "forest", "flower_forest", "birch_forest",
                "dark_forest", "old_growth_birch_forest", "taiga",
                "old_growth_pine_taiga", "old_growth_spruce_taiga", "savanna",
                "savanna_plateau", "meadow", "highlands", "cherry_grove"]
    OCEANS = ["ocean", "deep_ocean", "cold_ocean", "deep_cold_ocean",
              "lukewarm_ocean", "deep_lukewarm_ocean", "warm_ocean"]
    ALL_BIOMES = [b[0] for b in VANILLA] + [b[0] for b in OWN]

    structures["mineshaft"]["biomes"] = ALL_BIOMES
    # Vanilla only places mesa mineshafts in badlands; giving it every biome
    # would put the deep-mesa variant under oceans.
    structures["mineshaft_mesa"]["biomes"] = ["badlands", "eroded_badlands",
                                              "wooded_badlands"]
    structures["stronghold"]["biomes"] = ALL_BIOMES
    structures["ancient_city"]["biomes"] = ["deep_dark"]
    structures["trial_chambers"]["biomes"] = [b for b in ALL_BIOMES if b not in OCEANS]
    structures["trail_ruins"]["biomes"] = ["taiga", "old_growth_pine_taiga",
                                           "old_growth_spruce_taiga", "snowy_taiga",
                                           "snowy_plains", "jungle", "bamboo_jungle"]
    structures["pillager_outpost"]["biomes"] = ALL_LAND
    structures["woodland_mansion"]["biomes"] = ["dark_forest", "pale_garden"]
    structures["swamp_hut"]["biomes"] = ["swamp", "mangrove_swamp", "lush_basin"]
    structures["desert_pyramid"]["biomes"] = ["desert", "badlands", "eroded_badlands"]
    structures["jungle_pyramid"]["biomes"] = ["jungle", "bamboo_jungle", "sparse_jungle"]
    structures["igloo"]["biomes"] = ["snowy_plains", "snowy_taiga", "ice_spikes",
                                     "snowy_beach", "frozen_river"]
    structures["ocean_monument"]["biomes"] = ["deep_ocean", "deep_cold_ocean",
                                              "deep_lukewarm_ocean", "ocean", "cold_ocean"]
    structures["ocean_ruin_cold"]["biomes"] = ["ocean", "cold_ocean", "deep_cold_ocean",
                                               "deep_ocean", "lukewarm_ocean"]
    structures["ocean_ruin_warm"]["biomes"] = ["warm_ocean", "lukewarm_ocean",
                                               "deep_lukewarm_ocean"]
    structures["shipwreck"]["biomes"] = OCEANS
    structures["shipwreck_beached"]["biomes"] = ["beach", "snowy_beach", "stony_shore"]
    structures["buried_treasure"]["biomes"] = ["beach", "snowy_beach", "stony_shore",
                                               "mushroom_fields"]
    structures["ruined_portal"]["biomes"] = ALL_LAND
    structures["ruined_portal_desert"]["biomes"] = ["desert", "badlands"]
    structures["ruined_portal_jungle"]["biomes"] = ["jungle", "bamboo_jungle", "sparse_jungle"]
    structures["ruined_portal_swamp"]["biomes"] = ["swamp", "mangrove_swamp"]
    structures["ruined_portal_mountain"]["biomes"] = ["summit", "peaks", "highlands",
                                                      "frost_ridge", "jagged_peaks",
                                                      "stony_peaks", "snowy_slopes"]
    structures["ruined_portal_ocean"]["biomes"] = OCEANS

    # Structure sets. Spacing and separation come from vanilla so the density a
    # player expects is preserved; salt is kept distinct per set, which is what
    # stops two sets landing on the same chunk.
    structure_sets = {
        "villages": {
            "placement": {"type": "minecraft:random_spread", "salt": 10387312,
                          "separation": 8, "spacing": 34},
            "structures": [{"structure": f"village_{k}", "weight": 1}
                           for k in ("plains", "desert", "savanna", "snowy", "taiga")],
        },
        "mineshafts": {
            "placement": {"type": "minecraft:random_spread", "frequency": 0.004,
                          "frequency_reduction_method": "legacy_type_3",
                          "salt": 0, "separation": 0, "spacing": 1},
            "structures": [{"structure": "mineshaft", "weight": 1},
                           {"structure": "mineshaft_mesa", "weight": 1}],
        },
        "strongholds": {
            "placement": {"type": "minecraft:concentric_rings", "count": 128,
                          "distance": 32, "salt": 0, "spread": 3,
                          # Reference only: a vanilla biome tag, not data shipped
                          # by the jar. The leading # is required - without it the
                          # game reads the value as a biome id and fails registry
                          # loading with "Unbound values ... stronghold_biased_to".
                          "preferred_biomes": "#minecraft:stronghold_biased_to"},
            "structures": [{"structure": "stronghold", "weight": 1}],
        },
        "ancient_cities": {
            "placement": {"type": "minecraft:random_spread", "salt": 20083232,
                          "separation": 8, "spacing": 24},
            "structures": [{"structure": "ancient_city", "weight": 1}],
        },
        "trial_chambers": {
            "placement": {"type": "minecraft:random_spread", "salt": 94251327,
                          "separation": 12, "spacing": 34},
            "structures": [{"structure": "trial_chambers", "weight": 1}],
        },
        "trail_ruins": {
            "placement": {"type": "minecraft:random_spread", "salt": 83469867,
                          "separation": 8, "spacing": 34},
            "structures": [{"structure": "trail_ruins", "weight": 1}],
        },
        "pillager_outposts": {
            "placement": {"type": "minecraft:random_spread", "salt": 165745296,
                          "separation": 8, "spacing": 32},
            "structures": [{"structure": "pillager_outpost", "weight": 1}],
        },
        "woodland_mansions": {
            "placement": {"type": "minecraft:random_spread", "salt": 10387319,
                          "separation": 20, "spacing": 80},
            "structures": [{"structure": "woodland_mansion", "weight": 1}],
        },
        "swamp_huts": {
            "placement": {"type": "minecraft:random_spread", "salt": 14357620,
                          "separation": 8, "spacing": 32},
            "structures": [{"structure": "swamp_hut", "weight": 1}],
        },
        "desert_pyramids": {
            "placement": {"type": "minecraft:random_spread", "salt": 14357617,
                          "separation": 8, "spacing": 32},
            "structures": [{"structure": "desert_pyramid", "weight": 1}],
        },
        "jungle_temples": {
            "placement": {"type": "minecraft:random_spread", "salt": 14357619,
                          "separation": 8, "spacing": 32},
            "structures": [{"structure": "jungle_pyramid", "weight": 1}],
        },
        "igloos": {
            "placement": {"type": "minecraft:random_spread", "salt": 14357618,
                          "separation": 8, "spacing": 32},
            "structures": [{"structure": "igloo", "weight": 1}],
        },
        "ocean_monuments": {
            "placement": {"type": "minecraft:random_spread", "salt": 10387313,
                          "separation": 5, "spacing": 32},
            "structures": [{"structure": "ocean_monument", "weight": 1}],
        },
        "ocean_ruins": {
            "placement": {"type": "minecraft:random_spread", "salt": 14357621,
                          "separation": 8, "spacing": 20},
            "structures": [{"structure": "ocean_ruin_cold", "weight": 1},
                           {"structure": "ocean_ruin_warm", "weight": 1}],
        },
        "shipwrecks": {
            "placement": {"type": "minecraft:random_spread", "salt": 165745295,
                          "separation": 4, "spacing": 24},
            "structures": [{"structure": "shipwreck", "weight": 1},
                           {"structure": "shipwreck_beached", "weight": 1}],
        },
        "buried_treasures": {
            "placement": {"type": "minecraft:random_spread", "salt": 2100614127,
                          "separation": 4, "spacing": 16},
            "structures": [{"structure": "buried_treasure", "weight": 1}],
        },
        "ruined_portals": {
            "placement": {"type": "minecraft:random_spread", "salt": 34222645,
                          "separation": 15, "spacing": 40},
            "structures": [{"structure": n, "weight": 1} for n in
                           ("ruined_portal", "ruined_portal_desert", "ruined_portal_jungle",
                            "ruined_portal_swamp", "ruined_portal_mountain",
                            "ruined_portal_ocean")],
        },
    }

    return {
        "schema": 1,
        "note": ("Own-namespace structures for this bundle. Every entry names its "
                 "biomes explicitly because vanilla gates placement on "
                 "minecraft:has_structure/* tags, which this jar must not ship "
                 "(rule 3). Only the structure *type* and template pool are "
                 "referenced from minecraft:."),
        "structures": structures,
        "structure_sets": structure_sets,
    }


def main() -> int:
    os.makedirs(DST, exist_ok=True)

    world = load("world.json")
    world["id"] = BUNDLE
    world["namespace"] = BUNDLE
    write("world.json", world)
    for name in ("noise.json", "climate.json", "terrain.json", "structures.json"):
        write(name, load(name))

    # --- biomes ------------------------------------------------------------
    base = load("biomes.json")
    defaults = {k: dict(v) for k, v in base["own_biome_defaults"].items()}
    profiles = base["spawn_profiles"]

    entries = []
    anchors_path = os.path.join(DST, "anchors.json")
    tuned = {}
    if os.path.exists(anchors_path):
        with open(anchors_path, encoding="utf-8") as fh:
            tuned = json.load(fh).get("anchors", {})
        print(f"using {len(tuned)} tuned anchors from anchors.json")

    def params(short, t, h, c, e, r):
        if short in tuned:
            a = tuned[short]
            return {k: float(a[k]) for k in ("temperature", "humidity",
                                             "continentalness", "erosion", "ridges")}
        return {"temperature": t, "humidity": h, "continentalness": c,
                "erosion": e, "ridges": r}

    for short, t, h, c, e, r, off in OWN:
        entries.append({
            "biome": f"{BUNDLE}:{short}", "type": "own", "render": f"{BUNDLE}:{short}",
            "parameters": params(short, t, h, c, e, r),
            "offset": off,
        })
    for short, t, h, c, e, r in VANILLA:
        entries.append({
            "biome": f"minecraft:{short}", "type": "vanilla", "render": f"{BUNDLE}:{short}",
            "parameters": params(short, t, h, c, e, r),
            "offset": 0.0,
        })

    for short, *_ in VANILLA:
        missing = [name for name, table in
                   (("surface", SURFACE_OF), ("tree", TREE_OF), ("tone", TONE_OF))
                   if short not in table]
        if missing:
            raise SystemExit(f"vanilla biome {short}: missing mapping(s) {missing}")

    for short, *_ in VANILLA:
        if short not in defaults:
            sky, temp, downfall, precip, spawn = COLOR[TONE_OF[short]]
            defaults[short] = {
                "precipitation": precip,
                "temperature": temp,
                "downfall": downfall,
                "sky_color": sky,
                "fog_color": FOG,
                "water_color": 4159204,
                "water_fog_color": 329011,
                "spawn_profile": spawn,
            }
    for short, *_ in OWN:
        defaults.setdefault(short, defaults["highlands"])

    write("biomes.json", {
        "biomes": entries,
        "own_biome_defaults": defaults,
        "spawn_profiles": profiles,
    })

    # --- surface -----------------------------------------------------------
    surface = load("surface.json")
    by_biome = {}
    for short, t, h, c, e, r, off in OWN:
        by_biome[short] = dict(surface["by_biome"].get(short, surface["default"]))
    for short, *_ in VANILLA:
        key = SURFACE_OF[short]
        if key == "snowy":
            by_biome[short] = {"top": "minecraft:snow_block", "filler": "minecraft:dirt"}
        else:
            top, filler = SURFACE[key]
            by_biome[short] = {"top": top, "filler": filler}
    surface["by_biome"] = by_biome
    write("surface.json", surface)

    # --- features ----------------------------------------------------------
    features = load("features.json")
    biomes = {}
    for short, t, h, c, e, r, off in OWN:
        if short in features["biomes"]:
            biomes[short] = features["biomes"][short]
    for short, *_ in VANILLA:
        steps = {"6": list(ORES)}
        steps.update(TREES[TREE_OF[short]])
        biomes[short] = steps
    features["biomes"] = biomes
    # The copied configured/placed features still name the previous bundle's
    # namespace. Rebrand them, otherwise every placed feature points at an id
    # that does not exist in this bundle and the build refuses to emit.
    for section in ("configured", "placed"):
        for name, body in list(features.get(section, {}).items()):
            features[section][name] = json.loads(
                json.dumps(body).replace("twg_v3:", f"{BUNDLE}:"))
    features["note"] = (features.get("note", "")
                        .replace("twg_v2", BUNDLE).replace("twg_v3", BUNDLE))
    write("features.json", features)

    # --- structures --------------------------------------------------------
    write("structures.json", build_structures())

    structures = build_structures()
    print(f"wrote {DST}: {len(entries)} biomes ({len(OWN)} own + {len(VANILLA)} vanilla), "
          f"{len(structures['structures'])} structures in "
          f"{len(structures['structure_sets'])} sets")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
