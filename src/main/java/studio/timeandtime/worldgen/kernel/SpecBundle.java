package studio.timeandtime.worldgen.kernel;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A frozen Time WorldGen spec bundle loaded from the mod jar.
 *
 * <p>This is our own data schema (not vanilla worldgen JSON). Loading is
 * fail-closed: every file's sha256 must match {@code bundle.json}, and the
 * bundle must declare {@code origin=own}.
 */
public final class SpecBundle {
    private static final List<String> FILES = List.of(
        "world.json",
        "noise.json",
        "climate.json",
        "terrain.json",
        "biomes.json",
        "surface.json",
        "features.json",
        "structures.json"
    );

    private final String id;
    private final String namespace;
    private final String manifestSha256;
    private final JsonObject manifest;
    private final JsonObject world;
    private final JsonObject noise;
    private final JsonObject climate;
    private final JsonObject terrain;
    private final JsonObject biomes;
    private final JsonObject surface;
    private final JsonObject features;
    private final JsonObject structures;

    private SpecBundle(
        String id,
        String namespace,
        String manifestSha256,
        JsonObject manifest,
        JsonObject world,
        JsonObject noise,
        JsonObject climate,
        JsonObject terrain,
        JsonObject biomes,
        JsonObject surface,
        JsonObject features,
        JsonObject structures
    ) {
        this.id = id;
        this.namespace = namespace;
        this.manifestSha256 = manifestSha256;
        this.manifest = manifest;
        this.world = world;
        this.noise = noise;
        this.climate = climate;
        this.terrain = terrain;
        this.biomes = biomes;
        this.surface = surface;
        this.features = features;
        this.structures = structures;
    }

    /** Loads {@code /twg/spec/twg_v1} from the classpath and verifies all hashes. */
    public static SpecBundle loadBundled() {
        return load("/twg/spec/twg_v1", "twg_v1");
    }

    public static SpecBundle load(String resourcePrefix, String expectedId) {
        String base = resourcePrefix.endsWith("/") ? resourcePrefix : resourcePrefix + "/";
        String manifestText = readText(base + "bundle.json");
        String manifestSha256 = sha256Hex(manifestText.getBytes(StandardCharsets.UTF_8));
        JsonObject manifest = parseObject(manifestText, base + "bundle.json");

        String id = manifest.get("id").getAsString();
        if (!id.equals(expectedId)) {
            throw new IllegalStateException("bundle id mismatch: expected " + expectedId + ", got " + id);
        }
        if (!"own".equals(manifest.get("origin").getAsString())) {
            throw new IllegalStateException("bundle " + id + " must declare origin=own");
        }
        String namespace = manifest.get("namespace").getAsString();
        JsonObject files = manifest.getAsJsonObject("files");
        if (files == null) {
            throw new IllegalStateException("bundle " + id + " is missing manifest.files");
        }
        if (files.size() != FILES.size()) {
            throw new IllegalStateException("bundle " + id + " manifest lists " + files.size() + " files, expected " + FILES.size());
        }

        JsonObject[] parsed = new JsonObject[FILES.size()];
        for (int i = 0; i < FILES.size(); i++) {
            String name = FILES.get(i);
            String text = readText(base + name);
            JsonElement expected = files.get(name);
            if (expected == null) {
                throw new IllegalStateException("bundle " + id + " manifest has no hash for " + name);
            }
            String actual = sha256Hex(text.getBytes(StandardCharsets.UTF_8));
            if (!actual.equals(expected.getAsString())) {
                throw new IllegalStateException("bundle " + id + " hash mismatch for " + name);
            }
            parsed[i] = parseObject(text, base + name);
        }

        SpecBundle bundle = new SpecBundle(
            id,
            namespace,
            manifestSha256,
            manifest,
            parsed[0],
            parsed[1],
            parsed[2],
            parsed[3],
            parsed[4],
            parsed[5],
            parsed[6],
            parsed[7]
        );
        bundle.checkWorldMatchesManifest();
        return bundle;
    }

    private void checkWorldMatchesManifest() {
        JsonObject mw = manifest.getAsJsonObject("world");
        if (mw == null) {
            throw new IllegalStateException("bundle " + id + " manifest is missing world lock");
        }
        for (String key : List.of("min_y", "height", "logical_height", "terrain_max_y", "peak_heightmap", "build_top_y")) {
            if (!mw.has(key) || mw.get(key).getAsInt() != world.get(key).getAsInt()) {
                throw new IllegalStateException("bundle " + id + " world." + key + " does not match manifest");
            }
        }
    }

    private static String readText(String resource) {
        try (InputStream in = SpecBundle.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("missing bundled resource " + resource);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("failed to read bundled resource " + resource, e);
        }
    }

    private static JsonObject parseObject(String text, String what) {
        JsonElement el = JsonParser.parseString(text);
        if (!el.isJsonObject()) {
            throw new IllegalStateException(what + " is not a JSON object");
        }
        return el.getAsJsonObject();
    }

    public static String sha256Hex(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(data);
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public String id() {
        return id;
    }

    public String namespace() {
        return namespace;
    }

    /** SHA-256 of the raw {@code bundle.json} bytes as shipped in the jar. */
    public String manifestSha256() {
        return manifestSha256;
    }

    public JsonObject manifest() {
        return manifest;
    }

    public JsonObject world() {
        return world;
    }

    public JsonObject noise() {
        return noise;
    }

    public JsonObject climate() {
        return climate;
    }

    public JsonObject terrain() {
        return terrain;
    }

    public JsonObject biomes() {
        return biomes;
    }

    public JsonObject surface() {
        return surface;
    }

    public JsonObject features() {
        return features;
    }

    public JsonObject structures() {
        return structures;
    }

    /**
     * A copy of this bundle with one surface entry removed.
     *
     * <p>Exists so a test can ask what a column would look like *without* a
     * surface rule and compare the two answers against each other: a rule whose
     * only observable effect is "some block is stone" cannot be told apart from
     * a biome that was already stone. Only the surface document is touched --
     * the manifest hash is deliberately left alone, because this copy is never
     * written to disk and must not pretend to be a shippable bundle.
     */
    public SpecBundle withoutSurfaceKey(String key) {
        JsonObject trimmed = surface.deepCopy();
        trimmed.remove(key);
        return new SpecBundle(id, namespace, manifestSha256, manifest, world, noise, climate,
            terrain, biomes, trimmed, features, structures);
    }

    public int minY() {
        return world.get("min_y").getAsInt();
    }

    public int height() {
        return world.get("height").getAsInt();
    }

    public int logicalHeight() {
        return world.get("logical_height").getAsInt();
    }

    public int seaLevel() {
        return world.get("sea_level").getAsInt();
    }

    public int terrainMaxY() {
        return world.get("terrain_max_y").getAsInt();
    }

    public int peakHeightmap() {
        return world.get("peak_heightmap").getAsInt();
    }

    public int buildTopY() {
        return world.get("build_top_y").getAsInt();
    }

    /** Returns the explicit evaluation order for a spec section ("eval_order"). */
    public static List<String> evalOrder(JsonObject section, String what) {
        JsonElement el = section.get("eval_order");
        if (el == null || !el.isJsonArray()) {
            throw new IllegalStateException(what + " is missing eval_order");
        }
        List<String> out = new ArrayList<>();
        for (JsonElement item : el.getAsJsonArray()) {
            out.add(item.getAsString());
        }
        return out;
    }

    public static JsonObject vars(JsonObject section) {
        return section.getAsJsonObject("vars");
    }

    public static Map<String, JsonElement> asMap(JsonObject object) {
        return object.asMap();
    }
}
