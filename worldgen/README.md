# Time WorldGen (`twg`)

ม็อด Fabric (server-only) สำหรับ world generation ของ Minecraft 26.3 (Java 25) — แบรนด์ใหม่ใน repo เดียวกัน

- **แผนฉบับเต็ม:** [`../PLAN-worldgen.md`](../PLAN-worldgen.md)
- **สถานะปัจจุบัน:** M0 — โครงตั้งต้น (initializer อย่างเดียว ยังไม่ฝัง generator bundle)
- **บิลด์:** ผ่าน GitHub Actions เท่านั้น (`.github/workflows/worldgen.yml`) — ไม่บิลด์ในเครื่อง

```bash
# ตัวอย่าง build (CI รันให้อัตโนมัติเมื่อ push เข้า branch worldgen)
cd worldgen && ./gradlew build
# ได้ไฟล์ worldgen/build/libs/twg.jar
```

## หลักการสำคัญ

1. ไม่ override `minecraft:` worldgen data จากใน jar เด็ดขาด — ทุกอย่างอยู่ใน namespace ของ bundle (`twg_v1:`, `twg_v2:`, ...)
2. โลกหนึ่งใบถูกล็อกด้วย `(seed, bundle version)` ผ่าน datapack ที่เขียนไว้ในโฟลเดอร์โลก (`world/datapacks/twg_pin/`)
3. อัปเดต Minecraft / ม็อด แล้วโลกเดิมต้องเจนต่อได้ไม่มีตะเข็บ: bundle เก่าแช่แข็งตลอดไป, bundle ใหม่เพิ่มข้าง ๆ, การย้าย bundle เป็นทางเลือกโดยแอดมินและมีช่วงเบลนด์
