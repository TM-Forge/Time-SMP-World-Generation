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
    private static final List<String> KNOWN = List.of("twg_v1");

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
