# แผนงาน: Time WorldGen (`twg`) — ม็อด world generation Minecraft 26.3 ที่โลกเดิมไม่ขาดเมื่ออัปเดตเวอร์ชัน

> **สถานะ:** ร่างแผนเพื่อทบทวนและอนุมัติ — โครงตั้งต้น (M0) อยู่ที่โฟลเดอร์ [`worldgen/`](worldgen/) บน branch นี้แล้ว
> **สภาพแวดล้อม:** Minecraft 26.3 (Fabric Loader 0.20.1, Loom 1.19-SNAPSHOT, Fabric API 0.165.2+26.3, Java 25) — สแตกเดียวกับ `timesmp` ตัวหลัก
> **แบบอย่าง:** `JJThunder_To_The_Max_26.2_v0.9.0.zip` (datapack, 280 ไฟล์)
> **บิลด์:** GitHub Actions เท่านั้น (`.github/workflows/worldgen.yml`) — ไม่บิลด์ในเครื่อง
> **เป้าหมายหลัก:**
> 1. ทำม็อด world gen แบรนด์ใหม่ **Time WorldGen** (`twg`) โดยเอาโครงสร้าง/แนวคิดของ datapack JJThunder To The Max มาเป็นแบบอย่าง
> 2. **โลกที่เจนไปแล้วต้องไม่ขาด**: อัปเดตม็อดหรืออัปเดต Minecraft แล้ว โลกเดิมต้องโหลดได้และเจน chunk ใหม่ต่อเนื่องได้ไร้ตะเข็บ
> 3. เปลี่ยน generator เป็นรายโลกได้แบบเลือกเอง (opt-in) โดยมีช่วงเบลนด์ และย้อนกลับได้ระหว่างที่ยังไม่เริ่มเบลนด์

---

## 0. สรุปสั้น (TL;DR)

| ประเด็น | ข้อสรุปในแผนนี้ |
|---|---|
| ทำไม datapack ต้นแบบเอามาใช้ตรง ๆ ไม่ได้ | มัน **override ข้อมูล `minecraft:`** ทั้งหมด (density function 175, noise 5, noise_settings 1, biome 42, placed_feature 38, structure 5, structure_set 2, dimension 1, dimension_type 1, tag 1) — ทุกครั้งที่ vanilla เปลี่ยนหรือมี datapack อื่น (lithostitched/tectonic) ชนกัน โลกจะแตกตะเข็บทันที และไม่มีเวอร์ชันกำกับ |
| แนวทางแก้ | ห่อข้อมูลทั้งหมดเป็น **Generator Bundle** ใน namespace ของตัวเอง (`twg_v1:`, `twg_v2:`, ...) แช่แข็ง bundle เก่าตลอดไป เพิ่ม bundle ใหม่ข้าง ๆ ไม่แก้ของเก่า |
| ล็อกโลกอย่างไร | โลกหนึ่งใบถูกล็อกด้วย `(seed, bundle)` ผ่าน datapack ที่เขียนไว้ในโฟลเดอร์โลก `world/datapacks/twg_pin/` — เปิดโลกด้วย MC เวอร์ชันไหนก็ได้ generator เดิมเสมอ |
| โลกที่เจนแล้วไม่ขาดได้อย่างไร | (1) chunk ที่เจนแล้วไม่ถูกเจนซ้ำ (2) chunk ใหม่ของโลกเก่าใช้ bundle เดิม 100% → ไม่มีตะเข็บ (3) ถ้าแอดมินสั่งย้าย bundle → **frontier snapshot + ช่วงเบลนด์** (ความหนาแน่น/ภูมิอากาศ/พื้นผิวผสมสอง generator ตามระยะห่างจากขอบเขตเดิม) |
| กันพลาดข้าม MC version | **Golden Fixture Test** ใน CI: sample ค่าจาก generator ที่ seed/พิกัดตายตัวแล้วเทียบ hash ข้ามเวอร์ชัน ถ้าไม่ตรง = ห้ามปล่อยเวอร์ชันนั้น ต้องเพิ่ม bundle ใหม่หรือเข้าโหมด kernel แช่แข็ง (M5) |
| สิ่งที่ยังไม่ทำในแผนนี้ | ยังไม่แตะ `timesmp` ตัวหลัก — `twg` เป็นม็อดแยกใน `worldgen/` ของ repo เดียวกัน (branch นี้) |

---

## 1. ขอบเขต

**อยู่ในขอบเขต**
- ม็อด Fabric server-only `twg` (Java 25, MC 26.3) ในโฟลเดอร์ `worldgen/`
- ระบบ bundle, pin, migrate+blend, pregen bridge, คำสั่ง `/twg`, config, ชุดทดสอบ, CI

**นอกขอบเขต (ตอนนี้)**
- ฝั่ง client / singleplayer (โลกโหมดผู้เล่นคนเดียว (singleplayer) ไม่รองรับ)
- การแก้ไข chunk ที่เจนแล้ว (ไม่มีในแผน — โลกที่เจนแล้วคือข้อมูลผู้เล่น ห้ามแตะ)
- การแทนที่ `timesmp` `PregenManager` เดิม (จะคุยผ่านไฟล์ state/คำสั่ง ไม่ผูกโค้ดกัน)

---

## 2. วิเคราะห์ datapack ต้นแบบ (ตัวเลขวัดจริงจาก zip)

### 2.1 โครงสร้างไฟล์

`pack.mcmeta`: `pack_format: 107`, `supported_formats: [1, 999]`, `min_format: 1`, `max_format: 999`

