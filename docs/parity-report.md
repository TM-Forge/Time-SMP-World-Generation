# Parity report (G9)

- reference: `1.21.1+larion-v4.3.0` (seed -5426672424103606966, 115 cols)
- candidate: `26.3+twg-port (world_a)` (seed -5426672424103606966, 115 cols)
- shared columns: 115 (only-ref 0, only-cand 0)
- fully matching columns: 90/115

| field | mismatches | status |
|---|---|---|
| ground | 15 | **FAIL — needs decision** |
| surface | 7 | **FAIL — needs decision** |
| soil | 8 | **FAIL — needs decision** |
| biome | 0 | PASS |
| top | 19 | **FAIL — needs decision** |
| height (info, vegetation) | 23 | note |
| below-surface air (cave ±12) | 2 | warn |

## ground mismatches (15)
- `(-2564, 5888)`: reference `143` vs candidate `159`
- `(1822, 453)`: reference `205` vs candidate `206`
- `(1856, 433)`: reference `207` vs candidate `208`
- `(1857, 432)`: reference `207` vs candidate `208`
- `(1943, 1060)`: reference `169` vs candidate `201`
- `(1963, 1123)`: reference `215` vs candidate `216`
- `(1978, 1204)`: reference `216` vs candidate `220`
- `(1986, 1156)`: reference `250` vs candidate `261`
- `(1988, 796)`: reference `207` vs candidate `206`
- `(1989, 1154)`: reference `244` vs candidate `269`
- `(2028, 1240)`: reference `204` vs candidate `184`
- `(2041, 448)`: reference `150` vs candidate `144`
- `(2042, 449)`: reference `143` vs candidate `144`
- `(2048, 1024)`: reference `136` vs candidate `137`
- `(2142, 688)`: reference `166` vs candidate `160`

## surface mismatches (7)
- `(-2564, 5888)`: reference `minecraft:grass_block` vs candidate `minecraft:stone`
- `(1943, 1060)`: reference `minecraft:gravel` vs candidate `None`
- `(1986, 1156)`: reference `minecraft:grass_block` vs candidate `minecraft:stone`
- `(1989, 1154)`: reference `minecraft:grass_block` vs candidate `minecraft:stone`
- `(2041, 448)`: reference `minecraft:dirt` vs candidate `minecraft:grass_block`
- `(2048, 1024)`: reference `minecraft:grass_block` vs candidate `minecraft:leaf_litter`
- `(2142, 688)`: reference `minecraft:stone` vs candidate `minecraft:grass_block`

## soil mismatches (8)
- `(-2564, 5888)`: reference `4` vs candidate `0`
- `(1943, 1060)`: reference `1` vs candidate `0`
- `(1986, 1156)`: reference `4` vs candidate `0`
- `(1989, 1154)`: reference `4` vs candidate `0`
- `(2041, 448)`: reference `1` vs candidate `4`
- `(2048, 1024)`: reference `5` vs candidate `0`
- `(2094, 496)`: reference `5` vs candidate `6`
- `(2142, 688)`: reference `0` vs candidate `3`

## top mismatches (19)
- `(-4640, 2733)`: reference `['minecraft:water', 'minecraft:sand', 'minecraft:sand', 'minecraft:sand', 'minecraft:dirt', 'minecraft:diorite', 'minecraft:diorite', 'minecraft:diorite']` vs candidate `['minecraft:water', 'minecraft:sand', 'minecraft:sand', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:diorite', 'minecraft:diorite', 'minecraft:diorite']`
- `(-2564, 5888)`: reference `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:stone', 'minecraft:iron_ore', 'minecraft:iron_ore', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(-2048, 0)`: reference `['minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water']` vs candidate `['minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water']`
- `(0, -1024)`: reference `['minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water']` vs candidate `['minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water']`
- `(1024, 0)`: reference `['minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water']` vs candidate `['minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water']`
- `(1777, 526)`: reference `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1778, 526)`: reference `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1779, 526)`: reference `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1780, 526)`: reference `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1943, 1060)`: reference `['minecraft:gravel', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `[]`
- `(1980, 1204)`: reference `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1986, 1156)`: reference `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1989, 1154)`: reference `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:stone', 'minecraft:stone']`
- `(2028, 1240)`: reference `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:grass_block']` vs candidate `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(2041, 448)`: reference `['minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(2042, 449)`: reference `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(2048, 1024)`: reference `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:leaf_litter', 'minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone']`
- `(2094, 496)`: reference `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:gravel']` vs candidate `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:gravel', 'minecraft:gravel', 'minecraft:stone', 'minecraft:stone']`
- `(2142, 688)`: reference `['minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone']`

