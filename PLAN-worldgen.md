# แผนงาน: Time WorldGen (`twg`) — world generation Minecraft 26.3 (ข้อมูลของเราเอง, ยอดเขา 2048 เป๊ะ, วางบล็อกได้ถึงเพดาน Y 2047, โลกใหม่ `world_twg`, อัปเดต MC ไม่มีรอยขาด)

> **สถานะ:** แผน v5 ตามข้อตัดสินใจล่าสุด — **M0 ✅, M1 ✅ (spec bundle + validator), M2 kernel core ✅, M3 ✅ (adapter `twg:frozen` + world pin + config + commands, CI เขียว)**; ขั้นถัดไป M2b/M4 (features ของเราเอง + golden/integration)
> **สภาพแวดล้อม:** Minecraft 26.3 (Fabric Loader 0.20.1, Loom 1.19-SNAPSHOT, Fabric API 0.165.2+26.3, Java 25)
> **บิลด์:** GitHub Actions เท่านั้น (`.github/workflows/build.yml`)
>
> **ข้อตัดสินใจที่ล็อกแล้ว**
> 1. **branch นี้มีแค่ม็อด `twg`** — ลบทุกอย่างที่เกี่ยวกับ `timesmp` และม็อดอื่นออกหมดแล้ว
> 2. datapack `JJThunder_To_The_Max_26.2_v0.9.0` ใช้เป็น **แบบอย่างเชิงโครงสร้างเท่านั้น** — **ไม่คัดลอกไฟล์หรือค่าตัวเลขใด ๆ** ข้อมูล worldgen ทั้งหมดเป็นของเราที่สร้างจากสเปกเอง (ข้อ 2)
> 3. **ยอดเขาสูงสุด 2048 เป๊ะ (เพดานจริงของเกม)** — `min_y = -64`, `height = 2112` → ภูมิประเทศธรรมชาติสูงสุดที่ **Y 2047** (heightmap `WORLD_SURFACE` ของยอดเขาสูงสุด = **2048 พอดี**) และ **วางบล็อกได้ถึง Y 2047** ซึ่งเป็นเพดานที่แท้จริงของ Minecraft 26.3 (`BlockPos` แพ็ค Y ไว้ 12 บิตมีเครื่องหมาย → Y ∈ [-2048, 2047]) (ข้อ 3)
   - **หมายเหตุ:** เป้าเดิม "วางบล็อกได้ถึง Y 2560" เป็นไปไม่ได้ใน 26.3 ที่ระดับฟอร์แมตข้อมูล ไม่ใช่แค่ค่าที่ตรวจ; `DimensionType` ยังเข้มกว่าอีก (`min_y + height ≤ 2032`) จึงมี Mixin `DimensionTypeMixin` ผ่อนเฉพาะ guard นี้เพื่อให้ height 2112 ผ่าน
> 4. **โลกใหม่:** โฟลเดอร์ชื่อ **`world_twg`**, **seed สุ่ม** (vanilla สุ่มตอนสร้างโลกครั้งแรก, `twg` ไม่แก้ seed), สร้างด้วย `twg_v1` ตั้งแต่ chunk แรก — **ไม่แตะโลกหลักเดิมเลย** (pin `legacy`) (ข้อ 7)
> 5. **อัปเดต Minecraft แล้วต้องไม่มีรอยขาด** — บังคับใช้ **Frozen Kernel** ตั้งแต่วันแรก: คณิตศาสตร์ภูมิประเทศ/ภูมิอากาศ/พื้นผิวทั้งหมดเป็นโค้ดของ `twg` เอง ไม่พึ่ง `DensityFunction`/`NormalNoise` ของ vanilla (ข้อ 6, 8)
> 6. **แถบเบลนด์ 2048 บล็อก** (ค่าเริ่มต้น) สำหรับการย้าย bundle ในอนาคต — ปรับได้ผ่าน `blendBlocks` / `--blend` (ข้อ 6.5)
> 7. **แยกขาดจาก `timesmp`** — ไม่มีคำสั่ง/ไฟล์ state/config/หน้าเว็บร่วมกัน (ข้อ 11)

---

## 0. สรุปสั้น (TL;DR)

| ประเด็น | ข้อสรุป |
|---|---|
| รีโป/branch | มีเฉพาะโปรเจกต์ `twg` ที่ราก: `build.gradle`, `settings.gradle`, `gradle.properties`, `gradlew`, `src/main/...`, `PLAN-worldgen.md`, `README.md`, `LICENSE`, `.github/workflows/build.yml` |
| ข้อมูล worldgen | เขียนสเปกของเราเอง (`spec/v1/`) → `tools/build_bundle.py` สร้าง/ตรวจ → `src/main/resources/twg/spec/v1/` (สเปกที่ม็อดโหลดจริง) — ไม่มีไฟล์จาก datapack ต้นแบบใน repo หรือใน jar |
| ทำไมไม่ใช้ datapack ตรง ๆ | มัน override ข้อมูล `minecraft:` ทั้งหมด (DF 175, noise 5, noise_settings 1, biome 42, placed_feature 38, structure 5, structure_set 2, dimension 1, dimension_type 1, tag 1) — ชนกับ vanilla/ม็อดอื่น, schema vanilla เปลี่ยนได้ทุกเวอร์ชัน, ไม่มีเวอร์ชันกำกับ |
| ล็อกโลก | โลกผูกกับ `(seed, bundle)` ผ่าน datapack ในโฟลเดอร์โลก `world_twg/datapacks/twg_pin/` — อัปเดตม็อด/MC แล้ว generator เดิมยังทำงานเหมือนเดิม |
| โลกที่ใช้ | **โลกใหม่ `world_twg`** seed สุ่ม ความสูง 2112 — ภูมิประเทศธรรมชาติยอดถึง Y 2047 (heightmap 2048 เป๊ะ), วางบล็อกได้ถึง Y 2047 — โลกหลักเดิมไม่ถูกแตะเลย |
| อัปเดต MC ไม่มีรอยขาดได้อย่างไร | **Frozen Kernel**: DF 11 ชนิด + noise sampler + การเลือก biome + surface rule เป็นโค้ดของ `twg` เอง; ข้อมูลทั้งหมดมาจากสเปกของเราเอง (ไม่ผูก schema vanilla); ชั้น adapter เป็นจุดเดียวที่แตะ API ของ MC; Golden Fixture ต้องตรงทุก MC version ก่อนปล่อย |
| อัปเดต `twg` (bundle ใหม่) | chunk เดิมไม่แตะ; chunk ใหม่ใช้ bundle ที่ pin; ถ้าจะย้ายเป็น `twg_v2` ต้องสั่งเอง + frontier snapshot + เบลนด์ 2048 บล็อก |
| ขอบเขต | ม็อดแยก `twg` (mod id `twg`) — `timesmp` ไม่ต้องแก้แม้แต่บรรทัดเดียว |

---

## 1. ขอบเขตและกติกาพื้นฐาน

**อยู่ในขอบเขต**
- โปรเจกต์ Fabric server-only `twg` (Java 25, MC 26.3) ที่รากของ branch นี้
- สเปกข้อมูลของเราเอง + เครื่องมือสร้าง/ตรวจ bundle
- **Frozen Kernel** (DF evaluator, noise sampler, biome selector, surface engine) + `twg:frozen` generator
- ระบบ pin โลก, migrate + blend, pregen, คำสั่ง `/twg`, config, golden test, CI

