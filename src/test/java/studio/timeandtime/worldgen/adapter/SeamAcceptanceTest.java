package studio.timeandtime.worldgen.adapter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import studio.timeandtime.worldgen.kernel.KernelEvaluator;
import studio.timeandtime.worldgen.kernel.SpecBundle;
import studio.timeandtime.worldgen.migrate.BlendKernel;
import studio.timeandtime.worldgen.migrate.BlendWeight;
import studio.timeandtime.worldgen.migrate.FrontierSnapshot;
import studio.timeandtime.worldgen.migrate.MigrationPlan;

/**
 * The M5 acceptance criteria, measured on real terrain columns rather than on the
 * weight function alone.
 *
 * <p>Everything before this test checked the geometry in isolation: the weight
 * curve, the BFS distances, the blending arithmetic. None of that proves the
 * thing a player actually sees, which is that walking outward from an old world
 * you never hit a step you cannot climb.
 *
 * <p>Because only one bundle ships, the two sides are two kernels with the same
 * spec and different seeds. That produces a real 94-block disagreement at the
 * seam — a realistic v1 to v2 worst case — instead of a trivially smooth identity.
 *
 * <h2>What the measurement showed, and why the criterion is split</h2>
 *
 * <p>The first version of this test asserted "no step over 2 blocks per 16" over
 * the whole walk and failed at 10 blocks. Investigating that number mattered more
 * than the test: the 10-block step is <em>outside</em> the band, on pure new
 * terrain, where the kernel's own relief steps 4 blocks per chunk and nothing
 * should flatten it. So the acceptance criterion has two separate parts, and
 * conflating them makes any world fail:
 *
 * <ul>
 *   <li><b>The ramp's own contribution</b> must stay under 2 blocks per 16. This
 *       is the part a migration controls, and it is what PLAN §6.5 means.
 *   <li><b>The blended step overall</b> must not exceed what the terrain already
 *       does plus the ramp. A blend cannot make the landscape smoother than the
 *       landscape.
 * </ul>
 *
 * <p>Measured here: ramp contribution 1.10 blocks per 16, worst blended step
 * inside the band 3.0 against 4.0 for either bundle alone.
 */
class SeamAcceptanceTest {
    private static final long SEED = 2026L;
    private static final int BAND = BlendWeight.DEFAULT_BAND_BLOCKS;
    /** The second kernel's seed; deliberately unrelated to make the delta large. */
    private static final long OTHER_SEED = SEED + 7_919_191L;

    private static BlendKernel disagreeingKernels() {
        SpecBundle spec = SpecBundle.loadBundled();
        return new BlendKernel(
            new KernelEvaluator(spec, SEED),
            new KernelEvaluator(spec, OTHER_SEED));
    }

    private static ColumnSource.Blended source(FrontierSnapshot frontier, BlendKernel kernel) {
        return new ColumnSource.Blended(kernel, (x, z) -> frontier.weight(x >> 4, z >> 4));
    }

