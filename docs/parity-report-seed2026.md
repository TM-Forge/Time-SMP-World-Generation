# Parity report (G9)

- reference: `1.21.1+larion-v4.3.0` (seed 2026, 115 cols)
- candidate: `26.3+twg-port (parity2026)` (seed 2026, 115 cols)
- shared columns: 115 (only-ref 0, only-cand 0)
- fully matching columns: 80/115

| field | mismatches | status |
|---|---|---|
| ground | 10 | **FAIL — needs decision** |
| surface | 4 | **FAIL — needs decision** |
| soil | 16 | **FAIL — needs decision** |
| biome | 0 | PASS |
| top | 31 | **FAIL — needs decision** |
| height (info, vegetation) | 6 | note |
| below-surface air (cave ±12) | 0 | warn |

## ground mismatches (10)
- `(-4640, 2785)`: reference `68` vs candidate `63`
- `(-4640, 2786)`: reference `66` vs candidate `63`
- `(-4639, 2785)`: reference `67` vs candidate `63`
- `(-4639, 2787)`: reference `66` vs candidate `63`
- `(-1024, -1024)`: reference `72` vs candidate `74`
- `(1772, 528)`: reference `78` vs candidate `76`
- `(1821, 452)`: reference `82` vs candidate `80`
- `(1822, 453)`: reference `82` vs candidate `80`
- `(2041, 448)`: reference `79` vs candidate `78`
- `(2094, 496)`: reference `71` vs candidate `70`

## surface mismatches (4)
- `(-4640, 2785)`: reference `minecraft:packed_ice` vs candidate `minecraft:water`
- `(-4640, 2786)`: reference `minecraft:packed_ice` vs candidate `minecraft:water`
- `(-4639, 2785)`: reference `minecraft:packed_ice` vs candidate `minecraft:water`
- `(-4639, 2787)`: reference `minecraft:packed_ice` vs candidate `minecraft:water`

## soil mismatches (16)
- `(-4640, 2784)`: reference `2` vs candidate `1`
- `(-4640, 2785)`: reference `2` vs candidate `0`
- `(-4640, 2786)`: reference `1` vs candidate `0`
- `(-4639, 2785)`: reference `2` vs candidate `0`
- `(-4639, 2786)`: reference `3` vs candidate `1`
- `(-4639, 2787)`: reference `15` vs candidate `0`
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

## top mismatches (31)
- `(-4640, 2784)`: reference `['minecraft:packed_ice', 'minecraft:packed_ice', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:packed_ice', 'minecraft:packed_ice', 'minecraft:packed_ice']` vs candidate `['minecraft:packed_ice', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:packed_ice']`
- `(-4640, 2785)`: reference `['minecraft:packed_ice', 'minecraft:packed_ice', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:packed_ice', 'minecraft:packed_ice', 'minecraft:packed_ice']` vs candidate `['minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:packed_ice', 'minecraft:packed_ice']`
- `(-4640, 2786)`: reference `['minecraft:packed_ice', 'minecraft:water', 'minecraft:packed_ice', 'minecraft:packed_ice', 'minecraft:packed_ice', 'minecraft:packed_ice', 'minecraft:packed_ice', 'minecraft:packed_ice']` vs candidate `['minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:packed_ice', 'minecraft:packed_ice']`
- `(-4639, 2785)`: reference `['minecraft:packed_ice', 'minecraft:packed_ice', 'minecraft:water', 'minecraft:packed_ice', 'minecraft:packed_ice', 'minecraft:packed_ice', 'minecraft:packed_ice', 'minecraft:packed_ice']` vs candidate `['minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:packed_ice', 'minecraft:packed_ice']`
- `(-4639, 2786)`: reference `['minecraft:packed_ice', 'minecraft:packed_ice', 'minecraft:packed_ice', 'minecraft:water', 'minecraft:packed_ice', 'minecraft:packed_ice', 'minecraft:packed_ice', 'minecraft:packed_ice']` vs candidate `['minecraft:packed_ice', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:packed_ice']`
- `(-4639, 2787)`: reference `['minecraft:packed_ice', 'minecraft:packed_ice', 'minecraft:packed_ice', 'minecraft:packed_ice', 'minecraft:packed_ice', 'minecraft:packed_ice', 'minecraft:packed_ice', 'minecraft:packed_ice']` vs candidate `['minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:water', 'minecraft:packed_ice', 'minecraft:packed_ice']`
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

