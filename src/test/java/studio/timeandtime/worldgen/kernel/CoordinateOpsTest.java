package studio.timeandtime.worldgen.kernel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * M15: the expression language gains op {@code x}/{@code z} and optional
 * coordinate expressions on op {@code noise} (the domain-warp hook twg_v7's
 * Larion-style coastline needs).
 *
 * <p>Two things are pinned here, and both matter more than the feature itself:
 *
 * <ol>
 *   <li><b>Both Java evaluators agree.</b> {@link KernelEvaluator} compiles a
 *       node into a closure tree ({@code compile}, used by {@code column}) and
 *       also interprets the raw JSON ({@code eval}, used by {@code density}).
 *       They are separate switch statements over the same op set; a new op added
 *       to one and forgotten in the other is exactly the kind of drift that
 *       makes {@code column} and {@code density} disagree about the same world.</li>
 *   <li><b>A noise node without coordinate keys still samples where it always
 *       did.</b> Frozen bundles v1..v6 must not move: the warp is opt-in per
 *       node, so an absent {@code x}/{@code z} has to be bit-identical to the
 *       pre-M15 sampler call.</li>
 * </ol>
 *
 * <p>Mirrors {@code tools/test_speceval_ops.py}; the numbers are the same in
 * both because the noise sampler itself is a shared implementation contract
 * (golden fixtures cover the sampler, these tests cover the op plumbing).
 */
class CoordinateOpsTest {
    private static final long SEED = 4860724894031800476L;
    private static final double X = 1234.5;
    private static final double Y = 64.0;
    private static final double Z = -5678.25;

    private static final KernelEvaluator EVAL =
        new KernelEvaluator(Bundles.require("twg_v6"), SEED);

    /**
     * Rebuilds a bundle noise sampler exactly the way {@link KernelEvaluator}'s
     * constructor does ({@code splitmix64(seed ^ fnv1a64(id))}), so a test can
     * state the expected sample directly instead of adding a production hook.
     */
    private static NoiseSampler sampler(String id) {
        JsonObject def = EVAL.spec().noise().getAsJsonObject("noises").get(id).getAsJsonObject();
        int firstOctave = def.get("first_octave").getAsInt();
        JsonArray amps = def.getAsJsonArray("amplitudes");
        double[] amplitudes = new double[amps.size()];
        for (int i = 0; i < amplitudes.length; i++) {
            amplitudes[i] = amps.get(i).getAsDouble();
        }
        long noiseSeed = KernelMath.splitmix64(SEED ^ KernelMath.fnv1a64(id));
        return new NoiseSampler(noiseSeed, firstOctave, amplitudes);
    }

    private static JsonElement node(String json) {
        return JsonParser.parseString(json);
    }

    /** The interpreted path ({@code density} uses this one). */
    private static double interpreted(String json) {
        return EVAL.eval(node(json), Map.of(), X, Y, Z);
    }

    /** The compiled closure path ({@code column} uses this one). */
    private static double compiled(String json) {
        double[] env = new double[16];
        return EVAL.compile(node(json)).eval(env, X, Y, Z);
    }

    private static void assertBothPaths(String name, String json, double expected) {
        assertEquals(expected, interpreted(json), 0.0, name + " (interpreted)");
        assertEquals(expected, compiled(json), 0.0, name + " (compiled)");
    }

    private static void assertPathsAgree(String name, String json) {
        assertEquals(interpreted(json), compiled(json), 0.0,
            name + " (interpreted vs compiled)");
    }

    @Test
    void coordinateOpsReadTheCoordinate() {
        assertBothPaths("op x", "{\"op\":\"x\"}", X);
        assertBothPaths("op y", "{\"op\":\"y\"}", Y);
        assertBothPaths("op z", "{\"op\":\"z\"}", Z);
    }

    @Test
    void noiseWithoutCoordinateKeysIsUnchanged() {
        // The pre-M15 call: sample2(x * xz_scale + offset_x, z * xz_scale + offset_z).
        // Bit-identical is the point -- this is the regression gate for v1..v6.
        NoiseSampler detail = sampler("detail");
        String plain = "{\"op\":\"noise\",\"noise\":\"detail\",\"xz_scale\":0.004}";
        assertBothPaths("noise plain", plain, detail.sample2(X * 0.004, Z * 0.004));
        assertPathsAgree("noise plain", plain);

        String plain3d =
            "{\"op\":\"noise\",\"noise\":\"detail\",\"xz_scale\":0.01,\"y_scale\":0.02}";
        assertBothPaths(
            "noise plain 3d", plain3d,
            detail.sample3(X * 0.01, Y * 0.02, Z * 0.01));
        assertPathsAgree("noise plain 3d", plain3d);
    }

    @Test
    void explicitIdentityCoordinatesAreANoOp() {
        String plain = "{\"op\":\"noise\",\"noise\":\"detail\",\"xz_scale\":0.004}";
        String identity =
            "{\"op\":\"noise\",\"noise\":\"detail\",\"xz_scale\":0.004,"
                + "\"x\":{\"op\":\"x\"},\"z\":{\"op\":\"z\"}}";
        assertEquals(interpreted(plain), interpreted(identity), 0.0, "identity xz");
        assertEquals(compiled(plain), compiled(identity), 0.0, "identity xz compiled");
    }

