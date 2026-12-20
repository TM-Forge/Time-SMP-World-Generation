package studio.timeandtime.worldgen.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

/**
 * {@code config/twg/twg.properties} of the twg mod only (no shared state with
 * any other mod). Missing keys fall back to defaults; a missing file is
 * created with all defaults on first boot.
 */
public final class TwgConfig {
    public static final String FILE_NAME = "twg.properties";
    public static final String DIR_NAME = "twg";

    public static final String ENABLED = "enabled";
    public static final String DEFAULT_BUNDLE = "defaultBundle";
    public static final String BLEND_BLOCKS = "blendBlocks";
    public static final String FRONTIER_MARGIN_CHUNKS = "frontierMarginChunks";
    public static final String PREGEN_MAX_MSPT = "pregenMaxMspt";
    public static final String PREGEN_MIN_FREE_DISK_GB = "pregenMinFreeDiskGb";
    public static final String STRICT_BUNDLE_HASH = "strictBundleHash";
    public static final String ALLOW_UNKNOWN_PIN = "allowUnknownPin";
    public static final String PEAK_LIMIT_Y = "peakLimitY";
    public static final String PEAK_HEIGHTMAP = "peakHeightmap";
    public static final String BUILD_TOP_Y = "buildTopY";

    private static final Map<String, String> DEFAULTS = new LinkedHashMap<>();

    static {
        DEFAULTS.put(ENABLED, "true");
        DEFAULTS.put(DEFAULT_BUNDLE, "latest");
        DEFAULTS.put(BLEND_BLOCKS, "2048");
        DEFAULTS.put(FRONTIER_MARGIN_CHUNKS, "2");
        DEFAULTS.put(PREGEN_MAX_MSPT, "38");
        DEFAULTS.put(PREGEN_MIN_FREE_DISK_GB, "40");
        DEFAULTS.put(STRICT_BUNDLE_HASH, "true");
        DEFAULTS.put(ALLOW_UNKNOWN_PIN, "false");
        DEFAULTS.put(PEAK_LIMIT_Y, "2047");
        DEFAULTS.put(PEAK_HEIGHTMAP, "2048");
        DEFAULTS.put(BUILD_TOP_Y, "2575");
    }

    private final Map<String, String> values;

    private TwgConfig(Map<String, String> values) {
        this.values = values;
    }

    public static Map<String, String> defaults() {
        return new LinkedHashMap<>(DEFAULTS);
    }

    public static Path configPath(Path gameDir) {
        return gameDir.resolve("config").resolve(DIR_NAME).resolve(FILE_NAME);
    }

    /** Loads a config file, creating it with defaults when absent. */
    public static TwgConfig loadOrCreate(Path file) {
        try {
            if (!Files.exists(file)) {
                TwgConfig config = new TwgConfig(defaults());
                config.save(file);
                return config;
            }
            return load(file);
        } catch (IOException e) {
            throw new IllegalStateException("failed to load twg config " + file, e);
        }
    }

