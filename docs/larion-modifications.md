# Larion modifications

Time WorldGen ships a port of **[Larion World Generation](https://github.com/ViciousBadger/larion-world-generation)**
by Badgerson, licensed under **Apache License 2.0** (`LICENSE.larion`).

- **Source repo**: <https://github.com/ViciousBadger/larion-world-generation>
- **Base revision (locked)**: tag **`v4.3.0`**, commit **`3d7bcd7331aa7f2d6edeb9e81e446f80817aaee8`**
  (decision D5 — `main` / `4.3.1-dev` is *not* used; upstream has stopped development)
- **Apache-2.0 §4 / README redistribution terms** are satisfied by: this file, `LICENSE.larion`,
  the repo link above, and the author credit in `fabric.mod.json` and `README.md`.

This document lists **every** file that was changed, dropped or added relative to `v4.3.0`, the
reason for each change, and every conversion that was *forced* by the Minecraft 26.3 data schema
(decision D6: everything else must behave exactly like `v4.3.0`).

---

## 1. What was vendored

Everything below is copied from `v4.3.0` with package `com.badgerson.larion` kept intact so the
port stays diffable against upstream.

### 1.1 Unchanged

| Path (relative to `src/main/`) | Note |
|---|---|
| `java/com/badgerson/larion/CommonClass.java` | verbatim |
| `java/com/badgerson/larion/Constants.java` | verbatim — `MOD_ID` stays `larion` because it is the **data namespace** the shipped JSON references |
| `java/com/badgerson/larion/platform/Services.java` | verbatim |
| `java/com/badgerson/larion/platform/services/IPlatformHelper.java` | verbatim |
| `java/com/badgerson/larion/platform/FabricPlatformHelper.java` | verbatim |
| `resources/META-INF/services/com.badgerson.larion.platform.services.IPlatformHelper` | verbatim |
| `resources/data/**` (113 files) | verbatim for M1; schema-converted in M3 — see §4 |

### 1.2 Modified

| Path | Why |
|---|---|
| `java/com/badgerson/larion/LarionMod.java` | 26.3 API: `ResourceLocation` → `Identifier`, `BuiltInRegistries.MATERIAL_CONDITION` → `MATERIAL_CONDITION_TYPE`, `KeyDispatchDataCodec.codec()` → the `MapCodec` itself |
| `java/com/badgerson/larion/SomewhatSteepMaterialCondition.java` | 26.3 moved surface rules to `material.*`: `SurfaceRules.ConditionSource` → `MaterialCondition` (`codec()` + `compile(ctx)`). The condition id `larion:somewhat_steep` is unchanged |
| `java/com/badgerson/larion/density_function_types/Division.java` | `compute(FunctionContext)` → `compileSampler(CompileContext)` (see §3.1) |
| `java/com/badgerson/larion/density_function_types/Sqrt.java` | idem |
| `java/com/badgerson/larion/density_function_types/Signum.java` | idem |
| `java/com/badgerson/larion/density_function_types/Sine.java` | idem |
| `java/com/badgerson/larion/density_function_types/XCoord.java` | idem |
| `java/com/badgerson/larion/density_function_types/ZCoord.java` | idem |
| `java/com/badgerson/larion/density_function_types/FlatDomainWarp.java` | idem |
| `java/com/badgerson/larion/mixin/NoiseChunkGeneratorMixin.java` | retargeted to 26.3 `NoiseBasedChunkGenerator.createFluidPicker` (still `private static`, still hardcodes `bipush -54`). Logic byte-for-byte the same |
| `resources/larion.mixins.json` → `resources/twg.mixins.json` | renamed to the `twg` mod id; `compatibilityLevel` `JAVA_18` → `JAVA_25`; `refmap` key dropped (Fabric Loom supplies the default refmap name) |
| `resources/pack.mcmeta` | rewritten — upstream's `${mod_name}` placeholder and `pack_format: 8` are 1.20-era; 26.3 data packs use `min_format`/`max_format` `121` |

### 1.3 Added (new code, not in upstream)

| Path | Why |
|---|---|
| `java/com/badgerson/larion/SurfaceChunk.java` | thread-local hand-off of the chunk being surface-built — replaces the `MaterialRuleContextMixin` field plumbing (see §3.2) |
| `java/com/badgerson/larion/SlopePredicate.java` | the shared heightmap slope test; upstream had **two** near-identical copies (`SomewhatSteepSlopePredicate` threshold 1, and `SteepSlopePredicateMixin` threshold 3) |
| `java/com/badgerson/larion/mixin/MaterialSystemMixin.java` | new mixin — publishes the chunk (see §3.2) |
| `java/com/badgerson/larion/mixin/SteepConditionMixin.java` | port of `SteepSlopePredicateMixin` (see §3.3) |
| `java/studio/timeandtime/worldgen/TwgMod.java` | our entry point; delegates to `LarionMod` so upstream init stays in one place |

### 1.4 Not ported

| Upstream path | Why |
|---|---|
| `mixin/CaveWorldCarverMixin.java` | **`getCaveBound()` no longer exists in 26.3** — `CaveWorldCarver` is a record and the bound became the `count` field. Replaced by data, see §4.1 |
| `mixin/MaterialRuleContextMixin.java` | no longer needed: 26.3 conditions are compiled per rule evaluation (`MaterialCondition.compile`), so the predicate is built directly instead of being stashed on a context by a constructor hook |
| `mixin/SteepSlopePredicateMixin.java` | its behaviour lives on in `SteepConditionMixin` + `SlopePredicate` (§3.3) |
| `SomewhatSteepSlopePredicate.java` | folded into `SlopePredicate` |
| `MaterialRuleContextExtensions.java` | only existed to hand the predicate from the mixin to `SomewhatSteepMaterialCondition.apply()`; `compile(ctx)` removes the indirection |
| `larion.accesswidener` | **every target is dead in 26.3** — `DensityFunctions.makeCodec`, `DensityFunctions$PureTransformer`, `SurfaceRules`, `SurfaceRules$Context`, `SurfaceRules$LazyXZCondition`, `SurfaceRules$Context$SteepMaterialCondition` and the `blockX`/`blockZ`/`chunk` fields no longer exist (verified with `javap` against the 26.3 merged jar). The port needs no widened members: `blockX()`/`blockZ()` are public accessors, the lazy condition is a public class with a `protected` constructor, and the chunk arrives via `SurfaceChunk` |
| `forge/`, `neoforge/`, `buildSrc/`, `gradle/`, `settings.gradle` | multiloader scaffolding — only `common/` + `fabric/` are used (decision in §3 of the plan) |
| `README.md`, `changelogs/`, `images/` | not redistributed; the 4.2.0 carver rationale is quoted in §5 below as required |

---

## 2. Design rationale for the carver system (quoted from Larion)

Copied verbatim from **`changelogs/4.2.0.md` at tag `v4.3.0`** (upstream's own release notes —
this is the "significant change" statement the Larion README asks redistributors to make).
Commit `3d7bcd7` (tag `v4.3.0`); the cave overhaul section reads:

> **Cave overhaul**
> - The long, huge spaghetti caves have been removed entirely.
> - Heavily increased the amount of classic carver caves as well as how much they are allowed to branch out, creating extremely labyrinthian cave networks.
> - Cheese caves can no longer breach the surface, but can often be found by exploring carver caves.
> - Carver caves can no longer dig though surface blocks like dirt, grass, sand and gravel, meaning they don't create nearly as many holes in the surface. You can still find them by digging past the dirt layer or by looking for exposed stone or terracotta.
> - Added a new rare type of chasm-like cave that can breach the surface and sometimes goes very, very deep underground.
> - Generally fewer flooded caves around rivers and oceans.

Supporting history (from the same file and upstream commits):

- **River tunnels** went through several rounds — removed in v4.2 ("River tunnels are now a rare find, instead most rivers will carve steep saddle valleys in mountainous areas"), re-added and then made common again in v4.3.0.
- **Carver surface protection** was introduced in v4.2 via the `overworld_carver_replaceables` tag and fixed in commit `709c713` *"fix carver replaceables not working in old versions"*. It is **kept** at `v4.3.0`; upstream removed it afterwards in commit `d0d1cf8` *"remove carver replace and change erosiona lot"* on `main` — **not** taken, because we are locked to `v4.3.0`.
- **v4.1.1** fixed "flooded caves below Y55" — retained; it is part of the current flood behaviour.

Every one of these systems is ported. Nothing is dropped (decision D6).

---

## 3. Forced Java conversions (1.21.1 → 26.3)

### 3.1 Density functions: `compute` → `compileSampler`

26.3 replaced `DensityFunction.compute(FunctionContext)` + `fillArray` + `mapAll` + `minValue`/
`maxValue` with:

```java
DensitySampler   compileSampler(CompileContext context);
DensityFunction  rewriteChildren(DfRewriteRule rule);
Interval         range();               // was minValue()/maxValue()
int              domainAxes();          // new concept
MapCodec<?>      codec();               // was KeyDispatchDataCodec
```

All seven custom types (`div`, `sqrt`, `signum`, `sine`, `x`, `z`, `flat_domain_warp`) were
rewritten onto that model. Their JSON field names and ids are unchanged.

Behaviour-preserving choices:

- **Arithmetic stays in double where upstream did** (`Math.sin`, `Math.sqrt`, `Math.signum` are
  evaluated in double and then narrowed), matching upstream's `compute()` exactly.
- `Division` keeps the upstream rule *"divisor == 0 → 0"* and its divide-by-zero guard.
- `Sqrt` keeps the upstream rule *"input <= 0 → 0"*.
- `XCoord`/`ZCoord` keep the upstream `clamp(±30_000_000)` and `Interval.of(-30_000_000, 30_000_000)`.
- `Sine` → `Interval.of(-1, 1)`; `Signum` → `Interval.sign(input)`, which reproduces upstream's
  `signum(min)…signum(max)` bound for every interval.

**New concept — `domainAxes()`.** 26.3 uses it to decide whether a sub-expression can be
evaluated with one coordinate pinned to 0 (`DfRewriteRule.SliceUniformAxes`). Under-declaring
would silently change sampled values, so every custom type declares the **union** of its
children's axes (`FlatDomainWarp` additionally unions `warp_x`/`warp_z`). A union is always an
over-approximation of the true domain; over-declaring only skips an optimisation and never
changes a value. Upstream had no axis concept, so this cannot be made byte-identical — it is
value-identical by construction.

**`range()` vs `minValue()/maxValue()`.** Upstream's `Division.minValue/maxValue` formulas are
not proper interval bounds (they can even produce `min > max`, which `Interval.of` rejects, and
`Math.sqrt` of a negative bound yields `NaN`). They are replaced with real interval arithmetic
(`Interval.div`, `Interval.sign`) and the exact bound implied by each upstream `transform()`
function. Sampled values are unaffected; only bound propagation is now well defined.

**Density precision.** 1.21.1 computed density in `double` and only widened to `float` at the
buffer; 26.3's `DensitySampler.sampleValue` returns `float` throughout. This is a platform-level
change inside Minecraft itself, not a choice — noted here per the Apache-2.0 requirement to
state significant changes.

Measured envelope (gate G9, two seeds × 115 columns against a real 1.21.1 + Larion 4.3.0
reference world — `docs/parity-report.md`):

- **exact**: biome layout 0 mismatches, cave carving 2/0 columns outside tolerance,
  90/115 and ~101/115 columns matching on every field after the (4,4) cell fix;
- **typical**: ground height ±1, dirt-layer thickness ±1, waterline/ice edges flip
  between land and (frozen) water at the density boundary;
- **worst case**: ±2–3 on saturated plateaus (a near-constant density offset becomes a
  constant height offset) and up to ±32 where a *cliff face* shifts discretely —
  `/twg probe` confirmed the rules themselves behave correctly there
  (`above_preliminary_surface` TRUE, stone from the steep/cliff rule as designed);
- signs are mixed across seeds — no systematic bias, i.e. rounding, not logic.

Not fixable from the data side; pinned as the accepted difference (decision: accept +
document, G9 round 2).

### 3.2 Chunk access for the slope conditions

Larion's slope predicates read `WORLD_SURFACE_WG` heights straight off `SurfaceRules.Context.chunk`.
In 26.3 the surface-rule context is `material.MaterialRuleContext`, which **no longer holds a
`ChunkAccess`** — it only exposes `surfaceGradientX/Z`, which `MaterialSystem` computes as the
*two-wide* difference `height(x+1) - height(x-1)`. The predicates need `height(x,z)` against each
individual neighbour, which cannot be reconstructed from those two numbers.

Fix: `MaterialSystemMixin` records the chunk passed to `MaterialSystem.buildSurface(...)` and
`MaterialSystem.topMaterial(...)` in the `SurfaceChunk` thread-local for the duration of the
call. Surface building processes one chunk per worker thread and never re-enters, so a plain
thread local is correct. Reading it outside those two entry points throws a descriptive
`IllegalStateException` rather than silently producing wrong terrain.

This replaces upstream's `MaterialRuleContextMixin` (constructor hook storing a predicate on the
context) + `MaterialRuleContextExtensions` (interface to read it back).

