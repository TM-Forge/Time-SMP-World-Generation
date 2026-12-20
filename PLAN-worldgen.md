# แผนงาน: Time WorldGen (`twg`) — world generation Minecraft 26.3 (ข้อมูลของเราเอง, ยอดเขา 2048, เปิดโลกใหม่)

> **สถานะ:** ร่างแผน v3 ตามข้อตัดสินใจล่าสุด — โครงตั้งต้น (M0) อยู่ที่รากของ branch นี้แล้ว
> **สภาพแวดล้อม:** Minecraft 26.3 (Fabric Loader 0.20.1, Loom 1.19-SNAPSHOT, Fabric API 0.165.2+26.3, Java 25)
> **บิลด์:** GitHub Actions เท่านั้น (`.github/workflows/build.yml`)
>
> **ข้อตัดสินใจที่ล็อกแล้ว**
> 1. **branch นี้มีแค่ม็อด `twg`** — ลบทุกอย่างที่เกี่ยวกับ `timesmp` และม็อดอื่นออกหมดแล้ว (ไม่มี `src/` เดิม, `libs/`, `icons/`, `docs`, `setup.sh`, `deploy.sh`, แผนอื่น ฯลฯ)
> 2. datapack `JJThunder_To_The_Max_26.2_v0.9.0` ใช้เป็น **แบบอย่างเชิงโครงสร้างเท่านั้น** — **ไม่คัดลอกไฟล์หรือค่าตัวเลขใด ๆ** ข้อมูล worldgen ทั้งหมดเป็นของเราที่สร้างจากสเปกเอง (ข้อ 2)
> 3. **ยอดเขาสูงสุด 2048** — `min_y = -64`, `height = 2112` → บล็อกสูงสุดที่วางได้คือ **Y 2047** (ขอบ 2048) (ข้อ 3)
> 4. **เปิดโลกใหม่สำหรับ `twg`** (`world_twg`) สร้างด้วย `twg_v1` ตั้งแต่ chunk แรก — **ไม่แตะโลกหลักเดิมเลย** (pin `legacy`, ไม่ migrate, ไม่ height upgrade, ไม่เจน chunk เดิมซ้ำ) (ข้อ 7)
> 5. **แยกขาดจาก `timesmp`** — ไม่มีคำสั่ง/ไฟล์ state/config/หน้าเว็บร่วมกัน (ข้อ 11)

---

## 0. สรุปสั้น (TL;DR)

| ประเด็น | ข้อสรุป |
|---|---|
| รีโป/branch | มีเฉพาะโปรเจกต์ `twg` ที่ราก: `build.gradle`, `settings.gradle`, `gradle.properties`, `gradlew`, `src/main/...`, `PLAN-worldgen.md`, `README.md`, `LICENSE`, `.github/workflows/build.yml` |
| ข้อมูล worldgen | เขียนสเปกของเราเอง (`spec/v1/`) → `tools/build_bundle.py` สร้าง JSON ทั้งชุด → `src/main/resources/data/twg_v1/` — ไม่มีไฟล์จาก datapack ต้นแบบใน repo หรือใน jar |
| ทำไมไม่ใช้ datapack ตรง ๆ | มัน override ข้อมูล `minecraft:` ทั้งหมด (DF 175, noise 5, noise_settings 1, biome 42, placed_feature 38, structure 5, structure_set 2, dimension 1, dimension_type 1, tag 1) — ชนกับ vanilla/ม็อดอื่น และไม่มีเวอร์ชันกำกับ |
| ล็อกโลก | โลกผูกกับ `(seed, bundle)` ผ่าน datapack ในโฟลเดอร์โลก `world/datapacks/twg_pin/` — อัปเดตม็อด/MC แล้ว generator เดิมยังทำงานเหมือนเดิม |
| โลกที่ใช้ | **โลกใหม่ `world_twg`** สร้างด้วย `twg_v1` (ความสูง 2112, ยอดถึง 2047) — โลกหลักเดิมไม่ถูกแตะเลย |
| โลกใหม่ไม่ขาดเมื่ออัปเดต | chunk ที่มีอยู่ไม่ถูกแตะ; chunk ใหม่ใช้ bundle ที่ pin ไว้; ถ้าจะเปลี่ยนเป็น bundle ใหม่ (`twg_v2`) ต้องสั่งเองและมี frontier snapshot + แถบเบลนด์ |
| กันพลาดข้าม MC | Golden Fixture Test ใน CI (seed/พิกัดตายตัวเทียบ hash) + bundle เก่าแช่แข็งตลอดไป |
| ขอบเขต | ม็อดแยก `twg` (mod id `twg`) — `timesmp` ไม่ต้องแก้แม้แต่บรรทัดเดียว |

---

## 1. ขอบเขตและกติกาพื้นฐาน

