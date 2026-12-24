package studio.timeandtime.worldgen.guard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import studio.timeandtime.worldgen.spec.TwgSpec;

/**
 * World pin (the "world never gets cut" lock): content-only updates are
 * accepted and recorded, terrain or contract changes block the boot, and the
 * tier split is default-deny.
 */
class WorldPinTest {

    private static final TwgSpec.Contract CONTRACT =
        new TwgSpec.Contract(-128, 640, 640, 63, 512);
    private static final WorldPin.ContractSnapshot CONTRACT_SNAPSHOT =
        WorldPin.ContractSnapshot.of(CONTRACT);
    private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");
    private static final Instant T1 = Instant.parse("2026-06-01T00:00:00Z");

    private static Map<String, String> shipped() {
        Map<String, String> files = new LinkedHashMap<>();
        files.put("larion/worldgen/density_function/overworld/final_density.json", "aa11");
        files.put("larion/worldgen/noise/terrain/hills.json", "bb22");
        files.put("minecraft/worldgen/biome/plains.json", "cc33");
        return files;
    }

    private static WorldPin.Outcome decide(WorldPin.Pin existing,
            Map<String, String> current, WorldPin.ContractSnapshot contract, Instant now) {
        return WorldPin.decide(existing,
            WorldPin.digestOf(current, false),
            WorldPin.digestOf(current, true),
            contract, "twg-larion-1", 2, 1326523165802275111L, now);
    }

    // ------------------------------------------------------------- decisions

    @Test
    void firstBootCreatesThePin() {
        WorldPin.Outcome outcome = decide(null, shipped(), CONTRACT_SNAPSHOT, T0);
        assertEquals(WorldPin.Kind.CREATED, outcome.kind());
        assertNotNull(outcome.pin());
        assertEquals(WorldPin.LABEL, outcome.pin().label);
        assertTrue(outcome.pin().history.isEmpty());
        assertEquals(CONTRACT_SNAPSHOT, outcome.pin().contract);
        assertTrue(outcome.describe().contains("created"));
    }

    @Test
    void matchingPinIsOk() {
        WorldPin.Pin pin = decide(null, shipped(), CONTRACT_SNAPSHOT, T0).pin();
        WorldPin.Outcome outcome = decide(pin, shipped(), CONTRACT_SNAPSHOT, T1);
        assertEquals(WorldPin.Kind.OK, outcome.kind());
        assertEquals(pin.terrainDigest, outcome.pin().terrainDigest);
        assertTrue(outcome.pin().history.isEmpty());
    }

    @Test
    void contentOnlyChangeIsAcceptedAndRecorded() {
        WorldPin.Pin pin = decide(null, shipped(), CONTRACT_SNAPSHOT, T0).pin();

        Map<String, String> updated = shipped();
        updated.put("larion/worldgen/biome/ash_flats.json", "dd44"); // a new biome
        WorldPin.Outcome outcome = decide(pin, updated, CONTRACT_SNAPSHOT, T1);

        assertEquals(WorldPin.Kind.CONTENT_UPDATED, outcome.kind());
        // terrain digest untouched: old and new chunks keep the same shape
        assertEquals(pin.terrainDigest, outcome.pin().terrainDigest);
        assertEquals(pin.createdAt, outcome.pin().createdAt);
        assertEquals(1, outcome.pin().history.size());
        assertEquals(pin.contentDigest, outcome.pin().history.get(0).from);
        assertEquals(outcome.pin().contentDigest, outcome.pin().history.get(0).to);
        assertTrue(outcome.describe().contains("terrain"));
    }

    @Test
    void repeatedContentUpdatesAccumulateHistory() {
        WorldPin.Pin pin = decide(null, shipped(), CONTRACT_SNAPSHOT, T0).pin();
        Map<String, String> step1 = shipped();
        step1.put("larion/worldgen/biome/a.json", "01");
        WorldPin.Pin after1 = decide(pin, step1, CONTRACT_SNAPSHOT, T1).pin();
        Map<String, String> step2 = shipped();
        step2.put("larion/worldgen/biome/a.json", "01");
        step2.put("larion/worldgen/biome/b.json", "02");
        WorldPin.Outcome after2 = decide(after1, step2, CONTRACT_SNAPSHOT, T1);
        assertEquals(WorldPin.Kind.CONTENT_UPDATED, after2.kind());
        assertEquals(2, after2.pin().history.size());
    }

