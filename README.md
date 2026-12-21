# Time WorldGen (`twg`)

ม็อด Fabric (server-only) สำหรับ world generation ของ Minecraft 26.3 (Java 25) — รีโปนี้มี **เฉพาะม็อด `twg`** เท่านั้น (ไม่มี `timesmp` หรือม็อดอื่นปนอยู่)

- **แผนฉบับเต็ม:** [`PLAN-worldgen.md`](PLAN-worldgen.md) (v5: ข้อมูลสร้างเอง, ยอดเขาสูงสุด Y 2047 → heightmap 2048 เป๊ะ, วางบล็อกได้ถึง Y 2047 ซึ่งเป็นเพดานจริงของ 26.3, โลกใหม่ `world_twg`, Frozen Kernel กันรอยขาดตอนอัปเดต MC)
- **สถานะปัจจุบัน:** M1 ✅ · M2 kernel core ✅ · M2b features ✅ · M3 ✅ (`twg:frozen` generator + `twg:kernel` biome source, world pin `twg_pin`, pre-launch bootstrap, config `config/twg/twg.properties`, `/twg status|bundles|verify`) · M4 peak/golden gate ✅ · M5 migrate + blend ✅ · M6 pregen advisor ✅ · **M7 docs/hardening ✅**
- **เอกสาร:** [`docs/INSTALL.md`](docs/INSTALL.md) (ติดตั้ง/อัปเดต/ตรวจสอบ) · [`docs/MIGRATION.md`](docs/MIGRATION.md) (ย้าย bundle) · [`docs/MC-BUMP.md`](docs/MC-BUMP.md) (อัปเดต Minecraft)
- **บิลด์:** ผ่าน GitHub Actions เท่านั้น (`.github/workflows/build.yml`) — ไม่บิลด์ในเครื่อง
- **แยกขาดจาก `timesmp`:** ไม่มีคำสั่ง/ไฟล์ state/หน้าเว็บร่วมกัน
- **release แยก:** CI เผยแพร่ไฟล์ `twg.jar` ไปที่ release tag **`twg-latest`** ของรีโปนี้เท่านั้น ไม่แตะ release `latest` ของ `timesmp` (ซึ่งเป็นของ `timesmp.jar` + `resourcepack.zip`)

```bash
# ตัวอย่าง build (CI รันให้อัตโนมัติเมื่อ push)
./gradlew build
# ได้ไฟล์ build/libs/twg.jar
```

## หลักการสำคัญ

1. **ข้อมูลเป็นของเราเอง** — datapack JJThunder To The Max เป็นแบบอย่างเชิงโครงสร้างเท่านั้น ไม่คัดลอกไฟล์/ค่าตัวเลข; ทุกอย่างมาจาก `spec/v1/` (schema ของเราเอง) ผ่าน `tools/build_bundle.py`
2. **Frozen Kernel** — density function 11 ชนิด, noise sampler, การเลือก biome และ surface rule เป็นโค้ดของ `twg` เอง; `adapter/` เป็นจุดเดียวที่แตะ API ของ Minecraft → อัปเดต MC แล้ว chunk ใหม่ต่อกับโลกเดิมได้ไม่มีตะเข็บ
3. **ไม่ override `minecraft:` worldgen data จากใน jar** — `minecraft:dimension/overworld` อยู่ใน `world_twg/datapacks/twg_pin/` ของโลกเท่านั้น
4. **โลกใหม่ `world_twg`** — seed สุ่ม (vanilla สุ่มตอนสร้างครั้งแรก), `min_y=-64`, `height=2112` → ภูมิประเทศธรรมชาติสูงสุด Y 2047 (heightmap ยอดเขา = **2048 เป๊ะ**) และ**วางบล็อกได้ถึง Y 2047** ซึ่งเป็นเพดานจริงของ 26.3 (`BlockPos` แพ็ค Y 12 บิตมีเครื่องหมาย); โลกหลักเดิมไม่ถูกแตะ (pin `legacy`)
5. **อัปเดต `twg` (bundle ใหม่)** — chunk เดิมไม่แตะ, chunk ใหม่ใช้ bundle ที่ pin ไว้; ถ้าจะย้ายเป็น `twg_v2` ต้องสั่งเอง + frontier snapshot + แถบเบลนด์ 2048 บล็อก
6. **การย้าย bundle วัด seam จริง** — `/twg migrate <bundle> dry-run` สุ่ม chunk ที่มีอยู่ยิงผ่าน kernel ทั้งสองตัวแล้วบอกว่าตะเข็บชันกี่บล็อกต่อ 16 บล็อก; ถ้าเกิน 2 จะ **ปฏิเสธ** และบอกความกว้างแถบที่ใช้ได้ ไม่ยอมปล่อยกำแพงลงโลก
7. **ยกเลิก migration ได้แค่ก่อนแถบถูกแตะ** — พอมี chunk ในแถบถูกสร้างแล้ว โลกเป็นครึ่งเก่าครึ่งเบลนด์ ไม่มี state ที่ถอยกลับได้จริง คำสั่งจะปฏิเสธและบอกให้ทำต่อจนจบ

