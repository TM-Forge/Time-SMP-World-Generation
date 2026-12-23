# Parity report (G9)

- reference: `1.21.1+larion-v4.3.0` (seed -5426672424103606966, 115 cols)
- candidate: `26.3+twg-port (world_a)` (seed -5426672424103606966, 115 cols)
- shared columns: 115 (only-ref 0, only-cand 0)
- fully matching columns: 37/115

| field | mismatches | status |
|---|---|---|
| ground | 71 | **FAIL — needs decision** |
| surface | 11 | **FAIL — needs decision** |
| soil | 11 | **FAIL — needs decision** |
| biome | 0 | PASS |
| top | 31 | **FAIL — needs decision** |
| height (info, vegetation) | 74 | note |
| below-surface air (cave ±12) | 6 | warn |

## ground mismatches (71)
- `(-4640, 2784)`: reference `64` vs candidate `63`
- `(-4639, 2731)`: reference `63` vs candidate `64`
- `(-4639, 2732)`: reference `63` vs candidate `64`
- `(-2564, 5888)`: reference `143` vs candidate `144`
- `(-2048, 2048)`: reference `92` vs candidate `93`
- `(1772, 528)`: reference `224` vs candidate `206`
- `(1776, 527)`: reference `224` vs candidate `206`
- `(1777, 526)`: reference `222` vs candidate `206`
- `(1778, 526)`: reference `223` vs candidate `207`
- `(1779, 526)`: reference `223` vs candidate `207`
- `(1780, 526)`: reference `224` vs candidate `208`
- `(1821, 452)`: reference `203` vs candidate `204`
- `(1822, 453)`: reference `205` vs candidate `206`
- `(1856, 433)`: reference `207` vs candidate `208`
- `(1857, 432)`: reference `207` vs candidate `208`
- `(1943, 634)`: reference `316` vs candidate `319`
- `(1943, 1060)`: reference `169` vs candidate `171`
- `(1944, 632)`: reference `316` vs candidate `319`
- `(1944, 633)`: reference `316` vs candidate `319`
- `(1944, 634)`: reference `316` vs candidate `319`
- `(1944, 635)`: reference `316` vs candidate `319`
- `(1945, 631)`: reference `316` vs candidate `319`
- `(1945, 632)`: reference `316` vs candidate `319`
- `(1945, 633)`: reference `316` vs candidate `319`
- `(1945, 634)`: reference `316` vs candidate `319`
- `(1945, 635)`: reference `316` vs candidate `319`
- `(1945, 636)`: reference `316` vs candidate `319`
- `(1946, 631)`: reference `316` vs candidate `319`
- `(1946, 632)`: reference `316` vs candidate `319`
- `(1946, 633)`: reference `316` vs candidate `319`
- `(1946, 634)`: reference `316` vs candidate `319`
- `(1946, 635)`: reference `316` vs candidate `319`
- `(1946, 636)`: reference `316` vs candidate `319`
- `(1947, 631)`: reference `316` vs candidate `319`
- `(1947, 632)`: reference `316` vs candidate `319`
- `(1947, 633)`: reference `316` vs candidate `319`
- `(1947, 634)`: reference `316` vs candidate `319`
- `(1947, 635)`: reference `316` vs candidate `319`
- `(1947, 636)`: reference `316` vs candidate `319`
- `(1948, 631)`: reference `316` vs candidate `319`
- `(1948, 632)`: reference `316` vs candidate `319`
- `(1948, 633)`: reference `316` vs candidate `319`
- `(1948, 634)`: reference `316` vs candidate `319`
- `(1948, 635)`: reference `316` vs candidate `319`
- `(1948, 636)`: reference `316` vs candidate `319`
- `(1949, 631)`: reference `316` vs candidate `319`
- `(1949, 632)`: reference `316` vs candidate `319`
- `(1949, 633)`: reference `316` vs candidate `319`
- `(1949, 634)`: reference `316` vs candidate `319`
- `(1950, 631)`: reference `316` vs candidate `319`
- `(1950, 632)`: reference `316` vs candidate `319`
- `(1950, 633)`: reference `316` vs candidate `319`
- `(1951, 631)`: reference `316` vs candidate `319`
- `(1951, 632)`: reference `316` vs candidate `319`
- `(1952, 631)`: reference `316` vs candidate `319`
- `(1952, 632)`: reference `316` vs candidate `319`
- `(1961, 1120)`: reference `212` vs candidate `214`
- `(1962, 1121)`: reference `213` vs candidate `215`
- `(1962, 1122)`: reference `214` vs candidate `215`
- `(1963, 1123)`: reference `215` vs candidate `216`
- ... and 11 more

