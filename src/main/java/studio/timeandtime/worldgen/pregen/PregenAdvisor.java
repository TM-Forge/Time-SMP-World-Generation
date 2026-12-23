package studio.timeandtime.worldgen.pregen;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure planning math for {@code /twg pregen info}. The mod deliberately ships
 * no chunk-generation engine (see PLAN-worldgen.md §9); instead it prints the
 * exact Chunky command set an admin should run for this world, with chunk
 * counts and a disk estimate, so pregen stays a tool problem and not a second
 * generator.
 *
 * <p>Kept free of Minecraft types so it is unit-testable.
 */
public final class PregenAdvisor {
    /** Chunky's {@code radius} accepts blocks and works on whole chunks. */
    public static final int DEFAULT_RADIUS_BLOCKS = 2000;
    /**
     * Observed size range of a generated chunk in the contract world
     * (height 640, min_y -128): feature-complete chunks measured 1.6–5.2 KiB
     * at spawn (p50 2.7), structure-bearing chunks up to 8.9 KiB. The upper
     * bound keeps margin for mountainous / structure-dense regions, where far
     * more sections are non-empty. The old v8 constants (40–75 KiB) were for
     * a height-2112 world and over-estimate this one by roughly 5x.
     */
    public static final double KB_PER_CHUNK_LOW = 5.0;
    public static final double KB_PER_CHUNK_HIGH = 25.0;

    private PregenAdvisor() {
    }

    /**
     * Chunk count of Chunky's square shape for a block radius: the square spans
     * every chunk within {@code radius/16} chunks of the center chunk, so the
     * side is {@code 2*n+1} chunks wide.
     */
    public static long squareChunks(int radiusBlocks) {
        long half = Math.max(0, Math.floorDiv(radiusBlocks, 16));
        long side = 2L * half + 1L;
        return side * side;
    }

    public static long remainingChunks(long total, long existing) {
        return Math.max(0L, total - Math.max(0L, existing));
    }

    public static long estimateBytesLow(long chunks) {
        return (long) (chunks * KB_PER_CHUNK_LOW * 1024.0);
    }

    public static long estimateBytesHigh(long chunks) {
        return (long) (chunks * KB_PER_CHUNK_HIGH * 1024.0);
    }

    /** Human-readable size with binary units, e.g. {@code 3.6 GiB}. */
    public static String humanBytes(long bytes) {
        double value = Math.max(0L, bytes);
        String[] units = {"B", "KiB", "MiB", "GiB", "TiB"};
        int unit = 0;
        while (value >= 1024.0 && unit < units.length - 1) {
            value /= 1024.0;
            unit++;
        }
        return unit == 0 ? ((long) value) + " B" : String.format(java.util.Locale.ROOT, "%.1f %s", value, units[unit]);
    }

    /**
     * The Chunky command sequence for one dimension. {@code worldId} must be
     * the dimension id Chunky knows ({@code minecraft:overworld} for the
     * overworld of the running world).
     */
    public static List<String> chunkyCommands(String worldId, int centerX, int centerZ, int radiusBlocks, boolean square) {
        List<String> commands = new ArrayList<>();
        commands.add("/chunky world " + worldId);
        commands.add("/chunky center " + centerX + " " + centerZ);
        commands.add("/chunky radius " + radiusBlocks);
        commands.add("/chunky shape " + (square ? "square" : "circle"));
        commands.add("/chunky start");
        return commands;
    }

    /** Commands an admin uses to watch or stop the job. */
    public static List<String> chunkyControlCommands() {
        return List.of("/chunky progress", "/chunky pause", "/chunky continue", "/chunky cancel");
    }

    /**
     * MSPT ceiling to hand to Chunky. Chunky has no MSPT limit of its own, so
     * the guidance is the same number twg advertises for pregen load.
     */
    public static String msptAdvice(double maxMspt) {
        return "keep the server at or below " + maxMspt + " ms/tick while Chunky runs"
            + " (Chunky has no built-in throttle; pause it with /chunky pause if tick time climbs)";
    }
}