| โฟลเดอร์ (`data/minecraft/...`) | จำนวนไฟล์ |
|---|---:|
| `worldgen/density_function` | 175 |
| `worldgen/biome` | 42 |
| `worldgen/placed_feature` | 38 |
| `worldgen/configured_feature` | 5 |
| `worldgen/noise` | 5 |
| `worldgen/noise_settings` | 1 (`overworld`) |
| `worldgen/configured_carver` | 3 |
| `worldgen/structure` | 5 |
| `worldgen/structure_set` | 2 |
| `dimension` | 1 (`overworld`) |
| `dimension_type` | 1 (`overworld`) |
| `tags/worldgen/biome/has_structure/ruined_portal_standard` | 1 |
| **รวม (ไม่นับ `pack.mcmeta`)** | **279** (+1 = 280) |

### 2.2 ลักษณะสำคัญ

- `noise_settings/minecraft:overworld`: `sea_level=63`, `min_y=-64`, `height=2096`, `default_block=stone`, `default_fluid=water`, มี `noise_router`, `surface_rule`, `spawn_target`, `aquifers_enabled`, `ore_veins_enabled`, `legacy_random_source`
- `dimension/minecraft:overworld`: generator `minecraft:noise` → settings `minecraft:overworld`, `biome_source` เป็น `multi_noise` **เขียนรายการ inline 60 รายการ / 60 biome ไม่ซ้ำ** (ไม่ได้ใช้ `preset`)
- density function ใช้ชนิดสำเร็จรูปของ vanilla **เพียง 11 ชนิด**: `add`, `mul`, `min`, `abs`, `square`, `noise`, `shifted_noise`, `flat_cache`, `interpolated`, `spline`, `y_clamped_gradient` — โครงสร้างเป็นชั้น ๆ `determiner/`, `combination/`, `realism/<terrain>/{factor,jagged,slope}`, `new_surface/`, `caves/`, `biome/overworld/` ฯลฯ
- noise ที่ประกาศเอง 5 ไฟล์: `cave`, `erosion_med`, `island`, `temperature_med`, `vegetation_med` — นอกนั้นอ้าง noise ของ vanilla (`surface`, `jagged`, `gravel`, `calcite`, `ice`, `packed_ice`, `powder_snow`, `surface_swamp`, `ore_*`, `cave_layer`, ...)
- biome: override ของ vanilla 36 ไฟล์ + biome ใหม่ 6 ไฟล์ (`molten_peaks`, `molten_peaks_frozen`, `molten_peaks_mild`, `sulfur_caves`, `underground`, `underground_deep`)
- structure ที่ override: `mineshaft`, `mineshaft_mesa`, `stronghold`, `ancient_city`, `trial_chambers`; structure_set: `mineshafts`, `ancient_cities`
- ไม่มี metadata เวอร์ชัน/ที่มา/สัญญาอนุญาตในตัว pack

### 2.3 จุดที่ทำให้โลกขาดเมื่ออัปเดต (ต้องแก้ในม็อด)

| # | ปัญหา | ผลเมื่ออัปเดต |
|---|---|---|
| 1 | override `minecraft:` ทั้งหมด | vanilla แพตช์/ลบ/เพิ่ม density function หรือ noise_settings → pack เก่าทับไม่ครบหรือทับผิดที่; ชนกับ lithostitched/tectonic ที่แก้ ID เดียวกัน |
| 2 | อ้างถึง noise/DF ของ vanilla (`cave_layer`, `gravel`, `jagged`, `surface`, `erosion_med` ฯลฯ) | vanilla เปลี่ยนค่า/ความหมายของ noise เหล่านั้นเมื่อไร ภูมิประเทศเปลี่ยนทันที |
| 3 | biome override อ้าง placed_feature ของ vanilla | ลำดับ/รายการ feature ของ vanilla เปลี่ยน → ต้นไม้/แร่/สระน้ำเปลี่ยน |
| 4 | `structure` / `structure_set` override | ตำแหน่ง stronghold (วงแหวน), mineshaft, ancient city เปลี่ยนตามโค้ด vanilla → ของเดิมกับของใหม่คนละกติกา |
| 5 | ไม่มีเวอร์ชันกำกับ | แยกไม่ออกว่า chunk ไหนเจนด้วย pack เวอร์ชันไหน; rollback ไม่ได้ |
| 6 | `multi_noise` เขียน inline 60 รายการ | ลำดับ/ค่า offset มีผลต่อการตัดสิน biome ตอน tie — แก้เมื่อไร biome เปลี่ยนทันที |

### 2.4 เอามาใช้อะไร / เปลี่ยนอะไร

| จาก datapack | ในม็อด `twg` |
|---|---|
| ชุด density function, noise, noise_settings, surface rule, carver, feature, structure ทั้ง 279 ไฟล์ | **ยกมาเป็น bundle `twg_v1`** ใน namespace `twg_v1:` (สคริปต์ rewrite + ตรวจสอบ) |
| หลักการ override `minecraft:overworld` | เก็บไว้ **เฉพาะใน `twg_pin` datapack ของแต่ละโลก** (`data/minecraft/dimension/overworld.json`) ชี้ไปยัง `twg_v1:overworld` — ไม่ override จากใน jar |
| biome ใหม่ 6 ไฟล์ + vanilla biome ที่แก้ | ย้ายเป็น `twg_v1:biome/...` ทั้งหมด (ไม่แตะ `minecraft:biome/*`) |
| รายการ multi_noise inline 60 รายการ | ย้ายเป็น `twg_v1:multi_noise_biome_source_parameter_list/overworld` แล้วอ้างด้วย `preset` (ถ้า MC 26.3 ไม่รองรับ preset ให้คง inline ในไฟล์ dimension ของ pin — ตรวจตอน M1) |
| ไม่มีเวอร์ชัน/ที่มา | ทุก bundle มี `bundle.json` (ชื่อ, ที่มา, sha256 ของไฟล์ทั้งหมด, MC ที่ทดสอบ) |

---

## 3. สถาปัตยกรรม Time WorldGen

### 3.1 ตัวตนแบรนด์

| รายการ | ค่า |
|---|---|
| ชื่อ | Time WorldGen |
| mod id | `twg` |
| package | `studio.timeandtime.worldgen` |
| artifact | `twg.jar` (`worldgen/build/libs/twg.jar`) |
| repo/branch | `TimeAndTimeStudio/Mod` → branch `worldgen` (โฟลเดอร์ `worldgen/`) |
| license | GPL-3.0-or-later (ตาม repo) |
| environment | `server` |

