package studio.timeandtime.worldgen.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.levelgen.Heightmap;
import studio.timeandtime.worldgen.guard.DataPin;
import studio.timeandtime.worldgen.pregen.PeakScanner;
import studio.timeandtime.worldgen.pregen.PregenAdvisor;
import studio.timeandtime.worldgen.pregen.RegionIndex;
import studio.timeandtime.worldgen.pregen.RegionPeakScan;
import studio.timeandtime.worldgen.pregen.WorldStorage;
import studio.timeandtime.worldgen.spec.TwgSpec;

/**
 * {@code /twg status|verify|pin|golden|peakcheck|pregen info} (permission
 * level 4 / owners) — the operator surface of the "world never gets cut"
 * system (decision D3, plan M4).
 *
 * <ul>
 *   <li>{@code status} — contract vs the live world, pin inventory, pregen state;</li>
 *   <li>{@code verify} — re-runs the data sha256 pin against the running jar;</li>
 *   <li>{@code pin} — writes the golden column and the peak pin into
 *       {@code spec/world.json} (dev workflow: run, then commit);</li>
 *   <li>{@code golden} — samples the fixed coordinates and compares them to
 *       the pinned heights (catches a schema/noise semantic change that
 *       leaves hashes intact);</li>
 *   <li>{@code peakcheck} — decodes saved heightmaps from disk and compares
 *       them to the pinned peak;</li>
 *   <li>{@code pregen info} — disk state plus the exact Chunky command set.</li>
 * </ul>
 */
public final class TwgCommand {
    /**
     * Fixed golden coordinates, all within the default 2000-block pregen
     * square so {@code /twg golden} reads chunks that are already on disk.
     * The set spans origin, cardinal reaches, diagonals and two asymmetric
     * points — a generator that shifts only far from spawn or only on one
     * axis still moves at least one sample.
     */
    static final int[][] GOLDEN_COORDS = {
        {0, 0}, {512, 0}, {-512, 0}, {0, 512}, {0, -512},
        {1024, 1024}, {-1024, 1024}, {1024, -1024}, {-1024, -1024},
        {1536, 0}, {0, 1536}, {-1536, 0}, {0, -1536},
        {1600, 1600}, {-1600, -1600}, {1379, -847},
    };

