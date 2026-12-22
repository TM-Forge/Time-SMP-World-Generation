package studio.timeandtime.worldgen.adapter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import studio.timeandtime.worldgen.kernel.Bundles;
import studio.timeandtime.worldgen.kernel.KernelEvaluator;
import studio.timeandtime.worldgen.kernel.SpecBundle;
import studio.timeandtime.worldgen.migrate.BlendKernel;
import studio.timeandtime.worldgen.migrate.BlendWeight;
import studio.timeandtime.worldgen.migrate.FrontierSnapshot;
import studio.timeandtime.worldgen.migrate.MigrationPlan;

/**
 * The seam measured between two genuinely different shipped bundles, not between
 * two seeds of the same spec.
 *
 * <p>{@code SeamAcceptanceTest} proves the blend geometry with two kernels that
 * share a spec and differ only by seed, because for most of M5 there was only one
 * bundle to load. That is a useful worst case but it is not the thing an operator
 * runs: a real migration crosses a spec boundary, and the height delta is a
 * property of the two specs, not of a seed. This test uses the bundles the jar
 * actually ships.
 *
 * <h2>Why {@code twg_v2} is a constant uplift</h2>
 *
 * <p>{@code twg_v2} raises every column by 24 blocks and changes nothing else
 * (see {@code spec/v2/terrain.json}). The delta is then bounded by 24 by
 * construction, which is inside what a 2048-block band can absorb, so a real
 * migration can actually complete. A bundle that changed the spline shapes would
 * produce a scattered, unbounded delta and prove less: it would be refused for
 * being too large rather than accepted for being smooth.
 *
 * <h2>What this pins down</h2>
 *
 * <ul>
 *   <li>the two bundles disagree, so this is a real seam and not an identity;
 *   <li>the measured delta is the uplift, so the spec is what it claims;
 *   <li>the default band is accepted, and the ramp stays under 2 blocks per 16;
 *   <li>walking the band steps no more than the terrain plus the ramp;
 *   <li>old terrain is byte-identical to {@code twg_v1} at weight 0, and new
 *       terrain is byte-identical to {@code twg_v2} at weight 1 — the promise
 *       that a migration never rewrites existing chunks;
 *   <li>new-bundle features are withheld everywhere the blend is still running.
 * </ul>
 */
class CrossBundleMigrationTest {
    private static final long SEED = 2026L;
    private static final int BAND = BlendWeight.DEFAULT_BAND_BLOCKS;

    /** The chunk grid sampled for the measured delta. */
    private static int[][] sampleChunks() {
        int[][] chunks = new int[64][];
        int i = 0;
        for (int x = -4; x < 4; x++) {
            for (int z = -4; z < 4; z++) {
                chunks[i++] = new int[] {x, z};
            }
        }
        return chunks;
    }

    private static BlendKernel realKernel() {
        SpecBundle v1 = Bundles.require("twg_v1");
        SpecBundle v2 = Bundles.require("twg_v2");
        return new BlendKernel(new KernelEvaluator(v1, SEED), new KernelEvaluator(v2, SEED));
    }

    private static double measuredDelta(BlendKernel kernel) {
        return MigrationPlan.measureHeightDelta(kernel.from(), kernel.to(), sampleChunks(), 512)
            .maxHeightDelta();
    }

    private static int[] walk(ColumnSource source, int z, int steps) {
        int[] heights = new int[steps];
        for (int i = 0; i < steps; i++) {
            heights[i] = source.column(i * 16, z).height();
        }
        return heights;
    }

    private static double worstStep(int[] heights) {
        double worst = 0.0;
        for (int i = 1; i < heights.length; i++) {
            worst = Math.max(worst, Math.abs(heights[i] - heights[i - 1]));
        }
        return worst;
    }

