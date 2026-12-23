package studio.timeandtime.worldgen.pregen;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;

/**
 * Walks saved region files and reports the highest {@code WORLD_SURFACE}
 * heightmap value found, plus the chunk it came from.
 *
 * <p>Used by {@code /twg peakcheck} so an operator can assert the peak contract
 * against the world that is actually on disk, instead of trusting the kernel's
 * offline prediction. Reads the 4096-byte header of each {@code .mca} and then
 * only the chunks that are present, so it stays cheap on a large world.
 */
public final class RegionPeakScan {
    private static final int HEADER_BYTES = 4096;
    private static final int SECTOR_BYTES = 4096;

    private RegionPeakScan() {
    }

    /** Result of scanning every saved chunk in a dimension. */
    public record Result(int regionFiles, int chunks, int peakWorldSurface, int peakChunkX, int peakChunkZ, int chunksAtPeak) {
        public static final Result EMPTY = new Result(0, 0, Integer.MIN_VALUE, 0, 0, 0);

        public boolean isEmpty() {
            return chunks == 0;
        }
    }

    /**
     * @param peakThreshold heightmap value at or above which a chunk counts as
     *                      reaching the pinned peak (from {@code spec/world.json})
     */
    public static Result scan(Path dimensionDir, int peakThreshold) {
        Path regionDir = dimensionDir.resolve("region");
        if (!Files.isDirectory(regionDir)) {
            return Result.EMPTY;
        }
        List<Path> regions = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(regionDir, "*.mca")) {
            for (Path path : stream) {
                regions.add(path);
            }
        } catch (IOException e) {
            return Result.EMPTY;
        }

        int files = 0;
        int chunks = 0;
        int peak = Integer.MIN_VALUE;
        int peakX = 0;
        int peakZ = 0;
        int atCeiling = 0;

        for (Path path : regions) {
            int[] coords = chunkCoordsFromName(path.getFileName().toString());
            if (coords == null) {
                continue;
            }
            byte[] raw = readAll(path);
            if (raw == null || raw.length < HEADER_BYTES) {
                continue;
            }
            files++;
            for (int index = 0; index < 1024; index++) {
                int at = index * 4;
                int location = ((raw[at] & 0xFF) << 24)
                    | ((raw[at + 1] & 0xFF) << 16)
                    | ((raw[at + 2] & 0xFF) << 8)
                    | (raw[at + 3] & 0xFF);
                if (location == 0) {
                    continue;
                }
                int offset = location >>> 8;
                int sectors = location & 0xFF;
                if (offset <= 0 || sectors <= 0) {
                    continue;
                }
                int start = offset * SECTOR_BYTES;
                int end = start + sectors * SECTOR_BYTES;
                if (start + 5 > raw.length) {
                    continue;
                }
                int length = ((raw[start] & 0xFF) << 24)
                    | ((raw[start + 1] & 0xFF) << 16)
                    | ((raw[start + 2] & 0xFF) << 8)
                    | (raw[start + 3] & 0xFF);
                int compression = raw[start + 4] & 0xFF;
                if (length <= 1 || start + 4 + length > raw.length || start + 4 + length > end) {
                    continue;
                }
                byte[] payload = new byte[length - 1];
                System.arraycopy(raw, start + 5, payload, 0, payload.length);
                long[] heightmap = extractWorldSurface(payload, compression);
                if (heightmap == null) {
                    continue;
                }
                chunks++;
                int value = PeakScanner.peakWorldSurface(heightmap);
                if (value == Integer.MIN_VALUE) {
                    continue;
                }
                if (value >= peakThreshold) {
                    atCeiling++;
                }
                if (value > peak) {
                    peak = value;
                    peakX = coords[0] * 32 + (index % 32);
                    peakZ = coords[1] * 32 + (index / 32);
                }
            }
        }
        return new Result(files, chunks, peak, peakX, peakZ, atCeiling);
    }

    static int[] chunkCoordsFromName(String fileName) {
        String base = fileName.endsWith(".mca") ? fileName.substring(0, fileName.length() - 4) : fileName;
        String[] parts = base.split("\\.");
        if (parts.length != 3 || !"r".equals(parts[0])) {
            return null;
        }
        try {
            return new int[] {Integer.parseInt(parts[1]), Integer.parseInt(parts[2])};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static byte[] readAll(Path path) {
        try {
            return Files.readAllBytes(path);
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * Decompresses one chunk payload and pulls out {@code Heightmaps.WORLD_SURFACE}.
     * Returns {@code null} when the chunk has no heightmap (yet) or cannot be read.
     */
    static long[] extractWorldSurface(byte[] payload, int compression) {
        byte[] data;
        try {
            if (compression == 1) {
                data = inflate(new GZIPInputStream(new java.io.ByteArrayInputStream(payload)));
            } else if (compression == 2) {
                data = inflate(new InflaterInputStream(new java.io.ByteArrayInputStream(payload)));
            } else if (compression == 3) {
                data = payload; // uncompressed
            } else {
                return null;
            }
        } catch (IOException e) {
            return null;
        }
        try {
            net.minecraft.nbt.CompoundTag root = net.minecraft.nbt.NbtIo.read(
                new java.io.DataInputStream(new java.io.ByteArrayInputStream(data)),
                net.minecraft.nbt.NbtAccounter.unlimitedHeap());
            if (root == null || !root.contains("Heightmaps")) {
                return null;
            }
            // A chunk saved before the feature/light stage has no heightmaps at all,
            // so a miss here is normal and simply means "skip this chunk".
            net.minecraft.nbt.CompoundTag heightmaps = root.getCompoundOrEmpty("Heightmaps");
            if (heightmaps == null || !heightmaps.contains("WORLD_SURFACE")) {
                return null;
            }
            return heightmaps.getLongArray("WORLD_SURFACE").orElse(null);
        } catch (Exception e) {
            return null;
        }
    }

    private static byte[] inflate(InputStream in) throws IOException {
        try (InputStream stream = in) {
            return stream.readAllBytes();
        }
    }
}
