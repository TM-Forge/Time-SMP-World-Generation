# Parity report (G9)

- reference: `1.21.1+larion-v4.3.0` (seed 2026, 115 cols)
- candidate: `26.3+twg-port (world_twg)` (seed 2026, 115 cols)
- shared columns: 115 (only-ref 0, only-cand 0)
- fully matching columns: 86/115

| field | mismatches | status |
|---|---|---|
| ground | 6 | **FAIL — needs decision** |
| surface | 0 | PASS |
| soil | 10 | **FAIL — needs decision** |
| biome | 0 | PASS |
| top | 25 | **FAIL — needs decision** |
| height (info, vegetation) | 6 | note |
| below-surface air (cave ±12) | 0 | warn |

## ground mismatches (6)
- `(-1024, -1024)`: reference `72` vs candidate `74`
- `(1772, 528)`: reference `78` vs candidate `76`
- `(1821, 452)`: reference `82` vs candidate `80`
- `(1822, 453)`: reference `82` vs candidate `80`
- `(2041, 448)`: reference `79` vs candidate `78`
- `(2094, 496)`: reference `71` vs candidate `70`

## soil mismatches (10)
- `(1944, 632)`: reference `1` vs candidate `4`
- `(1944, 633)`: reference `1` vs candidate `4`
- `(1945, 632)`: reference `1` vs candidate `4`
- `(1945, 633)`: reference `1` vs candidate `4`
- `(1945, 634)`: reference `1` vs candidate `4`
- `(1946, 633)`: reference `1` vs candidate `4`
- `(1946, 634)`: reference `1` vs candidate `4`
- `(1947, 634)`: reference `1` vs candidate `4`
- `(1947, 635)`: reference `1` vs candidate `4`
- `(1948, 635)`: reference `1` vs candidate `8`

## top mismatches (25)
- `(-1024, 0)`: reference `['minecraft:ice', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:gravel', 'minecraft:gravel']` vs candidate `['minecraft:ice', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:gravel', 'minecraft:dirt']`
- `(1024, -1024)`: reference `['minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone']`
- `(1772, 528)`: reference `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1944, 632)`: reference `['minecraft:ice', 'minecraft:water', 'minecraft:sand', 'minecraft:sand', 'minecraft:sand', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:ice', 'minecraft:sand', 'minecraft:sand', 'minecraft:sand', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1944, 633)`: reference `['minecraft:ice', 'minecraft:water', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:ice', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1945, 632)`: reference `['minecraft:ice', 'minecraft:water', 'minecraft:sand', 'minecraft:sand', 'minecraft:sand', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:ice', 'minecraft:sand', 'minecraft:sand', 'minecraft:sand', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1945, 633)`: reference `['minecraft:ice', 'minecraft:water', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:ice', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1945, 634)`: reference `['minecraft:ice', 'minecraft:water', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:ice', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1946, 633)`: reference `['minecraft:ice', 'minecraft:water', 'minecraft:sand', 'minecraft:sand', 'minecraft:sand', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:ice', 'minecraft:sand', 'minecraft:sand', 'minecraft:sand', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1946, 634)`: reference `['minecraft:ice', 'minecraft:water', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:ice', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1947, 634)`: reference `['minecraft:ice', 'minecraft:water', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:ice', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1947, 635)`: reference `['minecraft:ice', 'minecraft:water', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt']` vs candidate `['minecraft:ice', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt']`
- `(1948, 631)`: reference `['minecraft:ice', 'minecraft:water', 'minecraft:water', 'minecraft:sand', 'minecraft:sand', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:ice', 'minecraft:water', 'minecraft:sand', 'minecraft:sand', 'minecraft:sand', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1948, 632)`: reference `['minecraft:ice', 'minecraft:water', 'minecraft:water', 'minecraft:sand', 'minecraft:sand', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:ice', 'minecraft:water', 'minecraft:sand', 'minecraft:sand', 'minecraft:sand', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1948, 635)`: reference `['minecraft:ice', 'minecraft:water', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt']` vs candidate `['minecraft:ice', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt']`
- `(1949, 631)`: reference `['minecraft:ice', 'minecraft:water', 'minecraft:water', 'minecraft:sand', 'minecraft:sand', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:ice', 'minecraft:water', 'minecraft:sand', 'minecraft:sand', 'minecraft:sand', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1949, 632)`: reference `['minecraft:ice', 'minecraft:water', 'minecraft:water', 'minecraft:sand', 'minecraft:sand', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:ice', 'minecraft:water', 'minecraft:sand', 'minecraft:sand', 'minecraft:sand', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1950, 631)`: reference `['minecraft:ice', 'minecraft:water', 'minecraft:water', 'minecraft:sand', 'minecraft:sand', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:ice', 'minecraft:water', 'minecraft:sand', 'minecraft:sand', 'minecraft:sand', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1950, 632)`: reference `['minecraft:ice', 'minecraft:water', 'minecraft:water', 'minecraft:sand', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:ice', 'minecraft:water', 'minecraft:sand', 'minecraft:sand', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1951, 631)`: reference `['minecraft:ice', 'minecraft:water', 'minecraft:water', 'minecraft:sand', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:ice', 'minecraft:water', 'minecraft:sand', 'minecraft:sand', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1951, 632)`: reference `['minecraft:ice', 'minecraft:water', 'minecraft:water', 'minecraft:sand', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:ice', 'minecraft:water', 'minecraft:sand', 'minecraft:sand', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1962, 1121)`: reference `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`
- `(1962, 1122)`: reference `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:granite']` vs candidate `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:granite']`
- `(2048, -1024)`: reference `['minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water']` vs candidate `['minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water']`
- `(2094, 496)`: reference `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']` vs candidate `['minecraft:grass_block', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:dirt', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone', 'minecraft:stone']`

## height notes (6)
- `(-1024, -1024)`: ref 73 vs cand 74
- `(1772, 528)`: ref 79 vs cand 77
- `(1821, 452)`: ref 83 vs cand 81
- `(1822, 453)`: ref 83 vs cand 81
- `(2041, 448)`: ref 80 vs cand 79
- `(2094, 496)`: ref 72 vs cand 71


---

## Cave / carving parity (cell-level)

- chunks compared: 48, band -128..64 (49152 cells/chunk)
- **carved fraction** (air+water+lava): reference 0.1486 vs candidate 0.1488 (Δ 0.0003)
- **micro Jaccard of carved cells**: **0.9895** (348941/352653)
- **flood share within carved**: reference 0.513 vs candidate 0.513
- air fraction: reference 0.0723 vs candidate 0.0724
- water cells in band: reference 174980 vs candidate 175484
- lava cells in band: reference 4949 vs candidate 4795
- reference lava Y: [(-119, 514), (-121, 431), (-123, 428)] (top modes)
- candidate lava Y: [(-119, 514), (-121, 431), (-123, 428)] (top modes) [expected O8 delta: 1.21.1 carver -120 vs 26.3 aquifer -118]

- per-chunk Jaccard: min 0.935, median 0.995, max 1.000
- worst chunks: (128, -64): 0.93 (air 4150→4230), (64, -128): 0.95 (air 10014→10074), (64, -64): 0.96 (air 4524→4697), (-290, 174): 0.97 (air 7076→6976), (114, 37): 0.97 (air 3042→3111)

**verdict: PASS — carved volume and carved positions agree**