    private TwgCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(
            Commands.literal("twg")
                .requires(Commands.hasPermission(Commands.LEVEL_OWNERS))
                .then(Commands.literal("status").executes(TwgCommand::status))
                .then(Commands.literal("verify").executes(TwgCommand::verify))
                .then(Commands.literal("pin").executes(TwgCommand::pin))
                .then(Commands.literal("golden").executes(TwgCommand::golden))
                .then(Commands.literal("peakcheck").executes(TwgCommand::peakcheck))
                .then(Commands.literal("pregen")
                    .then(Commands.literal("info")
                        .executes(ctx -> pregenInfo(ctx, PregenAdvisor.DEFAULT_RADIUS_BLOCKS))
                        .then(Commands.argument("radius",
                                com.mojang.brigadier.arguments.IntegerArgumentType.integer(16))
                            .executes(ctx -> pregenInfo(ctx,
                                com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(
                                    ctx, "radius"))))))
        );
    }

    // ---------------------------------------------------------------- status

    private static int status(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();
        ServerLevel overworld = server.overworld();
        TwgSpec spec = TwgSpec.get();
        TwgSpec.Contract contract = spec.contract;
        List<String> lines = new ArrayList<>();

        lines.add("Time WorldGen status (spec schema " + spec.schema + ", " + spec.kernel + ")");
        lines.add("contract: min_y=" + contract.minY + " height=" + contract.height
            + " logical_height=" + contract.logicalHeight
            + " sea_level=" + contract.seaLevel + " top_y=" + contract.topY);
        boolean contractMatch = overworld.getMinY() == contract.minY
            && overworld.getHeight() == contract.height
            && overworld.getLogicalHeight() == contract.logicalHeight;
        lines.add("live: min_y=" + overworld.getMinY() + " height=" + overworld.getHeight()
            + " logical_height=" + overworld.getLogicalHeight()
            + " seed=" + overworld.getSeed()
            + (contractMatch ? "  [contract OK]" : "  [CONTRACT MISMATCH]"));

        try {
            DataPin.Result pin = DataPin.verify(DataPin.shippedDataFiles(), spec.manifest);
            lines.add("data pin: " + (pin.ok() ? "OK, " : "FAILED, ") + pin.describe());
        } catch (RuntimeException ex) {
            lines.add("data pin: FAILED (" + ex.getMessage() + ")");
        }

        if (spec.goldenPinned()) {
            TwgSpec.Golden golden = spec.golden;
            boolean seedMatch = golden.seed == overworld.getSeed();
            lines.add("golden: " + golden.points.size() + " point(s), seed=" + golden.seed
                + ", epsilon=" + golden.epsilon
                + (seedMatch ? "" : "  [SEED MISMATCH — run /twg golden on the pinned world]"));
        } else {
            lines.add("golden: not pinned (run /twg pin)");
        }
        if (spec.peakPinned()) {
            lines.add("peak: heightmap=" + spec.peak.heightmap
                + " at chunk (" + spec.peak.chunkX + ", " + spec.peak.chunkZ + "),"
                + " from " + spec.peak.chunks + " chunk(s)");
        } else {
            lines.add("peak: not pinned (run /twg pin after pregen)");
        }
        lines.add("heightmap bits: " + PeakScanner.bitsPerEntry(PeakScanner.HEIGHT)
            + " per entry (world height " + PeakScanner.HEIGHT + ", min_y "
            + PeakScanner.MIN_Y + ")");

        Path worldDir = server.getWorldPath(LevelResource.ROOT);
        Path overworldDir = WorldStorage.overworldDir(worldDir);
        RegionIndex.Summary onDisk = RegionIndex.scan(overworldDir);
        lines.add("pregen: " + onDisk.regionFiles() + " region file(s), "
            + onDisk.chunks() + " chunk(s), ~" + PregenAdvisor.humanBytes(onDisk.bytes())
            + " (radius seen ~" + onDisk.radiusBlocks() + " blocks)"
            + " | disk free " + PregenAdvisor.humanBytes(freeBytes(worldDir)));

        source.sendSuccess(() -> Component.literal(String.join("\n", lines)), false);
        return 1;
    }

    // ---------------------------------------------------------------- verify

    private static int verify(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        TwgSpec spec = TwgSpec.get();
        if (!spec.manifestPinned()) {
            source.sendFailure(Component.literal(
                "data pin: spec has no manifest — run tools/gen_datapin.py"));
            return 0;
        }
        try {
            DataPin.Result result = DataPin.verify(DataPin.shippedDataFiles(), spec.manifest);
            if (result.ok()) {
                source.sendSuccess(() -> Component.literal(result.describe()), false);
                return 1;
            }
            source.sendFailure(Component.literal(result.describe()));
            return 0;
        } catch (RuntimeException ex) {
            source.sendFailure(Component.literal("data pin: FAILED (" + ex.getMessage() + ")"));
            return 0;
        }
    }

    // ------------------------------------------------------------------- pin

    private static int pin(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();
        ServerLevel overworld = server.overworld();
        TwgSpec spec = TwgSpec.get();

        // golden column: fixed coordinates, live heights, current seed
        int epsilon = spec.golden != null ? spec.golden.epsilon : 0;
        List<TwgSpec.Point> points = new ArrayList<>();
        for (int[] coord : GOLDEN_COORDS) {
            int y = overworld.getHeight(Heightmap.Types.WORLD_SURFACE, coord[0], coord[1]);
            points.add(new TwgSpec.Point(coord[0], coord[1], y));
        }
        TwgSpec.Golden golden =
            new TwgSpec.Golden(overworld.getSeed(), epsilon, points);

        // peak pin: highest WORLD_SURFACE value in the chunks saved on disk
        Path worldDir = server.getWorldPath(LevelResource.ROOT);
        Path overworldDir = WorldStorage.overworldDir(worldDir);
        RegionPeakScan.Result scan = RegionPeakScan.scan(overworldDir, Integer.MIN_VALUE);
        if (scan.isEmpty()) {
            source.sendFailure(Component.literal(
                "pin FAILED: no saved chunks with heightmaps under " + overworldDir
                    + " — pregen first (/twg pregen info)"));
            return 0;
        }
        TwgSpec.Peak peak = new TwgSpec.Peak(
            scan.peakWorldSurface(), scan.peakChunkX(), scan.peakChunkZ(), scan.chunks());

        TwgSpec updated = spec.withGolden(golden).withPeak(peak);

        Path gameDir = FabricLoader.getInstance().getGameDir().toAbsolutePath().normalize();
        Path repoSpec = TwgSpec.repoSpecPath(gameDir);
        Path target = Files.isRegularFile(repoSpec) ? repoSpec
            : gameDir.resolve("twg-spec-world.json");
        try {
            TwgSpec.write(target, updated);
        } catch (Exception e) {
            source.sendFailure(Component.literal("pin FAILED: cannot write " + target
                + " (" + e.getMessage() + ")"));
            return 0;
        }

        List<String> lines = new ArrayList<>();
        lines.add("pinned " + points.size() + " golden point(s) for seed "
            + golden.seed + " (epsilon " + epsilon + ")");
        lines.add("pinned peak heightmap " + peak.heightmap + " at chunk ("
            + peak.chunkX + ", " + peak.chunkZ + ") from " + peak.chunks + " chunk(s)");
        lines.add("wrote " + target + " — commit spec/world.json to lock it");
        source.sendSuccess(() -> Component.literal(String.join("\n", lines)), false);
        return 1;
    }

    // ---------------------------------------------------------------- golden

    private static int golden(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        ServerLevel overworld = source.getServer().overworld();
        TwgSpec spec = TwgSpec.get();
        if (!spec.goldenPinned()) {
            source.sendFailure(Component.literal(
                "golden: not pinned yet — run /twg pin on the control-seed world"));
            return 0;
        }
        TwgSpec.Golden golden = spec.golden;
        if (golden.seed != overworld.getSeed()) {
            source.sendFailure(Component.literal(
                "golden: world seed " + overworld.getSeed() + " != pinned seed "
                    + golden.seed + " — golden columns are pinned to one control seed"));
            return 0;
        }

        List<String> mismatches = new ArrayList<>();
        for (TwgSpec.Point point : golden.points) {
            int live = overworld.getHeight(Heightmap.Types.WORLD_SURFACE, point.x, point.z);
            int delta = Math.abs(live - point.y);
            if (delta > golden.epsilon) {
                mismatches.add("(" + point.x + ", " + point.z + "): pinned y=" + point.y
                    + ", live y=" + live + ", delta=" + delta);
            }
        }

        List<String> lines = new ArrayList<>();
        lines.add("golden: " + golden.points.size() + " point(s), seed " + golden.seed
            + ", epsilon " + golden.epsilon);
        if (mismatches.isEmpty()) {
            lines.add("result: PASS — all heights within epsilon"
                + " (world shape unchanged since pin)");
            source.sendSuccess(() -> Component.literal(String.join("\n", lines)), false);
            return 1;
        }
        lines.add("result: FAIL — " + mismatches.size() + "/" + golden.points.size()
            + " point(s) moved:");
        lines.addAll(mismatches);
        source.sendFailure(Component.literal(String.join("\n", lines)));
        return 0;
    }

    // ------------------------------------------------------------- peakcheck

    private static int peakcheck(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();
        TwgSpec spec = TwgSpec.get();
        if (!spec.peakPinned()) {
            source.sendFailure(Component.literal(
                "peakcheck: no peak pinned — run /twg pin after pregen"));
            return 0;
        }

        Path worldDir = server.getWorldPath(LevelResource.ROOT);
        Path overworldDir = WorldStorage.overworldDir(worldDir);
        RegionPeakScan.Result result =
            RegionPeakScan.scan(overworldDir, spec.peak.heightmap);

        List<String> lines = new ArrayList<>();
        lines.add("Time WorldGen peakcheck (heightmaps decoded from saved chunks)");
        lines.add("heightmap bits: " + PeakScanner.bitsPerEntry(PeakScanner.HEIGHT)
            + " per entry (world height " + PeakScanner.HEIGHT + ")");
        lines.add("scanned: " + result.regionFiles() + " region file(s), "
            + result.chunks() + " chunk(s)");
        if (result.isEmpty()) {
            lines.add("FAIL: no saved chunks with heightmaps under " + overworldDir);
            source.sendFailure(Component.literal(String.join("\n", lines)));
            return 0;
        }
        lines.add("peak WORLD_SURFACE: " + result.peakWorldSurface()
            + " at chunk (" + result.peakChunkX() + ", " + result.peakChunkZ() + ")");
        lines.add("chunks at the pinned peak: " + result.chunksAtPeak());
        lines.add("pinned peak: " + spec.peak.heightmap);

        boolean ok = true;
        if (result.peakWorldSurface() > spec.peak.heightmap) {
            lines.add("FAIL: saved terrain exceeds the pinned peak ("
                + result.peakWorldSurface() + " > " + spec.peak.heightmap + ")");
            ok = false;
        }
        if (result.peakWorldSurface() == Integer.MIN_VALUE) {
            lines.add("FAIL: no chunk carried a WORLD_SURFACE heightmap");
            ok = false;
        }
        if (result.peakWorldSurface() < spec.peak.heightmap) {
            lines.add("WARN: saved terrain has not reached the pinned peak yet"
                + " — generate closer to chunk (" + spec.peak.chunkX + ", "
                + spec.peak.chunkZ + ")");
        }
        lines.add(ok ? "result: OK" : "result: FAILED");
        if (ok) {
            source.sendSuccess(() -> Component.literal(String.join("\n", lines)), false);
            return 1;
        }
        source.sendFailure(Component.literal(String.join("\n", lines)));
        return 0;
    }

    // ------------------------------------------------------------ pregen info

    private static int pregenInfo(CommandContext<CommandSourceStack> ctx, int radiusBlocks) {
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();
        Path worldDir = server.getWorldPath(LevelResource.ROOT);
        Path overworldDir = WorldStorage.overworldDir(worldDir);
        RegionIndex.Summary onDisk = RegionIndex.scan(overworldDir);

        long total = PregenAdvisor.squareChunks(radiusBlocks);
        long remaining = PregenAdvisor.remainingChunks(total, onDisk.chunks());

        List<String> lines = new ArrayList<>();
        lines.add("pregen info (radius " + radiusBlocks + " blocks, square)");
        lines.add("on disk: " + onDisk.regionFiles() + " region file(s), "
            + onDisk.chunks() + " chunk(s), ~" + PregenAdvisor.humanBytes(onDisk.bytes())
            + " (radius seen ~" + onDisk.radiusBlocks() + " blocks)");
        lines.add("target: " + total + " chunk(s), remaining ~" + remaining
            + " (" + PregenAdvisor.humanBytes(PregenAdvisor.estimateBytesLow(remaining))
            + " – " + PregenAdvisor.humanBytes(PregenAdvisor.estimateBytesHigh(remaining)) + ")");
        lines.add("disk free: " + PregenAdvisor.humanBytes(freeBytes(worldDir)));
        lines.add("run Chunky:");
        lines.addAll(PregenAdvisor.chunkyCommands("minecraft:overworld", 0, 0, radiusBlocks, true));
        lines.add("watch: " + String.join(" ", PregenAdvisor.chunkyControlCommands()));
        lines.add(PregenAdvisor.msptAdvice(45.0));
        source.sendSuccess(() -> Component.literal(String.join("\n", lines)), false);
        return 1;
    }

    private static long freeBytes(Path dir) {
        try {
            return Files.getFileStore(dir).getUnallocatedSpace();
        } catch (Exception e) {
            return 0L;
        }
    }
}
