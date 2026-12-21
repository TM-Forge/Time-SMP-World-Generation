package studio.timeandtime.worldgen.migrate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FrontierSnapshotTest {
    private static final int BAND = 2048; // 128 chunks
    private static final int BAND_CHUNKS = BAND / 16;

    @Test
    void existingChunksHaveZeroWeight() {
        FrontierSnapshot snap = FrontierSnapshot.build(new int[][] {{0, 0}, {1, 0}}, BAND);
        assertEquals(0.0, snap.weight(0, 0));
        assertEquals(0.0, snap.weight(1, 0));
    }

    @Test
    void weightRisesWithDistanceFromTheFrontier() {
        FrontierSnapshot snap = FrontierSnapshot.build(new int[][] {{0, 0}}, BAND);
        double at0 = snap.weight(0, 0);
        double at16 = snap.weight(16, 0);
        double at64 = snap.weight(64, 0);
        double at127 = snap.weight(127, 0);
        assertTrue(at0 < at16, "further away must weigh more");
        assertTrue(at16 < at64);
        assertTrue(at64 < at127);
        assertEquals(1.0, snap.weight(BAND_CHUNKS, 0), "the band edge is full new terrain");
    }

    @Test
    void beyondTheBandIsPureNewTerrain() {
        FrontierSnapshot snap = FrontierSnapshot.build(new int[][] {{0, 0}}, BAND);
        // Well outside the snapshot grid entirely.
        assertEquals(1.0, snap.weight(1_000_000, 1_000_000));
        assertEquals(1.0, snap.weight(-1_000_000, 0));
        // And outside the band but still nearby.
        assertEquals(1.0, snap.weight(200, 0));
        assertFalse(snap.needsBlend(200, 0));
        assertTrue(snap.needsBlend(1, 0));
    }

    @Test
    void distanceUsesTheNearestExistingChunkNotTheOrigin() {
        // Two straight lines of old terrain with a gap between them: the point
        // in the middle must measure distance to the nearest one, not to (0,0).
        int[][] chunks = new int[20][];
        for (int i = 0; i < 10; i++) {
            chunks[i] = new int[] {i, 0};
            chunks[10 + i] = new int[] {i, 40};
        }
        FrontierSnapshot snap = FrontierSnapshot.build(chunks, BAND);
        // (5,20) is 20 chunks from the nearer line, not 5 from x=0.
        double middle = snap.weight(5, 20);
        double onLine = snap.weight(5, 0);
        double closer = snap.weight(5, 10);
        assertTrue(onLine < middle, "a line chunk must weigh less than the gap middle");
        assertTrue(closer < middle, "10 chunks away must weigh less than 20");
    }

    @Test
    void distanceIsMeasuredInBlocksNotChunks() {
        FrontierSnapshot snap = FrontierSnapshot.build(new int[][] {{0, 0}}, BAND);
        // one chunk away is 16 blocks -> w = smoothstep(16/2048) ~ 0.00018
        double oneChunk = snap.weight(1, 0);
        assertEquals(BlendWeight.weight(16, BAND), oneChunk, 1e-9);
        // 64 chunks away is 1024 blocks -> the published midpoint, w ~ 0.5
        assertEquals(0.5, snap.weight(64, 0), 0.001);
    }

    @Test
    void diagonalNeighboursAreNotCountedAsOneStep() {
        // BFS here is 4-connected on purpose: a diagonal step covers 16*sqrt(2)
        // blocks, so treating it as 16 would make the band narrower than the
        // configured width in the corners.
        FrontierSnapshot snap = FrontierSnapshot.build(new int[][] {{0, 0}}, BAND);
        double diagonal = snap.weight(1, 1);
        double straight = snap.weight(2, 0);
        // Both are 2 steps away under 4-connectivity.
        assertEquals(straight, diagonal, 1e-9);
    }

    @Test
    void onlyTheBandIsMaterialisedNotTheWholeWorld() {
        FrontierSnapshot snap = FrontierSnapshot.build(new int[][] {{0, 0}}, BAND);
        // Existing chunk + one band on every side.
        assertEquals(-BAND_CHUNKS, snap.minChunkX());
        assertEquals(BAND_CHUNKS, snap.maxChunkX());
        assertEquals(-BAND_CHUNKS, snap.minChunkZ());
        assertEquals(BAND_CHUNKS, snap.maxChunkZ());
        long side = 2L * BAND_CHUNKS + 1L;
        assertEquals(side * side, snap.gridChunks());
        // The band is a diamond, not a square: 4-connected BFS from the single
        // seed cell reaches every cell within BAND_CHUNKS steps, and that set is
        // 1 + 2*n*(n+1) cells. The grid is only the allocation box around it.
        long diamond = 1L + 2L * BAND_CHUNKS * (BAND_CHUNKS + 1L);
        assertEquals(diamond - 1L, snap.interiorBandChunks(),
            "every reachable cell except the seed itself needs two generators");
    }

    @Test
    void snapshotSurvivesASaveAndResumeByteForByte() {
        // crash-safe contract: the weight of every chunk must be identical after
        // persistence, which is why the distance table is the only state.
        FrontierSnapshot original = FrontierSnapshot.build(
            new int[][] {{0, 0}, {5, 5}, {-10, 3}}, BAND);
        short[] table = original.distanceTable();
        FrontierSnapshot resumed = FrontierSnapshot.fromDistanceTable(
            original.bandBlocks(), original.minChunkX(), original.minChunkZ(),
            original.maxChunkX() - original.minChunkX() + 1,
            original.maxChunkZ() - original.minChunkZ() + 1,
            table);

        for (int x = original.minChunkX(); x <= original.maxChunkX(); x += 3) {
            for (int z = original.minChunkZ(); z <= original.maxChunkZ(); z += 3) {
                assertEquals(original.weight(x, z), resumed.weight(x, z), 0.0,
                    "weight changed after resume at " + x + "," + z);
            }
        }
    }

    @Test
    void mutatingTheReturnedTableCannotCorruptTheSnapshot() {
        FrontierSnapshot snap = FrontierSnapshot.build(new int[][] {{0, 0}}, BAND);
        double before = snap.weight(3, 3);
        short[] table = snap.distanceTable();
        java.util.Arrays.fill(table, (short) 0);
        assertEquals(before, snap.weight(3, 3), "distanceTable() must hand out a copy");
    }

    @Test
    void absurdlyLargeFrontiersAreRefusedInsteadOfOoming() {
        // Two chunks at opposite ends of the world would otherwise ask for a
        // grid of ~250M cells. It must fail loudly, not exhaust memory.
        int[][] far = {{-1_000_000, 0}, {1_000_000, 0}};
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
            () -> FrontierSnapshot.build(far, BAND));
        assertTrue(thrown.getMessage().contains("too large"));
    }

    @Test
    void aFreshTwgWorldHasNoFrontierAtAll() {
        // New worlds are pinned to their bundle from the first chunk, so there
        // is nothing to blend against and no state file is written.
        assertNull(FrontierSnapshot.build(new int[0][], BAND));
    }
}
