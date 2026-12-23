package studio.timeandtime.worldgen.pregen;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/**
 * Heightmap decode (O6): a 640-tall world packs {@code ceil(log2(641)) = 10}
 * bits per entry, 6 values per long, values stored as offsets from
 * {@code min_y -128}. The round trip must match Minecraft's
 * {@code SimpleBitStorage} layout exactly — verified against real 26.3 chunk
 * NBT during the M4 port.
 */
class PeakScannerTest {
    @Test
    void bitsPerEntryIsTenForTheContractHeight() {
        assertEquals(10, PeakScanner.bitsPerEntry(640));
        // boundary sanity: 512 needs 10 too (512+1 > 512), 511 needs 9
        assertEquals(10, PeakScanner.bitsPerEntry(512));
        assertEquals(9, PeakScanner.bitsPerEntry(511));
        assertEquals(12, PeakScanner.bitsPerEntry(2096), "old v8 world shape");
    }

    @Test
    void roundTripThroughSimpleBitStorageLayout() {
        int bits = PeakScanner.bitsPerEntry(PeakScanner.HEIGHT);
        int[] absolute = new int[256];
        for (int i = 0; i < absolute.length; i++) {
            // spread across the whole contract world, bottom to top
            absolute[i] = PeakScanner.MIN_Y + (i * (PeakScanner.HEIGHT - 1) / 255);
        }
        long[] packed = pack(absolute, bits, PeakScanner.MIN_Y);
        assertArrayEquals(absolute, PeakScanner.decode(packed, bits, PeakScanner.HEIGHT));
    }

    @Test
    void peakWorldSurfaceIsTheMaximumFirstFreeY() {
        int bits = PeakScanner.bitsPerEntry(PeakScanner.HEIGHT);
        int[] absolute = new int[256];
        for (int i = 0; i < absolute.length; i++) {
            absolute[i] = 60;
        }
        absolute[42] = 511;
        long[] packed = pack(absolute, bits, PeakScanner.MIN_Y);
        assertEquals(511, PeakScanner.peakWorldSurface(packed));
    }

    @Test
    void truncatedArrayIsSkippedNotMisread() {
        assertNull(PeakScanner.decode(new long[1], 10, PeakScanner.HEIGHT),
            "a too-short long array must be rejected, not decoded as garbage");
        assertNull(PeakScanner.decode(null, 10, PeakScanner.HEIGHT));
        assertNull(PeakScanner.decode(new long[64], 0, PeakScanner.HEIGHT));
    }

    /** Packs absolute Y values the way Minecraft's SimpleBitStorage does. */
    private static long[] pack(int[] absolute, int bits, int minY) {
        int perLong = 64 / bits;
        long[] out = new long[(256 + perLong - 1) / perLong];
        long mask = (1L << bits) - 1L;
        for (int i = 0; i < absolute.length; i++) {
            long stored = (absolute[i] - minY) & mask;
            int slot = i / perLong;
            int shift = (i % perLong) * bits;
            out[slot] |= stored << shift;
        }
        return out;
    }
}