### 3.3 `minecraft:steep` override

Upstream's `SteepSlopePredicateMixin` **replaces** vanilla's steep condition with a symmetric
four-neighbour heightmap test at threshold 3. Vanilla 26.3's `SteepCondition` still uses the
older one-sided gradient test (`surfaceGradientX <= -4 || surfaceGradientZ >= 4`), which
classifies different columns — so the override is ported as `SteepConditionMixin`, which
cancels `SteepCondition.compile` and returns `SlopePredicate(ctx, 3)`.

`larion:somewhat_steep` (threshold 1) is registered as a normal `MaterialCondition` and returns
`SlopePredicate(ctx, 1)`. Both extend Minecraft's own `MaterialRuleContext.LazyXZCondition`, so
the per-(x, z) result caching is identical to vanilla's.

---

## 4. Forced data-schema conversions (1.21.1 → 26.3)

These are the only data changes allowed; everything else must match `v4.3.0` exactly.
The conversion is scripted in **`tools/migrate_larion_data.py`** (auditable, idempotent,
includes the G2 registry + G3 reachability gates).

### 4.1 Carvers — `configured_carver/` → `carver/`, flat config

| 1.21.1 (Larion) | 26.3 | Value used |
|---|---|---|
| path `worldgen/configured_carver/*.json` + `"config": {…}` wrapper | path `worldgen/carver/*.json`, fields at top level | moved + unwrapped |
| mixin `CaveWorldCarver.getCaveBound()` → **40** (vanilla 15) | field `count` (IntProvider). Vanilla 26.3 `cave.json` = `very_biased_to_bottom 0..14`, and `VeryBiasedToBottomInt.sample()` is the same triple-nested `nextInt(nextInt(nextInt(bound)+1)+1)` formula the old method used | **`count: {type: very_biased_to_bottom, min: 0, max: 39}`** |
| config `yScale` | `room_vertical_radius_multiplier` — vanilla 26.3 default `uniform 0.1..0.9` is Larion's value exactly | `uniform 0.1..0.9` |
| `getThickness()` = `2*rand + rand`, 1-in-10 chance of `* (3*rand²+1)` | `thickness` + `weird_thickness_bias` — vanilla 26.3 `trapezoid 0..3 plateau 1` is the distribution of `2*rand+rand`, and `weird_thickness_bias: true` is the 1-in-10 branch | `trapezoid 0..3 plateau 1`, `weird_thickness_bias: true` |
| `lava_level: above_bottom 8` (−120 in a −128 world) | **gone from the codec** — carve-time fluid comes from the aquifer. 26.3 `NoiseBasedChunkGenerator.createFluidPicker` still hardcodes `bipush -54`, so `NoiseChunkGeneratorMixin` still applies | **lava = `minY + 10` = −118.** Side effect: lava floor moves from −120 to −118 (2 blocks) |
| `replaceable: "#minecraft:overworld_carver_replaceables"` (whitelist) | **gone** — 26.3 carves through everything not in the `BlockTags.UNCARVABLE` **blacklist** | override `data/minecraft/tags/block(s)/uncarvable.json` with `replace: true` (see §4.2) |
| `debug_settings` | `CarverDebugSettings` class removed | dropped (debug-only, no behaviour) |

