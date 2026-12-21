package studio.timeandtime.worldgen.command;

import com.mojang.brigadier.CommandDispatcher;
import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.MinecraftServer;
import studio.timeandtime.worldgen.boot.TwgRuntime;
import studio.timeandtime.worldgen.config.TwgConfig;
import studio.timeandtime.worldgen.kernel.Bundles;
import studio.timeandtime.worldgen.kernel.KernelEvaluator;
import studio.timeandtime.worldgen.kernel.SpecBundle;
import studio.timeandtime.worldgen.migrate.BlendWeight;
import studio.timeandtime.worldgen.migrate.FrontierSnapshot;
import studio.timeandtime.worldgen.migrate.FrontierStore;
import studio.timeandtime.worldgen.migrate.MigrationPlan;
import studio.timeandtime.worldgen.pin.PinDatapackWriter;
import studio.timeandtime.worldgen.pin.PinStore;
import studio.timeandtime.worldgen.pin.WorldPin;
import studio.timeandtime.worldgen.pregen.PeakScanner;
import studio.timeandtime.worldgen.pregen.PregenAdvisor;
import studio.timeandtime.worldgen.pregen.RegionIndex;
import studio.timeandtime.worldgen.pregen.RegionPeakScan;
import studio.timeandtime.worldgen.pregen.WorldStorage;

/**
 * {@code /twg status|bundles|verify} (permission level 4 / owners).
 * Read-only diagnostics for M3; migrate/pregen commands are later milestones.
 */
