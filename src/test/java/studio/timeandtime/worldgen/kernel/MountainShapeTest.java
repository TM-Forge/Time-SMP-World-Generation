package studio.timeandtime.worldgen.kernel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Guards the shape of the {@code twg_v3} mountain, not just its height.
 *
 * <h2>What went wrong in {@code twg_v2}, measured</h2>
 *
 * <p>v2 relief was the product of three independently saturating noises:
 *
 * <pre>
 *   gain = cont_peak(continentalness) * erosion_relief(erosion) * ridge_sharp(ridges) * 920
 * </pre>
 *
 * <p>Three unrelated fields are only simultaneously extreme at a point, so the
 * peak was a needle. Measured on the real v2 spec at seed
 * {@code -3058590939856937209}, walking outward from the summit averaged over 16
 * directions:
 *
 * <pre>
 *    0m 2047   128m 946   512m 448   1024m 155
 * </pre>
 *
 * <p>Half of the summit's relief was gone within <b>117 blocks</b>. A 2000 m peak
 * with a 117 block radius is a spike, and the summit was not even planned: h0
 * reached 2216.8 there and {@code height} clamped it to 2047, so the "peak" was a
 * slice through an overshoot.
 *
 * <h2>What this test pins</h2>
 *
 * <ol>
 *   <li>The summit is reached within a small, bounded overshoot rather than by
 *       being sliced at the ceiling from far above.
 *   <li>The mountain has a base: half the summit's relief survives well past the
 *       117 blocks v2 managed.
 *   <li>Terrain above the ceiling is rare. A large pinned plateau is the flat
 *       mesa that clipping used to produce.
 *   <li>The peak's own biome is a mountain biome, not {@code ocean}. v3 initially
 *       sampled its gate from a different noise than the biomes, which put the
 *       highest terrain in a subtropical ocean.
 * </ol>
 *
 * <p>Measured on a fixed seed and a bounded window, so it is deterministic and
 * cheap: these are shape assertions, not a map of the world.
 */
class MountainShapeTest {
    /** The seed the live test world uses, so the numbers match what was seen in game. */
    private static final long SEED = -3058590939856937209L;

    private static final int SEARCH_RADIUS = 8192;
    private static final int SEARCH_STEP = 512;

    private record Summit(double h0, int x, int z, int height, String biome) {
    }

    private static Summit findSummit(KernelEvaluator ev) {
        double bestH = Double.NEGATIVE_INFINITY;
        int bx = 0;
        int bz = 0;
        for (int z = -SEARCH_RADIUS; z <= SEARCH_RADIUS; z += SEARCH_STEP) {
            for (int x = -SEARCH_RADIUS; x <= SEARCH_RADIUS; x += SEARCH_STEP) {
                double h = ev.column(x, z).ctx().get("h0");
                if (h > bestH) {
                    bestH = h;
                    bx = x;
                    bz = z;
                }
            }
        }
        // One refinement pass: the coarse grid can miss the crown by tens of blocks.
        for (int z = bz - SEARCH_STEP; z <= bz + SEARCH_STEP; z += 32) {
            for (int x = bx - SEARCH_STEP; x <= bx + SEARCH_STEP; x += 32) {
                double h = ev.column(x, z).ctx().get("h0");
                if (h > bestH) {
                    bestH = h;
                    bx = x;
                    bz = z;
                }
            }
        }
        KernelEvaluator.Column c = ev.column(bx, bz);
        return new Summit(bestH, bx, bz, c.height(), c.biome());
    }

    private static final int[] DISTANCES = {0, 64, 128, 256, 512};

    private static List<Double> radialHeights(KernelEvaluator ev, int x, int z) {
        List<Double> out = new ArrayList<>();
        for (int d : DISTANCES) {
            double sum = 0.0;
            for (int k = 0; k < 16; k++) {
                double a = k * 2.0 * Math.PI / 16.0;
                sum += ev.column((int) (x + d * Math.cos(a)), (int) (z + d * Math.sin(a))).height();
            }
            out.add(sum / 16.0);
        }
        return out;
    }

    @Test
    void theSummitReachesTheCeilingWithoutBeingSlicedFromFarAbove() {
        KernelEvaluator ev = new KernelEvaluator(Bundles.require("twg_v3"), SEED);
        Summit s = findSummit(ev);
        assertEquals(2047, s.height(), "the summit must reach the ceiling exactly");
        // v2 overshot to 2216.8 and was clipped. A small overshoot pins exactly one
        // crown; a large one means the shape has no real maximum.
        assertTrue(s.h0() >= 2047.0 && s.h0() < 2087.0,
            "summit h0 should sit just above the ceiling, got " + s.h0());
    }

    @Test
    void theMountainHasABaseWiderThanTheOldNeedle() {
        KernelEvaluator ev = new KernelEvaluator(Bundles.require("twg_v3"), SEED);
        Summit s = findSummit(ev);
        List<Double> rows = radialHeights(ev, s.x(), s.z());
        double summit = rows.get(0);
        double half = 63.0 + (summit - 63.0) / 2.0;
        double reach = -1.0;
        for (int i = 0; i + 1 < rows.size(); i++) {
            if (rows.get(i) >= half && half > rows.get(i + 1)) {
                double t = (rows.get(i) - half) / (rows.get(i) - rows.get(i + 1));
                reach = DISTANCES[i] + t * (DISTANCES[i + 1] - DISTANCES[i]);
                break;
            }
        }
        assertTrue(reach > 200.0,
            "half-height reach must beat the 117 blocks v2 measured; got " + reach
                + " with profile " + rows);
    }

    @Test
    void theCeilingIsNotATable() {
        KernelEvaluator ev = new KernelEvaluator(Bundles.require("twg_v3"), SEED);
        Summit s = findSummit(ev);
        int pinned = 0;
        int total = 0;
        for (int z = s.z() - 256; z <= s.z() + 256; z += 8) {
            for (int x = s.x() - 256; x <= s.x() + 256; x += 8) {
                total++;
                if (ev.column(x, z).height() >= 2047) {
                    pinned++;
                }
            }
        }
        double pct = 100.0 * pinned / total;
        assertTrue(pct < 2.0,
            "terrain pinned at the ceiling must be rare, got " + pct + "% of the window");
    }

    @Test
    void theSummitIsInAmountainBiome() {
        KernelEvaluator ev = new KernelEvaluator(Bundles.require("twg_v3"), SEED);
        Summit s = findSummit(ev);
        assertTrue(s.biome().startsWith("twg_v3:"),
            "the summit must be an own mountain biome, got " + s.biome());
        assertTrue(s.biome().endsWith(":summit") || s.biome().endsWith(":peaks"),
            "the summit must be a mountain biome, got " + s.biome());
    }

    @Test
    void theSummitIsSnowOnRockNotDrapedGrass() {
        KernelEvaluator ev = new KernelEvaluator(Bundles.require("twg_v3"), SEED);
        Summit s = findSummit(ev);
        KernelEvaluator.Column col = ev.column(s.x(), s.z());
        assertEquals("minecraft:snow_block", ev.surfaceBlock(col, 0),
            "the summit cap must be snow");
        assertEquals("minecraft:stone", ev.surfaceBlock(col, 1),
            "and it must sit on rock, not soil");
        // A lowland column must be untouched by the treeline rule.
        KernelEvaluator.Column low = ev.column(0, 0);
        assertTrue(low.height() < 1000, "sanity: (0,0) is lowland on this seed");
        assertEquals("minecraft:grass_block", ev.surfaceBlock(low, 0),
            "lowland keeps its biome surface");
    }
}
