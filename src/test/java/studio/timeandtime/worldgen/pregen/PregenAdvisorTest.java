package studio.timeandtime.worldgen.pregen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PregenAdvisorTest {
    @Test
    void squareChunkCountMatchesChunkyBlocksRadius() {
        // radius 0 still covers the single center chunk
        assertEquals(1L, PregenAdvisor.squareChunks(0));
        // 15 blocks is still inside the center chunk (floorDiv, not round)
        assertEquals(1L, PregenAdvisor.squareChunks(15));
        // exactly one chunk out: 3x3
        assertEquals(9L, PregenAdvisor.squareChunks(16));
        assertEquals(9L, PregenAdvisor.squareChunks(31));
        // a round 2000-block radius is 125 chunks each way
        assertEquals(251L * 251L, PregenAdvisor.squareChunks(2000));
    }

    @Test
    void remainingNeverGoesNegative() {
        assertEquals(10L, PregenAdvisor.remainingChunks(100L, 90L));
        assertEquals(0L, PregenAdvisor.remainingChunks(100L, 100L));
        assertEquals(0L, PregenAdvisor.remainingChunks(100L, 250L));
        // a negative on-disk count clamps to zero, so nothing is considered done
        assertEquals(100L, PregenAdvisor.remainingChunks(100L, -5L));
    }

    @Test
    void diskEstimateIsOrderedAndSized() {
        long chunks = 1000L;
        long low = PregenAdvisor.estimateBytesLow(chunks);
        long high = PregenAdvisor.estimateBytesHigh(chunks);
        assertTrue(low < high, "low estimate must be below high estimate");
        assertEquals((long) (chunks * 40.0 * 1024.0), low);
        assertEquals((long) (chunks * 75.0 * 1024.0), high);
    }

    @Test
    void humanBytesUsesBinaryUnits() {
        assertEquals("512 B", PregenAdvisor.humanBytes(512L));
        assertEquals("1.0 KiB", PregenAdvisor.humanBytes(1024L));
        assertEquals("1.0 GiB", PregenAdvisor.humanBytes(1024L * 1024L * 1024L));
        assertEquals("0 B", PregenAdvisor.humanBytes(-10L));
    }

    @Test
    void chunkyCommandsUseTheWorldsOwnDimensionId() {
        var commands = PregenAdvisor.chunkyCommands("minecraft:overworld", 120, -340, 1500, true);
        assertEquals(5, commands.size());
        assertEquals("/chunky world minecraft:overworld", commands.get(0));
        assertEquals("/chunky center 120 -340", commands.get(1));
        assertEquals("/chunky radius 1500", commands.get(2));
        assertEquals("/chunky shape square", commands.get(3));
        assertEquals("/chunky start", commands.get(4));
        // never invent a dimension id: whatever the caller passes is what runs
        assertEquals("/chunky world twg_v1:test",
            PregenAdvisor.chunkyCommands("twg_v1:test", 0, 0, 16, false).get(0));
        assertEquals("/chunky shape circle",
            PregenAdvisor.chunkyCommands("twg_v1:test", 0, 0, 16, false).get(3));
    }

    @Test
    void msptAdviceCarriesTheConfiguredCeiling() {
        assertTrue(PregenAdvisor.msptAdvice(38.0).contains("38.0"));
        assertTrue(PregenAdvisor.msptAdvice(50.0).contains("50.0"));
        assertTrue(PregenAdvisor.msptAdvice(38.0).contains("/chunky pause"));
    }

    @Test
    void regionScanCountsOnlyRealHeaderEntries(@TempDir Path tmp) throws IOException {
        Path regionDir = tmp.resolve("dimensions/minecraft/overworld/region");
        Files.createDirectories(regionDir);
        // two present chunks in r.0.0.mca, one in r.-1.2.mca
        // slot coordinates are local to the region, so they must stay within 0..31
        writeRegion(regionDir.resolve("r.0.0.mca"), new int[][] {{0, 0}, {5, 7}});
        writeRegion(regionDir.resolve("r.-1.2.mca"), new int[][] {{1, 2}});

        RegionIndex.Summary summary = RegionIndex.scan(WorldStorage.overworldDir(tmp));

        assertEquals(2, summary.regionFiles());
        assertEquals(3L, summary.chunks());
        // local (1,2) of region (-1,2) is global chunk (-31, 66); the farthest
        // occupied chunk by absolute coordinate is z=66
        assertEquals(66 * 16, summary.radiusBlocks());
        assertFalse(summary.isEmpty());
    }

    @Test
    void missingRegionFolderIsAnEmptyWorld(@TempDir Path tmp) {
        RegionIndex.Summary summary = RegionIndex.scan(tmp);
        assertEquals(0, summary.regionFiles());
        assertEquals(0L, summary.chunks());
        assertTrue(summary.isEmpty());
    }

    @Test
    void overworldDirFallsBackToLegacyLayout(@TempDir Path tmp) throws IOException {
        Files.createDirectories(tmp.resolve("region"));
        assertEquals(tmp, WorldStorage.overworldDir(tmp));

        // a modern layout wins when it exists
        Path modern = tmp.resolve("dimensions/minecraft/overworld");
        Files.createDirectories(modern.resolve("region"));
        assertEquals(modern, WorldStorage.overworldDir(tmp));
    }

    /** Writes a region file whose header marks the given chunk slots as present. */
    private static void writeRegion(Path file, int[][] chunks) throws IOException {
        byte[] header = new byte[4096];
        for (int[] chunk : chunks) {
            int index = chunk[0] + chunk[1] * 32;
            int at = index * 4;
            // location word: 1 sector offset, 1 sector length
            ByteBuffer.wrap(header, at, 4).putInt((1 << 8) | 1);
        }
        byte[] body = new byte[4096];
        byte[] all = new byte[header.length + body.length];
        System.arraycopy(header, 0, all, 0, header.length);
        System.arraycopy(body, 0, all, header.length, body.length);
        Files.write(file, all);
    }
}