public final class TwgCommand {
    private TwgCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(
            Commands.literal("twg")
                .requires(Commands.hasPermission(Commands.LEVEL_OWNERS))
                .then(Commands.literal("status").executes(TwgCommand::status))
                .then(Commands.literal("bundles").executes(TwgCommand::bundles))
                .then(Commands.literal("verify").executes(TwgCommand::verify))
                .then(Commands.literal("peakcheck")
                    .executes(TwgCommand::peakcheck))
                .then(Commands.literal("pregen")
                    .executes(ctx -> pregenInfo(ctx, PregenAdvisor.DEFAULT_RADIUS_BLOCKS))
                    .then(Commands.literal("info")
                        .executes(ctx -> pregenInfo(ctx, PregenAdvisor.DEFAULT_RADIUS_BLOCKS))
                        .then(Commands.argument("radius", com.mojang.brigadier.arguments.IntegerArgumentType.integer(16))
                            .executes(ctx -> pregenInfo(
                                ctx,
                                com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "radius"))))))
                .then(Commands.literal("migrate")
                    .executes(TwgCommand::migrateStatus)
                    .then(Commands.literal("status").executes(TwgCommand::migrateStatus))
                    .then(Commands.literal("cancel").executes(TwgCommand::migrateCancel))
                    .then(Commands.argument("bundle", com.mojang.brigadier.arguments.StringArgumentType.word())
                        .executes(ctx -> migrateStart(ctx, false, -1))
                        .then(Commands.literal("dry-run").executes(ctx -> migrateStart(ctx, true, -1)))
                        .then(Commands.literal("blend")
                            .then(Commands.argument("blocks",
                                    com.mojang.brigadier.arguments.IntegerArgumentType.integer(256, 32768))
                                .executes(ctx -> migrateStart(ctx, false,
                                    com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "blocks")))
                                .then(Commands.literal("dry-run").executes(ctx -> migrateStart(ctx, true,
                                    com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "blocks"))))))))
        );
    }

    private static int status(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();
        ServerLevel overworld = server.overworld();
        List<String> lines = new ArrayList<>();
        lines.add("Time WorldGen status");
        TwgConfig config = TwgRuntime.config();
        lines.add("config: " + (config == null ? "not loaded" : (config.enabled() ? "enabled" : "disabled")
            + " defaultBundle=" + config.defaultBundle() + " blendBlocks=" + config.blendBlocks()));
        PinStore.Result boot = TwgRuntime.bootResult();
        if (boot == null) {
            lines.add("boot: (preLaunch result unavailable)");
        } else {
            lines.add("boot: " + boot.kind() + " world=" + boot.worldName() + " dir=" + boot.worldDir());
            lines.add("boot.message: " + boot.message());
            for (String warning : boot.warnings()) {
                lines.add("warning: " + warning);
            }
            WorldPin pin = boot.pin();
            if (pin != null) {
                lines.add("pin: bundle=" + pin.bundle() + " manifest=" + shortHash(pin.manifestSha256())
                    + " mc_tested=" + pin.mcTested());
                lines.add("pin.height: min_y=" + pin.minY() + " height=" + pin.height()
                    + " logical_height=" + pin.logicalHeight() + " terrain_max_y=" + pin.terrainMaxY()
                    + " peak_heightmap=" + pin.peakHeightmap() + " build_top_y=" + pin.buildTopY());
            } else {
                lines.add("pin: none (legacy)");
            }
        }
        lines.add("world: " + overworld.dimension().identifier()
            + " min_y=" + overworld.getMinY()
            + " height=" + overworld.getHeight()
            + " logical_height=" + overworld.getLogicalHeight()
            + " max_y=" + overworld.getMaxY()
            + " seed=" + overworld.getSeed());
        boolean matches = boot != null && boot.pin() != null
            && boot.pin().minY() == overworld.getMinY()
            && boot.pin().height() == overworld.getHeight()
            && boot.pin().logicalHeight() == overworld.getLogicalHeight();
        lines.add("height_match: " + matches);
        // Structure inventory of the pinned bundle. Without this a world that
        // loaded zero structures looks identical to a healthy one in /twg
        // status, which is how "declared but never generating" hides.
        if (boot != null && boot.pin() != null) {
            try {
                SpecBundle bundle = Bundles.require(boot.pin().bundle());
                JsonObject table = bundle.structures();
                int defs = table != null && table.has("structures")
                    ? table.getAsJsonObject("structures").size() : 0;
                int sets = table != null && table.has("structure_sets")
                    ? table.getAsJsonObject("structure_sets").size() : 0;
                lines.add("structures: " + defs + " structures in " + sets
                    + " sets (bundle " + bundle.id() + ")");
            } catch (RuntimeException ex) {
                lines.add("structures: unavailable (" + ex.getMessage() + ")");
            }
        }
        Path worldDir = boot == null ? null : boot.worldDir();
        Path overworldDir = worldDir == null ? null : WorldStorage.overworldDir(worldDir);
        RegionIndex.Summary onDisk = overworldDir == null ? RegionIndex.Summary.EMPTY : RegionIndex.scan(overworldDir);
        lines.add("pregen/frontier: " + onDisk.regionFiles() + " regions, " + onDisk.chunks()
            + " chunks, ~" + PregenAdvisor.humanBytes(onDisk.bytes())
            + " (radius seen ~" + onDisk.radiusBlocks() + " blocks)"
            + " | disk free " + PregenAdvisor.humanBytes(worldDir == null ? 0L : freeBytesOf(worldDir)));
        lines.add("pregen/tool: Chunky (see /twg pregen info <radius>)");
        source.sendSuccess(() -> Component.literal(String.join("\n", lines)), false);
        return 1;
    }

    private static int bundles(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        List<String> lines = new ArrayList<>();
        lines.add("Time WorldGen bundles in jar:");
        try {
            Map<String, SpecBundle> available = Bundles.available();
            for (SpecBundle spec : available.values()) {
                lines.add("- " + spec.id() + " namespace=" + spec.namespace()
                    + " origin=" + spec.manifest().get("origin").getAsString()
                    + " mc_tested=" + spec.manifest().get("mc_tested").getAsString()
                    + " manifest=" + shortHash(spec.manifestSha256()));
                lines.add("  height: min_y=" + spec.minY() + " height=" + spec.height()
                    + " logical_height=" + spec.logicalHeight() + " terrain_max_y=" + spec.terrainMaxY()
                    + " peak_heightmap=" + spec.peakHeightmap() + " build_top_y=" + spec.buildTopY());
                lines.add("  files: " + spec.manifest().getAsJsonObject("files").size() + " (hash verified)");
            }
            lines.add("latest: " + Bundles.latest());
        } catch (RuntimeException e) {
            lines.add("FAILED: " + e.getMessage());
            source.sendFailure(Component.literal(String.join("\n", lines)));
            return 0;
        }
        source.sendSuccess(() -> Component.literal(String.join("\n", lines)), false);
        return 1;
    }

    private static int verify(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        List<String> lines = new ArrayList<>();
        List<String> failures = new ArrayList<>();
        lines.add("Time WorldGen verify");
        try {
            Bundles.available();
            lines.add("bundles: OK (" + Bundles.ids() + ", hashes verified)");
        } catch (RuntimeException e) {
            failures.add("bundle load failed: " + e.getMessage());
        }
        PinStore.Result boot = TwgRuntime.bootResult();
        if (boot == null) {
            failures.add("boot state missing (preLaunch did not run?)");
        } else if (boot.pin() == null) {
            lines.add("pin: none (" + boot.kind() + ")");
        } else {
            WorldPin pin = boot.pin();
            Path worldDir = boot.worldDir();
            spec: {
                SpecBundle spec = Bundles.find(pin.bundle());
                if (spec == null) {
                    failures.add("pin bundle '" + pin.bundle() + "' not present in jar");
                    break spec;
                }
                for (String issue : PinStore.verifyWorld(worldDir, pin, spec)) {
                    failures.add(issue);
                }
                List<String> repoIssues = PinDatapackWriter.verify(worldDir, pin);
                for (String issue : repoIssues) {
                    if (!failures.contains(issue)) {
                        failures.add(issue);
                    }
                }
            }
            lines.add("pin: world=" + boot.worldName() + " bundle=" + pin.bundle()
                + " manifest=" + shortHash(pin.manifestSha256()));
        }
        if (failures.isEmpty()) {
            lines.add("result: OK");
            source.sendSuccess(() -> Component.literal(String.join("\n", lines)), false);
            return 1;
        }
        lines.add("result: FAILED (" + failures.size() + ")");
        for (String failure : failures) {
            lines.add("- " + failure);
        }
        source.sendFailure(Component.literal(String.join("\n", lines)));
        return 0;
    }

    private static int peakcheck(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();
        ServerLevel overworld = server.overworld();
        PinStore.Result boot = TwgRuntime.bootResult();
        Path worldDir = boot == null ? null : boot.worldDir();

        List<String> lines = new ArrayList<>();
        lines.add("Time WorldGen peakcheck (reads heightmaps from saved chunks on disk)");
        lines.add("heightmap bits: " + PeakScanner.bitsPerEntry(PeakScanner.HEIGHT)
            + " per entry (world height " + PeakScanner.HEIGHT + ")");
        lines.add("live dimension: min_y=" + overworld.getMinY() + " height=" + overworld.getHeight());
        if (worldDir == null) {
            lines.add("FAIL: no world directory; boot result unavailable");
            source.sendFailure(Component.literal(String.join("\n", lines)));
            return 0;
        }

        Path overworldDir = WorldStorage.overworldDir(worldDir);
        RegionPeakScan.Result result = RegionPeakScan.scan(overworldDir);
        lines.add("scanned: " + result.regionFiles() + " region file(s), " + result.chunks() + " chunk(s)");
        if (result.isEmpty()) {
            lines.add("FAIL: no saved chunks to check — run /twg pregen info and generate first");
            source.sendFailure(Component.literal(String.join("\n", lines)));
            return 0;
        }

        WorldPin pin = boot.pin();
        int expected = pin == null ? PeakScanner.PEAK_HEIGHTMAP : pin.peakHeightmap();
        int ceiling = pin == null ? PeakScanner.PEAK_HEIGHTMAP - 1 : pin.buildTopY();
        lines.add("peak WORLD_SURFACE: " + result.peakWorldSurface()
            + " at chunk (" + result.peakChunkX() + ", " + result.peakChunkZ() + ")");
        lines.add("chunks at the peak: " + result.chunksAtOrAbove147());
        lines.add("expected peak: " + expected + " (build_top_y " + ceiling + ")");

        boolean ok = true;
        if (result.peakWorldSurface() > expected) {
            lines.add("FAIL: a heightmap exceeds the pinned peak (" + result.peakWorldSurface() + " > " + expected + ")");
            ok = false;
        }
        if (result.peakWorldSurface() == Integer.MIN_VALUE) {
            lines.add("FAIL: no chunk carried a WORLD_SURFACE heightmap");
            ok = false;
        }
        if (result.chunksAtOrAbove147() == 0) {
            lines.add("WARN: no saved chunk reaches the peak yet — generate closer to the summit to confirm the contract");
        }
        lines.add(ok ? "result: OK" : "result: FAILED");
        if (ok) {
            source.sendSuccess(() -> Component.literal(String.join("\n", lines)), false);
            return 1;
        }
        source.sendFailure(Component.literal(String.join("\n", lines)));
        return 0;
    }

    /** {@code /twg migrate} and {@code /twg migrate status}: is a blend in progress? */
    private static int migrateStatus(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        List<String> lines = new ArrayList<>();
        lines.add("Time WorldGen migrate status");
        PinStore.Result boot = TwgRuntime.bootResult();
        Path worldDir = boot == null ? null : boot.worldDir();
        if (worldDir == null) {
            lines.add("FAIL: no world directory; boot result unavailable");
            source.sendFailure(Component.literal(String.join("\n", lines)));
            return 0;
        }
        MigrationPlan.CancelCheck check;
        try {
            FrontierStore.State state = FrontierStore.read(worldDir);
            if (state == null) {
                lines.add("migration: none (this world is pinned to "
                    + (boot.pin() == null ? "no bundle" : boot.pin().bundle())
                    + " and is not being migrated)");
                lines.add("next: /twg migrate <bundle> dry-run");
                source.sendSuccess(() -> Component.literal(String.join("\n", lines)), false);
                return 1;
            }
            FrontierStore.Info info = state.info();
            FrontierSnapshot frontier = state.frontier();
            lines.add("migration: " + info.fromBundle() + " -> " + info.toBundle()
                + " (started " + info.createdMc() + ")");
            lines.add("band: " + info.bandBlocks() + " blocks, "
                + frontier.blendChunkCount() + " cells, "
                + frontier.interiorBandChunks() + " chunks still to generate");
            lines.add("bounds: chunk x " + frontier.minChunkX() + ".." + frontier.maxChunkX()
                + ", z " + frontier.minChunkZ() + ".." + frontier.maxChunkZ());

            Path overworldDir = WorldStorage.overworldDir(worldDir);
            int[][] present = RegionIndex.chunkCoordinates(overworldDir);
            check = MigrationPlan.cancelAllowed(frontier, present);
            lines.add("cancel: " + (check.allowed()
                ? "allowed (" + check.reason() + ")"
                : "not allowed (" + check.reason() + ")"));
        } catch (RuntimeException e) {
            lines.add("FAIL: " + e.getMessage());
            source.sendFailure(Component.literal(String.join("\n", lines)));
            return 0;
        }
        source.sendSuccess(() -> Component.literal(String.join("\n", lines)), false);
        return 1;
    }

    /** {@code /twg migrate cancel}: only before the blended generator has run. */
    private static int migrateCancel(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        List<String> lines = new ArrayList<>();
        lines.add("Time WorldGen migrate cancel");
        PinStore.Result boot = TwgRuntime.bootResult();
        Path worldDir = boot == null ? null : boot.worldDir();
        if (worldDir == null) {
            lines.add("FAIL: no world directory; boot result unavailable");
            source.sendFailure(Component.literal(String.join("\n", lines)));
            return 0;
        }
        FrontierStore.State state;
        try {
            state = FrontierStore.read(worldDir);
        } catch (RuntimeException e) {
            lines.add("FAIL: " + e.getMessage());
            source.sendFailure(Component.literal(String.join("\n", lines)));
            return 0;
        }
        if (state == null) {
            lines.add("nothing to cancel: no migration is in progress");
            source.sendSuccess(() -> Component.literal(String.join("\n", lines)), false);
            return 1;
        }
        Path overworldDir = WorldStorage.overworldDir(worldDir);
        MigrationPlan.CancelCheck check =
            MigrationPlan.cancelAllowed(state.frontier(), RegionIndex.chunkCoordinates(overworldDir));
        if (!check.allowed()) {
            // Forward is the only consistent direction once band chunks exist:
            // the world is now part old, part blended, and removing the frontier
            // would leave a region nobody can regenerate or repair.
            lines.add("REFUSED: " + check.reason());
            lines.add("to finish: keep generating until every band chunk exists,"
                + " then the frontier clears itself");
            source.sendFailure(Component.literal(String.join("\n", lines)));
            return 0;
        }
        FrontierStore.clear(worldDir);
        lines.add("cancelled: the " + state.info().fromBundle() + " -> " + state.info().toBundle()
            + " blend is removed and the world stays on " + state.info().fromBundle());
        lines.add("note: the pin was never changed, so no chunk was written by the new bundle");
        source.sendSuccess(() -> Component.literal(String.join("\n", lines)), false);
        return 1;
    }

    /**
     * {@code /twg migrate <bundle> [blend <n>] [dry-run]}.
     *
     * <p>A dry run only measures and reports. A real run writes the frontier and
     * refuses to continue if the measured seam would step too far, so a migration
     * that cannot be smooth is stopped before a single chunk is generated.
     */
    private static int migrateStart(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx,
                                    boolean dryRun, int blendBlocks) {
        CommandSourceStack source = ctx.getSource();
        List<String> lines = new ArrayList<>();
        String target = com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "bundle");
        lines.add("Time WorldGen migrate" + (dryRun ? " (dry run)" : ""));

        PinStore.Result boot = TwgRuntime.bootResult();
        Path worldDir = boot == null ? null : boot.worldDir();
        if (boot == null || boot.pin() == null || worldDir == null) {
            lines.add("FAIL: no pinned world; migrate only applies to a world already on a bundle");
            source.sendFailure(Component.literal(String.join("\n", lines)));
            return 0;
        }
        WorldPin pin = boot.pin();
        String fromBundle = pin.bundle();
        String toBundle;
        try {
            toBundle = Bundles.resolveName(target);
        } catch (RuntimeException e) {
            toBundle = target;
        }
        SpecBundle targetSpec = Bundles.find(toBundle);
        if (targetSpec == null) {
            lines.add("FAIL: bundle '" + toBundle + "' is not in this jar (have: " + Bundles.ids() + ")");
            source.sendFailure(Component.literal(String.join("\n", lines)));
            return 0;
        }
        SpecBundle fromSpec = Bundles.find(fromBundle);
        if (fromSpec == null) {
            lines.add("FAIL: the pinned bundle '" + fromBundle + "' is no longer in this jar");
            source.sendFailure(Component.literal(String.join("\n", lines)));
            return 0;
        }
        if (toBundle.equals(fromBundle)) {
            lines.add("refused: the world is already pinned to " + fromBundle);
            source.sendFailure(Component.literal(String.join("\n", lines)));
            return 0;
        }

        // Height contract must match, or existing chunks and new ones would
        // disagree about where the world starts and ends.
        int band = blendBlocks > 0 ? blendBlocks : (TwgRuntime.config() == null
            ? BlendWeight.DEFAULT_BAND_BLOCKS : TwgRuntime.config().blendBlocks());
        lines.add("world: " + boot.worldName() + " bundle " + fromBundle + " -> " + toBundle);
        lines.add("height: from " + fromSpec.height() + " (min_y " + fromSpec.minY() + ")"
            + " -> to " + targetSpec.height() + " (min_y " + targetSpec.minY() + ")");
        if (fromSpec.height() != targetSpec.height() || fromSpec.minY() != targetSpec.minY()) {
            lines.add("refused: the two bundles disagree on world height;"
                + " that is a new world, not a migration");
            source.sendFailure(Component.literal(String.join("\n", lines)));
            return 0;
        }

        Path overworldDir = WorldStorage.overworldDir(worldDir);
        int[][] existing = RegionIndex.chunkCoordinates(overworldDir);

        // Measure the seam against the chunks that exist, not a guess.
        KernelEvaluator fromKernel = new KernelEvaluator(fromSpec, overworldDirSeed(source));
        KernelEvaluator toKernel = new KernelEvaluator(targetSpec, overworldDirSeed(source));
        MigrationPlan.Measure measure =
            MigrationPlan.measureHeightDelta(fromKernel, toKernel, existing, MEASURE_LIMIT);
        lines.add("measured seam: max " + String.format(java.util.Locale.ROOT, "%.1f", measure.maxHeightDelta())
            + " blocks (mean " + String.format(java.util.Locale.ROOT, "%.1f", measure.meanHeightDelta())
            + ") over " + measure.samples() + " sampled chunks"
            + "; worst at block (" + measure.worstAtX() + ", " + measure.worstAtZ() + ")");

        MigrationPlan.Report report = MigrationPlan.dryRun(
            fromBundle, toBundle, existing, band, measure.maxHeightDelta());
        lines.addAll(report.lines());

        if (!report.meetsCriterion()) {
            lines.add(dryRun
                ? "dry run only: nothing was written"
                : "refused: nothing was written; widen the band or fix the bundles first");
            source.sendFailure(Component.literal(String.join("\n", lines)));
            return 0;
        }
        if (dryRun) {
            lines.add("dry run only: nothing was written."
                + " Run without 'dry-run' to start.");
            source.sendSuccess(() -> Component.literal(String.join("\n", lines)), false);
            return 1;
        }

        // Refuse to start a second migration on top of a live one: two frontiers
        // would each claim the same band.
        FrontierStore.State existingState;
        try {
            existingState = FrontierStore.read(worldDir);
        } catch (RuntimeException e) {
            lines.add("FAIL: " + e.getMessage());
            source.sendFailure(Component.literal(String.join("\n", lines)));
            return 0;
        }
        if (existingState != null) {
            lines.add("refused: a migration from " + existingState.info().fromBundle()
                + " to " + existingState.info().toBundle() + " is already in progress"
                + " (band " + existingState.info().bandBlocks() + " blocks)");
            lines.add("use /twg migrate cancel to abandon it, or /twg migrate status to inspect it");
            source.sendFailure(Component.literal(String.join("\n", lines)));
            return 0;
        }

        FrontierSnapshot frontier = FrontierSnapshot.build(existing, band);
        if (frontier == null) {
            lines.add("refused: the world has no chunks to blend against");
            source.sendFailure(Component.literal(String.join("\n", lines)));
            return 0;
        }
        FrontierStore.Info info = new FrontierStore.Info(
            fromBundle, toBundle, band, pin.mcTested(), System.currentTimeMillis());
        FrontierStore.write(worldDir, info, frontier);
        lines.add("started: frontier written to " + FrontierStore.REL_PATH
            + " (" + frontier.blendChunkCount() + " cells)");
        lines.add("the pin is unchanged until the blend completes;"
            + " /twg migrate status tracks progress");
        source.sendSuccess(() -> Component.literal(String.join("\n", lines)), false);
        return 1;
    }

    /** Sample budget for the seam measurement: enough to find the worst column fast. */
    private static final int MEASURE_LIMIT = 512;

    private static long overworldDirSeed(CommandSourceStack source) {
        return source.getServer().overworld().getSeed();
    }

    private static int pregenInfo(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx, int radiusBlocks) {
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();
        ServerLevel overworld = server.overworld();
        TwgConfig config = TwgRuntime.config();
        double maxMspt = config == null ? 38.0 : config.pregenMaxMspt();
        int minFreeGb = config == null ? 40 : config.pregenMinFreeDiskGb();

        PinStore.Result boot = TwgRuntime.bootResult();
        String worldLabel = boot == null ? WorldPin.SCHEMA + "" : boot.worldName();
        Path worldDir = boot == null ? null : boot.worldDir();
        Path overworldDir = worldDir == null ? null : WorldStorage.overworldDir(worldDir);
        RegionIndex.Summary existing = overworldDir == null ? RegionIndex.Summary.EMPTY : RegionIndex.scan(overworldDir);

        long total = PregenAdvisor.squareChunks(radiusBlocks);
        long remaining = PregenAdvisor.remainingChunks(total, existing.chunks());
        long freeBytes = worldDir == null ? 0L : freeBytesOf(worldDir);
        long reserveBytes = (long) minFreeGb * 1024L * 1024L * 1024L;

        List<String> lines = new ArrayList<>();
        lines.add("Time WorldGen pregen plan (twg ships no pregen engine; Chunky does the work)");
        lines.add("world: " + worldLabel + " dim=" + overworld.dimension().identifier()
            + " min_y=" + overworld.getMinY() + " height=" + overworld.getHeight());
        lines.add("radius: " + radiusBlocks + " blocks = " + total + " chunks"
            + " (square shape; Chunky radius is also in blocks)");
        lines.add("already on disk: " + existing.regionFiles() + " region files, " + existing.chunks()
            + " chunks, ~" + PregenAdvisor.humanBytes(existing.bytes())
            + " (radius seen ~" + existing.radiusBlocks() + " blocks)");
        lines.add("still to generate: " + remaining + " chunks, estimated +"
            + PregenAdvisor.humanBytes(PregenAdvisor.estimateBytesLow(remaining)) + " .. "
            + PregenAdvisor.humanBytes(PregenAdvisor.estimateBytesHigh(remaining)));
        lines.add("disk: " + PregenAdvisor.humanBytes(freeBytes) + " free"
            + (freeBytes < reserveBytes
                ? " — BELOW the " + minFreeGb + " GiB reserve (" + TwgConfig.PREGEN_MIN_FREE_DISK_GB + "); free space first"
                : " (reserve " + minFreeGb + " GiB, OK)"));
        lines.add("load: " + PregenAdvisor.msptAdvice(maxMspt));
        lines.add("run these in order (console or /):");
        BlockPos spawn = server.getRespawnData().pos();
        int index = 1;
        for (String command : PregenAdvisor.chunkyCommands(
            overworld.dimension().identifier().toString(), spawn.getX(), spawn.getZ(), radiusBlocks, true)) {
            lines.add("  " + index++ + ". " + command);
        }
        lines.add("control: " + String.join(" | ", PregenAdvisor.chunkyControlCommands()));
        lines.add("note: Chunky and any other pregen both load chunks, so run one at a time.");
        source.sendSuccess(() -> Component.literal(String.join("\n", lines)), false);
        return 1;
    }

    private static long freeBytesOf(Path path) {
        Path probe = path;
        while (probe != null && !java.nio.file.Files.exists(probe)) {
            probe = probe.getParent();
        }
        if (probe == null) {
            return 0L;
        }
        try {
            return java.nio.file.Files.getFileStore(probe).getUsableSpace();
        } catch (java.io.IOException e) {
            return 0L;
        }
    }

    private static String shortHash(String hash) {
        if (hash == null) {
            return "-";
        }
        return hash.length() <= 16 ? hash : hash.substring(0, 16) + "...";
    }
}
