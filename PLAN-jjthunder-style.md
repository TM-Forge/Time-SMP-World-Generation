# แผนงาน: รูปโลกแบบ JJThunder + ผังไบโอมแบบ Larion + สไตล์แฟนตาซี (twg_v7)

> **สถานะ:** ✅ **ทำเสร็จแล้วทั้ง M15 → M22 (2026-12-22)** — gate ครบชุดผ่านทุกตัว (ดู §M22) · สรุปและตาราง v6→v7 อยู่ใน `PLAN-vanilla-completeness.md` §9
> **เป้าหมาย:** โลกใหม่ `spec/v7` → `twg_v7` (v1–v6 คงเดิม, ของที่ปล่อยแล้วห้ามแก้)
> **อ้างอิง:** `PLAN-vanilla-completeness.md` §1.3 (JJThunder) · §1.4 (Larion) — อ่านแล้วก่อนเริ่ม
> **สไตล์แฟนตาซี:** เทคนิค Larion ถูกขยายให้เกินจริงทั้ง **รูปทรงแผ่นดิน** และ **บรรยากาศ/สีสันไบโอม** (§1.4) — แต่ **ห้ามเกาะลอย/บล็อกลอยทุกกรณี** (§2 ข้อ 8)

---

## 0. เป้าหมาย 8 ข้อ (ตามคำสั่ง)

| # | หัวข้อ | เป้าหมาย | สถานะวันนี้ (v6) |
|---|---|---|---|
| 1 | รูปโลก | **= JJThunder**: `min_y -64`, `height 2096`, `sea_level 63` | ✅ เท่ากันอยู่แล้ว (v6 ทำตาม JJThunder) |
| 2 | ยอดภูเขาสูงสุด | **= JJThunder**: ยอดหลัก ~**1900**, สูงสุดแตะ **2000** (หายาก) | ❌ ยอด 2031 เต็มเพดาน |
| 3 | ไบโอม/โครงสร้าง/ฟีเจอร์ | **คงครบ** 53/53 + 29 structures + 59 features **แล้วเพิ่มสไตล์**: slope zones + ไบโอมของตัวเองแบบ JJThunder | ⚠️ ครบแต่ผังเป็น nearest-anchor ล้วน |
| 4 | ถ้ำ | **= JJThunder (Underlands)**: ระบบถ้ำยักษ์ใต้ภูเขาสูง สูง ~500 บล็อก ใหญ่ขึ้นตามความลึก | ❌ ถ้ำ vanilla-scale (y-spline จางที่ 700) |
| 5 | การกระจายความสูง (วัดจริง) | **= JJThunder**: ที่ราบกว้างเด่น · มหาสมุทรลึก · ภูเขาหายากแต่สูง | ⚠️ วัดได้แล้วแต่ยอดยังติดเพดาน (ดู §1.1) |
| 6 | ผังไบโอม | **Larion bands + JJThunder slope zones**: อุณหภูมิเป็นแถบตามแกนเดียว, erosion เป็นโซน, มหาสมุทรมีขนาดแผ่นดินหลากหลาย | ❌ ทุกพารามิเตอร์เป็น 2D noise อิสระ |
| 7 | การส่งมอบ | bundle ใหม่ทั้งชุด → **โลกใหม่** (world pin ผูก manifest hash) | server กำลังรัน world บน v6 |
| 8 | **สไตล์แฟนตาซี** | แบบ Larion ขยายเกินจริง **ทั้ง 2 ด้าน**: (A) รูปทรงแผ่นดิน — domain warp แรง, สันเขาเข็ม, หุบเขา/หน้าผาสูงชัน, ชายฝั่งเว้าแหว่ง; (B) บรรยากาศ/สีสัน — ผิวพรรณสีจัด, ฟีเจอร์แฟนตาซีใน namespace ตัวเอง · **ยกเว้นเดียว: ห้ามเกาะลอย/บล็อกลอย** | ❌ v6 ดูแบบ vanilla ทั้งทรงและสี |

**หมายเหตุ授权 ( Licensing):**
- **JJThunder = ARR** → เอาได้เฉพาะ **แนวคิด/เทคนิค/ตัวเลขที่ประกาศสาธารณะ** (changelog, คำอธิบาย Modrinth, ผลการศึกษาไฟล์ใน §1.3) · **ห้ามคัดลอกไฟล์หรือค่า JSON** (เก็บแค่ hash ใน `tools/foreign_hashes.json` ตามเดิม)
- **Larion = Apache-2.0** → ใช้เทคนิคได้เสรี แต่กฎ 3 ของ repo ยังห้าม ship ข้อมูล worldgen ใน namespace `minecraft:` และการ override DF ของ vanilla ยังผิดกติกา → **implement คณิตศาสตร์เองใน kernel/spec** เหมือนที่ §1.4 กำหนด
- ตัวเลขที่อ้างจาก JJThunder ในแผนนี้ (`-64/2096/63`, `1900`, `2000`, `500 บล็อก`, ชื่อ slope class 7 ระดับ) ล้วนมาจาก **เอกสารสาธารณะ** ไม่ใช่การลอกไฟล์

---

## 1. ข้อเท็จจริงที่วัดได้ (baseline ก่อนแก้)

### 1.1 โลก v6 วันนี้ — จุดที่ต้องเปลี่ยน

วัดจาก `spec/v6`, seed `4860724894031800476` (โลกจริง) และ grid ±8192 step 256:

```
ความสูง   : min -64 · p50 83 · p90 581 · p99 1467 · max 2023 (grid) / 2031 (refine)
สัดส่วน  : ≥1000 → 5.3% · ≥1500 → 0.9% · ≥1900 → 0.2% · ต่ำกว่า 0 → 17.5%
peak      : heightmap 2032 ที่ chunk (-367, 775) · 31 chunks ที่เพดาน (live)
floating  : 0/2500 (kernel) · 0/868,963 columns (floatscan จริง)
slope     : step p50 0 p90 2 p99 8 max 18 · ที่ราบ p99 1 max 7
river     : 73/81 (90%) · h_pre≤164: 73/73 · bank−river +17
ไบโอม     : 53/53 vanilla + 6 own = 59 · features 59/59 BARREN 0 · structures 29/17 sets
```

**ปัญหาเชิงโครงสร้างที่วัดได้:**
- ยอดติดเพดาน 2031 ทุกใบ → ไม่เหลือ "หายาก" แบบ JJThunder (ต้องลดเหลือ 2000)
- `deep_dark` ~9% ของคอลัมน์อยู่ **บนผิวดิน** เพราะ `KernelBiomeSource` ไม่ใช้ `quartY` (บั๊กเปิดไว้ใน §1.4 ของแผนเดิม)

### 1.2 กลไกผังไบโอมปัจจุบัน (ข้อจำกัดทางเทคนิคที่แผนต้องเคารพ)

| ข้อเท็จจริง | ที่อยู่ |
|---|---|
| ไบโอมเลือกแบบ **nearest-anchor ใน 5 มิติ** (temperature, humidity, continentalness, erosion, ridges) หักด้วย offset ต่อไบโอม | `KernelEvaluator.pickBiome()` |
| `biomeAt(x, z)` อ่าน **เฉพาะ climate** ไม่ evaluate terrain — ถ้าให้ evaluate จะ `/locate` ช้า ~1 นาที (วัดแล้ว) | คอมเมนต์ใน `biomeAt()` |
| `column(x, z)` ต้อง `biomeAt` ตรงกันเป๊ะ — มี test ล็อกไว้ | `BiomeAtMatchesColumnTest` |
| expression ops ที่มี: `const var y noise add sub mul min max abs neg clamp mix spline` — **ไม่มี `x`/`z`** | `speceval.py` + `KernelEvaluator` (ตรงกันทั้งคู่) |
| โครงสร้าง/ฟีเจอร์ผูกไบโอมด้วยชื่อใน `structures.json` / `features.json` (own namespace, อ้างชื่อ vanilla) | rule 3 |

