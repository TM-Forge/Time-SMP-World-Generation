package studio.timeandtime.worldgen.pin;

import com.google.gson.JsonObject;
import studio.timeandtime.worldgen.kernel.SpecBundle;

/**
 * The bundle pin of a {@code twg}-managed world. Stored in
 * {@code <world>/data/twg/world.json} and mirrored in
 * {@code <world>/data/twg/pin.json} for recovery.
 */
public record WorldPin(
    int schema,
    String world,
    String bundle,
    String mcTested,
    String manifestSha256,
    int minY,
    int height,
    int logicalHeight,
    int terrainMaxY,
    int peakHeightmap,
    int buildTopY
) {
    public static final int SCHEMA = 1;

    public static WorldPin fromSpec(String worldName, SpecBundle spec) {
        return new WorldPin(
            SCHEMA,
            worldName,
            spec.id(),
            spec.manifest().has("mc_tested") ? spec.manifest().get("mc_tested").getAsString() : "",
            spec.manifestSha256(),
            spec.minY(),
            spec.height(),
            spec.logicalHeight(),
            spec.terrainMaxY(),
            spec.peakHeightmap(),
            spec.buildTopY()
        );
    }

    /** Verifies the bundle identity, manifest hash and height locks of this pin. */
    public void verify(SpecBundle spec, boolean strictBundleHash) {
        if (!spec.id().equals(bundle)) {
            throw new PinException("pin references bundle '" + bundle + "' but loaded bundle is '" + spec.id() + "'");
        }
        if (strictBundleHash && !spec.manifestSha256().equals(manifestSha256)) {
            throw new PinException(
                "pin manifest hash " + manifestSha256 + " does not match bundled " + bundle + " manifest " + spec.manifestSha256()
            );
        }
        if (minY != spec.minY()
            || height != spec.height()
            || logicalHeight != spec.logicalHeight()
            || terrainMaxY != spec.terrainMaxY()
            || peakHeightmap != spec.peakHeightmap()
            || buildTopY != spec.buildTopY()) {
            throw new PinException(
                "pin height locks (min_y=" + minY + ", height=" + height + ", logical_height=" + logicalHeight
                    + ", terrain_max_y=" + terrainMaxY + ", peak_heightmap=" + peakHeightmap + ", build_top_y=" + buildTopY
                    + ") do not match bundle " + bundle
            );
        }
    }

    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("schema", schema);
        o.addProperty("world", world);
        o.addProperty("bundle", bundle);
        o.addProperty("mc_tested", mcTested);
        o.addProperty("bundle_manifest_sha256", manifestSha256);
        o.addProperty("min_y", minY);
        o.addProperty("height", height);
        o.addProperty("logical_height", logicalHeight);
        o.addProperty("terrain_max_y", terrainMaxY);
        o.addProperty("peak_heightmap", peakHeightmap);
        o.addProperty("build_top_y", buildTopY);
        return o;
    }

    public static WorldPin fromJson(JsonObject o) {
        try {
            int schema = require(o, "schema").getAsInt();
            if (schema != SCHEMA) {
                throw new PinException("unsupported twg pin schema " + schema);
            }
            return new WorldPin(
                schema,
                require(o, "world").getAsString(),
                require(o, "bundle").getAsString(),
                optional(o, "mc_tested", ""),
                require(o, "bundle_manifest_sha256").getAsString(),
                require(o, "min_y").getAsInt(),
                require(o, "height").getAsInt(),
                require(o, "logical_height").getAsInt(),
                require(o, "terrain_max_y").getAsInt(),
                require(o, "peak_heightmap").getAsInt(),
                require(o, "build_top_y").getAsInt()
            );
        } catch (PinException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new PinException("corrupt twg pin: " + e.getMessage(), e);
        }
    }

    private static com.google.gson.JsonElement require(JsonObject o, String key) {
        com.google.gson.JsonElement el = o.get(key);
        if (el == null || el.isJsonNull()) {
            throw new PinException("twg pin is missing '" + key + "'");
        }
        return el;
    }

    private static String optional(JsonObject o, String key, String fallback) {
        com.google.gson.JsonElement el = o.get(key);
        return el == null || el.isJsonNull() ? fallback : el.getAsString();
    }
}
