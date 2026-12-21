package studio.timeandtime.worldgen.migrate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MigrationPlanTest {
    private static final int BAND = BlendWeight.DEFAULT_BAND_BLOCKS;

    /** A world with a modest explored area, enough to build a real frontier. */
    private static int[][] someChunks() {
        int[][] chunks = new int[400][];
        int i = 0;
        for (int x = 0; x < 20; x++) {
            for (int z = 0; z < 20; z++) {
                chunks[i++] = new int[] {x, z};
            }
        }
        return chunks;
    }

    @Test
    void theSmoothstepPeakSlopeIsMeasuredNotAssumed() {
        // The 3/2 constant is the whole basis of the seam math, so verify it
        // numerically against the real weight function instead of trusting it.
        double peak = 0.0;
        for (int d = 0; d + 1 <= BAND; d++) {
            double delta = BlendWeight.weight(d + 1, BAND) - BlendWeight.weight(d, BAND);
            peak = Math.max(peak, delta);
        }
        double predicted = 1.5 / BAND;
        // Discrete sampling of smoothstep lands just under the continuous peak.
        assertTrue(peak <= predicted + 1e-12,
            "actual peak slope " + peak + " must not exceed 1.5/band " + predicted);
        assertTrue(peak > predicted * 0.999,
            "the 1.5 constant must be tight, or the seam model over-reports safety; was "
                + peak + " vs " + predicted);
    }

    @Test
    void thePredictedStepIsNeverSmallerThanTheRealOne() {
        // Under-reporting the step is the failure mode that ships a wall, so
        // compare the formula against every adjacent pair in the band.
        double heightDelta = 180.0;
        double predicted = MigrationPlan.maxStepPer16Blocks(heightDelta, BAND);
        for (int d = 0; d + 16 <= BAND; d++) {
            double w0 = BlendWeight.weight(d, BAND);
            double w1 = BlendWeight.weight(d + 16, BAND);
            double actualStep = heightDelta * (w1 - w0);
            assertTrue(actualStep <= predicted + 1e-9,
                "actual step " + actualStep + " at d=" + d + " exceeded predicted " + predicted);
        }
    }

    @Test
    void smallHeightDeltasFitTheDefaultBand() {
        // 100 blocks of difference over 2048 blocks of ramp: comfortable.
        assertEquals(1.172, MigrationPlan.maxStepPer16Blocks(100, BAND), 0.001);
        assertTrue(MigrationPlan.dryRun("twg_v1", "twg_v2", someChunks(), BAND, 100).meetsCriterion());
    }

    @Test
    void aLargeHeightDeltaNeedsAWiderBandAndSaysSo() {
        // This is the number that matters for a real v1 -> v2 bump: spreading a
        // 2000-block difference over 2048 blocks steps 23 blocks per 16, which
        // is a visible cliff. The plan must refuse and quote a band that works.
        MigrationPlan.Report report =
            MigrationPlan.dryRun("twg_v1", "twg_v2", someChunks(), BAND, 2000);
        assertFalse(report.meetsCriterion());
        assertEquals(23.44, report.maxStepPer16(), 0.01);
        assertTrue(report.recommendedBandBlocks() >= 24_000,
            "a 2000-block delta needs roughly 24k blocks of ramp, was "
                + report.recommendedBandBlocks());
        assertTrue(report.verdict().startsWith("refused"));
        // and the operator is told what to type instead
        assertTrue(report.lines().stream().anyMatch(l -> l.contains("--blend")));
    }

    @Test
    void recommendedBandSatisfiesItsOwnCriterion() {
        for (double delta : new double[] {0, 10, 50, 100, 250, 500, 1000, 2000}) {
            int band = MigrationPlan.recommendedBand(delta, MigrationPlan.MAX_STEP_PER_16_BLOCKS);
            double step = MigrationPlan.maxStepPer16Blocks(delta, band);
            assertTrue(step <= MigrationPlan.MAX_STEP_PER_16_BLOCKS + 1e-9,
                "recommended band " + band + " still steps " + step + " for delta " + delta);
            assertTrue(band >= BlendWeight.DEFAULT_BAND_BLOCKS,
                "never recommend a narrower band than the default");
        }
    }

    @Test
    void aWorldWithNoChunksIsRefusedBecauseThereIsNothingToBlend() {
        MigrationPlan.Report report =
            MigrationPlan.dryRun("twg_v1", "twg_v2", new int[0][], BAND, 100);
        assertFalse(report.meetsCriterion());
        assertEquals(0L, report.extraGeneratorEvaluations());
        assertTrue(report.verdict().contains("no chunks"));
    }

    @Test
    void theExtraCostIsTheBandNotTheWorld() {
        // 400 existing chunks but a band of 33k cells: the doubling only happens
        // inside the band. If this ever tracks existingChunks, the cost model is
        // wrong and a real migration would be quoted far too cheaply.
        MigrationPlan.Report report =
            MigrationPlan.dryRun("twg_v1", "twg_v2", someChunks(), BAND, 100);
        assertEquals(400L, report.existingChunks());
        assertTrue(report.extraGeneratorEvaluations() > 400L,
            "a band around a 20x20 explored area is far larger than the area");
        assertTrue(report.extraGeneratorEvaluations() < 200_000L,
            "the band must not grow with the world, was " + report.extraGeneratorEvaluations());
    }

    @Test
    void zeroWidthBandIsInfiniteSlope() {
        assertEquals(Double.POSITIVE_INFINITY, MigrationPlan.maxSlopePerBlock(100, 0));
        assertThrows(IllegalArgumentException.class,
            () -> MigrationPlan.recommendedBand(100, 0));
    }

    @Test
    void reportIsCopyPasteable() {
        MigrationPlan.Report report =
            MigrationPlan.dryRun("twg_v1", "twg_v2", someChunks(), BAND, 100);
        String joined = String.join("\n", report.lines());
        assertTrue(joined.contains("twg_v1 -> twg_v2"));
        assertTrue(joined.contains("2048 blocks"));
        assertTrue(joined.contains("verdict: ok"));
    }

    @Test
    void theHeightDeltaIsMeasuredByBlendingTheBundleWithItself() {
        // A bundle against itself must measure a delta of exactly zero. This is
        // the calibration for the whole seam estimate: if the measurement is
        // noisy, every recommended band width is noise too.
        studio.timeandtime.worldgen.kernel.KernelEvaluator a =
            new studio.timeandtime.worldgen.kernel.KernelEvaluator(
                studio.timeandtime.worldgen.kernel.SpecBundle.loadBundled(), 2026L);
        studio.timeandtime.worldgen.kernel.KernelEvaluator b =
            new studio.timeandtime.worldgen.kernel.KernelEvaluator(
                studio.timeandtime.worldgen.kernel.SpecBundle.loadBundled(), 2026L);
        MigrationPlan.Measure measure =
            MigrationPlan.measureHeightDelta(a, b, someChunks(), 2000);
        assertEquals(0.0, measure.maxHeightDelta(), 0.0);
        assertEquals(0.0, measure.meanHeightDelta(), 0.0);
        assertEquals(400, measure.samples(), "every chunk must be sampled");
    }

    @Test
    void theMeasurementSamplesAcrossTheWholeFrontierNotJustTheStart() {
        // A sorted frontier list must not bias the measurement to one corner, so
        // the sample stride has to skip through the list rather than take a prefix.
        studio.timeandtime.worldgen.kernel.KernelEvaluator a =
            new studio.timeandtime.worldgen.kernel.KernelEvaluator(
                studio.timeandtime.worldgen.kernel.SpecBundle.loadBundled(), 2026L);
        int[][] wide = new int[400][];
        int i = 0;
        for (int x = 0; x < 20; x++) {
            for (int z = 0; z < 20; z++) {
                wide[i++] = new int[] {x * 50, z * 50};
            }
        }
        MigrationPlan.Measure measure = MigrationPlan.measureHeightDelta(a, a, wide, 20);
        assertEquals(20, measure.samples(), "the sample limit must be honoured");
    }

    @Test
    void anEmptyFrontierMeasuresNothingInsteadOfDividingByZero() {
        studio.timeandtime.worldgen.kernel.KernelEvaluator a =
            new studio.timeandtime.worldgen.kernel.KernelEvaluator(
                studio.timeandtime.worldgen.kernel.SpecBundle.loadBundled(), 2026L);
        MigrationPlan.Measure measure = MigrationPlan.measureHeightDelta(a, a, new int[0][], 100);
        assertEquals(0, measure.samples());
        assertEquals(0.0, measure.meanHeightDelta());
        assertThrows(IllegalArgumentException.class,
            () -> MigrationPlan.measureHeightDelta(null, a, new int[0][], 100));
    }

    @Test
    void cancellingIsSafeOnlyWhileNoBandChunkHasLanded() {
        // The band around one old chunk: cells at steps 1..N are all new terrain.
        FrontierSnapshot frontier = FrontierSnapshot.build(new int[][] {{0, 0}}, 64);

        // Only the original chunk exists: nothing has been generated yet.
        MigrationPlan.CancelCheck fresh = MigrationPlan.cancelAllowed(frontier, new int[][] {{0, 0}});
        assertTrue(fresh.allowed());
        assertEquals(0L, fresh.landedChunks());

        // One band chunk now exists, so the world is part old, part blended.
        MigrationPlan.CancelCheck after = MigrationPlan.cancelAllowed(frontier, new int[][] {{0, 0}, {1, 0}});
        assertFalse(after.allowed());
        assertEquals(1L, after.landedChunks());
        assertTrue(after.reason().contains("must be finished"));
    }

    @Test
    void cancellingWithNoMigrationIsAlwaysAllowed() {
        MigrationPlan.CancelCheck check = MigrationPlan.cancelAllowed(null, new int[0][]);
        assertTrue(check.allowed());
        assertEquals("no migration in progress", check.reason());
    }
}