    @Test
    void terrainChangeBlocksTheBoot() {
        WorldPin.Pin pin = decide(null, shipped(), CONTRACT_SNAPSHOT, T0).pin();
        Map<String, String> changed = shipped();
        changed.put("larion/worldgen/density_function/overworld/final_density.json", "ff99");
        WorldPin.Outcome outcome = decide(pin, changed, CONTRACT_SNAPSHOT, T1);
        assertEquals(WorldPin.Kind.BLOCKED, outcome.kind());
        assertTrue(outcome.describe().contains("cut"));
        assertFalse(outcome.describe().isEmpty());
    }

    @Test
    void contractChangeBlocksTheBoot() {
        WorldPin.Pin pin = decide(null, shipped(), CONTRACT_SNAPSHOT, T0).pin();
        WorldPin.ContractSnapshot taller =
            new WorldPin.ContractSnapshot(-128, 800, 800, 63, 704);
        WorldPin.Outcome outcome = decide(pin, shipped(), taller, T1);
        assertEquals(WorldPin.Kind.BLOCKED, outcome.kind());
        assertTrue(outcome.describe().contains("contract"));
    }

    // ------------------------------------------------------------ tier split

    @Test
    void contentTierIsBiomesFeaturesStructuresOnly() {
        assertTrue(WorldPin.isContentPath("larion/worldgen/biome/ash_flats.json"));
        assertTrue(WorldPin.isContentPath("minecraft/worldgen/feature/tree.json"));
        assertTrue(WorldPin.isContentPath("minecraft/worldgen/placed_feature/tree.json"));
        assertTrue(WorldPin.isContentPath("minecraft/worldgen/structure_set/villages.json"));
        assertTrue(WorldPin.isContentPath("minecraft/worldgen/placement/ore.json"));
        // default-deny: everything else counts as terrain
        assertFalse(WorldPin.isContentPath("larion/worldgen/density_function/x.json"));
        assertFalse(WorldPin.isContentPath("larion/worldgen/noise/terrain/hills.json"));
        assertFalse(WorldPin.isContentPath("minecraft/worldgen/carver/cave.json"));
        assertFalse(WorldPin.isContentPath("minecraft/dimension_type/overworld.json"));
        assertFalse(WorldPin.isContentPath("minecraft/tags/block/needs_iron_tool.json"));
        assertFalse(WorldPin.isContentPath("some/unknown/new_file.json"));
    }

    @Test
    void digestsAreOrderIndependentAndTierStable() {
        Map<String, String> a = new LinkedHashMap<>();
        a.put("z/biome/one.json", "11");
        a.put("a/density/two.json", "22");
        Map<String, String> b = new LinkedHashMap<>();
        b.put("a/density/two.json", "22");
        b.put("z/biome/one.json", "11");
        assertEquals(WorldPin.digestOf(a, true), WorldPin.digestOf(b, true));
        assertEquals(WorldPin.digestOf(a, false), WorldPin.digestOf(b, false));
        // terrain-only data (today's manifest) hashes identically to no content
        Map<String, String> terrainOnly = Map.of("larion/worldgen/noise/x.json", "99");
        assertEquals(WorldPin.digestOf(Map.of(), true),
            WorldPin.digestOf(terrainOnly, true));
    }

    // ------------------------------------------------------------ persistence

    @Test
    void pinRoundTripsThroughTheWorldFile(@TempDir Path worldDir) {
        WorldPin.Pin pin = decide(null, shipped(), CONTRACT_SNAPSHOT, T0).pin();
        Path file = worldDir.resolve(WorldPin.FILE_NAME);
        WorldPin.write(file, pin);
        assertTrue(Files.isRegularFile(file));
        WorldPin.Pin loaded = WorldPin.read(file);
        assertEquals(pin.terrainDigest, loaded.terrainDigest);
        assertEquals(pin.contentDigest, loaded.contentDigest);
        assertEquals(pin.label, loaded.label);
        assertEquals(pin.seed, loaded.seed);
        assertTrue(loaded.history.isEmpty());
    }

    @Test
    void corruptPinFailsClosed(@TempDir Path worldDir) {
        Path file = worldDir.resolve(WorldPin.FILE_NAME);
        assertThrows(IllegalStateException.class, () -> {
            Files.writeString(file, "{ not json", StandardCharsets.UTF_8);
            WorldPin.read(file);
        });
        assertThrows(IllegalStateException.class, () -> {
            Files.writeString(file, "{\"label\":\"x\"}", StandardCharsets.UTF_8);
            WorldPin.read(file);
        });
    }
}
