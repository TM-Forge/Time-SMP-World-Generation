package studio.timeandtime.worldgen.migrate;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The set of chunks that already existed when a migration started, plus the
 * band-limited distance the blend needs.
 *
 * <p>Three things matter for correctness:
 *
 * <ul>
 *   <li><b>It is a snapshot, not a live scan.</b> Chunks generated after the
 *       migration must not move the frontier, or the blend band would chase the
 *       player forever. The map is taken once, persisted, and the weight of
 *       every future chunk is a pure function of it.
 *   <li><b>Only the band is stored.</b> A bounding-box grid would be enormous on
 *       a world whose explored chunks span thousands of chunks, and most of that
 *       box is pure new terrain anyway. Distances are kept per band cell, so
 *       memory grows with the band (the perimeter), not with the bounding box.
 *   <li><b>Distance is to the nearest existing chunk, in blocks.</b> 4-connected
 *       BFS, capped at the band width: every chunk past the band has weight 1.0,
 *       so there is no reason to search further.
 * </ul>
 *
 * <p>Pure Java, no Minecraft types: the same code builds the snapshot offline
 * and at boot, which is what makes a crash-and-resume land on identical weights.
 */
public final class FrontierSnapshot {
    /** Steps per chunk. Kept local so this class has no Minecraft dependency. */
    private static final int CHUNK_BLOCKS = 16;
    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    /**
     * Hard ceiling on band cells, so a hostile or mistaken band width fails
     * loudly instead of exhausting memory. The default 2048-block band is only
     * ~33k cells, so this leaves ample room (it allows roughly a 7000-block
     * band) while refusing a 20k-block band that would ask for ~3.1M.
     */
    private static final long MAX_BAND_CELLS = 1_000_000L;

    private final int bandBlocks;
    /** chunk key -> distance in whole chunks from the nearest existing chunk. */
    private final Map<Long, Short> distances;
    private final int minChunkX;
    private final int maxChunkX;
    private final int minChunkZ;
    private final int maxChunkZ;

    private FrontierSnapshot(int bandBlocks, Map<Long, Short> distances,
                             int minChunkX, int maxChunkX, int minChunkZ, int maxChunkZ) {
        this.bandBlocks = bandBlocks;
        this.distances = distances;
        this.minChunkX = minChunkX;
        this.maxChunkX = maxChunkX;
        this.minChunkZ = minChunkZ;
        this.maxChunkZ = maxChunkZ;
    }

    /** Band width in blocks. */
    public int bandBlocks() {
        return bandBlocks;
    }

    /**
     * Builds a band-limited distance map around the given existing chunks.
     *
     * @param existingChunks chunk coordinates that already had data, as {@code {x, z}}
     * @param bandBlocks     blend band width
     * @return the snapshot, or {@code null} when there is nothing to blend against
     */
    public static FrontierSnapshot build(int[][] existingChunks, int bandBlocks) {
        if (existingChunks == null || existingChunks.length == 0 || bandBlocks <= 0) {
            return null;
        }
        int bandChunks = (bandBlocks + CHUNK_BLOCKS - 1) / CHUNK_BLOCKS;

        Map<Long, Short> distances = new HashMap<>();
        Deque<long[]> queue = new ArrayDeque<>();
        for (int[] chunk : existingChunks) {
            long key = key(chunk[0], chunk[1]);
            if (distances.putIfAbsent(key, (short) 0) == null) {
                queue.add(new long[] {chunk[0], chunk[1], 0});
            }
        }

        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxZ = Integer.MIN_VALUE;

        while (!queue.isEmpty()) {
            long[] cell = queue.poll();
            int x = (int) cell[0];
            int z = (int) cell[1];
            int step = (int) cell[2];
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minZ = Math.min(minZ, z);
            maxZ = Math.max(maxZ, z);
            if (step >= bandChunks) {
                continue;
            }
            int next = step + 1;
            for (int[] dir : DIRS) {
                int nx = x + dir[0];
                int nz = z + dir[1];
                Long nkey = key(nx, nz);
                Short previous = distances.get(nkey);
                if (previous != null && previous <= next) {
                    continue;
                }
                distances.put(nkey, (short) next);
                if (distances.size() > MAX_BAND_CELLS) {
                    throw new IllegalArgumentException(
                        "frontier band has more than " + MAX_BAND_CELLS
                            + " chunks; use a narrower blend band or migrate in smaller steps");
                }
                queue.add(new long[] {nx, nz, next});
            }
        }

        return new FrontierSnapshot(bandBlocks, distances, minX, maxX, minZ, maxZ);
    }

