package studio.timeandtime.worldgen.pin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import studio.timeandtime.worldgen.config.TwgConfig;
import studio.timeandtime.worldgen.kernel.Bundles;
import studio.timeandtime.worldgen.kernel.SpecBundle;

/**
 * Boot-time pin management (pure Java, called from pre-launch before vanilla
 * loads its registries and data packs).
 *
 * <ul>
 *   <li>new world (no {@code level.dat} and no pin): writes {@code twg_pin} +
 *       {@code data/twg/{pin,world}.json} for the configured bundle;</li>
 *   <li>pinned world: verifies bundle/hash/height locks and repairs missing or
 *       modified pin files from the pin record;</li>
 *   <li>existing world without a pin (the legacy main world): reported as
 *       {@code legacy} and never written to;</li>
 *   <li>pin referencing a bundle missing from the jar: refuses startup unless
 *       {@code allowUnknownPin=true}.</li>
 * </ul>
 */
public final class PinStore {
    public static final String DEFAULT_WORLD_NAME = "world_twg";
    private static final Pattern LEVEL_NAME_LINE = Pattern.compile("^\\s*level-name\\s*=.*$");

    private PinStore() {
    }

    public enum Kind {
        DISABLED,
        CREATED,
        PINNED,
        REPAIRED,
        LEGACY
    }

    public record Result(Kind kind, Path worldDir, String worldName, WorldPin pin, String message, List<String> warnings) {
        public boolean managed() {
            return kind == Kind.CREATED || kind == Kind.PINNED || kind == Kind.REPAIRED;
        }

        public String describe() {
            String bundle = pin == null ? "-" : pin.bundle();
            return kind + " world=" + worldName + " dir=" + worldDir + " bundle=" + bundle + " (" + message + ")";
        }
    }

    private record WorldLocation(Path worldDir, String worldName) {
    }

    public static Result bootstrap(Path gameDir, TwgConfig config, List<String> launchArgs) {
        return bootstrap(gameDir, config, launchArgs, true);
    }

    /**
     * @param dedicatedServer when false (client), twg only touches a world that
     *                        was explicitly selected with {@code --world}; it
     *                        never rewrites {@code server.properties} or the
     *                        singleplayer world list.
     */
    public static Result bootstrap(Path gameDir, TwgConfig config, List<String> launchArgs, boolean dedicatedServer) {
        if (!dedicatedServer && argValue(launchArgs, "world") == null) {
            Path unresolved = gameDir.resolve(DEFAULT_WORLD_NAME);
            return new Result(
                Kind.DISABLED,
                unresolved,
                DEFAULT_WORLD_NAME,
                null,
                "client without --world; twg pin is only managed for dedicated servers or an explicit --world",
                List.of()
            );
        }
        WorldLocation loc = resolveWorld(gameDir, launchArgs, config.enabled() && dedicatedServer);
        if (!config.enabled()) {
            return new Result(Kind.DISABLED, loc.worldDir, loc.worldName, null, "disabled by config", List.of());
        }
        Path worldDir = loc.worldDir;
        Path pinPath = PinDatapackWriter.pinFile(worldDir);
        Path worldPath = PinDatapackWriter.worldFile(worldDir);
        boolean hasLevelData = Files.exists(worldDir.resolve("level.dat"));
        boolean hasPinFiles = Files.exists(pinPath) || Files.exists(worldPath);
        List<String> warnings = new ArrayList<>();

        if (hasLevelData || hasPinFiles) {
            if (!hasPinFiles) {
                return new Result(
                    Kind.LEGACY,
                    worldDir,
                    loc.worldName,
                    null,
                    "existing world without twg pin; treated as legacy and left untouched",
                    warnings
                );
            }
            WorldPin pin = PinDatapackWriter.readPin(worldDir);
            SpecBundle spec = Bundles.find(pin.bundle());
            if (spec == null) {
                if (config.allowUnknownPin()) {
                    warnings.add("bundle '" + pin.bundle() + "' is not in this jar; allowUnknownPin=true so startup continues");
                    return new Result(
                        Kind.PINNED,
                        worldDir,
                        loc.worldName,
                        pin,
                        "pinned to unknown bundle (unverified)",
                        warnings
                    );
                }
                throw new PinException(
                    "world '" + loc.worldName + "' is pinned to bundle '" + pin.bundle()
                        + "' which is not present in this jar (allowUnknownPin=false -> refusing to start)"
                );
            }
            pin.verify(spec, config.strictBundleHash());
            checkConfigAgainstLock(config, spec, warnings);
            List<String> issues = PinDatapackWriter.verify(worldDir, pin);
            if (!issues.isEmpty()) {
                PinDatapackWriter.writeAll(worldDir, pin);
                return new Result(
                    Kind.REPAIRED,
                    worldDir,
                    loc.worldName,
                    pin,
                    "repaired " + issues.size() + " pin file(s): " + String.join(", ", issues),
                    warnings
                );
            }
            return new Result(Kind.PINNED, worldDir, loc.worldName, pin, "pin verified", warnings);
        }

        // Brand-new world: create pin before vanilla creates level.dat / loads data packs.
        String bundleId = Bundles.resolveName(config.defaultBundle());
        SpecBundle spec = Bundles.find(bundleId);
        if (spec == null) {
            throw new PinException(
                "defaultBundle '" + bundleId + "' is not present in this jar (available: " + Bundles.ids() + ")"
            );
        }
        WorldPin pin = WorldPin.fromSpec(loc.worldName, spec);
        checkConfigAgainstLock(config, spec, warnings);
        PinDatapackWriter.writeAll(worldDir, pin);
        return new Result(
            Kind.CREATED,
            worldDir,
            loc.worldName,
            pin,
            "new world pinned to " + pin.bundle() + " (height " + pin.height() + ", build top Y " + pin.buildTopY() + ")",
            warnings
        );
    }

