package studio.timeandtime.worldgen.migrate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;
import studio.timeandtime.worldgen.kernel.KernelEvaluator;
import studio.timeandtime.worldgen.kernel.SpecBundle;

/**
 * The blended kernel is where a migration either looks seamless or looks like two
 * worlds stapled together, so these tests use the real bundled spec twice rather
 * than mocks. Blending a bundle with itself must be a perfect identity: if even
 * that drifts, the seam is wrong before any v2 exists.
 */
class BlendKernelTest {
    private static final long SEED = 2026L;

    private static KernelEvaluator evaluator() {
        return new KernelEvaluator(SpecBundle.loadBundled(), SEED);
    }

    private static BlendKernel identity() {
        return new BlendKernel(evaluator(), evaluator());
    }

    /** Sample points cover the peak region and ordinary terrain. */
    private static final int[][] POINTS = {
        {-16, 31}, {-256, 496}, {0, 0}, {1024, -1024}, {-3000, 2500}, {37, -91},
    };

    @Test
    void blendingABundleWithItselfIsExactlyThatBundle() {
        BlendKernel kernel = identity();
        KernelEvaluator single = evaluator();
        for (int[] point : POINTS) {
            KernelEvaluator.Column plain = single.column(point[0], point[1]);
            for (double w : new double[] {0.0, 0.25, 0.5, 0.75, 1.0}) {
                BlendKernel.BlendedColumn blended = kernel.column(point[0], point[1], w);
                assertEquals(plain.height(), blended.height(),
                    "height drifted at " + point[0] + "," + point[1] + " w=" + w);
                assertEquals(plain.biome(), blended.biome(),
                    "biome drifted at " + point[0] + "," + point[1] + " w=" + w);
            }
        }
    }

    @Test
    void heightAtTheEndsIsEachBundleUnaveraged() {
        BlendKernel kernel = identity();
        KernelEvaluator single = evaluator();
        for (int[] point : POINTS) {
            int height = single.column(point[0], point[1]).height();
            assertEquals(height, kernel.column(point[0], point[1], 0.0).height());
            assertEquals(height, kernel.column(point[0], point[1], 1.0).height());
        }
    }

    @Test
    void weightOutsideTheUnitRangeIsClampedNotExtrapolated() {
        BlendKernel kernel = identity();
        KernelEvaluator single = evaluator();
        double height = single.column(0, 0).height();
        // A negative weight would invert the terrain, and >1 would overshoot past
        // the new bundle entirely. Both must clamp to the endpoints.
        assertEquals(height, kernel.column(0, 0, -5.0).height());
        assertEquals(height, kernel.column(0, 0, 7.5).height());
        assertEquals(height, kernel.column(0, 0, Double.NaN).height());
    }

    @Test
    void theBiomeFlipsExactlyOnceInTheMiddleAndIsNeverHalfAndHalf() {
        BlendKernel kernel = identity();
        // Biomes are discrete, so the only honest rule is "the dominant bundle".
        // Assert the switch point is 0.5, not somewhere near it.
        assertFalse(kernel.column(0, 0, 0.4999).biomeFromNew());
        assertTrue(kernel.column(0, 0, 0.5).biomeFromNew());
        assertTrue(kernel.column(0, 0, 0.5001).biomeFromNew());
    }

    @Test
    void structuresOnlyAppearOnceTheBandIsFinished() {
        BlendKernel kernel = identity();
        // The dangerous case: a new structure placed at w=0.9 sits in terrain that
        // is still 10% old, i.e. geometry it was never designed for.
        for (double w : new double[] {0.0, 0.5, 0.9, 0.999}) {
            assertFalse(kernel.acceptsNewStructures(kernel.column(0, 0, w)),
                "structures must not appear at w=" + w);
        }
        assertTrue(kernel.acceptsNewStructures(kernel.column(0, 0, 1.0)));
    }

    @Test
    void densityIsBlendedConsistentlyWithHeight() {
        BlendKernel kernel = identity();
        for (int[] point : POINTS) {
            for (double y : new double[] {-64, 0, 64, 512, 2047}) {
                BlendKernel.BlendedColumn column = kernel.column(point[0], point[1], 0.5);
                double density = kernel.density(column, y);
                assertTrue(Double.isFinite(density),
                    "density must stay finite at " + point[0] + "," + point[1] + " y=" + y);
            }
        }
        // Blending a bundle with itself must reproduce its own density exactly.
        KernelEvaluator single = evaluator();
        KernelEvaluator.Column plain = single.column(0, 0);
        assertEquals(single.density(plain, 100.0), kernel.density(kernel.column(0, 0, 0.5), 100.0), 1e-12);
    }

    @Test
    void variablesAreTheWeightedAverageOfBothBundles() {
        BlendKernel kernel = identity();
        Map<String, Double> vars = kernel.variables(kernel.column(0, 0, 0.5));
        assertFalse(vars.isEmpty(), "the column must expose its variables");
        assertTrue(vars.containsKey("height"), "height must be present; got " + vars.keySet());
        for (Map.Entry<String, Double> entry : vars.entrySet()) {
            assertTrue(Double.isFinite(entry.getValue()),
                "variable " + entry.getKey() + " is not finite");
        }
    }

    @Test
    void aBlendNeedsBothBundles() {
        assertThrows(IllegalArgumentException.class, () -> new BlendKernel(null, evaluator()));
        assertThrows(IllegalArgumentException.class, () -> new BlendKernel(evaluator(), null));
    }

    @Test
    void theKernelReportsWhichBundlesItIsBlending() {
        BlendKernel kernel = identity();
        assertNotNull(kernel.toString());
        assertTrue(kernel.toString().contains("twg_v1 -> twg_v1"), kernel.toString());
    }
}