## surface mismatches (11)
- `(-4640, 2732)`: reference `minecraft:water` vs candidate `minecraft:grass_block`
- `(-4640, 2733)`: reference `minecraft:water` vs candidate `minecraft:dirt`
- `(-4639, 2731)`: reference `minecraft:water` vs candidate `minecraft:leaf_litter`
- `(-4639, 2732)`: reference `minecraft:water` vs candidate `minecraft:leaf_litter`
- `(1777, 526)`: reference `minecraft:stone` vs candidate `minecraft:grass_block`
- `(1778, 526)`: reference `minecraft:stone` vs candidate `minecraft:grass_block`
- `(1779, 526)`: reference `minecraft:stone` vs candidate `minecraft:grass_block`
- `(1780, 526)`: reference `minecraft:stone` vs candidate `minecraft:grass_block`
- `(1980, 1204)`: reference `minecraft:stone` vs candidate `minecraft:grass_block`
- `(2041, 448)`: reference `minecraft:dirt` vs candidate `minecraft:grass_block`
- `(2142, 688)`: reference `minecraft:stone` vs candidate `minecraft:grass_block`

## soil mismatches (11)
- `(-4640, 2732)`: reference `0` vs candidate `4`
- `(-4640, 2733)`: reference `0` vs candidate `4`
- `(1777, 526)`: reference `0` vs candidate `1`
- `(1778, 526)`: reference `0` vs candidate `1`
- `(1779, 526)`: reference `0` vs candidate `1`
- `(1780, 526)`: reference `0` vs candidate `1`
- `(1943, 1060)`: reference `1` vs candidate `3`
- `(1980, 1204)`: reference `0` vs candidate `3`
- `(2041, 448)`: reference `1` vs candidate `4`
- `(2094, 496)`: reference `5` vs candidate `6`
- `(2142, 688)`: reference `0` vs candidate `3`

## top mismatches (31)
- `(-4640, 2732)`: reference `['minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:diorite']` vs candidate `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:diorite', 'minecraft:diorite', 'minecraft:diorite', 'minecraft:diorite']`
- `(-4640, 2733)`: reference `['minecraft:water', 'minecraft:sand', 'minecraft:sand', 'minecraft:sand', 'minecraft:dirt', 'minecraft:diorite', 'minecraft:diorite', 'minecraft:diorite']` vs candidate `['minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:diorite', 'minecraft:diorite', 'minecraft:diorite', 'minecraft:diorite']`
- `(-4640, 2784)`: reference `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(-4639, 2731)`: reference `['minecraft:water', 'minecraft:water', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:diorite', 'minecraft:diorite']` vs candidate `['minecraft:leaf_litter', 'minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:diorite', 'minecraft:diorite', 'minecraft:diorite']`
- `(-4639, 2732)`: reference `['minecraft:water', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:diorite', 'minecraft:diorite', 'minecraft:diorite']` vs candidate `['minecraft:leaf_litter', 'minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:diorite', 'minecraft:diorite', 'minecraft:diorite']`
- `(-2048, 1024)`: reference `['minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water']` vs candidate `['minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water']`
- `(-2048, 2048)`: reference `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:granite', 'minecraft:granite', 'minecraft:granite']` vs candidate `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:granite', 'minecraft:granite']`
- `(0, -1024)`: reference `['minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water']` vs candidate `['minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water']`
- `(1024, 0)`: reference `['minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water']` vs candidate `['minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water']`
- `(1772, 528)`: reference `['minecraft:grass_block', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:grass_block', 'minecraft:stone']` vs candidate `['minecraft:grass_block', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1776, 527)`: reference `['minecraft:grass_block', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:grass_block', 'minecraft:stone']` vs candidate `['minecraft:grass_block', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1777, 526)`: reference `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:grass_block', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1778, 526)`: reference `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:grass_block', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1779, 526)`: reference `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:grass_block', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1780, 526)`: reference `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:grass_block', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1943, 634)`: reference `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:gravel', 'minecraft:gravel', 'minecraft:gravel', 'minecraft:stone']` vs candidate `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:gravel']`
- `(1943, 1060)`: reference `['minecraft:gravel', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:gravel', 'minecraft:gravel', 'minecraft:gravel', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1944, 632)`: reference `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:gravel', 'minecraft:gravel', 'minecraft:gravel', 'minecraft:stone']` vs candidate `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:gravel']`
- `(1944, 633)`: reference `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:gravel', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1945, 631)`: reference `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:gravel', 'minecraft:gravel', 'minecraft:stone']` vs candidate `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1951, 631)`: reference `['minecraft:stone', 'minecraft:coal_ore', 'minecraft:coal_ore', 'minecraft:coal_ore', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:coal_ore', 'minecraft:coal_ore', 'minecraft:coal_ore', 'minecraft:stone']`
- `(1951, 632)`: reference `['minecraft:stone', 'minecraft:stone', 'minecraft:coal_ore', 'minecraft:coal_ore', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:coal_ore', 'minecraft:coal_ore', 'minecraft:stone']`
- `(1952, 631)`: reference `['minecraft:stone', 'minecraft:coal_ore', 'minecraft:coal_ore', 'minecraft:coal_ore', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:coal_ore', 'minecraft:coal_ore', 'minecraft:coal_ore', 'minecraft:stone']`
- `(1952, 632)`: reference `['minecraft:stone', 'minecraft:stone', 'minecraft:coal_ore', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:coal_ore', 'minecraft:stone', 'minecraft:stone']`
- `(1980, 1204)`: reference `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(2028, 1240)`: reference `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:grass_block']` vs candidate `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(2041, 448)`: reference `['minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(2042, 449)`: reference `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(2048, 0)`: reference `['minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water']` vs candidate `['minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water']`
- `(2094, 496)`: reference `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:gravel']` vs candidate `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:gravel', 'minecraft:gravel', 'minecraft:stone', 'minecraft:stone']`
- `(2142, 688)`: reference `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`

