package studio.timeandtime.worldgen.pin;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Writes the world-local {@code twg_pin} datapack and pin records.
 *
 * <p>Rule 3: {@code minecraft:} worldgen data is never shipped in the mod jar;
 * it only lives inside a world's own {@code datapacks/twg_pin/} folder. This
 * class is pure Java (no Minecraft classes) so it can run from the pre-launch
 * entrypoint and in unit tests.
 */
public final class PinDatapackWriter {
    public static final String PACK_NAME = "twg_pin";
    public static final int DATA_PACK_FORMAT = 121;

    public static final String REL_PACK_META = "datapacks/" + PACK_NAME + "/pack.mcmeta";
    public static final String REL_DIMENSION = "datapacks/" + PACK_NAME + "/data/minecraft/dimension/overworld.json";
    public static final String REL_DIMENSION_TYPE = "datapacks/" + PACK_NAME + "/data/minecraft/dimension_type/overworld.json";
    public static final String REL_PIN = "data/twg/pin.json";
    public static final String REL_WORLD = "data/twg/world.json";

    private static final Gson PRETTY = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private PinDatapackWriter() {
    }

    public static Path packDir(Path worldDir) {
        return worldDir.resolve("datapacks").resolve(PACK_NAME);
    }

    public static Path pinFile(Path worldDir) {
        return worldDir.resolve("data").resolve("twg").resolve("pin.json");
    }

    public static Path worldFile(Path worldDir) {
        return worldDir.resolve("data").resolve("twg").resolve("world.json");
    }

    public static String json(JsonObject object) {
        return PRETTY.toJson(object) + "\n";
    }

    /** All files managed by twg inside a pinned world, keyed by relative path. */
    public static Map<String, String> expectedFiles(WorldPin pin) {
        Map<String, String> files = new LinkedHashMap<>();
        files.put(REL_PACK_META, packMeta(pin));
        files.put(REL_DIMENSION, dimension(pin));
        files.put(REL_DIMENSION_TYPE, dimensionType(pin));
        String pinJson = json(pin.toJson());
        files.put(REL_PIN, pinJson);
        files.put(REL_WORLD, pinJson);
        return files;
    }

    private static String packMeta(WorldPin pin) {
        JsonObject pack = new JsonObject();
        pack.addProperty("description", "Time WorldGen pin (" + pin.bundle() + ")");
        pack.addProperty("min_format", DATA_PACK_FORMAT);
        pack.addProperty("max_format", DATA_PACK_FORMAT);
        JsonObject root = new JsonObject();
        root.add("pack", pack);
        return json(root);
    }

    private static String dimension(WorldPin pin) {
        JsonObject generator = new JsonObject();
        generator.addProperty("type", "twg:frozen");
        generator.addProperty("bundle", pin.bundle());
        JsonObject root = new JsonObject();
        root.addProperty("type", "minecraft:overworld");
        root.add("generator", generator);
        return json(root);
    }