    @Test
    void coordinateExpressionShiftsTheSample() {
        // x + 1000, z - 250 must be the same sample as evaluating the plain
        // node at the shifted coordinate: that is what "warp" means here.
        String plain = "{\"op\":\"noise\",\"noise\":\"detail\",\"xz_scale\":0.004}";
        String warp = "{\"op\":\"noise\",\"noise\":\"detail\",\"xz_scale\":0.004,"
            + "\"x\":{\"op\":\"add\",\"a\":{\"op\":\"x\"},\"b\":{\"op\":\"const\",\"value\":1000.0}},"
            + "\"z\":{\"op\":\"add\",\"a\":{\"op\":\"z\"},\"b\":{\"op\":\"const\",\"value\":-250.0}}}";
        double atShifted = EVAL.eval(
            node(plain), Map.of(), X + 1000.0, Y, Z - 250.0);
        assertEquals(atShifted, interpreted(warp), 0.0, "warp == shifted sample");
        assertEquals(atShifted, compiled(warp), 0.0, "warp == shifted sample (compiled)");
        // A no-op warp would make this equality vacuous: prove it moved.
        assertNotEquals(interpreted(plain), interpreted(warp), "warp must move the value");

        String plain3d =
            "{\"op\":\"noise\",\"noise\":\"detail\",\"xz_scale\":0.01,\"y_scale\":0.02}";
        String warp3d = "{\"op\":\"noise\",\"noise\":\"detail\",\"xz_scale\":0.01,\"y_scale\":0.02,"
            + "\"x\":{\"op\":\"add\",\"a\":{\"op\":\"x\"},\"b\":{\"op\":\"const\",\"value\":1000.0}},"
            + "\"z\":{\"op\":\"add\",\"a\":{\"op\":\"z\"},\"b\":{\"op\":\"const\",\"value\":-250.0}}}";
        double atShifted3d = EVAL.eval(
            node(plain3d), Map.of(), X + 1000.0, Y, Z - 250.0);
        assertEquals(atShifted3d, interpreted(warp3d), 0.0, "warp 3d == shifted sample");
        assertEquals(atShifted3d, compiled(warp3d), 0.0, "warp 3d (compiled)");
    }

    @Test
    void nestedWarpNoiseMatchesTheReference() {
        // A coordinate expression may itself be warped by noise -- that is the
        // actual domain-warp shape (coastlines wobbled by a second field).
        String nested = "{\"op\":\"noise\",\"noise\":\"detail\",\"xz_scale\":0.004,"
            + "\"x\":{\"op\":\"add\",\"a\":{\"op\":\"x\"},\"b\":{\"op\":\"mul\","
            + "\"a\":{\"op\":\"noise\",\"noise\":\"weird\",\"xz_scale\":0.001},"
            + "\"b\":{\"op\":\"const\",\"value\":512.0}}}}";
        double weird = sampler("weird").sample2(X * 0.001, Z * 0.001);
        double expected = sampler("detail").sample2((X + 512.0 * weird) * 0.004, Z * 0.004);
        assertEquals(expected, interpreted(nested), 0.0, "nested warp (interpreted)");
        assertEquals(expected, compiled(nested), 0.0, "nested warp (compiled)");
    }

    @Test
    void scaleAndOffsetApplyAfterTheWarp() {
        String scaled = "{\"op\":\"noise\",\"noise\":\"detail\",\"xz_scale\":0.01,"
            + "\"offset_x\":7.0,\"offset_z\":-3.0,"
            + "\"x\":{\"op\":\"add\",\"a\":{\"op\":\"x\"},\"b\":{\"op\":\"const\",\"value\":1000.0}}}";
        double expected = sampler("detail").sample2((X + 1000.0) * 0.01 + 7.0, Z * 0.01 - 3.0);
        assertEquals(expected, interpreted(scaled), 0.0, "scale/offset after warp");
        assertEquals(expected, compiled(scaled), 0.0, "scale/offset after warp (compiled)");
    }

    @Test
    void frozenBundleColumnsDoNotMove() {
        // v6 never emits op x/z, so the new code paths are never taken by a
        // shipped spec. These values were captured from tools/speceval.py
        // *before* M15 (pre-change checkout) at seed 4860724894031800476, so
        // they pin both evaluators against the old behaviour, not against
        // themselves.
        record Sample(double x, double z, int height, String biome) {}
        Sample[] samples = {
            new Sample(0, 0, 89, "minecraft:beach"),
            new Sample(1234, -5678, 21, "minecraft:river"),
            new Sample(-4560, 2284, 508, "minecraft:ice_spikes"),
            new Sample(-30000, 30000, 79, "minecraft:snowy_beach"),
            new Sample(8192, 8192, 33, "minecraft:beach"),
        };
        KernelEvaluator v6 = new KernelEvaluator(Bundles.require("twg_v6"), SEED);
        for (Sample s : samples) {
            KernelEvaluator.Column col = v6.column(s.x(), s.z());
            assertEquals(s.height(), col.height(), "height at " + s.x() + "," + s.z());
            assertEquals(s.biome(), col.biome(), "biome at " + s.x() + "," + s.z());
            assertEquals(v6.pickBiome(col.ctx()), col.biome(),
                "biomeAt must equal column at " + s.x() + "," + s.z());
        }
    }
}
