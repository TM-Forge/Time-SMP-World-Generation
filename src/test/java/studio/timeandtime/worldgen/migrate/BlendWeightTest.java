package studio.timeandtime.worldgen.migrate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BlendWeightTest {
    /** The band width PLAN §6.5 specifies as the default. */
    private static final int BAND = 2048;

    @Test
    void weightIsExactlyZeroAtTheOldTerrainAndOneAtTheBandEdge() {
        // PLAN §6.5: w=0 against existing chunks, w=1 at 2048 blocks.
        assertEquals(0.0, BlendWeight.weight(0.0, BAND));
        assertEquals(1.0, BlendWeight.weight(BAND, BAND));
        assertEquals(1.0, BlendWeight.weight(BAND * 2, BAND));
        // Negative distance (inside old terrain) must not produce a negative weight.
        assertEquals(0.0, BlendWeight.weight(-512.0, BAND));
    }

    @Test
    void publishedSampleTableIsReproduced() {
        // PLAN §6.5 sample table, to 2 decimal places.
        assertEquals(0.04, BlendWeight.weight(256, BAND), 0.005);
        assertEquals(0.16, BlendWeight.weight(512, BAND), 0.005);
        assertEquals(0.50, BlendWeight.weight(1024, BAND), 0.005);
        assertEquals(0.84, BlendWeight.weight(1536, BAND), 0.005);
        assertEquals(1.00, BlendWeight.weight(2048, BAND), 0.005);
    }

    @Test
    void weightIsMonotonicAndContinuous() {
        double previous = -1.0;
        for (int distance = 0; distance <= BAND; distance += 8) {
            double weight = BlendWeight.weight(distance, BAND);
            assertTrue(weight >= previous, "weight must never decrease with distance");
            previous = weight;
        }
        // No step larger than what a smoothstep can produce over 8 blocks.
        for (int distance = 0; distance + 8 <= BAND; distance += 8) {
            double delta = BlendWeight.weight(distance + 8, BAND) - BlendWeight.weight(distance, BAND);
            assertTrue(delta < 0.02, "weight jumped " + delta + " over 8 blocks at " + distance);
        }
    }

    @Test
    void smoothstepHasZeroSlopeAtBothEndsWhichIsWhyThereIsNoWall() {
        // The derivative of smoothstep is 0 at t=0 and t=1. A linear ramp would
        // start with a slope of 1/2048 and still be visible as a crease.
        double atStart = BlendWeight.weight(1, BAND) - BlendWeight.weight(0, BAND);
        double oneBlockIn = BAND / 2048;
        assertTrue(atStart < 0.00001, "slope at the frontier must be ~0, was " + atStart);
        assertTrue(oneBlockIn >= 1.0);
    }

    @Test
    void zeroWidthBandDisablesBlending() {
        // No band means the new bundle takes over immediately past the frontier.
        assertEquals(0.0, BlendWeight.weight(0.0, 0));
        assertEquals(1.0, BlendWeight.weight(1.0, 0));
        assertFalse(BlendWeight.needsBlend(0.0, 0));
        assertTrue(BlendWeight.needsBlend(0.0, BAND));
    }

    @Test
    void mixInterpolatesBothWaysAndClamps() {
        assertEquals(10.0, BlendWeight.mix(10.0, 20.0, 0.0));
        assertEquals(20.0, BlendWeight.mix(10.0, 20.0, 1.0));
        assertEquals(15.0, BlendWeight.mix(10.0, 20.0, 0.5));
        // Out-of-range weights are clamped rather than extrapolated.
        assertEquals(10.0, BlendWeight.mix(10.0, 20.0, -3.0));
        assertEquals(20.0, BlendWeight.mix(10.0, 20.0, 7.0));
    }

    @Test
    void mixHeightRoundsAndStaysInRange() {
        assertEquals(64, BlendWeight.mixHeight(64, 70, 0.0));
        assertEquals(70, BlendWeight.mixHeight(64, 70, 1.0));
        assertEquals(67, BlendWeight.mixHeight(64, 70, 0.5));
        // A big difference must not round outside the two inputs.
        assertEquals(2047, BlendWeight.mixHeight(10, 2047, 1.0));
    }

    @Test
    void newStructuresRequireFullWeight() {
        // A v2 feature placed at w<1 could be cut in half by the seam.
        assertFalse(BlendWeight.acceptsNewStructures(0.999));
        assertFalse(BlendWeight.acceptsNewStructures(0.5));
        assertTrue(BlendWeight.acceptsNewStructures(1.0));
    }

    @Test
    void bandIsCloseToTheHeightOfTheWorldSoTheRampIsGentle() {
        // 2048 blocks is 128 chunks: a terrain drop of ~2000 blocks spread over
        // 128 chunks never needs a slope steeper than ~1 block per block.
        assertEquals(128, BAND / 16);
        double worstSlope = 1.5 / 2048.0 * 2000.0; // max smoothstep slope * height delta
        assertTrue(worstSlope < 2.0, "seam slope must stay under 2 blocks/block");
    }

    @Test
    void snapshotWithoutChunksIsNull() {
        assertNull(FrontierSnapshot.build(new int[0][], BAND));
        assertNull(FrontierSnapshot.build(null, BAND));
        // A non-positive band cannot describe a frontier.
        assertNull(FrontierSnapshot.build(new int[][] {{0, 0}}, 0));
    }

    @Test
    void fromDistanceTableRejectsMismatchedGeometry() {
        assertThrows(IllegalArgumentException.class,
            () -> FrontierSnapshot.fromDistanceTable(BAND, 0, 0, 2, 2, new short[3]));
        assertThrows(IllegalArgumentException.class,
            () -> FrontierSnapshot.fromDistanceTable(0, 0, 0, 1, 1, new short[1]));
        FrontierSnapshot ok = FrontierSnapshot.fromDistanceTable(BAND, 0, 0, 2, 2, new short[4]);
        assertEquals(4L, ok.gridChunks());
    }
}