    public static TwgConfig load(Path file) {
        Properties props = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            props.load(reader);
        } catch (IOException e) {
            throw new IllegalStateException("failed to read twg config " + file, e);
        }
        Map<String, String> merged = defaults();
        for (String key : DEFAULTS.keySet()) {
            String value = props.getProperty(key);
            if (value != null && !value.isBlank()) {
                merged.put(key, value.trim());
            }
        }
        TwgConfig config = new TwgConfig(merged);
        config.validate(file.toString());
        return config;
    }

    /** Parses a config from a reader (used by tests). */
    public static TwgConfig fromProperties(Properties props) {
        Map<String, String> merged = defaults();
        for (String key : DEFAULTS.keySet()) {
            String value = props.getProperty(key);
            if (value != null && !value.isBlank()) {
                merged.put(key, value.trim());
            }
        }
        TwgConfig config = new TwgConfig(merged);
        config.validate("properties");
        return config;
    }

    /** Loads from a classpath resource (used by tests). */
    public static TwgConfig fromStream(InputStream in) {
        Properties props = new Properties();
        try {
            props.load(new java.io.InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("failed to read twg properties", e);
        }
        return fromProperties(props);
    }

    public void save(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            writer.write("# Time WorldGen (twg) configuration\n");
            for (Map.Entry<String, String> entry : DEFAULTS.entrySet()) {
                writer.write(entry.getKey() + "=" + values.getOrDefault(entry.getKey(), entry.getValue()) + "\n");
            }
        }
    }

    private void validate(String where) {
        for (String key : DEFAULTS.keySet()) {
            if (!values.containsKey(key) || values.get(key).isBlank()) {
                throw new IllegalStateException("twg config " + where + ": missing " + key);
            }
        }
        requireInt(BLEND_BLOCKS, 0, 1_000_000);
        requireInt(FRONTIER_MARGIN_CHUNKS, 0, 1024);
        requireInt(PREGEN_MAX_MSPT, 1, 1000);
        requireInt(PREGEN_MIN_FREE_DISK_GB, 0, 1_000_000);
        requireInt(PEAK_LIMIT_Y, 0, 4096);
        requireInt(PEAK_HEIGHTMAP, 1, 4096);
        requireInt(BUILD_TOP_Y, 0, 4096);
        requireBoolean(ENABLED);
        requireBoolean(STRICT_BUNDLE_HASH);
        requireBoolean(ALLOW_UNKNOWN_PIN);
        double mspt = parseDouble(PREGEN_MAX_MSPT);
        if (mspt <= 0) {
            throw new IllegalStateException("twg config: " + PREGEN_MAX_MSPT + " must be > 0");
        }
    }

    private void requireInt(String key, int min, int max) {
        int v;
        try {
            v = Integer.parseInt(values.get(key));
        } catch (NumberFormatException e) {
            throw new IllegalStateException("twg config: " + key + " must be an integer, got '" + values.get(key) + "'");
        }
        if (v < min || v > max) {
            throw new IllegalStateException("twg config: " + key + " must be in [" + min + ", " + max + "], got " + v);
        }
    }

    private void requireBoolean(String key) {
        String v = values.get(key).toLowerCase();
        if (!v.equals("true") && !v.equals("false")) {
            throw new IllegalStateException("twg config: " + key + " must be true or false, got '" + values.get(key) + "'");
        }
    }

    private double parseDouble(String key) {
        try {
            return Double.parseDouble(values.get(key));
        } catch (NumberFormatException e) {
            throw new IllegalStateException("twg config: " + key + " must be a number, got '" + values.get(key) + "'");
        }
    }

    public boolean enabled() {
        return Boolean.parseBoolean(values.get(ENABLED));
    }

    public String defaultBundle() {
        return values.get(DEFAULT_BUNDLE);
    }

    public int blendBlocks() {
        return Integer.parseInt(values.get(BLEND_BLOCKS));
    }

    public int frontierMarginChunks() {
        return Integer.parseInt(values.get(FRONTIER_MARGIN_CHUNKS));
    }

    public double pregenMaxMspt() {
        return Double.parseDouble(values.get(PREGEN_MAX_MSPT));
    }

    public int pregenMinFreeDiskGb() {
        return Integer.parseInt(values.get(PREGEN_MIN_FREE_DISK_GB));
    }

    public boolean strictBundleHash() {
        return Boolean.parseBoolean(values.get(STRICT_BUNDLE_HASH));
    }

    public boolean allowUnknownPin() {
        return Boolean.parseBoolean(values.get(ALLOW_UNKNOWN_PIN));
    }

    public int peakLimitY() {
        return Integer.parseInt(values.get(PEAK_LIMIT_Y));
    }

    public int peakHeightmap() {
        return Integer.parseInt(values.get(PEAK_HEIGHTMAP));
    }

    public int buildTopY() {
        return Integer.parseInt(values.get(BUILD_TOP_Y));
    }

    public String get(String key) {
        return values.get(key);
    }

    public Map<String, String> asMap() {
        return new LinkedHashMap<>(values);
    }
}
