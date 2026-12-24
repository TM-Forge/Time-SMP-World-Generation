package studio.timeandtime.worldgen.guard;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.annotations.SerializedName;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import studio.timeandtime.worldgen.spec.TwgSpec;

/**
 * World pin: the "world never gets cut" lock carried by the world itself.
 *
 * <p>The world folder keeps {@code twg-pin.json} recording which terrain and
 * which content the world was last generated under. On every server start the
 * pin is compared with the mod's current data ({@link DataPin} manifest):
 *
 * <ul>
 *   <li><b>no pin</b> → create one (fresh or first-boot worlds);</li>
 *   <li><b>terrain digest unchanged</b> → the world shape is identical: a
 *       changed <em>content</em> digest (biomes, features, structures — the
 *       additions a version bump brings) is <b>auto-accepted</b>: the pin
 *       updates itself and appends to {@code history}. Existing chunks keep
 *       their terrain because the density pipeline is byte-identical, so old
 *       and new chunks never swallow each other;</li>
 *   <li><b>terrain digest changed</b> (or the contract) → <b>block the boot</b>:
 *       generating further would cut the world. Roll the mod back, or decide
 *       to deliver a new world — there is no silent rebind for terrain.</li>
 * </ul>
 *
 * <p>The tier split is default-deny: a shipped path that does not look like
 * biome/feature/structure/placement content counts as terrain, so an unknown
 * file blocks instead of slipping through.
 */
public final class WorldPin {

    /** File at the world root (next to level.dat) — travels with world backups. */
    public static final String FILE_NAME = "twg-pin.json";

    /** Human label shown by {@code /twg verify} (spec kernel name). */
    public static final String LABEL = "twg-larion-1";

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private WorldPin() {
    }

    // ------------------------------------------------------------------ model

    /** Contract as recorded in the pin (snake_case, like spec/world.json). */
    public static final class ContractSnapshot {
        @SerializedName("min_y")
        public final int minY;
        public final int height;
        @SerializedName("logical_height")
        public final int logicalHeight;
        @SerializedName("sea_level")
        public final int seaLevel;
        @SerializedName("top_y")
        public final int topY;

        public ContractSnapshot(int minY, int height, int logicalHeight, int seaLevel, int topY) {
            this.minY = minY;
            this.height = height;
            this.logicalHeight = logicalHeight;
            this.seaLevel = seaLevel;
            this.topY = topY;
        }

        public static ContractSnapshot of(TwgSpec.Contract c) {
            return new ContractSnapshot(c.minY, c.height, c.logicalHeight, c.seaLevel, c.topY);
        }

        public boolean sameAs(ContractSnapshot other) {
            return other != null && minY == other.minY && height == other.height
                && logicalHeight == other.logicalHeight && seaLevel == other.seaLevel
                && topY == other.topY;
        }

        public String describe() {
            return "min_y=" + minY + " height=" + height + " logical=" + logicalHeight
                + " sea=" + seaLevel + " top=" + topY;
        }
    }

    /** One pin transition, kept forever so /twg verify can show the trail. */
    public static final class HistoryEntry {
        public final String from;
        public final String to;
        public final String at;
        public final String reason;

        public HistoryEntry(String from, String to, String at, String reason) {
            this.from = from;
            this.to = to;
            this.at = at;
            this.reason = reason;
        }
    }

    /** The pin file contents. */
    public static final class Pin {
        public final String label;
        public final String terrainDigest;
        public final String contentDigest;
        public final ContractSnapshot contract;
        public final String kernel;
        public final int schema;
        public final long seed;
        public final String createdAt;
        public final List<HistoryEntry> history;

        public Pin(String label, String terrainDigest, String contentDigest,
                   ContractSnapshot contract, String kernel, int schema, long seed,
                   String createdAt, List<HistoryEntry> history) {
            this.label = label;
            this.terrainDigest = terrainDigest;
            this.contentDigest = contentDigest;
            this.contract = contract;
            this.kernel = kernel;
            this.schema = schema;
            this.seed = seed;
            this.createdAt = createdAt;
            this.history = history == null ? new ArrayList<>() : history;
        }
    }

    /** Outcome of one check (blocked outcomes are turned into exceptions by the caller). */
    public enum Kind { CREATED, OK, CONTENT_UPDATED, BLOCKED }

    public record Outcome(Kind kind, String describe, Pin pin) {
    }

    // ------------------------------------------------------------ tier split

    /**
     * Content tier = additive worldgen (biomes, features, structures,
     * placement). Everything else — density functions, noise, carvers,
     * material rules, dimension types, tags, contract — is terrain and may
     * never change without cutting the world.
     */
    public static boolean isContentPath(String relativePath) {
        return relativePath.contains("worldgen/biome/")
            || relativePath.contains("worldgen/feature/")
            || relativePath.contains("worldgen/placed_feature/")
            || relativePath.contains("worldgen/structure/")
            || relativePath.contains("worldgen/structure_set/")
            || relativePath.contains("worldgen/template_pool/")
            || relativePath.contains("worldgen/processor_list/")
            || relativePath.contains("worldgen/placement/");
    }

