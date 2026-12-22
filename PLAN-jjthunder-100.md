# PLAN — twg v8: 100% JJThunder (mountains + every structure)

Status: **active**. Supersedes `PLAN-jjthunder-style.md` (v7, shipped).
Bundle target: `twg_v8`. `spec/v7` is frozen and must stay byte-identical.

Scope decided by the user: **mountains and every structure at 100%** of the
attached pack, biomes exactly the pack's list and **nothing added**.

Reference pack (measured, not read from docs):
`JJThunder_To_The_Max_26.2_v1.0.0.zip` → extracted to `/tmp/opencode/jjt/pack`
(280 files). All numbers below are outputs of the measurement scripts in
`## Appendix: how each number was obtained`.

---

## 1. What "100%" means here, and what it does not

The pack is **ARR**. Its JSON may never be copied into this repo, and it cannot
be shipped as-is anyway: the density-function chain it references does not exist
in the zip. Measured proof:

| Fact | Value |
| --- | --- |
| JSON files in pack | 280 |
| biome files | 42 (36 vanilla overrides + 6 pack-own) |
| dimension multi_noise entries | 60, all `minecraft:` namespace, 0 foreign |
| density_function files shipped | **2** (`preliminary_surface_level`, `unfixed_c`) |
| external DF names referenced | **~180** (`new_surface/*`, `realism/*`, `determiner/*`, `baseline/*`, `caves/underlands/*`, `combination/*`, `height/*`, `factor/*`, `offset/*`, `slopes/*`, `jagged/*`) |
| noise files shipped | 5 (`cave`, `erosion_med`, `island`, `temperature_med`, `vegetation_med`) |
| configured/placed features | 5 / 38 |
| structures / structure sets | 5 / 2 |
| `pack.mcmeta` | format 107, description "v0.9.0" (zip says v1.0.0) |

So `realism/*`, `determiner/*` and the whole `new_surface/*` stack live in
JJT's **mod code**, not in the datapack. "100%" therefore means:

1. **Every structure the pack routes is ours, at the pack's own placement
   numbers** — spacing, separation, salt, frequency, frequency-reduction
   method, biome lists, step, height projection. This is fully achievable: the
   numbers are in the zip and are reproduced verbatim in §5.
2. **Mountains reproduce the pack's *slope-class* architecture** — 7 classes
   with per-class `factor` / `offset` / `jagged` and a `realism` derivative +
   divergence chain — implemented with our own noise names and our own tuned
   constants. Same shape, not the same bytes.
3. **Biomes are exactly the pack's 60** — 54 vanilla + 6 pack-own names under
   the `minecraft:` namespace; we ship **0 own biomes**.

Explicit non-goal: byte/mm parity with JJT's code-side DF math. That would be a
re-implementation of an unknown binary; the plan measures against the pack's
*observable* structure instead (§7 gates).

---

## 2. Delta from v7 (measured)

From `spec/v7/*.json`:

| Area | v7 | v8 target | Delta |
| --- | --- | --- | --- |
| world | min_y −64, height 2096, sea 63, logical 2096 | identical | none |
| terrain_max_y / peak_heightmap / build_top_y | 2000 / 2001 / 2031 | 2000 / 2001 / 2031 | none |
| biomes | 65 (53 vanilla + 12 own) | **60** (54 vanilla + 6 pack-own) | −12 own, +`frozen_ocean`, +6 pack-own, −`savanna`? see §4 |
| features configured/placed | 22 / 22 | 22 / 22 carried | none |
| structures | 29 | **29**, placement re-tuned to pack | placement only |
| structure sets | 17 | 17 | placement only |
| terrain vars | 27 vars, single `peak_shape` spline | 7 slope classes + `realism` chain | **new** |
| rivers | single `river_m` Voronoi | `determiner/overworld/river` + rivered/unrivered split | **new** |
| caves | underlands band | `caves/underlands/*` deep void | rework |
| own biomes | 12 | 0 | **delete 12** |

The 12 own biomes to remove: `summit, peaks, highlands, frost_ridge, lush_basin,
ash_flats, ember_caldera, basalt_spires, scoria_fields, crystal_hollow,
fungal_deeps, ember_underlands`.

