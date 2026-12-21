package studio.timeandtime.worldgen.command;

import com.mojang.brigadier.CommandDispatcher;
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
import studio.timeandtime.worldgen.kernel.SpecBundle;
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
        int expected = pin == null ? 2048 : pin.peakHeightmap();
        int ceiling = pin == null ? 2047 : pin.buildTopY();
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
