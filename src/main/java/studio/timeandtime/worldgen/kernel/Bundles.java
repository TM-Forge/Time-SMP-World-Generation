package studio.timeandtime.worldgen.kernel;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Registry of spec bundles shipped in the mod jar.
 *
 * <p>Bundle loading is fail-closed ({@link SpecBundle} verifies every file
 * hash and the manifest lock). New bundles are added here in order; the last
 * entry is what {@code defaultBundle=latest} resolves to.
 */
public final class Bundles {
    /**
     * Bundles shipped in the jar, oldest first. The last entry is {@code latest},
     * which is what {@code defaultBundle=latest} resolves to for a new world.
     *
     * <p>{@code twg_v2} is not a cosmetic bump: it raises every column by a fixed
     * 24 blocks and changes nothing else, so a v1 world can be migrated to it and
     * the seam is a real terrain disagreement rather than two identical kernels.
     * Without a second bundle the whole migration path is untestable end to end.
     *
     * <p>{@code twg_v4} completes the vanilla biome table (53 vanilla overworld
     * biomes plus 6 own) and is the first bundle to ship structures: vanilla
     * gates placement on {@code minecraft:has_structure/*} tags, which rule 3
     * forbids shipping, so every structure names its biomes explicitly.
     *
     * <p>{@code twg_v3} is the mountain redesign: relief is gated by a single
     * low-frequency massif field instead of the product of three independently
     * saturating noises, which turns needle summits into ranges with kilometres
     * of base. Its delta against v2 is not a constant, so it is the first bundle
     * that exercises the blend with a genuinely varying difference.
     */
    private static final List<String> KNOWN = List.of("twg_v1", "twg_v2", "twg_v3", "twg_v4");

    private static volatile Map<String, SpecBundle> cached;

    private Bundles() {
    }

    private static Map<String, SpecBundle> loadAll() {
        Map<String, SpecBundle> local = cached;
        if (local != null) {
            return local;
        }
        synchronized (Bundles.class) {
            if (cached != null) {
                return cached;
            }
            Map<String, SpecBundle> loaded = new LinkedHashMap<>();
            for (String id : KNOWN) {
                loaded.put(id, SpecBundle.load("/twg/spec/" + id, id));
            }
            cached = Collections.unmodifiableMap(loaded);
            return cached;
        }
    }

    public static List<String> ids() {
        return KNOWN;
    }

    /** All bundles in the jar, loaded and hash-verified. */
    public static Map<String, SpecBundle> available() {
        return loadAll();
    }

    public static SpecBundle find(String id) {
        return loadAll().get(id);
    }

    public static SpecBundle require(String id) {
        SpecBundle bundle = find(id);
        if (bundle == null) {
            throw new IllegalStateException("unknown twg bundle '" + id + "' (available: " + KNOWN + ")");
        }
        return bundle;
    }

    /** Latest bundle id shipped in the jar. */
    public static String latest() {
        return KNOWN.get(KNOWN.size() - 1);
    }

    /** Resolves config {@code defaultBundle} ({@code latest} or an explicit id). */
    public static String resolveName(String configured) {
        if (configured == null || configured.isBlank() || "latest".equalsIgnoreCase(configured.trim())) {
            return latest();
        }
        return configured.trim();
    }
}