    /** Stable 2D chunk key. Public because the binder and status commands need it. */
    public static long key(int chunkX, int chunkZ) {
        return ((long) chunkX << 32) ^ (chunkZ & 0xFFFFFFFFL);
    }

    /**
     * Blend weight a chunk at these coordinates must use.
     *
     * <p>{@code 0.0} on top of existing terrain, rising to {@code 1.0} at the
     * band edge. Chunks with no existing terrain anywhere nearby are weight 1.0.
     */
    public double weight(int chunkX, int chunkZ) {
        Short steps = distances.get(key(chunkX, chunkZ));
        if (steps == null) {
            return 1.0;
        }
        return BlendWeight.weight((double) steps * CHUNK_BLOCKS, bandBlocks);
    }

    /** Whether this chunk lies in the band and therefore needs both generators. */
    public boolean needsBlend(int chunkX, int chunkZ) {
        return weight(chunkX, chunkZ) < 1.0;
    }

    /** Bounds of the band actually materialised, in chunks (inclusive). */
    public int minChunkX() {
        return minChunkX;
    }

    public int maxChunkX() {
        return maxChunkX;
    }

    public int minChunkZ() {
        return minChunkZ;
    }

    public int maxChunkZ() {
        return maxChunkZ;
    }

    /** Number of chunks in the band that need two generators. */
    public int blendChunkCount() {
        return distances.size();
    }

    /**
     * Chunks inside the band excluding the existing chunks themselves.
     *
     * <p>These are the only chunks that will ever evaluate two generators, so
     * this is the number the dry-run quotes as the extra cost.
     */
    public long interiorBandChunks() {
        long count = 0;
        for (Short steps : distances.values()) {
            if (steps > 0) {
                count++;
            }
        }
        return count;
    }

    /** One band cell: chunk coordinates plus distance in chunks. */
    public record Cell(int chunkX, int chunkZ, int steps) {
    }

    /** Every materialised cell, sorted for deterministic persistence. */
    public List<Cell> cells() {
        List<Cell> out = new ArrayList<>(distances.size());
        for (Map.Entry<Long, Short> entry : distances.entrySet()) {
            long key = entry.getKey();
            out.add(new Cell((int) (key >> 32), (int) key, entry.getValue()));
        }
        out.sort((a, b) -> a.chunkX() != b.chunkX()
            ? Integer.compare(a.chunkX(), b.chunkX())
            : Integer.compare(a.chunkZ(), b.chunkZ()));
        return out;
    }

    /**
     * Rebuilds a snapshot from persisted cells. This is the whole resume path:
     * because the cells are the only state, a restart cannot change a weight.
     */
    public static FrontierSnapshot fromCells(int bandBlocks, List<Cell> cells) {
        if (bandBlocks <= 0) {
            throw new IllegalArgumentException("bandBlocks must be positive");
        }
        if (cells == null || cells.isEmpty()) {
            throw new IllegalArgumentException("a frontier needs at least one cell");
        }
        int bandChunks = (bandBlocks + CHUNK_BLOCKS - 1) / CHUNK_BLOCKS;
        Map<Long, Short> map = new HashMap<>(cells.size() * 2);
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (Cell cell : cells) {
            if (cell.steps() < 0 || cell.steps() > bandChunks) {
                throw new IllegalArgumentException(
                    "frontier cell " + cell.chunkX() + "," + cell.chunkZ()
                        + " has step " + cell.steps() + " outside the band");
            }
            map.put(key(cell.chunkX(), cell.chunkZ()), (short) cell.steps());
            minX = Math.min(minX, cell.chunkX());
            maxX = Math.max(maxX, cell.chunkX());
            minZ = Math.min(minZ, cell.chunkZ());
            maxZ = Math.max(maxZ, cell.chunkZ());
        }
        return new FrontierSnapshot(bandBlocks, map, minX, maxX, minZ, maxZ);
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
        return "FrontierSnapshot[band=" + bandBlocks + " blocks, cells=" + distances.size()
            + ", x=" + minChunkX + ".." + maxChunkX + ", z=" + minChunkZ + ".." + maxChunkZ + "]";
    }
}