### 3.2 ชั้นข้อมูล: Generator Bundle

```
worldgen/src/main/resources/data/
  twg_v1/                      ← แช่แข็งหลังรีลีส ห้ามแก้ไฟล์ใด ๆ
    bundle.json                ← manifest: id, version, origin, sha256 ต่อไฟล์, mc_tested
    worldgen/
      noise/*.json             (5)
      density_function/**.json (175)
      noise_settings/overworld.json
      multi_noise_biome_source_parameter_list/overworld.json
      biome/*.json             (42)
      configured_feature/*.json (5)
      placed_feature/*.json    (38)
      configured_carver/*.json (3)
      structure/*.json         (5)
      structure_set/*.json     (2)
      tags/biome/has_structure/ruined_portal_standard.json
  twg_v2/                      ← เพิ่มตอนมี generator ใหม่ (ไม่แตะ v1)
  ...
```

- **ทุก bundle อยู่ร่วมกันใน jar ได้** เพราะคนละ namespace — เปิดโลกเก่าที่ pin `twg_v1` แล้วยังมี `twg_v2` อยู่ใน jar โดยไม่รบกวนกัน
- `twg_v1` ต้องไม่มีการอ้าง `minecraft:` ในตำแหน่งที่ vanilla เปลี่ยนได้: noise ทั้งหมดเป็น `twg_v1:noise/*` (คัดลอกแม้แต่ `surface`, `gravel`, `jagged`, ...), placed_feature ที่ biome อ้างเป็น `twg_v1:*`, DF ที่อ้างถึงกันเป็น `twg_v1:*`
- สิ่งที่ยังหลีกเลี่ยงไม่ได้คือ **ชนิด (type)** ของ DF/feature/structure และ **registry อื่น ๆ ของ vanilla** (block, item, biomes ที่ไม่ถูก override) — จัดการด้วย Golden Fixture (ข้อ 5) และ kernel freeze (ข้อ 4.5)
- `bundle.json` เขียนโดยสคริปต์ `worldgen/tools/vendor_bundle.py` (สร้างใน M1): รับ zip datapack → rewrite namespace → ตรวจ reference ว่าไม่หลงเหลือ `minecraft:` ในตำแหน่งข้อมูล → เขียน manifest + hash
- **กติกา hash:** CI task `verifyBundleManifests` คำนวณ sha256 ของทุกไฟล์ใน `twg_v1/` เทียบ manifest — ถ้าใครเผลอแก้ bundle เก่า build แดงทันที

### 3.3 ชั้นโค้ด

```
studio.timeandtime.worldgen
├── TimeWorldGen.java            entrypoint (M0 มีแล้ว)
├── bundle/
│   ├── BundleCatalog.java       รายชื่อ bundle ที่ ship มา (อ่าน bundle.json)
│   └── BundleValidator.java     ตรวจ manifest + reference ตอน boot
├── pin/
│   ├── WorldPin.java            record: bundle, seed, createdMc, frontier
│   ├── PinStore.java            อ่าน/เขียน world/data/twg/world.json (atomic)
│   └── PinDatapackWriter.java   สร้าง/ซ่อม world/datapacks/twg_pin/
├── migrate/
│   ├── FrontierSnapshot.java    บิตแมป chunk ที่มีอยู่ ณ เวลาย้าย
│   ├── FrontierDistance.java    ระยะ (บล็อก) ถึง chunk เดิมที่ใกล้สุด (BFS, cache)
│   ├── BlendWeight.java         w(x,z) = smoothstep(clamp(d/blend, 0, 1))
│   ├── BlendState.java          สถานะการย้าย (active/frontier/old/new) crash-safe
│   └── BlendedGeneratorHooks.java  mixin hook: ห่อ DensityRouter / biome sampler / surface rule
├── kernel/                      (M5) DF evaluator ของตัวเอง 9+ ชนิด + noise แช่แข็ง
├── pregen/
│   ├── PregenJob.java           งาน gen ล่วงหน้าแบบวงแหวน (ring), resume ได้
│   └── RegionSkip.java          อ่าน header .mca ข้าม chunk เดิม
├── command/TwgCommand.java      /twg ...
├── config/TwgConfig.java        config/twg/twg.properties
└── mixin/                       twg.mixins.json
```

### 3.4 การล็อกโลก (World Pin)

ทุกโลกที่เปิดผ่านม็อดจะมีสองอย่าง:

**1) `world/data/twg/world.json`** — แหล่งความจริงของสถานะโลก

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

- โลกที่สร้างไว้ก่อนติดตั้งม็อด (หรือโลก vanilla เดิม) → ตอนเปิดครั้งแรกจะได้ `"bundle": "vanilla"` (pseudo-bundle) แล้ว **ไม่แก้ generator เดิม** — ถ้าต้องการเปลี่ยนเป็น `twg_v1` ต้องสั่ง `/twg migrate twg_v1` (มีเบลนด์จาก vanilla → twg_v1)
- โลกใหม่ที่สร้างตอนติดตั้งม็อด → `bundle` = bundle ล่าสุดใน `BundleCatalog` (ปัจจุบัน `twg_v1`)

**2) `world/datapacks/twg_pin/`** — datapack ที่ทำให้ vanilla โหลด generator ตาม bundle ที่ pin

```
world/datapacks/twg_pin/
  pack.mcmeta                    {"pack":{"pack_format":107,"supported_formats":[1,999],"description":"Time WorldGen pin: twg_v1"}}
  data/minecraft/dimension/overworld.json
  data/minecraft/dimension_type/overworld.json   (ถ้า bundle ต้องใช้; v1 ใช้ vanilla overworld type)
  data/twg/pin.json              สำเนา pin สำหรับให้ mod ตรวจ
```

