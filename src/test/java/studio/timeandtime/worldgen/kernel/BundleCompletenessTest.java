package studio.timeandtime.worldgen.kernel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/**
 * Checks the two things {@code twg_v4} promises that a height test cannot see.
 *
 * <h2>1. The vanilla biome set is complete</h2>
 *
 * <p>"Complete" is a fixed list, not a vibe: {@code VANILLA} below is the set of
 * overworld biomes a player can expect to meet. A biome missing from the bundle
 * is not cosmetic — a biome that is never declared is never selected, so its
 * structures and features never generate either.
 *
 * <h2>2. Structures ship, and ship in our namespace</h2>
 *
 * <p>Before v4 the jar contained zero {@code structure/} and zero
 * {@code structure_set/} files, which is why the world had terrain but no places
 * in it. Vanilla gates placement on {@code minecraft:has_structure/*} biome tags,
 * and rule 3 forbids shipping minecraft worldgen data, so each structure has to
 * carry an explicit biome list instead. This test asserts that list exists, that
 * every id in it resolves to a biome this bundle actually declares, and that
 * nothing was emitted into the {@code minecraft:} namespace.
 */
class BundleCompletenessTest {
    /**
     * The overworld biome set. Kept as a literal rather than derived from the
     * bundle so that deleting a biome cannot silently keep the test green.
     */
    private static final List<String> VANILLA = List.of(
        "badlands", "bamboo_jungle", "beach", "birch_forest", "cherry_grove",
        "cold_ocean", "dark_forest", "deep_cold_ocean", "deep_dark",
        "deep_frozen_ocean", "deep_lukewarm_ocean", "deep_ocean", "desert",
        "dripstone_caves", "eroded_badlands", "flower_forest", "forest",
        "frozen_peaks", "frozen_river", "grove", "ice_spikes", "jagged_peaks",
        "jungle", "lukewarm_ocean", "lush_caves", "mangrove_swamp", "meadow",
        "mushroom_fields", "ocean", "old_growth_birch_forest", "old_growth_pine_taiga",
        "old_growth_spruce_taiga", "pale_garden", "plains", "river", "savanna",
        "savanna_plateau", "snowy_beach", "snowy_plains", "snowy_slopes",
        "snowy_taiga", "sparse_jungle", "stony_peaks", "stony_shore",
        "sunflower_plains", "swamp", "taiga", "warm_ocean", "windswept_forest",
        "windswept_gravelly_hills", "windswept_hills", "windswept_savanna",
        "wooded_badlands");

    private static Set<String> declaredShortNames(SpecBundle spec) {
        Set<String> out = new TreeSet<>();
        for (JsonElement el : spec.biomes().getAsJsonArray("biomes")) {
            String id = el.getAsJsonObject().get("biome").getAsString();
            out.add(id.substring(id.indexOf(':') + 1));
        }
        return out;
    }

    @Test
    void everyVanillaOverworldBiomeIsDeclared() {
        SpecBundle v4 = Bundles.require("twg_v4");
        Set<String> declared = declaredShortNames(v4);
        List<String> missing = new ArrayList<>();
        for (String b : VANILLA) {
            if (!declared.contains(b)) {
                missing.add(b);
            }
        }
        assertTrue(missing.isEmpty(),
            "twg_v4 is missing " + missing.size() + " vanilla biomes: " + missing);
        assertEquals(VANILLA.size() + 6, declared.size(),
            "53 vanilla + 6 own; unexpected extra or missing entries: " + declared);
    }

    @Test
    void structuresShipWithExplicitBiomesInOurNamespace() {
        SpecBundle v4 = Bundles.require("twg_v4");
        JsonObject structures = v4.structures();
        assertTrue(structures.has("structures") && structures.has("structure_sets"),
            "twg_v4 must ship a structure table, not just a note");
        int n = structures.getAsJsonObject("structures").size();
        int sets = structures.getAsJsonObject("structure_sets").size();
        assertTrue(n >= 20, "expected a real structure set, got " + n + " structures");
        assertTrue(sets >= 10, "expected real structure sets, got " + sets);

        Set<String> declared = declaredShortNames(v4);
        for (var e : structures.getAsJsonObject("structures").entrySet()) {
            JsonObject body = e.getValue().getAsJsonObject();
            JsonArray biomes = body.getAsJsonArray("biomes");
            assertTrue(biomes != null && !biomes.isEmpty(),
                "structure " + e.getKey() + " has no biome list (rule 3 forbids "
                    + "reusing minecraft:has_structure tags)");
            for (JsonElement b : biomes) {
                String id = b.getAsString();
                // The spec stores short names; the emitter qualifies them with
                // the bundle namespace. Both forms must name a declared biome.
                String shortName = id.contains(":")
                    ? id.substring(id.indexOf(':') + 1) : id;
                assertFalse(shortName.contains(":"),
                    "structure " + e.getKey() + " has a malformed biome id " + id);
                assertTrue(declared.contains(shortName),
                    "structure " + e.getKey() + " names undeclared biome " + shortName);
            }
        }
    }

    @Test
    void noMinecraftWorldgenDataIsEmitted() {
        // Rule 3, checked at the data level: the bundle's own spec must never
        // declare a biome whose data we would have to ship under minecraft:.
        SpecBundle v4 = Bundles.require("twg_v4");
        for (JsonElement el : v4.biomes().getAsJsonArray("biomes")) {
            String render = el.getAsJsonObject().get("render").getAsString();
            assertFalse(render.startsWith("minecraft:"),
                "biome data must render through twg_v4:, got " + render);
        }
    }

    @Test
    void structureSetsReferenceStructuresThisBundleDeclares() {
        SpecBundle v4 = Bundles.require("twg_v4");
        JsonObject structures = v4.structures().getAsJsonObject("structures");
        JsonObject sets = v4.structures().getAsJsonObject("structure_sets");
        for (var e : sets.entrySet()) {
            JsonArray refs = e.getValue().getAsJsonObject().getAsJsonArray("structures");
            assertTrue(refs != null && !refs.isEmpty(), "set " + e.getKey() + " is empty");
            for (JsonElement ref : refs) {
                String id = ref.getAsJsonObject().get("structure").getAsString();
                String shortName = id.substring(id.indexOf(':') + 1);
                assertTrue(structures.has(shortName),
                    "set " + e.getKey() + " references " + id
                        + " which this bundle does not declare");
            }
        }
    }
}