→ **สิ่งที่ต้องแก้ฝั่ง code:** เพิ่ม `op:"x"` / `op:"z"` (อ่านพิกัด) ใน `KernelEvaluator` + `speceval.py` + เทสต์ — จำเป็นต่อแถบอุณหภูมิของ Larion ทุกประการ และไม่กระทบ output เดิม (ops ใหม่ไม่ถูก spec เก่าเรียก)

### 1.3 สิ่งที่ JJThunder/Larion ทำ (สรุปจากเอกสารสาธารณะ)

**JJThunder** (slope class 7 ระดับ: `Oceans · Flat Plains · Hills · Extreme Hills · Mountains · Extreme Mountains · Volcanoes`):
- deserts จำกัดเฉพาะ lowlands (v0.3.0) · การเปลี่ยนไบโอมนุ่มนวล/แผ่กว้าง (v0.4.0)
- ยอด 1900 (v0.4.0 changelog: "max peak height y=1800 → y=1900") · rare "2000 tall mountains" (v0.5.0 ลดความถี่แต่ยังมี)
- **Underlands**: ถ้ำสูง 500 บล็อก ใต้ภูเขาสูงสุดลึกๆ ระบบถ้ำใหญ่ขึ้นเรื่อยๆ ตามความลึก (v0.6.0)
- มหาสมุทรมีชีวิต/ลึกขึ้น ลดเกาะ (v0.7.0, v1.0.0 "Revival of oceans")
- แม่น้ำมีเส้นทางของตัวเอง ไม่ล้อมมหาสมุทร กว้างขึ้น ใช้ packed mud (v0.8.0, v0.9.0)
- ภูเขาไฟ + ไบโอมภูเขาไฟ 3 ตัว (v0.7.0) · Ancient City หายากขึ้นมาก (v0.6.0)
- ไฟล์: `noise_settings min_y -64 height 2096 sea 63` (ผลการศึกษา §1.3 เดิม — **ตรงกับ v6 อยู่แล้ว**)

**Larion** (แนวคิด §1.4 เดิม ที่เอามาใช้ในแผนนี้):
- **อุณหภูมิเป็นแถบตามแกนเดียว** ไม่ใช่ก้อนสุ่ม → เดินทางไกลค่อยๆ เปลี่ยนภูมิอากาศ
- **erosion เป็นโซน** กำหนดว่าที่ไหนเป็นภูเขา/ที่ราบ/หุบเขา
- **มหาสมุทรอันกว้าง** มีแผ่นดินหลายขนาด (เกาะเล็ก–มหาทวีป)
- domain warp แนวนอน (หน้าผาดูดี) · หน้าผาชันหินโผล่ทุกไบโอม (`stone_above_y` มีแล้วใน v6 ✓)
- แม่น้ำยาวคดเคี้ยวเป็นหุบเขาลึก

### 1.4 สไตล์แฟนตาซีที่สั่งเพิ่ม (คำสั่ง: เอาแบบ Larion มาปรับให้แฟนตาซี — ทั้ง 2 ด้าน)

**ด้าน A — รูปทรงแผ่นดินเกินจริง** (เทคนิค Larion ขยายสเกล):

| เทคนิค Larion | ฉบับแฟนตาซี (v7) | ไปลงที่ไหน |
|---|---|---|
| domain warp แนวนอน | **warp แรงขึ้น 2–3×** → ชายฝั่งเว้าแหว่ง, ทวีปรูปทรงประหลาด, เกาะเรียงตัวเป็นแนวโค้ง | M16 (`climate`) |
| erosion zones | **โซนสุดขั้ว**: ที่ราบราบจริงๆ ชนกับหน้าผาสูงชันหลายร้อยบล็อกทันที (ขอบเขตคม) | M16 (`climate`) |
| หน้าผาหินโผล่ | หน้าผาสูง/หน้าผาชันเป็นผนังหินเปลือยต่อเนื่องยาว (ไม่ใช่เนินลาด) | M16+M19 |
| แม่น้ำเป็นหุบเขาลึก | หุบเขาแม่น้ำลึกกว่า vanilla ชัดเจน (bank สูง แต่ยัง gate h_pre≤164) | M19 |
| — | **สันเขาเข็ม / เสาหิน** (spire, pinnacle): ใช้ erosion สุดขั้ว + amp รวม → ยอดเรียวตั้งฉาก แต่**ฐานต่อพื้นตลอด** (ห้ามลอย) | M17 |

**ด้าน B — บรรยากาศ/สีสันไบโอม**:

| องค์ประกอบ | ทำอะไร | ข้อจำกัด |
|---|---|---|
| ผิวพรรณสีจัด | `surface.json by_biome` กำหนด top/block ล่างเฉพาะไบโอม: ทุ่งสีม่วง-ฟ้า, หาดทรายสีแปลก, หิบสีเข้ม, badlands หลากชั้นสี | บล็อกต้องเป็น vanilla block ทั้งหมด (rule 3 — ไม่สร้าง block ใหม่) |
| ถ้ำเรืองแสง | ฟีเจอร์ own-namespace: ตะไคร่เรืองแสง/คริสตัล/เห็ดยักษ์ ในถ้ำ+Underlands (M20) | ผ่าน `features.json` ของ bundle เอง |
| หินคริสตัล/อเมทิสต์ | ฟีเจอร์ตกแต่งบนยอด/หน้าผา/ถ้ำ (amethyst cluster, calcite vein, dripstone) | feature_coverage BARREN 0 |
| ไบโอมแฟนตาซีใหม่ | 3 ภูเขาไฟ + 2–3 ถ้ำ/ใต้ดิน (M21) + optional ไบโอม "ดินแดนแฟนตาซี" 1–2 ตัวถ้า anchor ยังมีที่ | ทุกตัวมี feature เองครบ |
| แสง/บรรยากาศ | ปล่อยให้เป็นงานของบล็อก+ฟีเจอร์ (ไม่แตะ rendering — นอกสโคป repo นี้) | — |

**ข้อห้ามเดียวที่ยอมให้แฟนตาซีหยุด:** ห้ามมีเกาะลอยฟ้าและบล็อคลอยฟ้าทุกกรณี (คำสั่งตรง) — ทุกรูปทรงด้าน A ต้อง **support ตลอดแนวตั้งจากฐานถึงยอด** · `floatscan` ยังต้อง `FLOATING 0` เหมือนเดิม · สันเขาเข็ม/หน้าผา/หุบเขา = ได้ · เกาะลอย/สะพานหิน/ยอดที่มีช่องว่างใต้ฐาน = ห้าม (ถ้าวัดเจอ = ออกแบบรูปทรงใหม่ ไม่ใช่แก้เกณฑ์)

---

## 2. หลักการที่ล็อกไว้ (ห้ามละเมิด — ต่อจากแผนเดิม §2)

