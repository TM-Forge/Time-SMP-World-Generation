package studio.timeandtime.worldgen.migrate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The migration state file is the only thing standing between a crash and a
 * half-blended seam, so it gets the paranoid tests: atomic replacement, schema
 * rejection, and an exact round trip of every band cell.
 */
class FrontierStoreTest {
    private static final int BAND = 2048;

    private static FrontierStore.Info info() {
        return new FrontierStore.Info("twg_v1", "twg_v2", BAND, "26.3", 1_700_000_000_000L);
    }

    @Test
    void everyBandCellSurvivesAWriteAndRead(@TempDir Path world) {
        FrontierSnapshot original = FrontierSnapshot.build(
            new int[][] {{0, 0}, {4, -3}, {-7, 9}}, BAND);
        FrontierStore.write(world, info(), original);

        FrontierStore.State state = FrontierStore.read(world);
        assertNotNull(state);
        assertEquals("twg_v1", state.info().fromBundle());
        assertEquals("twg_v2", state.info().toBundle());
        assertEquals(BAND, state.info().bandBlocks());
        assertEquals(1_700_000_000_000L, state.info().createdEpochMs());
        assertEquals(original.blendChunkCount(), state.frontier().blendChunkCount());

        // Every weight must be identical, which is the whole point of persisting
        // the snapshot rather than recomputing it from whatever is on disk.
        for (FrontierSnapshot.Cell cell : original.cells()) {
            assertEquals(original.weight(cell.chunkX(), cell.chunkZ()),
                state.frontier().weight(cell.chunkX(), cell.chunkZ()), 0.0,
                "weight changed for " + cell.chunkX() + "," + cell.chunkZ());
        }
    }

    @Test
    void aWorldWithoutMigrationHasNoStateFile(@TempDir Path world) {
        // A fresh twg world is pinned from the first chunk and never blends.
        assertNull(FrontierStore.read(world));
        assertFalse(Files.exists(FrontierStore.file(world)));
    }

    @Test
    void writingReplacesInsteadOfAppending(@TempDir Path world) throws IOException {
        FrontierSnapshot first = FrontierSnapshot.build(new int[][] {{0, 0}}, 64);
        FrontierStore.write(world, info(), first);
        long firstSize = Files.size(FrontierStore.file(world));

        FrontierSnapshot second = FrontierSnapshot.build(new int[][] {{0, 0}}, BAND);
        FrontierStore.write(world, info(), second);

        // The second band is far larger; if the write appended the JSON would be
        // unparseable. It must parse and describe only the second snapshot.
        FrontierStore.State state = FrontierStore.read(world);
        assertEquals(BAND, state.frontier().bandBlocks());
        assertEquals(second.blendChunkCount(), state.frontier().blendChunkCount());
        assertTrue(Files.size(FrontierStore.file(world)) > firstSize);
    }

    @Test
    void noTemporaryFileIsLeftBehind(@TempDir Path world) {
        FrontierStore.write(world, info(), FrontierSnapshot.build(new int[][] {{0, 0}}, BAND));
        Path temp = FrontierStore.file(world).resolveSibling(
            FrontierStore.file(world).getFileName() + ".tmp");
        assertFalse(Files.exists(temp), "the temp file must be renamed away, not left on disk");
    }

    @Test
    void anUnknownSchemaIsRefusedRatherThanGuessed(@TempDir Path world) throws IOException {
        // A future build could write a different band encoding. Reading it as if
        // it were schema 1 would silently produce wrong weights, so it must fail.
        Path file = FrontierStore.file(world);
        Files.createDirectories(file.getParent());
        Files.writeString(file, "{\"schema\": 99, \"band\": []}", StandardCharsets.UTF_8);

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
            () -> FrontierStore.read(world));
        assertTrue(thrown.getMessage().contains("schema 99"), thrown.getMessage());
    }

    @Test
    void corruptJsonFailsLoudly(@TempDir Path world) throws IOException {
        Path file = FrontierStore.file(world);
        Files.createDirectories(file.getParent());
        Files.writeString(file, "{ this is not json", StandardCharsets.UTF_8);
        assertThrows(IllegalStateException.class, () -> FrontierStore.read(world));
    }

    @Test
    void emptyBandIsRejectedOnRead(@TempDir Path world) throws IOException {
        // An empty band would mean "blend everywhere with weight 1", i.e. a
        // silently disabled seam. Better to refuse the file.
        Path file = FrontierStore.file(world);
        Files.createDirectories(file.getParent());
        Files.writeString(file,
            "{\"schema\":1,\"migration\":{\"band_blocks\":2048},\"band_blocks\":2048,\"band\":[]}",
            StandardCharsets.UTF_8);
        assertThrows(IllegalStateException.class, () -> FrontierStore.read(world));
    }

    @Test
    void clearingRemovesTheState(@TempDir Path world) {
        FrontierStore.write(world, info(), FrontierSnapshot.build(new int[][] {{0, 0}}, BAND));
        assertNotNull(FrontierStore.read(world));
        FrontierStore.clear(world);
        assertNull(FrontierStore.read(world));
        // Clearing twice is harmless: the blend has simply already finished.
        FrontierStore.clear(world);
    }

    @Test
    void aNullFrontierCannotBePersisted(@TempDir Path world) {
        assertThrows(IllegalArgumentException.class,
            () -> FrontierStore.write(world, info(), null));
    }
}
