# Time WorldGen (`twg`)

ม็อด Fabric (server-only) สำหรับ world generation ของ Minecraft 26.3 (Java 25) — รีโปนี้มี **เฉพาะม็อด `twg`** เท่านั้น (branch นี้ไม่มี `timesmp` หรือม็อดอื่นปนอยู่)

- **แผนฉบับเต็ม:** [`PLAN-worldgen.md`](PLAN-worldgen.md) (v2: ข้อมูลสร้างเอง, ยอดเขา 2048, ใช้โลกหลักเดิม)
- **สถานะปัจจุบัน:** M0 — โครงตั้งต้น (initializer อย่างเดียว ยังไม่มีข้อมูล generator)
- **บิลด์:** ผ่าน GitHub Actions เท่านั้น (`.github/workflows/build.yml`) — ไม่บิลด์ในเครื่อง
- **แยกขาดจาก `timesmp`:** ไม่มีคำสั่ง/ไฟล์ state/หน้าเว็บร่วมกัน

```bash
# ตัวอย่าง build (CI รันให้อัตโนมัติเมื่อ push เข้า branch worldgen)
./gradlew build
# ได้ไฟล์ build/libs/twg.jar
```

## หลักการสำคัญ

1. **ข้อมูลเป็นของเราเอง** — datapack JJThunder To The Max ใช้เป็นแบบอย่างเชิงโครงสร้างเท่านั้น ไม่คัดลอกไฟล์/ค่าตัวเลข; ทุก JSON ถูก generate จาก `spec/v1/` ด้วย `tools/build_bundle.py` (M1)
2. **ไม่ override `minecraft:` worldgen data จากใน jar** — ทุกอย่างอยู่ใน namespace ของ bundle (`twg_v1:`, `twg_v2:`, ...)
3. **โลกหนึ่งใบถูกล็อกด้วย `(seed, bundle)`** ผ่าน datapack ในโฟลเดอร์โลก (`world/datapacks/twg_pin/`) → อัปเดตม็อด/MC แล้วโลกเดิมเจนต่อได้ไม่มีตะเข็บ
4. **ความสูงโลก `min_y=-64`, `height=2112`** → บล็อกสูงสุด Y 2047 (ยอดเขา 2048) — โลกเดิมที่สูง 384 ต้องผ่านขั้นตอน height upgrade (M8) ก่อนใช้ generator นี้
5. **ใช้กับโลกหลักเดิม** — เริ่มจาก pin `legacy` (ไม่แตะอะไร) แล้วทดสอบ height upgrade + migrate บนสำเนาโลกก่อนแตะของจริง

## โครงสร้าง

```
src/main/java/studio/timeandtime/worldgen/   โค้ดม็อด (mod id twg)
src/main/resources/fabric.mod.json
spec/v1/                                     สเปกข้อมูล worldgen ของเรา (M1)
tools/                                       build_bundle.py / validate_bundle.py (M1)
src/main/resources/data/twg_v1/              bundle ที่ generate แล้ว + bundle.json (M1)
PLAN-worldgen.md                             แผนงานฉบับเต็ม
```
