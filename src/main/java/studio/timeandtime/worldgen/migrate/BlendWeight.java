package studio.timeandtime.worldgen.migrate;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure geometry for the blend band a bundle migration creates.
 *
 * <p>When a world moves from {@code twg_v1} to a future {@code twg_v2}, the new
 * generator must not meet the old one at a hard edge. {@link BlendWeight} turns
 * a distance-to-old-terrain into a smooth 0..1 weight, and {@link FrontierSnapshot}
 * records which chunks already exist so that distance is well defined and the
 * result is reproducible after a crash.
 *
 * <p>Distance is measured to the <em>nearest existing chunk</em>, i.e. a
 * multi-source BFS over the frontier bitmap, limited to the blend band. Only
 * chunks inside the band ever evaluate two generators; everything beyond it is
 * pure new-bundle terrain.
 *
 * <p>Kept free of Minecraft types so the migration contract can be unit tested
 * without a server.
 */
public final class BlendWeight {
    /** Default band width, chosen in PLAN §6.5 (128 chunks). */
    public static final int DEFAULT_BAND_BLOCKS = 2048;

    private BlendWeight() {
    }

    /**
     * Smoothstep weight for a distance in blocks.
     *
     * <p>{@code w = 0} exactly at the old terrain, rising to {@code w = 1} at
     * {@code bandBlocks}. Smoothstep (rather than linear) is what keeps the
     * height derivative continuous at both ends, which is why there is no
     * visible wall at the seam.
     *
     * @param distanceBlocks distance to the nearest existing chunk
     * @param bandBlocks     band width; must be positive
     * @return weight in {@code [0, 1]}, clamped outside the band
     */
    public static double weight(double distanceBlocks, int bandBlocks) {
        if (bandBlocks <= 0) {
            // A zero-width band means "no blend": anything past the frontier is
            // fully the new bundle.
            return distanceBlocks <= 0.0 ? 0.0 : 1.0;
        }
        double t = distanceBlocks / bandBlocks;
        if (t <= 0.0) {
            return 0.0;
        }
        if (t >= 1.0) {
            return 1.0;
        }
        return t * t * (3.0 - 2.0 * t);
    }

    /** True when a chunk at this distance needs both generators evaluated. */
    public static boolean needsBlend(double distanceBlocks, int bandBlocks) {
        return distanceBlocks < bandBlocks;
    }

    /**
     * Interpolates a vertical value between the old and new generator.
     * Used for column height and density slots alike, so the seam arithmetic
     * lives in one place.
     */
    public static double mix(double oldValue, double newValue, double weight) {
        double w = clamp01(weight);
        return oldValue * (1.0 - w) + newValue * w;
    }

    /** Interpolates an integer block height, keeping the result in range. */
    public static int mixHeight(int oldHeight, int newHeight, double weight) {
        return (int) Math.round(mix(oldHeight, newHeight, weight));
    }

    /**
     * Structures that belong to the new bundle may only generate at full weight,
     * otherwise a single feature could straddle the seam and be cut in half.
     */
    public static boolean acceptsNewStructures(double weight) {
        return clamp01(weight) >= 1.0;
    }

    private static double clamp01(double value) {
        if (value <= 0.0) {
            return 0.0;
        }
        if (value >= 1.0) {
            return 1.0;
        }
        return value;
    }
}