1. **กติกา 3:** ห้าม ship worldgen data ใน namespace `minecraft:` จาก jar — ไบโอม/โครงสร้าง vanilla **อ้างชื่อเท่านั้น**
2. **JJThunder ARR / Larion Apache-2.0:** ไม่ลอกไฟล์/ค่า JSON จาก JJThunder · Larion เอาเทคนิค แล้ว implement เอง (ดู §0 authorize)
3. **bundle ที่ปล่อยแล้ว (v1–v6) ห้ามแตะ** — ทุกอย่างในแผนนี้คือ `spec/v7` ใหม่ · เปลี่ยนภูมิประเทศ/ผังไบโอม = **โลกใหม่**
4. **Vanilla completeness คงครบ** (คำสั่ง: คงครบ + เพิ่มสไตล์): 53/53 ไบโอม, 29 structures/17 sets, 59+ features, BARREN 0
5. **รูปโลกคง `-64/2096`** (เท่า JJThunder, เขียนลงดิสก์ได้จริง, ไม่ต้อง mixin) — เปลี่ยนได้เฉพาะ `terrain_max_y` (ยอด) ไม่ใช่เพดาน
6. **กติกา performance:** `biomeAt(x, z)` ห้าม evaluate terrain — ผังไบโอมใหม่ต้องอยู่ใน climate space (หรือ absolute-Y bands ที่ไม่ต้องรู้ผิว)
7. **ทุก gate ที่เคยผ่านต้องยังผ่าน:** floating 0 · surface +0..+1 · river ≥90% · slope ที่ราบ p99 ≤3 · 53/53 · 59/59 · `validate_bundle` · `gradlew build`
8. **ห้ามเกาะลอย/บล็อกลอย (คำสั่งตรง):** แฟนตาซีด้าน A ทุกรูปทรงต้องต่อพื้นตลอดแนวตั้ง — `floatscan` ยัง `FLOATING 0` · ห้ามแก้เกณฑ์ floatscan หรือปล่อยผ่านลอยฟ้า · ถ้า дизайнใหม่เจอคอลัมน์ลอย = ออกแบบรูปทรงใหม่

---

## 3. แผนงาน M15 → M22

### M15 — coordinate ops (`x`/`z`) + noise รับพิกัดแบบ expression ใน expression language ✅ ทำแล้ว

**ทำอะไร:**
1. เพิ่ม `case "x"` / `case "z"` ใน `KernelEvaluator` (eval มี `x, y, z` อยู่แล้ว) และ `speceval.py` + เทสต์ unit ทั้งสองฝั่ง
2. **(เพิ่ม) ให้ `op:"noise"` รับพิกัดเป็น expression ได้** — เช่น `"x": {"op":"add", ...}` แบบ optional: ถ้าไม่ระบุก็ใช้ `x`/`z` เดิม (output spec เก่าไม่ขยับ) · จำเป็นต่อ **domain warp** (M16) เพราะ warp หมายถึงการป้อน `x + noise*A` เข้าไปใน noise ซ้อน ซึ่งทำได้เฉพาะ noise รับลูก expression — ถ้าไม่ทำ M16 จะ warp ไม่ได้จริง

**ทำไมก่อน:** แถบอุณหภูมิ (M16), domain warp (M16) และการบิดแนวแม่น้ำ (M19) ทุกข้อต้องมีตัวอ่านพิกัด · spec เก่าไม่เรียก ops ใหม่ → output ไม่ขยับ
**Gate:** `./gradlew build` · `terrain_check --spec spec/v6` ยัง OK (ไม่แก้ spec) · เทสต์ใหม่: `x`/`z` คืนค่าถูกต้องทั้ง Java/Python · noise แบบไม่ระบุพิกัด = ค่าเดิมเป๊ะ (regression เทียบ v6 output)

**ผล (วัดแล้ว):**
- `KernelEvaluator` ทั้ง 2 paths (`compile` closure + `eval` interpreted) · `speceval.py` · `validate_bundle.py` OPS whitelist —ตรงกัน 4 ที่
- เทสต์ใหม่ `CoordinateOpsTest` (7 กรณี: x/y/z, noise ไม่ระบุพิกัด, identity, warp==sample ณ ตำแหน่งเลื่อน, nested warp, scale/offset หลัง warp, คอลัมน์ v6 คงเดิม) + `tools/test_speceval_ops.py` (Python mirror)
- **v6 output ไม่ขยับ:** baseline วัดด้วย speceval ก่อนแก้ → หลังแก้เท่ากันทุกจุด · คอลัมน์ v6 5 จุดปักค่าในเทสต์ Java
- Gates: `gradlew build` **BUILD SUCCESSFUL, 130 tests, 0 fail** (เดิม 123+7) · `validate_bundle` OK 6 bundles · `gen_golden --check` up to date · `build_bundle --check` up to date · `terrain_check --spec spec/v6` **result OK** (floating 0, peak 2031, river 97%, slope lowland p99 2)
- CI: เพิ่ม `test_speceval_ops.py` ใน job `bundle` + `CoordinateOpsTest` ใน matrix `test`
- หมายเหตุ: `compile`/`Expr` เปิดเป็น package-private เพื่อให้เทสต์แตะ compiled path (path ที่ `column()` ใช้จริง) — ไม่ใช่ public API

### M16 — ฟิลด์ climate ใหม่: แถบอุณหภูมิ + โซน erosion + แผ่นดิน/มหาสมุทร ✅ ทำแล้ว

**ทำอะไร (แก้ `climate.json` ของ spec/v7 ทั้งชุด):**

| ฟิลด์ | แบบเก่า | แบบใหม่ (เทคนิค) |
|---|---|---|
| `temperature` | 2D noise อิสระ (ก้อนสุ่ม) | **แถบตาม z**: โน้มตรง `z × 0.80/16384` + jitter จาก noise เดิม ~35% (Larion bands) · **ไม่ใช่ `spline(z)` และไม่ใช่ noise 1 มิติ** — ดู "บทเรียน" ล่างสุด |
| `erosion` | 2D noise | **โซน**: noise ความถี่ต่ำมาก (โซนใหญ่) × noise กลาง (ขอบนุ่ม) — โซนภูเขา/ที่ราบ/หุบเขาตาม Larion erosion zones · นี่คือตัวขับ slope class หลัก · **แฟนตาซี:** ทำขอบเขตคมขึ้น (remap ให้โซนสุดขั้วชนกันชัด — §1.4 ด้าน A) |
| `continentalness` | 2D noise | **แผ่นดิน/มหาสมุทร**: threshold กว้าง + noise ขอบ → มหาสมุทรกว้างจริงๆ มีแผ่นดินหลายขนาด (Larion infinite oceans + JJThunder deep oceans) |
| domain warp | ไม่มี | **(ใหม่) warp แนวนอน**: เปลี่ยนพิกัด input ของ 3 ฟิลด์ข้างบนด้วย noise ต่ำ (`x + warp*A, z + warp*B`) → ชายฝั่ง/ทวีปรูปทรงประหลาดแฟนตาซี (§1.4 ด้าน A) · แรง warp = 2–3× ค่าปกติของเทคนิค |

**ผลกระทบที่ต้องรู้:** `cont_base`, `band`, `erosion_relief` ของ terrain อ่านฟิลด์เหล่านี้ → **รูปทรงภูมิประเทศจะขยับ** → ต้องทำ M16 → M17 (เกลี่ยยอด) ถึงจะกลับมาวัด distribution ได้
**Gate:** `terrain_check` (floating/surface/peak/slope/river ยังผ่าน — peak ยังวัดที่เพดานเก่าได้ถ้า gain ยังไม่ขยับ) · `biome_coverage --require 53` (ผังเก่ายังใช้ field ใหม่ได้ ต้องยังครบ) · เทสต์ใหม่ **temperature band**: `|pearson(t, z)| ≥ 0.5` และ `|pearson(t, x)| ≤ 0.2` บน grid ±16384 · **deserts lowlands**: p99 ความสูงของคอลัมน์ badlands/ash_flats ≤ 200

