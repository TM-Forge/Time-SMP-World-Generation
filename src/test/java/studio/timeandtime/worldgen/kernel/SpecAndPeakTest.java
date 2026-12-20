package studio.timeandtime.worldgen.kernel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Locks the v1 world numbers and the peak/build-limit contract:
 * natural terrain never rises above Y 2047 (heightmap 2048) while blocks can
 * be placed up to Y 2047, which is the absolute addressable block Y of
 * Minecraft 26.3 (BlockPos packs Y into 12 signed bits).
 */
class SpecAndPeakTest {
    private static JsonObject loadGolden() throws Exception {
        try (InputStream in = SpecAndPeakTest.class.getResourceAsStream("/golden/twg_v1/26.3.json")) {
            if (in == null) {
                throw new IllegalStateException("missing golden fixture");
            }
            return JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    @Test
    void bundleIsOwnDataAndLoadsWithVerifiedHashes() {
        SpecBundle spec = SpecBundle.loadBundled();
        assertEquals("twg_v1", spec.id());
        assertEquals("twg_v1", spec.namespace());
        assertEquals("own", spec.manifest().get("origin").getAsString());
        assertEquals(8, spec.manifest().getAsJsonObject("files").size());
        assertEquals("26.3", spec.manifest().get("mc_tested").getAsString());
    }

    @Test
    void worldHeightLocks() {
        SpecBundle spec = SpecBundle.loadBundled();
        assertEquals(-64, spec.minY());
        assertEquals(2112, spec.height());
        assertEquals(0, spec.height() % 16);
        assertEquals(2112, spec.logicalHeight());
        assertEquals(0, spec.logicalHeight() % 16);
        assertTrue(spec.logicalHeight() <= spec.height());
        assertEquals(63, spec.seaLevel());
        assertEquals(2047, spec.terrainMaxY());
        assertEquals(2048, spec.peakHeightmap());
        assertEquals(spec.terrainMaxY() + 1, spec.peakHeightmap());
        assertEquals(2047, spec.buildTopY());
        assertEquals(spec.minY() + spec.height() - 1, spec.buildTopY());
        // Minecraft 26.3 packs block Y into 12 signed bits: Y 2047 is the ceiling
        assertEquals(2047, spec.buildTopY());
    }

    @Test
    void peaksReach2048HeightmapAndNeverOvershoot() throws Exception {
        SpecBundle spec = SpecBundle.loadBundled();
        JsonObject seeds = loadGolden().getAsJsonObject("seeds");
        for (Map.Entry<String, JsonElement> entry : seeds.entrySet()) {
            long seed = Long.parseLong(entry.getKey());
            KernelEvaluator evaluator = new KernelEvaluator(spec, seed);
            JsonObject peak = entry.getValue().getAsJsonObject().getAsJsonObject("peak");
            KernelEvaluator.Column col = evaluator.column(peak.get("x").getAsDouble(), peak.get("z").getAsDouble());

            assertEquals(2047, col.height(), "seed " + seed + " peak top block Y");
            assertEquals(2048, col.height() + 1, "seed " + seed + " peak heightmap");
            assertTrue(evaluator.density(col, 2047.0) > 0.0, "seed " + seed + " block at Y 2047 must be solid");
            assertTrue(evaluator.density(col, 2048.0) <= 0.0, "seed " + seed + " no natural block at Y 2048");
            for (int y = 2048; y <= spec.buildTopY(); y++) {
                assertTrue(
                    evaluator.density(col, y) <= 0.0,
                    "seed " + seed + " peak column must stay air at y=" + y + " (generator cap 2047)"
                );
            }
            // 2047 is the largest Y addressable by Minecraft 26.3 BlockPos (12 signed bits)
            assertEquals(2047, spec.buildTopY(), "build limit must reach the engine max block Y");
        }
    }

    @Test
    void heightFitsVanillaDimensionTypeCodec() {
        SpecBundle spec = SpecBundle.loadBundled();
        // DimensionType codec: min_y in [-2032, 2031], height in [16, 4064], logical_height <= height
        assertTrue(spec.minY() >= -2032 && spec.minY() <= 2031);
        assertTrue(spec.height() >= 16 && spec.height() <= 4064);
        assertTrue(spec.logicalHeight() <= spec.height());
        // absolute BlockPos Y ceiling
        assertTrue(spec.minY() + spec.height() - 1 <= 2047);
    }

    @Test
    void kernelIsDeterministic() throws Exception {
        SpecBundle spec = SpecBundle.loadBundled();
        JsonObject sample = loadGolden()
            .getAsJsonObject("seeds")
            .getAsJsonObject("0")
            .getAsJsonArray("samples")
            .get(0)
            .getAsJsonObject();
        double x = sample.get("x").getAsDouble();
        double z = sample.get("z").getAsDouble();
        KernelEvaluator a = new KernelEvaluator(spec, 0L);
        KernelEvaluator b = new KernelEvaluator(spec, 0L);
        KernelEvaluator c = new KernelEvaluator(spec, 1L);

        KernelEvaluator.Column ca = a.column(x, z);
        KernelEvaluator.Column cb = b.column(x, z);
        KernelEvaluator.Column cc = c.column(x, z);
        assertEquals(ca.height(), cb.height());
        assertEquals(ca.biome(), cb.biome());
        assertEquals(Double.doubleToLongBits(a.density(ca, 63.0)), Double.doubleToLongBits(b.density(cb, 63.0)));
        assertEquals(Double.doubleToLongBits(a.density(ca, 63.0)), Double.doubleToLongBits(a.density(a.column(x, z), 63.0)));
        assertNotEquals(
            Double.doubleToLongBits(a.density(ca, 63.0)),
            Double.doubleToLongBits(c.density(cc, 63.0)),
            "different seeds must produce different density"
        );
    }
}
