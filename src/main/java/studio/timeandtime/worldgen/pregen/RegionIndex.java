package studio.timeandtime.worldgen.pregen;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads how much of a dimension is already on disk, for {@code /twg pregen info}.
 *
 * <p>Only the 1024-entry header of each {@code .mca} file is read: an entry is
 * present when its 4-byte location word is non-zero. Counting headers instead of
 * inflating chunks keeps the command instant on a multi-gigabyte world.
 */
public final class RegionIndex {
    private RegionIndex() {
    }

    /** One line of pregen progress: how many chunks exist and how far out they reach. */
    public record Summary(int regionFiles, long chunks, long bytes, int radiusBlocks) {
        public static final Summary EMPTY = new Summary(0, 0L, 0L, 0);

        /** Chunks are 16 blocks wide; the radius covers the outermost occupied chunk. */
        public boolean isEmpty() {
            return chunks == 0L;
        }
    }

    public static Summary scan(Path dimensionDir) {
        Path regionDir = dimensionDir.resolve("region");
        if (!Files.isDirectory(regionDir)) {
            return Summary.EMPTY;
        }
        int files = 0;
        long chunks = 0L;
        long bytes = 0L;
        int maxChunk = 0;
        List<Path> regions = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(regionDir, "*.mca")) {
            for (Path path : stream) {
                regions.add(path);
            }
        } catch (IOException e) {
            return Summary.EMPTY;
        }
        for (Path path : regions) {
            try {
                bytes += Files.size(path);
            } catch (IOException ignored) {
                // A file removed mid-scan still counts its header entries.
            }
            int[] header = readHeader(path);
            if (header == null) {
                continue;
            }
            files++;
            int[] regionCoords = chunkCoordsFromName(path.getFileName().toString());
            if (regionCoords == null) {
                continue;
            }
            for (int index = 0; index < header.length; index++) {
                if (header[index] == 0) {
                    continue;
                }
                chunks++;
                int localX = index % 32;
                int localZ = index / 32;
                int chunkX = regionCoords[0] * 32 + localX;
                int chunkZ = regionCoords[1] * 32 + localZ;
                maxChunk = Math.max(maxChunk, Math.max(Math.abs(chunkX), Math.abs(chunkZ)));
            }
        }
        return new Summary(files, chunks, bytes, maxChunk * 16);
    }

    /** {@code r.0.-1.mca} -> {@code {0, -1}}; anything else is not a region file. */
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

    /**
     * Every chunk that has data on disk, as {@code {x, z}} pairs.
     *
     * <p>This is what a migration starts from: the frontier snapshot is built
     * from exactly the chunks that existed before the bundle was swapped, so it
     * must be taken before the new generator runs.
     *
     * <p>Only the 1024-entry header is read, so this stays fast on a large world
     * even though it returns every chunk individually.
     */
    public static int[][] chunkCoordinates(Path dimensionDir) {
        Path regionDir = dimensionDir.resolve("region");
        if (!Files.isDirectory(regionDir)) {
            return new int[0][];
        }
        List<int[]> out = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(regionDir, "*.mca")) {
            for (Path path : stream) {
                int[] regionCoords = chunkCoordsFromName(path.getFileName().toString());
                if (regionCoords == null) {
                    continue;
                }
                int[] header = readHeader(path);
                if (header == null) {
                    continue;
                }
                for (int index = 0; index < header.length; index++) {
                    if (header[index] == 0) {
                        continue;
                    }
                    out.add(new int[] {
                        regionCoords[0] * 32 + (index % 32),
                        regionCoords[1] * 32 + (index / 32),
                    });
                }
            }
        } catch (IOException e) {
            return new int[0][];
        }
        return out.toArray(new int[0][]);
    }

    /**
     * Reads the 4096-byte header, returning the location word of each of the
     * 1024 chunk slots (0 means the slot is empty).
     */
    static int[] readHeader(Path path) {
        byte[] raw = new byte[4096];
        try (InputStream in = Files.newInputStream(path)) {
            int read = 0;
            while (read < raw.length) {
                int step = in.read(raw, read, raw.length - read);
                if (step < 0) {
                    return null;
                }
                read += step;
            }
        } catch (IOException e) {
            return null;
        }
        int[] header = new int[1024];
        for (int index = 0; index < header.length; index++) {
            int at = index * 4;
            header[index] = ((raw[at] & 0xFF) << 24)
                | ((raw[at + 1] & 0xFF) << 16)
                | ((raw[at + 2] & 0xFF) << 8)
                | (raw[at + 3] & 0xFF);
        }
        return header;
    }
}
