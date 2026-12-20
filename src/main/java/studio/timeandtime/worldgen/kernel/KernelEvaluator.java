package studio.timeandtime.worldgen.kernel;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Frozen kernel evaluator: climate, terrain height, density, biome pick and
 * surface rule. Mirrors tools/speceval.py exactly (verified by golden tests).
 */
public final class KernelEvaluator {
    private static final String[] BIOME_PARAMETERS = {
        "temperature", "humidity", "continentalness", "erosion", "ridges"
    };
    private final SpecBundle spec;
    private final long seed;
    private final List<String> climateOrder;
    private final List<String> terrainOrder;
    private final Map<String, NoiseSampler> noises;
    private final JsonObject climateVars;
    private final JsonObject terrainVars;
    private final JsonElement densityExpr;
    private final JsonArray biomeEntries;
    private final Map<String, JsonObject> surfaceByBiome;
    private final double seaLevel;
    private final int terrainMaxY;

    public KernelEvaluator(SpecBundle spec, long seed) {
        this.spec = spec;
        this.seed = seed;
        this.climateOrder = SpecBundle.evalOrder(spec.climate(), "climate");
        this.terrainOrder = SpecBundle.evalOrder(spec.terrain(), "terrain");
        this.climateVars = SpecBundle.vars(spec.climate());
        this.terrainVars = SpecBundle.vars(spec.terrain());
        this.densityExpr = spec.terrain().get("density");
        this.biomeEntries = spec.biomes().getAsJsonArray("biomes");
        this.seaLevel = spec.seaLevel();
        this.terrainMaxY = spec.terrainMaxY();

        JsonObject noiseDefs = spec.noise().getAsJsonObject("noises");
        Map<String, NoiseSampler> map = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> entry : noiseDefs.entrySet()) {
            String id = entry.getKey();
            JsonObject def = entry.getValue().getAsJsonObject();
            int firstOctave = def.get("first_octave").getAsInt();
            JsonArray amps = def.getAsJsonArray("amplitudes");
            double[] amplitudes = new double[amps.size()];
            for (int i = 0; i < amplitudes.length; i++) {
                amplitudes[i] = amps.get(i).getAsDouble();
            }
            long noiseSeed = KernelMath.splitmix64(seed ^ KernelMath.fnv1a64(id));
            map.put(id, new NoiseSampler(noiseSeed, firstOctave, amplitudes));
        }
        this.noises = Collections.unmodifiableMap(map);