**อยู่ในขอบเขต**
- โปรเจกต์ Fabric server-only `twg` (Java 25, MC 26.3) ที่รากของ branch นี้
- สเปกข้อมูลของเราเอง + เครื่องมือสร้าง bundle + ตัวตรวจสอบ
- ระบบ pin โลก, migrate + blend (สำหรับ bundle ในอนาคต), pregen, คำสั่ง `/twg`, config, golden test, CI

**นอกขอบเขต**
- client mod / singleplayer
- การแก้ไข block หรือ chunk ที่เจนแล้ว
- การเชื่อมกับ `timesmp` (ไม่มี HTTP, ไม่มี route, ไม่มีไฟล์ config/state ร่วม, ไม่มีคำสั่งร่วม)
- การย้าย/แปลงโลกหลักเดิม (ดูภาคผนวกข้อ 8 — เก็บไว้เป็นทางเลือกในอนาคต ไม่ใช่งานของแผนนี้)

**กติกาเหล็ก 8 ข้อ (ใช้ตอนรีวิว PR)**
1. ห้ามแก้ bundle ที่รีลีสแล้ว (`twg_v1/`, ...) — เปลี่ยน generator = สร้าง bundle ใหม่ + CI ตรวจ sha256
2. ห้าม override `minecraft:` worldgen data จากใน jar — `minecraft:dimension/overworld` อยู่ใน `twg_pin` ของโลกเท่านั้น
3. ห้ามเจนซ้ำ chunk ที่มีข้อมูลอยู่ — ตัดสินจาก header `.mca`
4. ห้ามเปลี่ยน seed ของโลก
5. ห้ามสลับ bundle อัตโนมัติ — ต้องเป็นคำสั่ง OP
6. ห้ามแก้ structure_set / stronghold ring ของ bundle เก่า
7. ห้ามให้ม็อด/datapack อื่นเขียนทับ ID `twg_v*` — ตรวจ conflict ตอน boot
8. ทุกการเปลี่ยน generator ต้องผ่าน Golden Fixture ของ bundle เก่า 100%

---

## 2. นโยบาย "ใช้เป็นแบบอย่าง + สร้างข้อมูลเอง"

### 2.1 สิ่งที่เอามาจาก datapack ต้นแบบ (แนวคิด ไม่ใช่ไฟล์)

| เอามา | หมายเหตุ |
|---|---|
| โครงชั้นข้อมูล: `density_function` แยกกลุ่ม `determiner/`, `combination/`, `realism/`, `new_surface/`, `caves/`, `biome/` | วิธีจัดระเบียบที่อ่านง่าย — เราจัดกลุ่มใหม่ตามสเปกของเรา |
| แนวคิด "climate → factor/jagged/offset → density" | หลักการทั่วไปของ multi-noise worldgen ไม่ใช่ลิขสิทธิ์ของ pack ใด |
| แนวคิด override มิติ overworld ผ่าน datapack | เราใช้เฉพาะใน `twg_pin` ของโลก |
| บทเรียนว่า noise/DF ของ vanilla เปลี่ยนได้ | เป็นเหตุผลที่ต้องมี golden test + namespace แยก |

### 2.2 สิ่งที่ **ไม่** เอามา (ห้ามอยู่ใน repo/jar)

- ไฟล์ JSON ใด ๆ จาก zip ต้นแบบ (ทั้ง 279 ไฟล์)
- ค่า `firstOctave`/`amplitudes` ของ noise, ค่า spline, ค่า threshold, รายการ biome parameter, รายการ feature/structure ของ pack
- ชื่อ biome ที่ pack สร้าง (`molten_peaks*`, `sulfur_caves`, `underground*`) — ของเราใช้ชื่อชุดใหม่ของตัวเอง
- โลโก้/คำอธิบาย/ข้อความใน `pack.mcmeta`

### 2.3 วิธีพิสูจน์ว่า "ข้อมูลเอง"

- ทุก noise ใน bundle เป็น `twg_v1:noise/<ชื่อของเรา>` ที่ประกาศค่าเองใน `spec/v1/noise.json`
- ค่า climate/spline/height ทั้งหมดมาจากไฟล์สเปกที่เรียงเป็นตารางอ่านได้ (`spec/v1/terrain.json`) ไม่ใช่ค่าที่ลอกจาก pack
- `tools/build_bundle.py` เป็นตัวเดียวที่สร้าง JSON → ผลลัพธ์ deterministic (เรียงคีย์, ทศนิยมคงที่) → `bundle.json` เก็บ sha256 ต่อไฟล์
- CI task `verifyNoForeignData` สแกนว่า bundle ไม่มี hash ตรงกับไฟล์ใน zip ต้นแบบ (เก็บเฉพาะรายการ sha256 ไว้เทียบ ไม่เก็บไฟล์) + ไม่มีชื่อ/biome ของ pack
- `README.md` ระบุเครดิตแรงบันดาลใจ ("โครงสร้างได้แนวคิดจาก JJThunder To The Max") โดยไม่แจกจ่ายไฟล์ของเขา

