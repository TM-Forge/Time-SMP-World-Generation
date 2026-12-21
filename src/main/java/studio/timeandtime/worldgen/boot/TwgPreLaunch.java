package studio.timeandtime.worldgen.boot;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import studio.timeandtime.worldgen.config.TwgConfig;
import studio.timeandtime.worldgen.pin.PinException;
import studio.timeandtime.worldgen.pin.PinStore;

/**
 * Fabric {@code preLaunch} entrypoint. Runs before vanilla reads
 * {@code server.properties}, creates the world folder or loads data packs, so
 * {@code twg_pin} is in place before the first chunk of a new world exists.
 */
public final class TwgPreLaunch implements PreLaunchEntrypoint {
    private static final Logger LOG = LoggerFactory.getLogger("TimeWorldGen");

    @Override
    public void onPreLaunch() {
        Path gameDir = resolveGameDir();
        TwgRuntime.setGameDir(gameDir);
        List<String> args = launchArgs();
        TwgConfig config = TwgConfig.loadOrCreate(TwgConfig.configPath(gameDir));
        TwgRuntime.setConfig(config);
        try {
            boolean dedicated = environment() != EnvType.CLIENT;
            PinStore.Result result = PinStore.bootstrap(gameDir, config, args, dedicated);
            TwgRuntime.setBootResult(result);
            LOG.info("Time WorldGen boot: {}", result.describe());
            for (String warning : result.warnings()) {
                LOG.warn("Time WorldGen boot warning: {}", warning);
            }
        } catch (PinException e) {
            LOG.error("Time WorldGen fail-closed: {}", e.getMessage());
            throw e;
        } catch (RuntimeException e) {
            LOG.error("Time WorldGen boot failed: {}", e.getMessage(), e);
            throw e;
        }
    }

    private static Path resolveGameDir() {
        try {
            Path dir = FabricLoader.getInstance().getGameDir();
            if (dir != null) {
                return dir.toAbsolutePath().normalize();
            }
        } catch (RuntimeException ignored) {
            // fall through to the process working directory
        }
        return Paths.get("").toAbsolutePath().normalize();
    }

    private static EnvType environment() {
        try {
            return FabricLoader.getInstance().getEnvironmentType();
        } catch (RuntimeException e) {
            return EnvType.SERVER;
        }
    }

    private static List<String> launchArgs() {
        try {
            String[] args = FabricLoader.getInstance().getLaunchArguments(false);
            return args == null ? List.of() : Arrays.asList(args);
        } catch (RuntimeException e) {
            return List.of();
        }
    }
}