**นอกขอบเขต**
- client mod / singleplayer
- การแก้ไข block หรือ chunk ที่เจนแล้ว
- การเชื่อมกับ `timesmp` (ไม่มี HTTP, ไม่มี route, ไม่มีไฟล์ config/state ร่วม, ไม่มีคำสั่งร่วม)
- การย้าย/แปลงโลกหลักเดิม (ภาคผนวกข้อ 8 — ไม่ทำ)

**กติกาเหล็ก 9 ข้อ (ใช้ตอนรีวิว PR)**
1. ห้ามแก้ spec/bundle ที่รีลีสแล้ว (`v1`) — เปลี่ยน generator = สร้าง `v2` + CI ตรวจ sha256
2. **ห้ามพึ่ง `DensityFunction`/`NormalNoise`/`NoiseRouter` ของ vanilla ในการคำนวณภูมิประเทศ** — ใช้โค้ดใน `kernel/` เท่านั้น (ชั้น adapter แปลงผลลัพธ์เป็นชนิดที่ vanilla ต้องการได้)
3. ห้าม override `minecraft:` worldgen data จากใน jar — `minecraft:dimension/overworld` อยู่ใน `twg_pin` ของโลกเท่านั้น
4. ห้ามเจนซ้ำ chunk ที่มีข้อมูลอยู่ — ตัดสินจาก header `.mca`
5. ห้ามเปลี่ยน seed ของโลก (seed มาจาก vanilla ตอนสร้างครั้งแรกเท่านั้น)
6. ห้ามสลับ bundle อัตโนมัติ — ต้องเป็นคำสั่ง OP
7. ห้ามแก้ structure_set / stronghold ring ของ bundle เก่า
8. ห้ามให้ม็อด/datapack อื่นเขียนทับ ID `twg_v*` — ตรวจ conflict ตอน boot
9. ทุกการเปลี่ยนเวอร์ชัน MC หรือเพิ่ม bundle ต้องผ่าน Golden Fixture ของ bundle เก่า 100%

---

## 2. นโยบาย "ใช้เป็นแบบอย่าง + สร้างข้อมูลเอง"

### 2.1 สิ่งที่เอามาจาก datapack ต้นแบบ (แนวคิด ไม่ใช่ไฟล์)

| เอามา | หมายเหตุ |
|---|---|
| โครงชั้นข้อมูล: climate → factor/jagged/offset → density, แยกไฟล์ย่อยอ่านง่าย | วิธีจัดระเบียบ — เราจัดกลุ่มใหม่ตามสเปกของเรา |
| แนวคิด "climate → terrain height → density" ของ multi-noise | หลักการทั่วไปของ worldgen ไม่ใช่ลิขสิทธิ์ของ pack ใด |
| แนวคิด override มิติ overworld ผ่าน datapack | เราใช้เฉพาะใน `twg_pin` ของโลก |
| บทเรียนว่า noise/DF ของ vanilla เปลี่ยนได้ | เป็นเหตุผลที่ต้องมี Frozen Kernel + golden test |

### 2.2 สิ่งที่ **ไม่** เอามา (ห้ามอยู่ใน repo/jar)

- ไฟล์ JSON ใด ๆ จาก zip ต้นแบบ (ทั้ง 279 ไฟล์)
- ค่า `firstOctave`/`amplitudes` ของ noise, ค่า spline, ค่า threshold, รายการ biome parameter, รายการ feature/structure ของ pack
- ชื่อ biome ที่ pack สร้าง (`molten_peaks*`, `sulfur_caves`, `underground*`) — ของเราใช้ชื่อชุดใหม่ของตัวเอง
- โลโก้/คำอธิบาย/ข้อความใน `pack.mcmeta`

### 2.3 วิธีพิสูจน์ว่า "ข้อมูลเอง"

- ทุก noise ใน spec เป็นของเราเอง (`spec/v1/noise.json`) และถูก evaluate ด้วย sampler ใน `kernel/`
- ค่า climate/spline/height ทั้งหมดมาจากตารางใน `spec/v1/terrain.json` ที่เรียงอ่านได้ ไม่ใช่ค่าที่ลอกจาก pack
- `tools/build_bundle.py` เป็นตัวเดียวที่ประกอบ bundle → deterministic (เรียงคีย์, ทศนิยมคงที่) → `bundle.json` เก็บ sha256 ต่อไฟล์
- CI task `verifyNoForeignData` สแกนว่าไม่มี hash ตรงกับไฟล์ใน zip ต้นแบบ (เก็บเฉพาะรายการ sha256 ไว้เทียบ ไม่เก็บไฟล์) + ไม่มีชื่อ/biome ของ pack
- `README.md` ระบุเครดิตแรงบันดาลใจ ("โครงสร้างได้แนวคิดจาก JJThunder To The Max") โดยไม่แจกจ่ายไฟล์ของเขา

---

## 3. สเปกเป้าหมาย: ความสูงโลกและยอดเขา 2048

### 3.1 ตัวเลขที่ล็อก

| ค่า | ค่า | เหตุผล |
|---|---:|---|
| `min_y` | `-64` | เก็บชั้นหิน/ถ้ำใต้ดินแบบเดิม |
| `height` | `2112` | ต้องเป็นจำนวนเท่าของ 16 และต้องครอบ 0 → ช่วงบล็อก `-64 … 2047` (heightmap สูงสุด 2048) |
| **วางบล็อกได้ถึง** | **Y 2047** | `min_y + height - 1`; = เพดาน `BlockPos` ของ 26.3 (12 บิตมีเครื่องหมาย) |
| **ยอดเขาภูมิประเทศธรรมชาติ** | **heightmap = 2048 พอดี** | บล็อกธรรมชาติสูงสุด Y 2047 → `WORLD_SURFACE` = 2048 |
| จำนวน section ต่อ chunk | `132` | `2112 / 16` (vanilla 384 = 24) |
| `logical_height` | `2112` | ให้ portal/teleport ใช้ได้ทั้งช่วง (ต้องเป็นจำนวนเท่าของ 16 และ ≤ height) |
| `sea_level` | `63` | คงระดับน้ำทะเลเดิม |
| `spawn_target` | ช่วงต่ำ (Y ~60–120) | กันไปเกิดบนยอดเขา |
| เพดานภูมิประเทศ (generator) | **≤ 2047 ทุกคอลัมน์** | `clamp` ปิดท้าย `final_density` ในสเปก — generator ห้ามวางบล็อกธรรมชาติเหนือ 2047 และผู้เล่นก็วางได้ถึง 2047 เท่านั้น |