`data/minecraft/dimension/overworld.json` ใน `twg_pin`:

```json
{
  "type": "minecraft:overworld",
  "generator": {
    "type": "minecraft:noise",
    "settings": "twg_v1:overworld",
    "biome_source": {
      "type": "minecraft:multi_noise",
      "preset": "twg_v1:overworld"
    }
  }
}
```

> **ทำไมต้องเขียนในโฟลเดอร์โลก ไม่ใช่ใน jar:** เพราะ `twg_pin` ถูกเก็บไปกับ world save (สำรอง/ย้ายเซิร์ฟเวอร์ไปด้วยกัน) และ priority ของ world datapack สูงกว่า mod datapack เสมอ — โลกจึงถูกตรึงกับ bundle เดิมอย่างถาวรโดยไม่ขึ้นกับว่า jar จะอัปเดตเป็นเวอร์ชันไหน

### 3.5 ลำดับการบูต (server-only)

1. `onInitialize()` (ก่อน world โหลด): อ่าน `level-name` จาก `server.properties` (หรือ `--universe`/args) → หาโฟลเดอร์โลก
2. `BundleCatalog.load()` → ตรวจ manifest/hash ของทุก bundle (fail-closed: bundle เสีย = ไม่ให้ใช้ bundle นั้น)
3. โลกมี `twg_pin` แล้วหรือยัง:
   - **มี** → ตรวจว่า bundle ที่ pin มีอยู่ใน jar (ถ้าไม่มี = โลกจากม็อดเวอร์ชันใหม่กว่า → ปฏิเสธการเปิดพร้อมข้อความชัดเจน ห้าม fallback เงียบ ๆ)
   - **ไม่มี + โลกใหม่** (ยังไม่มี `level.dat`) → pin = bundle ล่าสุด → เขียน `twg_pin` + `world/data/twg/world.json`
   - **ไม่มี + โลกเก่า** → pin = `vanilla` → **ไม่เขียนทับ dimension เดิม** (เว้นแต่จะ migrate)
4. `twg_pin` ตรงกับ `world.json` → ให้ vanilla โหลด registry ต่อ
5. `SERVER_STARTED`: ตรวจ `frontier` ถ้า active → เปิด `BlendState`, log สรุป, เริ่ม resume งาน pregen ถ้ามี

---

## 4. แผนความต่อเนื่องของโลก (หัวใจของงานนี้)

### 4.1 กติกาเหล็ก (ห้ามฝ่าฝืน — ใส่เป็น checklist ตอนรีวิว PR)

1. **ห้ามแก้ไฟล์ใน bundle ที่รีลีสแล้ว** (`twg_v1/`, ...) — เปลี่ยน generator ต้องสร้าง bundle ใหม่ (`twg_v2`) เท่านั้น; CI ตรวจ hash
2. **ห้าม override `minecraft:` worldgen data จากใน jar** — `minecraft:dimension/overworld` อยู่ใน `twg_pin` ของโลกเท่านั้น
3. **ห้ามเจนซ้ำ chunk ที่มีข้อมูลอยู่แล้ว** — `FrontierSnapshot` และ pregen ใช้ header `.mca` ตัดสิน (ไม่นับ chunk ที่มีแต่ไฟล์ region เปล่า)
4. **ห้ามเปลี่ยน seed ของโลก** — seed มาจาก `level.dat` เท่านั้น ไม่มี option ให้ override
5. **ห้ามสลับ bundle ของโลกอัตโนมัติ** — เกิดจากคำสั่ง `/twg migrate` ของ OP เท่านั้น
6. **ห้ามแก้ structure_set / stronghold ring ของ bundle เก่า** — ของใหม่ทำได้เฉพาะใน bundle ใหม่ และมีผลเฉพาะพื้นที่ที่ยังไม่เคยเจน (ข้อ 4.4.5)
7. **ห้ามให้ม็อดอื่น (lithostitched/tectonic ฯลฯ) เขียนทับ ID ของ `twg_v*`** — ตรวจ conflict ตอน boot แล้ว log เตือน
8. **ทุกการเปลี่ยน generator ต้องผ่าน Golden Fixture** — fixture ของ bundle เก่าต้องผ่าน 100% บน MC เวอร์ชันที่กำลังจะปล่อย

### 4.2 อัปเดตเวอร์ชันแบบไม่แตะโลกเดิม (ค่าเริ่มต้น)

สถานการณ์: เซิร์ฟเวอร์อัปเดตจาก MC 26.3 → 26.4 (หรืออัปเดต `twg` 1.x → 1.y ที่มี `twg_v2`)

- โลกเดิม pin `twg_v1` → vanilla โหลด `twg_v1` จาก jar → chunk ใหม่ที่ขอบโลกใช้ `twg_v1` เหมือนเดิมทุกไบต์ → **ไม่มีตะเข็บ**
- chunk ที่เจนแล้วไม่ถูกแตะ → สิ่งก่อสร้าง/เหมือง/ฟาร์มของผู้เล่นปลอดภัย 100%
- ถ้า `twg_v1` ใช้ไม่ได้บน MC ใหม่ (Golden Fixture แดง) → **ห้ามปล่อย build นั้น** ต้องแก้ให้ v1 ผ่านก่อน (หรือเข้า M5)

### 4.3 การย้าย bundle แบบเลือกเอง (`/twg migrate`)

กรณีที่ต้องการภูมิประเทศแบบใหม่ในโลกเดิม โดยไม่ให้มีกำแพง/รอยต่อ:

```mermaid
flowchart LR
    SNAP["1. Frontier Snapshot<br/>บิตแมป chunk ที่มีอยู่"] --> DRY["2. --dry-run<br/>ประเมินพื้นที่เบลนด์/เวลา"]
    DRY --> COMMIT["3. เขียน frontier ลง world.json<br/>(สถานะ active)"]
    COMMIT --> SWAP["4. สลับ twg_pin → twg_v2<br/>(atomic: เขียน tmp แล้ว rename)"]
    SWAP --> BLEND["5. chunk ใหม่ในแถบเบลนด์<br/>ผสม twg_v1 ↔ twg_v2"]
    BLEND --> DONE["6. เลยแถบไปแล้ว = twg_v2 ล้วน<br/>(frontier คงไว้เป็นประวัติ)"]
```