    private static void checkConfigAgainstLock(TwgConfig config, SpecBundle spec, List<String> warnings) {
        if (config.peakLimitY() != spec.terrainMaxY()
            || config.peakHeightmap() != spec.peakHeightmap()
            || config.buildTopY() != spec.buildTopY()) {
            warnings.add(
                "config peak/build values (peakLimitY=" + config.peakLimitY() + ", peakHeightmap=" + config.peakHeightmap()
                    + ", buildTopY=" + config.buildTopY() + ") differ from bundle " + spec.id() + " lock"
            );
        }
    }

    private static WorldLocation resolveWorld(Path gameDir, List<String> args, boolean writeProperties) {
        String worldArg = argValue(args, "world");
        String universeArg = argValue(args, "universe");
        Path universe = universeArg == null ? gameDir : gameDir.resolve(universeArg).normalize();
        Path serverProperties = gameDir.resolve("server.properties");
        String levelName;
        if (worldArg != null && !worldArg.isBlank()) {
            levelName = worldArg;
        } else {
            levelName = readLevelName(serverProperties);
            if (levelName == null) {
                levelName = DEFAULT_WORLD_NAME;
                if (writeProperties) {
                    writeDefaultLevelName(serverProperties, levelName);
                }
            }
        }
        return new WorldLocation(universe.resolve(levelName), levelName);
    }

    public static String readLevelName(Path serverProperties) {
        if (!Files.exists(serverProperties)) {
            return null;
        }
        try {
            for (String line : Files.readAllLines(serverProperties, StandardCharsets.UTF_8)) {
                String trimmed = line.trim();
                if (trimmed.startsWith("#") || trimmed.startsWith("!")) {
                    continue;
                }
                int eq = trimmed.indexOf('=');
                if (eq < 0) {
                    continue;
                }
                String key = trimmed.substring(0, eq).trim();
                if (key.equals("level-name")) {
                    String value = trimmed.substring(eq + 1).trim();
                    return value.isEmpty() ? null : value;
                }
            }
        } catch (IOException e) {
            throw new PinException("failed to read " + serverProperties, e);
        }
        return null;
    }

    private static void writeDefaultLevelName(Path serverProperties, String levelName) {
        try {
            List<String> lines = new ArrayList<>();
            boolean replaced = false;
            if (Files.exists(serverProperties)) {
                for (String line : Files.readAllLines(serverProperties, StandardCharsets.UTF_8)) {
                    if (LEVEL_NAME_LINE.matcher(line).matches()) {
                        lines.add("level-name=" + levelName);
                        replaced = true;
                    } else {
                        lines.add(line);
                    }
                }
            }
            if (!replaced) {
                lines.add("level-name=" + levelName);
            }
            Files.createDirectories(serverProperties.toAbsolutePath().getParent());
            Files.writeString(
                serverProperties,
                String.join("\n", lines) + "\n",
                StandardCharsets.UTF_8
            );
        } catch (IOException e) {
            throw new PinException("failed to write " + serverProperties, e);
        }
    }

    static String argValue(List<String> args, String name) {
        String flag = "--" + name;
        String prefix = flag + "=";
        for (int i = 0; i < args.size(); i++) {
            String arg = args.get(i);
            if (arg.equals(flag)) {
                return i + 1 < args.size() ? args.get(i + 1) : null;
            }
            if (arg.startsWith(prefix)) {
                return arg.substring(prefix.length());
            }
        }
        return null;
    }

    /** Re-verifies an existing pinned world on demand (used by {@code /twg verify}). */
    public static List<String> verifyWorld(Path worldDir, WorldPin pin, SpecBundle spec) {
        List<String> issues = new ArrayList<>();
        try {
            pin.verify(spec, true);
        } catch (PinException e) {
            issues.add(e.getMessage());
        }
        issues.addAll(PinDatapackWriter.verify(worldDir, pin));
        return issues;
    }
}
