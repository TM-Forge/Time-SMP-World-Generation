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
    private final JsonElement densityNode;
    private final Map<String, Expr> climateExprs;
    private final Map<String, Expr> terrainExprs;
    private final Expr densityExpr;
    private final Map<String, Integer> slots;
    private final int ySlot;
    private final JsonArray biomeEntries;
    /**
     * Flat copy of the biome table, used by {@link #pickBiome(Map)}.
     *
     * <p>The biome lookup runs once per column and once per biome, so it is the
     * hottest loop in the generator. Reading it out of the {@link JsonArray} with
     * Gson means several map lookups and a boxing conversion per biome per
     * column; at 18 biomes that was survivable, but twg_v4 declares 59 and a
     * single {@code /locate structure} over ocean biomes tripped the server
     * watchdog (the thread sat inside this method). The same data is therefore
     * flattened once in the constructor: the inner loop becomes plain array
     * arithmetic with no allocation and no map access.
     */
    private final double[] biomeAnchorParams;
    private final double[] biomeAnchorOffsets;
    private final String[] biomeAnchorNames;
    /**
     * Vertical band per anchor (M21): 0 surface, 1 underground, 2 deep.
     *
     * <p>Mirrors {@code BAND_SURFACE/BAND_UNDERGROUND/BAND_DEEP} in
     * tools/speceval.py. Climate cannot say whether a column is a meadow or the
     * roof of a cavern, so before this existed {@code deep_dark} won about 4% of
     * the *surface*. An entry that declares no band is surface, which is what
     * keeps v1..v6 picking exactly as they did.
     */
    private final byte[] biomeAnchorBands;
    /** Lowest Y of the shallow cave family; mirrors {@code UNDERGROUND_TOP_Y}. */
    public static final double UNDERGROUND_TOP_Y = -32.0;

    public static final byte BAND_SURFACE = 0;
    public static final byte BAND_UNDERGROUND = 1;
    public static final byte BAND_DEEP = 2;
    private static final String[] BAND_NAMES = {"surface", "underground", "deep"};

    static byte bandIndex(String name) {
        for (byte i = 0; i < BAND_NAMES.length; i++) {
            if (BAND_NAMES[i].equals(name)) {
                return i;
            }
        }
        throw new IllegalArgumentException(
            "unknown biome band '" + name + "'; expected one of " + String.join(", ", BAND_NAMES));
    }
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
        this.densityNode = spec.terrain().get("density");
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

        // Flatten the biome anchors once. See the field comment: this loop runs
        // per column * per biome, and twg_v4 has 59 of them.
        int anchorCount = this.biomeEntries.size();
        int paramCount = BIOME_PARAMETERS.length;
        this.biomeAnchorParams = new double[anchorCount * paramCount];
        this.biomeAnchorOffsets = new double[anchorCount];
        this.biomeAnchorNames = new String[anchorCount];
        this.biomeAnchorBands = new byte[anchorCount];
        for (int i = 0; i < anchorCount; i++) {
            JsonObject entry = this.biomeEntries.get(i).getAsJsonObject();
            JsonObject params = entry.getAsJsonObject("parameters");
            for (int p = 0; p < paramCount; p++) {
                JsonElement value = params.get(BIOME_PARAMETERS[p]);
                this.biomeAnchorParams[i * paramCount + p] =
                    value == null ? 0.0 : value.getAsDouble();
            }
            JsonElement offset = entry.get("offset");
            this.biomeAnchorOffsets[i] = offset == null ? 0.0 : offset.getAsDouble();
            this.biomeAnchorNames[i] = entry.get("biome").getAsString();
            JsonElement band = entry.get("band");
            this.biomeAnchorBands[i] = band == null ? BAND_SURFACE : bandIndex(band.getAsString());
        }

        Map<String, Integer> slotMap = new LinkedHashMap<>();
        for (String name : climateOrder) {
            slotMap.putIfAbsent(name, slotMap.size());
        }
        for (String name : terrainOrder) {
            slotMap.putIfAbsent(name, slotMap.size());
        }
        this.ySlot = slotMap.computeIfAbsent("y", k -> slotMap.size());
        slotMap.putIfAbsent("biome", slotMap.size());
        this.slots = Collections.unmodifiableMap(slotMap);

        Map<String, Expr> compiledClimate = new LinkedHashMap<>();
        for (String name : climateOrder) {
            compiledClimate.put(name, compile(climateVars.get(name)));
        }
        this.climateExprs = Collections.unmodifiableMap(compiledClimate);
        Map<String, Expr> compiledTerrain = new LinkedHashMap<>();
        for (String name : terrainOrder) {
            compiledTerrain.put(name, compile(terrainVars.get(name)));
        }
        this.terrainExprs = Collections.unmodifiableMap(compiledTerrain);
        this.densityExpr = compile(densityNode);
    }

    public record Column(
        double x,
        double z,
        Map<String, Double> ctx,
        int height,
        String biome,
        double[] env
    ) {
    }

    public long seed() {
        return seed;
    }

    public SpecBundle spec() {
        return spec;
    }

    // --- compiled expression evaluator --------------------------------------

    /**
     * A spec expression compiled once at bundle load into a closure tree.
     *
     * <p>Package-private (not private) so {@code CoordinateOpsTest} can compile
     * a synthetic node: {@link #column} only ever compiles nodes that come from
     * a shipped bundle, and the shipped bundles predate op {@code x}/{@code z}.
     */
    interface Expr {
        double eval(double[] env, double x, double y, double z);
    }

    private int slot(String name) {
        Integer slot = slots.get(name);
        if (slot == null) {
            throw new IllegalStateException("unknown var " + name + " in bundle " + spec.id());
        }
        return slot;
    }

    /** Compiles one JSON node. Package-private for {@code CoordinateOpsTest}. */
    Expr compile(JsonElement node) {
        if (node instanceof JsonPrimitive primitive && primitive.isNumber()) {
            double value = primitive.getAsDouble();
            return (env, x, y, z) -> value;
        }
        if (!node.isJsonObject()) {
            throw new IllegalArgumentException("expression node must be an object or number");
        }
        JsonObject obj = node.getAsJsonObject();
        String op = obj.get("op").getAsString();
        switch (op) {
            case "const": {
                double value = obj.get("value").getAsDouble();
                return (env, x, y, z) -> value;
            }
            case "var": {
                int slot = slot(obj.get("name").getAsString());
                return (env, x, y, z) -> env[slot];
            }
            case "y":
                return (env, x, y, z) -> y;
            case "x":
                return (env, x, y, z) -> x;
            case "z":
                return (env, x, y, z) -> z;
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
                // Optional coordinate expressions: when present they warp the sampled
                // position (domain warp), e.g. "x": {"op":"add","a":{"op":"x"}, ...}.
                Expr cx = obj.has("x") ? compile(obj.get("x")) : null;
                Expr cz = obj.has("z") ? compile(obj.get("z")) : null;
                if (ys == 0.0) {
                    if (cx == null && cz == null) {
                        return (env, x, y, z) -> noise.sample2(x * xs + ox, z * xs + oz);
                    }
                    return (env, x, y, z) -> {
                        double sx = (cx == null ? x : cx.eval(env, x, y, z)) * xs + ox;
                        double sz = (cz == null ? z : cz.eval(env, x, y, z)) * xs + oz;
                        return noise.sample2(sx, sz);
                    };
                }
                if (cx == null && cz == null) {
                    return (env, x, y, z) -> noise.sample3(x * xs + ox, y * ys, z * xs + oz);
                }
                return (env, x, y, z) -> {
                    double sx = (cx == null ? x : cx.eval(env, x, y, z)) * xs + ox;
                    double sz = (cz == null ? z : cz.eval(env, x, y, z)) * xs + oz;
                    return noise.sample3(sx, y * ys, sz);
                };
            }
            case "add": {
                Expr a = compile(obj.get("a"));
                Expr b = compile(obj.get("b"));
                return (env, x, y, z) -> a.eval(env, x, y, z) + b.eval(env, x, y, z);
            }
            case "sub": {
                Expr a = compile(obj.get("a"));
                Expr b = compile(obj.get("b"));
                return (env, x, y, z) -> a.eval(env, x, y, z) - b.eval(env, x, y, z);
            }
            case "mul": {
                Expr a = compile(obj.get("a"));
                Expr b = compile(obj.get("b"));
                return (env, x, y, z) -> a.eval(env, x, y, z) * b.eval(env, x, y, z);
            }
            case "min": {
                Expr a = compile(obj.get("a"));
                Expr b = compile(obj.get("b"));
                return (env, x, y, z) -> {
                    double av = a.eval(env, x, y, z);
                    double bv = b.eval(env, x, y, z);
                    return av <= bv ? av : bv;
                };
            }
            case "max": {
                Expr a = compile(obj.get("a"));
                Expr b = compile(obj.get("b"));
                return (env, x, y, z) -> {
                    double av = a.eval(env, x, y, z);
                    double bv = b.eval(env, x, y, z);
                    return av >= bv ? av : bv;
                };
            }
            case "abs": {
                Expr a = compile(obj.get("a"));
                return (env, x, y, z) -> Math.abs(a.eval(env, x, y, z));
            }
            case "neg": {
                Expr a = compile(obj.get("a"));
                return (env, x, y, z) -> -a.eval(env, x, y, z);
            }
            case "clamp": {
                Expr a = compile(obj.get("a"));
                double lo = obj.get("min").getAsDouble();
                double hi = obj.get("max").getAsDouble();
                return (env, x, y, z) -> KernelMath.clamp(a.eval(env, x, y, z), lo, hi);
            }
            case "mix": {
                Expr a = compile(obj.get("a"));
                Expr b = compile(obj.get("b"));
                Expr t = compile(obj.get("t"));
                return (env, x, y, z) -> {
                    double av = a.eval(env, x, y, z);
                    double bv = b.eval(env, x, y, z);
                    double tv = KernelMath.clamp(t.eval(env, x, y, z), 0.0, 1.0);
                    return av + (bv - av) * tv;
                };
            }
            case "spline": {
                Expr input = compile(obj.get("input"));
                JsonArray pts = obj.getAsJsonArray("points");
                int n = pts.size();
                double[] ats = new double[n];
                Expr[] values = new Expr[n];
                for (int i = 0; i < n; i++) {
                    JsonObject point = pts.get(i).getAsJsonObject();
                    ats[i] = point.get("at").getAsDouble();
                    values[i] = compile(point.get("value"));
                }
                return (env, x, y, z) -> {
                    double inp = input.eval(env, x, y, z);
                    if (inp <= ats[0]) {
                        return values[0].eval(env, x, y, z);
                    }
                    if (inp >= ats[n - 1]) {
                        return values[n - 1].eval(env, x, y, z);
                    }
                    int i = 0;
                    while (i < n - 2 && inp > ats[i + 1]) {
                        i++;
                    }
                    double t = (inp - ats[i]) / (ats[i + 1] - ats[i]);
                    double v0 = values[i].eval(env, x, y, z);
                    double v1 = values[i + 1].eval(env, x, y, z);
                    return v0 + t * (v1 - v0);
                };
            }
            default:
                throw new IllegalArgumentException("unknown op " + op);
        }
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
            case "x":
                return x;
            case "z":
                return z;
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
                double sx = obj.has("x") ? eval(obj.get("x"), ctx, x, y, z) : x;
                double sz = obj.has("z") ? eval(obj.get("z"), ctx, x, y, z) : z;
                if (ys == 0.0) {
                    return noise.sample2(sx * xs + ox, sz * xs + oz);
                }
                return noise.sample3(sx * xs + ox, y * ys, sz * xs + oz);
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
        double[] env = new double[slots.size()];
        Map<String, Double> ctx = new LinkedHashMap<>();
        for (String name : climateOrder) {
            double value = climateExprs.get(name).eval(env, x, 0.0, z);
            env[slot(name)] = value;
            ctx.put(name, value);
        }
        env[ySlot] = 0.0;
        ctx.put("y", 0.0);
        for (String name : terrainOrder) {
            double value = terrainExprs.get(name).eval(env, x, 0.0, z);
            env[slot(name)] = value;
            ctx.put(name, value);
        }
        String biome = pickBiome(ctx);
        env[slot("biome")] = 0.0;
        ctx.put("biome", 0.0);
        int top = (int) Math.floor(ctx.get("height"));
        top = Math.max(spec.minY(), Math.min(terrainMaxY, top));
        return new Column(x, z, Collections.unmodifiableMap(ctx), top, biome, env);
    }

    /**
     * The biome at a column, without evaluating the terrain stack.
     *
     * <p>{@link #column} computes every terrain noise because it also reports a
     * surface height. Biome lookup needs none of that: {@link #pickBiome} reads
     * only the five climate parameters. The biome source is asked for a biome
     * far more often than for a height (four times per chunk section, plus once
     * per candidate structure position during {@code /locate}), so evaluating
     * terrain there was pure waste — about a minute of it for one
     * {@code locate} across ocean biomes, which pushed the server nearly a
     * thousand ticks behind.
     *
     * <p>Must agree with {@code column(x, z).biome()} exactly for y >= 0. Both
     * call {@link #pickBiome} on the same climate values, and a test pins that.
     */
    public String biomeAt(double x, double z) {
        return biomeAt(x, z, 0.0);
    }

    /**
     * The biome at an absolute Y (M21).
     *
     * <p>Climate is y-independent, so only the climate stack is evaluated and
     * the band is then chosen from {@code y}: surface from 0 up, underground
     * down to -32, and underground plus deep below that. Calls with {@code y >= 0}
     * return exactly what {@link #biomeAt(double, double)} always did, which is
     * why the two-argument form is just this with y = 0.
     */
    public String biomeAt(double x, double z, double y) {
        double[] env = new double[slots.size()];
        Map<String, Double> ctx = new LinkedHashMap<>();
        for (String name : climateOrder) {
            double value = climateExprs.get(name).eval(env, x, 0.0, z);
            env[slot(name)] = value;
            ctx.put(name, value);
        }
        return pickBiome(ctx, y);
    }

    /** Surface pick (y = 0). Kept for callers that never look underground. */
    public String pickBiome(Map<String, Double> ctx) {
        return pickBiome(ctx, 0.0);
    }

    /**
     * Nearest climate anchor inside the bands reachable at {@code y}.
     *
     * <p>Hot path: once per column, over every biome. Reads the flat anchor
     * arrays built in the constructor rather than the JsonArray, keeping the
     * arithmetic, the offset subtraction and the strict {@code <} tie-break
     * identical to the previous Gson version so golden output cannot drift.
     *
     * <p>The band filter mirrors {@code Evaluator.pick_biome} in
     * tools/speceval.py. When a depth has no anchors of its own the surface
     * band is used, so a bundle that declares no underground biome (every
     * frozen v1..v6 table) keeps picking its surface biome rather than failing.
     */
    public String pickBiome(Map<String, Double> ctx, double y) {
        int paramCount = BIOME_PARAMETERS.length;
        // Hoist the column climate values out of the map once; indexing a
        // LinkedHashMap per biome was the second half of the cost.
        double[] target = new double[paramCount];
        for (int p = 0; p < paramCount; p++) {
            target[p] = ctx.getOrDefault(BIOME_PARAMETERS[p], 0.0);
        }
        byte first;
        byte second = -1;
        if (y >= 0.0) {
            first = BAND_SURFACE;
        } else if (y >= UNDERGROUND_TOP_Y) {
            first = BAND_UNDERGROUND;
        } else {
            first = BAND_UNDERGROUND;
            second = BAND_DEEP;
        }
        String best = nearestInBand(target, first);
        if (best == null && second >= 0) {
            best = nearestInBand(target, second);
        }
        if (best == null && first != BAND_SURFACE) {
            best = nearestInBand(target, BAND_SURFACE);
        }
        return best;
    }

    /** Null when no anchor belongs to {@code band}. */
    private String nearestInBand(double[] target, byte band) {
        int paramCount = BIOME_PARAMETERS.length;
        String best = null;
        double bestD = Double.POSITIVE_INFINITY;
        int anchorCount = biomeAnchorNames.length;
        for (int i = 0; i < anchorCount; i++) {
            if (biomeAnchorBands[i] != band) {
                continue;
            }
            int base = i * paramCount;
            double d = 0.0;
            for (int p = 0; p < paramCount; p++) {
                double diff = target[p] - biomeAnchorParams[base + p];
                d += diff * diff;
            }
            d -= biomeAnchorOffsets[i];
            if (d < bestD) {
                bestD = d;
                best = biomeAnchorNames[i];
            }
        }
        return best;
    }

    public double density(double x, double y, double z, Map<String, Double> ctx) {
        return eval(densityNode, ctx, x, y, z);
    }

    public double density(Column col, double y) {
        col.env()[ySlot] = y;
        return densityExpr.eval(col.env(), col.x(), y, col.z());
    }

    /**
     * Per-column surface rule resolved once: top block, filler block and the
     * filler depth, plus the underwater override used by shallow/deep water.
     */
    public record SurfaceProfile(
        String top,
        String filler,
        int fillerDepth,
        String underwater,
        int underwaterDepth
    ) {
        /** Block id at {@code depth} below the terrain top; {@code null} means stone. */
        public String blockAt(int depth) {
            if (underwater != null && depth < underwaterDepth) {
                return underwater;
            }
            if (depth == 0) {
                return top;
            }
            if (depth < fillerDepth) {
                return filler;
            }
            return null;
        }
    }

    public SurfaceProfile surfaceProfile(Column col) {
        JsonObject rules = spec.surface();
        int sea = (int) seaLevel;
        int top = col.height();
        String underwater = null;
        int underwaterDepth = 0;
        if (top < sea - 1) {
            JsonObject under = rules.getAsJsonObject("underwater");
            String key = top >= sea - 6 ? "shallow" : "deep";
            underwater = under != null && under.has(key) ? under.get(key).getAsString() : "minecraft:gravel";
            underwaterDepth = 3;
        }

        String shortName = col.biome().contains(":") ? col.biome().substring(col.biome().indexOf(':') + 1) : col.biome();
        JsonObject rule = surfaceByBiome.get(shortName);
        if (rule == null) {
            rule = surfaceByBiome.get(col.biome());
        }
        if (rule == null) {
            rule = rules.getAsJsonObject("default");
        }
        String topId = rule.get("top").getAsString();
        String filler = rule.get("filler").getAsString();
        // Above the treeline rock replaces soil regardless of what the biome asked
        // for. Without this the own `highlands` biome kept grass all the way up,
        // which is how a 2000m summit ended up looking like a green hill. Applied
        // before the snow test so a single rule covers every biome on the mountain.
        int stone = rules.has("stone_above_y") ? rules.get("stone_above_y").getAsInt() : Integer.MAX_VALUE;
        if (top >= stone) {
            topId = "minecraft:stone";
            filler = "minecraft:stone";
        }
        // Steepness is a property altitude cannot express: `stone_above_y` paints a
        // whole summit rock however flat it is, and every steep column in the v7
        // sample sat below it and kept its soil. A cliff is therefore decided by
        // comparing this column's top with the four 1-block neighbours, and the
        // rock lands after the biome and treeline rules but before snow, so a snowy
        // wall still caps white. Mirrors tools/speceval.py surface_rule exactly.
        JsonObject cliff = rules.getAsJsonObject("cliff");
        if (cliff != null && top >= sea && isCliff(col, cliff.get("min_step").getAsInt())) {
            topId = cliff.get("top").getAsString();
            filler = cliff.get("filler").getAsString();
        }
        int snow = rules.has("snow_above_y") ? rules.get("snow_above_y").getAsInt() : 999999;
        if (top >= snow && rule.has("top_snow")) {
            topId = rule.get("top_snow").getAsString();
        }
        int fillerDepth = rules.getAsJsonObject("default").get("depth").getAsInt();
        return new SurfaceProfile(topId, filler, fillerDepth, underwater, underwaterDepth);
    }

    /** Returns the surface block id at {@code depth} below the column top, or null for default stone. */
    public String surfaceBlock(Column col, int depth) {
        return surfaceProfile(col).blockAt(depth);
    }

    /**
     * True when a 1-block neighbour's top differs from this column's by at least
     * {@code minStep} blocks.
     *
     * <p>Probed on this same evaluator, so each neighbour pays one column
     * evaluation. Measuring at a coarser radius would answer a different
     * question: v7's height field moves several blocks per block on a wall and
     * almost nothing on the shoulder beside it, so the 1-block probe is what
     * separates the two.
     */
    public boolean isCliff(Column col, int minStep) {
        double x = col.x();
        double z = col.z();
        int h = col.height();
        if (Math.abs(column(x + 1, z).height() - h) >= minStep) {
            return true;
        }
        if (Math.abs(column(x - 1, z).height() - h) >= minStep) {
            return true;
        }
        if (Math.abs(column(x, z + 1).height() - h) >= minStep) {
            return true;
        }
        return Math.abs(column(x, z - 1).height() - h) >= minStep;
    }
}
