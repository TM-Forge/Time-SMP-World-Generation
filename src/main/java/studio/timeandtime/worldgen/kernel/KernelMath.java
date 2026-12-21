package studio.timeandtime.worldgen.kernel;

import java.nio.charset.StandardCharsets;

/**
 * Frozen math primitives for the Time WorldGen kernel.
 *
 * <p>Everything here is owned by twg and never delegates to Minecraft's noise
 * or density code. The same operations are implemented independently in
 * {@code tools/speceval.py}; golden fixtures guarantee both agree bit-for-bit.
 */
public final class KernelMath {
    private KernelMath() {
    }

    /** 2D gradient table (must match GRAD2 in tools/speceval.py). */
    static final double[][] GRAD2 = {
        {1.0, 0.0}, {-1.0, 0.0}, {0.0, 1.0}, {0.0, -1.0},
        {0.7071067811865476, 0.7071067811865476},
        {-0.7071067811865476, 0.7071067811865476},
        {0.7071067811865476, -0.7071067811865476},
        {-0.7071067811865476, -0.7071067811865476},
    };

    /** 3D gradient table (must match GRAD3 in tools/speceval.py). */
    static final int[][] GRAD3 = {
        {1, 1, 0}, {-1, 1, 0}, {1, -1, 0}, {-1, -1, 0},
        {1, 0, 1}, {-1, 0, 1}, {1, 0, -1}, {-1, 0, -1},
        {0, 1, 1}, {0, -1, 1}, {0, 1, -1}, {0, -1, -1},
        {1, 1, 0}, {-1, 1, 0}, {1, -1, 0}, {0, -1, -1},
    };

    /** SplitMix64 finalizer with wrapping 64-bit arithmetic. */
    public static long splitmix64(long z) {
        z += 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** FNV-1a 64-bit hash of a UTF-8 string. */
    public static long fnv1a64(String text) {
        long h = 0xCBF29CE484222325L;
        for (byte b : text.getBytes(StandardCharsets.UTF_8)) {
            h ^= (b & 0xFFL);
            h *= 0x100000001B3L;
        }
        return h;
    }

    public static double fade(double t) {
        return t * t * t * (t * (t * 6.0 - 15.0) + 10.0);
    }

    public static double lerp(double t, double a, double b) {
        return a + t * (b - a);
    }

    public static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