#### 4.3.1 Frontier Snapshot

- สแกน `region/*.mca`: chunk ใดมีอยู่ (มี header entry ที่ طول > 0) → 1 บิตในบิตแมปความละเอียดระดับ chunk (32×32 chunk ต่อ region)
- เก็บเป็น `world/data/twg/frontier-<timestamp>.bin` + ระบุใน `world.json`:

```json
"frontier": {
  "from": "twg_v1",
  "to": "twg_v2",
  "blend_blocks": 512,
  "snapshot": "frontier-2027-01-01T00-00-00Z.bin",
  "started_at": "2027-01-01T00:00:00Z",
  "state": "active"
}
```

- snapshot ต้องเสร็จก่อนสลับ pin — ถ้า crash ระหว่างนั้นยังไม่มีการเปลี่ยน pin → ปลอดภัย; ถ้า crash หลังสลับ pin → `state: active` ทำให้ boot กลับมาใช้ blend ต่อทันที (idempotent)
- **ข้อจำกัดที่ยอมรับ:** chunk ที่ผู้เล่นยังไม่เคยไปถึงแต่ "ถูกจอง" ในไฟล์ region (มีข้อมูลแล้ว) นับเป็นของเดิม; chunk ที่ถูกเจนหลัง snapshot ถือเป็นของใหม่

#### 4.3.2 น้ำหนักการเบลนด์

- `d(x,z)` = ระยะจากจุด (x,z) ถึงขอบของพื้นที่เดิม (บล็อก) — คำนวณจากบิตแมปด้วย multi-source BFS จำกัดรัศมี `blend_blocks` chunk ในแถบ (ไม่เก็บระยะทั้งโลก)
- `w(x,z) = smoothstep(clamp(d / blend_blocks, 0, 1))` โดย `smoothstep(t) = t²(3−2t)`
  - `w = 0` ติดขอบ chunk เดิม → ใช้ `twg_v1` ล้วน (ต่อกับ chunk เดิมเป๊ะ)
  - `w = 1` เลยแถบเข้าไป → ใช้ `twg_v2` ล้วน
- ค่า `w` คงที่ต่อ 1 คอลัมน์ (x,z) ไม่ขึ้นกับ y และไม่ขึ้นกับเวลา → chunk ใดเจนตอนไหนก็ได้ผลเดิม (deterministic, resume ได้)

#### 4.3.3 การผสมในระดับ density / ภูมิอากาศ / พื้นผิว

- ตอนสร้าง `NoiseBasedChunkGenerator` ของโลกที่ `frontier.state = active` และ chunk เป้าหมายอยู่ในแถบ:
  1. โหลด `NoiseRouter` ของ `twg_v1` และ `twg_v2` จาก registry (ทั้งคู่มีใน jar)
  2. ห่อแต่ละ slot ด้วย `BlendedDF(old, new, w)` — **เป็นอ็อบเจกต์ runtime ไม่ต้อง serialize/ไม่ต้องลงทะเบียน DF type ใหม่** (เลี่ยงปัญหา codec registry)
     - slot ที่เบลนด์: `final_density`, `initial_density_without_jaggedness`, `barrier`, `fluid_level*`, `lava`, `veins/*` และ slot ภูมิอากาศ `continents`, `erosion`, `depth`, `ridges`, `temperature`, `vegetation`, `offset`
     - slot ภูมิอากาศที่เบลนด์แล้วจะไหลเข้า `MultiNoiseBiomeSource` เอง → **biome ค่อย ๆ เปลี่ยนตามธรรมชาติในแถบเบลนด์**
  3. `surface_rule`: เลือกชุดของ v1 เมื่อ `w < 0.5` และ v2 เมื่อ `w ≥ 0.5` ต่อคอลัมน์ (ผ่าน mixin ตอน apply surface) — เป็นรอยต่อแบบขั้นบันไดที่ระดับบล็อก แต่เกิดในแถบที่ภูมิประเทศทั้งสองใกล้กันแล้ว
  4. นอกแถบเบลนด์: `w=0` ใช้ v1, `w=1` ใช้ v2 — **ไม่แตะเส้นทาง vanilla เลย**
- ต้นทุน: chunk ในแถบเบลนด์ประเมิน density สองชุด (~1.6–2× ของปกติ) เฉพาะแถบกว้าง `blend_blocks` รอบขอบเขตเดิม — นอกนั้นปกติ

#### 4.3.4 ความปลอดภัยตอน crash / resume

- `BlendState` เป็นฟังก์ชันบริสุทธิ์ของ `(snapshot, blend_blocks, chunk coords)` → ไม่มี state ที่ต้อง sync ระหว่างเจน
- ถ้าแอดมินสั่ง `/twg migrate cancel` **ก่อนมี chunk ใหม่ในแถบเบลนด์**: สลับ pin กลับเป็น `twg_v1` และลบ frontier ได้เลย (ยังไม่มีข้อมูลใหม่)
- ถ้ามี chunk ใหม่ถูกเจนด้วย v2 ไปแล้ว: **ยกเลิกไม่ได้** (จะทำให้เกิดตะเข็บ) — คำสั่งจะปฏิเสธและอธิบาย; ทางออกคือเดินหน้าต่อ

#### 4.3.5 structure / stronghold