Carver values themselves (`probability`, radius multipliers, `y`) stay exactly as `v4.3.0`.
Implementation: the migration script copies the **vanilla 26.3** `cave.json` /
`cave_extra_underground.json` (guaranteeing a valid 26.3 field set) and patches only Larion's
values:

| field | cave.json | cave_extra_underground.json |
|---|---|---|
| `probability` | `0.2` (vanilla 0.15) | `0.12` (vanilla 0.07) |
| `count.max_inclusive` | `39` (vanilla 14) | `39` (vanilla 14) |
| `horizontal_radius_multiplier` | `0.7 .. 1.9` (vanilla 0.7..1.4) | same |
| `vertical_radius_multiplier` | `0.8 .. 1.8` (vanilla 0.8..1.3) | same |
| `y` | `absolute 0 .. 448` (vanilla above_bottom 8..180) | unchanged — vanilla is already `above_bottom 8 .. absolute 47` |

`floor_level`, `room_vertical_radius_multiplier` (= old `yScale`), `thickness`,
`weird_thickness_bias` keep the vanilla values, which are equivalent to the old mechanisms
(table above).

### 4.2 `uncarvable` replaces the carver replaceables whitelist

v4.3.0's `data/minecraft/tags/block/overworld_carver_replaceables.json` and
`data/minecraft/tags/blocks/overworld_carver_replaceables.json` (both kept at `v4.3.0`, both
absent from `main`) list the surface blocks carvers must not dig through. 26.3 has no such tag
and no `replaceable` carver field; the equivalent gate is `BlockTags.UNCARVABLE` consulted by
`NoiseBasedChunkGenerator.applyCarvingMask`. Both tag paths are overridden with
`"replace": true"` so the protection is behaviour-equivalent: bedrock plus every terrain block
upstream's whitelist covered.

