package studio.timeandtime.worldgen.pregen;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Locates the on-disk directory of the overworld for a world root. 26.3 keeps
 * the main overworld in {@code <root>/dimensions/minecraft/overworld} and falls
 * back to {@code <root>} for older layouts.
 */
public final class WorldStorage {
    private WorldStorage() {
    }

    public static Path overworldDir(Path worldRoot) {
        Path modern = worldRoot.resolve("dimensions").resolve("minecraft").resolve("overworld");
        if (Files.isDirectory(modern.resolve("region"))) {
            return modern;
        }
        if (Files.isDirectory(worldRoot.resolve("region"))) {
            return worldRoot;
        }
        return modern;
    }
}