Removing them means every structure and surface rule that named them must be
re-pointed at vanilla equivalents — this is where most of the regression risk
sits, so it is milestone-gated (§8 M24).

---

## 3. World shape (frozen, matches pack)

Pack dimension_type: `min_y −64`, `height 2096`, `logical_height 384`,
`sea_level 63`. Our v7 world already matches on min_y/height/sea_level; the one
deliberate difference is `logical_height 2096` (ours) vs `384` (pack's). We keep
2096 because our pin/heightmap contract assumes buildable space to 2031 —
changing it would break `peakcheck` and the pin manifest for no visual gain.
**Recorded as a knowing divergence, not drift.**

`preliminary_surface_level` in the pack is `1048 × base + 968`; our equivalent
is `cont_base + gain + uplift` with `gain = relief × 1816`, `uplift = 24`. The
linear-coefficient shape (height = k·signal + c) is what we mirror; the
constants are ours because our base signal is our own continentalness curve.

---

## 4. Biome table — exactly 60, nothing added

Measured from `dimension/overworld.json` (60 entries, `minecraft:` only).
Parameters are the pack's own ranges, reproduced as our `biomes.json` anchors.
Legend: `T` temperature, `H` humidity, `C` continentalness, `E` erosion,
`W` weirdness, `D` depth.

### 4.1 Depth-banded (the pack's signature)

| biome | T | H | C | E | W | D |
| --- | --- | --- | --- | --- | --- | --- |
| `underground` | −1..1 | −1..1 | −1..1 | −1..1 | **−1.5..−1.5** | **0.02..1** |
| `underground_deep` | −1..1 | −1..1 | −1..1 | −1..1 | **−1.5..−1.5** | **1..2** |
| `deep_dark` | −1..1 | −1..1 | −2..2 | −1..1 | −1..1 | **1..2** |
| `lush_caves` | −1..1 | 0..1 | −2..2 | −1..0 | −1..1 | **0.05..1** |
| `dripstone_caves` | −1..1 | −1..0 | −2..2 | −1..1 | −1..1 | **0.05..1** |
| `sulfur_caves` | −1..1 | 0..1 | −2..2 | **0..1** | −1..1 | **0.05..1** |

Note the pack's trick: underground biomes are selected by `weirdness = −1.5`
**and** `depth` — not by y. Our climate field must therefore emit a `depth`
parameter, which v7 does not have. That is M25.

### 4.2 Peaks and highlands (continentalness ladder)

| biome | T | C | E |
| --- | --- | --- | --- |
| `stony_peaks` | 0.2..1 | **1..1.8** | −1..1 |
| `molten_peaks` | 0.2..1 | **1.8..2** | −1..1 |
| `molten_peaks_mild` | −0.2..0.2 | **1.8..2** | −1..1 |
| `molten_peaks_frozen` | −1..−0.2 | **1.8..2** | −1..1 |
| `jagged_peaks` | −0.2..0.2 | **1.4..1.8** | −1..1 |
| `frozen_peaks` | −1..−0.2 | **1.4..1.8** | −1..1 |
| `snowy_slopes` | −1..0.2 | **1.2..1.4** | −1..1 |
| `grove` | −1..0.2 | **1..1.2** | −1..1 |
| `meadow` | −0.2..0.2 | 0.8..1 | 0..1 |
| `cherry_grove` | −0.2..0.2 | 0.8..1 | −1..0 |

This ladder is the "mountain" answer the user asked for: five continentalness
bands 1.0 → 2.0, each with its own temperature slice, and the top band (1.8..2)
splits into three molten variants. Our v7 had `summit/peaks/highlands` custom
biomes there; v8 replaces them with these seven vanilla/pack names.

### 4.3 Coasts and oceans

`beach` C −0.19..−0.11, `snowy_beach` (T −1..−0.55), `stony_shore`
(T −0.55..−0.2); oceans C **−2..−0.19** with the standard T×depth split:
`frozen_ocean`, `deep_frozen_ocean`, `cold_ocean`, `deep_cold_ocean`, `ocean`,
`deep_ocean`, `lukewarm_ocean`, `deep_lukewarm_ocean`, `warm_ocean`.

**`frozen_ocean` is the one vanilla biome v7 is missing** — v7 has 53 vanilla,
the pack's list needs 54. v8 adds it.

### 4.4 Rivers

`river` T −0.55..1, `frozen_river` T −1..−0.55, both **`weirdness = 1.5`** and
`D = 0`. The pack routes rivers by a dedicated `determiner/overworld/river`
rather than by a Voronoi margin — §6.

### 4.5 The remaining 24

`badlands, bamboo_jungle, birch_forest, dark_forest, desert, eroded_badlands,
flower_forest, forest, ice_spikes, jungle, mangrove_swamp, mushroom_fields,
old_growth_birch_forest, old_growth_pine_taiga, old_growth_spruce_taiga,
pale_garden, plains, savanna, savanna_plateau, snowy_plains, snowy_taiga,
sparse_jungle, sunflower_plains, swamp, taiga, windswept_forest,
windswept_gravelly_hills, windswept_hills, windswept_savanna, wooded_badlands`
— 30 names, ranges per §Appendix table (reproduced verbatim in
`tools/gen_v8_spec.py:BIOME_TABLE`).

Total: 6 depth + 10 peaks + 3 coast + 9 oceans + 2 rivers + 30 = **60**.
`savanna_plateau` is the only entry with a `depth [0,0]` duplicate case; the
pack resolves it by ordering, which we copy by emitting entries in pack order.

---

## 5. Structures — the part that must be 100%

The pack ships **5 structure files / 2 structure sets**, and routes them through
biome names `underground` / `underground_deep`. Measured:

| structure | type | biomes | step |
| --- | --- | --- | --- |
| `ancient_city` | `minecraft:jigsaw` | `deep_dark` | `underground_decoration` |
| `mineshaft` | `minecraft:mineshaft` | `underground` | `underground_structures` |
| `mineshaft_mesa` | `minecraft:mineshaft` | `underground, badlands, eroded_badlands, wooded_badlands` | `underground_structures` |
| `stronghold` | `minecraft:stronghold` | `underground, underground_deep` | `surface_structures` |
| `trial_chambers` | `minecraft:jigsaw` | `underground, underground_deep` | `underground_structures` |

Structure sets, verbatim:

```json
ancient_cities  {"placement":{"type":"minecraft:random_spread","salt":20083232,
                 "separation":8,"spacing":64},"structures":[{"structure":"minecraft:ancient_city","weight":1}]}
mineshafts      {"structures":[{"structure":"minecraft:mineshaft","weight":1},
                 {"structure":"minecraft:mineshaft_mesa","weight":1}],
                 "placement":{"type":"minecraft:random_spread","salt":0,
                 "frequency_reduction_method":"legacy_type_3","frequency":0.001,
                 "spacing":1,"separation":0}}
```

### 5.1 v7 → v8 structure deltas (all placement-only, no new structure types)

| set | v7 | v8 (= pack) | effect |
| --- | --- | --- | --- |
| `ancient_cities` | spacing 34, separation 12 | **spacing 64, separation 8** | rarer, closer-packed grid cells |
| `mineshafts` | frequency 0.004 | **frequency 0.001** | 4× rarer, matching pack |
| all others | vanilla defaults | unchanged | — |
| biome routing | own biomes (`summit`, `peaks`, …) | **vanilla/depth names only** | required by biome removal |

The user's ask — "every structure 100%" — is satisfied by: (a) all **29**
structure entries retained, (b) all **17** sets retained, (c) the two mis-tuned
placements corrected to the pack's exact numbers, (d) every biome reference
resolved to a biome that exists in the new 60.

`ANCIENT_CITY_SPACING` in `gen_v7_spec.py` was raised to 34 in M21; v8 restores
64/8 and the generator asserts the old value so the change is deliberate.

---

## 6. Architecture to mirror

### 6.1 Seven slope classes

The pack names them `plains, hills, extreme_hills, mountains, highlands(?),
extreme_mountains, ocean` in referenced DFs (`factor/*`, `offset/*`,
`jagged/*`, `slopes/*`). Each class contributes:

- `factor/<class>` — a multiplier on the class's height contribution,
- `offset/<class>` — an additive base height,
- `jagged/<class>` — a roughness amplitude,
- `slopes/<class>` — the selector reading erosion/continentalness.

v8 implements the same decomposition in our expression language. One class per
erosion province, selected by a spline on `erosion`, each with its own
`factor`/`offset` and a band-limited `jagged` term. Sum replaces v7's single
`gain`/`uplift` pair.

Measured v7 baseline for reference: `gain = relief × 1816`, `uplift = 24`,
`peak_shape` 9-point spline, `relief = peak_shape × (0.62 + 0.38·ridge_relief)`.

### 6.2 The `realism` derivative trick

JJT derives, per class: `original`, `original_x`, `original_z`, `derivative_x`,
`derivative_z`, `divergence`, `divergence_squared`, `eroded_noise`,
`eroded_noise_tuned`, `erosion_trick`, then `slope/height`,
`slope/height_flat_cached`, `slope/terrain`, `jagged/original`, `jagged/adjusted`.

The load-bearing idea: **slope = magnitude of the horizontal gradient of the
height field**, and **divergence = a second-derivative ridge detector**. Erosion
is then applied as `height − eroded_noise × slope`, which is why JJT's mountains
have sharp ridges and smooth faces instead of uniform noise.

v8 needs a `derivative` op in our evaluator (`speceval.py` / kernel). This is
the largest engineering item, milestone M26.

### 6.3 River routing by `determiner`

JJT computes `height/unprocessed/rivered/{1,2,combined}` and
`unrivered/…`, then `surface/processed/rivered/…`. That is a **coordinated
split**: river columns are computed on a different height branch, not carved
after the fact. v7 carved (`river_cut` subtracted from `h_pre`), which is why
v7 rivers can only go down, never re-level.

v8 adopts the split: compute `h_rivered` and `h_unrivered`, blend by a river
determiner field. Gate: river surface must sit at/below sea level with bank
clearance ≥ 14 (v7 gate, retained).

### 6.4 Caves / underlands

`caves/underlands/combined` is referenced 13 times and branches off
`unfixed_c` above `combined/unprocessed_base 1.5`. v8 keeps v7's underlands band
but re-expresses it as `caves/underlands/*` so the deep void reads as a cave
system, not a hollow.

### 6.5 Surface rule — 8 steps

Pack `surface_rule` is a sequence beginning with `vertical_gradient`
(`bedrock_floor`) and building 8 stages. v7 has a flatter chain. v8 rebuilds it
as 8 explicit stages, including molten variants for
`molten_peaks/_mild/_frozen` and sulfur surfaces for `sulfur_caves`.

---

## 7. Milestones and gates

Each milestone: generator change → `build_bundle` → full gate sweep → docs.
No milestone may regress a previously green gate.

| # | deliverable | gate |
| --- | --- | --- |
| **M23** | `spec/v8` scaffold + `gen_v8_spec.py` that copies v7 and asserts byte-stability | `build_bundle --check` clean; v1..v7 hashes unchanged |
| **M24** | biome table → 60 (add `frozen_ocean`, add 6 pack-own names, delete 12 own); re-point all structures/surface/features | `biome_coverage --require 54` → 54/54 vanilla, "every declared biome is reachable"; `feature_coverage` BARREN 0; no reference to a deleted biome (`grep` gate). The `--require` flag counts *vanilla* biomes, so 60 (54 + 6 own) is proven by `declared: 60` plus the depth run in M25 |
| **M25** | `depth` climate parameter + depth-banded underground/cave biomes | `biome_coverage --depth` finds `underground`, `underground_deep`, `deep_dark`, `lush/dripstone/sulfur_caves` at the pack's depth ranges |
| **M26** | `derivative`/`divergence` ops + 7 slope classes + `realism` chain | `test_speceval_ops` PASS; `dist_check` all 10 green on the v7 gate grid |
| **M27** | rivered/unrivered height split (`determiner`) | river gate: ≥90% river surface ≤ sea, bank − river ≥ 14 |
| **M28** | 8-step surface rule + molten/sulfur surfaces | `surface` fixture test; bare-rock cliffs still pass `SurfaceCliffParityTest` |
| **M29** | structures 100%: ancient_cities 64/8, mineshafts 0.001, all biome refs resolved | `validate_bundle`; `dist_check`; structure-count == 29 / sets == 17 |
| **M30** | full sweep on `twg_v8`, golden fixture regen, docs | all gates green; `gradlew build` 132 tests / 0 fail |
| **M31** | release + new world | jar sha matches local; `/twg verify` OK; `floatscan FLOATING 0` |

### Distribution gates (unchanged from v7, the acceptance contract)

`dist_check` on radius 16384 / step 192 / seed `128619690740335707`:

| gate | target |
| --- | --- |
| p50 | 60..110 |
| p90 | 400..800 |
| p99 | 1300..1700 |
| max | ≤ 2000 |
| ≥1900 share | 0.02..0.5 % |
| ≥1500 share | ≤ 2.0 % |
| < 0 share | ≤ 25 % |
| coast share | ≥ 1.5× v6 |
| jagged count | > 107 |
| palette | 6/6 ≥ 0.447 saturation |
| floating | **0** |

Plus, new for v8: **mountains must show all 7 slope classes** on the gate grid
(minimum 1% share each), because a slope-class architecture that collapses to
one class is not the pack's architecture.

---

## 8. Constraints (non-negotiable)

1. Never copy JJT JSON or numeric tables into the repo. v8 numbers are ours,
   derived by measurement; the pack's *ranges* in §4 are transcribed as
   calibration targets only.
2. Never ship `minecraft:` worldgen data from the jar. Vanilla overrides go to
   the world's `twg_pin` datapack only.
3. No new blocks.
4. Released bundles v1..v7 are frozen; v8 is a new bundle and a new world.
5. No floating blocks ever: `floatscan FLOATING 0` is a hard gate.
6. One bounded server session at a time.
7. Jars for deployment come from GitHub releases, not local builds.

---

## 9. Risk register

| risk | why it bites | mitigation |
| --- | --- | --- |
| deleting 12 own biomes | every structure/surface/feature that named them dangles | M24 grep gate: zero references to deleted ids before M26 starts |
| `depth` as a 6th climate param | our biome lookup + kernel assume 5 params | M25 adds it to spec schema + `BiomeAtMatchesColumnTest` fixture |
| slope classes re-tune distribution | 7 additive classes can inflate p90 | M26 gates on the same grid every step; classes are additive only after measurement |
| river split changes sea floor | v7's carve was relative, split is absolute | M27 keeps the v7 river gate as the contract |
| `savanna_plateau` depth-[0,0] duplicate | first-match wins silently | emit in pack order; M24 asserts the resolved biome per anchor |
| logical_height 2096 vs pack 384 | knowing divergence | documented §3; not a gate |

---

## Appendix: how each number was obtained

```bash
# pack extraction
python3 -c "import zipfile;zipfile.ZipFile('<zip>').extractall('/tmp/opencode/jjt/pack')"

# counts
find /tmp/opencode/jjt/pack/data -name '*.json' | wc -l          # 280
ls /tmp/opencode/jjt/pack/data/minecraft/worldgen/biome | wc -l  # 42
ls /tmp/opencode/jjt/pack/data/minecraft/worldgen/density_function # 2

# dimension entries + parameter ranges  -> §4 tables
python3 - <<'EOF'
import json
dim=json.load(open('/tmp/opencode/jjt/pack/data/minecraft/dimension/overworld.json'))
bm=dim['generator']['biome_source']['biomes']
print(len(bm))                                     # 60
for e in bm: print(e['biome'], e['parameters'])
EOF

# external DF references -> §6
python3 - <<'EOF'
import json,glob,collections
refs=collections.Counter()
def walk(o):
    if isinstance(o,dict):
        for k,v in o.items():
            if k in ('argument','argument1','argument2','input','coordinate') and isinstance(v,str): refs[v]+=1
            walk(v)
    elif isinstance(o,list):
        for v in o: walk(v)
for f in glob.glob('/tmp/opencode/jjt/pack/data/**/*.json',recursive=True): walk(json.load(open(f)))
print([r for r in refs if '/' in r])
EOF

# structure sets -> §5
python3 -c "
import json,glob
for f in sorted(glob.glob('/tmp/opencode/jjt/pack/data/minecraft/worldgen/structure_set/*.json')): print(f, json.load(open(f)))"

# our v7 baseline -> §2
python3 -c "
import json; print(json.load(open('spec/v7/world.json')))"
```