---

## 3. สเปกเป้าหมาย: ความสูงโลกและยอดเขา 2048

### 3.1 ตัวเลขที่ล็อก

| ค่า | ค่า | เหตุผล |
|---|---:|---|
| `min_y` | `-64` | เก็บชั้นหิน/ถ้ำใต้ดินแบบเดิม |
| `height` | `2112` | ต้องเป็นจำนวนเท่าของ 16 และต้องครอบ 0 → `-64 + 2112 = 2048` |
| บล็อกสูงสุดที่วางได้ | **Y 2047** | `min_y + height - 1`; "ยอดเขา 2048" = ระดับขอบ 2048 |
| จำนวน section ต่อ chunk | `132` | `2112 / 16` (vanilla 384 = 24) |
| `logical_height` | `2112` | ให้ portal/teleport ใช้ได้ทั้งช่วง (ต้องเป็นจำนวนเท่าของ 16 และ ≤ height) |
| `sea_level` | `63` | คงระดับน้ำทะเลเดิม |
| `spawn_target` | ช่วงต่ำ (Y ~60–120) | กันไปเกิดบนยอดเขา |
| เพดานภูมิประเทศ | **≤ 2047 ทุกคอลัมน์** | ใส่ `clamp`/`y_clamped_gradient` ปิดท้าย `final_density` |

> หมายเหตุ: datapack ต้นแบบใช้ `height = 2096` (ยอดได้ ~2031) — เราเลือก 2112 เพื่อให้ยอดแตะ 2048 ตาม requirement และยังเป็นจำนวนเท่าของ 16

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
| เหนือยอด | 2048+ | ไม่มีบล็อก (world สูงสุด 2047) |

### 3.3 กติกายอดเขา (ทดสอบได้)

- ยอดเขาสูงสุดในพื้นที่สุ่ม **ต้องอยู่ระหว่าง Y 1990–2047**
- **ห้ามมีบล็อกแข็งเหนือ Y 2047** (ทดสอบจาก heightmap `WORLD_SURFACE`)
- ยอดสูงต้องเกิดเฉพาะ biome ภูเขาของเรา และต้องมีทางขึ้นที่ไม่ชันเกิน (slope limit ในสเปก)
- ตรวจด้วย `/twg peakcheck <radius>` (สแกน heightmap ที่เจนแล้ว) และใน golden test

### 3.4 ผลกระทบที่ต้องยอมรับ

- chunk สูงขึ้น 5.5 เท่า (24 → 132 sections) → เวลาเจน/แสง/หน่วยความจำต่อ chunk เพิ่ม (ประเมิน +60–120% ไม่ใช่ 5.5 เท่า เพราะ section ส่วนบนเป็นอากาศ)
- ดิสก์ต่อ chunk โตขึ้น; pregen ต้องมีพื้นที่เหลือมาก (ตั้ง `pregenMinFreeDiskGb = 40`)
- light engine ทำงานหนักขึ้นตอนเจน chunk ใหม่ → แนะนำให้เซิร์ฟเวอร์ที่รัน `twg` มี c2me + ScalableLux ติดตั้งแยกต่างหาก **ไม่ผูกโค้ด/ไม่ฝังใน jar ของ twg**
- ถ้าวัดแล้วเกินงบ (ข้อ 12) ทางถอยคือลดยอดเป็น 1024 (`height = 1088`) — เป็นการตัดสินใจของเจ้าของเซิร์ฟเวอร์ ไม่ทำอัตโนมัติ

---

## 4. สถาปัตยกรรมข้อมูล: สเปก → bundle

```
spec/
  v1/
    world.json            # min_y=-64, height=2112, logical_height=2112, sea_level=63
    terrain.json          # continentalness → base height, erosion → relief, ridges → peak
    climate.json          # ชั้นภูมิอากาศ + ตาราง biome parameter (ของเรา)
    biomes.json           # รายชื่อ biome/อุณหภูมิ/ฟีเจอร์ (ของเรา)
    features.json         # รายการ placed/configured feature (ของเรา)
    structures.json       # mineshaft/stronghold/ancient city/trial chamber (ตั้งค่าของเรา)
    noise.json            # firstOctave/amplitudes ของเรา
    surface.json          # surface rule (ของเรา)
  v2/ ...                 # เวอร์ชันถัดไป (ห้ามแตะ v1)
tools/
  build_bundle.py         # spec → src/main/resources/data/twg_v1/** (deterministic)
  validate_bundle.py      # ตรวจ reference, ช่วงค่า, เพดาน 2047, biome ครบ, hash
src/main/resources/data/
  twg_v1/
    bundle.json           # id, spec_version, sha256 ต่อไฟล์, mc_tested, origin="own"
    worldgen/...          # ไฟล์ที่ generate ขึ้นมา
```