        Map<String, JsonObject> surfaceMap = new LinkedHashMap<>();
        JsonObject byBiome = spec.surface().getAsJsonObject("by_biome");
        if (byBiome != null) {
            for (Map.Entry<String, JsonElement> entry : byBiome.entrySet()) {
                surfaceMap.put(entry.getKey(), entry.getValue().getAsJsonObject());
            }
        }
        this.surfaceByBiome = Collections.unmodifiableMap(surfaceMap);
    }

    public record Column(double x, double z, Map<String, Double> ctx, int height, String biome) {
    }

    public long seed() {
        return seed;
    }

    public SpecBundle spec() {
        return spec;
    }

    // --- expression evaluator ------------------------------------------------

    public double eval(JsonElement node, Map<String, Double> ctx, double x, double y, double z) {
        if (node instanceof JsonPrimitive primitive && primitive.isNumber()) {
            return primitive.getAsDouble();
        }
        if (!node.isJsonObject()) {
            throw new IllegalArgumentException("expression node must be an object or number");
        }
        JsonObject obj = node.getAsJsonObject();
        String op = obj.get("op").getAsString();
        switch (op) {
            case "const":
                return obj.get("value").getAsDouble();
            case "var": {
                String name = obj.get("name").getAsString();
                Double value = ctx.get(name);
                if (value == null) {
                    throw new IllegalStateException("unknown var " + name);
                }
                return value;
            }
            case "y":
                return y;
            case "noise": {
                String name = obj.get("noise").getAsString();
                NoiseSampler noise = noises.get(name);
                if (noise == null) {
                    throw new IllegalStateException("unknown noise " + name);
                }
                double xs = obj.has("xz_scale") ? obj.get("xz_scale").getAsDouble() : 1.0;
                double ys = obj.has("y_scale") ? obj.get("y_scale").getAsDouble() : 0.0;
                double ox = obj.has("offset_x") ? obj.get("offset_x").getAsDouble() : 0.0;
                double oz = obj.has("offset_z") ? obj.get("offset_z").getAsDouble() : 0.0;
                if (ys == 0.0) {
                    return noise.sample2(x * xs + ox, z * xs + oz);
                }
                return noise.sample3(x * xs + ox, y * ys, z * xs + oz);
            }
            case "add":
                return eval(obj.get("a"), ctx, x, y, z) + eval(obj.get("b"), ctx, x, y, z);
            case "sub":
                return eval(obj.get("a"), ctx, x, y, z) - eval(obj.get("b"), ctx, x, y, z);
            case "mul":
                return eval(obj.get("a"), ctx, x, y, z) * eval(obj.get("b"), ctx, x, y, z);
            case "min": {
                double a = eval(obj.get("a"), ctx, x, y, z);
                double b = eval(obj.get("b"), ctx, x, y, z);
                return a <= b ? a : b;
            }
            case "max": {
                double a = eval(obj.get("a"), ctx, x, y, z);
                double b = eval(obj.get("b"), ctx, x, y, z);
                return a >= b ? a : b;
            }
            case "abs":
                return Math.abs(eval(obj.get("a"), ctx, x, y, z));
            case "neg":
                return -eval(obj.get("a"), ctx, x, y, z);
            case "clamp": {
                double v = eval(obj.get("a"), ctx, x, y, z);
                double lo = obj.get("min").getAsDouble();
                double hi = obj.get("max").getAsDouble();
                return KernelMath.clamp(v, lo, hi);
            }
            case "mix": {
                double a = eval(obj.get("a"), ctx, x, y, z);
                double b = eval(obj.get("b"), ctx, x, y, z);
                double t = KernelMath.clamp(eval(obj.get("t"), ctx, x, y, z), 0.0, 1.0);
                return a + (b - a) * t;
            }
            case "spline": {
                double inp = eval(obj.get("input"), ctx, x, y, z);
                JsonArray pts = obj.getAsJsonArray("points");
                JsonObject first = pts.get(0).getAsJsonObject();
                if (inp <= first.get("at").getAsDouble()) {
                    return evalValue(first.get("value"), ctx, x, y, z);
                }
                JsonObject last = pts.get(pts.size() - 1).getAsJsonObject();
                if (inp >= last.get("at").getAsDouble()) {
                    return evalValue(last.get("value"), ctx, x, y, z);
                }
                for (int i = 0; i < pts.size() - 1; i++) {
                    JsonObject p0 = pts.get(i).getAsJsonObject();
                    JsonObject p1 = pts.get(i + 1).getAsJsonObject();
                    double at1 = p1.get("at").getAsDouble();
                    if (inp <= at1) {
                        double at0 = p0.get("at").getAsDouble();
                        double t = (inp - at0) / (at1 - at0);
                        double v0 = evalValue(p0.get("value"), ctx, x, y, z);
                        double v1 = evalValue(p1.get("value"), ctx, x, y, z);
                        return v0 + t * (v1 - v0);
                    }
                }
                return evalValue(last.get("value"), ctx, x, y, z);
            }
            default:
                throw new IllegalArgumentException("unknown op " + op);
        }
    }

    private double evalValue(JsonElement value, Map<String, Double> ctx, double x, double y, double z) {
        if (value instanceof JsonPrimitive primitive && primitive.isNumber()) {
            return primitive.getAsDouble();
        }
        return eval(value, ctx, x, y, z);
    }

    // --- column evaluation ---------------------------------------------------

    public Column column(double x, double z) {
        Map<String, Double> ctx = new LinkedHashMap<>();
        for (String name : climateOrder) {
            ctx.put(name, eval(climateVars.get(name), ctx, x, 0.0, z));
        }
        ctx.put("y", 0.0);
        for (String name : terrainOrder) {
            ctx.put(name, eval(terrainVars.get(name), ctx, x, 0.0, z));
        }
        String biome = pickBiome(ctx);
        ctx.put("biome", 0.0);
        int top = (int) Math.floor(ctx.get("height"));
        top = Math.max(-64, Math.min(terrainMaxY, top));
        return new Column(x, z, Collections.unmodifiableMap(ctx), top, biome);
    }

    public String pickBiome(Map<String, Double> ctx) {
        String best = null;
        double bestD = Double.POSITIVE_INFINITY;
        for (JsonElement entryEl : biomeEntries) {
            JsonObject entry = entryEl.getAsJsonObject();
            JsonObject params = entry.getAsJsonObject("parameters");
            double d = 0.0;
            for (String key : BIOME_PARAMETERS) {
                double diff = ctx.getOrDefault(key, 0.0) - params.get(key).getAsDouble();
                d += diff * diff;
            }
            double offset = entry.has("offset") ? entry.get("offset").getAsDouble() : 0.0;
            d -= offset;
            if (d < bestD) {
                bestD = d;
                best = entry.get("biome").getAsString();
            }
        }
        return best;
    }

    public double density(double x, double y, double z, Map<String, Double> ctx) {
        return eval(densityExpr, ctx, x, y, z);
    }

    public double density(Column col, double y) {
        return density(col.x(), y, col.z(), col.ctx());
    }

    /** Returns the surface block id at {@code depth} below the column top, or null for default stone. */
    public String surfaceBlock(Column col, int depth) {
        JsonObject rules = spec.surface();
        String biome = col.biome();
        int sea = (int) seaLevel;
        int top = col.height();
        String shortName = biome.contains(":") ? biome.substring(biome.indexOf(':') + 1) : biome;

        if (top < sea - 1 && depth <= 2) {
            JsonObject under = rules.getAsJsonObject("underwater");
            String key = top >= sea - 6 ? "shallow" : "deep";
            if (under != null && under.has(key)) {
                return under.get(key).getAsString();
            }
            return "minecraft:gravel";
        }

        JsonObject rule = surfaceByBiome.get(shortName);
        if (rule == null) {
            rule = surfaceByBiome.get(biome);
        }
        if (rule == null) {
            rule = rules.getAsJsonObject("default");
        }

        int snow = rules.has("snow_above_y") ? rules.get("snow_above_y").getAsInt() : 999999;
        if (top >= snow && depth == 0) {
            return rule.has("top_snow") ? rule.get("top_snow").getAsString() : rule.get("top").getAsString();
        }
        if (depth == 0) {
            return rule.get("top").getAsString();
        }
        int defaultDepth = rules.getAsJsonObject("default").get("depth").getAsInt();
        if (depth < defaultDepth) {
            return rule.get("filler").getAsString();
        }
        return null;
    }
}