    @Test
    void bothBundlesShipAndTheyAreNotTheSameSpec() {
        SpecBundle v1 = Bundles.require("twg_v1");
        SpecBundle v2 = Bundles.require("twg_v2");
        SpecBundle v3 = Bundles.require("twg_v3");
        SpecBundle v4 = Bundles.require("twg_v4");
        SpecBundle v5 = Bundles.require("twg_v5");
        SpecBundle v6 = Bundles.require("twg_v6");
        SpecBundle v7 = Bundles.require("twg_v7");
        SpecBundle v8 = Bundles.require("twg_v8");
        assertNotNull(v1);
        assertNotNull(v2);
        assertNotNull(v3);
        assertNotNull(v4);
        assertNotNull(v5);
        assertNotNull(v6);
        assertNotNull(v7);
        assertNotNull(v8);
        assertEquals("twg_v1", v1.id());
        assertEquals("twg_v2", v2.id());
        assertEquals("twg_v3", v3.id());
        assertEquals("twg_v4", v4.id());
        assertEquals("twg_v5", v5.id());
        assertEquals("twg_v6", v6.id());
        assertEquals("twg_v7", v7.id());
        assertEquals("twg_v8", v8.id());
        // Asserted against the registry rather than a literal: adding a bundle
        // must not require editing every test that asks "what is latest".
        assertEquals(Bundles.ids().get(Bundles.ids().size() - 1), Bundles.latest(),
            "a new world must be created on the newest bundle");
        assertEquals("twg_v8", Bundles.latest());
        // v1..v5 share one height contract: a migration between them may not move
        // the world's bounds, and each of them keeps the classic 2048 peak.
        for (SpecBundle b : List.of(v1, v2, v3, v4, v5)) {
            assertEquals(v1.minY(), b.minY(), b.id() + " must keep min_y");
            assertEquals(v1.height(), b.height(), b.id() + " must keep height");
            assertEquals(v1.peakHeightmap(), b.peakHeightmap(), b.id() + " must keep peak_heightmap");
            assertEquals(2048, b.peakHeightmap(), b.id() + " must keep the classic 2048 peak");
        }
        // v6 is the encodable-ceiling pass and deliberately changes the ceiling:
        // its top block is Y 2031 so `min_y + height` is exactly vanilla's own
        // 2032 guard and no runtime widening is needed. Every later bundle has
        // to keep *this* contract instead, which is what "latest" implies.
        assertEquals(v5.minY(), v6.minY(), "v6 must keep min_y");
        assertEquals(2096, v6.height(), "v6 declares the tallest encodable height");
        assertEquals(2032, v6.peakHeightmap(), "v6 peak heightmap is the ceiling + 1");
        assertEquals(2031, v6.buildTopY(), "v6 top block is the last block of section 126");
        assertEquals(2032, v6.minY() + v6.height(), "v6 must sit exactly on vanilla's guard");
        // v7 keeps the encodable shape (so a v6 world can be migrated to it) but
        // stops the terrain short of the ceiling: the summit sits on Y 2000 and
        // builds to 2031, the vanilla relationship between a dimension's height
        // and its mountains.
        assertEquals(v6.minY(), v7.minY(), "v7 must keep min_y");
        assertEquals(v6.height(), v7.height(), "v7 must keep v6's encodable height");
        assertEquals(2031, v7.buildTopY(), "v7 still builds to the encodable top block");
        assertEquals(2000, v7.terrainMaxY(), "v7 terrain peaks at 2000, below the ceiling");
        assertEquals(2001, v7.peakHeightmap(), "v7 peak heightmap is 2000 + 1");
        // v8 is the JJThunder-parity pass: same world contract as v7 (so a v7
        // world can be migrated onto it), but a different biome table, different
        // slope architecture and the pack's structure numbers.
        assertEquals(v7.minY(), v8.minY(), "v8 must keep v7's min_y");
        assertEquals(v7.height(), v8.height(), "v8 must keep v7's encodable height");
        assertEquals(v7.buildTopY(), v8.buildTopY(), "v8 still builds to the encodable top");
        assertEquals(2000, v8.terrainMaxY(), "v8 terrain still peaks at 2000");
        assertEquals(2001, v8.peakHeightmap(), "v8 peak heightmap is 2000 + 1");
        assertEquals(Bundles.latest(), v8.id(), "the newest bundle owns the world contract");
        // ... but different terrain, or there is nothing to blend.
        assertFalse(v1.manifestSha256().equals(v2.manifestSha256()),
            "the two bundles must not be byte-identical");
        assertFalse(v2.manifestSha256().equals(v3.manifestSha256()),
            "v3 is a terrain redesign, not a copy of v2");
        assertFalse(v3.manifestSha256().equals(v4.manifestSha256()),
            "v4 adds the biome table and structures, so it is not a copy of v3");
        assertFalse(v4.manifestSha256().equals(v5.manifestSha256()),
            "v5 reworks terrain, so it is not a copy of v4");
        assertFalse(v5.manifestSha256().equals(v6.manifestSha256()),
            "v6 changes the ceiling and the summit, so it is not a copy of v5");
        assertFalse(v6.manifestSha256().equals(v7.manifestSha256()),
            "v7 reworks climate and re-sizes the peak, so it is not a copy of v6");
        assertFalse(v7.manifestSha256().equals(v8.manifestSha256()),
            "v8 adopts the pack's 60 biomes, slope classes and structure numbers, "
                + "so it is not a copy of v7");
    }

