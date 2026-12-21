# คู่มือ bump Minecraft (M4)

twg ถือสัญญาเดียว: **ข้อมูล worldgen ของเราไม่เปลี่ยน และโลกเดิมไม่มีรอยขาด** เมื่อ
Minecraft ออกเวอร์ชันใหม่ เอกสารนี้คือลำดับที่ต้องทำและเกณฑ์ที่ต้องผ่านก่อน merge

## ทำไมต้องมีคู่มือ

`adapter/` เป็นชั้นเดียวที่แตะ API ของ Minecraft ส่วน `kernel/` เป็นคณิตศาสตร์ของเราเอง
ฉะนั้นเมื่อ MC เปลี่ยน มีเพียง 2 ความเสี่ยง:

1. **API เปลี่ยน** — ชื่อคลาส/เมธอดของ `ChunkGenerator`, `Heightmap`, `DimensionType`
   เปลี่ยน แล้ว compile ไม่ผ่าน (จับได้ทันที ไม่มีอะไรเสีย)
2. **semantics เปลี่ยน** — เช่น heightmap ถูก prime ช่วงไหน, feature อ่าน heightmap ชุดใด,
   `ChunkStatus` เรียงลำดับต่างไป (compile ผ่านแต่ผลลัพธ์เพี้ยน — นี่คือตัวอันตราย)

ข้อ 2 คือเหตุผลที่ golden fixture และ smoke run มีอยู่

## ลำดับการ bump

### 1. แก้เวอร์ชันแล้วให้ compile ผ่าน

```bash
# gradle.properties
mc_version=<เวอร์ชันใหม่>
loader_version=...
fabric_api_version=...
```

```bash
./gradlew build
```

ถ้าไม่ผ่าน ให้แก้ที่ `adapter/` เท่านั้น **ห้ามแก้ `kernel/`** เพื่อให้ compile ผ่าน
เพราะจะทำให้ตัวเลขเปลี่ยนโดยไม่ตั้งใจ — ถ้าจำเป็นต้องแก้ kernel จริง ให้ถือว่าเป็น
breaking change และต้องทำตามข้อ 5

### 2. golden test ต้องผ่านโดยไม่ต้อง regenerate

```bash
./gradlew test --tests '*GoldenFixtureTest'
./gradlew test --tests '*SpecAndPeakTest'
```

`GoldenFixtureTest` เทียบค่าจาก `kernel/` กับ Python reference ทุกบิต ถ้ามัน fail
แปลว่าเราเผลอแก้ kernel หรือ noise implementation ไม่ใช่เรื่องของ MC — ให้ย้อนกลับไปดู
diff ของ `kernel/` ก่อน

### 3. smoke run บนโลกใหม่

```bash
rm -rf run/world_twg
bash tools/smoke_features.sh
```

`smoke_features.sh` forceload ด้วย **block coordinate** (ไม่ใช่ chunk coordinate) —
ถ้าแก้สคริปต์นี้ ระวังจุดนี้ เพราะเคยทำให้ peak chunk ไม่ถูกโหลดและอ่านค่าผิดไปทั้งรอบ

เกณฑ์ผ่าน (ต้องได้ครบ):

```
max WORLD_SURFACE: 2048
highest block    : 2047
blocks above 2047: 0
OK: height contract holds
```

และ `tools/verify_features.py`:

```
trees     : > 0
foliage   : > 0
ground_cover > 0
ores      : > 0
OK: feature layer generated every required category
```

**ถ้า trees/foliage เป็น 0 แต่ ore/grass ยังออก** ให้สงสัย heightmap priming ก่อน:
feature placement อ่าน heightmap ชุด final (`OCEAN_FLOOR`, `WORLD_SURFACE`,
`MOTION_BLOCKING[_NO_LEAVES]`) ซึ่ง `ProtoChunk.setBlockState` ไม่อัปเดตให้ generator
ที่เขียน block เอง ต้องเรียก `Heightmap.primeHeightmaps` หลัง fill terrain
(ดู `FrozenChunkGenerator.fillChunk`)

### 4. ตรวจว่า spec ไม่มีข้อมูลของ vanilla หลุดเข้ามา

```bash
python3 tools/validate_bundle.py
```

ต้องได้ `OK` และต้องมี guard 2 ตัวนี้ทำงาน (ลองใส่ defect แล้วดูว่า fail จริง):

- ใส่ feature id ที่ขึ้นต้นด้วย `minecraft:` ใน biome JSON → ต้อง fail
- ใส่ cycle ใน configured feature → ต้อง fail

### 5. ถ้าจำเป็นต้องเปลี่ยน kernel nap จริง ๆ

ถือเป็น bundle ใหม่ ไม่ใช่การ bump:

1. เพิ่ม `spec/v2/` (ห้ามแก้ `spec/v1/` ที่โลกเดิม pin อยู่)
2. `build_bundle.py` รองรับ v2
3. เขียน golden ใหม่ใน `golden/twg_v2/`
4. โลกเดิมยัง pin `twg_v1` และخوان chunk เก่าได้เหมือนเดิม
5. การย้ายโลกไป v2 ต้องสั่ง `/twg migrate` (M5) เท่านั้น ห้ามเปลี่ยนอัตโนมัติ

## สิ่งที่ห้ามทำ

| ห้าม | เพราะ |
|---|---|
| แก้ `spec/v1/` หลังมีโลกรีลีสแล้ว | โลกเดิมจะอ่าน chunk เก่าไม่ได้ |
| ใส่ไฟล์ใน `src/main/resources/data/minecraft/` | ผิด rule 3 — jar ต้องไม่ override vanilla worldgen |
| regenerate golden เพื่อให้ test ผ่าน | golden คือสัญญา ไม่ใช่ snapshot |
| แก้ `kernel/` ให้ compile ผ่าน | ทำให้ตัวเลขเปลี่ยนแบบเงียบ |
| ปล่อยให้ trees เป็น 0 แล้วผ่าน | นั่นคืออาการของ heightmap priming พัง |

## checklist ก่อน merge

- [ ] `./gradlew build` ผ่าน
- [ ] `GoldenFixtureTest` + `SpecAndPeakTest` + `PeakScannerTest` ผ่าน
- [ ] `python3 tools/validate_bundle.py` OK
- [ ] smoke run: `max WORLD_SURFACE 2048`, `highest block 2047`
- [ ] smoke run: trees > 0 และ foliage > 0
- [ ] `git diff origin/main -- src/main/java/studio/timeandtime/worldgen/kernel/` ว่าง
- [ ] CI เขียว
