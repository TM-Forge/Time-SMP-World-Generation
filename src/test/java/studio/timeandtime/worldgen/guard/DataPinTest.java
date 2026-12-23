package studio.timeandtime.worldgen.guard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import studio.timeandtime.worldgen.spec.TwgSpec;

/**
 * Gate G5 (data pin): the manifest in {@code spec/world.json} must match the
 * shipped {@code data/**} tree byte-for-byte, and every class of tampering —
 * flipped byte, deleted file, added file — must be detected.
 */
class DataPinTest {
    private static final Path DATA = Path.of("src/main/resources/data");
    private static final Path SPEC = Path.of("spec/world.json");

    private static TwgSpec spec() throws IOException {
        return TwgSpec.parse(Files.readString(SPEC, StandardCharsets.UTF_8));
    }

    /** Hashes the repo's data tree the same way the runtime guard does. */
    private static Map<String, String> hashDataTree(Path root) throws IOException {
        Map<String, String> out = new LinkedHashMap<>();
        try (Stream<Path> stream = Files.walk(root)) {
            stream.filter(Files::isRegularFile)
                .forEach(p -> out.put(
                    root.relativize(p).toString().replace('\\', '/'),
                    DataPin.sha256(readAll(p))));
        }
        return out;
    }

    private static byte[] readAll(Path p) {
        try {
            return Files.readAllBytes(p);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void manifestMatchesShippedDataTree() throws IOException {
        TwgSpec spec = spec();
        assertTrue(spec.manifestPinned(), "spec/world.json has no manifest");
        DataPin.Result result = DataPin.verify(hashDataTree(DATA), spec.manifest);
        assertTrue(result.ok(), () -> "manifest drift: " + result.describe()
            + " — run tools/gen_datapin.py after data changes");
    }

    @Test
    void singleByteTamperIsDetected() throws IOException {
        TwgSpec spec = spec();
        Map<String, String> tampered = hashDataTree(DATA);
        String victim = tampered.keySet().iterator().next();
        String original = tampered.get(victim);
        // flip one hex digit of one file's hash = one changed byte in the file
        tampered.put(victim, (original.charAt(0) == '0' ? '1' : '0') + original.substring(1));

        DataPin.Result result = DataPin.verify(tampered, spec.manifest);
        assertFalse(result.ok(), "tampered file must fail the pin");
        assertTrue(result.problems().stream().anyMatch(p -> p.contains(victim)),
            () -> "problem should name the file: " + result.problems());
    }

    @Test
    void deletedFileIsDetected() throws IOException {
        TwgSpec spec = spec();
        Map<String, String> partial = hashDataTree(DATA);
        String victim = partial.keySet().iterator().next();
        partial.remove(victim);

        DataPin.Result result = DataPin.verify(partial, spec.manifest);
        assertFalse(result.ok(), "missing file must fail the pin");
        assertTrue(result.problems().stream().anyMatch(p -> p.contains(victim)),
            () -> "problem should name the file: " + result.problems());
    }

    @Test
    void extraFileIsDetected() throws IOException {
        TwgSpec spec = spec();
        Map<String, String> extra = hashDataTree(DATA);
        extra.put("minecraft/worldgen/noise_settings/backdoor.json",
            DataPin.sha256("{}".getBytes(StandardCharsets.UTF_8)));

        DataPin.Result result = DataPin.verify(extra, spec.manifest);
        assertFalse(result.ok(), "file outside the manifest must fail the pin");
        assertTrue(result.problems().stream().anyMatch(p -> p.contains("backdoor")),
            () -> "problem should name the file: " + result.problems());
    }

    @Test
    void runtimeEnumerationSeesTheSameFiles() throws java.io.IOException {
        // The classpath enumeration (jar or exploded resources) must find
        // exactly the file count the manifest was generated from — no more
        // (another mod's data/ leaking in) and no less.
        TwgSpec spec = spec();
        int shipped = DataPin.shippedDataFiles().size();
        assertEquals(spec.manifest.count, shipped,
            "runtime enumeration count must equal manifest.count");
    }
}