**ผล (วัดแล้ว):**
- `spec/v7` สร้างจาก `tools/gen_v7_spec.py` (SRC=`spec/v6`, rebrand `twg_v6`→`twg_v7`) · `world.json`/`terrain.json` **ไม่แตะ** (−64/2096, 2031/2032) · noise ใหม่ 1 ตัว `warp` · ฟิลด์ 8 ตัว (`warp_x`/`warp_z` ใหม่ + 6 เดิม)
- **Gate ผ่านทั้งหมด:** `terrain_check --spec spec/v7` **result OK** (floating 0, surface +0/+1, **peak 2031 → OK**, river 92%/100%, slope lowland p99 2, clamps floor 1/ ceiling 2) · `biome_coverage --require 53` **53/53** · `test_v7_climate` **PASS** · `validate_bundle` 7 bundles OK · `gen_golden --check` / `build_bundle --check` up to date · `gradlew build` **130 tests, 0 fail**
- **วัดได้:** `pearson(t,z) +0.981` (v6: −0.020) · `pearson(t,x) +0.002` (v6: −0.003) · ocean (cont ≤ −0.45) 25.1% (v6 17.6%) · h<0 24.4% (เป้า 10–25%) · erosion ≤ −0.75 = 20.2% / ≥ 0.35 = 34.7% / กลาง 30.1% · height p50 **72** / p90 **448** / p99 **1493** / ≥1900 **0.229%** — **เข้าตาราง §M22 เกือบทุกช่องตั้งแต่ M16**
- **deserts lowlands: ยังไม่ enforce (INFO)** — p99 1354 / max 1934 ทั้งใน v6 (1248) และ v7 → **ไม่ใช่ regression ของ M16** แต่เป็นคนละ bug: ไม่มี anchor ตัวไหนอยู่ที่ cont≈0.96 + ero≈−0.35 + แห้ง + ร้อน จึงตกไปหา anchor แห้งร้อนที่ใกล้สุด (badlands) · แก้ที่ anchor ซึ่งแผนกำหนดไว้ใน **M18** (`badlands/ash_flats erosion ≥ 0.2`) แต่ M16 แตะ `biomes.json` ไม่ได้ → `test_v7_climate.py` วัดและ **พิมพ์ค่าทุกครั้ง** แต่ assert เมื่อ M18 ยก `ENFORCE_DESERTS = True`

**บทเรียนที่ต้องจด (วัดก่อนเดา):**
1. **แถบอุณหภูมิต้องเป็น gradient ไม่ใช่ noise** — ลอง band เป็น noise 1 มิติ (pin x) แล้ว `pearson(t,z)` ดีที่สุดแค่ **−0.42** และ raise gain ก็ช่วยไม่ได้เพราะ clamp อิ่มตัว (45% ของคอลัมน์ติด ±1 แล้วค่าไม่ขยับตาม z อีก) · noise ใน z ไม่ monotonic → correlation ขึ้นกับ phase ของหน้าต่างที่สุ่มมา ไม่ใช่ property ของ field → ใช้ `z × K` ตรง ๆ ได้ 0.98 ทันที
2. **curve ต้องกิน signal ที่ gain แล้ว** — `LAND_CURVE`/`ZONE_CURVE` เดิมวาง breakpoint ที่ ±0.30 แต่ raw noise มี sd แค่ **0.096** (พิสูจน์แล้วว่าไม่มีค่าใดถึง ±0.30 เลย) → curve ไม่เคยอิ่มตัว → `cont_base ≥ 155` ( input ของยอด ) ตกจาก 2.47% (v6) เหลือ **0.53%** → peak scan ได้ **2005** แทน 2031 → gate ตก · แก้ด้วย `LAND_GAIN = 2.4` ก่อน curve
3. **โซน erosion ใหญ่เกินไปก็พัง** — `ZONE_SCALE` 0.13 (λ≈4.6k) ทำให้ในหน้าต่าง ±8192 มี blob `erosion = −1` แค่ 1–2 ก้อน และยอดต้องการ `erosion_relief = 1` **พร้อม** cont สูงในคอลัมน์เดียวกัน → ทับกันแค่ **0.07%** ของคอลัมน์ผู้สมัคร (v6: 1.84%) → ไม่มีคอลัมน์ใดถึงเพดานเลย · ที่ 0.22 (λ≈2.9k ยัง "ใหญ่" อยู่) ทับกัน 1.35% → peak 2031 คืนมา
4. **`pickBiome` เป็น nearest-anchor** → ช่องว่างในตาราง anchor = ไบโอมตกไปอยู่ผิดที่ ซึ่งเป็นข้อ 3 ของ M18 ไม่ใช่เรื่อง climate


### M17 — เกลี่ยยอดเป็น 1900/2000 (JJThunder) ✅ ทำแล้ว

**ทำอะไร:** ใน `terrain.json` ของ v7 — `gain` ลดลงให้ `h0` สูงสุดลงจอดที่ **2000** (ไม่ใช่ 2031) · `amp_taper` เลื่อนจุดเป็นช่วง `(1750,1) (1900,0.25) (2000,0)` · `height = CLAMP(…, -64, 2000)`
**แฟนตาซี (§1.4 ด้าน A):** พร้อมกันนี้ทำ **สันเขาเข็ม** — sharpen ยอด (ridge/abs term) ให้ยอดเรียวตั้งฉากแทนยอดมน · **บังคับ:** ทุกสันเขายังต่อพื้นตลอด (ห้ามมีช่องว่างใต้ฐาน/ปลิ้นออกมาเป็นแผ่นลอย — ชน §2 ข้อ 8)
**เป้าหมายวัดได้:** `terrain_max_y = 2000`, `peak_heightmap = 2001`, `build_top_y = 2031` คงเดิม · **ไม่มีคอลัมน์ที่ถูกตัด (clipped = 0)** · **ยอดหลัก ~1900 หายาก**: share ≥1900 ∈ [0.02%, 0.5%]
**Gate:** `terrain_check` (max 2000, clipped 0) · `floatscan`/kernel floating 0 (สันเข็มต้องไม่สร้างคอลัมน์ลอย) · `biome_coverage` · `feature_coverage` · `validate_bundle` (ดูกฎใหม่ §3.1) · วัด distribution เทียบ §1.1

**ผล (วัดแล้ว):**
- `tools/gen_v7_spec.py` เรียก `build_world()` + `build_terrain()` แล้ว → `spec/v7/world.json` = `terrain_max_y 2000` / `peak_heightmap 2001` / `build_top_y 2031` บนรูปโลกเดิม `-64/2096` (ไม่ได้ขยับ) · `gain` 1847 → **1816** (= 2000 − 184) · `height` clamp 2031 → 2000
- **`validate_bundle` เปลี่ยนตาม §3.1 แล้ว:** แยก **shape** (min_y/height/logical_height/build_top_y, min_y+height−1 ≤ 2047) ออกจาก **peak** ซึ่งอ่านจาก `PEAK_REGISTRY` รายชื่อ bundle = `{v1–v5: 2047, v6: 2031, v7: 2000}` + เช็คว่า `peak ≤ build_top_y` · bundle ที่ไม่มีชื่อใน registry = fail (fail-closed)
- **Gate ผ่านทั้งหมด:** `terrain_check --spec spec/v7` **result OK** — peak **2000** ที่ (−7136,−1472), floating 0/2500, surface +0/+1, river 94%/100%, slope lowland p99 2 · `terrain_check --spec spec/v6` **ยัง OK** (peak 2031 — bundle แช่แข็งไม่ถูกแตะ) · `validate_bundle` 7 bundles OK · `biome_coverage` 53/53 · `test_v7_climate` PASS · `gen_golden --check` / `build_bundle --check` up to date · `gradlew build` **130 tests, 0 fail**
- **ฝั่ง Java ขยับพร้อมกัน:** `Bundles.KNOWN` ต่อท้ายด้วย `twg_v7` (= latest) · `TwgConfig` defaults `peakLimitY 2000` / `peakHeightmap 2001` / `buildTopY 2031` · `PeakScanner.PEAK_HEIGHTMAP` 2032 → **2001** · `CrossBundleMigrationTest` assert สัญญาของ v7 (min_y/height/build_top เท่า v6, peak 2000/2001) และ manifest ต่างจาก v6
- **Distribution (grid ±16384 step 192):** p50 **71** / p90 **443** / p99 **1470** / max **2000** · `h<0` 24.4% · `≥1000` 5.6% · **`≥1900` 0.181%** (เป้า 0.02–0.5%) · `≥2000` 8 คอลัมน์จาก 29 241

