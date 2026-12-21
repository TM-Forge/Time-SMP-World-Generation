package studio.timeandtime.worldgen.pregen;

/**
 * Decodes the {@code WORLD_SURFACE} heightmap out of a saved chunk and answers
 * the one question {@code /twg peakcheck} exists for: does the terrain on disk
 * actually reach the pinned peak, and does anything poke above the ceiling?
 *
 * <p>Heightmaps are stored as packed longs with
 * {@code bits = ceil(log2(height + 1))} bits per entry, 256 entries in
 * z-major order. Kept free of Minecraft types so it is unit-testable; the
 * caller only has to hand over the raw long array from the chunk NBT.
 */
public final class PeakScanner {
    /** Heightmap values are offsets from the world's minimum Y. */
    public static final int MIN_Y = -64;
    /**
     * Total height of the newest world shape: {@code min_y -64 + 2096}. A packed
     * heightmap stores {@code ceil(log2(height + 1))} bits per entry, and both
     * 2032 and 2112 round up to the same 12 bits, so this value only has to
     * describe a world at least as tall as the one being read.
     */
    public static final int HEIGHT = 2096;

    /**
     * Peak heightmap of the newest bundle ({@code terrain_max_y 2031 + 1}), used
     * only when a caller has no pinned value to compare against.
     */
    public static final int PEAK_HEIGHTMAP = 2032;

    private PeakScanner() {
    }

    /** Bits per packed heightmap entry for a world of this total height. */
    public static int bitsPerEntry(int height) {
        int bits = 1;
        while ((1L << bits) < (long) height + 1L) {
            bits++;
        }
        return bits;
    }

    /**
     * Unpacks a heightmap into 256 absolute block Y values.
     *
     * @return the decoded values, or {@code null} when the array is too short to
     *         hold a full heightmap (a truncated or alien chunk is simply skipped)
     */
    public static int[] decode(long[] packed, int bits, int height) {
        if (packed == null || bits <= 0 || bits > 32) {
            return null;
        }
        int perLong = 64 / bits;
        int needed = (256 + perLong - 1) / perLong;
        if (packed.length < needed) {
            return null;
        }
        long mask = (1L << bits) - 1L;
        int[] out = new int[256];
        for (int index = 0; index < 256; index++) {
            int slot = index / perLong;
            int shift = (index % perLong) * bits;
            out[index] = (int) ((packed[slot] >>> shift) & mask);
        }
        // heightmaps store the first free Y; the top solid block is one lower
        for (int index = 0; index < out.length; index++) {
            out[index] += MIN_Y;
        }
        return out;
    }

    /** Convenience overload using this world's fixed height. */
    public static int[] decode(long[] packed) {
        return decode(packed, bitsPerEntry(HEIGHT), HEIGHT);
    }

    /** Highest heightmap value seen, i.e. the top solid block Y plus one. */
    public static int peakWorldSurface(long[] packed) {
        int[] values = decode(packed);
        if (values == null) {
            return Integer.MIN_VALUE;
        }
        int peak = Integer.MIN_VALUE;
        for (int value : values) {
            if (value > peak) {
                peak = value;
            }
        }
        return peak;
    }
}