> datapack ต้นแบบใช้ `height = 2096` (ยอดได้ ~2031, วางบล็อกได้ถึง 2031) — เราเลือก `height = 2112` เพื่อให้ **ยอดธรรมชาติแตะ Y 2047 → heightmap 2048 เป๊ะ**
>
> **ทำไมไม่ 2640:** 26.3 เก็บ Y ของ `BlockPos` ใน 12 บิตมีเครื่องหมาย → Y สูงสุดที่แทนได้คือ **2047**; ค่าที่สูงกว่านั้นไม่สามารถอ้างถึงได้เลย (พิสูจน์จากไบต์โค้ด 26.3: `PACKED_Y_LENGTH = 64 - 2*26 = 12`)
> `DimensionType` ยังตรวจ `min_y + height ≤ MAX_Y + 1 = 2032` ซึ่งเข้มกว่าเพดานจริง → `DimensionTypeMixin` ผ่อนเฉพาะ guard นี้เป็น 2047 (ไม่แตะ codec/maths อื่น)
> world ที่ไม่ได้ใช้ pin ของ `twg` ไม่ได้ height เกิน vanilla อยู่แล้ว จึงไม่ได้รับผลกระทบ

### 3.2 การแบ่งชั้นความสูง (ออกแบบเอง)

| โซน | Y | ลักษณะ |
|---|---|---|
| Deep void/ocean floor | -64 … 30 | มหาสมุทรลึก, ร่องลึก |
| Lowland / coast | 30 … 90 | ชายฝั่ง, ที่ราบ, แม่น้ำ |
| Plains / forest | 63 … 200 | ฐานประชากรหลัก |
| Hills | 200 … 600 | เนินเขา |
| Highlands | 600 … 1200 | ที่สูง, หุบเขา |
| Mountains | 1200 … 1750 | เทือกเขา, ถ้ำสูง |
| Peaks | 1750 … **2047** | เฉพาะ continentalness สูง + erosion ต่ำ + ridge สูง |
| Sky / ชั้นสร้างของผู้เล่น | — | ไม่มีชั้นเหนือยอด: Y 2047 คือเพดานสุดท้ายของโลก |

### 3.3 กติกายอดเขา (ทดสอบได้)

- **ยอดเขาภูมิประเทศธรรมชาติสูงสุด = heightmap 2048 (บล็อกบนสุด Y 2047) พอดี** — ไม่ต่ำกว่า 2040 และ generator ห้ามวางบล็อกธรรมชาติใดเหนือ 2047
- ตรวจจาก `WORLD_SURFACE` heightmap ของ chunk ที่เจนแล้ว: `max(heightmap) == 2048`, `max(natural solid Y) == 2047`
- **build limit:** `maxY == 2047` — วางบล็อกที่ Y 2047 ได้ และ Y 2048 ถูกปฏิเสธ (ทดสอบกับเซิร์ฟเวอร์จริงใน M4)
- ยอดสูงเกิดเฉพาะ biome ภูเขาของเรา และต้องมีทางขึ้นที่ไม่ชันเกิน (slope limit ในสเปก)
- ทดสอบด้วย `/twg peakcheck <radius>` และ `peakHeightTest` ใน golden test (บังคับค่าเท่ากับ 2048)

### 3.4 ผลกระทบที่ต้องยอมรับ

- chunk สูงขึ้น 5.5 เท่า (24 → 132 sections) — แต่ละ section หนา 16 บล็อกเท่าเดิม; แสงกลางวันไล่ถึง 2047
- ดิสก์ต่อ chunk โตขึ้น; pregen ต้องมีพื้นที่เหลือมาก (`pregenMinFreeDiskGb = 40`)
- light engine ทำงานหนักขึ้นตอนเจน chunk ใหม่ → แนะนำให้เซิร์ฟเวอร์ที่รัน `twg` มี c2me + ScalableLux ติดตั้งแยกต่างหาก **ไม่ผูกโค้ด/ไม่ฝังใน jar ของ twg**
- เพดานความสูงถูกกำหนดโดยฟอร์แมตของ 26.3 แล้ว (Y 2047) — ไม่มีทางเลือกอื่นนอกจากลด `height` ลงอีก (ยอดก็จะต่ำกว่า 2048)

---

## 4. สถาปัตยกรรมข้อมูล: สเปกของเราเอง → bundle

```
spec/
  v1/
    world.json            # min_y=-64, height=2112, logical_height=2112, sea_level=63, peak_heightmap=2048, terrain_max_y=2047, build_top_y=2047
    terrain.json          # continentalness → base height, erosion → relief, ridges → peak (spline ของเรา)
    climate.json          # ชั้นภูมิอากาศ + ตาราง biome parameter (ของเรา)
    biomes.json           # รายชื่อ biome/อุณหภูมิ/ฟีเจอร์ (ของเรา)
    features.json         # รายการ placed/configured feature (ของเรา)
    structures.json       # mineshaft/stronghold/ancient city/trial chamber (ตั้งค่าของเรา)
    noise.json            # firstOctave/amplitudes ของเรา
    surface.json          # surface rule (ของเรา)
  v2/ ...                 # เวอร์ชันถัดไป (ห้ามแตะ v1)
tools/
  build_bundle.py         # spec → src/main/resources/twg/spec/twg_v1/** (deterministic)
  validate_bundle.py      # ตรวจ reference, ช่วงค่า, เพดาน 2047, ยอด 2048, biome ครบ, hash
src/main/resources/
  twg/spec/twg_v1/
    bundle.json           # id, spec_version, sha256 ต่อไฟล์, mc_tested, origin="own"
    world.json terrain.json climate.json biomes.json features.json structures.json noise.json surface.json
```

**หัวใจ:** ไฟล์ที่อยู่ใน jar เป็น **สเปกใน schema ของเราเอง** ไม่ใช่ไฟล์ worldgen ของ vanilla — ม็อดอ่านสเปกแล้วประกอบอ็อบเจกต์ runtime เองผ่าน `kernel/` + `adapter/` ทำให้:
- vanilla เปลี่ยน schema ของ `noise_settings`/`density_function`/`biome` เมื่อไรก็ไม่ทำให้โลกโหลดไม่ขึ้น (แก้แค่ adapter)
- vanilla เปลี่ยนคณิตศาสตร์ของ noise/spline/biome lookup เมื่อไรก็ไม่กระทบผลลัพธ์ (คณิตศาสตร์อยู่ใน `kernel/`)

### 4.1 ข้อมูลขั้นต่ำของ v1 (ขอบเขตงานสร้างเอง)

| หมวด | จำนวนโดยประมาณ | หมายเหตุ |
|---|---:|---|
| noise (spec) | 6–8 | terrain, erosion, ridge, detail, cave, surface |
| density function (spec) | 120–180 | สร้างจากสเปกเป็นชั้น ๆ ใน schema ของเรา |
| biome | 20–45 | biome ใหม่ของเรา + vanilla ที่ไม่ต้องแก้ |
| configured/placed feature | 30–60 | ต้นไม้/แร่/สระ/ถ้ำของเรา |
| configured carver | 2–4 | cave/canyon |
| structure + structure_set | 4–8 | mineshaft, stronghold, ancient city, trial chamber |
| dimension_type | 1 | อยู่ใน `twg_pin` ของโลก |

---

## 5. Frozen Kernel — กลไก "อัปเดต Minecraft แล้วไม่มีรอยขาด"

### 5.1 หลักการ

โลกที่เจนแล้วจะไม่มีรอยขาดเมื่ออัปเดต MC ได้ ก็ต่อเมื่อ **chunk ใหม่ที่ต่อขอบโลกเดิมถูกคำนวณด้วยสมการเดิมทุกบิต** สิ่งที่เปลี่ยนตาม MC version ได้มี 3 กลุ่ม:

| กลุ่ม | ตัวอย่าง | ผลถ้าไม่ตรึง |
|---|---|---|
| A. คณิตศาสตร์ terrain/biome | `NormalNoise`, `BlendedNoise`, `spline`, `interpolated`, `flat_cache`, การ lerp density | ความสูง/biome เปลี่ยน → กำแพงที่ขอบ |
| B. schema ข้อมูล | รูปแบบ JSON `noise_settings`, `density_function`, `multi_noise` | โลกโหลดไม่ขึ้น หรือค่าเพี้ยน |
| C. ขั้นตอนหลัง terrain | aquifer, carver, feature (ต้นไม้/แร่), structure | รายละเอียดใน chunk ใหม่ต่างจากเดิม (ไม่ใช่กำแพง แต่เห็นได้) |

### 5.2 สิ่งที่ `kernel/` ทำเอง (กลุ่ม A + B — ตรึง 100%)

```
studio.timeandtime.worldgen.kernel
├── df/  Add, Mul, Min, Max, Abs, Square, Clamp, Constant, YClampedGradient,
│        Noise, ShiftedNoise, FlatCache, Interpolated, Spline          ← 11 ชนิดที่ใช้ + ตัวช่วย
├── noise/  OctavePerlinNoise (sampler ของเราเอง: firstOctave, amplitudes, legacy flag)
├── biome/  MultiNoiseSelector (เลือก biome จาก climate parameter ตามตารางใน spec ของเรา)
├── surface/ SurfaceEngine (ประเมิน surface rule จาก spec ของเราเป็นคอลัมน์)
└── Kernel.java (ประกอบทุกอย่างจาก spec + seed → DensityEvaluator / BiomeSampler / SurfaceSampler)
```