- ไฟล์ JSON ที่อยู่ใน jar **ถูก generate** จาก `spec/` เท่านั้น — แก้ที่ spec แล้วรัน build ใหม่
- bundle เก็บ `bundle.json` พร้อม hash ทุกไฟล์; CI `verifyBundleManifests` + `verifyNoForeignData`
- namespace: `twg_v1:noise/*`, `twg_v1:density_function/*`, `twg_v1:noise_settings/overworld`, `twg_v1:biome/*`, `twg_v1:multi_noise_biome_source_parameter_list/overworld`, ฯลฯ
- ของ vanilla ที่ยังต้องใช้ (block, item, carver/feature type, structure type) อ้างเป็น `minecraft:` ตามปกติ — คุมด้วย golden test

### 4.1 ข้อมูลขั้นต่ำของ v1 (ขอบเขตงานสร้างเอง)

| หมวด | จำนวนโดยประมาณ | หมายเหตุ |
|---|---:|---|
| noise | 6–8 | ของเราเอง (terrain, erosion, ridge, detail, cave, surface) |
| density_function | 120–180 | สร้างจากสเปกเป็นชั้น ๆ (ไม่ลอกจาก pack) |
| noise_settings | 1 | `twg_v1:overworld` |
| multi_noise parameter list | 1 | ตาราง biome ของเรา |
| biome | 20–45 | biome ใหม่ของเรา + vanilla ที่ไม่ต้องแก้ |
| configured/placed feature | 30–60 | ต้นไม้/แร่/สระ/ถ้ำของเรา |
| configured_carver | 2–4 | cave/canyon |
| structure + structure_set | 4–8 | mineshaft, stronghold, ancient city, trial chamber |
| dimension/dimension_type | 1 + 1 | อยู่ใน `twg_pin` ไม่ใช่ bundle |

---

## 5. การล็อกโลก (World Pin)

### 5.1 ไฟล์สถานะ

`world/data/twg/world.json`

```json
{
  "schema": 1,
  "bundle": "twg_v1",
  "seed": -4172144997902289642,
  "created_mc": "26.3",
  "pinned_at": "2026-12-20T00:00:00Z",
  "frontier": null
}
```

| ค่า `bundle` | ความหมาย |
|---|---|
| `twg_v1` | โลกใหม่ของ `twg` — generator ของเราความสูง 2112 (ค่าเริ่มต้นของโลกที่สร้างใหม่) |
| `legacy` | โลกเก่าที่ไม่ใช่ของ `twg` (เช่นโลกหลักเดิม) — ม็อดไม่แตะ generator/ความสูงเลย |
| `missing` | pin ชี้ bundle ที่ jar ไม่มี → ปฏิเสธเปิดพร้อมข้อความ (ไม่ fallback เงียบ) |

### 5.2 datapack ในโฟลเดอร์โลก

```
world_twg/datapacks/twg_pin/
  pack.mcmeta                     {"pack":{"pack_format":107,"supported_formats":[1,999],"description":"Time WorldGen pin: twg_v1"}}
  data/minecraft/dimension/overworld.json
  data/minecraft/dimension_type/overworld.json
  data/twg/pin.json               สำเนา pin (กู้คืนได้ถ้า world.json หาย)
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

### 5.3 boot sequence

1. `onInitialize()`: หาโฟลเดอร์โลกจาก `level-name` (`server.properties`) / args
2. โหลด bundle catalog + ตรวจ hash (fail-closed)
3. มี `twg_pin`?
   - มี + bundle มีใน jar → ใช้ต่อ
   - มี + bundle ไม่มี → **ปฏิเสธเปิด** พร้อมบอกชื่อ bundle ที่ต้องใช้ (กัน downgrade ทำโลกพัง)
   - ไม่มี + โลกใหม่ → pin = bundle ล่าสุด (ปัจจุบัน `twg_v1`) → เขียน `twg_pin` + `world.json`
   - ไม่มี + โลกเก่า → pin = `legacy`, **ไม่เขียน dimension ทับ**
4. `SERVER_STARTED`: ถ้า frontier active → เปิด blend; log สรุปสถานะให้ OP

---

## 6. ความต่อเนื่องของโลก

### 6.1 อัปเดตเวอร์ชันแบบปกติ (ไม่แตะโลกเดิม)

- โลก pin `twg_v1` → chunk ใหม่ใช้ generator เดิมทุกไบต์ → **ไม่มีตะเข็บ**
- chunk เดิมไม่ถูกอ่าน/เขียนใหม่
- อัปเดต `twg` ที่มี `twg_v2` → โลกเดิมยังใช้ `twg_v1` (bundle เก่าอยู่ใน jar ตลอดไป)
- อัปเดต MC → ชุด golden test เป็นตัวตัดสินว่าปล่อยได้หรือไม่

### 6.2 การย้าย bundle ในอนาคต (`/twg migrate twg_v2`)

```mermaid
flowchart LR
    SNAP["Frontier Snapshot<br/>บิตแมป chunk เดิม"] --> DRY["--dry-run<br/>ประเมินเวลา/พื้นที่"]
    DRY --> COMMIT["เขียน frontier (active)<br/>atomic"]
    COMMIT --> SWAP["สลับ twg_pin → twg_v2<br/>tmp+rename"]
    SWAP --> BLEND["chunk ใหม่ในแถบเบลนด์<br/>ผสม v1↔v2"]
    BLEND --> DONE["พ้นแถบ = v2 ล้วน"]