**บทเรียน: "clamp" สองความหมายที่ต้องแยก (วัดแล้ว)**
- เดิมผมรายงาน "9 คอลัมน์ติดเพดาน" แล้วอ่านว่าเป็น bug — วัด `h_pre` รายคอลัมน์แล้วพบว่ามันเป็นสองเรื่องต่างกัน:
  - **clipped = 1** (h_pre **2001.16** ที่ (−2944,12416)) — ไหล่เขาที่ `h0` 1828 แต่ `amp_taper` ที่ ramp 1819/1953 ยังปล่อย `roll_amp` กว้าง ±175 → ยอดถูก `CLAMP` ตัดจริง **อันนี้คือ bug ที่ v5 แก้มาก่อน** (ยอดถูกตัด ไม่ใช่ยอดถูกสร้าง)
  - **shaped = 8** — จุดที่ cont 1.0 + erosion −1 + ridges −1 ทำให้ `relief` **= 1.0 พอดี** → `h0 = 160 + 1816 + 24 = 2000` ลงจอดบนเพดานด้วยเลขคณิต ไม่มีอะไรถูกตัด
- แก้ด้วยการเลื่อน ramp ลงเป็น **1750/1900** (แทน 1819/1953): ไหล่ที่ `h0` 1828 มี `amp_taper` ~0.38 → `roll_amp` ±113 ซึ่งเอื้อมไม่ถึงเพดาน → **clipped 0** วัดแล้วทั้ง grid
- ดังนั้น gate ของ M17 ต้องเขียนว่า **"clipped = 0"** ไม่ใช่ "ไม่มีคอลัมน์ใดแตะ 2000" — การที่ยอดสุดขั้ว *ไปถึง* `terrain_max_y` พอดีคือพฤติกรรมที่ถูก (เหมือน v6 ที่ยอดไปถึง 2031) ส่วนที่ต้องเป็นศูนย์คือการ *ถูกตัด* · เกต `terrain_check` ที่ว่า `peak >= terrain_max_y` ยังใช้ได้ตามเดิมเพราะยอดยังไปถึง 2000


### M18 — ผังไบโอมใหม่: slope zones + ไบโอมครบ ตาม JJThunder

**ทำอะไร:** re-anchor ตาราง biomes.json ทั้งชุดให้สอด slope class (ไม่แก้จำนวน — 53/53 + own เดิม 6):

| slope class | ตัวขับในระบบเรา | ไบโอม |
|---|---|---|
| Oceans | `continentalness ≤ -0.45` | 8 ไบโอมมหาสมุทร + ชายหาด |
| Flat Plains | `erosion ≥ 0.35`, cont กลาง | plains, sunflower, forest, taiga, badlands(ต่ำ)… |
| Hills | `erosion 0.0…0.35` | birch, dark_forest, windswept เบา… |
| Extreme Hills | `erosion -0.35…0` | windswept_hills, gravelly, grove… |
| Mountains | `erosion -0.75…-0.35` | meadow, cherry, snowy_slopes, grove… |
| Extreme Mountains | `erosion ≤ -0.75` + cont สูง | peaks 4 ตัว + own summit/peaks/highlands/frost_ridge |
| Volcanoes | cont/erosion/ridges/temperature จุดเฉพาะ (หายาก) | ash_flats + ไบโอมภูเขาไฟใหม่ (M20) |

- **deserts lowlands:** badlands/ash_flats anchor ไว้ erosion ≥ 0.2 (JJThunder v0.3.0)
- **การเปลี่ยนผ่านนุ่มนวล:** ปล่อยจาก spacing ของ anchor + jitter ของแถบอุณหภูมิ (ไม่ต้องแตะกลไก pick)
- **Larion temperature bands** เด่นขึ้น: ไบโอมร้อน/หนาวเรียงตาม z ชัดเจน
**Gate:** `biome_coverage --grid 90 --radius 16384 --require 53` (ครบ + ทุกตัว reachable) · `test_v7_climate` ยก `ENFORCE_DESERTS = True` → **deserts lowlands assert จริง** (p99 ≤ 200 — ยังไม่ผ่านจนกว่าจะ re-anchor เสร็จ) · `feature_coverage` 59/59

#### ✅ M18 ทำเสร็จ — และสิ่งที่วัดได้จริงต่างจากตารางข้างบน

ตาราง slope class ด้านบนตั้งอยู่บนสมมติฐานว่า **erosion เป็นตัวขับความสูง** แต่วัดจริงแล้วไม่ใช่:

| pearson(height, …) | ค่า |
|---|---|
| continentalness | **+0.743** |
| erosion | −0.055 |
| \|ridges\| | +0.036 |

และส่วนแบ่งคอลัมน์ที่สูงเกิน 200 ต่อ bucket ของ continentalness: `c≤0.0` → ≤0.1%, `c+0.2` → 5.2%, `c+0.3` → 18.6%, `c+0.4` → 65.1%, `c+0.5` → 96.7%, `c≥+0.6` → 100%.
ดังนั้น "anchor ตาม erosion" สร้าง gate นี้ไม่ได้เลย — **ตัวขับที่ใช้จริงคือ continentalness** ตาราง slope class นี้จึงใช้ได้กับการเลือก *ธาตุ* ไบโอม แต่ไม่ใช่กับการคุม *ความสูง*

อีกข้อที่เจอจากการวัด: รายชื่อไบโอมที่ gate ตรวจ (`badlands`, `ash_flats`, `eroded_badlands`, `wooded_badlands`) **ไม่มี `minecraft:desert`** — ทะเลทรายธรรมดาไม่ถูก gate เลย มันจึงเป็นตัวรับ "ร้อน-แห้ง-ที่สูง" ได้ฟรี โดยไม่กระทบ gate

**ตารางที่ลงจริง** (ไฟล์: `tools/gen_v7_spec.py` → `ANCHORS` / `ANCHOR_OFFSETS`, เขียนโดย `build_biomes()`):

| ไบโอม | t | h | c | e | r | offset |
|---|---|---|---|---|---|---|
| badlands | +0.55 | −0.74 | **−0.15** | +0.10 | −0.05 | 0 |
| eroded_badlands | +0.90 | −0.45 | **−0.15** | +0.10 | −0.55 | 0 |
| wooded_badlands | +0.75 | −0.57 | **−0.15** | +0.40 | −0.25 | 0 |
| ash_flats | +0.43 | −0.20 | **−0.15** | +0.10 | −0.05 | 0.01 |
| desert | +0.70 | −0.85 | **+0.40** | +0.10 | −0.30 | **0.20** |
| stony_peaks | +0.30 | −0.20 | **+1.00** | −0.72 | −0.30 | 0 |
| windswept_savanna | +0.95 | −0.29 | **+0.65** | +0.05 | +0.05 | 0 |