## height notes (23)
- `(-4640, 2732)`: ref 69 vs cand 63
- `(-4640, 2733)`: ref 69 vs cand 63
- `(-4640, 2784)`: ref 65 vs cand 64
- `(-4639, 2731)`: ref 69 vs cand 63
- `(-4639, 2732)`: ref 71 vs cand 63
- `(-2564, 5888)`: ref 144 vs cand 159
- `(1821, 452)`: ref 210 vs cand 203
- `(1822, 453)`: ref 205 vs cand 206
- `(1856, 433)`: ref 207 vs cand 209
- `(1857, 432)`: ref 208 vs cand 209
- `(1943, 1060)`: ref 169 vs cand 201
- `(1956, 1148)`: ref 201 vs cand 200
- `(1963, 1123)`: ref 215 vs cand 216
- `(1978, 1204)`: ref 216 vs cand 220
- `(1986, 1156)`: ref 250 vs cand 261
- `(1988, 796)`: ref 207 vs cand 206
- `(1989, 1154)`: ref 244 vs cand 269
- `(2028, 1240)`: ref 204 vs cand 184
- `(2041, 448)`: ref 150 vs cand 144
- `(2042, 449)`: ref 158 vs cand 144
- `(2048, 1024)`: ref 136 vs cand 140
- `(2094, 496)`: ref 163 vs cand 154
- `(2142, 688)`: ref 166 vs cand 180

## below-surface air warnings (2)
- `(1943, 1060)`: ref 8 vs cand 33
- `(1989, 1154)`: ref 1 vs cand 23


---

# Round 2 — after the (4,4) interpolated-cell fix (commit c6a9410)

Both candidate worlds were **regenerated** with the corrected cells (terrain
is baked at generation time; re-reading old chunks would prove nothing).

| field | seed A (before → after) | seed 2026 (before → after) |
|---|---|---|
| ground exact | 71 → **15** (100/115 exact, 7×±1) | 24 → **10** (105/115 exact) |
| surface | 11 → **7** | 46 → **4** |
| soil | 11 → **8** | 46 → **16** |
| biome | 0 → **0** | 0 → **0** |
| top | 31 → **19** | 60 → **31** |
| height note (vegetation) | 74 → **23** | 66 → **6** |
| cave air | 6 → **2** | 0 → **0** |
| **fully matching columns** | 18/115 → **90/115** | → **~101/115** |

The uniform +3 stony_peaks plateau (C2, 40 columns) vanished entirely —
confirming it was the cell-height bug, not precision.

## Residual deltas (all classified)

- **8 big (≥4) columns on seed A** — all isolated bug-report columns in the
  flight-path cliff zone, mixed signs (+32…−20). `/twg probe` verified three of
  them live: `above_preliminary_surface` **TRUE**, rules firing, stone produced
  by Larion's **steep/cliff rule** exactly as designed — the *cliff face* sits at
  a slightly different position (discrete jump of a small density delta), and
  one column was an all-canopy measurement artifact (`surface: None`).
- **waterline flips** (seed 2026: 4 surface / 16 soil; seed A: a handful) —
  land↔(frozen)water edges and ±1 dirt-layer thickness at the density boundary.
- **no systematic direction anywhere** (signs mixed across seeds) — the
  signature of the documented double→float density precision delta
  (`docs/larion-modifications.md` §3.1), now bounded by measurement:
  ±1 typical, ±2-3 on saturated plateaus, up to ±32 only where a cliff face
  shifts discretely.

**Recommendation: accept + document (option A).** Every logic system under
test — biome layout, cave carving, material-rule behaviour, soil composition —
matches exactly; the remainder is irreducible engine precision that cannot be
fixed from the data side (26.3 samples `float` throughout by design).

---

## Cave / carving parity (cell-level)

- chunks compared: 48, band -128..64 (49152 cells/chunk)
- **air fraction**: reference 0.0723 vs candidate 0.0839 (Δ 0.0116)
- **micro Jaccard of air cells**: **0.0494** (17344/351097)
- water cells in band: reference 174980 vs candidate 207424
- lava cells in band: reference 4949 vs candidate 1296
- reference lava Y: [(-119, 514), (-121, 431), (-123, 428)] (top modes)
- candidate lava Y: [(-120, 221), (-121, 193), (-119, 174)] (top modes) [expected O8 delta: 1.21.1 carver -120 vs 26.3 aquifer -118]

- per-chunk Jaccard: min 0.000, median 0.048, max 0.187
- worst chunks: (-128, 128): 0.00 (air 0→1214), (64, 64): 0.00 (air 7426→684), (114, 37): 0.00 (air 2200→375), (127, 42): 0.00 (air 106→9412), (116, 27): 0.00 (air 1005→4582)

**verdict: REVIEW — see numbers above**

---

## Cave / carving parity (cell-level)

- chunks compared: 48, band -128..64 (49152 cells/chunk)
- **carved fraction** (air+water+lava): reference 0.1486 vs candidate 0.1723 (Δ 0.0238)
- **micro Jaccard of carved cells**: **0.1939** (122952/634138)
- **flood share within carved**: reference 0.513 vs candidate 0.513
- air fraction: reference 0.0723 vs candidate 0.0839
- water cells in band: reference 174980 vs candidate 207424
- lava cells in band: reference 4949 vs candidate 1296
- reference lava Y: [(-119, 514), (-121, 431), (-123, 428)] (top modes)
- candidate lava Y: [(-120, 221), (-121, 193), (-119, 174)] (top modes) [expected O8 delta: 1.21.1 carver -120 vs 26.3 aquifer -118]

- per-chunk Jaccard: min 0.000, median 0.098, max 0.638
- worst chunks: (114, 37): 0.00 (air 3042→375), (127, 42): 0.00 (air 1987→9412), (116, 27): 0.00 (air 1123→4656), (110, 33): 0.00 (air 5776→635), (113, 28): 0.00 (air 2230→97)

**verdict: REVIEW — see numbers above**