```

- `d(x,z)` = ระยะถึง chunk เดิมที่ใกล้สุด (multi-source BFS เฉพาะแถบ ≤ `blend_blocks`)
- `w = smoothstep(clamp(d / blend_blocks, 0, 1))` → `w=0` ติดของเดิม, `w=1` พ้นแถบ
- เบลนด์ระดับ density: ห่อ slot ของ `NoiseRouter` ด้วย `BlendedDF(old, new, w)` (อ็อบเจกต์ runtime ไม่ต้องลงทะเบียน DF type ใหม่)
- slot ภูมิอากาศ (`continents`, `erosion`, `depth`, `ridges`, `temperature`, `vegetation`, `offset`) เบลนด์ด้วย → biome เปลี่ยนนุ่มเอง
- `surface_rule` เลือกชุดตาม `w < 0.5` / `w ≥ 0.5` ต่อคอลัมน์
- structure ใหม่ของ v2 อนุญาตเฉพาะ `w ≥ 1`; stronghold ring คงของ v1 ในโลกที่ migrate
- crash-safe: `BlendState` เป็นฟังก์ชันบริสุทธิ์ของ `(snapshot, blend_blocks, coords)` → resume ได้ทันที
- ยกเลิกได้เฉพาะเมื่อยังไม่มี chunk ใหม่ถูกเจนในแถบ

### 6.3 ถ้า vanilla เปลี่ยนความหมายของ DF (kernel freeze — M5)

- bundle v1 ใช้ชนิด DF มาตรฐาน 11 ชนิด (`add`, `mul`, `min`, `abs`, `square`, `noise`, `shifted_noise`, `flat_cache`, `interpolated`, `spline`, `y_clamped_gradient`) → ทั้งหมดมีอ็อบเจกต์ evaluator ของตัวเองใน `twg:kernel`
- bundle รุ่น frozen ใช้ชนิด `twg:*` และ generator `twg:frozen` (อ่าน spec ด้วย codec เอง) → คณิตศาสตร์เป็นของเรา 100%
- โลกที่ pin v1 แบบเดิมยังใช้ path เดิม; โลกใหม่/อนาคตใช้ frozen

---

## 7. การเปิดโลกใหม่สำหรับ `twg` (ข้อตัดสินใจ: เปิดโลกใหม่)

### 7.1 ทำไมเลือกโลกใหม่

| | โลกหลักเดิม | **โลกใหม่ `world_twg` (เลือก)** |
|---|---|---|
| ความสูงโลก | ติดที่ความสูงเดิม (ปกติ 384 → ยอดได้แค่ Y 319) | ตั้ง 2112 ได้ตั้งแต่สร้าง → **ยอดถึง 2048** |
| ข้อมูลผู้เล่น | เสี่ยงถ้าแตะ | ไม่มีข้อมูลเดิม — ปลอดภัย 100% |
| ภูมิประเทศใหม่ | ต้อง height upgrade + migrate + เบลนด์ (เสี่ยง/ซับซ้อน) | ได้เต็มรูปแบบตั้งแต่ chunk แรก |
| rollback | ต้องคืน backup ทั้งโลก | ลบ/สร้างโฟลเดอร์โลกใหม่ได้ทันที |
| โลกเดิม | — | **ไม่ถูกแตะเลย** (pin `legacy`) |

> การเปลี่ยนความสูงโลกย้อนหลังไม่รองรับโดย Minecraft (chunk ผูกจำนวน section/heightmap/light กับความสูงเดิม) — การเปิดโลกใหม่จึงเป็นทางเดียวที่ได้ยอด 2048 อย่างสะอาดและปลอดภัย

### 7.2 แผนเปิดโลกใหม่ (ขั้นตอนปฏิบัติ)

1. **สร้างโฟลเดอร์โลกใหม่** แยกจากโลกเดิม เช่น `world_twg` (ไม่ทับ `world`)
   - ตั้งผ่าน `level-name` ของเซิร์ฟเวอร์ หรือให้ `twg` สร้างให้ตอน boot แรกเมื่อไม่มี `level.dat`
   - ต้องมี `twg_pin` (bundle `twg_v1`, height 2112) ตั้งแต่ก่อน chunk แรกเกิด — `twg` เขียนให้อัตโนมัติใน boot sequence ข้อ 5.3
2. **สร้างโลกครั้งแรก** ด้วย seed ที่เลือก (seed มาจาก `level.dat` เท่านั้น; ถ้าต้องการ seed เจาะจงให้ตั้งตอนสร้าง/ใช้ `/twg seed` เฉพาะตอนยังไม่มี chunk — ใส่ใน M2)
3. **ตรวจรับโลกใหม่** (M4):
   - `/twg status` → bundle `twg_v1`, height 2112, pin ตรง
   - `/twg peakcheck 2000` → ยอดสูงสุด ∈ [1990, 2047], ไม่มีบล็อกเหนือ 2047
   - ตรวจ spawn อยู่ช่วง Y 60–120, ไม่มี chunk error ใน log
4. **gen ล่วงหน้า** รัศมีเริ่มต้น (เช่น 2,000 บล็อก) ด้วย `/twg pregen start 2000` ก่อนเปิดให้ผู้เล่น
5. **เปิดใช้กับผู้เล่น**: จุดวาร์ป/พอร์ทัล/เลือกโลกตามเครื่องมือที่มีอยู่ของเซิร์ฟเวอร์ (การย้ายผู้เล่นเป็นงานปฏิบัติการ ไม่ใช่โค้ดใน `twg`; `twg` ไม่แก้ข้อมูล `timesmp`)
6. **โลกหลักเดิม**: คงสถานะเดิม 100% — `twg` แค่ pin เป็น `legacy` และไม่แตะไฟล์ใด ๆ ของโลกนั้น

### 7.3 สิ่งที่โลกใหม่ต้องมีเพิ่มจากโลกทั่วไป

- `twg_pin` (เขียนโดยม็อด) + `world/data/twg/world.json`
- สำรองข้อมูลโลกใหม่ตามรอบปกติของเซิร์ฟเวอร์ (แผน backup เดิมใช้ได้ ไม่มีอะไรพิเศษ)
- งบดิสก์: โลกสูง 2112 ใช้พื้นที่ต่อ chunk มากกว่าโลกปกติ ประมาณ 30–60 KB/chunk → รัศมี 2,000 บล็อก ≈ 39k chunk ≈ 1.2–2.4 GB (ดูข้อ 10)

---

## 8. ภาคผนวก (ไม่ใช่งานของแผนนี้): ถ้าวันหน้าอยากย้ายโลกเดิมมาใช้ `twg`

เก็บไว้เป็นทางเลือกในอนาคต — **ไม่ทำตอนนี้**

- ต้องมีเครื่องมือ `twg-tools height-upgrade --world <path> --from 384 --to 2112` (offline): rewrite `Heightmaps` ตามความสูงใหม่, ตั้ง `isLightOn=0`, คง `sections`/block entities/บล็อกเดิมทั้งหมด
- ต้อง backup เต็ม + ทดสอบบนสำเนาโลก (`world-staging`) ก่อน + สลับ `twg_pin` เป็น `twg_v1` พร้อม frontier snapshot + blend
- เกณฑ์ผ่าน: ไม่มีบล็อกหาย, แสงปกติ, ตะเข็บต่อเนื่อง (ΔY ≤ 2 ต่อ 16 บล็อก), rollback ได้
- ความเสี่ยงสูง — ถ้าจะทำต้องเป็น milestone แยกพร้อมหน้าต่างปิดเซิร์ฟเวอร์และการอนุมัติ

---

## 9. Golden Fixtures (กันโลกขาดข้าม MC/ม็อด)

- `src/test/resources/golden/twg_v1/<mc>.json`:
  - seed: `0`, `12345`, `-4172144997902289642`
  - ค่า DF ทุก slot ที่จุดสุ่ม 64 คอลัมน์ × y ∈ {-60, 0, 40, 63, 200, 600, 1200, 1800, 2040}
  - biome 256 จุด, ความสูงผิว 256 คอลัมน์, **ยอดสูงสุดใน 64×64 chunk**
  - canonical JSON → sha256
- test ใน CI: คำนวณใหม่เทียบ fixture; ไม่ตรง = พิมพ์จุดแรกที่ต่าง + ห้าม merge
- integration (M4): dedicated server seed ตายตัว gen 9×9 chunk → hash block state (ไม่รวม timestamp) เทียบ fixture
- bump MC: เปลี่ยน `gradle.properties` → `goldenTest` ต้องผ่าน v1 → ถ้าไม่ผ่าน = API break (แก้ adapter) หรือ semantic break (เข้า M5)
- test เฉพาะ requirement: `peakHeightTest` — ยอดสูงสุด ∈ [1990, 2047] และไม่มีบล็อกเหนือ 2047

---

## 10. Pregen (โลกสูง 2112)

- วงแหวน (ring), ข้าม chunk เดิมด้วย header `.mca`, state resume ข้าม restart, adaptive throttle ตามจำนวนคน/MSPT, disk/RAM guard
- งบดิสก์: ประมาณ 30–60 KB/chunk → รัศมี 2,000 บล็อก ≈ 39k chunk ≈ 1.2–2.4 GB; 10,000 บล็อก ≈ 980k chunk ≈ 30–60 GB → `pregenMinFreeDiskGb = 40` และให้แอดมินสั่งเองเท่านั้น
- frontier-aware: รายงานแยก "ในแถบเบลนด์ / v1 เดิม / v2 ล้วน"
- `/twg pregen start <radius> [--only-empty]`, `stop`, `status`, `resume`

---

## 11. คำสั่ง / config / การแยกจาก `timesmp`

| คำสั่ง `/twg` (OP 4) | ทำอะไร |
|---|---|
| `status` | โลก, pin, seed (ย่อ), ความสูงจริง vs ที่ pin, frontier, pregen |
| `bundles` | bundle ใน jar + hash + MC ที่ทดสอบ |
| `verify` | ตรวจ manifest/hash, `twg_pin` ตรงกับ `world.json` |
| `migrate <bundle> [--blend <n>] [--dry-run]` | snapshot → สลับ pin → เปิด blend (สำหรับ bundle ใหม่ในอนาคต) |
| `migrate status|cancel` | ดู/ยกเลิก (ยกเลิกได้เฉพาะยังไม่มี chunk ใหม่ในแถบ) |
| `pregen start|stop|status|resume` | gen ล่วงหน้า |
| `peakcheck [radius]` | สแกนยอดสูงสุด/ตรวจเพดาน 2047 |
| `sample <x> <y> <z>` | debug density/ภูมิอากาศ/น้ำหนัก blend |

`config/twg/twg.properties` (ไฟล์ของ `twg` เท่านั้น)

| key | ค่าเริ่มต้น | ความหมาย |
|---|---|---|
| `enabled` | `true` | เปิด/ปิดการจัดการ pin |
| `defaultBundle` | `latest` | bundle ของโลกใหม่ (`latest`/ระบุชื่อ) |
| `blendBlocks` | `512` | ความกว้างแถบเบลนด์เริ่มต้น |
| `frontierMarginChunks` | `2` | ระยะกันชนก่อนเริ่มนับ `d` |
| `pregenMaxMspt` | `38` | เพดาน MSPT ตอนไม่มีคน |
| `pregenMinFreeDiskGb` | `40` | หยุด pregen เมื่อดิสก์เหลือน้อย |
| `strictBundleHash` | `true` | fail-closed เมื่อ hash ไม่ตรง |
| `allowUnknownPin` | `false` | โลก pin bundle ที่ไม่มี → ปฏิเสธเปิด |
| `peakLimitY` | `2047` | เพดานแข็งของภูมิประเทศ |

**แยกขาดจาก `timesmp`:** ไม่มี HTTP server, ไม่มี route, ไม่มีหน้าเว็บ, ไม่มีไฟล์ state/config ร่วม, ไม่มีคำสั่งซ้อนกัน — ตัว `timesmp` ไม่ต้องแก้แม้แต่บรรทัดเดียว

---

## 12. งบประสิทธิภาพ

| รายการ | เป้าหมาย |
|---|---|
| chunk นอกแถบเบลนด์ | 0% overhead (ไม่เข้า hook) |
| chunk ในแถบเบลนด์ | ≤ 2.2× density cost, แถบ ≤ 512 บล็อก |
| chunk ใหม่ (ความสูง 2112) | ≤ 2.2× เวลาเทียบโลก 384 ที่ตั้งค่าเดียวกัน; วัดใน M3 |
| MSPT ระหว่าง pregen (ไม่มีคน) | ≤ 38 ms |
| RAM ต่อ chunk ที่โหลด | ≤ 1.5× ของโลก 384 (section ว่างถูก optimize) |
| boot | ตรวจ manifest ≤ 50 ms, ตรวจ pin ≤ 5 ms |
| snapshot | 1 บิต/chunk (โลก 20k×20k ≈ 49 KB) |

ถ้าวัดแล้วเกิน: ลด `blendBlocks` → ลด `height` (ยอด 1024) → เพิ่ม c2me/ScalableLux (แยกติดตั้ง) ตามลำดับ

---

## 13. Milestones และเกณฑ์ผ่าน

| M | งาน | เกณฑ์ผ่าน |
|---|---|---|
| **M0** ✅ | โครงตั้งต้นแบบ standalone (มีแค่ `twg`) + CI + แผน v3 | `Build` ผ่าน ได้ `twg.jar` |
| **M1** | เขียน `spec/v1/*` + `build_bundle.py` + `validate_bundle.py` + `bundle.json`/hash + `verifyBundleManifests`/`verifyNoForeignData` | สร้าง `twg_v1` จากศูนย์ได้ซ้ำได้ deterministic; ไม่มีไฟล์/ค่าจาก pack ต้นแบบ; validator ผ่าน (reference ครบ, ยอด ≤ 2047) |
| **M2** | `WorldPin`, `PinStore`, `PinDatapackWriter`, boot hook, `/twg status|bundles|verify`, config | โลกใหม่ถูก pin `twg_v1` อัตโนมัติ; โลกเก่าถูก pin `legacy` โดยไม่ถูกแก้; ลบ `twg_pin` แล้วซ่อมกลับได้ |
| **M3** | `FrontierSnapshot`, `FrontierDistance`, `BlendWeight`, blended density/biome/surface, structure gating, `/twg migrate` + `--dry-run` + `cancel` | migrate `twg_v1→twg_v2` (ทดสอบ) บนโลกทดสอบ: ความสูงต่อเนื่องที่ขอบ (ΔY ≤ 2 ต่อ 16 บล็อก), ไม่มีกำแพง, chunk เดิมไม่เปลี่ยน, crash/resume ได้ |
| **M4** | Golden fixtures (unit + region) + `peakHeightTest` + CI matrix + เอกสาร bump | `goldenTest` ผ่านบน 26.3; ยอดสูงสุด ∈ [1990, 2047]; ไม่มีบล็อกเหนือ 2047; โลกใหม่ผ่าน `/twg peakcheck` |
| **M5** | Frozen Kernel (`twg:*` DF + `twg:frozen` generator + `twg_v1_frozen`) | fixture frozen ตรงกับ fixture เดิมทุกจุด; โลกเดิมยังใช้ path เดิม |
| **M6** | Pregen ring + resume + throttle + frontier-aware + disk guard | pregen 1,000 chunk, stop/resume ต่อได้, ไม่มี chunk ซ้ำ, MSPT ≤ 38 |
| **M7** | Hardening + release pipeline + เอกสารติดตั้ง/อัปเดต/migrate | รีลีส `twg.jar` ผ่าน CI; คู่มือครบ |
| *(M8)* | ภาคผนวก: height upgrade โลกเก่า | ไม่ทำในแผนนี้ — เฉพาะเมื่อมีการอนุมัติแยก |

ลำดับที่แนะนำ: **M1 → M2 → (M4 unit ก่อน) → M3 → M6 → M5 → M7**

---

## 14. ความเสี่ยง

| ความเสี่ยง | ระดับ | ทางลด |
|---|---|---|
| chunk สูง 2112 ทำให้ TPS/เวลาเจนสูงเกิน | กลาง–สูง | วัดใน M3, งบข้อ 12, ทางถอยลดยอดเป็น 1024 |
| ดิสก์โลกใหม่โตเร็ว | กลาง | งบข้อ 10, `pregenMinFreeDiskGb = 40`, pregen สั่งเอง |
| hook density เปราะเมื่อ MC เปลี่ยน | กลาง | รวม hook คลาสเดียว + golden + ทางหนี M5 |
| stronghold/structure ข้ามตะเข็บตอน migrate v1→v2 | กลาง | gating `w ≥ 1`, คง ring v1 |
| ม็อด/datapack อื่นชน ID | ต่ำ | namespace แยก + boot ตรวจ conflict |
| ผู้เล่นแก้/ลบ `twg_pin` | ต่ำ | ซ่อมจาก `world.json`/`pin.json`; หายทั้งคู่ = pin legacy + เตือน OP |
| downgrade jar (bundle หาย) | ต่ำ | `allowUnknownPin=false` → ปฏิเสธเปิด |
| โลกใหม่ถูกสร้างก่อน `twg_pin` พร้อม (chunk แรกเป็น vanilla) | ต่ำ | boot sequence เขียน `twg_pin` ก่อน world โหลด; ถ้าตรวจพบว่าไม่ตรง → แจ้ง OP ให้ลบโลกใหม่ตั้งแต่ยังไม่มีผู้เล่น |

---

## 15. คำถามที่เหลือ (ตัดสินใจก่อน M1/M2)

1. **ชื่อ/ที่ตั้งโฟลเดอร์โลกใหม่** เช่น `world_twg` (แยกจาก `world` เดิม) และจะให้ `twg` สร้างให้อัตโนมัติตอน boot หรือตั้ง `level-name` เอง
2. **seed ของโลกใหม่** — สุ่มใหม่ หรือระบุเอง (ต้องระบุก่อนมี chunk แรก)
3. **แถบเบลนด์ 512 บล็อก** สำหรับ migrate ในอนาคต โอเคไหม (256 เร็วขึ้น / 1024 นุ่มขึ้น)
4. **M5 Frozen Kernel** ทำต่อหลัง M6 เลย หรือรอสัญญาณว่า vanilla เปลี่ยนความหมายจริง
5. **ชื่อ biome/ธีมภูมิประเทศของ v1** — ใช้ชุดใหม่ของเรา (แนะนำ) หรือคงชื่อกลาง ๆ แบบ vanilla เพื่อให้ผู้เล่นคุ้นเคย