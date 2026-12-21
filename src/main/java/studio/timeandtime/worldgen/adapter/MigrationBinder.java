package studio.timeandtime.worldgen.adapter;

import java.nio.file.Path;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.slf4j.Logger;
import studio.timeandtime.worldgen.boot.TwgRuntime;
import studio.timeandtime.worldgen.kernel.Bundles;
import studio.timeandtime.worldgen.kernel.KernelEvaluator;
import studio.timeandtime.worldgen.kernel.SpecBundle;
import studio.timeandtime.worldgen.migrate.BlendKernel;
import studio.timeandtime.worldgen.migrate.FrontierSnapshot;
import studio.timeandtime.worldgen.migrate.FrontierStore;
import studio.timeandtime.worldgen.migrate.MigrationPlan;
import studio.timeandtime.worldgen.pin.PinStore;
import studio.timeandtime.worldgen.pregen.RegionIndex;
import studio.timeandtime.worldgen.pregen.WorldStorage;

/**
 * Wires a saved migration into the live overworld generator at server start, and
 * ends it once the band is complete.
 *
 * <p>This is the piece that makes {@code /twg migrate} do anything. Everything
 * else — the frontier, the weights, the blended kernel — is pure Java that a test
 * can call; without this binder the generator would keep producing single-bundle
 * terrain forever while the state file sat there claiming otherwise. That failure
 * mode is silent, which is exactly why the binder is explicit and logs what it
 * did.
 *
 * <p>Two things it refuses to do:
 *
 * <ul>
 *   <li><b>Blend without a frontier.</b> No state file means no blend, which is the
 *       normal case for a world that was created as {@code twg}.
 *   <li><b>Blend a bundle the jar does not have.</b> A world migrated on an older
 *       build and then opened on a newer one must fail loudly rather than silently
 *       generate the new bundle everywhere.
 * </ul>
 */
public final class MigrationBinder {
    private MigrationBinder() {
    }

    /**
     * Attaches the migration, if any, to the overworld generator.
     *
     * @return a one-line description of what happened, for the boot log
     */
    public static String attach(MinecraftServer server, Logger log) {
        PinStore.Result boot = TwgRuntime.bootResult();
        if (boot == null || boot.worldDir() == null) {
            return "no boot state; migration not checked";
        }
        Path worldDir = boot.worldDir();

        FrontierStore.State state;
        try {
            state = FrontierStore.read(worldDir);
        } catch (RuntimeException e) {
            // A corrupt frontier is not something to paper over: generating with the
            // wrong weights leaves a seam nobody can detect afterwards.
            log.error("Time WorldGen: refusing to start the world, frontier state is corrupt: {}",
                e.getMessage());
            throw e;
        }
        if (state == null) {
            return "no migration in progress";
        }

        FrontierStore.Info info = state.info();
        FrontierSnapshot frontier = state.frontier();

        ChunkGenerator generator = server.overworld().getChunkSource().getGenerator();
        if (!(generator instanceof FrozenChunkGenerator frozen)) {
            return "migration '" + info.fromBundle() + " -> " + info.toBundle()
                + "' is pending but the overworld does not use the twg generator; not attaching";
        }
        if (frozen.migrating()) {
            return "migration already attached";
        }

        SpecBundle fromSpec = Bundles.find(info.fromBundle());
        SpecBundle toSpec = Bundles.find(info.toBundle());
        if (fromSpec == null || toSpec == null) {
            String missing = fromSpec == null ? info.fromBundle() : info.toBundle();
            // Generating with the wrong side of a half-present migration would write
            // new-bundle terrain inside the old world with no blend at all.
            String message = "migration needs bundle '" + missing + "', which this build does not ship";
            log.error("Time WorldGen: {}", message);
            throw new IllegalStateException(message);
        }

        long seed = server.overworld().getSeed();
        BlendKernel kernel = new BlendKernel(
            new KernelEvaluator(fromSpec, seed), new KernelEvaluator(toSpec, seed));
        frozen.attachMigration(kernel, frontier);

        Path overworldDir = WorldStorage.overworldDir(worldDir);
        MigrationPlan.CancelCheck check =
            MigrationPlan.cancelAllowed(frontier, RegionIndex.chunkCoordinates(overworldDir));

        String summary = "migration attached: " + info.fromBundle() + " -> " + info.toBundle()
            + " band=" + info.bandBlocks() + " blocks"
            + " cells=" + frontier.blendChunkCount()
            + " remaining=" + frontier.interiorBandChunks()
            + (check.allowed() ? " (band untouched, cancellable)" : "");
        log.info("Time WorldGen: {}", summary);
        return summary;
    }

    /**
     * Ends a migration whose band is fully generated.
     *
     * <p>Checked on server stop and on demand: once every band chunk exists, the
     * frontier has done its job and must be removed, because a stale frontier
     * would keep blending the next bundle's terrain against terrain that is now
     * already new.
     *
     * @return the number of band chunks still missing, or 0 when complete
     */
    public static long remainingAfter(MinecraftServer server) {
        PinStore.Result boot = TwgRuntime.bootResult();
        if (boot == null || boot.worldDir() == null) {
            return -1L;
        }
        FrontierStore.State state;
        try {
            state = FrontierStore.read(boot.worldDir());
        } catch (RuntimeException e) {
            return -1L;
        }
        if (state == null) {
            return -1L;
        }
        Path overworldDir = WorldStorage.overworldDir(boot.worldDir());
        java.util.Set<Long> present = new java.util.HashSet<>();
        for (int[] chunk : RegionIndex.chunkCoordinates(overworldDir)) {
            present.add(FrontierSnapshot.key(chunk[0], chunk[1]));
        }
        long missing = 0L;
        for (FrontierSnapshot.Cell cell : state.frontier().cells()) {
            if (!present.contains(FrontierSnapshot.key(cell.chunkX(), cell.chunkZ()))) {
                missing++;
            }
        }
        return missing;
    }

    /** Detaches the blend once the band is complete, so the next bundle starts clean. */
    public static boolean finishIfComplete(MinecraftServer server, Logger log) {
        long missing = remainingAfter(server);
        if (missing != 0L) {
            return false;
        }
        PinStore.Result boot = TwgRuntime.bootResult();
        if (boot == null || boot.worldDir() == null) {
            return false;
        }
        ChunkGenerator generator = server.overworld().getChunkSource().getGenerator();
        if (generator instanceof FrozenChunkGenerator frozen) {
            frozen.attachMigration(null, null);
        }
        FrontierStore.clear(boot.worldDir());
        log.info("Time WorldGen: migration band complete, frontier cleared");
        return true;
    }

    /** Reads the pending band for {@code /twg migrate status} without starting anything. */
    public static FrontierSnapshot pending(Path worldDir) {
        FrontierStore.State state = FrontierStore.read(worldDir);
        return state == null ? null : state.frontier();
    }

    /** Kept for the startup log: which worlds are still mid-migration. */
    public static String describe(ServerLevel level) {
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        if (generator instanceof FrozenChunkGenerator frozen) {
            return frozen.migrating() ? "blending" : "single bundle";
        }
        return "not a twg world";
    }
}