    /**
     * Stable digest over one tier of {@code path=sha256} lines (sorted, so
     * jar enumeration order never matters). An empty tier hashes the empty
     * string — stable across runs.
     */
    public static String digestOf(Map<String, String> shippedDataFiles, boolean contentTier) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : new TreeMap<>(shippedDataFiles).entrySet()) {
            if (isContentPath(entry.getKey()) == contentTier) {
                sb.append(entry.getKey()).append('=').append(entry.getValue()).append('\n');
            }
        }
        return DataPin.sha256(sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    // -------------------------------------------------------------- decisions

    /**
     * Pure decision core (unit-testable): what to do with the world's pin
     * given the mod's current digests and contract.
     */
    public static Outcome decide(Pin existing, String terrain, String content,
                                 ContractSnapshot contract, String kernel, int schema,
                                 long seed, Instant now) {
        String at = now.toString();
        if (existing == null) {
            Pin created = new Pin(LABEL, terrain, content, contract, kernel, schema, seed,
                at, new ArrayList<>());
            return new Outcome(Kind.CREATED,
                "world pin created: " + LABEL + " (terrain=" + DataPin.shortHash(terrain)
                    + " content=" + DataPin.shortHash(content) + " seed=" + seed + ")", created);
        }
        if (!contract.sameAs(existing.contract)) {
            return new Outcome(Kind.BLOCKED,
                "TWG world pin BLOCKED: contract changed (world pin: "
                    + existing.contract.describe() + " / mod: " + contract.describe()
                    + ") — the world's vertical shape would be cut."
                    + " Roll back the twg.jar, or decide to deliver a new world.", existing);
        }
        if (!terrain.equals(existing.terrainDigest)) {
            return new Outcome(Kind.BLOCKED,
                "TWG world pin BLOCKED: terrain digest changed (world pin: "
                    + DataPin.shortHash(existing.terrainDigest) + " / mod: "
                    + DataPin.shortHash(terrain)
                    + ") — generating further would cut the world."
                    + " Roll back to the previous twg.jar, or decide to deliver a new world."
                    + " Content-only updates (biomes/features) never reach this check.", existing);
        }
        if (!content.equals(existing.contentDigest)) {
            List<HistoryEntry> history = new ArrayList<>(existing.history);
            history.add(new HistoryEntry(existing.contentDigest, content, at,
                "content update: biomes/features changed, terrain unchanged"));
            Pin updated = new Pin(existing.label, existing.terrainDigest, content,
                existing.contract, existing.kernel, existing.schema, existing.seed,
                existing.createdAt, history);
            return new Outcome(Kind.CONTENT_UPDATED,
                "world pin content updated: " + existing.label + " content "
                    + DataPin.shortHash(existing.contentDigest) + " -> "
                    + DataPin.shortHash(content) + " (terrain "
                    + DataPin.shortHash(terrain) + " unchanged — old and new chunks"
                    + " keep the same world shape)", updated);
        }
        return new Outcome(Kind.OK,
            "world pin OK: " + existing.label + " (terrain="
                + DataPin.shortHash(terrain) + " content=" + DataPin.shortHash(content)
                + ")", existing);
    }

    // ------------------------------------------------------------- persistence

    public static Path pinFile(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve(FILE_NAME);
    }

    public static Pin read(Path file) {
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            Pin pin = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), Pin.class);
            if (pin == null || pin.terrainDigest == null || pin.contentDigest == null) {
                throw new IllegalStateException(
                    "TWG world pin is incomplete: " + file + " — fix it or delete it"
                        + " so the next boot can recreate it.");
            }
            return pin;
        } catch (IOException | RuntimeException e) {
            // An unreadable pin is a broken lock, not a hint: fail closed.
            throw new IllegalStateException(
                "TWG world pin is unreadable: " + file + " (" + e.getMessage()
                    + ") — fix or delete it so the next boot can recreate it.", e);
        }
    }

    public static void write(Path file, Pin pin) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(pin) + System.lineSeparator(),
                StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("cannot write world pin: " + file, e);
        }
    }

    /**
     * Boot hook (server started, after the contract lock): create, accept a
     * content-only update, or block the boot.
     */
    public static Outcome checkOrUpdate(MinecraftServer server, TwgSpec spec) {
        Map<String, String> shipped = DataPin.shippedDataFiles();
        String terrain = digestOf(shipped, false);
        String content = digestOf(shipped, true);
        ContractSnapshot contract = ContractSnapshot.of(spec.contract);
        long seed = server.overworld().getSeed();

        Path file = pinFile(server);
        Pin existing = read(file); // throws when unreadable (fail-closed)
        Outcome outcome = decide(existing, terrain, content, contract,
            spec.kernel, spec.schema, seed, Instant.now());
        if (outcome.kind() == Kind.BLOCKED) {
            throw new IllegalStateException(outcome.describe());
        }
        if (outcome.kind() == Kind.CREATED || outcome.kind() == Kind.CONTENT_UPDATED) {
            write(file, outcome.pin());
        }
        return outcome;
    }
}
