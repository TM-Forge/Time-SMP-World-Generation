package studio.timeandtime.worldgen.adapter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import studio.timeandtime.worldgen.kernel.Bundles;
import studio.timeandtime.worldgen.kernel.SpecBundle;

/**
 * Guards the mod jar's own data namespace: every climate entry of the bundle
 * must render through an own {@code twg_v1} biome JSON, and the jar must never
 * ship {@code data/minecraft} worldgen data (rule 3).
 */
class GeneratedBiomeDataTest {
    private static JsonObject readResource(String path) {
        try (InputStream in = GeneratedBiomeDataTest.class.getResourceAsStream(path)) {
            assertNotNull(in, "missing classpath resource " + path);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            throw new AssertionError("failed to read " + path, e);
        }
    }

    @Test
    void everyClimateEntryRendersThroughAnOwnBiomeJson() {
        SpecBundle spec = Bundles.require("twg_v1");
        JsonArray biomes = spec.biomes().getAsJsonArray("biomes");
        Map<String, JsonObject> defaults = new HashMap<>();
        JsonObject defaultsJson = spec.biomes().getAsJsonObject("own_biome_defaults");
        for (String key : defaultsJson.keySet()) {
            defaults.put(key, defaultsJson.getAsJsonObject(key));
        }
        assertFalse(biomes.isEmpty());

        for (var element : biomes) {
            JsonObject entry = element.getAsJsonObject();
            String render = entry.has("render") ? entry.get("render").getAsString() : entry.get("biome").getAsString();
            assertTrue(render.startsWith("twg_v1:"), "biome " + entry.get("biome") + " must render through twg_v1");
            String shortName = render.substring("twg_v1:".length());
            JsonObject json = readResource("/data/twg_v1/worldgen/biome/" + shortName + ".json");

            assertTrue(defaults.containsKey(shortName), "missing own_biome_defaults[" + shortName + "]");
            JsonObject defaultsEntry = defaults.get(shortName);
            assertTrue(json.has("has_precipitation"));
            assertTrue(json.has("temperature"));
            assertTrue(json.has("downfall"));
            assertTrue(json.getAsJsonObject("effects").has("water_color"));
            JsonObject attributes = json.getAsJsonObject("attributes");
            assertTrue(attributes.has("minecraft:visual/sky_color"));
            assertTrue(attributes.has("minecraft:visual/fog_color"));
            assertTrue(attributes.has("minecraft:gameplay/natural_mob_spawns"));
            // 11 generation steps with no vanilla features (features come from our own kernel in later milestones)
            assertFalse(json.has("carvers") && json.getAsJsonArray("carvers").size() > 0);
            assertTrue(json.has("features"));
            JsonObject spawnAttribute = attributes.getAsJsonObject("minecraft:gameplay/natural_mob_spawns");
            // vanilla 26.3 requires the modifier key; "overlay" is what vanilla biomes use
            assertEquals("overlay", spawnAttribute.get("modifier").getAsString());
            var spawns = spawnAttribute
                .getAsJsonObject("argument")
                .getAsJsonObject("spawns_by_category");
            assertFalse(spawns.isEmpty());
            if (defaultsEntry.has("population")) {
                assertTrue(defaultsEntry.get("population").getAsInt() >= 0);
            }
        }
    }

    @Test
    void ownBiomesReferenceNoVanillaWorldgenContent() {
        SpecBundle spec = Bundles.require("twg_v1");
        for (var element : spec.biomes().getAsJsonArray("biomes")) {
            String render = element.getAsJsonObject().get("render").getAsString();
            String shortName = render.substring("twg_v1:".length());
            String raw = readResource("/data/twg_v1/worldgen/biome/" + shortName + ".json").toString();
            assertFalse(raw.contains("minecraft:placed_feature"), shortName + " must not reference vanilla placed features");
            assertFalse(raw.contains("minecraft:configured_feature"), shortName + " must not reference vanilla configured features");
        }
    }

    @Test
    void modJarShipsNoMinecraftNamespacedData() {
        // Inspect the mod's own resource roots; the test classpath also contains
        // the Minecraft jar, so a classloader lookup cannot distinguish them.
        Path sourceData = Path.of("src", "main", "resources", "data");
        assertFalse(
            Files.exists(sourceData.resolve("minecraft")),
            "rule 3: mod jar must not ship data/minecraft worldgen data"
        );
        Path buildData = Path.of("build", "resources", "main", "data");
        if (Files.exists(buildData)) {
            try (Stream<Path> namespaces = Files.list(buildData)) {
                assertTrue(
                    namespaces.map(p -> p.getFileName().toString()).noneMatch("minecraft"::equals),
                    "rule 3: built mod resources must not contain data/minecraft"
                );
            } catch (IOException e) {
                throw new AssertionError("failed to list " + buildData, e);
            }
        }
    }
}