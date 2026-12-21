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

    /**
     * Measures how far apart two bundles are, by sampling the columns that
     * actually exist rather than trusting a hand-written constant.
     *
     * <p>The worst-case height difference is what decides the band width, and it
     * is not known in advance: a bundle that only changes biomes moves nothing,
     * while one that raises the sea changes hundreds of blocks. Sampling the
     * existing chunks measures the delta where it matters, at the seam.
     *
     * @param sampleChunks chunk coordinates to sample, normally the existing ones
     * @return the largest absolute height difference found, and where it was
     */
    public static Measure measureHeightDelta(studio.timeandtime.worldgen.kernel.KernelEvaluator from,
                                             studio.timeandtime.worldgen.kernel.KernelEvaluator to,
                                             int[][] sampleChunks, int maxSamples) {
        if (from == null || to == null) {
            throw new IllegalArgumentException("measuring a delta needs both bundles");
        }
        double worst = 0.0;
        int atX = 0;
        int atZ = 0;
        double sum = 0.0;
        int count = 0;
        int limit = sampleChunks == null ? 0 : sampleChunks.length;
        // Spread the samples across the list instead of taking the first N, so a
        // sorted frontier does not bias the measurement toward one corner.
        int stride = limit <= maxSamples ? 1 : Math.max(1, limit / maxSamples);
        for (int i = 0; i < limit; i += stride) {
            int[] chunk = sampleChunks[i];
            int x = chunk[0] * 16 + 8;
            int z = chunk[1] * 16 + 8;
            double a = from.column(x, z).height();
            double b = to.column(x, z).height();
            double delta = Math.abs(a - b);
            sum += delta;
            count++;
            if (delta > worst) {
                worst = delta;
                atX = x;
                atZ = z;
            }
            if (count >= maxSamples) {
                break;
            }
        }
        return new Measure(worst, count == 0 ? 0.0 : sum / count, count, atX, atZ);
    }

    /** The measured distance between two bundles. */
    public record Measure(double maxHeightDelta, double meanHeightDelta, int samples,
                          int worstAtX, int worstAtZ) {
    }

    /**
     * Whether a migration can still be cancelled.
     *
     * <p>Cancelling is only safe while the band is untouched. Once a single band
     * chunk has been generated by the blended generator, the world is part new
     * and part blended, and there is no longer any consistent state to fall back
     * to: the only honest continuation is forward.
     */
    public static CancelCheck cancelAllowed(FrontierSnapshot frontier, int[][] presentChunks) {
        if (frontier == null) {
            return new CancelCheck(true, 0L, "no migration in progress");
        }
        java.util.Set<Long> present = new java.util.HashSet<>();
        if (presentChunks != null) {
            for (int[] chunk : presentChunks) {
                present.add(FrontierSnapshot.key(chunk[0], chunk[1]));
            }
        }
        long landed = 0L;
        for (FrontierSnapshot.Cell cell : frontier.cells()) {
            // Steps > 0 means this chunk was not part of the original world, so
            // if it exists now the blended generator produced it.
            if (cell.steps() > 0
                && present.contains(FrontierSnapshot.key(cell.chunkX(), cell.chunkZ()))) {
                landed++;
            }
        }
        if (landed == 0L) {
            return new CancelCheck(true, 0L, "the band is untouched, safe to cancel");
        }
        return new CancelCheck(false, landed,
            landed + " band chunk(s) already generated by the blended generator;"
                + " the world is part old, part blended, and must be finished, not cancelled");
    }

    /** Result of asking whether a migration may be cancelled. */
    public record CancelCheck(boolean allowed, long landedChunks, String reason) {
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