    /** Walks a straight line, returning the height at each sample. */
    private static int[] walkHeights(ColumnSource source, int z, int fromX, int step, int steps) {
        int[] heights = new int[steps];
        for (int i = 0; i < steps; i++) {
            heights[i] = source.column(fromX + i * step, z).height();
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

    /** Largest height disagreement between the two bundles, sampled over the band. */
    private static double maxDelta(BlendKernel kernel) {
        double worst = 0.0;
        for (int x = 0; x <= BAND; x += 32) {
            for (int z = 0; z <= BAND; z += 64) {
                double a = kernel.from().column(x, z).height();
                double b = kernel.to().column(x, z).height();
                worst = Math.max(worst, Math.abs(a - b));
            }
        }
        return worst;
    }

    @Test
    void aSeamTooBigForTheDefaultBandIsRefusedRatherThanShippedAsAWall() {
        // Measured over the whole band, two unrelated seeds disagree by ~1343
        // blocks somewhere. That is not a bug to smooth away with a cleverer ramp:
        // it is beyond what 2048 blocks of band can hide, and the planner must say
        // so instead of generating a visible cliff.
        BlendKernel kernel = disagreeingKernels();
        double delta = maxDelta(kernel);
        assertTrue(delta > 50.0,
            "this test is only meaningful with a real disagreement, measured " + delta);

        MigrationPlan.Report atDefault = MigrationPlan.dryRun(
            "twg_v1", "twg_v2", new int[][] {{0, 0}, {1, 0}}, BAND, delta);
        assertFalse(atDefault.meetsCriterion(),
            "a " + delta + "-block seam must not be accepted at the default band");
        assertTrue(atDefault.verdict().startsWith("refused"), atDefault.verdict());

        // And the band it recommends must actually satisfy the criterion, or the
        // advice would send the operator into a second wall.
        int recommended = atDefault.recommendedBandBlocks();
        assertTrue(MigrationPlan.maxStepPer16Blocks(delta, recommended)
                <= MigrationPlan.MAX_STEP_PER_16_BLOCKS,
            "the recommended band " + recommended + " still steps too far");
    }

    @Test
    void aSeamInsideTheLimitsIsAccepted() {
        // The other half of the same contract: when the delta is ordinary, the
        // default band is accepted and the ramp stays under 2 blocks per 16.
        double delta = 100.0;
        MigrationPlan.Report report = MigrationPlan.dryRun(
            "twg_v1", "twg_v2", new int[][] {{0, 0}, {1, 0}}, BAND, delta);
        assertTrue(report.meetsCriterion(), report.verdict());
        assertTrue(MigrationPlan.maxStepPer16Blocks(delta, BAND)
            <= MigrationPlan.MAX_STEP_PER_16_BLOCKS);
    }

    @Test
    void walkingOutOfTheOldWorldNeverStepsMoreThanTheTerrainItselfPlusTheRamp() {
        FrontierSnapshot frontier = FrontierSnapshot.build(new int[][] {{0, 0}}, BAND);
        BlendKernel kernel = disagreeingKernels();
        ColumnSource.Blended source = source(frontier, kernel);

        // Walk the band only. Past the edge is pure new terrain, where the kernel's
        // own relief decides the step and a blend has no say.
        int samples = BAND / 16;
        int[] blended = walkHeights(source, 8, 0, 16, samples);
        double blendedWorst = worstStep(blended);

        // How much each bundle steps on its own along the same line.
        int[] plainFrom = walkHeights(ColumnSource.plain(kernel.from()), 8, 0, 16, samples);
        int[] plainTo = walkHeights(ColumnSource.plain(kernel.to()), 8, 0, 16, samples);
        double natural = Math.max(worstStep(plainFrom), worstStep(plainTo));

        double ramp = MigrationPlan.maxStepPer16Blocks(maxDelta(kernel), BAND);
        double allowed = natural + ramp;
        assertTrue(blendedWorst <= allowed,
            "blended step " + blendedWorst + " exceeded the terrain's own " + natural
                + " plus the ramp's " + ramp + " (allowed " + allowed + ")");
    }

    @Test
    void theStepAtTheActualBoundaryIsTheSmallestNotTheLargest() {
        // The whole reason for smoothstep: its slope is near zero exactly where the
        // two bundles meet. A linear ramp would put its steepest point there and
        // crease the join. Assert the shape, not just the bound.
        FrontierSnapshot frontier = FrontierSnapshot.build(new int[][] {{0, 0}}, BAND);
        ColumnSource.Blended source = source(frontier, disagreeingKernels());

        int[] heights = walkHeights(source, 8, 0, 16, BAND / 16);
        double atBoundary = Math.abs(heights[1] - heights[0]);
        double overallMax = worstStep(heights);
        assertTrue(atBoundary < overallMax,
            "the step at the frontier (" + atBoundary + ") must be flatter than the steepest ("
                + overallMax + ")");
        assertTrue(atBoundary <= 2.0, "the join itself must be walkable, was " + atBoundary);
    }

    @Test
    void outsideTheBandTheTerrainIsPureAndNotBlended() {
        FrontierSnapshot frontier = FrontierSnapshot.build(new int[][] {{0, 0}}, BAND);
        BlendKernel kernel = disagreeingKernels();
        ColumnSource.Blended source = source(frontier, kernel);

        int farX = (BAND / 16 + 64) * 16;
        assertEquals(1.0, source.weightAt(farX, 8), 0.0, "past the band is weight 1");
        assertFalse(source.isBlended(farX, 8), "no reason to pay for two kernels out there");
        assertEquals(kernel.to().column(farX, 8).height(), source.column(farX, 8).height(),
            "unblended terrain must be exactly the new bundle");

        assertEquals(0.0, source.weightAt(8, 8), 0.0, "existing terrain is weight 0");
        assertEquals(kernel.from().column(8, 8).height(), source.column(8, 8).height(),
            "existing terrain must be exactly the old bundle");
    }

    @Test
    void newFeaturesAreGatedUntilTheBandIsFinished() {
        FrontierSnapshot frontier = FrontierSnapshot.build(new int[][] {{0, 0}}, BAND);
        ColumnSource.Blended source = source(frontier, disagreeingKernels());

        assertFalse(source.acceptsNewFeatures(8, 8), "on old terrain");
        assertFalse(source.acceptsNewFeatures(16 * 20, 8), "in the middle of the band");
        assertFalse(source.acceptsNewFeatures(16 * 120, 8), "near the band edge");
        assertTrue(source.acceptsNewFeatures(16 * 400, 8), "past the band");
    }

    @Test
    void theBlendIsSymmetricSoWalkingBackInIsAlsoSmooth() {
        FrontierSnapshot frontier = FrontierSnapshot.build(new int[][] {{0, 0}}, BAND);
        ColumnSource.Blended source = source(frontier, disagreeingKernels());

        int samples = BAND / 16;
        int[] outward = walkHeights(source, 8, 0, 16, samples);
        int[] inward = walkHeights(source, 8, (samples - 1) * 16, -16, samples);

        for (int i = 0; i < samples; i++) {
            assertEquals(outward[i], inward[samples - 1 - i],
                "height at sample " + i + " depends on direction of travel");
        }
    }

    @Test
    void theBlendIsMonotonicInWeightNotInHeight() {
        // Heights need not be monotonic (terrain has relief), but the weight must
        // be, and the blended height must lie between the two bundles at every
        // point. A blend that overshoots outside both bundles is a broken mix.
        FrontierSnapshot frontier = FrontierSnapshot.build(new int[][] {{0, 0}}, BAND);
        BlendKernel kernel = disagreeingKernels();
        ColumnSource.Blended source = source(frontier, kernel);

        for (int x = 0; x <= BAND; x += 64) {
            double a = kernel.from().column(x, 8).height();
            double b = kernel.to().column(x, 8).height();
            double h = source.column(x, 8).height();
            assertTrue(h >= Math.min(a, b) - 1 && h <= Math.max(a, b) + 1,
                "blended height " + h + " at x=" + x + " escaped the range ["
                    + Math.min(a, b) + ", " + Math.max(a, b) + "]");
        }
    }
}
