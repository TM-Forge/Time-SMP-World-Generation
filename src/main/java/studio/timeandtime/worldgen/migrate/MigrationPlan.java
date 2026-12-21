package studio.timeandtime.worldgen.migrate;

import java.util.ArrayList;
import java.util.List;

/**
 * What a bundle migration would actually cost, computed before anything is
 * written. This is the {@code /twg migrate --dry-run} brain.
 *
 * <p>Two numbers decide whether a migration is safe:
 *
 * <ul>
 *   <li><b>How many chunks get two generators.</b> Only the band does, so the
 *       extra cost is the band size, not the world size.
 *   <li><b>How steep the seam is.</b> Spreading a height difference over a fixed
 *       band gives a maximum slope, and the acceptance criterion is
 *       {@code ΔY ≤ 2 blocks per 16 blocks}. That slope, not the band width, is
 *       the real constraint: a big enough difference between the two bundles
 *       cannot be blended smoothly at 2048 blocks and needs a wider band.
 * </ul>
 *
 * <p>Pure math, no Minecraft types: the operator sees the same numbers the
 * server will act on, and a test can assert them.
 */
public final class MigrationPlan {
    /** PLAN §6.5 acceptance: the seam may never step more than this. */
    public static final double MAX_STEP_PER_16_BLOCKS = 2.0;

    /** Peak slope of smoothstep, which is why the ramp is gentler than linear. */
    private static final double SMOOTHSTEP_PEAK_SLOPE = 1.5;

    private MigrationPlan() {
    }

    /**
     * Maximum height change between two adjacent columns once blended.
     *
     * <p>The blended height is {@code h1*(1-w) + h2*w}, so the slope is
     * {@code Δheight * dw/ddistance}. Smoothstep peaks at 3/2 of its average
     * slope, giving {@code 1.5 * Δheight / band}.
     */
    public static double maxSlopePerBlock(double heightDelta, int bandBlocks) {
        if (bandBlocks <= 0) {
            // No band: the two bundles meet at a hard edge.
            return Double.POSITIVE_INFINITY;
        }
        return SMOOTHSTEP_PEAK_SLOPE * Math.abs(heightDelta) / bandBlocks;
    }

    /** Height change across a 16-block span, the unit the criterion uses. */
    public static double maxStepPer16Blocks(double heightDelta, int bandBlocks) {
        return maxSlopePerBlock(heightDelta, bandBlocks) * 16.0;
    }

    /**
     * Narrowest band that keeps a given height difference inside the criterion.
     *
     * @param heightDelta     expected difference between the two bundles
     * @param maxStepPer16    allowed step, normally {@link #MAX_STEP_PER_16_BLOCKS}
     * @return band width in blocks, never below the default
     */
    public static int recommendedBand(double heightDelta, double maxStepPer16) {
        if (maxStepPer16 <= 0.0) {
            throw new IllegalArgumentException("maxStepPer16 must be positive");
        }
        double needed = SMOOTHSTEP_PEAK_SLOPE * Math.abs(heightDelta) * 16.0 / maxStepPer16;
        return Math.max(BlendWeight.DEFAULT_BAND_BLOCKS, (int) Math.ceil(needed));
    }

    /** Result of a dry run. */
    public record Report(
        String fromBundle,
        String toBundle,
        int bandBlocks,
        int bandChunks,
        long existingChunks,
        long extraGeneratorEvaluations,
        double heightDelta,
        double maxStepPer16,
        boolean meetsCriterion,
        int recommendedBandBlocks,
        String verdict
    ) {
        /** Human-readable multi-line summary for the command output. */
        public List<String> lines() {
            List<String> out = new ArrayList<>();
            out.add("migration dry-run: " + fromBundle + " -> " + toBundle);
            out.add("band: " + bandBlocks + " blocks (" + bandChunks + " chunks)");
            out.add("existing chunks to snapshot: " + existingChunks);
            out.add("extra generator evaluations: " + extraGeneratorEvaluations
                + " (only band chunks run two generators)");
            out.add(String.format(java.util.Locale.ROOT,
                "seam: height delta %.1f blocks -> max %.2f blocks per 16 blocks (limit %.1f)",
                heightDelta, maxStepPer16, MAX_STEP_PER_16_BLOCKS));
            out.add("verdict: " + verdict);
            if (!meetsCriterion) {
                out.add("recommended band: " + recommendedBandBlocks + " blocks"
                    + " (use /twg migrate " + toBundle + " --blend " + recommendedBandBlocks + ")");
            }
            return out;
        }
    }

    /**
     * Plans a migration of a world that already has chunks.
     *
     * @param existingChunks chunks that exist before the swap
     * @param bandBlocks     requested band width
     * @param heightDelta    expected height difference between the bundles
     */
    public static Report dryRun(String fromBundle, String toBundle, int[][] existingChunks,
                                int bandBlocks, double heightDelta) {
        FrontierSnapshot frontier = FrontierSnapshot.build(existingChunks, bandBlocks);
        long existing = existingChunks == null ? 0 : existingChunks.length;
        long extra = frontier == null ? 0L : frontier.interiorBandChunks();

        double step = maxStepPer16Blocks(heightDelta, bandBlocks);
        boolean meets = step <= MAX_STEP_PER_16_BLOCKS;
        int recommended = recommendedBand(heightDelta, MAX_STEP_PER_16_BLOCKS);

        String verdict;
        if (existing == 0) {
            verdict = "refused: the world has no chunks, so there is nothing to blend"
                + " (a new world should just be created on " + toBundle + " directly)";
        } else if (!meets) {
            verdict = "refused: the seam would step " + String.format(java.util.Locale.ROOT, "%.2f", step)
                + " blocks per 16 blocks, above the limit of " + MAX_STEP_PER_16_BLOCKS;
        } else {
            verdict = "ok: the seam stays within the limit at this band width";
        }

        return new Report(fromBundle, toBundle, bandBlocks, bandBlocks / 16, existing, extra,
            heightDelta, step, meets && existing > 0, recommended, verdict);
    }
}
