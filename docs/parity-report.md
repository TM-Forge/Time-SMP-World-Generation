# Parity report (G9)

- reference: `1.21.1+larion-v4.3.0` (seed -5426672424103606966, 115 cols)
- candidate: `26.3+twg-port (world_a)` (seed -5426672424103606966, 115 cols)
- shared columns: 115 (only-ref 0, only-cand 0)
- fully matching columns: 91/115

| field | mismatches | status |
|---|---|---|
| ground | 14 | **FAIL — needs decision** |
| surface | 6 | **FAIL — needs decision** |
| soil | 7 | **FAIL — needs decision** |
| biome | 0 | PASS |
| top | 18 | **FAIL — needs decision** |
| height (info, vegetation) | 23 | note |
| below-surface air (cave ±12) | 2 | warn |

## ground mismatches (14)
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
- `(2142, 688)`: reference `166` vs candidate `160`

## surface mismatches (6)
- `(-2564, 5888)`: reference `minecraft:grass_block` vs candidate `minecraft:stone`
- `(1943, 1060)`: reference `minecraft:gravel` vs candidate `None`
- `(1986, 1156)`: reference `minecraft:grass_block` vs candidate `minecraft:stone`
- `(1989, 1154)`: reference `minecraft:grass_block` vs candidate `minecraft:stone`
- `(2041, 448)`: reference `minecraft:dirt` vs candidate `minecraft:grass_block`
- `(2142, 688)`: reference `minecraft:stone` vs candidate `minecraft:grass_block`

## soil mismatches (7)
- `(-2564, 5888)`: reference `4` vs candidate `0`
- `(1943, 1060)`: reference `1` vs candidate `0`
- `(1986, 1156)`: reference `4` vs candidate `0`
- `(1989, 1154)`: reference `4` vs candidate `0`
- `(2041, 448)`: reference `1` vs candidate `4`
- `(2094, 496)`: reference `5` vs candidate `6`
- `(2142, 688)`: reference `0` vs candidate `3`

## top mismatches (18)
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
- `(2048, 1024)`: ref 136 vs cand 141
- `(2094, 496)`: ref 163 vs cand 154
- `(2142, 688)`: ref 166 vs cand 180

## below-surface air warnings (2)
- `(1943, 1060)`: ref 8 vs cand 33
- `(1989, 1154)`: ref 1 vs cand 23


---

## Cave / carving parity (cell-level)

- chunks compared: 48, band -128..64 (49152 cells/chunk)
- **carved fraction** (air+water+lava): reference 0.1709 vs candidate 0.1719 (Δ 0.0010)
- **micro Jaccard of carved cells**: **0.9631** (396776/411990)
- **flood share within carved**: reference 0.512 vs candidate 0.514
- air fraction: reference 0.0834 vs candidate 0.0835
- water cells in band: reference 205088 vs candidate 207253
- lava cells in band: reference 1335 vs candidate 1354
- reference lava Y: [(-120, 221), (-121, 193), (-119, 174)] (top modes)
- candidate lava Y: [(-119, 240), (-120, 221), (-121, 193)] (top modes) [expected O8 delta: 1.21.1 carver -120 vs 26.3 aquifer -118]

- per-chunk Jaccard: min 0.822, median 0.973, max 1.000
- worst chunks: (-128, 0): 0.82 (air 10113→12164), (122, 39): 0.87 (air 1307→1252), (121, 39): 0.88 (air 3408→3322), (124, 72): 0.92 (air 7155→7164), (-64, 128): 0.92 (air 9895→10004)

**verdict: PASS — carved volume and carved positions agree**