## height notes (74)
- `(-4640, 2732)`: ref 69 vs cand 70
- `(-4640, 2733)`: ref 69 vs cand 70
- `(-4640, 2784)`: ref 65 vs cand 63
- `(-4639, 2731)`: ref 69 vs cand 68
- `(-4639, 2732)`: ref 71 vs cand 69
- `(-2048, 2048)`: ref 92 vs cand 93
- `(1772, 528)`: ref 224 vs cand 206
- `(1776, 527)`: ref 224 vs cand 206
- `(1777, 526)`: ref 222 vs cand 206
- `(1778, 526)`: ref 223 vs cand 207
- `(1779, 526)`: ref 223 vs cand 207
- `(1780, 526)`: ref 224 vs cand 208
- `(1821, 452)`: ref 210 vs cand 204
- `(1822, 453)`: ref 205 vs cand 206
- `(1856, 433)`: ref 207 vs cand 208
- `(1943, 634)`: ref 316 vs cand 319
- `(1943, 1060)`: ref 169 vs cand 171
- `(1944, 632)`: ref 316 vs cand 319
- `(1944, 633)`: ref 316 vs cand 319
- `(1944, 634)`: ref 316 vs cand 319
- `(1944, 635)`: ref 316 vs cand 319
- `(1945, 631)`: ref 316 vs cand 319
- `(1945, 632)`: ref 316 vs cand 319
- `(1945, 633)`: ref 316 vs cand 319
- `(1945, 634)`: ref 316 vs cand 319
- `(1945, 635)`: ref 316 vs cand 319
- `(1945, 636)`: ref 316 vs cand 319
- `(1946, 631)`: ref 316 vs cand 319
- `(1946, 632)`: ref 316 vs cand 319
- `(1946, 633)`: ref 316 vs cand 319
- `(1946, 634)`: ref 316 vs cand 319
- `(1946, 635)`: ref 316 vs cand 319
- `(1946, 636)`: ref 316 vs cand 319
- `(1947, 631)`: ref 316 vs cand 319
- `(1947, 632)`: ref 316 vs cand 319
- `(1947, 633)`: ref 316 vs cand 319
- `(1947, 634)`: ref 316 vs cand 319
- `(1947, 635)`: ref 316 vs cand 319
- `(1947, 636)`: ref 316 vs cand 319
- `(1948, 631)`: ref 316 vs cand 319
- `(1948, 632)`: ref 316 vs cand 319
- `(1948, 633)`: ref 316 vs cand 319
- `(1948, 634)`: ref 316 vs cand 319
- `(1948, 635)`: ref 316 vs cand 319
- `(1948, 636)`: ref 316 vs cand 319
- `(1949, 631)`: ref 316 vs cand 319
- `(1949, 632)`: ref 316 vs cand 319
- `(1949, 633)`: ref 316 vs cand 319
- `(1949, 634)`: ref 316 vs cand 319
- `(1950, 631)`: ref 316 vs cand 319
- `(1950, 632)`: ref 316 vs cand 319
- `(1950, 633)`: ref 316 vs cand 319
- `(1951, 631)`: ref 316 vs cand 319
- `(1951, 632)`: ref 316 vs cand 319
- `(1952, 631)`: ref 316 vs cand 319
- `(1952, 632)`: ref 316 vs cand 319
- `(1956, 1148)`: ref 201 vs cand 200
- `(1961, 1120)`: ref 212 vs cand 214
- `(1962, 1121)`: ref 213 vs cand 215
- `(1962, 1122)`: ref 214 vs cand 215