The blacklist is derived mechanically: *every block the material rules place before carving,
minus the old whitelist, plus bedrock and the aquifer's lava* (air is deliberately **not**
listed — aquifers must still fill carved air pockets):

```
bedrock, coarse_dirt, dirt, grass_block, gravel, ice, lava, mud, mycelium,
orange_terracotta, podzol, powder_snow, red_sand, sand, snow_block,
terracotta, white_terracotta
```

Blocks the old whitelist covered (stone, deepslate, sandstone, red_sandstone, calcite,
packed_ice, water, ores, …) stay carveable, exactly as in v4.3.0.

### 4.3 `noise_settings/overworld.json`

| 1.21.1 key | 26.3 |
|---|---|
| `aquifers_enabled: true` | `aquifers` **object** (`barrier`, `fluid_level_floodedness`, `fluid_level_spread`, `lava`, `exclusion`, `surface_level`) |
| `surface_rule` | `material_rule` (inline sequence — the `Holder` codec accepts the direct value) |
| `ore_veins_enabled` | removed — ore veins are a `material_rule` node referenced from the rule itself |
| `noise.size_horizontal` / `size_vertical` | removed — `NoiseSettings` in 26.3 is `(min_y, height)` only |
| router `barrier` / `lava` / `fluid_level_floodedness` / `fluid_level_spread` | moved into the `aquifers` object (Larion's modified floodedness/spread formulas kept verbatim) |
| router `vein_gap` / `vein_ridged` / `vein_toggle` | **removed** — 26.3's `NoiseRouter` has no ore slots; replaced by the two vanilla ore-vein material rules (below) |
| router `initial_density_without_jaggedness` | removed from the router — becomes the `preliminary_surface_level` override (§4.6) |
| `"note": …` comments | removed (not part of the codec) |

Exact structure produced:

- **`noise_router`** = the 8 keys 26.3 requires: `temperature`, `vegetation`,
  `final_density` → Larion's `larion:*` refs (as before); `continents`, `erosion`, `depth`,
  `ridges` → Larion's `minecraft:overworld/*` overrides (as before); plus
  `chunk_surface_level` → `minecraft:overworld/chunk_surface_level` (vanilla file — it
  references `minecraft:overworld/preliminary_surface_level`, which we override in §4.6, so
  it needs no edit of its own).
- **`aquifers.exclusion`** and **`aquifers.surface_level`** are copied from vanilla 26.3
  (`surface_level` = `minecraft:overworld/preliminary_surface_level` — our override);
  `barrier`/`lava` keep Larion's inline noise, the two fluid-level formulas keep Larion's
  modified range_choice trees.
- **`material_rule`** = Larion's sequence with the two *vanilla* 26.3 ore-vein rules
  inserted at index 1 and 2 — after the bedrock floor, before the
  `above_preliminary_surface` condition, which is exactly vanilla's position
  (`[bedrock_floor, copper_ore_vein, iron_ore_vein, surface, underground]`).
  Decision O5: those rules use **vanilla** density functions and vanilla ore bands (no
  `worldgen/feature` edits are allowed — biome/feature purity), so ore *composition* follows
  26.3 vanilla while vein *placement* still follows Larion's terrain (`minecraft:overworld/
  depth`/`erosion` are Larion's overrides).
- **`spawn_target`** changes shape: 26.3 is a list of maps *density-function ref → [min,max]*
  (`SpawnTargetPoint.CODEC`). The two entries keep Larion's exact ranges, keyed by the DFs
  the router actually uses: `minecraft:overworld/continents` `[-0.11, 1.0]`,
  `minecraft:overworld/erosion` `[-1.0, 1.0]`, `minecraft:overworld/ridges`
  `[-1.0, -0.16]` / `[0.16, 1.0]`, `larion:overworld/temperature` `[-1.0, 1.0]`,
  `larion:overworld/vegetation` `[-1.0, 1.0]`. The old scalar `depth: 0.0` / `offset: 0.0`
  entries have no slot in 26.3 and are dropped (they were constants that only pinned two
  climate axes to their mid-point).
- **`default_block` / `default_fluid`** become plain strings (`minecraft:stone`,
  `minecraft:water`): 26.3's `BlockState.CODEC` encodes default states as the block id, and
  the old `{"Name": "minecraft:water", "Properties": {"level": "0"}}` is that same default
  state.
- `sea_level: 63`, `disable_mob_generation`, `legacy_random_source` unchanged.

**Block states inside the rules**: 26.3's full block-state JSON is
`{"id": …, "properties": …}` (dispatch key `id`, not `Name`). Every `result_state` map was
converted to that shape; states without properties became plain strings, matching vanilla's
own rules. All property values in the pack are the blocks' default states, so this is a pure
key rename.

### 4.4 Density-function ids and field renames

| 1.21.1 | 26.3 |
|---|---|
| `y_clamped_gradient` (`from_y`/`to_y`) | `gradient` (`axis: "y"`, `from_coordinate`/`to_coordinate`) |
| `flat_cache`, `cache_2d`, `cache_once` | `cache` (single type; the axis behaviour is asserted by the golden column) |
| unary `argument` | `input` (`abs`, `square`, `cube`, `sqrt`, `squeeze`, `half_negative`, `quarter_negative`, `blend_density`, `interpolated`, caches, …) |
| binary `argument1`/`argument2` | `left`/`right` (`add`, `sub`, `mul`, `div`, `min`, `max`) |
| `interpolated` (no cell size) | `interpolated` + **required** `cell_size_xz`/`cell_size_y` — `4`/`8`, the values vanilla 26.3 uses in its own `final_density` |
| `weird_scaled_sampler` | **not needed** — `caves/spaghetti_2d.json` and `caves/noodle.json` are orphans (nothing references them since v4.2 removed them from `final_density`); they are deleted instead |
| `spline` (`coordinate`/`points[].location,value,derivative`) | unchanged |
| `noise` (`noise`/`xz_scale`/`y_scale`), `range_choice`, `clamp`, `blend_density` | unchanged field names |
| `larion:div` (`argument1`/`argument2`), `larion:sine|signum|sqrt` (`argument`), `larion:flat_domain_warp` (`input`/`warp_x`/`warp_z`), `larion:x`/`larion:z` | **unchanged** — these are our own codecs, kept byte-identical to upstream |

### 4.5 `dimension_type/overworld.json` + `overworld_caves.json`

Both files are rewritten as **copies of the vanilla 26.3 files** (which moved the boolean
flags into an `attributes` map and added `timelines`/`default_clock`/`default_clock`) with the
world contract applied: `min_y -128`, `height 640`, `logical_height 640`.
`overworld_caves` keeps vanilla's `has_ceiling: true` (its only difference from
`overworld`).

### 4.6 `preliminary_surface_level` override (world height contract + 4.3 parity)

1.21.1 had no such file — its `initial_density_without_jaggedness` lived in the noise
router and was consumed inline. 26.3 turned that formula into a named density function
(`minecraft:overworld/preliminary_surface_level`, a `find_top_surface` sampler) referenced by
`chunk_surface_level` and `aquifers.surface_level`, so the override moves there:

```json
{
  "type": "minecraft:find_top_surface",
  "density":  { "type": "minecraft:sub",
                "left":  <Larion's initial_density_without_jaggedness, field-renamed per §4.4>,
                "right": 0.390625 },
  "upper_bound": 512,
  "lower_bound": -128,
  "cell_height": 4
}
```

The shape above is not a guess — it is derived from the decompiled **1.21.1**
`NoiseChunk.computePreliminarySurfaceLevel` + `SurfaceRules.Context.getMinSurfaceLevel`
(captured via `:fabric:genSources` in `ref-1211/`), which read:

```java
// NoiseChunk: per16-aligned corner (corners sit on multiples of 16, so the
// QuartPos alignment inside is a no-op at those points)
for (int y = minY + height; y >= minY; y -= cellHeight)          // cellHeight = QuartPos.toBlock(size_vertical) = 4
    if (initialDensityNoJaggedness.compute(x, y, z) > 0.390625)  // <-- threshold
        return y;
// Context: bilinear lerp of the 4 corners of a 16x16 cell, then
minSurfaceLevel = floor(lerp) + surfaceDepth - 8;                // condition: blockY >= minSurfaceLevel
```

Mapping to 26.3, field by field:

| 1.21.1 | 26.3 `find_top_surface` | our value |
|---|---|---|
| start `minY + height` = 512 | `floor(upper_bound / cell) * cell` | `upper_bound: 512` → 512 ✓ |
| step `getCellHeight()` = 4 | `cell_height` | **4** (not vanilla-file's 8 — matches Larion's `size_vertical: 1`) |
| accept `density > 0.390625` | accept `density > 0` | **subtract 0.390625** inside `density` (both strict ⇒ exactly equivalent) |
| stop at `minY` | `lower_bound` | `-128` ✓ |
| 16×16 bilinear lerp of corners | vanilla `chunk_surface_level` = `interpolated(cell_size_xz 16, cell_size_y 1)` of this file | **kept vanilla** — `interpolated` *is* the lerp |
| `floor(...) + surfaceDepth - 8`, `blockY >=` | identical in 26.3 `MaterialRuleContext.getMinSurfaceLevel` | no change |

A first port used `cell_height: 8` and no threshold offset (vanilla's own
`preliminary_surface_level` file uses those because *its* density already folds the
offset in) — that shifted the soil layer several blocks up and made
`above_preliminary_surface` fail on mountain flanks, i.e. **bare-stone terrain**
(the bug in the report pictures). The unit test
`ContractSpecTest.preliminarySurfaceUses1211ParityForm` locks both values.

`chunk_surface_level` itself is **not** overridden: the vanilla file wraps
`preliminary_surface_level` in `interpolated(16, 1)`, which is exactly the 1.21.1 lerp.

### 4.7 Noise parameters (`worldgen/noise/`)

26.3 reworked `NormalNoise.Parameters`: `{"firstOctave": n, "amplitudes": [ … ]}` became
`{"base_octave", "base_amplitude", "octave_count", "amplitude_modifiers"}` (plus optional
`normalize`, default = enabled, which is 1.21.1's behaviour). All 54 `larion:*` noise files
are converted with `NormalNoise.createParity(firstOctave, amplitudes)`'s own math — the
converter Mojang ships for exactly this field change — replicated bit-for-bit in the
migration script (`parity_base_amplitude`): `base_octave = firstOctave`,
`octave_count = len(amplitudes)`, `amplitude_modifiers = amplitudes`,
`base_amplitude = parityNormalizationFactor / newNormalizationFactor`.

---

## 5. What is deliberately untouched

- **All vanilla biomes and their features** (ores, trees, mobs, structures) — decision D2/D6:
  only terrain, caves and biome *layout* come from Larion; the jar ships **no**
  `worldgen/biome` files at all.
- All `larion:*` noise, density-function and material data other than the conversions in §4.

---

## 6. Checklist against the Apache-2.0 redistribution terms

- [x] `LICENSE.larion` — full Apache-2.0 text with the original copyright ("Copyright 2024 Badgerson") shipped in the repo and inside the jar
- [x] Link to the source repository — in this file, `README.md` and `fabric.mod.json`
- [x] Statement of significant changes — this file
- [x] Our own licence (`LICENSE`, GPL-3.0) kept alongside