## โครงสร้าง

```
src/main/java/studio/timeandtime/worldgen/   โค้ดม็อด (mod id twg)
src/main/resources/fabric.mod.json
spec/v1/                                     สเปกข้อมูล worldgen ของเรา (ที่มาเดียวของ bundle)
spec/v2/                                     สเปกของ twg_v2 (v1 + uplift +24 เท่านั้น)
spec/bundles.txt                             รายชื่อ bundle ทั้งหมด; ตัวสุดท้ายคือ latest
tools/build_bundle.py                        spec/vN → bundle (deterministic) + bundle.json sha256
tools/validate_bundle.py                     ตรวจ reference/height lock/manifest/verifyNoForeignData (ทุก bundle)
tools/speceval.py + tools/gen_golden.py      reference evaluator (Python) + golden fixture
tools/verify_world.py                        ตรวจโลกที่ generate จริงจาก region file (heightmap 2048, ไม่มีบล็อกเหนือ Y 2047, probe Y 2047/2048)
tools/seam_probe.py                          วัดตะเข็บจากการ์ดจริง: เทียบขอบ chunk ทีละคอลัมน์ (exit 0 ok / 1 ชันเกิน / 3 ยังไม่มีตะเข็บ)
tools/blend_check.py                         ยืนยันว่าแต่ละ chunk เป็น bundle ตาม weight ที่ frontier กำหนด
tools/chunk_content.py                       เทียบ "เนื้อภูมิประเทศ" ก่อน/หลัง migration (ไม่นับ NBT ที่ถูกเขียนใหม่)
src/main/resources/twg/spec/twg_v1/          bundle ที่ประกอบแล้ว + bundle.json
src/main/resources/twg/spec/twg_v2/          bundle ที่ประกอบแล้ว + bundle.json
src/main/java/.../worldgen/kernel/           Frozen Kernel: KernelMath, NoiseSampler, SpecBundle, KernelEvaluator
src/test/java/.../kernel/                    GoldenFixtureTest (bit-exact) + SpecAndPeakTest (2047 heightmap 2048)
src/main/java/.../worldgen/migrate/           BlendWeight, FrontierSnapshot, FrontierStore, BlendKernel, MigrationPlan
src/main/java/.../worldgen/adapter/           ColumnSource, MigrationBinder, FrozenChunkGenerator
docs/INSTALL.md                               ติดตั้ง/อัปเดต/ตรวจสอบ/คำสั่ง/config
docs/MIGRATION.md                             ย้าย bundle: dry-run, cancel, เกณฑ์รับ seam
docs/MC-BUMP.md                               checklist เวลาอัปเดต Minecraft
PLAN-worldgen.md                             แผนงานฉบับเต็ม
```
