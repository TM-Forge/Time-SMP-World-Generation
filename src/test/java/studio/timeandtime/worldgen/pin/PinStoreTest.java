package studio.timeandtime.worldgen.pin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import studio.timeandtime.worldgen.config.TwgConfig;
import studio.timeandtime.worldgen.kernel.Bundles;
import studio.timeandtime.worldgen.kernel.SpecBundle;

class PinStoreTest {
    @TempDir
    Path gameDir;

    private TwgConfig config() {
        return TwgConfig.loadOrCreate(TwgConfig.configPath(gameDir));
    }

    private static SpecBundle spec() {
        // The pin now records whichever bundle is latest, so the verifier must use
        // the same one; using a literal would make verifyWorld disagree with the
        // pin the moment a newer bundle ships.
        return Bundles.require(Bundles.latest());
    }

    @Test
    void newWorldIsCreatedAndPinnedToTheBundledSpec() throws Exception {
        PinStore.Result result = PinStore.bootstrap(gameDir, config(), List.of(), true);

        assertEquals(PinStore.Kind.CREATED, result.kind());
        assertEquals(PinStore.DEFAULT_WORLD_NAME, result.worldName());
        assertTrue(result.managed());
        WorldPin pin = result.pin();
        assertNotNull(pin);
        // defaultBundle=latest resolves to the most recent shipped bundle, so this
        // asserts against Bundles.latest() rather than a literal: pinning a fresh
        // world to an older bundle would silently defeat the upgrade path.
        assertEquals(Bundles.latest(), pin.bundle());
        assertEquals(spec().manifestSha256(), pin.manifestSha256());
        // Height numbers follow the bundle rather than a literal: twg_v6 moved the
        // world to the tallest encodable shape (min_y -64 + height 2096), and the
        // pin must carry exactly what the spec declares.
        assertEquals(Bundles.require(Bundles.latest()).height(), pin.height());
        assertEquals(-64, pin.minY());
        assertEquals(Bundles.require(Bundles.latest()).peakHeightmap(), pin.peakHeightmap());
        assertEquals(Bundles.require(Bundles.latest()).buildTopY(), pin.buildTopY());

        Path world = gameDir.resolve(PinStore.DEFAULT_WORLD_NAME);
        assertTrue(Files.exists(world.resolve(PinDatapackWriter.REL_PACK_META)));
        assertTrue(Files.exists(world.resolve(PinDatapackWriter.REL_DIMENSION)));
        assertTrue(Files.exists(world.resolve(PinDatapackWriter.REL_DIMENSION_TYPE)));
        assertTrue(Files.exists(world.resolve(PinDatapackWriter.REL_PIN)));
        assertTrue(Files.exists(world.resolve(PinDatapackWriter.REL_WORLD)));

        // the dimension type carries the frozen height locks
        JsonObject dimensionType = JsonParser.parseString(
            Files.readString(world.resolve(PinDatapackWriter.REL_DIMENSION_TYPE))
        ).getAsJsonObject();
        assertEquals(Bundles.require(Bundles.latest()).height(), dimensionType.get("height").getAsInt());
        assertEquals(-64, dimensionType.get("min_y").getAsInt());
        assertEquals(Bundles.require(Bundles.latest()).logicalHeight(), dimensionType.get("logical_height").getAsInt());

        JsonObject dimension = JsonParser.parseString(
            Files.readString(world.resolve(PinDatapackWriter.REL_DIMENSION))
        ).getAsJsonObject();
        assertEquals("minecraft:overworld", dimension.get("type").getAsString());
        JsonObject generator = dimension.getAsJsonObject("generator");
        assertEquals("twg:frozen", generator.get("type").getAsString());
        assertEquals(Bundles.latest(), generator.get("bundle").getAsString());

        // dedicated server: level-name points at world_twg
        assertEquals(PinStore.DEFAULT_WORLD_NAME, PinStore.readLevelName(gameDir.resolve("server.properties")));

        // second boot verifies instead of rewriting
        PinStore.Result again = PinStore.bootstrap(gameDir, config(), List.of(), true);
        assertEquals(PinStore.Kind.PINNED, again.kind());
        assertEquals(0, PinStore.verifyWorld(world, again.pin(), spec()).size());
    }

    @Test
    void tamperedPinFilesAreRepaired() throws Exception {
        PinStore.bootstrap(gameDir, config(), List.of(), true);
        Path world = gameDir.resolve(PinStore.DEFAULT_WORLD_NAME);
        Path packMeta = world.resolve(PinDatapackWriter.REL_PACK_META);
        Files.writeString(packMeta, "{\"pack\":{\"min_format\":1,\"max_format\":1}}\n", StandardCharsets.UTF_8);
        Files.delete(world.resolve(PinDatapackWriter.REL_DIMENSION));

        PinStore.Result result = PinStore.bootstrap(gameDir, config(), List.of(), true);
        assertEquals(PinStore.Kind.REPAIRED, result.kind());
        assertTrue(Files.exists(world.resolve(PinDatapackWriter.REL_DIMENSION)));
        assertTrue(Files.readString(packMeta).contains("\"min_format\": 121"));
    }

