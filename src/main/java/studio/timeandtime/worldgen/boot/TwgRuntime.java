package studio.timeandtime.worldgen.boot;

import java.nio.file.Path;
import studio.timeandtime.worldgen.config.TwgConfig;
import studio.timeandtime.worldgen.pin.PinStore;

/** Process-wide boot state produced by the pre-launch entrypoint. */
public final class TwgRuntime {
    private static volatile Path gameDir;
    private static volatile TwgConfig config;
    private static volatile PinStore.Result bootResult;

    private TwgRuntime() {
    }

    static void setGameDir(Path dir) {
        gameDir = dir;
    }

    static void setConfig(TwgConfig cfg) {
        config = cfg;
    }

    static void setBootResult(PinStore.Result result) {
        bootResult = result;
    }

    /** Fallback used if the preLaunch entrypoint did not run (state is read-only diagnostics). */
    public static void attachFallback(Path dir, TwgConfig cfg) {
        gameDir = dir;
        config = cfg;
    }

    public static Path gameDir() {
        return gameDir;
    }

    public static TwgConfig config() {
        return config;
    }

    public static PinStore.Result bootResult() {
        return bootResult;
    }

    }