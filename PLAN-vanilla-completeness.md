# แผนงาน: ปรับปรุง worldgen ให้ "vanilla ครบ" — ไบโอมและสิ่งก่อสร้าง

> **สถานะ:** M9 ✅ M10 ✅ M11 ✅ M12 ✅ M13 ✅ M14 ✅ — ครบแล้ว (`twg_v1`–`twg_v4` คงเดิม, `twg_v4` = ไบโอมครบ 53 + structure จริง + ฟีเจอร์ครบ, `twg_v5` = ภูมิประเทศสมจริง, `twg_v6` = เพดานความสูงที่เขียนลงดิสก์ได้)
> **อัปเดตล่าสุด:** v6 เปลี่ยนรูปโลกเป็น `min_y -64 / height 2096` (ยอด Y **2031**, heightmap **2032**) ซึ่งพอดี guard ของ vanilla และอยู่ในช่วง TAG_Byte ของ section — ไม่ต้องมี mixin อีก · ยอดยังเป็นยอดที่ปั้น ไม่ใช่การตัด (`gain` 1871 → 1847, clamp 0 คอลัมน์) · 53/53 ไบโอม + 59/59 ฟีเจอร์ยังครบ
> **เป้าหมายตามคำสั่ง:** เน้น vanilla — ไบโอมต้องครบ และสิ่งก่อสร้างต้องครบ
> **แหล่งอ้างอิง:** `JJThunder_To_The_Max_26.2_v1.0.0` (ศึกษาโครงสร้างเท่านั้น) + [Larion World Generation](https://github.com/ViciousBadger/larion-world-generation) (Apache-2.0)
> **อ่านคู่กับ:** [`PLAN-worldgen.md`](PLAN-worldgen.md) (สัญญาความสูง, Frozen Kernel, กติกา 3 ข้อ)

---

## 0. สรุปสั้น

`twg` วันนี้ **ภูมิประเทศดี แต่โลกยัง "ไม่ครบแบบ vanilla"** — วัดจากของจริงแล้วมีช่องว่าง 3 ข้อ:

| # | ช่องว่าง | ตัวเลขที่วัดได้ |
|---|---|---|
| 1 | **ไบโอมไม่ครบ** | vanilla overworld มี **52** ไบโอม · `twg_v2` ประกาศ **18** (own 6 + vanilla 12) → **ขาด 41** |
| 2 | **ไม่มีสิ่งก่อสร้างของเราเองเลย** | `spec/v2/structures.json` มีแต่ `note` · ใน `twg.jar` มี `structure/` = **0** ไฟล์, `structure_set/` = **0** ไฟล์ |
| 3 | ฟีเจอร์มีแค่ของเราเอง | `feature/` 88 + `placed_feature/` 44 (22 คู่ × 2 bundle) — พอสำหรับภูมิประเทศ แต่ไม่ได้แปลว่า "ครบทุกไบโอม" |

**ข้อสรุปสำคัญ:** สิ่งก่อสร้าง vanilla *บางส่วนทำงานอยู่แล้ว* เพราะ `FrozenChunkGenerator` เรียก `super.createStructures(...)` และ `super.applyBiomeDecoration(...)` ตรง ๆ (มี gate เฉพาะตอน migrating) — แต่ **ไบโอมที่ไม่ถูกประกาศจะไม่ถูกเลือกเลย** ดังนั้น structure ที่ผูกกับไบโอมนั้นก็ไม่เกิด · การเพิ่มไบโอมจึงเป็นงานที่ปลดล็อก structure ไปในตัว

---

## 1. ข้อเท็จจริงที่วัดจากโค้ด/ไฟล์จริง (ไม่ใช่ค่าจำ)

### 1.1 `twg` วันนี้

```bash
# ไบโอมที่ประกาศ
python3 -c "import json;d=json.load(open('spec/v2/biomes.json'));[print(b['biome'],b['type']) for b in d['biomes']]"
# ฟีเจอร์
python3 -c "import json;d=json.load(open('spec/v2/features.json'));print(len(d['configured']),len(d['placed']))"
# สิ่งก่อสร้าง
cat spec/v2/structures.json
```

| รายการ | จำนวน |
|---|---|
| ไบโอม own (`twg_v2:*`) | 6 — `summit` `peaks` `highlands` `frost_ridge` `lush_basin` `ash_flats` |
| ไบโอม vanilla ที่อ้างถึง | 12 — `plains` `forest` `taiga` `desert` `savanna` `snowy_plains` `jungle` `swamp` `beach` `ocean` `deep_ocean` `deep_frozen_ocean` |
| configured / placed feature (own namespace) | 22 / 22 |
| structure / structure_set | **0 / 0** |

### 1.2 vanilla overworld 52 ไบโอม — ที่ `twg` ยังไม่ประกาศ (41)

```
badlands bamboo_jungle birch_forest cherry_grove dark_forest deep_dark dripstone_caves
eroded_badlands flower_forest frozen_peaks frozen_river grove ice_spikes jagged_peaks
lukewarm_ocean lush_caves mangrove_swamp meadow mushroom_fields old_growth_birch_forest
old_growth_pine_taiga old_growth_spruce_taiga pale_garden river savanna_plateau snowy_beach
snowy_slopes snowy_taiga sparse_jungle stony_peaks stony_shore sunflower_plains warm_ocean
windswept_forest windswept_gravelly_hills windswept_hills windswept_savanna wooded_badlands
deep_cold_ocean deep_lukewarm_ocean cold_ocean
```

**ผลที่ตามมาจริง (ไม่ใช่ทฤษฎี):** ฟาร์มไม้ชนิดต่าง ๆ, badlands/mesa, mushroom island, ice spikes, deep dark (sculk/ancient city), lush/dripstone caves, stony peaks — **ไม่เกิดขึ้นในโลกเลย** เพราะไม่มีไบโอมให้เกิด

### 1.3 `JJThunder` v1.0.0 — ศึกษาโครงสร้าง

| หมวด | จำนวน | หมายเหตุ |
|---|---:|---|
| biome | 42 | **vanilla 36 + ของตัวเอง 6** (`molten_peaks*` 3, `sulfur_caves`, `underground`, `underground_deep`) |
| placed_feature | 38 | override ของ vanilla |
| structure | 5 | `ancient_city` `mineshaft` `mineshaft_mesa` `stronghold` `trial_chambers` |
| structure_set | 2 | `ancient_cities` `mineshafts` |
| configured_feature / carver | 5 / 3 | |
| density_function / noise | 18 / 5 | |
| noise_settings | 1 | `min_y -64, height 2096`, sea_level 63 |
| dimension / dimension_type | 1 / 1 | |

> **ข้อควรระวังที่เจอ:** ไฟล์ชื่อ `..._v1.0.0.zip` แต่ `pack.mcmeta` ข้างในเขียนว่า **`JJThunder to the Max v0.9.0`** — คือเปลี่ยนแค่ชื่อไฟล์ ไม่ใช่เนื้อหา ถ้าจะอ้างเวอร์ชันในเอกสารใด ๆ ให้ยึดค่าจาก `pack.mcmeta` ไม่ใช่ชื่อไฟล์

### 1.4 Larion — ศึกษาวิธี ไม่ใช่ลอก

| เรื่อง | ค่า |
|---|---|
| เวอร์ชันที่รองรับ | **Minecraft 1.20 – 1.21.1** (ไม่ใช่ 26.3) |
| สัญญาอนุญาต | **Apache-2.0** — ใช้แนวคิดได้ แต่ต้องไม่ลอกไฟล์ลง repo |
| ความสูงโลก | `min_y -128`, `height 640` (ของเราล็อก `-64` / `2112`) |
| ไบโอม/ฟีเจอร์ | **ไม่แตะเลย** — เปลี่ยนแค่รูปทรงภูมิประเทศ, ถ้ำ, การเรียงไบโอม |
| ไฟล์ของตัวเอง | density_function 48 · noise 33 (namespace `larion:`) |
| ไฟล์ที่ override ของ minecraft | DF 8 · carver 2 · noise_settings 1 · dimension_type 2 |
| จุดที่ทำไม่ได้ใน `twg` | `larion:flat_domain_warp` เป็น **DF type ที่ต้องมีม็อด** — และการ override `minecraft:` DF ขัดกติกา 3 |

**แนวคิดที่คุ้มเอามาใช้ (implement ด้วยคณิตศาสตร์ของเราเองใน `kernel/`):**

1. **Domain warp แนวนอน** — บิดแกน x/z ด้วย noise ก่อนคำนวณความสูง ทำให้หน้าผา/สันเขาดูเป็นธรรมชาติ ("จังก์" ของ 3D noise หายไป) → ปัจจุบัน `terrain.density` ทำได้อยู่แล้วถ้ามี `op:"y"`/noise 3D แต่ต้องทำแบบ **ย-column-independent** ตามกติกา
2. **Temperature เป็นแถบ (bands) ตามแกนเดียว** ไม่ใช่ก้อนสุ่ม → เปลี่ยน biome ครั้งเดียวเมื่อเดินทางไกล คุณภาพชีวิตผู้เล่นดีขึ้นชัด
3. **Erosion เป็นโซน** (`erosion/zones_a`, `zones_b`, `mountain_ranges`) → กำหนดว่าพื้นที่ไหนเป็นภูเขา/ที่ราบ/หุบเขา แทนการปล่อยให้สุ่ม
4. **River เป็นหุบเขาลึก + อุโมงค์ใต้น้ำ** (`ridges/rivers*`, `caves/river_noodle*`) → แม่น้ำยาวคดเคี้ยว ไม่ใช่แอ่งน้ำสั้น ๆ
5. **หน้าผาชันมีหินโผล่ทุกไบโอม** (`surface_cliff`) → ภูมิประเทศดูมีมิติ ไม่ใช่หญ้าคลุมทุกความชัน
6. **บทเรียนเรื่องความต่อเนื่อง:** Larion เตือนเองว่า "อัปเดตแล้วโลกขาด" — `twg` แก้ปัญหานี้ไปแล้วด้วย bundle + แถบเบลนด์ 2048 (M5/M8) **ต้องรักษาไว้**

---

## 2. หลักการที่ล็อกไว้ (ห้ามละเมิด)

1. **กติกา 3 ยังอยู่:** ห้าม ship worldgen data ใน namespace `minecraft:` จาก jar — ไบโอม vanilla ให้ **อ้างชื่อ** (`"biome": "minecraft:badlands", "type": "vanilla"`) ไม่ใช่คัดลอก JSON
2. **ไม่ลอกไฟล์/ค่าจาก JJThunder หรือ Larion** — เก็บแค่ hash ของ JJThunder ใน `tools/foreign_hashes.json` (มีแล้ว) · Larion เก็บแค่ URL + commit ที่ศึกษา
3. **สัญญาความสูงต้องไม่ขยับ:** `min_y -64`, `height 2112`, peak heightmap **2048**, บล็อกสูงสุด **2047**
4. **งานที่เปลี่ยนภูมิประเทศ = bundle ใหม่** (`twg_v3`) ไม่ใช่แก้ของเดิม → ต้องผ่าน `dry-run` + แถบเบลนด์ก่อน
5. **ไบโอมที่เพิ่มต้องไม่ทำให้ golden fixture เพี้ยนโดยไม่ตั้งใจ** — fixture ผูกกับ seed/คอลัมน์ที่ระบุ

---

## 3. แผนงาน (M9 → M12)

### M9 — ไบโอมครบ 53 + 6 own (ทำแล้ว: `twg_v4`)

**สถานะ: ✅ ทำแล้ว** — ส่งเป็น `spec/v4` → `twg_v4` (ไม่แตะ v1–v3 ที่ปล่อยแล้ว/โลกทดสอบปักหมุดไว้)

#### ผลที่วัดได้
- ประกาศ **vanilla 53/53 + own 6 = 59** (`cherry_grove` คือไบโอมที่ 53 ที่เพิ่มเจอตอนรัน gate)
- `biome_coverage.py` (เขียนใหม่): sampled 8,100 คอลัมน์ → **declared 59 / reachable 59 / dead 0**
- anchor วางด้วย `balance_biomes.py` + ตาราง `anchors.json` (มีกล่อง semantic กันไบโอมย้ายข้ามชนิด) — สูงสุด `stony_shore` 9.7% ของพื้นที่ (จาก 16.3% ก่อนปรับ)
- `River`/`frozen_river` เป็นไบโอมน้ำจืดจริงแล้ว (ตามแผนข้อ 3)

#### Gate ที่ผ่าน
```bash
python3 tools/validate_bundle.py --bundle twg_v4   # OK, 4 bundles
python3 tools/biome_coverage.py spec/v4 --require 53
# → vanilla declared: 53/53 · every declared biome is reachable · result: OK
```

### M10 — สิ่งก่อสร้างครบ (ทำแล้ว: `twg_v4`)

**สถานะ: ✅ ทำแล้ว** — `spec/v4/structures.json` เป็นของจริง: **29 structures ใน 17 structure set** (v1–v3 ยังคง note ตามเดิม)

#### ผลที่วัดได้
- ทุก structure ระบุ `biomes` เป็น **รายชื่อตรง ๆ ใน namespace เรา** (`twg_v4:...`) ไม่ใช้ tag `minecraft:has_structure/...` (ตามกติกา 3) — จึงเกิดในไบโอม own ได้ด้วย
- เคสจริงที่โดนกติกานี้: `preferred_biomes` ของ stronghold ต้องขึ้นต้น `#` — ครั้งแรกเขียนเป็น `minecraft:stronghold_biased_to` ไม่มี `#` → โลกจริง **ค้างที่ registry loading** (`Unbound values ... stronghold_biased_to`) → แก้ + เพิ่มกติกาใน `validate_bundle.py` (`validate_structures`) ให้จับก่อนถึงเกม (negative test ยืนยันว่ากติกาจับจริง)
- **พิสูจน์บนโลกจริง** (jar ตัวสุดท้าย, seed `-611217519885196195`): อ่าน `structures.starts` จาก region file ที่บันทึกแล้ว → `twg_v4:mineshaft` 110 chunks, `twg_v4:village_plains` 1, `twg_v4:ruined_portal` — คือ proof ระดับ chunk ที่สร้างจริง ไม่ใช่แค่คำสั่ง locate
- `locate structure twg_v4:*` ตอบใน 0–281 ms (หลังแก้ hot path ด้านล่าง)

#### Gate ที่ผ่าน
```bash
python3 tools/validate_bundle.py --bundle twg_v4   # OK (รวม validate_structures)
# บนโลกจริง: อ่าน serialized structure starts จาก world_twg/dimensions/.../region/*.mca
```
> แผนเดิมเสนอ `structure_probe.py` — ใช้วิธีสแกน NBT ของ region แทน เพราะเป็นหลักฐานที่แรงกว่า (chunk ที่สร้างจริง ไม่ใช่แค่คำนวณตำแหน่ง)

#### บั๊กจริงที่เจอจากการทดสอบสด (และแก้แล้ว)
1. `Unbound values ... stronghold_biased_to` → แก้ `#` prefix + กติกา validator
2. **watchdog crash**: `KernelEvaluator.pickBiome` อ่าน Gson ต่อไบโอมต่อคอลัมน์ — ที่ 59 ไบโอม `/locate structure` หนึ่งครั้งแช่ server thread → watchdog ฆ่าเซิร์ฟเวอร์ → flatten anchor เป็น `double[]` ใน constructor
3. ยังช้าอยู่ดี: `biomeAt` เรียก `column()` เต็ม (คำนวณ terrain noise ทั้งกอง ทั้งที่ไบโอมใช้แค่ climate) → เพิ่ม `KernelEvaluator.biomeAt()` แบบ climate-only + เทสต์ยืนยันว่าได้ไบโอมเดียวกับ `column().biome()` — `locate` 374 ms → 108 ms และ `Can't keep up` หายไป

### M11 — ฟีเจอร์/พื้นผิวให้เข้ากับไบโอมใหม่ (ทำแล้ว: `twg_v4`)

**สถานะ: ✅ ทำแล้ว** — `features.json` ของ v4 ผูกครบทั้ง 59 ไบโอม

#### ผลที่วัดได้
- ไบโอม vanilla ใหม่ 53 ตัวได้ชุดฟีเจอร์ตามชนิด (oak/birch/taiga/jungle/savanna/desert/badlands/mountain/cave) + แร่ 9 สายทุกไบโอม — ทุกชื่อชี้ feature ที่มีอยู่จริงใน `configured` (ข้อผิดพลาด 4 ตัวที่เขียนผิดถูกจับตอน build: `tree_birch`→`tree_oak_birch`, `tree_dark_oak`→`tree_oak_birch`, `tree_jungle`→`tree_jungle_tall`, `flower_tropical`→`flower_temperate`)
- น้ำ/ฝั่งไม่มีต้นไม้ (`bare`) — ต้นไม้บนหาดคือต้นไม้ในทะเล
- `surface.json`: ทุกไบโอมใหม่มี `by_biome` เป็นของตัวเอง (sand/gravel/stone/snow/red_sand+mud ตามชนิด) + `stone_above_y` 1450 ให้หิน/หิมะบนยอด (ของ M12)

#### Gate ที่ผ่าน
```bash
python3 tools/feature_coverage.py spec/v4
# → declared 59 · with features 59 · BARREN 0 · result: OK
```

### M12 — ยกระดับภูมิประเทศ (ทำแล้ว: `twg_v3`)

**สถานะ: ✅ ทำแล้ว** — ส่งเป็น `spec/v3` → `twg_v3` (ไม่แตะ v1/v2 ที่ปล่อยแล้ว)

#### สิ่งที่วัดได้จากของจริง (v2) — ก่อนแก้

ปัญหาที่ผู้ใช้บอกว่า "ภูเขาไม่สวย" วัดออกมาเป็นตัวเลขได้ 2 ชั้น:

| ตัวชี้วัด | v2 | ความหมาย |
|---|---:|---|
| `h0` ที่ยอด (ก่อน clamp) | **2216.8** | ยอดไม่ได้ถูกออกแบบ — เกินเพดานแล้วถูกตัดที่ 2047 |
| ครึ่งความสูงอยู่ภายในระยะ | **117 บล็อก** | ยอดสูง 2000 ม. แต่ฐานแค่ 117 บล็อก = เข็ม |
| หน้าตัดตามแนวรัศมี | 2047 → 946 @128m → 155 @1024m | ทรุดจากยอดเกือบหมดภายใน 128 บล็อก |

**สาเหตุราก (ไม่ใช่ความชัน):** `gain` เป็นผลคูณของ noise 3 ตัวที่เป็นอิสระต่อกัน
```
gain = cont_peak(continentalness) × erosion_relief(erosion) × ridge_sharp(ridges) × 920
```
จุดที่ noise อิสระ 3 ตัวสุดขั้วพร้อมกันคือ **จุดเดียว** โดยธรรมชาติ — คูณกันแล้วไม่มีทางได้เทือกเขาที่มีฐานกว้าง

**สิ่งที่ลองแล้วไม่ช่วย (บันทึกไว้เพื่อไม่ลองซ้ำ):** domain warp (12–40 บล็อก) และการปรับ spline ของ ridge ทำให้ steep% เปลี่ยนจาก 60.5 → 59.4 เท่านั้น เพราะต้นเหตุไม่ใช่ความชัน

#### สิ่งที่แก้ใน v3

1. **Massif gate ตัวเดียว** แทนผลคูณ 3 noise — ใช้ `continentalness` ตัวเดียวกับที่ไบโอมใช้ (สำคัญ: รอบแรกผมใช้ noise ดิบที่ scale อื่น ทำให้ยอดที่ h 1956 กลายเป็น `minecraft:ocean`)
2. **ยอดถึงเพดานโดยการออกแบบ** ไม่ใช่จากการถูกตัด — แก้ `gain` เป็น **1871** ซึ่งแก้จากสมการ ไม่ได้เดา:
   `cont_base(160) + gain + uplift(24) = 2055` → ยอดปักที่ 2047 พอดี
3. **พื้นผิวภูเขาจริง** — เพิ่ม `stone_above_y: 1450` (หินแทนดินเหนือเส้นต้นไม้) + `top_snow` ของ `summit`/`frost_ridge` (ยอดหิมะบนหิน ไม่ใช่หญ้าคลุม)
4. **ไบโอม own เปลี่ยนเป็น namespace `twg_v3:`** กันการอ้างม็อดรุ่นเก่า

#### ผลหลังแก้ (วัดจาก `spec/v3` + seed เดียวกับโลกจริง)

| ตัวชี้วัด | v2 | v3 | |
|---|---:|---:|---|
| `h0` ที่ยอด | 2216.8 | **2055.0** | เกินเพดานนิดเดียว = ปีกหมุดยอดเดียว |
| ครึ่งความสูงอยู่ภายใน | 117 บล็อก | **384 บล็อก** | ฐานกว้างขึ้น **3.3 เท่า** |
| พื้นที่ปักที่ 2047 (หน้าต่าง 1 กม.) | — | **0.30%** | ไม่ใช่ mesa แบน |
| ไบโอมที่ยอด | ocean (ผิด) | **`twg_v3:summit`** | |
| บล็อกบนยอด | หญ้า | **snow บน stone** | |

**Gate ที่ผ่านแล้ว**
```bash
python3 tools/validate_bundle.py --bundle twg_v3   # OK — 3 bundles
./gradlew test                                     # 115 tests, 0 failures
```
เพิ่ม `MountainShapeTest` 5 เคสล็อกรูปร่างไว้ (ยอดถึงเพดานแบบไม่งัดจากที่ไกล · ฐานกว้างกว่า 117 · ไม่เป็น mesa · ไบโอมภูเขา · หิมะบนหิน) — เข็มจะกลับมาไม่ได้อีกโดยไม่ทำให้เทสต์แตก

**ยังไม่ได้ทำใน M12:** domain warp, temperature bands, erosion zones — สามข้อนี้ยังไม่แตะใน v3 เพื่อไม่ให้ปนกับการแก้ยอดที่ต้องผ่านสัญญา 2048 ก่อน · **river valleys ย้ายไปทำใน M13**

---

### M13 — ภูมิประเทศสมจริง (ทำแล้ว: `twg_v5`)

**สถานะ: ✅ ทำแล้ว** — ส่งเป็น `spec/v5` → `twg_v5` (ไม่แตะ v1–v4 ที่ปล่อยแล้ว: world pin ผูกกับ manifest hash แบบ fail-closed)

ผู้ใช้ฟ้องว่าโลกดู "เหนือธรรมชาติ" — เกาะลอย, ผาตั้งฉาก, ที่ราบสนิท, "แม่น้ำ" ที่ไม่มีหุบเขา. ทั้งสี่ตรวจเป็นตัวเลขได้

#### 4 ข้อบกพร่องที่วัดได้จาก `spec/v4`

| # | ข้อบกพร่อง | v4 วัดได้ | สาเหตุราก |
|---|---|---|---|
| 1 | **บล็อกลอย** | 0.2% ของคอลัมน์ (6/2601), air run ยาวถึง 32 · อีก **46.7%** มีหินชั้นบนอยู่เหนือ `height` ที่ประกาศ (med +3, max +12) | `density = a − b` · `a` ไต่แค่ 1/64 ต่อบล็อก (ใต้ผิว 1 บล็อก = 0.016) แต่ `b = cave·spline_y·spline_h·1.6` เพดาน **1.6 > 1.2** ของ `a` — และ `spline_y` ดันสุดที่ `y ∈ [−20,180]` = **ตรงผิวโลกพอดี** → เจาะทะลุผิว |
| 2 | **โลกแบน ตัวแปรเดียว** | `R²(height~massif) = 0.912` · erosion **0.003** · ridges **0.000** · `corr(height,erosion) = −0.051` · **68.9%** ของคอลัมน์มี `relief = 0` | `relief = peak_shape(massif)` และ `massif = spline(continentalness)` = **0 เมื่อ cont ≤ −0.05** → ทะเล/ชายฝั่ง/ที่ราบลุ่มไม่มี relief เลย เป็นทางลาดมอนอโตนล้วน |
| 3 | **แม่น้ำไม่มีอยู่จริง** | `river`/`frozen_river` ประกาศไว้ แต่ `terrain.json` **ไม่มีคำว่า river เลย** · คอลัมน์ river **58% อยู่เหนือ sea level** (สูงถึง Y 1490) | ไม่มีการเจาะร่องเลย |
| 4 | **ทะเลแบน** | พื้นทะเล (cont < −0.25) ได้จากทางลาด continentalness ล้วน เพราะ relief = 0 ในช่วงนี้ | เหมือนข้อ 2 |

#### สิ่งที่แก้ใน v5

1. **คร่าวใต้ผิว 24 บล็อกแข็งโดย构造** — `depth_gate` = 0 สำหรับ `depth < 24` → `carve = 0` → `density = (depth+1)/64 > 0` เสมอ. บล็อกลอยเป็นไปไม่ได้ *โดยการออกแบบ* ไม่ใช่โดยบังเอิญ
2. **`height` คือผิวจริง** — ยุบ `jag_amp × detail` เข้าไปใน `height` → กฎหิมะ/หิน/spawn อ่านผิวที่ผู้เล่นยืนจริง (เดิมคลาด 3–12 บล็อก)
3. **`roll_term` เซ็นต์มีอยู่ทุกที่** — ทั้งเนิน (+) และหุบเขา (−) ในทุกช่วง continentalness รวมทะเลด้วย. erosion มีอำนาจผ่าน amplitude, ridges ผ่าน `ridge_relief`
4. **ร่องแม่น้ำ = เซลล์ Voronoi จริงของ anchor** — ไม่ใช่เส้น noise อิสระ (แบบแรกไปได้แค่ 54%)

```python
# เหตุผลที่ต้องเป็น Voronoi ไม่ใช่บอลลูนระยะห่าง:
# เซลล์เป็นริ้วบาง — บอลลูนที่ครอบคลุมครบต้องกิน 33.6% ของโลก (purity 11%)
# แต่ผลต่างของระยะห่างกำลังสองเป็นเชิงเส้นใน climate เพราะ c_k² ตัดกัน:
#     (c-b)² - (c-r)² = 2·c_k·(r_k - b_k) + (b_k² - r_k²)
# → คู่แข่ง 57 ตัว ใช้คงที่ 5 ตัวต่อตัว ไม่ใช่กำลังสองทั้งก้อน
# → river_m >= 0 ก็ต่อเมื่อไบโอมเป็น river/frozen_river เป๊ะ
```

`river` กับ `frozen_river` แชร์ 4 พิกัด (ต่างแค่ temperature) จึงแยก temperature ออกมาหักท้ายสุดเป็น `min((T−0.10)², (T+0.82)²)` ก้อนเดียว

#### ผลหลังแก้ (วัดจาก `spec/v5`, seed โลกจริง)

| ตัวชี้วัด | v4 | v5 | |
|---|---:|---:|---|
| บล็อกลอย (air ≥8 ใต้บล็อกบนสุด) | 0.2% (run 32) | **0 / 2500** | |
| หินชั้นบน vs `height` ที่ประกาศ | 46.7% เกิน, med +3, max +12 | **+0..+1 คงที่, ผิด >2 = 0** | |
| คอลัมน์ที่ `relief = 0` | 68.9% | **0%** | |
| `R²(height ~ roll_term)` ในที่ราบลุ่ม | — | **0.280** (`corr +0.529`) | |
| `sd` พื้นทะเล | ทางลาดล้วน | **31.1** | |
| คอลัมน์ river ≤ sea level | 42% | **104/104 = 100%** (`h_pre ≤ 164`) · รวม **104/107 = 97%** | |
| ความลึกหุบเขา (bank − river) | 0 (ไม่มีหุบเขา) | **มัธยฐาน +22 บล็อก** | |
| 1-block slope p99 / max | 9 / 23 | **7 / 13** (ที่ราบลุ่ม p99 **2**, max 11) | |
| ขั้น ≥12 บล็อก | 0.41% | **0.16%** | |
| peak heightmap | 2048 | **2048** | |

#### Gate ที่ผ่าน

```bash
python3 tools/terrain_check.py --spec spec/v5      # floating 0 · surface +0..+1 · peak 2047 · river 100% · valley +22 → OK
python3 tools/biome_coverage.py spec/v5 --grid 90 --radius 16384 --require 53   # 53/53 · result: OK
python3 tools/feature_coverage.py spec/v5          # 59/59 · BARREN 0 · result: OK
python3 tools/validate_bundle.py                   # OK — 5 bundles: twg_v1..twg_v5
python3 tools/build_bundle.py --check              # 5 bundles up to date
./gradlew build                                    # BUILD SUCCESSFUL · 123 tests · 0 failures
```

**บนโลกจริง** (`world_twg`, seed `2525528428690402796`, jar `6d5ab4f0…`)
```
Time WorldGen started: CREATED world=world_twg bundle=twg_v5 (height 2112, build top Y 2047)
/twg verify   → bundles: OK ([twg_v1..twg_v5], hashes verified) · pin: twg_v5 · result: OK
/twg status   → height_match: true · peak_heightmap=2048 · structures: 29 structures in 17 sets (bundle twg_v5)
/twg peakcheck→ scanned: 18 region file(s), 5320 chunk(s)
                peak WORLD_SURFACE: 2048 at chunk (-600, 278) · chunks at the peak: 51
                expected peak: 2048 (build_top_y 2047) · result: OK
```

**เครื่องมือใหม่:** `tools/terrain_check.py` (เกณฑ์ terrain 4 ข้อ, exit 1 เมื่อพลาด) และ `tools/floatscan.py` (ตรวจบล็อกลอยจาก `.mca` จริงแบบขนาน — v4 เคยใช้เวลาเกิน 900 วิในโปรเซสเดียว)

---

### M14 — เพดานความสูงที่เขียนลงดิสก์ได้จริง (ทำแล้ว: `twg_v6`)

**สถานะ: ✅ ทำแล้ว** — ส่งเป็น `spec/v6` → `twg_v6` (v1–v5 คงเดิม)

#### ปัญหาที่ v5 ทิ้งไว้

v5 ประกาศ `min_y=-64, height=2112` ซึ่งยอดอยู่ที่ Y 2047 แต่ **chunk ที่เซฟลงดิสก์เก็บเลข section เป็น TAG_Byte** (−128..127) ฉะนั้นกับ `min_y=-64` section สุดท้ายที่ chunk เอ่ยถึงได้คือ 127 และบล็อกบนสุดของมันคือ `127*16+15 = 2031`

v5 จึงต้องพึ่ง `TwgDimensionTypeMixin` เพื่อขยาย guard `min_y + height <= 2032` ของ vanilla และส่วน 2032..2047 จะเขียนลงดิสก์ไม่ได้จริง (ทุก chunk ที่เซฟได้ในโลก v5 มี section สูงสุด Y = 127 ตรงตามนี้)

#### v6 = `-64 / 2096` (รูปเดียวกับ JJThunder)

| | v5 | **v6** |
|---|---|---|
| `min_y + height` | 2048 | **2032** (พอดี guard ของ vanilla) |
| section สูงสุด | 131 | **126** (อยู่ใน Byte) |
| บล็อกบนสุด | 2047 | **2031** |
| peak heightmap | 2048 | **2032** |
| ต้องมี mixin | ใช่ | **ไม่** (โหลดได้ตามที่ประกาศบนไคลเอนต์ปกติ) |

เพื่อไม่ให้ยอดกลายเป็นการ "ตัด" ยอดภูเขา `gain` ลดจาก 1871 → **1847** และ `amp_taper` เลื่อนไป `(1850,1) (1984,0.25) (2031,0)` ทำให้ `h0` สูงสุดลงจอดที่ 2031 พอดี

#### ผลหลังแก้ (วัดจาก `spec/v6`, seed `2525528428690402796`)

```
floating : 0/2500 columns          surface : +0..+1, off-by->2: 0
peak     : 2031 at (-4560, 2284)   clamps at ceiling 2031: 0
river    : 73/81 (90%) · h_pre<=164: 73/73 · bank−river +17
biomes   : 53/53 vanilla · 59/59 declared reachable
features : 59/59 · BARREN 0
```

```bash
python3 tools/terrain_check.py --spec spec/v6 --seed 2525528428690402796   # peak 2031 · clamps 0 → OK
python3 tools/biome_coverage.py spec/v6 --grid 90 --radius 16384 --require 53   # 53/53 → OK
python3 tools/feature_coverage.py spec/v6          # 59/59 · BARREN 0 → OK
python3 tools/validate_bundle.py                   # OK — 6 bundles: twg_v1..twg_v6
./gradlew build                                    # BUILD SUCCESSFUL · 123 tests · 0 failures
```

`tools/validate_bundle.py` เปลี่ยนจากล็อกตายตัว 2047/2048/2112 → รับสองรูปที่ถูกต้องเท่านั้น คือ top block 2047 (classic, ต้องมี mixin) หรือ 2031 (encodable, `min_y+height <= 2032`) และค่าอื่นให้ fail

**หมายเหตุ:** เปลี่ยนความสูง = ต้องสร้างโลกใหม่ (world ผูกกับ manifest hash) — โลก v5 เดิมยังโหลดได้ด้วย `spec/v5` ตามปกติ

---

## 4. ลำดับที่แนะนำ และเหตุผล

```
M9 (ไบโอม)  →  M10 (structure)  →  M11 (feature)  →  M12 (terrain)
```

**ทำไมเรียงแบบนี้:** structure vanilla ส่วนใหญ่ผูกกับไบโอม (`has_structure` tags) ถ้าเพิ่ม structure ก่อนไบโอม จะได้ structure ที่ไม่มีที่ลง · และ M12 เปลี่ยนภูมิประเทศหนักที่สุด จึงต้องมาหลังสุดเพื่อไม่ให้ต้องรื้อ structure ที่เพิ่งวาง

---

## 5. สิ่งที่ "ไม่ทำ"

| ไม่ทำ | เพราะ |
|---|---|
| คัดลอกไฟล์ JSON จาก JJThunder/Larion | ผิดกติกาข้อ 2 และ JJThunder เป็น data ของ `minecraft:` ทั้งกอง |
| override `minecraft:` biome/DF/noise_settings จาก jar | ผิดกติกา 3 + ชนกับม็อดอื่น + ผูกกับ schema ที่เปลี่ยนได้ |
| ใช้ `larion:flat_domain_warp` | เป็น DF type ของม็อดเขา ต้องมีม็อด Larion ถึงจะทำงาน |
| เพิ่มความสูงโลกเป็น 640/2096 แบบ Larion/JJT | ล็อก 2112 เพื่อให้ peak 2048 เป๊ะ — เปลี่ยนแล้วสัญญาทั้งหมดพัง |
| แก้ `twg_v1`/`twg_v2` ในที่ | ของที่ปล่อยแล้วต้องไม่ขยับ; งานใหม่ = `twg_v3` |

---

## 6. ความเสี่ยงและตัวกัน

| ความเสี่ยง | ตัวกัน |
|---|---|
| ไบโอมประกาศครบแต่ไม่มีวันเกิด | `biome_coverage.py` ชั้น reachable (สุ่ม 20k จุด) |
| multi_noise parameters ทับกัน → ไบโอมบางตัวหาย | ตรวจ pairwise overlap ใน validator |
| structure วางบนภูมิประเทศสูงชัน → ลอย/จม | `structureGateAllows` + probe บนโลกจริง ไม่ใช่แค่ unit test |
| domain warp ทำให้ peak เกิน 2048 | golden fixture + `verify_world.py` เป็น gate, ไม่ใช่ค่าประมาณ |
| เปลี่ยนภูมิประเทศแล้ว seam ขาด | บังคับ dry-run แถบ 2048 + `seam_probe` ก่อน merge |
| เข้าใจผิดเรื่องเวอร์ชัน JJThunder (ชื่อไฟล์ v1.0.0 ≠ เนื้อหา v0.9.0) | ยึด `pack.mcmeta`, บันทึกในเอกสาร |

---

## 7. นิยามของ "เสร็จ" (acceptance)

1. `validate_bundle.py --bundle twg_v3` → **OK**
2. coverage: declared **52/52** + reachable **52/52** (ไบโอม vanilla)
3. โลกทดสอบจริงมี structure ครบทุกชนิดที่ควรมี **อย่างละ ≥1**
4. ทุกไบโอมมี placed_feature (ยกเว้น ocean/river ที่ระบุเหตุผลได้)
5. `verify_world.py` → peak **2048**, สูงสุด **2047**, above ceiling **0**
6. `seam_probe` + `blend_check` ผ่านบนโลกที่มี frontier จริง
7. test suite เขียวทั้งชุด (ปัจจุบัน 15 suites / 110 tests / 0 failures)

---

## 8. บันทึกแหล่งอ้างอิง

| แหล่ง | ใช้อย่างไร | ไม่ใช้อย่างไร |
|---|---|---|
| `JJThunder_To_The_Max_26.2_v1.0.0.zip` (เนื้อใน v0.9.0) | ดูว่า "ครบ" หน้าตาเป็นอย่างไร (42 biome / 38 placed_feature / structure 5) | ไม่คัดลอกไฟล์/ค่าใด ๆ |
| [Larion](https://github.com/ViciousBadger/larion-world-generation) (Apache-2.0) | วิธีคิด: domain warp, temperature bands, erosion zones, river valleys, cliff stone | ไม่คัดลอก JSON/DF และไม่พึ่ง DF type ของเขา |

> ทั้งสองแหล่งเป็น **reference เชิงโครงสร้าง** เท่านั้น — ข้อมูล worldgen ของ `twg` ยังคงสร้างจากสเปกของเราเอง 100%

---

## 9. M15 → M22: v7 — รูปโลก JJThunder + สไตล์แฟนตาซี (เสร็จ 2026-12-22)

งานต่อเนื่องจาก M9–M12 ตามแผน `PLAN-jjthunder-style.md` ทั้งหมดอยู่ใน bundle **`twg_v7`** (`previous twg_v6`); v1–v6 แช่แข็งตามกติกาของปล่อยแล้ว และเนื่องจาก v7 เปลี่ยนภูมิประเทศ การส่งมอบจึงเป็น **โลกใหม่** (world pin ผูก manifest hash ของ bundle)

| Milestone | commit | เปลี่ยนอะไร |
|---|---|---|
| M15 | `b05ab08` | ภาษา expression อ่านพิกัด: `op:"x"`/`op:"z"` + coordinate expressions บน `op:"noise"` — Java `KernelEvaluator` กับ `tools/speceval.py` ตรงกันทุกกรณี |
| M16 | `4d384a7` | climate 8 vars: temperature band เป็น gradient ตาม z (pearson(t,z) **+0.981**), erosion zones, landmass curve, shared domain warp |
| M17 | `5081198` | ยอด **2000** ใต้เพดานสร้าง 2031 (`GAIN 1816` + `amp_taper`) · validator peak registry ต่อ bundle (`v1–v5→2047, v6→2031, v7→2000`, fail-closed) |
| M18 | `ede658d` | re-anchor ไบโอมแห้ง: desert-family อยู่ที่ราบจริง (p99 168), `desert`/`stony_peaks` ครอบครองที่สูงร้อน/เย็น |
| M19 | `c54d119` | หน้าผาตัดสินด้วย **ความชัน** (step ≥8 จากเพื่อนบ้าน 4 จุด) ไม่ใช่ความสูง — สันเข็มเป็นหินเปลือย, ตัดสินใต้ sea level |
| M19b | `a1069c1` | แม่น้ำคดเคี้ยว (offset บน Voronoi margin), ตัดลึก/กว้างขึ้น, พื้นแม่น้ำ `packed_mud` |
| M20 | `90b43d7` | **Underlands**: carve ที่สองใน density (weird noise + depth/height gate + peak mask) → โพรงใหญ่ใต้ภูเขาสูง |
| M21 | `630fd8c` | แบนด์ตามความลึกในการเลือกไบโอม (ผิว / −32..0 / ต่ำกว่า −32), ไบโอมใหม่ 6 (3 ภูเขาไฟ + 3 ใต้ดิน) → **65 ตัว**, `ancient_cities` 24/8 → 34/12, พาเลตต์ `by_biome` สีจัด, `biome_coverage --depth` |
| M22 | ด้านล่าง | `tools/dist_check.py` (gate distribution + coast + jagged + palette) · วัดครบชุด · อัปเดตเอกสาร · โลกจริง |

**ตาราง v6 → v7** — ตัวเลข v7 วัดบน gate grid (±16384 step 192, 29,241 คอลัมน์, seed `128619690740335707`); ตัวเลข v6 ตาม §1.1/เป้าหมาย M22 (coast/jagged วัดบนกริดเดียวกัน):

| ตัวชี้วัด | v6 | v7 | เป้า M22 |
|---|---|---|---|
| รูปโลก | −64 / 2096 / sea 63 | เท่ากัน | = JJThunder |
| terrain peak | 2031 (เต็มเพดาน) | **2000** (หายาก) | 2000 จุดเดียว |
| peak_heightmap / build_top | 2032 / 2031 | 2001 / 2031 | registry v7 |
| p50 | 83 | 79 | 50…140 |
| p90 | 581 | **746** | 400…800 |
| p99 | 1467 | **1647** | 1300…1700 |
| ≥1900 | 0.2% | 0.345% | 0.02…0.5% |
| ≥1500 | 0.9% | 1.666% | 0.3…3% |
| ต่ำกว่า 0 (พื้นทะเล) | 17.5% | 24.73% | 10…25% |
| coast edge | 7.94% | **15.31% = 1.93×** | ≥1.5× v6 |
| jagged p99 \|\|Δh\|@16 | 107 | **546** | > v6 |
| climate vars / noises | 6 / 10 | 8 / 11 (`+warp`) | — |
| ไบโอม | 59 (53 vanilla + 6 own) | **65 (53 + 12 own)** + แบนด์ตามความลึก | ครบ + เพิ่มสไตล์ |
| structures | 29 / 17 | 29 / 17 (`ancient_cities` 34/12) | ครบ 29 |
| ถ้ำ | vanilla-scale | Underlands: void p50 869, ≥300 บล็อก 19/24 | Underlands |
| vivid fog groups | 1 | **6** (ทุกกลุ่ม ≥0.447) | ≥6 |
| floating | 0 | 0 | 0 |
| เทสต์ | 132 | **132 / 0 fail** | เขียว |

**Gate M22 รันจริง (2026-12-22) — ผลทุกตัว:**

```bash
python3 tools/dist_check.py --spec spec/v7 --compare spec/v6    # result: OK — 10/10 (7 distribution + coast 1.93x + jagged 546>107 + palette 6)
python3 tools/test_v7_climate.py                                # all checks passed (pearson(t,z) 0.981 · desert p99 168 ≤ 200)
python3 tools/terrain_check.py --spec spec/v7                   # result: OK (floating 0/2500 · peak 2000 · clamps · river ≥90%)
python3 tools/biome_coverage.py spec/v7 --grid 90 --radius 16384 --require 50   # result: OK (59 reachable · vanilla 53/53)
python3 tools/biome_coverage.py spec/v7 --grid 90 --radius 16384 --depth -40    # result: OK (expected 6 · reachable 6)
python3 tools/feature_coverage.py spec/v7                       # result: OK (with features 65 · BARREN 0)
python3 tools/voidscan.py --spec spec/v7                        # result: OK (void p50 869 · ≥300: 19/24 · ceiling 24/24 · floating 0)
python3 tools/build_bundle.py --spec spec/v7 && python3 tools/validate_bundle.py # OK — 7 bundles (v7: 11 noises, 65 biomes, terrain_max_y 2000)
python3 tools/gen_v7_surface_fixture.py && python3 tools/gen_golden.py --check   # fixture regenerated · golden up to date
./gradlew build                                                 # BUILD SUCCESSFUL — 132 tests / 0 failures
```

**บนโลกจริง** (ติดตั้ง jar → ลบ `world_twg` เก่า → เซิฟสร้างโลกใหม่ pin `twg_v7`): ผล `/twg verify` · `/twg status` · `/twg peakcheck` · `floatscan` · `voidscan` บันทึกในรายงานส่งมอบของ M22
