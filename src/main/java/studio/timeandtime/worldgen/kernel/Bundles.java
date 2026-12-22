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
     *
     * <p>{@code twg_v5} is the terrain realism pass, fixing four measured
     * defects in v4: the cave carve could exceed the density term's own ceiling
     * and punch through the surface (0.2% of columns had floating land, air runs
     * to 32 blocks), a single massif field drove 91% of the height variance and
     * left 68.9% of columns with no relief at all, nothing carved the
     * {@code river} biome so 58% of its columns sat above sea level, and the
     * sea floor was a featureless ramp. v5 gates the carve by depth below the
     * surface (top 24 blocks solid by construction), gives erosion and ridges a
     * signed roll term that exists everywhere, incises the river anchors' exact
     * Voronoi cell, and keeps {@code peak_heightmap} 2048 with 53/53 vanilla
     * biomes reachable.
     *
     * <p>{@code twg_v6} is the encodable-ceiling pass. A saved chunk stores each
     * section's {@code Y} as TAG_Byte (-128..127), so with {@code min_y = -64}
     * the last section a chunk can name is 127 and its top block is Y 2031. v5
     * asked for height 2112 (top block 2047), which a chunk cannot address
     * directly and only loaded because a mixin widened Minecraft's own
     * {@code min_y + height <= 2032} guard. v6 declares {@code height = 2096},
     * so {@code -64 + 2096 = 2032} is exactly that guard and the world loads as
     * declared on any client. The mountain gain is resized from 1871 to 1847 so
     * {@code h0} peaks on Y 2031 instead of overshooting to 2055 and being
     * clipped: the summit is shaped, not truncated.
     *
     * <p>{@code twg_v7} is the JJThunder-style pass: a temperature band along z,
     * erosion provinces, a warped landmass, and a terrain peak moved to 2000.
     * The peak is deliberately *below* the 2031 ceiling -- the world still
     * builds to 2031, exactly as vanilla's 384-tall dimension builds far above
     * its own mountains -- so a summit reads as rare instead of as the top of a
     * wall. Its {@code peak_heightmap} is therefore 2001, not 2032, which is why
     * {@code validate_bundle} keeps the peak in a per-bundle registry.
     */
    private static final List<String> KNOWN = List.of(
            "twg_v1", "twg_v2", "twg_v3", "twg_v4", "twg_v5", "twg_v6", "twg_v7",
            "twg_v8");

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
