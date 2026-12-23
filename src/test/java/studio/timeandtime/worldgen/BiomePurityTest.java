package studio.timeandtime.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.JarURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Gate G7 — biome purity (decision: vanilla biomes only, never touch
 * {@code worldgen/biome} or biome features).
 *
 * <ol>
 *   <li>this jar ships no {@code worldgen/biome} files at all;</li>
 *   <li>every biome the datapack references is a {@code minecraft:} biome;</li>
 *   <li>the biome list on the classpath (what the runtime registry will
 *       contain) equals the pinned vanilla 26.3 list — a MC bump that adds,
 *       removes or renames a biome fails here, on purpose, so the change is
 *       a conscious re-pin instead of a silent drift.</li>
 * </ol>
 */
class BiomePurityTest {
    private static final Path DATA = Path.of("src/main/resources/data");
    private static final String BIOME_DIR = "data/minecraft/worldgen/biome";

    /** Vanilla 26.3 biome ids, extracted from the game jar (67 entries). */
    private static final List<String> VANILLA_26_3 = List.of(
        "badlands", "bamboo_jungle", "basalt_deltas", "beach", "birch_forest",
        "cherry_grove", "cold_ocean", "crimson_forest", "dappled_forest",
        "dark_forest", "deep_cold_ocean", "deep_dark", "deep_frozen_ocean",
        "deep_lukewarm_ocean", "deep_ocean", "desert", "dripstone_caves",
        "end_barrens", "end_highlands", "end_midlands", "eroded_badlands",
        "flower_forest", "forest", "frozen_ocean", "frozen_peaks", "frozen_river",
        "grove", "ice_spikes", "jagged_peaks", "jungle", "lukewarm_ocean",
        "lush_caves", "mangrove_swamp", "meadow", "mushroom_fields",
        "nether_wastes", "ocean", "old_growth_birch_forest",
        "old_growth_pine_taiga", "old_growth_spruce_taiga", "pale_garden",
        "plains", "river", "savanna", "savanna_plateau", "small_end_islands",
        "snowy_beach", "snowy_plains", "snowy_slopes", "snowy_taiga",
        "soul_sand_valley", "sparse_jungle", "stony_peaks", "stony_shore",
        "sulfur_caves", "sunflower_plains", "swamp", "taiga", "the_end",
        "the_void", "warm_ocean", "warped_forest", "windswept_forest",
        "windswept_gravelly_hills", "windswept_hills", "windswept_savanna",
        "wooded_badlands");

    @Test
    void packShipsNoBiomeFiles() throws IOException {
        assertTrue(Files.isDirectory(DATA), "data directory missing");
        List<String> offenders = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(DATA)) {
            stream.filter(Files::isRegularFile)
                .map(p -> DATA.relativize(p).toString().replace('\\', '/'))
                .filter(rel -> rel.contains("worldgen/biome/"))
                .forEach(offenders::add);
        }
        assertEquals(List.of(), offenders,
            "this jar must ship no worldgen/biome files (biome purity)");
    }

    @Test
    void everyBiomeReferenceIsVanilla() throws IOException {
        List<String> offenders = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(DATA)) {
            stream.filter(Files::isRegularFile)
                .filter(p -> p.toString().endsWith(".json"))
                .forEach(p -> collectBiomeRefs(p, offenders));
        }
        assertEquals(List.of(), offenders,
            "all biome_is references must be minecraft: biomes");
    }

    @Test
    void classpathBiomeListEqualsPinnedVanillaList() throws Exception {
        Set<String> actual = biomeIdsOnClasspath();
        Set<String> expected = new TreeSet<>(VANILLA_26_3);
        assertEquals(expected, actual,
            "runtime biome set drifted from the pinned vanilla 26.3 list"
                + " — re-pin consciously after reviewing the MC changelog");
    }

    private static void collectBiomeRefs(Path file, List<String> offenders) {
        com.google.gson.JsonElement root;
        try {
            root = com.google.gson.JsonParser.parseString(Files.readString(file));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        walk(root, file, offenders);
    }

    private static void walk(com.google.gson.JsonElement node, Path file,
                             List<String> offenders) {
        if (node.isJsonObject()) {
            com.google.gson.JsonObject object = node.getAsJsonObject();
            if (object.has("biome_is")) {
                com.google.gson.JsonElement refs = object.get("biome_is");
                if (refs.isJsonArray()) {
                    refs.getAsJsonArray().forEach(
                        ref -> checkBiomeRef(ref.getAsString(), file, offenders));
                } else {
                    checkBiomeRef(refs.getAsString(), file, offenders);
                }
            }
            object.entrySet().forEach(e -> walk(e.getValue(), file, offenders));
        } else if (node.isJsonArray()) {
            node.getAsJsonArray().forEach(el -> walk(el, file, offenders));
        }
    }

    private static void checkBiomeRef(String ref, Path file, List<String> offenders) {
        // holder-set entries may be tags: "#minecraft:is_overworld"
        String id = ref.startsWith("#") ? ref.substring(1) : ref;
        if (!id.startsWith("minecraft:")) {
            offenders.add(file + ": " + ref);
        }
    }

    /** Union of every {@code data/minecraft/worldgen/biome} on the classpath. */
    private static Set<String> biomeIdsOnClasspath() throws Exception {
        Set<String> ids = new TreeSet<>();
        Enumeration<URL> urls =
            BiomePurityTest.class.getClassLoader().getResources(BIOME_DIR);
        while (urls.hasMoreElements()) {
            URL url = urls.nextElement();
            if ("jar".equals(url.getProtocol())) {
                JarURLConnection connection = (JarURLConnection) url.openConnection();
                connection.setUseCaches(false);
                try (java.util.jar.JarFile jar = connection.getJarFile()) {
                    jar.stream()
                        .filter(e -> !e.isDirectory())
                        .map(e -> e.getName())
                        .filter(name -> name.startsWith(BIOME_DIR + "/")
                            && name.endsWith(".json"))
                        .map(name -> name.substring(
                            BIOME_DIR.length() + 1, name.length() - ".json".length()))
                        .forEach(ids::add);
                }
            } else if ("file".equals(url.getProtocol())) {
                Path dir = Path.of(url.toURI());
                try (Stream<Path> stream = Files.list(dir)) {
                    stream.filter(p -> p.toString().endsWith(".json"))
                        .map(p -> p.getFileName().toString())
                        .map(n -> n.substring(0, n.length() - ".json".length()))
                        .forEach(ids::add);
                }
            }
        }
        return ids;
    }
}
