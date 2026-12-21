package studio.timeandtime.worldgen.migrate;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The set of chunks that already existed when a migration started, plus the
 * distance query the blend band needs.
 *
 * <p>Two things matter for correctness:
 *
 * <ul>
 *   <li><b>It is a snapshot, not a live scan.</b> Chunks generated after the
 *       migration must not move the frontier, or the blend band would chase the
 *       player forever. The bitmap is taken once, written to disk, and the
 *       weight of every future chunk is a pure function of it.
 *   <li><b>The distance is capped at the band width.</b> A multi-source BFS that
 *       explored the whole world would be far too expensive, and every chunk
 *       past the band has weight 1.0 anyway. So the frontier is a band-limited
 *       distance map, and {@link #weight} needs no further search.
 * </ul>
 *
 * <p>Pure Java, no Minecraft types: the same code builds the snapshot offline
 * (from a region scan) and at boot (from the saved bitmap), which is what makes
 * a crash-and-resume land on identical weights.
 */
public final class FrontierSnapshot {
    /** Encoded "not in the band" value: any chunk this far out is pure new terrain. */
    public static final short OUTSIDE = -1;

    private final int bandBlocks;
    private final int originChunkX;
    private final int originChunkZ;
    private final short[] distance;
    private final int width;
    private final int height;

    private FrontierSnapshot(int bandBlocks, int originChunkX, int originChunkZ,
                             short[] distance, int width, int height) {
        this.bandBlocks = bandBlocks;
        this.originChunkX = originChunkX;
        this.originChunkZ = originChunkZ;
        this.distance = distance;
        this.width = width;
        this.height = height;
    }

    /** Band width in blocks. */
    public int bandBlocks() {
        return bandBlocks;
    }

    /** Blocks per chunk, kept local so this class has no Minecraft dependency. */
    private static final int CHUNK_BLOCKS = 16;

    /**
     * Builds a band-limited distance map around the given existing chunks.
     *
     * @param existingChunks   chunk coordinates that already had data, as {@code {x, z}}
     * @param bandBlocks       blend band width
     * @return the snapshot, or {@code null} when there is nothing to blend against
     */
    public static FrontierSnapshot build(int[][] existingChunks, int bandBlocks) {
        if (existingChunks == null || existingChunks.length == 0 || bandBlocks <= 0) {
            return null;
        }
        // The band, in chunks, that any blended chunk can occupy.
        int bandChunks = (bandBlocks + CHUNK_BLOCKS - 1) / CHUNK_BLOCKS;

        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (int[] chunk : existingChunks) {
            minX = Math.min(minX, chunk[0]);
            maxX = Math.max(maxX, chunk[0]);
            minZ = Math.min(minZ, chunk[1]);
            maxZ = Math.max(maxZ, chunk[1]);
        }

        // The grid only has to cover existing chunks plus one band in each
        // direction. Anything outside is OUTSIDE by construction.
        minX -= bandChunks;
        maxX += bandChunks;
        minZ -= bandChunks;
        maxZ += bandChunks;

        int width = maxX - minX + 1;
        int height = maxZ - minZ + 1;
        long cells = (long) width * (long) height;
        // Guard against a pathological chunk set blowing memory: one short per
        // cell, so 64 Mi cells is already 128 MiB. Refuse rather than OOM.
        if (cells <= 0 || cells > 64L * 1024L * 1024L) {
            throw new IllegalArgumentException(
                "frontier too large: " + width + "x" + height + " chunks; migrate in smaller steps");
        }

        short[] distance = new short[width * height];
        java.util.Arrays.fill(distance, OUTSIDE);

        // Multi-source BFS from every existing chunk cell.
        Deque<int[]> queue = new ArrayDeque<>();
        Map<Long, Boolean> seeds = new HashMap<>();
        for (int[] chunk : existingChunks) {
            long key = key(chunk[0], chunk[1]);
            if (seeds.put(key, Boolean.TRUE) != null) {
                continue;
            }
            int localX = chunk[0] - minX;
            int localZ = chunk[1] - minZ;
            if (localX < 0 || localZ < 0 || localX >= width || localZ >= height) {
                continue;
            }
            int index = localZ * width + localX;
            distance[index] = 0;
            queue.add(new int[] {localX, localZ, 0});
        }

        while (!queue.isEmpty()) {
            int[] cell = queue.poll();
            int step = cell[2] + 1;
            if (step > bandChunks) {
                continue;
            }
            for (int[] dir : DIRS) {
                int nx = cell[0] + dir[0];
                int nz = cell[1] + dir[1];
                if (nx < 0 || nz < 0 || nx >= width || nz >= height) {
                    continue;
                }
                int index = nz * width + nx;
                if (distance[index] != OUTSIDE && distance[index] <= step) {
                    continue;
                }
                distance[index] = (short) step;
                queue.add(new int[] {nx, nz, step});
            }
        }

        return new FrontierSnapshot(bandBlocks, minX, minZ, distance, width, height);
    }

    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
    }

    /**
     * Blend weight a chunk at these coordinates must use.
     *
     * <p>{@code 0.0} on top of existing terrain, rising to {@code 1.0} at the
     * band edge. Chunks with no existing terrain anywhere nearby are weight 1.0.
     */
    public double weight(int chunkX, int chunkZ) {
        int localX = chunkX - originChunkX;
        int localZ = chunkZ - originChunkZ;
        if (localX < 0 || localZ < 0 || localX >= width || localZ >= height) {
            return 1.0;
        }
        short steps = distance[localZ * width + localX];
        if (steps == OUTSIDE) {
            return 1.0;
        }
        return BlendWeight.weight((double) steps * CHUNK_BLOCKS, bandBlocks);
    }

    /** Whether this chunk lies in the band and therefore needs both generators. */
    public boolean needsBlend(int chunkX, int chunkZ) {
        return weight(chunkX, chunkZ) < 1.0;
    }

    /** Bounds of the snapshot grid, in chunks (inclusive). */
    public int minChunkX() {
        return originChunkX;
    }

    public int minChunkZ() {
        return originChunkZ;
    }

    public int maxChunkX() {
        return originChunkX + width - 1;
    }

    public int maxChunkZ() {
        return originChunkZ + height - 1;
    }

    /** Number of chunks in the band that need two generators. */
    public int blendChunkCount() {
        int count = 0;
        for (short value : distance) {
            if (value != OUTSIDE) {
                count++;
            }
        }
        return count;
    }

    /** Raw distance table, for persistence. Row-major, {@code OUTSIDE} for gaps. */
    public short[] distanceTable() {
        return distance.clone();
    }

    /**
     * Rebuilds a snapshot from a persisted distance table. Used on boot and on
     * resume; because the table is the only state, a restart cannot change a
     * single weight.
     */
    public static FrontierSnapshot fromDistanceTable(int bandBlocks, int minChunkX, int minChunkZ,
                                                     int width, int height, short[] table) {
        if (bandBlocks <= 0) {
            throw new IllegalArgumentException("bandBlocks must be positive");
        }
        if (table == null || table.length != (long) width * (long) height) {
            throw new IllegalArgumentException(
                "distance table length " + (table == null ? "null" : table.length)
                    + " does not match " + width + "x" + height);
        }
        FrontierSnapshot snapshot = new FrontierSnapshot(
            bandBlocks, minChunkX, minChunkZ, table.clone(), width, height);
        return snapshot;
    }

    /** Total grid size in chunks, for the operator-facing dry-run output. */
    public long gridChunks() {
        return (long) width * (long) height;
    }

    /** Chunks in the snapshot that only exist as band cells (weight > 0, < 1). */
    public long interiorBandChunks() {
        long count = 0;
        for (short value : distance) {
            if (value != OUTSIDE && value > 0) {
                count++;
            }
        }
        return count;
    }

    /** Convenience for tests and logs: weights along a straight X line. */
    public List<Double> weightsAlongX(int chunkZ, int fromChunkX, int toChunkX) {
        List<Double> out = new ArrayList<>();
        for (int x = fromChunkX; x <= toChunkX; x++) {
            out.add(weight(x, chunkZ));
        }
        return out;
    }

    @Override
    public String toString() {
        return "FrontierSnapshot[band=" + bandBlocks + " blocks, grid=" + width + "x" + height
            + " chunks, origin=" + originChunkX + "," + originChunkZ + "]";
    }
}
