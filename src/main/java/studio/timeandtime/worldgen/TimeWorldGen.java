package studio.timeandtime.worldgen;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import studio.timeandtime.worldgen.adapter.FrozenChunkGenerator;
import studio.timeandtime.worldgen.adapter.KernelBiomeSource;
import studio.timeandtime.worldgen.adapter.MigrationBinder;
import studio.timeandtime.worldgen.boot.TwgRuntime;
import studio.timeandtime.worldgen.command.TwgCommand;
import studio.timeandtime.worldgen.config.TwgConfig;
import studio.timeandtime.worldgen.kernel.Bundles;
import studio.timeandtime.worldgen.pin.PinStore;

/**
 * Time WorldGen entrypoint (M3): registers {@code twg:frozen} generator and
 * {@code twg:kernel} biome source, logs the boot pin summary and exposes
 * {@code /twg status|bundles|verify}.
 */
public final class TimeWorldGen implements ModInitializer {
    public static final String MOD_ID = "twg";
    public static final Logger LOG = LoggerFactory.getLogger("TimeWorldGen");

    @Override
    public void onInitialize() {
        Registry.register(
            BuiltInRegistries.CHUNK_GENERATOR,
            Identifier.fromNamespaceAndPath(MOD_ID, "frozen"),
            FrozenChunkGenerator.CODEC
        );
        Registry.register(
            BuiltInRegistries.BIOME_SOURCE,
            Identifier.fromNamespaceAndPath(MOD_ID, "kernel"),
            KernelBiomeSource.CODEC
        );
        ensureRuntimeState();
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> TwgCommand.register(dispatcher));
        ServerLifecycleEvents.SERVER_STARTED.register(server -> logStartupSummary(server.overworld().getSeed()));
        ServerLifecycleEvents.SERVER_STARTED.register(server -> MigrationBinder.attach(server, LOG));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> MigrationBinder.finishIfComplete(server, LOG));
        LOG.info("Time WorldGen initialized: bundles={} latest={}", Bundles.ids(), Bundles.latest());
    }

    private static void ensureRuntimeState() {
        if (TwgRuntime.config() != null) {
            return;
        }
        // Fallback when preLaunch did not run (e.g. some dev harnesses): read-only state.
        try {
            java.nio.file.Path gameDir = FabricLoader.getInstance().getGameDir().toAbsolutePath().normalize();
            TwgRuntimeFallback.init(gameDir);
        } catch (RuntimeException e) {
            LOG.warn("Time WorldGen could not initialise fallback runtime state: {}", e.getMessage());
        }
    }

    private static void logStartupSummary(long seed) {
        PinStore.Result boot = TwgRuntime.bootResult();
        if (boot == null) {
            LOG.info("Time WorldGen started without boot pin state (seed not logged here)");
            return;
        }
        LOG.info("Time WorldGen started: {} seed={}", boot.describe(), seed);
        for (String warning : boot.warnings()) {
            LOG.warn("Time WorldGen warning: {}", warning);
        }
    }

    /** Tiny helper to keep runtime fallback wiring in one place. */
    private static final class TwgRuntimeFallback {
        static void init(java.nio.file.Path gameDir) {
            TwgConfig config = TwgConfig.loadOrCreate(TwgConfig.configPath(gameDir));
            TwgRuntime.attachFallback(gameDir, config);
        }
    }
}