- **ไม่เรียก `DensityFunction`/`NormalNoise` ของ vanilla เลย** — เราเขียน sampler/DF เองทั้งหมด (คณิตศาสตร์ง่ายและสั้นกว่า vanilla เพราะใช้แค่ 11 ชนิด)
- **adapter/** เป็นชั้นเดียวที่แตะชนิดของ MC: แปลง `DensityEvaluator` ของเราเป็น `DensityFunction` ตัวห่อ (ให้ `NoiseChunk` ของ vanilla เรียก interpolate/aquifer/fill ได้), แปลง `BiomeSampler` เป็น `BiomeSource`, แปลง `SurfaceSampler` เป็นการ apply พื้นผิว
- เมื่อ MC อัปเดตแล้ว API เปลี่ยน → แก้แค่ `adapter/`; ผลลัพธ์จาก `kernel/` เท่าเดิม → **chunk ใหม่ต่อกับ chunk เดิมเป๊ะ**
- `twg:frozen` เป็น `ChunkGenerator` ของม็อด (codec อ่านแค่ `{ "bundle": "twg_v1" }`) — `twg_pin` เขียน dimension JSON ว่า `"generator": {"type": "twg:frozen", "bundle": "twg_v1"}`; ไม่มี `noise_settings` ของ vanilla ในเส้นทาง terrain เลย

### 5.3 กลุ่ม C (aquifer/carver/feature/structure) — ตรึงด้วยข้อมูล + golden + ทางถอย

- carver/feature/structure ใช้ชนิดของ vanilla แต่ **ค่าทั้งหมด (ความถี่, ขนาด, ตำแหน่ง, ลำดับ) มาจาก spec ของเรา** และถูก pin กับ bundle
- Golden Fixture วัดทั้ง terrain + biome + surface + จำนวน/ชนิด feature ต่อ chunk → ถ้า MC เปลี่ยนพฤติกรรม vanilla จนผลไม่ตรง **CI แดง ห้ามปล่อย**
- ถ้าเกิดจริง มี 2 ทาง: (ก) เพิ่ม adapter/การตั้งค่าให้ผลตรง (ข) ยกระดับขั้นตอนนั้นเข้า `kernel/` (เช่น aquifer/surface ใน MVP ทำเองอยู่แล้ว; carver/feature ทำเองได้ในภายหลัง) — โลกเดิมไม่พังระหว่างนี้ เพราะ chunk เดิมไม่ถูกเจนใหม่
- สรุปการรับประกัน: **กลุ่ม A+B = ตรึง 100% ในโค้ด; กลุ่ม C = ตรึงด้วยข้อมูล + ดักด้วย golden ก่อนปล่อยทุกครั้ง**

### 5.4 Golden Fixture (ด่านตรวจก่อนปล่อยทุกเวอร์ชัน)

- `src/test/resources/golden/twg_v1/<mc>.json`:
  - seed: `0`, `12345`, `-4172144997902289642`
  - ค่า density ทุก slot ที่จุดสุ่ม 64 คอลัมน์ × y ∈ {-60, 0, 40, 63, 200, 600, 1200, 1800, 2040}
  - biome 256 จุด, ความสูงผิว 256 คอลัมน์, **ยอดสูงสุด (heightmap = 2048)**, ช่วงอากาศเหนือ 2047 (ต้องไม่มีบล็อกธรรมชาติ)
  - จำนวน/ชนิด feature ต่อ chunk ในตัวอย่าง 3×3 chunk
  - canonical JSON → sha256
- CI: `./gradlew build` รัน golden test บน MC 26.3; ตอน bump MC เพิ่ม matrix `[26.3, 26.4]` ชั่วคราว → v1 ต้องผ่านทั้งคู่
- integration: dedicated server seed ตายตัว gen 9×9 chunk → hash block state (ไม่รวม timestamp) เทียบ fixture
- `peakHeightTest`: `max(heightmap) == 2048`, ไม่มีบล็อกธรรมชาติเหนือ 2047, และ `buildTopY == 2047` (วางบล็อกได้ถึง Y 2047 (เพดานจริงของ 26.3))

---

## 6. การล็อกโลก (World Pin)

### 6.1 ไฟล์สถานะ

`world_twg/data/twg/world.json`

```json
{
  "schema": 1,
  "bundle": "twg_v1",
  "seed_source": "vanilla-random",
  "created_mc": "26.3",
  "pinned_at": "2026-12-20T00:00:00Z",
  "frontier": null
}
```

| ค่า `bundle` | ความหมาย |
|---|---|
| `twg_v1` | โลกใหม่ของ `twg` — generator ของเราความสูง 2112 (ยอดธรรมชาติ 2048, สร้างได้ถึง 2047) |
| `legacy` | โลกเก่าที่ไม่ใช่ของ `twg` (เช่นโลกหลักเดิม) — ม็อดไม่แตะ generator/ความสูงเลย |
| `missing` | pin ชี้ bundle ที่ jar ไม่มี → ปฏิเสธเปิดพร้อมข้อความ (ไม่ fallback เงียบ) |

> **seed:** ไม่เก็บใน `world.json` — seed ตัวจริงอยู่ใน `level.dat` (vanilla สุ่มให้ตอนสร้างโลกครั้งแรก) `twg` อ่านจาก `level.dat` อย่างเดียว ไม่มี option override

### 6.2 datapack ในโฟลเดอร์โลก

```
world_twg/datapacks/twg_pin/
  pack.mcmeta                     {"pack":{"pack_format":107,"supported_formats":[1,999],"description":"Time WorldGen pin: twg_v1"}}
  data/minecraft/dimension/overworld.json
  data/minecraft/dimension_type/overworld.json
  data/twg/pin.json               สำเนา pin (กู้คืนได้ถ้า world.json หาย)
```

`data/minecraft/dimension/overworld.json`:

```json
{
  "type": "minecraft:overworld",
  "generator": { "type": "twg:frozen", "bundle": "twg_v1" }
}
```

`dimension_type/overworld.json` ของเรา (ย่อ):

```json
{
  "ultrawarm": false, "natural": true, "coordinate_scale": 1.0,
  "has_skylight": true, "has_ceiling": false, "ambient_light": 0.0,
  "fixed_time": false, "piglin_safe": false, "bed_works": true,
  "respawn_anchor_works": false, "has_raids": true,
  "logical_height": 2112, "min_y": -64, "height": 2112,
  "infiniburn": "#minecraft:infiniburn_overworld",
  "effects": "minecraft:overworld",
  "monster_spawn_light_level": 0, "monster_spawn_block_light_limit": 0
}
```

> **ทำไมเขียนในโฟลเดอร์โลก:** ติดไปกับ world save (backup/ย้ายเซิร์ฟเวอร์), priority สูงกว่า mod datapack, และทำให้โลกถูกตรึงกับ generator เดิมถาวรโดยไม่ขึ้นกับ jar ที่อัปเดต

### 6.3 boot sequence

1. `onInitialize()`: หาโฟลเดอร์โลกจาก `level-name` (`server.properties`) / args → ค่าเป้าหมาย `world_twg`
2. โหลด spec bundle + ตรวจ hash (fail-closed)
3. มี `twg_pin`?
   - มี + bundle มีใน jar → ใช้ต่อ
   - มี + bundle ไม่มี → **ปฏิเสธเปิด** พร้อมบอกชื่อ bundle ที่ต้องใช้
   - ไม่มี + โลกใหม่ (ยังไม่มี `level.dat`) → pin = bundle ล่าสุด (`twg_v1`) → เขียน `twg_pin` + `world.json` **ก่อน vanilla โหลด registry**
   - ไม่มี + โลกเก่า → pin = `legacy`, **ไม่เขียน dimension ทับ**
4. `SERVER_STARTED`: ถ้า frontier active → เปิด blend; log สรุปสถานะให้ OP

### 6.4 อัปเดตเวอร์ชันแบบปกติ (ไม่แตะโลกเดิม)

- โลก pin `twg_v1` → chunk ใหม่ใช้ `kernel` + spec `twg_v1` เดิมทุกบิต → **ไม่มีตะเข็บ**
- chunk เดิมไม่ถูกอ่าน/เขียนใหม่
- อัปเดต `twg` ที่มี `twg_v2` → โลกเดิมยังใช้ `twg_v1` (spec เก่าอยู่ใน jar ตลอดไป)
- อัปเดต MC → golden fixture เป็นตัวตัดสิน (ข้อ 5.4); ผ่านแล้วปล่อยได้

### 6.5 การย้าย bundle ในอนาคต (`/twg migrate twg_v2`) + แถบเบลนด์ 2048

```mermaid
flowchart LR
    SNAP["Frontier Snapshot<br/>บิตแมป chunk เดิม"] --> DRY["--dry-run<br/>ประเมินเวลา/พื้นที่"]
    DRY --> COMMIT["เขียน frontier (active)<br/>atomic"]
    COMMIT --> SWAP["สลับ twg_pin → twg_v2<br/>tmp+rename"]
    SWAP --> BLEND["chunk ใหม่ในแถบ 2048 บล็อก<br/>ผสม v1↔v2"]
    BLEND --> DONE["พ้นแถบ = v2 ล้วน"]
```

- `d(x,z)` = ระยะถึง chunk เดิมที่ใกล้สุด (multi-source BFS เฉพาะแถบ ≤ `blend_blocks`)
- `w = smoothstep(clamp(d / 2048, 0, 1))` → `w=0` ติดของเดิม (v1 100%), `w=1` ที่ 2048 บล็อก (v2 100%)
- 2048 บล็อก = **128 chunk** จากขอบเขตเดิม (ค่าเริ่มต้นที่เลือก) — ทางลาดนุ่มกว่า 512 มาก เหมาะกับภูมิประเทศที่มียอดถึง 2048
- ตารางน้ำหนักตัวอย่าง: `d=256 → w≈0.04` · `d=512 → w≈0.16` · `d=1024 → w=0.50` · `d=1536 → w≈0.84` · `d=2048 → w=1.00`
- ต้นทุน: เฉพาะ chunk ในแถบ 128 chunk รอบขอบเดิมต้องคำนวณสอง generator (~1.6–2× ของปกติ); นอกแถบไม่โดน; เกิดครั้งเดียวตอน migrate และโลกที่สร้างใหม่ (`world_twg`) ไม่ได้ใช้แถบนี้เลย
- เบลนด์ใน `kernel`: density ทุก slot + climate parameter (→ biome เปลี่ยนนุ่มเอง) + surface rule ตาม `w`
- structure ใหม่ของ v2 อนุญาตเฉพาะ `w ≥ 1`; stronghold ring คงของ v1 ในโลกที่ migrate
- crash-safe: `BlendState` เป็นฟังก์ชันบริสุทธิ์ของ `(snapshot, blend_blocks, coords)` → resume ได้ทันที
- ยกเลิกได้เฉพาะเมื่อยังไม่มี chunk ใหม่ถูกเจนในแถบ
- **ไม่เกี่ยวกับโลกใหม่** — โลกใหม่ใช้ `twg_v1` ตั้งแต่ chunk แรก ไม่มีรอยต่อ

---

## 7. การเปิดโลกใหม่ `world_twg`

### 7.1 ทำไมโลกใหม่

| | โลกหลักเดิม | **โลกใหม่ `world_twg` (เลือก)** |
|---|---|---|
| ความสูงโลก | ติดที่ความสูงเดิม (ปกติ 384 → ยอดได้แค่ Y 319) | ตั้ง 2112 ได้ตั้งแต่สร้าง → **ยอด 2048 + สร้างถึง 2047** |
| ข้อมูลผู้เล่น | เสี่ยงถ้าแตะ | ไม่มีข้อมูลเดิม — ปลอดภัย 100% |
| ภูมิประเทศใหม่ | ต้อง height upgrade + migrate + เบลนด์ | ได้เต็มรูปแบบตั้งแต่ chunk แรก |
| rollback | ต้องคืน backup ทั้งโลก | ลบ/สร้างโฟลเดอร์โลกใหม่ได้ทันที |
| โลกเดิม | — | **ไม่ถูกแตะเลย** (pin `legacy`) |

> การเปลี่ยนความสูงโลกย้อนหลังไม่รองรับโดย Minecraft (chunk ผูกจำนวน section/heightmap/light กับความสูงเดิม) — โลกใหม่จึงเป็นทางเดียวที่ได้ทั้งยอด 2048 และ build limit 2047 อย่างสะอาดและปลอดภัย

### 7.2 ขั้นตอนเปิดโลกใหม่

1. ตั้ง `level-name=world_twg` ใน `server.properties` (หรือปล่อยให้ค่าเริ่มต้นชี้โฟลเดอร์นี้) — `twg` อ่านค่านี้และดูแลโฟลเดอร์ `world_twg`
2. boot ครั้งแรก: ยังไม่มี `level.dat` → `twg` เขียน `world_twg/datapacks/twg_pin/` (bundle `twg_v1`, height 2112) + `world_twg/data/twg/world.json` ก่อน vanilla สร้างโลก
3. vanilla สร้างโลกด้วย **seed สุ่ม** (พฤติกรรมปกติของ dedicated server เมื่อไม่มี seed ระบุ) — `twg` ไม่แตะ seed
4. ตรวจรับ (M4): รัน `python3 tools/verify_world.py run/world_twg --expect-blocks` (decode region file) — ต้องได้ `max WORLD_SURFACE 2048`, `blocks above 2047: 0`, probe (8,2047,8)=stone, (9,2048,8)=None

   - `/twg status` → bundle `twg_v1`, height 2112, `buildTopY 2047`, pin ตรง
   - `/twg peakcheck 2000` → `max(heightmap) == 2048`, ไม่มีบล็อกธรรมชาติเหนือ 2047
   - ทดสอบวางบล็อกได้ถึง Y 2047 (เพดานจริงของ 26.3)
   - spawn อยู่ช่วง Y 60–120, ไม่มี chunk error ใน log
5. gen ล่วงหน้า `/twg pregen start 2000` (≈ 1.2–2.4 GB) ก่อนเปิดให้ผู้เล่น
6. เปิดใช้กับผู้เล่น: จุดวาร์ป/พอร์ทัล/เลือกโลกตามเครื่องมือของเซิร์ฟเวอร์ (งานปฏิบัติการ ไม่ใช่โค้ดใน `twg`)
7. โลกหลักเดิม: คงสถานะเดิม 100% — `twg` แค่ pin เป็น `legacy` และไม่แตะไฟล์ใด ๆ ของโลกนั้น

### 7.3 งบดิสก์ของโลกใหม่

- โลกสูง 2112 ใช้พื้นที่ต่อ chunk ประมาณ 40–75 KB (chunk ส่วนมากเป็นอากาศอัดได้ดี) → รัศมี 2,000 บล็อก ≈ 39k chunk ≈ 1.6–2.9 GB; รัศมี 10,000 บล็อก ≈ 980k chunk ≈ 39–73 GB
- `pregenMinFreeDiskGb = 40`, pregen สั่งโดยแอดมินเท่านั้น

---

## 8. ภาคผนวก (ไม่ใช่งานของแผนนี้): ถ้าวันหน้าอยากย้ายโลกเดิมมาใช้ `twg`

- ต้องมีเครื่องมือ `twg-tools height-upgrade --world <path> --from 384 --to 2112` (offline): rewrite `Heightmaps` ตามความสูงใหม่, ตั้ง `isLightOn=0`, คง `sections`/block entities/บล็อกเดิมทั้งหมด
- ต้อง backup เต็ม + ทดสอบบนสำเนาโลกก่อน + สลับ `twg_pin` เป็น `twg_v1` พร้อม frontier snapshot + blend
- เกณฑ์ผ่าน: ไม่มีบล็อกหาย, แสงปกติ, ตะเข็บต่อเนื่อง (ΔY ≤ 2 ต่อ 16 บล็อก), rollback ได้
- ความเสี่ยงสูง — ต้องเป็น milestone แยกพร้อมหน้าต่างปิดเซิร์ฟเวอร์และการอนุมัติ

---

## 9. Pregen (โลกสูง 2112)

**twg ไม่มี pregen engine ของตัวเอง** — การ gen ล่วงหน้าเป็นงานของเครื่องมือที่ทำได้ดีกว่า
(Chunky) ส่วน twg ทำหน้าที่แค่ "วางแผน + รายงาน" เพื่อไม่ต้องดูแล generator ที่สอง
ที่ต้องตามทุก MC bump และไม่ต้องแย่ง chunk pipeline กับตัว generator หลัก

### 9.1 ฝั่ง twg: ที่ปรึกษา pregen

- `/twg pregen info [radius]` — พิมพ์แผนพร้อมคำสั่ง Chunky ที่ copy ไปใช้ได้จริง
  (world id / center / radius / shape / start) + จำนวน chunk, ประมาณดิสก์, พื้นที่ว่าง, เพดาน MSPT
- `/twg status` มีบรรทัด `pregen/frontier` — จำนวน region/chunk บนดิสก์, ขนาด, รัศมีที่เห็น, ดิสก์เหลือ
- อ่าน chunk ที่มีอยู่จาก **header 1024 ช่อง** ของ `.mca` เท่านั้น (ไม่ inflate chunk)
  ทำให้สั่งบนโลกหลาย GiB ได้ทันที
- คำนวณเป็น pure math (`PregenAdvisor`) แยกจาก MC type → unit test ได้

### 9.2 เจ้าของ pregen: twg แต่ผู้เดียว

`timesmp-openworld` **ไม่มีระบบ pregen แล้ว** — ลบ `PregenManager`, `/pregen`,
ตัวเรียกใน tick loop และ `/api/pregen` ออกแล้ว (branch `tsmp-openworld-nopregen`)

เหตุผล: เคยมี pregen 3 ตัวอยู่พร้อมกัน (PregenManager ของ openworld, ของ
`tsmp-pregen-twg`, และ advisor ของ twg) ซึ่งแย่ง chunk pipeline เดียวกัน และมีได้
ตัวเดียวเท่านั้นที่ถูก

แยกหน้าที่ให้ชัด:

| ใคร | ทำอะไร |
|---|---|
| **twg mod** | เจ้าของ pregen: `/twg pregen info [radius]`, `/twg status` (`pregen/frontier`), `/twg peakcheck` |
| **Chunky** | engine ที่สร้าง chunk จริง (twg ไม่มี engine ของตัวเอง) |
| **`tsmp-pregen-twg`** | branch ที่เก็บ PregenManager แบบ twg-aware ไว้เป็นทางเลือก (disk estimate ด้วย height จริง, ปฏิเสธถ้า Chunky กำลังรัน, resume ได้) |
| **`timesmp-openworld`** | ไม่มี pregen — ไม่ gen chunk ล่วงหน้าเลย |

### 9.3 ลำดับการรัน

1. `/twg status` → ยืนยัน `height_match: true`
2. `/twg pregen info 1000` → copy คำสั่ง Chunky
3. รัน Chunky จนจบ (ดู `/chunky progress`) — **ห้ามรัน pregen ตัวอื่นพร้อมกัน**
4. `/twg status` → ดู `pregen/frontier` ว่า chunk ครอบรัศมีที่ต้องการจริง

### 9.4 เกณฑ์ผ่าน M6

- `/twg pregen info` พิมพ์คำสั่ง Chunky ที่ใช้ได้จริง (unit test ครอบ `chunkyCommands`)
- `RegionIndex` นับ chunk จาก header ถูกต้อง ทั้ง layout ใหม่และ legacy (unit test ครอบ)
- `timesmp-openworld` ไม่มี pregen เหลือ (grep แล้วไม่เจอ `PregenManager`) และ `compileJava` ผ่าน
- `tsmp-pregen-twg` รู้ `height`/`build_top_y` ของ twg, ข้าม chunk เดิมได้, และปฏิเสธเมื่อ Chunky กำลังทำงาน
- MSPT ตอนไม่มีคน ≤ 38

---

## 10. คำสั่ง / config / การแยกจาก `timesmp`

| คำสั่ง `/twg` (OP 4) | ทำอะไร |
|---|---|
| `status` | โลก, pin, seed (แสดงเฉพาะ OP), ความสูงจริง vs ที่ pin, frontier, pregen |
| `bundles` | bundle ใน jar + hash + MC ที่ทดสอบ |
| `verify` | ตรวจ manifest/hash, `twg_pin` ตรงกับ `world.json` |
| `migrate <bundle> [--blend <n>] [--dry-run]` | snapshot → สลับ pin → เปิด blend (สำหรับ bundle ใหม่ในอนาคต) |
| `migrate status|cancel` | ดู/ยกเลิก (ยกเลิกได้เฉพาะยังไม่มี chunk ใหม่ในแถบ) |
| `pregen start|stop|status|resume` | gen ล่วงหน้า |
| `peakcheck [radius]` | สแกนยอดสูงสุด: `heightmap == 2048`, ไม่มีบล็อกธรรมชาติเหนือ 2047, รายงาน `buildTopY` |
| `sample <x> <y> <z>` | debug density/ภูมิอากาศ/น้ำหนัก blend (จาก kernel) |

`config/twg/twg.properties` (ไฟล์ของ `twg` เท่านั้น)

| key | ค่าเริ่มต้น | ความหมาย |
|---|---|---|
| `enabled` | `true` | เปิด/ปิดการจัดการ pin |
| `defaultBundle` | `latest` | bundle ของโลกใหม่ (`latest`/ระบุชื่อ) |
| `blendBlocks` | `2048` | ความกว้างแถบเบลนด์เริ่มต้น (128 chunk) |
| `frontierMarginChunks` | `2` | ระยะกันชนก่อนเริ่มนับ `d` |
| `pregenMaxMspt` | `38` | เพดาน MSPT ตอนไม่มีคน |
| `pregenMinFreeDiskGb` | `40` | หยุด pregen เมื่อดิสก์เหลือน้อย |
| `strictBundleHash` | `true` | fail-closed เมื่อ hash ไม่ตรง |
| `allowUnknownPin` | `false` | โลก pin bundle ที่ไม่มี → ปฏิเสธเปิด |
| `peakLimitY` | `2047` | เพดานแข็งของภูมิประเทศธรรมชาติ (generator) |
| `peakHeightmap` | `2048` | ค่า heightmap ยอดเขาสูงสุดที่ต้องได้ |
| `buildTopY` | `2047` | บล็อกสูงสุดที่วางได้ (จาก `height = 2112`) |

**แยกขาดจาก `timesmp`:** ไม่มี HTTP server, ไม่มี route, ไม่มีหน้าเว็บ, ไม่มีไฟล์ state/config ร่วม, ไม่มีคำสั่งซ้อนกัน — ตัว `timesmp` ไม่ต้องแก้แม้แต่บรรทัดเดียว

---

## 11. งบประสิทธิภาพ

| รายการ | เป้าหมาย |
|---|---|
| chunk นอกแถบเบลนด์ | 0% overhead (ไม่เข้า hook) |
| chunk ในแถบเบลนด์ | ≤ 2.2× density cost, แถบ 2048 บล็อก (128 chunk รอบขอบเดิม) |
| chunk ใหม่ (ความสูง 2112) | ≤ 2.5× เวลาเทียบโลก 384 ที่ตั้งค่าเดียวกัน; วัดใน M3 (ส่วนบน 528 บล็อกเป็นอากาศ) |
| MSPT ระหว่าง pregen (ไม่มีคน) | ≤ 38 ms |
| RAM ต่อ chunk ที่โหลด | ≤ 1.5× ของโลก 384 (section ว่างถูก optimize) |
| boot | ตรวจ manifest ≤ 50 ms, ตรวจ pin ≤ 5 ms |
| snapshot | 1 บิต/chunk (โลก 20k×20k ≈ 49 KB) |

---

## 12. โครงสร้างโค้ด

```
studio.timeandtime.worldgen
├── TimeWorldGen.java            entrypoint
├── spec/  SpecBundle, SpecLoader, SpecValidator     (อ่าน schema ของเรา + ตรวจ hash)
├── kernel/                      (ข้อ 5.2 — คณิตศาสตร์ของเราเองทั้งหมด)
│   ├── df/  noise/  biome/  surface/  Kernel.java
├── adapter/                     (จุดเดียวที่แตะชนิด/API ของ MC)
│   ├── KernelDensityFunction.java   (ห่อ kernel → vanilla DensityFunction)
│   ├── KernelBiomeSource.java
│   ├── FrozenChunkGenerator.java    (codec twg:frozen)
│   └── SurfaceAdapter.java
├── pin/  WorldPin, PinStore, PinDatapackWriter
├── migrate/  FrontierSnapshot, FrontierDistance, BlendWeight, BlendState
├── pregen/  PregenJob, RegionSkip
├── command/  TwgCommand
└── config/  TwgConfig
```

---

## 13. Milestones และเกณฑ์ผ่าน

| M | งาน | เกณฑ์ผ่าน |
|---|---|---|
| **M0** ✅ | โครงตั้งต้น standalone (มีแค่ `twg`) + CI + แผน v5 | `Build` ผ่าน ได้ `twg.jar` |
| **M1** ✅ | `spec/v1/*` (schema ของเรา) + `build_bundle.py` + `validate_bundle.py` + `bundle.json`/hash + `verifyBundleManifests`/`verifyNoForeignData` | ประกอบ `twg_v1` ได้ซ้ำได้ deterministic; ไม่มีไฟล์/ค่าจาก pack ต้นแบบ; validator ผ่าน (reference ครบ, เพดานธรรมชาติ 2047, ยอด 2048, `height=2112`/`buildTopY=2047`) — ผ่าน CI แล้ว |
| **M2** ✅ | **Frozen Kernel**: noise sampler, spline/expr evaluator, multi-noise biome selector, surface engine + `SpecBundle` (fail-closed hash) + golden test | Java kernel ตรงกับ Python reference ทุกบิต (3 seeds × 12 samples + peak 2047/2048), `verifyBundle` ผ่าน CI, และ `twg:frozen` generator/adapter ต่อเข้าเกมแล้วใน M3 |
| **M3** ✅ | ต่อ kernel เข้าเกม: worldgen ทำงานจริงบน dedicated server, `WorldPin`/`PinStore`/`PinDatapackWriter`, boot hook, `/twg status|bundles|verify`, config | โลกใหม่ `world_twg` ถูก pin `twg_v1` อัตโนมัติด้วย seed สุ่ม; โลกเก่าถูก pin `legacy` โดยไม่ถูกแก้; เข้าเกมแล้วภูมิประเทศตรงกับ kernel sample; วางบล็อกได้ถึง Y 2047 (เพดานจริงของ 26.3) |
| **M4** ✅ | Golden fixtures (unit + region) + `peakHeightTest` (`heightmap == 2048`, build limit 2047) + CI matrix + คู่มือ bump MC | `goldenTest` ผ่านบน 26.3; `/twg peakcheck`: ยอดธรรมชาติ = 2048, ไม่มีบล็อกธรรมชาติเหนือ 2047; วางบล็อกได้ถึง Y 2047 (เพดานจริงของ 26.3); ทดลอง bump MC แล้ว v1 ผ่านหรือหยุดก่อน merge — ผ่านครบ (1458 chunk จริง: WORLD_SURFACE 2048, บล็อกสูงสุด 2047, เหนือเพดาน 0) |
| **M5** ✅ | `FrontierSnapshot` (sparse band, resumable), `BlendWeight`, `FrontierStore` (atomic), `BlendKernel`, `MigrationPlan` (วัด seam จริง), `ColumnSource` + `MigrationBinder` ต่อเข้า `FrozenChunkGenerator`, structure gating, `/twg migrate` + `dry-run` + `status` + `cancel` | frontier/weight/store/blend/plan/seam unit + acceptance ผ่าน: ramp 1.10 บล็อกต่อ 16, blended step ในแถบต่ำกว่าจุดชันสุดของภูมิประเทศเอง, cancel ถูกปฏิเสธหลังมี chunk ในแถบ, resume ให้ weight เท่าเดิมทุก cell, seam ที่ใหญ่เกินถูกปฏิเสธพร้อมแนะนำแถบที่ใช้ได้ — พิสูจน์จริงข้าม bundle บน seed 2026: `maxDelta` 24.0, `stepPer16` 0.28125 (limit 2.0), old terrain ตรง v1 ทุกคอลัมน์, boundary step 77 < allowed 102 |
| **M8** ✅ | Multi-bundle: `spec/bundles.txt` (`twg_v1`, `twg_v2`), `twg_v2` = v1 + `uplift` +24, tooling อ่านหลาย bundle (`--bundle`), `Bundles.latest() = twg_v2`, generate-time gating (`applyBiomeDecoration`/`createStructures` คืนearlyเมื่อ weight < 1) | `validate_bundle` OK ทั้ง 2 bundle; `CrossBundleMigrationTest` 6/6 บน kernel จริง; world ใหม่ pin v2, world เดิม migrate v1→v2 ได้จริงโดยภูมิประเทศเดิมไม่ถูกเขียนทับ |
| **M6** ✅ | twg ไม่มี pregen engine: `PregenAdvisor` + `/twg pregen info`, `RegionIndex`/`RegionPeakScan`, `/twg status` รายงาน `pregen/frontier`; `timesmp-openworld` **ลบ pregen ออกทั้งหมด** (PregenManager, `/pregen`, tick hook, `/api/pregen`) | `/twg pregen info` พิมพ์คำสั่ง Chunky ที่ใช้ได้จริง, `RegionIndex` นับ chunk จาก header ถูกต้อง (fixture .mca จริง), openworld ไม่เหลือ `PregenManager` และ `compileJava` ผ่าน, `tsmp-pregen-twg` เก็บ PregenManager แบบ twg-aware ไว้เป็นทางเลือก |
| **M7** ✅ | Hardening + release pipeline (`twg.jar`) + `docs/INSTALL.md`, `docs/MIGRATION.md`, `docs/MC-BUMP.md`; CI matrix เพิ่ม suite ของ M5 ทั้งหมด | รีลีสผ่าน CI (`twg-latest`), คู่มือติดตั้ง/อัปเดต/migrate ครบ, CI gate ครอบ seam regression (104 tests / 14 suites), `validate_bundle` OK |

ลำดับ: **M1 → M2 → M3 → M4 → M5 → M6 → M7 → M8** — ครบทุก M แล้ว (M2/M3 ทำคู่กันตามที่แผนกำหนด)
(M2 เป็นงานใหญ่ที่สุดของแผน — เขียน sampler/DF เองทั้งหมด แต่เป็นสิ่งที่ทำให้ "อัปเดต MC ไม่มีรอยขาด" เป็นจริงได้)

---

## 14. ความเสี่ยง

| ความเสี่ยง | ระดับ | ทางลด |
|---|---|---|
| M2 ใหญ่/ใช้เวลานาน | กลาง | ใช้ 11 ชนิด DF ที่จำเป็นจริง; unit test เทียบค่ามือคำนวณ; ทำเป็นขั้น (noise → DF → biome → surface) |
| `twg:frozen` generator ต้องคุยกับ API ภายในของ MC ( aquifer/fill/light ) | กลาง–สูง | adapter รวมจุดเดียว; ใช้ `NoiseChunk`/`ChunkGenerator` ตามสัญญาทางการเท่าที่ทำได้; integration test 9×9 chunk |
| chunk สูง 2112 ทำให้ TPS/เวลาเจน/แสงสูงเกิน | **สูง** | วัดใน M3 (โดยเฉพาะ skylight ถึง Y 2576), งบข้อ 11, ติด c2me/ScalableLux แยก; ทางถอยลด `height` (เช่น 2112) โดยยอมเสียที่สร้างเหนือ 2047 |
| vanilla เปลี่ยนขั้นตอนกลุ่ม C (carver/feature) | กลาง | golden จับก่อนปล่อย; ย้ายเข้า kernel ถ้าจำเป็น |
| ดิสก์โลกใหม่โตเร็ว | กลาง | งบข้อ 7.3, `pregenMinFreeDiskGb = 40` |
| stronghold/structure ข้ามตะเข็บตอน migrate v1→v2 | กลาง | gating `w ≥ 1`, คง ring v1 |
| ผู้เล่นแก้/ลบ `twg_pin` | ต่ำ | ซ่อมจาก `world.json`/`pin.json`; หายทั้งคู่ = pin legacy + เตือน OP |
| downgrade jar (bundle หาย) | ต่ำ | `allowUnknownPin=false` → ปฏิเสธเปิด |
| โลกใหม่ถูกสร้างก่อน `twg_pin` พร้อม | ต่ำ | เขียน `twg_pin` ใน boot hook ก่อน world โหลด; ตรวจซ้ำก่อน chunk แรก |

---

## 15. คำถามที่เหลือ (ก่อน M1/M2)

1. **ธีม/ชื่อ biome ของ v1** — ใช้ชื่อชุดใหม่ของเรา (แนะนำ) หรือคงชื่อกลาง ๆ แบบ vanilla เพื่อให้ผู้เล่นคุ้นเคย
2. **M2 Frozen Kernel** ยืนยันทำเต็มรูปแบบตั้งแต่ต้น (ใช้เวลา/งานมากกว่า แต่การันตีอัปเดต MC ไม่มีรอยขาด) — แผนนี้ถือว่ายืนยันแล้ว
3. **ฟีเจอร์คอนเทนต์ของ v1** — เอาเฉพาะ terrain + biome + ถ้ำ/แร่/ต้นไม้พื้นฐานก่อน แล้วค่อยเพิ่ม structure พิเศษใน `v2` หรือทำครบใน v1