- structure_set และ stronghold ring ของ v1 ยังเป็นตัวตัดสินตำแหน่งในพื้นที่เดิม; structure ใหม่ที่เพิ่มใน v2 อนุญาตเฉพาะจุดที่ `w ≥ 1` (เช็คใน structure start hook) — กันโครงสร้างใหม่โผล่คร่อมตะเข็บ
- structure ที่เริ่มก่อน migrate (มี `structure_start` ใน chunk เดิม) ไม่ถูกแตะ
- stronghold: vanilla คำนวณตำแหน่งจาก seed + ring — ถ้า v2 เปลี่ยนจำนวน/ระยะ ring จะมีผลเฉพาะ world ใหม่ที่ pin v2; ในโลกที่ migrate จะคง ring ของ v1 (บันทึกใน `world.json` ว่า `stronghold_ring: from_v1`)

### 4.4 กรณี vanilla เปลี่ยนความหมายของชนิดข้อมูล (kernel freeze — M5)

Golden Fixture อาจจับได้ว่า density function ชนิดเดียวกัน (เช่น `minecraft:noise`/`shifted_noise`/`spline`) ให้ผลไม่เหมือนเดิมบน MC ใหม่ — แก้ไม่ได้ด้วยการแช่แข็ง JSON

ทางแก้ถาวรใน M5: **Frozen Kernel** — ประเมิน density function เองทั้งหมดในโค้ดของ `twg`

- bundle ใช้ชนิด DF ของตัวเอง `twg:add`, `twg:mul`, `twg:min`, `twg:abs`, `twg:square`, `twg:noise`, `twg:shifted_noise`, `twg:flat_cache`, `twg:interpolated`, `twg:spline`, `twg:y_clamped_gradient`, `twg:constant`, `twg:clamp` (ครบเท่าที่ v1 ใช้ 11 ชนิด + ที่จำเป็น)
- โครงสร้าง `twg:frozen` เป็น `ChunkGenerator` ของตัวเอง (อ่าน bundle JSON ผ่าน codec ของตัวเอง, สร้าง `NoiseChunk` ของตัวเอง) แล้วส่งต่อขั้นตอน aquifer/carver/feature ให้ vanilla ตามปกติ
- ผลลัพธ์: sampling คณิตศาสตร์ทั้งหมดเป็นของ `twg` 100% → MC เปลี่ยนแค่ชั้น API ก็อัปเดตแค่ adapter; โลกเดิมไม่เปลี่ยนผลลัพธ์
- bundle v1 แบบ vanilla-typed ยังใช้ต่อได้กับโลกที่ pin v1 (dual path: `twg_v1` เดิม + `twg_v1_frozen` สำหรับโลกใหม่/แถว migration ในอนาคต)

---

## 5. ชุดทดสอบกันโลกขาด (Golden Fixtures)

`worldgen/src/test/java/studio/timeandtime/worldgen/golden/`

- **fixture:** `src/test/resources/golden/<bundle>/<mc_version>.json` เก็บ:
  - seed 3 ค่า: `0`, `12345`, `-4172144997902289642`
  - จุดสุ่ม DF: 64 คอลัมน์ (กระจายทั้ง near/far, ocean/land/mountain) × y ∈ {-60, 0, 40, 63, 100, 200} → ค่าทุก slot ของ router (ปัดทศนิยม 6 ตำแหน่ง)
  - biome ที่ได้จาก `MultiNoiseBiomeSource` ณ จุดสุ่ม 256 จุด
  - ความสูงพื้นผิว (จำลอง surface rule) ต่อคอลัมน์
  - canonical JSON → sha256 ต่อ seed
- **test:** `GoldenFixtureTest` (JUnit 5, รันบน test classpath ของ Loom ที่มีคลาส MC) — คำนวณใหม่แล้วเทียบ; ถ้าไม่ตรงพิมพ์ diff จุดแรกที่ต่าง
- **integration (M4):** task `goldenRegion` — เปิด dedicated server ในโฟลเดอร์ชั่วคราว seed ตายตัว, gen 9×9 chunk ผ่าน `/twg gen-test`, อ่าน `.mca` → hash เฉพาะ block state (ไม่รวม timestamp/compression) เทียบ fixture
- **CI:** `worldgen.yml` รัน `./gradlew build` (unit golden) ทุก push; ตอน bump MC เพิ่ม matrix `mc: [26.3, 26.4]` ชั่วคราวเพื่อพิสูจน์ว่า v1 ผ่านทั้งคู่
- **ขั้นตอน bump MC (เขียนใน `worldgen/README.md`):**
  1. เปลี่ยน `minecraft_version`/`fabric_api` ใน `worldgen/gradle.properties`
  2. รัน `./gradlew goldenTest` — v1 ต้องผ่าน
  3. ผ่าน → เพิ่ม `twg_v2` (ถ้ามีการเปลี่ยน generator) + fixture ของ v2
  4. ไม่ผ่าน → ห้าม merge; วินิจฉัยว่าเป็น API break (แก้ adapter) หรือ semantic break (เข้า M5 kernel)

---

## 6. Pregen และการจัดแนว frontier

- พอร์ตแนวคิดจาก `PLAN-scale-pregen-modmerge.md` (`PregenManager` v2): วงแหวน (ring), ข้าม chunk เดิมด้วย header `.mca`, state JSON resume ข้าม restart, adaptive throttle ตามจำนวนคน/MSPT, disk/RAM guard
- เพิ่มเติมของ `twg`:
  - **frontier-aware pregen:** ถ้าโลกมี `frontier active` pregen จะเจนตามลำดับ chunk ปกติได้เลย (blend deterministic) แต่รายงาน % แยก "ในแถบเบลนด์ / v2 ล้วน"
  - **แนะนำก่อน migrate:** `--dry-run` รายงานจำนวน chunk เดิมในรัศมีที่จะกลายเป็นขอบเบลนด์ และเวลา pregen โดยประมาณ
  - state อยู่ที่ `config/twg/pregen-state.json` (แยกจาก `timesmp`)
- คำสั่ง: `/twg pregen start <radius> [--only-empty]`, `/twg pregen stop|status|resume`
- `timesmp` หน้าเว็บ/คำสั่งเดิมไม่ต้องแก้; ถ้าต้องการโชว์ใน dashboard ให้ `timesmp` อ่านไฟล์ state ของ `twg` (งานแยก ถ้าต้องการ)

