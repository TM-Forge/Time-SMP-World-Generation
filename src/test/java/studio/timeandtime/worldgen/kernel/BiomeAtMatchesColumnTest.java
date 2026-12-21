package studio.timeandtime.worldgen.kernel;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Pins the equivalence between the two biome-lookup entry points.
 *
 * <p>{@link KernelEvaluator#column(double, double)} evaluates the terrain stack
 * and reports a height; {@link KernelEvaluator#biomeAt(double, double)} skips it
 * because biome selection only reads climate. The biome source uses the cheap
 * one, while every tool and golden test uses the full one, so if the two ever
 * disagreed the game would show different biomes than the specs claim — a bug
 * that would be very hard to see and very easy to introduce by touching either
 * method. Sampling a real spread of columns is the cheapest way to catch it.
 */
class BiomeAtMatchesColumnTest {
    @Test
    void cheapPathSelectsTheSameBiomeAsTheFullColumn() {
        for (String bundleId : Bundles.ids()) {
            SpecBundle spec = Bundles.require(bundleId);
            KernelEvaluator ev = new KernelEvaluator(spec, -3058590939856937209L);
            int checked = 0;
            for (int z = -4096; z <= 4096; z += 512) {
                for (int x = -4096; x <= 4096; x += 512) {
                    assertEquals(ev.column(x, z).biome(), ev.biomeAt(x, z),
                        bundleId + ": biomeAt(" + x + ", " + z
                            + ") disagrees with column().biome()");
                    checked++;
                }
            }
            assertEquals(289, checked, bundleId + ": expected 17x17 sample points");
        }
    }
}