    @Test
    void existingWorldWithoutPinIsLegacyAndNeverTouched() throws Exception {
        Path world = gameDir.resolve("world");
        Files.createDirectories(world);
        Files.write(world.resolve("level.dat"), new byte[] {1, 2, 3});
        Path serverProperties = gameDir.resolve("server.properties");
        Files.writeString(serverProperties, "level-name=world\nmotd=keep me\n", StandardCharsets.UTF_8);

        PinStore.Result result = PinStore.bootstrap(gameDir, config(), List.of(), true);

        assertEquals(PinStore.Kind.LEGACY, result.kind());
        assertFalse(result.managed());
        assertNull(result.pin());
        assertFalse(Files.exists(world.resolve(PinDatapackWriter.REL_PIN)));
        assertEquals("level-name=world\nmotd=keep me\n", Files.readString(serverProperties));
    }

    @Test
    void unknownPinBundleFailsClosedUnlessAllowed() throws Exception {
        PinStore.bootstrap(gameDir, config(), List.of(), true);
        Path world = gameDir.resolve(PinStore.DEFAULT_WORLD_NAME);
        Path pinFile = world.resolve(PinDatapackWriter.REL_PIN);
        JsonObject pin = JsonParser.parseString(Files.readString(pinFile)).getAsJsonObject();
        pin.addProperty("bundle", "twg_v_from_the_future");
        Files.writeString(world.resolve(PinDatapackWriter.REL_PIN), PinDatapackWriter.json(pin), StandardCharsets.UTF_8);

        PinException failure = assertThrows(
            PinException.class,
            () -> PinStore.bootstrap(gameDir, config(), List.of(), true)
        );
        assertTrue(failure.getMessage().contains("twg_v_from_the_future"));

        Path configFile = TwgConfig.configPath(gameDir);
        String text = Files.readString(configFile).replace("allowUnknownPin=false", "allowUnknownPin=true");
        Files.writeString(configFile, text, StandardCharsets.UTF_8);
        PinStore.Result allowed = PinStore.bootstrap(gameDir, TwgConfig.load(configFile), List.of(), true);
        assertEquals(PinStore.Kind.PINNED, allowed.kind());
        assertFalse(allowed.warnings().isEmpty());
        assertEquals("twg_v_from_the_future", allowed.pin().bundle());
    }

    @Test
    void corruptPinManifestHashIsRejected() throws Exception {
        PinStore.bootstrap(gameDir, config(), List.of(), true);
        Path world = gameDir.resolve(PinStore.DEFAULT_WORLD_NAME);
        Path pinFile = world.resolve(PinDatapackWriter.REL_PIN);
        JsonObject pin = JsonParser.parseString(Files.readString(pinFile)).getAsJsonObject();
        pin.addProperty("bundle_manifest_sha256", "0000000000000000000000000000000000000000000000000000000000000000");
        Files.writeString(pinFile, PinDatapackWriter.json(pin), StandardCharsets.UTF_8);
        Files.writeString(world.resolve(PinDatapackWriter.REL_WORLD), PinDatapackWriter.json(pin), StandardCharsets.UTF_8);

        PinException failure = assertThrows(
            PinException.class,
            () -> PinStore.bootstrap(gameDir, config(), List.of(), true)
        );
        assertTrue(failure.getMessage().contains("manifest hash"));
    }

    @Test
    void clientWithoutWorldArgumentDoesNotTouchServerPropertiesOrWorlds() throws Exception {
        PinStore.Result result = PinStore.bootstrap(gameDir, config(), List.of(), false);

        assertEquals(PinStore.Kind.DISABLED, result.kind());
        assertFalse(Files.exists(gameDir.resolve("server.properties")));
        assertFalse(Files.exists(gameDir.resolve(PinStore.DEFAULT_WORLD_NAME)));
    }

    @Test
    void explicitWorldArgumentIsPinned() throws Exception {
        PinStore.Result result = PinStore.bootstrap(
            gameDir, config(), List.of("--world", "custom_world"), false
        );

        assertEquals(PinStore.Kind.CREATED, result.kind());
        assertEquals("custom_world", result.worldName());
        assertTrue(Files.exists(gameDir.resolve("custom_world").resolve(PinDatapackWriter.REL_PIN)));
        assertFalse(Files.exists(gameDir.resolve("server.properties")));
    }

    @Test
    void levelNameIsWrittenOnlyWhenMissing() throws Exception {
        PinStore.bootstrap(gameDir, config(), List.of(), true);
        Path serverProperties = gameDir.resolve("server.properties");
        Files.writeString(serverProperties, "motd=hello\nlevel-name=world_twg\n", StandardCharsets.UTF_8);

        PinStore.bootstrap(gameDir, config(), List.of(), true);
        assertEquals("motd=hello\nlevel-name=world_twg\n", Files.readString(serverProperties));
    }
}