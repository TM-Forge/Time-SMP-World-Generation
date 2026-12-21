package studio.timeandtime.worldgen.migrate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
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
        assertEquals(1.0, snap.weight(1_000_000, 1_000_000));
        assertEquals(1.0, snap.weight(-1_000_000, 0));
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
        double middle = snap.weight(5, 20);   // 20 chunks from either line
        double onLine = snap.weight(5, 0);
        double closer = snap.weight(5, 10);   // 10 chunks from the nearer line
        assertTrue(onLine < middle, "a line chunk must weigh less than the gap middle");
        assertTrue(closer < middle, "10 chunks away must weigh less than 20");
    }

    @Test
    void distanceIsMeasuredInBlocksNotChunks() {
        FrontierSnapshot snap = FrontierSnapshot.build(new int[][] {{0, 0}}, BAND);
        assertEquals(BlendWeight.weight(16, BAND), snap.weight(1, 0), 1e-9);
        assertEquals(0.5, snap.weight(64, 0), 0.001);
    }

    @Test
    void diagonalNeighboursAreNotCountedAsOneStep() {
        // BFS is 4-connected on purpose: a diagonal step covers 16*sqrt(2)
        // blocks, so treating it as one step would make the band narrower than
        // the configured width at the corners.
        FrontierSnapshot snap = FrontierSnapshot.build(new int[][] {{0, 0}}, BAND);
        assertEquals(snap.weight(2, 0), snap.weight(1, 1), 1e-9);
    }

    @Test
    void onlyTheBandIsStoredNotTheWholeBoundingBox() {
        FrontierSnapshot snap = FrontierSnapshot.build(new int[][] {{0, 0}}, BAND);
        assertEquals(-BAND_CHUNKS, snap.minChunkX());
        assertEquals(BAND_CHUNKS, snap.maxChunkX());
        assertEquals(-BAND_CHUNKS, snap.minChunkZ());
        assertEquals(BAND_CHUNKS, snap.maxChunkZ());
        // A diamond of 4-connected cells: 1 + 2n(n+1), NOT a (2n+1)^2 square.
        long diamond = 1L + 2L * BAND_CHUNKS * (BAND_CHUNKS + 1L);
        assertEquals((int) diamond, snap.blendChunkCount());
        assertEquals(diamond - 1L, snap.interiorBandChunks());
    }

    @Test
    void bfsDistanceEqualsBruteForceManhattanDistance() {
        // Independent oracle: on a 4-connected grid the BFS step count must equal
        // the Manhattan distance to the nearest seed. This validates correctness,
        // not just plausibility, and it is cheap because the band is small.
        int bandBlocks = 64;            // 4 chunks
        int bandChunks = bandBlocks / 16;
        int[][] seeds = {{0, 0}, {5, 3}, {-4, 7}, {5, 4}};
        FrontierSnapshot snap = FrontierSnapshot.build(seeds, bandBlocks);

        for (int x = -12; x <= 12; x++) {
            for (int z = -12; z <= 12; z++) {
                int best = Integer.MAX_VALUE;
                for (int[] seed : seeds) {
                    best = Math.min(best, Math.abs(x - seed[0]) + Math.abs(z - seed[1]));
                }
                double expected = best <= bandChunks
                    ? BlendWeight.weight((double) best * 16, bandBlocks)
                    : 1.0;
                assertEquals(expected, snap.weight(x, z), 1e-9,
                    "distance mismatch at " + x + "," + z + " (manhattan " + best + ")");
            }
        }
    }

    @Test
    void sparseFrontierDoesNotAllocateTheBoundingBox() {
        // Two small explored islands 20k chunks apart. The bounding box would be
        // ~400M cells; the band must stay tiny because memory grows with the
        // perimeter of what is explored, not with the span of the world.
        int[][] islands = {
            {0, 0}, {1, 0}, {0, 1},
            {20_000, 20_000}, {20_001, 20_000},
        };
        FrontierSnapshot snap = FrontierSnapshot.build(islands, BAND);
        long boundingBox = (20_001L + 2L * BAND_CHUNKS) * (20_000L + 2L * BAND_CHUNKS);
        assertTrue(snap.blendChunkCount() < 100_000,
            "band must scale with the band, not with the explored span (was "
                + snap.blendChunkCount() + " vs box " + boundingBox + ")");
        // and the empty middle of the map is still pure new terrain
        assertEquals(1.0, snap.weight(10_000, 10_000));
    }

    @Test
    void snapshotSurvivesASaveAndResumeByteForByte() {
        FrontierSnapshot original = FrontierSnapshot.build(
            new int[][] {{0, 0}, {5, 5}, {-10, 3}}, BAND);
        FrontierSnapshot resumed = FrontierSnapshot.fromCells(original.bandBlocks(), original.cells());

        for (int x = original.minChunkX(); x <= original.maxChunkX(); x += 7) {
            for (int z = original.minChunkZ(); z <= original.maxChunkZ(); z += 7) {
                assertEquals(original.weight(x, z), resumed.weight(x, z), 0.0,
                    "weight changed after resume at " + x + "," + z);
            }
        }
    }

    @Test
    void cellsAreSortedSoPersistenceIsDeterministic() {
        FrontierSnapshot snap = FrontierSnapshot.build(new int[][] {{0, 0}, {3, -2}}, BAND);
        List<FrontierSnapshot.Cell> cells = snap.cells();
        for (int i = 1; i < cells.size(); i++) {
            FrontierSnapshot.Cell a = cells.get(i - 1);
            FrontierSnapshot.Cell b = cells.get(i);
            assertTrue(a.chunkX() < b.chunkX()
                || (a.chunkX() == b.chunkX() && a.chunkZ() <= b.chunkZ()),
                "cells must be in a stable order");
        }
    }

    @Test
    void reloadRejectsCellsOutsideTheBand() {
        List<FrontierSnapshot.Cell> bad = List.of(new FrontierSnapshot.Cell(0, 0, BAND_CHUNKS + 1));
        assertThrows(IllegalArgumentException.class,
            () -> FrontierSnapshot.fromCells(BAND, bad));
        assertThrows(IllegalArgumentException.class,
            () -> FrontierSnapshot.fromCells(BAND, List.of()));
        assertThrows(IllegalArgumentException.class,
            () -> FrontierSnapshot.fromCells(0, List.of(new FrontierSnapshot.Cell(0, 0, 0))));
    }

    @Test
    void absurdlyLargeBandsAreRefusedInsteadOfOoming() {
        // A 20000-block band would ask for ~2.4M cells per seed, which must fail
        // loudly rather than exhaust memory.
        assertThrows(IllegalArgumentException.class,
            () -> FrontierSnapshot.build(new int[][] {{0, 0}}, 20_000));
    }

    @Test
    void aFreshTwgWorldHasNoFrontierAtAll() {
        // New worlds are pinned to their bundle from the first chunk, so there
        // is nothing to blend against and no state file is written.
        assertNull(FrontierSnapshot.build(new int[0][], BAND));
        assertNull(FrontierSnapshot.build(null, BAND));
        assertNull(FrontierSnapshot.build(new int[][] {{0, 0}}, 0));
    }
}