---

## 7. คำสั่งและ config

| คำสั่ง (`/twg`, OP level 4) | ทำอะไร |
|---|---|
| `/twg status` | โลก, bundle ที่ pin, seed (ย่อ), frontier state, จำนวน chunk ในแถบเบลนด์ที่เจนแล้ว, pregen |
| `/twg bundles` | รายชื่อ bundle ใน jar + MC ที่ทดสอบ + hash ผ่าน/ไม่ผ่าน |
| `/twg verify` | ตรวจ manifest/hash และตรวจว่า `twg_pin` ตรงกับ `world.json` |
| `/twg migrate <bundle> [--blend <blocks>] [--dry-run]` | ย้าย bundle ของโลกนี้ (snapshot → สลับ pin → เปิด blend) |
| `/twg migrate status` / `cancel` | ดู/ยกเลิก (ยกเลิกได้เฉพาะยังไม่มี chunk ใหม่ในแถบ) |
| `/twg pregen start <radius>` / `stop` / `status` / `resume` | gen ล่วงหน้าแบบวงแหวน |
| `/twg sample <x> <y> <z>` | debug: ค่า density/ภูมิอากาศ/น้ำหนัก blend ณ จุดนั้น |

`config/twg/twg.properties`

| key | ค่าเริ่มต้น | ความหมาย |
|---|---|---|
| `enabled` | `true` | เปิด/ปิดการจัดการ pin (ปิด = ม็อดไม่แตะโลก) |
| `defaultBundle` | `latest` | bundle ของโลกใหม่ (`latest` หรือระบุชื่อ) |
| `blendBlocks` | `512` | ความกว้างแถบเบลนด์เริ่มต้นตอน migrate |
| `frontierMarginChunks` | `2` | ระยะกันชนรอบ chunk เดิมก่อนเริ่มนับ `d` |
| `pregenMaxMspt` | `38` | เพดาน MSPT ของ pregen ตอนไม่มีคน |
| `pregenMinFreeDiskGb` | `20` | หยุด pregen ถ้าดิสก์เหลือน้อยกว่านี้ |
| `strictBundleHash` | `true` | fail-closed ถ้า hash ของ bundle ไม่ตรง manifest |
| `allowUnknownPin` | `false` | ถ้าโลก pin bundle ที่ jar ไม่มี → ปฏิเสธเปิด (ค่าเริ่มต้น) |

---

## 8. งบประสิทธิภาพ

| รายการ | เป้าหมาย |
|---|---|
| chunk นอกแถบเบลนด์ | 0% overhead เทียบ vanilla generator ปกติ (ไม่เข้า hook) |
| chunk ในแถบเบลนด์ | ≤ 2.2× เวลา density ของ chunk ปกติ; เฉพาะแถบ ≤ 512 บล็อก (16 chunk) รอบขอบเดิม |
| หน่วยความจำ snapshot | 1 บิต/chunk → โลก 20,000×20,000 บล็อก ≈ 390k chunk ≈ 49 KB (บีบอัดแล้วน้อยกว่า) |
| boot | โหลด manifest/hash ≤ 50 ms; ตรวจ pin ≤ 5 ms |
| disk | pin datapack < 16 KB ต่อโลก; frontier bin < 1 MB ต่อครั้ง |

---

## 9. โครงสร้าง repo, บิลด์ และ CI

- `worldgen/` เป็นโปรเจกต์ Gradle แยก (มี `gradlew` ของตัวเอง, `rootProject.name = 'twg'`) — ไม่กระทบ `build.gradle` เดิมของ `timesmp` และไม่ถูกนับใน `timesmp.jar`
- `.github/workflows/worldgen.yml` (มีแล้วใน M0): trigger เฉพาะ push/PR ที่แตะ `worldgen/**` → JDK 25 → `./gradlew build` → artifact `twg-mc26.3` (`worldgen/build/libs/*.jar`)
- M1–M4 จะเพิ่ม: `verifyBundleManifests` (ผูกกับ `check`), `goldenTest`, `goldenRegion`, release asset `twg.jar` ใน GitHub Release (แท็ก `twg-latest` แยกจาก `latest` ของ timesmp)
- สิ่งที่ **มีแล้วใน branch นี้ (M0):** `PLAN-worldgen.md`, `worldgen/` skeleton (`build.gradle`, `settings.gradle`, `gradle.properties`, `gradlew`, `fabric.mod.json`, `TimeWorldGen.java`, `README.md`), `.github/workflows/worldgen.yml`

---

## 10. Milestones และเกณฑ์ผ่าน