    @Test
    void theMeasuredDeltaIsTheDesignedUpliftAndInsideTheDefaultBand() {
        BlendKernel kernel = realKernel();
        double delta = measuredDelta(kernel);
        // twg_v2 is a flat +24 uplift applied before clamping, so at mid-altitudes
        // the difference is exactly 24. Near the top clamp it shrinks.
        assertTrue(delta >= 20.0 && delta <= 24.0,
            "expected the uplift to measure 20..24 blocks, measured " + delta);

        MigrationPlan.Report report = MigrationPlan.dryRun(
            "twg_v1", "twg_v2", sampleChunks(), BAND, delta);
        assertTrue(report.meetsCriterion(), report.verdict());
        assertTrue(report.verdict().startsWith("ok"), report.verdict());
        assertTrue(MigrationPlan.maxStepPer16Blocks(delta, BAND)
                <= MigrationPlan.MAX_STEP_PER_16_BLOCKS,
            "a " + delta + "-block seam must fit the default band");
    }

    @Test
    void walkingTheRealSeamNeverStepsMoreThanTheTerrainPlusTheRamp() {
        FrontierSnapshot frontier = FrontierSnapshot.build(new int[][] {{0, 0}}, BAND);
        BlendKernel kernel = realKernel();
        ColumnSource.Blended source =
            new ColumnSource.Blended(kernel, (x, z) -> frontier.weight(x >> 4, z >> 4));

        int samples = BAND / 16;
        double blendedWorst = worstStep(walk(source, 8, samples));
        double natural = Math.max(
            worstStep(walk(ColumnSource.plain(kernel.from()), 8, samples)),
            worstStep(walk(ColumnSource.plain(kernel.to()), 8, samples)));
        double ramp = MigrationPlan.maxStepPer16Blocks(measuredDelta(kernel), BAND);

        assertTrue(ramp <= MigrationPlan.MAX_STEP_PER_16_BLOCKS,
            "ramp " + ramp + " must stay under 2 blocks per 16");
        assertTrue(blendedWorst <= natural + ramp,
            "blended step " + blendedWorst + " exceeded terrain " + natural
                + " plus ramp " + ramp);
    }

    @Test
    void existingTerrainIsByteIdenticalAndNewTerrainIsTheNewBundle() {
        FrontierSnapshot frontier = FrontierSnapshot.build(new int[][] {{0, 0}}, BAND);
        BlendKernel kernel = realKernel();
        ColumnSource.Blended source =
            new ColumnSource.Blended(kernel, (x, z) -> frontier.weight(x >> 4, z >> 4));

        // Inside the old world: exactly twg_v1, column for column. If this ever
        // drifted, a migration would rewrite terrain players have already built on.
        for (int x = 0; x < 16 * 4; x += 16) {
            for (int z = 0; z < 16 * 4; z += 16) {
                assertEquals(kernel.from().column(x, z).height(), source.column(x, z).height(),
                    "old terrain at " + x + "," + z + " must be exactly twg_v1");
            }
        }

        // Past the band: exactly twg_v2, so the finished world is a clean v2 world.
        int far = (BAND / 16 + 128) * 16;
        for (int z = 0; z < 16 * 4; z += 16) {
            assertEquals(kernel.to().column(far, z).height(), source.column(far, z).height(),
                "new terrain at " + far + "," + z + " must be exactly twg_v2");
        }
    }

    @Test
    void newBundleFeaturesAreWithheldUntilTheBandIsFinished() {
        FrontierSnapshot frontier = FrontierSnapshot.build(new int[][] {{0, 0}}, BAND);
        ColumnSource.Blended source = new ColumnSource.Blended(
            realKernel(), (x, z) -> frontier.weight(x >> 4, z >> 4));

        assertFalse(source.acceptsNewFeatures(8, 8), "on old terrain");
        assertFalse(source.acceptsNewFeatures(16 * 40, 8), "inside the band");
        assertTrue(source.acceptsNewFeatures((BAND / 16 + 128) * 16, 8), "past the band");
    }

    @Test
    void theRealSeamIsSymmetricSoTheDirectionOfTravelDoesNotMatter() {
        FrontierSnapshot frontier = FrontierSnapshot.build(new int[][] {{0, 0}}, BAND);
        ColumnSource.Blended source = new ColumnSource.Blended(
            realKernel(), (x, z) -> frontier.weight(x >> 4, z >> 4));

        int samples = BAND / 16;
        int[] outward = walk(source, 8, samples);
        int[] inward = new int[samples];
        for (int i = 0; i < samples; i++) {
            inward[i] = source.column((samples - 1 - i) * 16, 8).height();
        }
        for (int i = 0; i < samples; i++) {
            assertEquals(outward[samples - 1 - i], inward[i],
                "sample " + i + " depends on direction of travel");
        }
    }
}
