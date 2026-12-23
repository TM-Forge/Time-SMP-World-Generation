package studio.timeandtime.worldgen.spec;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.annotations.SerializedName;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The frozen world spec ({@code spec/world.json}), shipped into the jar at
 * {@code /twg/spec/world.json} by {@code processResources}.
 *
 * <p>One file holds every pin of the system (decision D3, pin mode C):
 * <ul>
 *   <li>{@code contract} — world shape (D1) that {@link
 *       studio.timeandtime.worldgen.guard.ContractLock} asserts against the
 *       live dimension;</li>
 *   <li>{@code manifest} — sha256 of every shipped {@code data/**} file, verified
 *       fail-closed at mod init by {@link studio.timeandtime.worldgen.guard.DataPin};</li>
 *   <li>{@code golden} — heights at fixed coordinates for the control seed,
 *       compared by {@code /twg golden};</li>
 *   <li>{@code peak} — the highest heightmap seen when the world was pinned,
 *       compared by {@code /twg peakcheck}.</li>
 * </ul>
 *
 * <p>Loading is fail-closed: an unreadable or malformed spec throws.
 */
public final class TwgSpec {
    public static final String RESOURCE = "/twg/spec/world.json";

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static volatile TwgSpec cached;

    public final int schema;
    public final String kernel;
    public final Contract contract;
    public final Manifest manifest;
    public final Golden golden;
    public final Peak peak;

    private TwgSpec(int schema, String kernel, Contract contract, Manifest manifest,
                    Golden golden, Peak peak) {
        this.schema = schema;
        this.kernel = kernel;
        this.contract = contract;
        this.manifest = manifest;
        this.golden = golden;
        this.peak = peak;
    }

    /**
     * Loads and parses the shipped spec; never returns null (fail-closed).
     *
     * <p>{@code contract} and {@code manifest} always come from the jar — the
     * manifest has to pin <em>this</em> jar's data. {@code golden} and
     * {@code peak} are overridden by the world-local pin file
     * ({@code <game dir>/twg-spec-world.json}, written by {@code /twg pin} on
     * any world that is not the dev control world) when one exists, so a
     * pin survives server restarts.
     */
    public static TwgSpec get() {
        TwgSpec local = cached;
        if (local != null) {
            return local;
        }
        synchronized (TwgSpec.class) {
            if (cached != null) {
                return cached;
            }
            TwgSpec spec;
            try (InputStream in = TwgSpec.class.getResourceAsStream(RESOURCE)) {
                if (in == null) {
                    throw new IllegalStateException(
                        "TWG spec missing: resource " + RESOURCE + " not found in the jar");
                }
                spec = parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            } catch (IOException e) {
                throw new UncheckedIOException("TWG spec unreadable: " + RESOURCE, e);
            }
            cached = withLocalPinOverlay(spec);
            return cached;
        }
    }

    /** Overlays golden/peak from the world-local pin file, if present. */
    private static TwgSpec withLocalPinOverlay(TwgSpec jarSpec) {
        Path local = localPinPath();
        if (local == null || !Files.isRegularFile(local)) {
            return jarSpec;
        }
        TwgSpec overlay;
        try {
            overlay = parse(Files.readString(local, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            // A pin file the operator cannot read is a broken lock, not a
            // hint: fail closed with a way out.
            throw new IllegalStateException(
                "TWG local pin file is unreadable: " + local
                    + " (" + e.getMessage() + ") — fix or delete it to fall back"
                    + " to the pin shipped in the jar", e);
        }
        TwgSpec merged = jarSpec;
        if (overlay.goldenPinned()) {
            merged = merged.withGolden(overlay.golden);
        }
        if (overlay.peakPinned()) {
            merged = merged.withPeak(overlay.peak);
        }
        return merged;
    }

    /** {@code <game dir>/twg-spec-world.json}, or null outside a game runtime. */
    private static Path localPinPath() {
        try {
            return net.fabricmc.loader.api.FabricLoader.getInstance()
                .getGameDir().toAbsolutePath().normalize()
                .resolve("twg-spec-world.json");
        } catch (RuntimeException | LinkageError e) {
            return null; // unit tests / non-fabric harnesses
        }
    }

    /** Parses spec JSON text; throws on malformed content (fail-closed). */
    public static TwgSpec parse(String json) {
        TwgSpec spec = GSON.fromJson(json, TwgSpec.class);
        if (spec == null) {
            throw new IllegalStateException("TWG spec is empty");
        }
        if (spec.contract == null) {
            throw new IllegalStateException("TWG spec has no contract");
        }
        if (spec.contract.minY == 0 && spec.contract.height == 0) {
            throw new IllegalStateException("TWG spec contract is not populated");
        }
        return spec;
    }

    /** The repo-root file the dev layout uses ({@code run/../spec/world.json}). */
    public static Path repoSpecPath(Path gameDir) {
        return gameDir.resolve("..").resolve("spec").resolve("world.json").normalize();
    }

    /** Writes updated spec JSON (used by {@code /twg pin}); refreshes the cache. */
    public static void write(Path target, TwgSpec spec) throws IOException {
        Files.createDirectories(target.getParent());
        Files.writeString(target, GSON.toJson(spec) + "\n", StandardCharsets.UTF_8);
        synchronized (TwgSpec.class) {
            cached = spec;
        }
    }

    /** A copy of this spec with a new golden column. */
    public TwgSpec withGolden(Golden newGolden) {
        return new TwgSpec(schema, kernel, contract, manifest, newGolden, peak);
    }

    /** A copy of this spec with a new peak pin. */
    public TwgSpec withPeak(Peak newPeak) {
        return new TwgSpec(schema, kernel, contract, manifest, golden, newPeak);
    }

    public boolean goldenPinned() {
        return golden != null && golden.points != null && !golden.points.isEmpty();
    }

    public boolean peakPinned() {
        return peak != null && peak.heightmap > 0;
    }

    public boolean manifestPinned() {
        return manifest != null && manifest.files != null && !manifest.files.isEmpty();
    }

    /** World contract (decision D1): the shape every layer must agree on. */
    public static final class Contract {
        @SerializedName("min_y")
        public final int minY;
        public final int height;
        @SerializedName("logical_height")
        public final int logicalHeight;
        @SerializedName("sea_level")
        public final int seaLevel;
        @SerializedName("top_y")
        public final int topY;

        public Contract(int minY, int height, int logicalHeight, int seaLevel, int topY) {
            this.minY = minY;
            this.height = height;
            this.logicalHeight = logicalHeight;
            this.seaLevel = seaLevel;
            this.topY = topY;
        }
    }

    /** sha256 pin of every shipped {@code data/**} file. */
    public static final class Manifest {
        public final int count;
        public final Map<String, String> files;

        public Manifest(int count, Map<String, String> files) {
            this.count = count;
            this.files = files;
        }
    }

    /** Golden column: heights at fixed coordinates for one control seed. */
    public static final class Golden {
        public final long seed;
        public final int epsilon;
        public final List<Point> points;

        public Golden(long seed, int epsilon, List<Point> points) {
            this.seed = seed;
            this.epsilon = epsilon;
            this.points = points;
        }
    }

    /** One golden sample: absolute block Y of {@link Heightmap#WORLD_SURFACE}. */
    public static final class Point {
        public final int x;
        public final int z;
        public final int y;

        public Point(int x, int z, int y) {
            this.x = x;
            this.z = z;
            this.y = y;
        }
    }

    /** Peak pin from the first pregen pass (plan M4.4). */
    public static final class Peak {
        public final int heightmap;
        @SerializedName("chunk_x")
        public final int chunkX;
        @SerializedName("chunk_z")
        public final int chunkZ;
        public final long chunks;

        public Peak(int heightmap, int chunkX, int chunkZ, long chunks) {
            this.heightmap = heightmap;
            this.chunkX = chunkX;
            this.chunkZ = chunkZ;
            this.chunks = chunks;
        }
    }

    /** Empty golden/peak placeholders used before the first pin. */
    public static Golden emptyGolden() {
        return new Golden(0L, 0, new ArrayList<>());
    }
}
