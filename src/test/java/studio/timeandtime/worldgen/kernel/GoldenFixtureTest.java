package studio.timeandtime.worldgen.kernel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Checks the Java kernel against the golden fixture generated from the
 * independent Python reference evaluator (tools/gen_golden.py). Values must
 * match bit-for-bit, so any change in noise math, spline interpolation or
 * biome selection fails CI before a release.
 */
class GoldenFixtureTest {
    private static JsonObject loadGolden() throws Exception {
        try (InputStream in = GoldenFixtureTest.class.getResourceAsStream("/golden/twg_v1/26.3.json")) {
            if (in == null) {
                throw new IllegalStateException("missing golden fixture /golden/twg_v1/26.3.json");
            }
            return JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static void assertBits(double expected, double actual, String message) {
        assertEquals(Double.doubleToLongBits(expected), Double.doubleToLongBits(actual), message + " (expected " + expected + ", got " + actual + ")");
    }

    @Test
    void kernelMatchesGoldenFixture() throws Exception {
        JsonObject golden = loadGolden();
        assertEquals("twg_v1", golden.get("bundle").getAsString());
        SpecBundle spec = SpecBundle.loadBundled();
        JsonArray ys = golden.getAsJsonArray("ys");

        JsonObject seeds = golden.getAsJsonObject("seeds");
        int checkedSamples = 0;
        for (Map.Entry<String, JsonElement> seedEntry : seeds.entrySet()) {
            long seed = Long.parseLong(seedEntry.getKey());
            KernelEvaluator evaluator = new KernelEvaluator(spec, seed);
            JsonObject seedData = seedEntry.getValue().getAsJsonObject();

            for (JsonElement sampleEl : seedData.getAsJsonArray("samples")) {
                JsonObject sample = sampleEl.getAsJsonObject();
                double x = sample.get("x").getAsDouble();
                double z = sample.get("z").getAsDouble();
                String where = "seed " + seed + " (" + x + "," + z + ")";
                KernelEvaluator.Column col = evaluator.column(x, z);

                JsonObject climate = sample.getAsJsonObject("climate");
                for (Map.Entry<String, JsonElement> c : climate.entrySet()) {
                    Double actual = col.ctx().get(c.getKey());
                    assertEquals(c.getValue().getAsDouble(), actual, 0.0, where + " climate " + c.getKey());
                    assertBits(c.getValue().getAsDouble(), actual, where + " climate bits " + c.getKey());
                }

                assertEquals(sample.get("height").getAsInt(), col.height(), where + " height");
                assertEquals(sample.get("biome").getAsString(), col.biome(), where + " biome");
                assertEquals(sample.get("biome_at_y0").getAsString(), evaluator.pickBiome(col.ctx()), where + " pickBiome");

                JsonArray densities = sample.getAsJsonArray("densities");
                assertEquals(ys.size(), densities.size(), where + " density count");
                for (int i = 0; i < ys.size(); i++) {
                    double y = ys.get(i).getAsDouble();
                    double expected = densities.get(i).getAsDouble();
                    double actual = evaluator.density(col, y);
                    assertBits(expected, actual, where + " density y=" + y);
                }

                JsonElement top = sample.get("surface_top");
                String actualTop = evaluator.surfaceBlock(col, 0);
                if (top == null || top.isJsonNull()) {
                    assertNull(actualTop, where + " surface_top");
                } else {
                    assertEquals(top.getAsString(), actualTop, where + " surface_top");
                }
                JsonElement filler = sample.get("surface_filler");
                String actualFiller = evaluator.surfaceBlock(col, 1);
                if (filler == null || filler.isJsonNull()) {
                    assertNull(actualFiller, where + " surface_filler");
                } else {
                    assertEquals(filler.getAsString(), actualFiller, where + " surface_filler");
                }
                checkedSamples++;
            }

            JsonObject peak = seedData.getAsJsonObject("peak");
            double px = peak.get("x").getAsDouble();
            double pz = peak.get("z").getAsDouble();
            String pwhere = "seed " + seed + " peak (" + px + "," + pz + ")";
            KernelEvaluator.Column peakCol = evaluator.column(px, pz);
            assertEquals(peak.get("height").getAsInt(), peakCol.height(), pwhere + " height");
            assertEquals(peak.get("biome").getAsString(), peakCol.biome(), pwhere + " biome");
            assertBits(peak.get("density_2047").getAsDouble(), evaluator.density(peakCol, 2047.0), pwhere + " density@2047");
            assertBits(peak.get("density_2048").getAsDouble(), evaluator.density(peakCol, 2048.0), pwhere + " density@2048");
        }
        assertEquals(36, checkedSamples, "expected 3 seeds x 12 samples in golden fixture");
    }
}