แนวคิด: ตระกูลแห้งที่ถูก gate ทั้งสี่ตัวลงไปอยู่ shelf ชายฝั่งที่ `c −0.15` (ที่ลุ่มจริง) ส่วนที่สูงคือ `desert` (ร้อน) กับ `stony_peaks` (เย็น). offset 0.20 ของ desert คือ "รัศมีใน climate space" ที่ทำให้มันกินพื้นที่สูงได้โดยไม่ไปแย่งยอดของ stony_peaks. อีก 52 anchor ไม่แตะเลย

**ผลที่วัดได้ (กริดเดียวกับ gate, ±16384 step 192, 29,241 คอลัมน์):**

| | v6 | v7 (M18) |
|---|---|---|
| desert-family p99 | 1335 | **176** |
| คอลัมน์ > 200 | 313 | **0** (สูงสุด 224 ใน Coarse / 200 บนกริดเต็ม) |
| พื้นที่ตระกูลแห้ง | 1593 | **2305** คอลัมน์ (badlands 746 / wooded 400 / eroded 327 / ash 596) |

- ทุก 59 anchor ยัง reachable (`biome_coverage`: 53/53 vanilla + 6 own, meadow บางสุด 0.12%)
- **บทเรียนซ้ำของ M17 ยังใช้ได้:** `peak 2000 / at ceiling 1` **ไม่ใช่ clamp** — คอลัมน์นั้นมี `relief = 1.0` พอดี (cont 1.0, erosion −1, ridges −1) จึงได้ `h_pre = 160 + 24 + 1816 = 2000.000` ตรงเป๊ะ. ตรวจซ้ำที่ (−2624, −6400): `h_pre 2000.0`, `height 2000` — ไม่มีการตัดทิ้ง
- gate ครบ: `validate_bundle` 7 bundles OK · `test_v7_climate` PASS (pearson(t,z) 0.981 ยังอยู่) · `terrain_check spec/v7` OK (peak 2000, floating 0, river 94%, surface +0/+1, slope lowland p99 2) · `terrain_check spec/v6` **เหมือนเดิมทุกตัวเลข** (peak 2031, river 97%) · `biome_coverage --require 53` OK · `feature_coverage` 59/59 BARREN 0 · `gen_golden --check` / `build_bundle --check` up to date · `gradlew build` **130 tests, 0 failures**

### M19 — แม่น้ำแบบ JJThunder + หน้าผา (Larion)

**ทำอะไร:**
1. **meander**: บิดระยะห่างของ river Voronoi ด้วย noise ความถี่ต่ำก่อนคำนวณ (ใช้ `x`/`z` จาก M15) → ทางโค้งยาว ไม่ใช่เส้นตรง (JJThunder v0.9.0 "rivers generate more naturally")
2. **กว้างขึ้น**: ขยาย channel width ของ `river_prox`
3. **packed mud ใน river biome:** `surface.json by_biome.river` → top เป็น packed mud (JJThunder v0.9.0)
4. **หน้าผาหินโผล่:** ตรวจซ้ำว่า `stone_above_y` ทำงานตามที่ตั้งใจ (Larion surface_cliff — มีใน v6 แล้ว ✓ แค่ verify)
5. **แฟนตาซี (§1.4 ด้าน A):** หุบเขาแม่น้ำลึกขึ้น + ผนังหน้าผาเป็นผนังหินเปลือยต่อเนื่องยาว (ไม่ใช่เนินลาด) — ความชันเพิ่มได้ แต่**ห้ามปลิ้นเป็นแผ่น/สะพานลอย** (คอลัมน์ใต้ผนังต้องมีหิน support → ผ่าน floatscan)
**Gate:** `terrain_check` river ≥90% · h_pre≤164 100% · bank−river ≥ +14 · slope ที่ราบ p99 ≤3 · floating 0

**ผลหน้าผา (วัดแล้ว — ข้อ 4/5 ทำเสร็จ, ข้อ 1–3 ยกไป M19b):**

`surface.json` ของ v7 มี `cliff` แล้ว: `{min_step: 8, top/filler: minecraft:stone, filler_depth: 3}` — เกณฑ์คือ **ความชัน ไม่ใช่ความสูง** เพราะ `stone_above_y` ตอบคำถามคนละข้อ: มันเพนต์ยอดทั้งยอดเป็นหินแม้ยอดนั้นราบ และคอลัมน์ชันทุกคอลัมน์ในกริด v7 อยู่ **ต่ำกว่า** เส้น 1450 จึงไม่เคยได้หินเลย

- ลำดับกฎ: biome → treeline (`stone_above_y`) → **cliff** → snow — ผนังที่หิมะปกคลุมยังได้ top_snow ตามเดิม
- probe คือผลต่างกับเพื่อนบ้าน 1 บล็อก 4 ด้าน (บน evaluator ตัวเดียวกัน) · `top >= sea` กันไม่ให้ก้นทะเลกลายเป็นหิน
- **baseline diff (เปิด/ปิดกฎ) บน 3,422 คอลัมน์แผ่นดิน: เปลี่ยน 21 คอลัมน์ (0.61%), ละเมิด 0** — ทุกคอลัมน์ที่เปลี่ยนชัน ≥8 จริง
- กับดักที่เจอ: วัดหยาบรอบแรกได้ "30.27% เป็นหิน" เพราะ `stony_shore`/`peaks` เป็นหินอยู่แล้ว — ต้องวัดด้วย baseline diff ไม่ใช่การนับ block id
- parity: `tools/gen_v7_surface_fixture.py` → `src/test/resources/golden/twg_v7/surface.json` (21 คอลัมน์หน้าผา + 227 คอลัมน์พื้นราบ, min_step 8) · `SurfaceCliffParityTest` เทียบ top/filler/baseline_top แบบเป๊ะกับ `speceval.py` และยืนยันคุณสมบัติ "ติดเฉพาะที่ชัน"
- `SpecBundle.withoutSurfaceKey(key)` เกิดเพื่อเทสต์นี้ (copy immutable, ไม่แตะ manifest hash)
- gate: `terrain_check spec/v7` OK (peak 2000, floating 0, river 94%, slope p99 7) · `spec/v6` **เหมือนเดิม** (peak 2031, river 97%) · `biome_coverage` 59/59 · `feature_coverage` BARREN 0 · `validate_bundle` 7 bundles · `gen_golden --check` / `build_bundle --check` / fixture `--check` up to date · `gradlew build` 132 tests 0 fail

### M20 — ถ้ำ Underlands แบบ JJThunder (อลังการ)

