package studio.timeandtime.worldgen.pregen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.NbtIo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Integration fixture: builds a real {@code .mca} region file on disk (header,
 * sector layout, zlib chunk payloads with a genuine {@code Heightmaps} tag) and
 * asserts that {@link RegionIndex} and {@link RegionPeakScan} read it back
 * correctly.
 *
 * <p>This is the layer the mocks cannot cover: offset/length words, sector
 * padding and the compression byte are exactly where a real 26.3 region file
 * differs from a header-only stub, and a mistake there silently reports the
 * wrong peak instead of failing.
 */
class RegionFixtureTest {
    /** Peak the fixture plants in its tallest column. */
    private static final int PEAK = 2048;
    private static final int MIN_Y = -64;

    @Test
    void regionIndexCountsTheChunksThatAreActuallyPresent(@TempDir Path tmp) throws IOException {
        Path regionDir = tmp.resolve("region");
        Files.createDirectories(regionDir);
        writeRegion(regionDir.resolve("r.0.0.mca"), new int[][] {{0, 0}, {5, 7}});

        RegionIndex.Summary summary = RegionIndex.scan(tmp);
        assertEquals(1, summary.regionFiles());
        assertEquals(2L, summary.chunks());
        assertTrue(summary.bytes() > 0L, "the region file must be counted by size");
        assertEquals(7 * 16, summary.radiusBlocks(), "farthest chunk is z=7");
    }

    @Test
    void chunkCoordinatesReturnsEveryPresentChunkAsAbsoluteCoords(@TempDir Path tmp) throws IOException {
        // This is what a migration snapshots, so the mapping from a local header
        // slot to an absolute chunk coordinate has to be exact: region (3,4),
        // slot (2,9) must come back as chunk (98,137), not (2,9).
        Path regionDir = tmp.resolve("region");
        Files.createDirectories(regionDir);
        writeRegion(regionDir.resolve("r.0.0.mca"), new int[][] {{0, 0}, {31, 31}});
        writeRegion(regionDir.resolve("r.-1.2.mca"), new int[][] {{0, 0}, {5, 7}});

        int[][] chunks = RegionIndex.chunkCoordinates(tmp);
        assertEquals(4, chunks.length);
        // Sorted for comparison; the API contract is the set, not the order.
        java.util.Set<String> got = new java.util.TreeSet<>();
        for (int[] chunk : chunks) {
            got.add(chunk[0] + "," + chunk[1]);
        }
        assertEquals(java.util.Set.of("-32,64", "-27,71", "0,0", "31,31"), got);

        // And the count must agree with the summary the operator sees.
        assertEquals(chunks.length, RegionIndex.scan(tmp).chunks());
    }

    @Test
    void chunkCoordinatesOnAMissingFolderIsEmptyNotAnError(@TempDir Path tmp) {
        assertEquals(0, RegionIndex.chunkCoordinates(tmp).length);
        assertEquals(0, RegionIndex.chunkCoordinates(tmp.resolve("nope")).length);
    }

    @Test
    void peakScanReadsTheRealHeightmapOutOfAZlibChunk(@TempDir Path tmp) throws IOException {
        Path regionDir = tmp.resolve("region");
        Files.createDirectories(regionDir);
        // one chunk only, so the reported peak must be this fixture's peak
        writeRegion(regionDir.resolve("r.3.4.mca"), new int[][] {{2, 9}});

        RegionPeakScan.Result result = RegionPeakScan.scan(tmp);
        assertEquals(1, result.regionFiles());
        assertEquals(1, result.chunks());
        assertEquals(PEAK, result.peakWorldSurface());
        // chunk (2,9) of region (3,4) is global chunk (98, 137)
        assertEquals(98, result.peakChunkX());
        assertEquals(137, result.peakChunkZ());
        assertEquals(1, result.chunksAtOrAbove147());
    }

