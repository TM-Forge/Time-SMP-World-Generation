# Installing, updating and verifying Time WorldGen

`twg` is a **server-side** Fabric mod for Minecraft 26.3 (Java 25). Clients do not
need it. It generates the `world_twg` overworld; the existing main world is left
alone under a `legacy` pin.

---

## 1. Requirements

| Thing | Version |
|---|---|
| Minecraft | 26.3 |
| Java | 25 |
| Fabric Loader | matching 26.3 |
| Fabric API | matching 26.3 |

Designed to run alongside c2me, zfastnoise and ScalableLux. Those change
performance, not terrain, so they do not affect the height contract.

## 2. Install (first time)

1. Drop `twg.jar` in `mods/`.
2. Start the server once. On first start `twg` creates `config/twg/twg.properties`
   and, if no `world_twg` exists, a fresh one pinned to the latest bundled spec.
3. Stop the server and confirm:

```
[Time WorldGen] Time WorldGen initialized: bundles=[twg_v1, twg_v2] latest=twg_v2
[Time WorldGen] Time WorldGen started: CREATED world=world_twg dir=... bundle=twg_v2 (pinned)
```

4. In game or console:

```
/twg status
```

The two lines that matter:

```
height_match: true
pin.height: min_y=-64 height=2112 logical_height=2112 terrain_max_y=2047 peak_heightmap=2048 build_top_y=2047
```

`height_match: true` means the live world height agrees with the pin. If it is
`false`, stop: something else changed the dimension.

## 3. Verify the height contract on a real world

The peak is the claim that is easiest to get subtly wrong, so it has its own
command that reads saved heightmaps from disk rather than the generator's
intentions:

```
/twg peakcheck
```

```
scanned: 5 region file(s), 162 chunk(s)
peak WORLD_SURFACE: 2048 at chunk (-16, 30)
chunks at the peak: 16
expected peak: 2048 (build_top_y 2047)
result: OK
```

- `peak WORLD_SURFACE: 2048` — the peak heightmap value is exactly 2048.
- No block exists above Y 2047, which is the real ceiling of 26.3 (`BlockPos`
  packs Y into 12 signed bits).
- `result: OK` is the gate.

A heightmap *above* 2048 is a failure, not a nicer mountain. `twg` treats it as
one.

## 4. Updating the mod

Updating `twg.jar` is safe by design: chunks already on disk are never
regenerated, and new chunks keep using the bundle the world is pinned to. A mod
update alone does **not** change terrain.

That separation is the point of the Frozen Kernel: the mod's terrain math is its
own code, so a Minecraft or Fabric update cannot silently move the world.

After updating:

```
/twg status     ->  height_match: true, pin bundle unchanged
/twg verify     ->  result: OK
```

`/twg verify` checks the pin, the pin datapack and every bundle hash.

## 5. Updating the *worldgen* (bundle bumps)

When a new bundle (say `twg_v2`) ships and you want existing worlds to start using
it, that is a migration, not an update. Read
[`docs/MIGRATION.md`](MIGRATION.md). Short version:

```
/twg migrate twg_v2 dry-run     # measure the seam, write nothing
/twg migrate twg_v2             # start, if the dry run said ok
/twg migrate status             # watch it
```

Do not skip the dry run. It is the only thing that tells you whether your seam is
small enough for the band you configured.

## 6. Updating Minecraft itself

A Minecraft bump can break the adapter even when the kernel is untouched. There is
a checklist for exactly that in [`docs/MC-BUMP.md`](MC-BUMP.md). The golden
fixtures are the gate: if the kernel still matches its fixture bit for bit, the
math did not move.

## 7. Pregenerating

`twg` ships no generation engine; Chunky does that job better and is maintained by
someone else.

```
/twg pregen info 1000
```

It prints the exact Chunky commands to copy, the chunk count, an honest disk
estimate and whether you are below the free-space reserve. Then:

```
/chunky start
/chunky progress
```

When it finishes, `/twg status` shows how much of the world is on disk
(`pregen/frontier`). Run only one pregenerator at a time.

## 8. Configuration

`config/twg/twg.properties`, created with defaults on first start.

| Key | Default | Meaning |
|---|---|---|
| `enabled` | `true` | master switch |
| `defaultBundle` | `latest` | bundle for newly created worlds |
| `blendBlocks` | `2048` | default band width for migrated worlds |
| `pregenMinFreeDiskGb` | `40` | refuse pregen below this free space |
| `pregenMaxMspt` | `38` | load advice threshold |

An unknown key is ignored and a known key overrides its default, so an old config
file keeps working after an update.

## 9. Commands

| Command | Permission | What it does |
|---|---|---|
| `/twg status` | owner | pin, live height, height_match, pregen frontier |
| `/twg verify` | owner | pin, datapack and bundle hashes |
| `/twg bundles` | owner | bundles in this jar with hashes and heights |
| `/twg peakcheck` | owner | reads saved heightmaps, asserts peak 2048 |
| `/twg pregen info [radius]` | owner | pregen plan + Chunky commands |
| `/twg migrate <bundle> dry-run` | owner | measure the seam, write nothing |
| `/twg migrate <bundle> [blend N]` | owner | start a migration |
| `/twg migrate status` | owner | progress and whether cancel is safe |
| `/twg migrate cancel` | owner | only before any band chunk lands |

## 10. Uninstalling

Remove the jar. `world_twg` becomes unloadable until `twg` is reinstalled, because
its dimension override names the `twg:frozen` generator. The old main world is
untouched throughout and can be used as the level again by pointing
`level-name` back at it.