**ทำอะไร** ใน `terrain.json density` ของ v7:
1. **Underlands term:** ใต้คอลัมน์ที่สูง (`height` สูง) ให้ amplitude ของ carve **โตขึ้นตามความลึก** (spline ของ `height - y`) แทนที่ y-spline ที่จางหมดที่ 700 → โพรงอากาศสูง **~500 บล็อก** เปิดใต้ภูเขา (JJThunder: "cave systems grow larger faster until you reach the underlands")
2. **vertical coherence:** noise ของ underlands ใช้ `y_scale` ต่ำมาก (features สูงเป็นเสา/โถง 500 บล็อก ไม่ใช่รูเล็กถี่)
3. **กติกาเดิมคงไว้:** depth-gate 24 บล็อกบนต้องแข็ง by construction (floatscan ต้องยัง 0) · carve ห้ามทะลุผิว
4. **แฟนตาซี (§1.4 ด้าน B):** Underlands + ถ้ำลึกติดฟีเจอร์เรืองแสง/คริสตัล (ตะไคร่เรืองแสง, อเมทิสต์, เห็ดยักษ์) ใน `features.json` — ติดผนัง/พื้น ห้ามลอยกลางช่อง (BARREN 0 + floatscan 0)
5. (ทางเลือก) cave entrance/crack แบบ JJThunder v0.7.0 **เอาออกอยู่แล้ว** → ไม่เพิ่ม
**Gate:** `terrain_check` floating 0 · surface +0..+1 · peak/clamps ผ่าน · เทสต์ใหม่ **voidscan** (`tools/voidscan.py`): ใน region ที่ `height ≥ 1500` วัดโพรงอากาศใต้ผิวต่อเนื่องยาวสุด → เป้าหมาย **≥ 300 บล็อก อย่างน้อย 1 จุด** และไม่มี floating (calibrate ตัวเลขรอบแรก)

### M21 — ไบโอมใหม่แบบ JJThunder + ย้ายถ้ำใต้ดิน (แก้บั๊กผิวดิน)

**ทำอะไร:**
1. **+3 ไบโอมภูเขาไฟ** (namespace `twg_v7:`, ไม่แตะ `minecraft:`): ครอบคลุม slope class Volcanoes — จุดที่หายากสุดของผัง (M18) · มี feature เองทุกตัว (BARREN 0)
2. **+2–3 ไบโอมใต้ดิน** (`underground`, `underground_deep` + กำมะถัน): **เลือกตาม absolute-Y band** ไม่ต้องรู้ผิว (รักษา perf rule §2.6): `y ≤ -32` → deep family, `-32 < y ≤ 0` → underground, `y > 0` → surface pick เดิม
3. **แก้บั๊ก deep_dark บนผิว:** `deep_dark`/`dripstone_caves`/`lush_caves` **เลือกได้เฉพาะ `y < 0`** เท่านั้น → ผิวดินสะอาด (บั๊ก 9% หาย)
4. **Ancient City หายากขึ้น:** structure_set `ancient_cities` separation เพิ่ม (JJThunder v0.6.0 "rarity drastically reduced") — structure ยังครบ 29 ตัว
5. features/structures เพิ่มไบโอมใหม่ในตาราง (own namespace ทั้งหมด)
6. **บรรยากาศ/สีสัน (§1.4 ด้าน B):** `surface.json by_biome` ผิวพรรณสีจัดให้กลุ่มไบโอมเด่น (ทุ่ง/หาด/หิบ/badlands หลากชั้นสี — vanilla block เท่านั้น) + ฟีเจอร์ตกแต่งแฟนตาซี (คริสตัล/อเมทิสต์/ตะไคร่เรืองแสง) ใน `features.json` ของ bundle → ทุกไบโอมใหม่และกลุ่มสีจัดต้องมี feature ครบ (BARREN 0)
**Gate:** `feature_coverage` → declared ทั้งหมดมี feature, BARREN 0 · `biome_coverage` แบบ split: **surface 50 ตัว** (53 − 3 ถ้ำ) ต้องครบ + **depth mode** (`--depth -40`) ตรวจ 3+2 ไบโอมใต้ดิน · structure scan บนโลกจริงยัง 29/17 · floatscan 0 (ฟีเจอร์ตกแต่งห้ามสร้างคอลัมน์ลอย — ติดพื้น/ผนังเท่านั้น)

### M22 — gate รวม + โลกจริง + อัปเดตเอกสาร

**gate offline ทั้งชุด (ตัวเลขเป้าหมาย — calibrate หลังวัดรอบแรก แต่ห้ามเงียบ):**

```bash
python3 tools/terrain_check.py --spec spec/v7 --seed <seed>      # floating 0 · peak 2000 · clamps 0 · river ≥90%
python3 tools/biome_coverage.py spec/v7 --grid 90 --radius 16384 --require 53   # surface ครบ
python3 tools/biome_coverage.py spec/v7 --depth -40              # ถ้ำ/ใต้ดิน ครบ
python3 tools/feature_coverage.py spec/v7                        # ทุกไบโอมมี feature · BARREN 0
python3 tools/validate_bundle.py                                 # 6+1 bundles OK
./gradlew build                                                  # BUILD SUCCESSFUL · ทุกเทสต์ผ่าน
```

**แฟนตาซีมี gate วัดด้วย (ไม่ใช่ "ดูแล้วสวย" ล้วน):**
- **ไม่มีลอยฟ้า:** `floatscan` บนโลกจริง → `FLOATING 0` (รวมสันเข็ม/หน้าผา/ฟีเจอร์ตกแต่งชุดใหม่)
- **ชายฝั่งเว้าแหว่ง (domain warp):** วัดสัดส่วนคอลัมน์ชายฝั่ง (sea↔land edge) ของ v7 **มากกว่า** v6 อย่างน้อย 1.5× (นับจาก grid ±8192 เดิม)
- **หน้าผาสูงชัน:** p99 ของ |Δh| ระหว่างคอลัมน์ระยะ 16 บล็อก **สูงกว่า** v6 (ขอบเขตคมขึ้น) — calibrate ตัวเลขหลังวัดรอบแรก
- **สีสัน:** เช็ค manual บนโลกจริงว่า `by_biome` สีจัดถูกแทนที่จริง (อย่างน้อย 6 กลุ่มไบโอม) + `feature_coverage` BARREN 0

**เป้าหมาย distribution (เทียบ §1.1 — หัวใจของ "การกระจาย = JJThunder"):**

| ตัวชี้วัด | v6 วันนี้ | เป้า v7 |
|---|---|---|
| p50 | 83 | **50…140** (ที่ราบกว้างเด่น) |
| p90 / p99 | 581 / 1467 | **400…800 / 1300…1700** |
| ≥1900 | 0.2% (ติดเพดาน) | **0.02…0.5%** (หายากแต่มี) |
| ≥1500 | 0.9% | **0.3…3%** |
| ต่ำกว่า 0 (พื้นทะเล) | 17.5% | **10…25%** (มหาสมุทรลึก) |
| สูงสุด | 2031 เต็มเพดาน | **2000 จุดเดียว (หายาก), หลัก ~1900** |
| temperature band | ไม่มี | `\|pearson(t,z)\| ≥ 0.5` |

**ผลวัดจริง (2026-12-22, gate grid ±16384 step 192, 29,241 คอลัมน์) — ผ่านครบ:**

| ตัวชี้วัด | จริง | ประตู |
|---|---|---|
| p50 / p90 / p99 | 79 / **746** / **1647** | 50…140 · 400…800 · 1300…1700 ✅ |
| max · ≥1900 · ≥1500 · <0 | 2000 · 0.345% · 1.666% · 24.73% | ทุกช่วง ✅ |
| coast | **15.31% = 1.93×** (v6 7.94%) | ≥1.5× ✅ |
| jagged p99 \|Δh\|@16 | **546** (v6 107) | > v6 ✅ |
| vivid fog groups | **6** (ต่ำสุด 0.447) | ≥6 ✅ |
| floating / void / coverage / build | 0 · 19/24 · 65+6 · 132/0 | ผ่านหมด ✅ |

**บนโลกจริง** (world ใหม่ `world_twg` บน `twg_v7`, server ปัจจุบันรัน v6 อยู่):
```
/twg verify    → bundles OK, hashes verified · pin twg_v7
/twg status    → height_match · peak_heightmap=2001 · structures 29/17
/twg peakcheck → peak WORLD_SURFACE = 2001 ที่ยอดจริง
floatscan      → FLOATING 0 ทั้งโลก
voidscan       → โพรง ≥300 ใต้ภูเขา (ถ้า M20 ตั้ง gate นี้)
```