    @Test
    void peakScanSkipsChunksWithoutAHeightmapInsteadOfFailing(@TempDir Path tmp) throws IOException {
        Path regionDir = tmp.resolve("region");
        Files.createDirectories(regionDir);
        writeRegion(regionDir.resolve("r.0.0.mca"), new int[][] {{1, 1}}, false);

        RegionPeakScan.Result result = RegionPeakScan.scan(tmp);
        assertEquals(1, result.regionFiles());
        assertEquals(0, result.chunks(), "a chunk with no Heightmaps tag is not counted");
        assertEquals(Integer.MIN_VALUE, result.peakWorldSurface());
        assertTrue(result.isEmpty());
    }

    @Test
    void missingRegionFolderReportsEmptyRatherThanThrowing(@TempDir Path tmp) {
        assertTrue(RegionIndex.scan(tmp).isEmpty());
        assertTrue(RegionPeakScan.scan(tmp).isEmpty());
        assertFalse(RegionIndex.scan(tmp.resolve("nope")).chunks() > 0);
    }

    /**
     * Writes a minimal but structurally valid region file: 8 KiB header, then
     * one 4 KiB sector per chunk holding a zlib-compressed NBT compound.
     */
    private static void writeRegion(Path file, int[][] chunks) throws IOException {
        writeRegion(file, chunks, true);
    }

    private static void writeRegion(Path file, int[][] chunks, boolean withHeightmap) throws IOException {
        // Header is 8 KiB: 4 KiB of location/length words + 4 KiB of timestamps.
        byte[] header = new byte[8192];
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        int sector = 2; // sectors 0 and 1 are the header

        for (int[] chunk : chunks) {
            int index = chunk[0] + chunk[1] * 32;
            byte[] payload = compressedChunk(withHeightmap);
            int sectors = (payload.length + 4095) / 4096;

            int at = index * 4;
            int location = (sector << 8) | sectors;
            header[at] = (byte) (location >>> 24);
            header[at + 1] = (byte) (location >>> 16);
            header[at + 2] = (byte) (location >>> 8);
            header[at + 3] = (byte) location;

            body.write(payload);
            body.write(new byte[sectors * 4096 - payload.length]);
            sector += sectors;
        }

        byte[] bodyBytes = body.toByteArray();
        try (RandomAccessFile raf = new RandomAccessFile(file.toFile(), "rw")) {
            raf.write(header);
            raf.write(bodyBytes);
        }
    }

    /** A zlib-compressed chunk payload: 4-byte length, compression byte, NBT. */
    private static byte[] compressedChunk(boolean withHeightmap) throws IOException {
        CompoundTag root = new CompoundTag();
        root.putInt("xPos", 0);
        root.putInt("zPos", 0);
        if (withHeightmap) {
            int bits = PeakScanner.bitsPerEntry(PeakScanner.HEIGHT);
            int perLong = 64 / bits;
            long[] packed = new long[(256 + perLong - 1) / perLong];
            for (int index = 0; index < 256; index++) {
                // flat 80 everywhere, except one column at the documented peak
                int absolute = index == 17 ? PEAK : 80;
                packed[index / perLong] |=
                    ((long) (absolute - MIN_Y)) << ((index % perLong) * bits);
            }
            CompoundTag heightmaps = new CompoundTag();
            heightmaps.put("WORLD_SURFACE", new LongArrayTag(packed));
            root.put("Heightmaps", heightmaps);
        }

        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        NbtIo.write(root, new DataOutputStream(raw));
        byte[] uncompressed = raw.toByteArray();

        ByteArrayOutputStream deflated = new ByteArrayOutputStream();
        try (java.util.zip.DeflaterOutputStream out =
                new java.util.zip.DeflaterOutputStream(deflated)) {
            out.write(uncompressed);
        }
        byte[] compressed = deflated.toByteArray();

        ByteArrayOutputStream payload = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(payload);
        out.writeInt(compressed.length + 1); // length includes the compression byte
        out.writeByte(2);                    // 2 = zlib
        out.write(compressed);
        out.flush();
        return payload.toByteArray();
    }
}
