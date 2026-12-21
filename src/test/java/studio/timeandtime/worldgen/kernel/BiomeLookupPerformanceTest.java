package studio.timeandtime.worldgen.kernel;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Guards the biome lookup against becoming the generator's bottleneck again.
 *
 * <p>This is not a micro-optimisation for its own sake. The original
 * implementation read each biome's parameters out of a Gson {@code JsonArray}
 * inside the per-column loop. With 18 biomes that was invisible; {@code twg_v4}
 * declares 59, and a single {@code /locate structure} that walks ocean biomes
 * held the server thread inside {@code pickBiome} long enough to trip the
 * watchdog and crash the server. The fix is to flatten the anchors into arrays,
 * and this test is what keeps someone from reintroducing JSON access into the
 * hot path: a regression shows up as an obviously slow lookup, not as a crash
 * an hour later.
 *
 * <p>The threshold is deliberately loose (an order of magnitude above what the
 * array version does, well below what the JSON version did) so it does not fail
 * on a loaded CI machine. It catches a real regression, not noise.
 */
class BiomeLookupPerformanceTest {
    /** 200k lookups; the array version does this in well under a second. */
    private static final int LOOKUPS = 200_000;
    private static final long BUDGET_NANOS = 2_000_000_000L;

    @Test
    void biomeLookupStaysFastAtFiftyNineBiomes() {
        SpecBundle v4 = Bundles.require("twg_v4");
        KernelEvaluator ev = new KernelEvaluator(v4, 12345L);

        // A realistic climate point, reused so the benchmark measures the
        // lookup and not the noise evaluation around it.
        Map<String, Double> ctx = new LinkedHashMap<>();
        ctx.put("temperature", -0.3);
        ctx.put("humidity", 0.2);
        ctx.put("continentalness", 0.1);
        ctx.put("erosion", 0.3);
        ctx.put("ridges", -0.2);

        // Warm up so the measurement is JIT-compiled code, not the interpreter.
        for (int i = 0; i < 20_000; i++) {
            ev.pickBiome(ctx);
        }

        long start = System.nanoTime();
        for (int i = 0; i < LOOKUPS; i++) {
            ev.pickBiome(ctx);
        }
        long elapsed = System.nanoTime() - start;

        assertTrue(elapsed < BUDGET_NANOS,
            "pickBiome took " + (elapsed / 1_000_000) + " ms for " + LOOKUPS
                + " lookups (budget " + (BUDGET_NANOS / 1_000_000)
                + " ms); the biome table is probably being read through Gson again");
    }
}