**อัปเดตเอกสาร:** `PLAN-vanilla-completeness.md` เพิ่มหัวข้อ M15–M22 + ตาราง v6→v7 · หัวแผนนี้เปลี่ยนสถานะเป็น "ทำแล้ว"

---

## 4. สิ่งที่ต้องแก้ฝั่ง code/spec ทั้งหมด (checklist)

| ไฟล์ | เปลี่ยนอะไร | Milestone |
|---|---|---|
| `kernel/KernelEvaluator.java` | เพิ่ม `case "x"` / `case "z"` + `noise` รับพิกัดแบบ expression (optional) | M15 |
| `tools/speceval.py` | เพิ่ม `op x/z` + noise พิกัด expression (ตรงกับ Java) | M15 |
| `spec/v7/climate.json` | temperature bands, erosion zones, continentalness landmass, **domain warp แฟนตาซี** | M16 |
| `spec/v7/terrain.json` | gain/taper → 2000 · **สันเขาเข็ม** · meander/width · underlands carve | M17, M19, M20 |
| `spec/v7/biomes.json` | re-anchor slope zones + ไบโอมใหม่ 5–6 ตัว | M18, M21 |
| `spec/v7/surface.json` | river → packed mud · **ผิวพรรณสีจัด per-biome (แฟนตาซีด้าน B)** | M19, M21 |
| `spec/v7/features.json` / `structures.json` | ไบโอมใหม่ + **ฟีเจอร์ตกแต่งแฟนตาซี** + ancient_cities separation | M21 |
| `tools/validate_bundle.py` | **กฎ peak ใหม่:** registry per-bundle `{v1–v5:2047, v6:2031, v7:2000}` แทนการผูกกับรูปโลก (ดู §3.1) | M17 |
| `tools/gen_v7_spec.py` | generator ใหม่ (`SRC=spec/v6`, `DST=spec/v7`, `BUNDLE=twg_v7`) — v6 แช่แข็งต่อ | M16 เริ่ม |
| `Bundles.java` + `spec/bundles.txt` | ทะเบียน `twg_v7` = latest | M17 |
| `TwgConfig` defaults + `TwgConfigTest` | `peakLimitY 2000 / peakHeightmap 2001 / buildTopY 2031` | M17 |
| `PeakScanner.PEAK_HEIGHTMAP` / `RegionPeakScan` | 2001 | M17 |
| `CrossBundleMigrationTest` | เพิ่ม block สัญญา v7 (เท่าที่ทำให้ v6) | M17 |
| `tools/voidscan.py` | เครื่องมือวัดโพรงใต้ภูเขา (ใหม่) | M20 |
| `tools/biome_coverage.py` | `--depth` mode (สุ่มใต้ดิน) | M21 |

### 3.1 เหตุผลที่ `validate_bundle` ต้องเปลี่ยน

วันนี้ validator ผูก `terrain_max_y` กับรูปโลก (2096 → ต้อง 2031) ซึ่งถูกต้องสำหรับ v6 (ยอดเต็มเพดาน) แต่ v7 **ตั้งใจ** ให้ยอด 2000 < เพดาน 2031 — แบบที่ vanilla เองก็เป็น (384 สูง แต่ยอด ~320) กฎใหม่:

```
รูปโลก (shape):    min_y -64 · height %16==0 · logical==height · build_top = min+height-1 · min+height ≤ 2032
peak (ต่อ bundle):  peak_heightmap == terrain_max_y + 1 · terrain_max_y ∈ registry
registry:           v1–v5 → 2047 · v6 → 2031 · v7 → 2000   (แก้ทีละตัว = fail-closed)
```

→ shape และ peak แยกจากกัน ตรวจ typos ได้เท่าเดิม แต่ยอดไม่ถูกบังว่าต้องเต็มเพดาน

---

## 5. ลำดับงาน และเหตุผล

```
M15 (ops x/z) → M16 (climate fields) → M17 (ยอด 2000) → M18 (ผังไบโอม)
     → M19 (แม่น้ำ) → M20 (ถ้ำ Underlands) → M21 (ไบโอมใหม่+ใต้ดิน) → M22 (gate+โลกจริง)
```

**ทำไมลำดับนี้:**
- **M15 มาก่อนทุกอย่าง** — ไม่มี `x`/`z` + noise แบบ expression ทำแถบอุณหภูมิ/domain warp/meander ไม่ได้ และ ops ใหม่ไม่กระทบ spec เดิม (ปลอดภัย)
- **M16 ก่อน M17** — ฟิลด์ climate ใหม่เปลี่ยน `cont_base`/`erosion_relief` ของ terrain → ยอด/รูปทรงจะขยับอีกรอบ เกลี่ยยอด (M17) หลังฟิลด์นิ่งจะได้ไม่เกลี่ยสองรอบ
- **M18 (ผัง) หลัง M17** — anchor ต้องอ้างค่า field จริงหลังปรับเสร็จ ไม่งั้น slope zone เพี้ยน
- **M19–M21 อิสรสัมพันธ์กัน** แต่ทำทีละตัวเพื่อกัน gate ไหนพังรู้ทันที
- **M22 สุดท้าย** — วัดทุกอย่างบนโลกจริง 1 รอบ (server ยังรัน v6 จนกว่า v7 จะผ่านครบ)

---

## 6. สิ่งที่ "ไม่ทำ"

| ไม่ทำ | เพราะ |
|---|---|
| แก้ `spec/v1`–`spec/v6` หรือ `gen_v6_spec.py` | ของปล่อยแล้ว = แช่แข็ง (กติกา bundle) |
| ตัดไบโอม/โครงสร้างให้เท่าตัวเลข JJThunder (42/5) | คำสั่ง: **คงครบ** + เพิ่มสไตล์ (§0 ข้อ 3) |
| ยกเลิก `TwgDimensionTypeMixin` | v1–v5 ยังต้องใช้โหลดโลกเก่า (v6/v7 ไม่เรียกอยู่แล้ว) |
| ให้ `biomeAt(x,z)` evaluate terrain | perf rule §2.6 — `/locate` จะช้า ~1 นาที (วัดแล้ว) |
| ย้ายรูปโลกไป `-128/…` แบบ Larion | รูปโลก = JJThunder `-64/2096` (คำสั่งข้อ 1) + เขียนดิสก์ได้จริง |
| รัน server บน v7 ก่อน M22 ผ่านครบ | gate ครบก่อนค่อยสลับโลก (โลก v6 ยังใช้ได้ตลอด) |
| **ปล่อยเกาะลอย/บล็อกลอย/สะพานหินลอย** (แฟนตาซีด้าน A ส่วนที่ลอย) | **คำสั่งตรง: ห้ามทุกกรณี** (§2 ข้อ 8) — รูปทรงแฟนตาซีต้อง support ตลอดแนวตั้ง, `floatscan` ยัง 0 · ห้ามแก้เกณฑ์ floatscan ให้ผ่าน |
| สร้าง block/รายการใหม่ (สีใหม่, บล็อกใหม่) เพื่อสีสัน | rule 3 — สีแฟนตาซีมาจากการผสมบล็อก vanilla เท่านั้น |
| แตะ rendering/แสง/ฝ้า (fog, color grading) | นอกสโคป repo นี้ — บรรยากาศแฟนตาซีทำผ่านบล็อก+ฟีเจอร์เท่านั้น |
