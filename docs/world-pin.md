# World pin — "the world never gets cut"

The world pin is the mechanism that lets **version updates ship without ever
silently breaking an existing world**. It is the reference for every future
update round: what may change, what must not, and what happens when it does.

Design decision (user-locked rules):

- label **`twg-larion-1`**, scope = **overworld only**;
- **content tier** (biomes/features/structures) **auto-updates the pin with
  history** — adding is always safe;
- **terrain/contract change blocks the boot permanently** until rollback or a
  deliberate new world;
- world generation must **stay identical across updates — only add
  biomes/features in newer versions**, so old and new chunks never swallow
  each other.

## 1. The file

`twg-pin.json` at the **world root** (next to `level.dat`), e.g.
`world_twg/twg-pin.json`. It travels with world backups — move/copy the world
folder and the lock moves with it.

Real example:

```json
{
  "label": "twg-larion-1",
  "terrainDigest": "215b799a4f291721a008fb6633fe3c935510aab979f9104641c454b3761ad16e",
  "contentDigest": "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
  "contract": { "min_y": -128, "height": 640, "logical_height": 640,
                 "sea_level": 63, "top_y": 512 },
  "kernel": "twg-larion-1",
  "schema": 2,
  "seed": 1326523165802275111,
  "createdAt": "2026-12-24T01:41:44.395853176Z",
  "history": []
}
```

- `terrainDigest` / `contentDigest` — sha256 over the shipped `data/**`
  manifest (`DataPin.shippedDataFiles()`, 115 files), split by tier
  (`WorldPin.digestOf`).
- `contract` — vertical shape snapshot (`spec/world.json`, decision D1).
- `history` — one entry per accepted content update, kept forever.

## 2. Boot decision matrix

Run by `WorldPin.checkOrUpdate` from the `TwgMod` SERVER_STARTED hook, after
the contract lock. Pure decision core: `WorldPin.decide`.

| Situation at boot | Kind | Result |
|---|---|---|
| No pin (fresh or first-boot world) | `CREATED` | Pin written, boot proceeds |
| Everything matches | `OK` | `world pin OK: twg-larion-1 (terrain=… content=…)` |
| **Content digest changed**, terrain + contract unchanged | `CONTENT_UPDATED` | Pin auto-updated, `history` entry appended, boot proceeds |
| **Terrain digest changed** | `BLOCKED` | **Boot fails** — `TWG world pin BLOCKED: terrain digest changed …` |
| **Contract changed** (min_y/height/logical/sea/top_y) | `BLOCKED` | **Boot fails** — the world's vertical shape would be cut |
| Pin file unreadable or incomplete | throws | **Fail-closed** — an unreadable pin is a broken lock, not a hint |

There is **no silent rebind for terrain**: recovery is either rolling the
`twg.jar` back, or explicitly deciding to deliver a new world (delete/replace
the world folder — never edit the pin to force a pass).

## 3. Tier split — default-deny

`WorldPin.isContentPath` — a shipped path counts as **content** (additive,
auto-accepted) only if it contains one of:

```
worldgen/biome/          worldgen/feature/         worldgen/placed_feature/
worldgen/structure/      worldgen/structure_set/   worldgen/template_pool/
worldgen/processor_list/ worldgen/placement/
```

**Everything else — including any file type the pin has never seen — counts as
terrain and blocks.** New unknown files therefore fail safe instead of slipping
through. Current manifests are terrain-only: `contentDigest` is the empty
string hash `e3b0c442…`, so any future biome/feature file is auto-accepted.

## 4. Layered protection (world pin is one layer of several)

| Layer | Gate | What it catches |
|---|---|---|
| Contract lock (`ContractLock`) | boot | registry/vertical-shape drift vs `spec/world.json` |
| Data pin (`DataPin`) | boot | any shipped data file changed vs the released jar |
| **World pin (`WorldPin`)** | boot | terrain/content drift **relative to this world's own history** |
| Golden points (16 pts, seed 2026, ε0) + peak (253 @ chunk 65,65) | `G9`/`G9b` CI | numeric density-function equivalence (52/52 pairs) |
| Biome set (153 = vanilla 26.3) / cave Jaccard / ground ±3 | `G7`/`G8` CI | worldgen content parity vs reference |
| `WorldPinTest` (10 cases) | `G10` CI | regressions in the pin decision logic |

## 5. Update procedure — next version round

1. **Content-only change** (biomes, features, placed features, structures,
   pools, processors, placement):
   - ship it; on first boot the pin logs
     `world pin content updated: … (terrain … unchanged)` and appends
     `history`;
   - no world action needed. Old chunks keep their terrain; new chunks only
     add content — they never swallow each other.
2. **Any terrain-affecting change** (density functions, noise settings,
   surface/material rules, carve rules, contract, or an unknown new data
   file): the pin **will block the boot**. This is intended. Options, in order
   of preference:
   - keep the terrain identical (find a content-tier way to express it);
   - roll back to the previous `twg.jar` and re-plan;
   - decide, explicitly, to deliver a new world (fresh seed/world folder,
     pin recreated on next boot).
3. **Never** edit `twg-pin.json` digests by hand to bypass a block — that is
   exactly the silent cut the pin exists to prevent.
4. Before releasing: run the full gate suite (`./gradlew build` → G1–G10) and
   verify on a copy of a live world that boot logs `world pin OK`.

## 6. Verification

- In game / console: **`/twg verify`** — re-runs the pin check against the
  running jar and prints label, digests, contract, and history.
- Tests: `src/test/java/studio/timeandtime/worldgen/guard/WorldPinTest.java`
  (gate G10, 10 cases: create, ok, content update + history, terrain block,
  contract block, fail-closed on corrupt pin, default-deny tier split, …).
- CI runs the suite on every push (README gate table row G10).

## 7. Proven behaviour (live server, 2026-12-24)

| Test | Result |
|---|---|
| Fresh world first boot | pin created — `terrain=215b79… content=e3b0c4… seed=1326523165802275111` |
| Tampered **terrain** data | boot killed — `TWG world pin BLOCKED: terrain digest changed…` |
| Tampered **content** data | auto-accepted — `world pin content updated…`, `history` entry appended |
| Restored data | `world pin OK … MATCH`, server up, 0 errors |

## 8. Code map

| File | Role |
|---|---|
| `src/main/java/studio/timeandtime/worldgen/guard/WorldPin.java` | decision core, tier split, pin I/O, boot hook |
| `src/main/java/studio/timeandtime/worldgen/guard/DataPin.java` | shipped `data/**` manifest + sha256 |
| `src/main/java/studio/timeandtime/worldgen/guard/ContractLock.java` | registry contract check at boot |
| `src/main/java/studio/timeandtime/worldgen/TwgMod.java` | SERVER_STARTED hook |
| `src/main/java/studio/timeandtime/worldgen/command/TwgCommand.java` | `/twg verify` → `reportWorldPin` |
| `src/test/java/studio/timeandtime/worldgen/guard/WorldPinTest.java` | gate G10 |
| `spec/world.json` | contract (D1) the pin snapshots |
