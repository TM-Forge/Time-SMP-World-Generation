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
 * be placed up to Y 2575, so Y 2560 is always buildable.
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
        assertEquals(2640, spec.height());
        assertEquals(0, spec.height() % 16);
        assertEquals(2640, spec.logicalHeight());
        assertEquals(0, spec.logicalHeight() % 16);
        assertTrue(spec.logicalHeight() <= spec.height());
        assertEquals(63, spec.seaLevel());
        assertEquals(2047, spec.terrainMaxY());
        assertEquals(2048, spec.peakHeightmap());
        assertEquals(spec.terrainMaxY() + 1, spec.peakHeightmap());
        assertEquals(spec.minY() + spec.height() - 1, spec.buildTopY());
        assertEquals(2575, spec.buildTopY());
        assertTrue(spec.buildTopY() >= 2560, "Y 2560 must be placeable");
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
            assertTrue(spec.buildTopY() >= 2560, "build limit must cover Y 2560");
        }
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