    private static String dimensionType(WorldPin pin) {
        JsonObject uniform = new JsonObject();
        uniform.addProperty("type", "minecraft:uniform");
        uniform.addProperty("min_inclusive", 0);
        uniform.addProperty("max_inclusive", 7);

        JsonObject attributes = new JsonObject();
        JsonObject ambient = new JsonObject();
        JsonObject mood = new JsonObject();
        mood.addProperty("block_search_extent", 8);
        mood.addProperty("offset", 2.0);
        mood.addProperty("sound", "minecraft:ambient.cave");
        mood.addProperty("tick_delay", 6000);
        ambient.add("mood", mood);
        attributes.add("minecraft:audio/ambient_sounds", ambient);

        JsonObject music = new JsonObject();
        JsonObject creative = new JsonObject();
        creative.addProperty("max_delay", 24000);
        creative.addProperty("min_delay", 12000);
        creative.addProperty("sound", "minecraft:music.creative");
        JsonObject defaultMusic = new JsonObject();
        defaultMusic.addProperty("max_delay", 24000);
        defaultMusic.addProperty("min_delay", 12000);
        defaultMusic.addProperty("sound", "minecraft:music.game");
        music.add("creative", creative);
        music.add("default", defaultMusic);
        attributes.add("minecraft:audio/background_music", music);

        JsonObject bedRule = new JsonObject();
        bedRule.addProperty("can_set_spawn", "always");
        bedRule.addProperty("can_sleep", "when_dark");
        JsonObject bedMessage = new JsonObject();
        bedMessage.addProperty("translate", "block.minecraft.bed.no_sleep");
        bedRule.add("error_message", bedMessage);
        attributes.add("minecraft:gameplay/bed_rule", bedRule);
        attributes.addProperty("minecraft:gameplay/nether_portal_spawns_piglin", true);
        attributes.addProperty("minecraft:gameplay/respawn_anchor_works", false);

        JsonObject strawRule = new JsonObject();
        strawRule.addProperty("can_set_spawn", "never");
        strawRule.addProperty("can_sleep", "when_dark");
        strawRule.addProperty("destroy_on_leave", true);
        JsonObject strawMessage = new JsonObject();
        strawMessage.addProperty("translate", "block.minecraft.bed.no_sleep");
        strawRule.add("error_message", strawMessage);
        attributes.add("minecraft:gameplay/straw_bed_rule", strawRule);

        attributes.addProperty("minecraft:visual/ambient_light_color", "#0a0a0a");
        attributes.addProperty("minecraft:visual/cloud_color", "#ccffffff");
        attributes.addProperty("minecraft:visual/cloud_height", 192.33);
        attributes.addProperty("minecraft:visual/fog_color", "#c0d8ff");
        attributes.addProperty("minecraft:visual/sky_color", "#78a7ff");

        JsonObject root = new JsonObject();
        root.addProperty("ambient_light", 0.0);
        root.add("attributes", attributes);
        root.addProperty("coordinate_scale", 1.0);
        root.addProperty("default_clock", "minecraft:overworld");
        root.addProperty("has_ceiling", false);
        root.addProperty("has_ender_dragon_fight", false);
        root.addProperty("has_skylight", true);
        root.addProperty("height", pin.height());
        root.addProperty("infiniburn", "#minecraft:infiniburn_overworld");
        root.addProperty("logical_height", pin.logicalHeight());
        root.addProperty("min_y", pin.minY());
        root.addProperty("monster_spawn_block_light_limit", 0);
        root.add("monster_spawn_light_level", uniform);
        root.addProperty("timelines", "#minecraft:in_overworld");
        return json(root);
    }

    /** Writes (or repairs) every world file for a pin. Returns relative paths written. */
    public static List<String> writeAll(Path worldDir, WorldPin pin) {
        Map<String, String> files = expectedFiles(pin);
        List<String> written = new ArrayList<>();
        for (Map.Entry<String, String> entry : files.entrySet()) {
            Path target = worldDir.resolve(entry.getKey());
            try {
                Files.createDirectories(target.getParent());
                Files.writeString(target, entry.getValue(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new PinException("failed to write " + target, e);
            }
            written.add(entry.getKey());
        }
        return written;
    }

    /** Returns a list of differences between the world on disk and the expected pin files. */
    public static List<String> verify(Path worldDir, WorldPin pin) {
        List<String> issues = new ArrayList<>();
        for (Map.Entry<String, String> entry : expectedFiles(pin).entrySet()) {
            Path target = worldDir.resolve(entry.getKey());
            if (!Files.exists(target)) {
                issues.add("missing " + entry.getKey());
                continue;
            }
            try {
                String actual = Files.readString(target, StandardCharsets.UTF_8);
                if (!actual.equals(entry.getValue())) {
                    issues.add("modified " + entry.getKey());
                }
            } catch (IOException e) {
                issues.add("unreadable " + entry.getKey() + ": " + e.getMessage());
            }
        }
        return issues;
    }

    /** Reads the pin from pin.json, falling back to world.json if the first copy is unreadable. */
    public static WorldPin readPin(Path worldDir) {
        Path pin = pinFile(worldDir);
        Path world = worldFile(worldDir);
        if (!Files.exists(pin) && !Files.exists(world)) {
            return null;
        }
        PinException firstError = null;
        for (Path source : List.of(pin, world)) {
            if (!Files.exists(source)) {
                continue;
            }
            try {
                String text = Files.readString(source, StandardCharsets.UTF_8);
                return WorldPin.fromJson(JsonParser.parseString(text).getAsJsonObject());
            } catch (IOException | RuntimeException e) {
                PinException wrapped = new PinException("corrupt " + source + ": " + e.getMessage(), e);
                if (firstError == null) {
                    firstError = wrapped;
                }
            }
        }
        throw firstError;
    }

    /** Replaces {@code world.json} with a copy of {@code pin.json} (or vice versa). */
    public static void ensureBothPinFiles(Path worldDir, WorldPin pin) {
        String canonical = json(pin.toJson());
        for (Path target : List.of(pinFile(worldDir), worldFile(worldDir))) {
            try {
                Files.createDirectories(target.getParent());
                Files.writeString(target, canonical, StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new PinException("failed to write " + target, e);
            }
        }
    }
}