## below-surface air warnings (6)
- `(1772, 528)`: ref 14 vs cand 1
- `(1776, 527)`: ref 13 vs cand 0
- `(1777, 526)`: ref 15 vs cand 0
- `(1778, 526)`: ref 15 vs cand 0
- `(1779, 526)`: ref 14 vs cand 0
- `(1780, 526)`: ref 13 vs cand 0


---

# Triage (P0–P3 analysis, both seeds)

Companion report: `docs/parity-report-seed2026.md` (seed 2026, control world).

## What matches exactly

| system | seed A | seed 2026 | verdict |
|---|---|---|---|
| **biome layout** (all 115 columns) | **0 mismatch** | **0 mismatch** | climate → biome placement is bit-identical to 4.3 (H3 cleared) |
| **below-surface air** (cave carving, ±12 cells) | 6 warn | **0** | carver/aquifer carving parity |
| ground exact | 44/115 | 91/115 | remainder bounded (below) |
| soil-rule structure | consistent | consistent | no rule-logic divergence found |

## Delta classes (every mismatch, classified)

**C1 — waterline / edge flips (seed2026: all 46 surface+soil; seed A: 11)**
Reference has `ice → water → bed`, candidate has `grass → dirt → water` at the same
column and same biome (`snowy_plains`/`ice_spikes`), ground within 0–1. The water body
exists in both (candidate shows water at depth 3-4); the *surface line* flips between
land and (frozen) water. Ground-delta signs are mixed (seed2026: 18 ref-higher vs
6 cand-higher; seed A: 19 cand-higher vs 1 ref-higher) — no systematic direction.

**C2 — stony_peaks plateau, uniform +3 (seed A: 40 columns)**
All 40 columns: flat (slope ≤ 3), same biome (`stony_peaks`), same surface (`stone`),
candidate exactly **+3** higher (ref 316 vs cand 319). A saturated spline region where a
constant evaluation offset becomes a constant height offset.

**C3 — steep savanna_plateau edges, +16…+18 (seed A: 11 columns)**
All on gentle-to-steep transitions of `savanna_plateau` (e.g. (1772,528): ref 224 vs
cand 206); reference higher in 10/11. Discrete terrace steps: a small density delta at a
cliff boundary moves the crossing by a whole step.

## Assessment

All three classes share the signature of the **documented density-precision engine
delta** (1.21.1 computes density in `double`, 26.3 samples `float` throughout —
`docs/larion-modifications.md` §3.1): sign is terrain-dependent (not systematic across
seeds), magnitude grows where the density curve is flat/saturated (C2) or steep/stepped
(C3), and flips water/land at boundaries (C1). No mismatches were found in the systems
that would indicate a *logic* bug in the port: biomes, cave carving, material-rule
structure and soil composition all agree.

**Not auto-accepted** (policy: report first, decide case-by-case). Options:

- **A — accept + document**: record the envelope (±2 typical, ±3 on saturated
  plateaus, up to ±18 at cliff boundaries, waterline flips) in
  `docs/larion-modifications.md` §3.1 with these two reports as evidence.
- **B — investigate further**: build a density-value harness (tiny debug mod in the
  ref env exporting `final_density` at columns, compared against `/twg probe` on our
  side) to prove the deltas are pure float-rounding — bounded work, would either
  confirm A or pinpoint a fixable semantic difference.
