package studio.timeandtime.worldgen.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TwgConfigTest {
    @TempDir
    Path dir;

    @Test
    void missingFileIsCreatedWithPlanDefaults() throws Exception {
        Path file = dir.resolve("config").resolve("twg").resolve("twg.properties");
        TwgConfig config = TwgConfig.loadOrCreate(file);

        assertTrue(Files.exists(file));
        assertTrue(config.enabled());
        assertEquals("latest", config.defaultBundle());
        assertEquals(2048, config.blendBlocks());
        assertEquals(2, config.frontierMarginChunks());
        assertEquals(38.0, config.pregenMaxMspt());
        assertEquals(40, config.pregenMinFreeDiskGb());
        assertTrue(config.strictBundleHash());
        assertFalse(config.allowUnknownPin());
        assertEquals(2047, config.peakLimitY());
        assertEquals(2048, config.peakHeightmap());
        assertEquals(2575, config.buildTopY());
        // every plan key is present in the created file
        String text = Files.readString(file);
        for (String key : TwgConfig.defaults().keySet()) {
            assertTrue(text.contains(key + "="), "missing " + key);
        }
    }

    @Test
    void unknownKeysAreIgnoredAndKnownKeysOverride() throws Exception {
        Path file = dir.resolve("twg.properties");
        Files.writeString(file, "enabled=false\nblendBlocks=512\nsomethingElse=1\n");
        TwgConfig config = TwgConfig.load(file);

        assertFalse(config.enabled());
        assertEquals(512, config.blendBlocks());
        assertEquals("latest", config.defaultBundle());
    }

    @Test
    void invalidValuesAreRejected() throws Exception {
        Properties props = new Properties();
        props.setProperty(TwgConfig.BLEND_BLOCKS, "-1");
        assertThrows(IllegalStateException.class, () -> TwgConfig.fromProperties(props));

        Properties badBoolean = new Properties();
        badBoolean.setProperty(TwgConfig.STRICT_BUNDLE_HASH, "yes");
        assertThrows(IllegalStateException.class, () -> TwgConfig.fromProperties(badBoolean));

        Properties notANumber = new Properties();
        notANumber.setProperty(TwgConfig.PREGEN_MAX_MSPT, "fast");
        assertThrows(IllegalStateException.class, () -> TwgConfig.fromProperties(notANumber));
    }
}