| M | งาน | เกณฑ์ผ่าน |
|---|---|---|
| **M0** ✅ | โครงตั้งต้น + CI + แผน | push แล้ว `WorldGen Build` ผ่าน ได้ `twg.jar` |
| **M1** | `vendor_bundle.py` → `twg_v1` (rewrite namespace ครบ 279 ไฟล์, คัดลอก noise vanilla ที่ใช้เป็น `twg_v1:noise/*`), `bundle.json` + hash, `verifyBundleManifests`, ตรวจ reference ไม่มี `minecraft:` หลุด, ตรวจ `preset` ของ multi_noise | build ผ่าน; boot server แล้ว `/twg bundles` เห็น `twg_v1` hash ตรง; โลกใหม่ได้ภูมิประเทศเดียวกับ datapack ต้นแบบ (เทียบตัวอย่าง 3 จุด) |
| **M2** | `WorldPin`, `PinStore`, `PinDatapackWriter`, boot hook, `/twg status|bundles|verify`, config | โลกใหม่ถูก pin `twg_v1`; โลก vanilla เดิมถูก pin `vanilla` โดยไม่ถูกแก้; ลบ `twg_pin` แล้ว boot ซ่อมกลับได้ |
| **M3** | `FrontierSnapshot`, `FrontierDistance`, `BlendWeight`, `BlendedDF` + biome/surface hooks, `/twg migrate` + `--dry-run` + `cancel`, stronghold/structure gating | โลกที่ migrate แล้วเดินสำรวจผ่านขอบ: ความสูงต่างข้ามแนวต่อเนื่อง (≤ 2 บล็อกต่อ 16 บล็อกในแนวราบ), ไม่มีกำแพง/น้ำตกฟาก, chunk เดิมไม่เปลี่ยน; crash กลางทางแล้ว resume ได้ |
| **M4** | Golden fixtures (unit + region), CI matrix, เอกสาร bump MC, README/COMMANDS ของ `twg` | `./gradlew goldenTest` ผ่านบน 26.3; ทดลอง bump เป็น 26.4 (เมื่อมี) แล้ว v1 ผ่านหรือหยุดก่อน merge |
| **M5** | Frozen Kernel (`twg:*` DF 11+ ชนิด, `twg:frozen` generator, `twg_v1_frozen`) | fixture ของ v1 แบบ frozen ตรงกับ fixture เดิมทุกจุด; โลกที่ pin v1 เดิมยังใช้ path เดิมได้ |
| **M6** | Pregen ring + resume + adaptive throttle + frontier-aware รายงาน | pregen 1,000 chunk แล้ว stop/resume ต่อได้; ไม่มี chunk ซ้ำ; MSPT ไม่เกินเพดาน |
| **M7** | Hardening + release pipeline + docs (`worldgen/README.md`, `COMMANDS` section) | รีลีส `twg.jar` ผ่าน CI; คู่มือติดตั้ง/อัปเดต/ย้าย bundle ครบ |

ประมาณการลำดับความสำคัญ: **M1 → M2 → M4 (unit ก่อน) → M3 → M6 → M5 → M7** (M4 unit ทำก่อน M3 เพื่อมีตาข่ายกันพลาดของ v1)

---

## 11. ความเสี่ยงและข้อควรระวัง

| ความเสี่ยง | โอกาส/ผล | ทางลด |
|---|---|---|
| ลิขสิทธิ์ datapack ต้นแบบ (ไม่พบไฟล์ LICENSE ใน zip) | ต้องเคลียร์ก่อน redistribute | M1: บันทึกที่มา/ผู้เขียนใน `bundle.json`; ถ้าไม่ได้อนุญาตให้ใช้ข้อมูลซ้ำ ให้ใช้เฉพาะ "แนวคิด/โครงสร้าง" แล้วสร้างชุดข้อมูลเอง (สคริปต์แยกส่วน rewrite ไว้แล้วเพื่อทดแทนได้) — **ควรถามเจ้าของ pack ก่อนเผยแพร่** |
| mixin เข้า `NoiseBasedChunkGenerator`/`NoiseChunk` เปราะเมื่อ MC เปลี่ยน | สูง | รวม hook ไว้คลาสเดียว (`BlendedGeneratorHooks`), มี Golden + integration test, ทางหนีคือ custom generator ใน M5 |
| dual evaluation ในแถบเบลนด์ทำให้ TPS ตก | กลาง | จำกัด `blendBlocks`, ไม่ hook นอกแถบ, วัดจริงใน M3 |
| stronghold/structure ข้ามตะเข็บ | กลาง | gating `w ≥ 1` + คง ring ของ v1 ในโลกที่ migrate |
| biome จาก mod อื่น / datapack อื่นชนกับ `twg_v*` | ต่ำ | namespace แยก, boot ตรวจ conflict + log |
| ผู้เล่นแก้ `twg_pin` หรือลบไฟล์ | ต่ำ | boot ตรวจ+ซ่อมจาก `world.json`; ถ้า `world.json` หายให้ reconstruct จาก `twg_pin/data/twg/pin.json`; ถ้าหายทั้งคู่ = pin `vanilla` และเตือน OP |
| โลกที่ pin bundle ที่ม็อดใหม่ไม่มี (downgrade jar) | ต่ำ | `allowUnknownPin=false` → ปฏิเสธเปิดพร้อมข้อความ (ไม่เจนต่อด้วย generator ผิด) |
| `preset` ของ `multi_noise` ไม่รองรับใน 26.3 | ต่ำ | M1 ตรวจก่อน; fallback เป็น inline list ใน `twg_pin` dimension JSON |

---

## 12. คำถามที่ต้องตัดสินใจก่อนเริ่ม M1

1. **ลิขสิทธิ์/การเผยแพร่:** เจ้าของ JJThunder To The Max อนุญาตให้ใช้ไฟล์ worldgen เป็นฐานของม็อดนี้หรือไม่ (หรือให้ใช้เป็นแบบอย่างแล้วสร้างข้อมูลเอง)?
2. **โลกหลักของเซิร์ฟเวอร์:** ใช้ `twg` แทน worldgen ของโลกหลักเดิมเลย หรือเปิดเป็นโลกใหม่แยกก่อน? (แผนรองรับทั้งสอง: โลกเดิมจะถูก pin `vanilla` จนกว่าจะสั่ง migrate)
3. **ความกว้างแถบเบลนด์เริ่มต้น:** 512 บล็อกโอเคไหม (ลดเหลือ 256 = เร็วขึ้นแต่เปลี่ยนภูมิประเทศกระชับขึ้น, เพิ่มเป็น 1024 = นุ่มขึ้นแต่กิน CPU แถบกว้างขึ้น)
4. **ที่เก็บ state ร่วมกับ `timesmp`:** ต้องการให้หน้าเว็บ `timesmp` แสดงสถานะ `twg` (bundle/frontier/pregen) ด้วยหรือไม่ หรือแยกขาดกันเลย?
5. **M5 Frozen Kernel:** อยากให้ทำเลยหลัง M3 หรือเก็บไว้เป็นแผนสำรองเมื่อ vanilla เปลี่ยนความหมายจริง?
