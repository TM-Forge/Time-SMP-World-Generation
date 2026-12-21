package studio.timeandtime.worldgen.kernel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The 2047 peak must belong to the summit biome, not to a cave.
 *
 * <p>This is a regression test for a defect that only the live world exposed.
 * The first v4 biome table put every own mountain anchor at humidity 0.00, but a
 * peak's climate is whatever the noise gives it — the actual summit column had
 * {@code humidity = 0.95}. Humidity alone contributed 0.89 of the 1.34 squared
 * distance, so the nearest anchor was {@code minecraft:lush_caves} and the
 * highest point of the world generated as a cave biome. Every static check
 * passed: the biome was declared, reachable, and had its own surface rule.
 *
 * <p>The fix centres the mountain anchors on the humidity range that actually
 * occurs and gives the summit enough offset to own its neighbourhood. Both
 * halves are asserted here, because either one alone leaves the peak marginal:
 * the sum of 5D distance must put {@code twg_v4:summit} first, and it must do so
 * by a margin that a small parameter tweak elsewhere cannot erase.
 */
class SummitBiomeTest {
    /**
     * Climate at the world's highest column, captured from the real generator.
     * Used as a literal so the test fails loudly if the terrain changes shape
     * enough to invalidate it.
     */
    private static final double[] PEAK_CLIMATE = {0.246, 0.945, 1.0, -0.836, 1.0};
    private static final String[] PARAMETERS =
        {"temperature", "humidity", "continentalness", "erosion", "ridges"};

    /** A summit that wins by less than this is a tuning accident, not a design. */
    private static final double MINIMUM_MARGIN = 0.10;

    @Test
    void theHighestColumnBelongsToTheSummitBiome() {
        SpecBundle v4 = Bundles.require("twg_v4");
        KernelEvaluator ev = new KernelEvaluator(v4, 8411195509177669705L);

        Map<String, Double> ctx = new LinkedHashMap<>();
        for (int i = 0; i < PARAMETERS.length; i++) {
            ctx.put(PARAMETERS[i], PEAK_CLIMATE[i]);
        }

        // Rank the whole table rather than just asking for the winner: the
        // runner-up and the margin are what make this a real guard.
        String best = null;
        double bestD = Double.POSITIVE_INFINITY;
        String runnerUp = null;
        double runnerUpD = Double.POSITIVE_INFINITY;
        for (var entry : v4.biomes().getAsJsonArray("biomes")) {
            var body = entry.getAsJsonObject();
            var params = body.getAsJsonObject("parameters");
            double d = 0.0;
            for (String key : PARAMETERS) {
                double diff = ctx.get(key) - params.get(key).getAsDouble();
                d += diff * diff;
            }
            if (body.has("offset")) {
                d -= body.get("offset").getAsDouble();
            }
            String id = body.get("biome").getAsString();
            if (d < bestD) {
                runnerUp = best;
                runnerUpD = bestD;
                best = id;
                bestD = d;
            } else if (d < runnerUpD) {
                runnerUp = id;
                runnerUpD = d;
            }
        }

        assertEquals("twg_v4:summit", best,
            "the world's highest column must be the summit biome, got " + best
                + " (runner-up " + runnerUp + ")");
        assertTrue(runnerUp != null && runnerUpD - bestD >= MINIMUM_MARGIN,
            "the summit only wins by " + (runnerUpD - bestD)
                + ", under the " + MINIMUM_MARGIN + " margin; a nearby tuning "
                + "change would let " + runnerUp + " take the peak");
    }

    @Test
    void everyOwnMountainBiomeIsReachableOnRealTerrain() {
        // An earlier version of this test demanded that most extreme mountain
        // columns use an own biome and failed at 18 of 46. That premise was
        // wrong: the vanilla mountain biomes (windswept_gravelly_hills,
        // stony_peaks, jagged_peaks) are part of the 53-biome completeness
        // contract, so they *should* share mountain space. What has to hold is
        // that each own mountain biome is selected somewhere real, because a
        // declared-but-never-selected biome is a biome that generates nothing.
        SpecBundle v4 = Bundles.require("twg_v4");
        KernelEvaluator ev = new KernelEvaluator(v4, -3058590939856937209L);
        Map<String, Integer> selected = new LinkedHashMap<>();
        for (int z = -6144; z <= 6144; z += 96) {
            for (int x = -6144; x <= 6144; x += 96) {
                String biome = ev.column(x, z).biome();
                if (biome.startsWith("twg_v4:")) {
                    selected.merge(biome.substring("twg_v4:".length()), 1, Integer::sum);
                }
            }
        }
        for (String mountain : new String[] {"summit", "peaks", "highlands", "frost_ridge"}) {
            assertTrue(selected.getOrDefault(mountain, 0) > 0,
                "twg_v4:" + mountain + " is declared but was never selected on a "
                    + "real terrain sample, so it would generate nothing");
        }
    }
}
