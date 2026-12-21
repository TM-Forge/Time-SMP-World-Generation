package studio.timeandtime.worldgen.pregen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PeakScannerTest {
    @Test
    void bitsPerEntryMatchesTheWorldHeight() {
        // height 2112 + 1 = 2113 needs 12 bits
        assertEquals(12, PeakScanner.bitsPerEntry(2112));
        // vanilla 384 + 1 = 385 needs 9 bits
        assertEquals(9, PeakScanner.bitsPerEntry(384));
        // height 16 is the codec minimum
        assertEquals(5, PeakScanner.bitsPerEntry(16));
    }

    @Test
    void decodeRoundTripsAHandPackedHeightmap() {
        int bits = PeakScanner.bitsPerEntry(PeakScanner.HEIGHT);
        int perLong = 64 / bits;
        long[] packed = new long[(256 + perLong - 1) / perLong];
        // (x, z) -> absolute Y; store as heightmap offsets from MIN_Y
        int[][] expected = new int[16][16];
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int absolute = 70 + ((x * 31 + z * 17) % 900);
                expected[x][z] = absolute;
                int index = x + z * 16;
                int slot = index / perLong;
                int shift = (index % perLong) * bits;
                packed[slot] |= ((long) (absolute - PeakScanner.MIN_Y)) << shift;
            }
        }
        int[] decoded = PeakScanner.decode(packed);
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                assertEquals(expected[x][z], decoded[x + z * 16], "column " + x + "," + z);
            }
        }
    }

    @Test
    void peakIsTheTallestColumn() {
        int bits = PeakScanner.bitsPerEntry(PeakScanner.HEIGHT);
        int perLong = 64 / bits;
        long[] packed = new long[(256 + perLong - 1) / perLong];
        // the documented peak column reaches Y 2048
        int at2048 = 2048 - PeakScanner.MIN_Y;
        int index = 3 + 5 * 16;
        packed[index / perLong] |= ((long) at2048) << ((index % perLong) * bits);
        assertEquals(2048, PeakScanner.peakWorldSurface(packed));
    }

    @Test
    void truncatedOrEmptyArraysAreRejected() {
        assertNull(PeakScanner.decode(null));
        assertNull(PeakScanner.decode(new long[0]));
        assertNull(PeakScanner.decode(new long[1])); // far too short for 256 entries
        assertEquals(Integer.MIN_VALUE, PeakScanner.peakWorldSurface(null));
    }

    @Test
    void peakSurvivesTheHighestAddressableValue() {
        // Y 2047 is the top block, so the heightmap value is 2048; make sure the
        // 12-bit packing and the +MIN_Y shift agree there exactly
        int bits = PeakScanner.bitsPerEntry(PeakScanner.HEIGHT);
        int perLong = 64 / bits;
        long[] packed = new long[(256 + perLong - 1) / perLong];
        for (int index = 0; index < 256; index++) {
            packed[index / perLong] |= ((long) (2048 - PeakScanner.MIN_Y)) << ((index % perLong) * bits);
        }
        int[] decoded = PeakScanner.decode(packed);
        for (int value : decoded) {
            assertEquals(2048, value);
            assertTrue(value - 1 <= 2047, "top solid block must stay at or below Y 2047");
        }
    }
}
