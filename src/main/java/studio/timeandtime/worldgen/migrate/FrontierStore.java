package studio.timeandtime.worldgen.migrate;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Persists a {@link FrontierSnapshot} next to the world pin, so a migration
 * survives a crash, a restart or an operator stopping halfway.
 *
 * <p>The file is the single source of truth for the blend band. It is written
 * atomically (temp file + rename) because a half-written frontier would produce
 * a partially blended seam that no later run could detect or repair.
 *
 * <p>Pure Java so it can be unit tested, and so the pre-launch entrypoint can
 * read it before any Minecraft class is touched.
 */
public final class FrontierStore {
    public static final String REL_PATH = "data/twg/frontier.json";
    public static final int SCHEMA = 1;

    private static final Gson PRETTY = new GsonBuilder()
        .setPrettyPrinting()
        .disableHtmlEscaping()
        .create();

    private FrontierStore() {
    }

    public static Path file(Path worldDir) {
        return worldDir.resolve(REL_PATH);
    }

    /** Metadata about a migration, written alongside the band. */
    public record Info(
        String fromBundle,
        String toBundle,
        int bandBlocks,
        String createdMc,
        long createdEpochMs
    ) {
        public JsonObject toJson() {
            JsonObject o = new JsonObject();
            o.addProperty("from_bundle", fromBundle);
            o.addProperty("to_bundle", toBundle);
            o.addProperty("band_blocks", bandBlocks);
            o.addProperty("created_mc", createdMc);
            o.addProperty("created_epoch_ms", createdEpochMs);
            return o;
        }

        public static Info fromJson(JsonObject o) {
            return new Info(
                o.has("from_bundle") ? o.get("from_bundle").getAsString() : "",
                o.has("to_bundle") ? o.get("to_bundle").getAsString() : "",
                o.has("band_blocks") ? o.get("band_blocks").getAsInt() : BlendWeight.DEFAULT_BAND_BLOCKS,
                o.has("created_mc") ? o.get("created_mc").getAsString() : "",
                o.has("created_epoch_ms") ? o.get("created_epoch_ms").getAsLong() : 0L
            );
        }
    }

    /** A snapshot plus the migration it belongs to. */
    public record State(Info info, FrontierSnapshot frontier) {
        public boolean isEmpty() {
            return frontier == null;
        }
    }

    /**
     * Writes the frontier atomically. A failed write leaves the previous state
     * intact rather than a truncated band.
     */
    public static void write(Path worldDir, Info info, FrontierSnapshot frontier) {
        if (frontier == null) {
            throw new IllegalArgumentException("cannot persist a null frontier");
        }
        JsonObject root = new JsonObject();
        root.addProperty("schema", SCHEMA);
        root.add("migration", info.toJson());
        root.addProperty("band_blocks", frontier.bandBlocks());
        root.addProperty("cells", frontier.blendChunkCount());

        JsonArray array = new JsonArray();
        for (FrontierSnapshot.Cell cell : frontier.cells()) {
            JsonArray one = new JsonArray();
            one.add(cell.chunkX());
            one.add(cell.chunkZ());
            one.add(cell.steps());
            array.add(one);
        }
        root.add("band", array);

        Path target = file(worldDir);
        try {
            Files.createDirectories(target.getParent());
            Path temp = target.resolveSibling(target.getFileName() + ".tmp");
            Files.writeString(temp, PRETTY.toJson(root) + "\n", StandardCharsets.UTF_8);
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new IllegalStateException("failed to write frontier state " + target, e);
        }
    }

    /**
     * Reads the saved frontier.
     *
     * @return {@code null} when the world has no migration in progress, which is
     *         the normal state for a world that was created as {@code twg}
     */
    public static State read(Path worldDir) {
        Path target = file(worldDir);
        if (!Files.exists(target)) {
            return null;
        }
        try {
            String text = Files.readString(target, StandardCharsets.UTF_8);
            JsonObject root = JsonParser.parseString(text).getAsJsonObject();
            int schema = root.has("schema") ? root.get("schema").getAsInt() : 0;
            if (schema != SCHEMA) {
                throw new IllegalStateException(
                    "frontier state has schema " + schema + ", this build expects " + SCHEMA
                        + "; refusing to guess at a half-blended seam");
            }
            Info info = Info.fromJson(root.getAsJsonObject("migration"));
            int bandBlocks = root.has("band_blocks")
                ? root.get("band_blocks").getAsInt()
                : info.bandBlocks();

            List<FrontierSnapshot.Cell> cells = new ArrayList<>();
            JsonArray array = root.getAsJsonArray("band");
            if (array != null) {
                for (var element : array) {
                    JsonArray one = element.getAsJsonArray();
                    cells.add(new FrontierSnapshot.Cell(
                        one.get(0).getAsInt(), one.get(1).getAsInt(), one.get(2).getAsInt()));
                }
            }
            FrontierSnapshot frontier = FrontierSnapshot.fromCells(bandBlocks, cells);
            return new State(info, frontier);
        } catch (IOException e) {
            throw new IllegalStateException("failed to read frontier state " + target, e);
        } catch (RuntimeException e) {
            throw new IllegalStateException("corrupt frontier state " + target + ": " + e.getMessage(), e);
        }
    }

    /** Removes the frontier, ending the blend (done once every band chunk exists). */
    public static void clear(Path worldDir) {
        try {
            Files.deleteIfExists(file(worldDir));
        } catch (IOException e) {
            throw new IllegalStateException("failed to clear frontier state", e);
        }
    }
}
