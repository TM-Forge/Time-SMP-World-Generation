package studio.timeandtime.worldgen.guard;

import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import studio.timeandtime.worldgen.spec.TwgSpec;

/**
 * Pin-guard: verifies the sha256 manifest of every {@code data/**} file this
 * mod ships (decision D3, plan M4.1).
 *
 * <p>Runs at mod init, before anything worldgen-related is registered. A
 * mismatch — a missing file, an extra file, or a single flipped byte — throws
 * and takes the whole game down with a message naming the file, so a broken
 * datapack can never reach a player (fail-closed, gate G5).
 *
 * <p>Enumeration works both from the built jar (production) and from the
 * exploded resources directory (Fabric Loom dev runs).
 */
public final class DataPin {
    private DataPin() {
    }

    /** Outcome of a verification pass. */
    public record Result(int files, List<String> problems) {
        public boolean ok() {
            return problems.isEmpty();
        }

        public String describe() {
            if (ok()) {
                return "data pin OK: " + files + " file(s) match the manifest";
            }
            return "data pin FAILED (" + problems.size() + " problem(s), "
                + files + " file(s) scanned): " + String.join("; ", problems);
        }
    }

    /**
     * Verifies the shipped data tree against the spec manifest.
     * Throws {@link IllegalStateException} on any mismatch (fail-closed).
     */
    public static Result verifyOrThrow() {
        TwgSpec spec = TwgSpec.get();
        if (!spec.manifestPinned()) {
            throw new IllegalStateException(
                "TWG spec has no data manifest — run tools/gen_datapin.py and commit spec/world.json");
        }
        Result result = verify(shippedDataFiles(), spec.manifest);
        if (!result.ok()) {
            throw new IllegalStateException(result.describe()
                + " — the shipped datapack does not match spec/world.json."
                + " Regenerate the manifest with tools/gen_datapin.py if the data change was intentional.");
        }
        return result;
    }

    /** Pure comparison of hashed files against a manifest (unit-testable). */
    public static Result verify(Map<String, String> actualSha256, TwgSpec.Manifest manifest) {
        List<String> problems = new ArrayList<>();
        Map<String, String> expected = manifest.files;

        if (manifest.count != expected.size()) {
            problems.add("manifest.count=" + manifest.count + " but manifest.files has "
                + expected.size() + " entries");
        }

        for (Map.Entry<String, String> entry : expected.entrySet()) {
            String actual = actualSha256.get(entry.getKey());
            if (actual == null) {
                problems.add("missing shipped file: data/" + entry.getKey());
            } else if (!actual.equalsIgnoreCase(entry.getValue())) {
                problems.add("hash mismatch: data/" + entry.getKey()
                    + " (expected " + shortHash(entry.getValue())
                    + ", actual " + shortHash(actual) + ")");
            }
        }
        for (String path : actualSha256.keySet()) {
            if (!expected.containsKey(path)) {
                problems.add("file shipped but not in manifest: data/" + path);
            }
        }
        return new Result(actualSha256.size(), Collections.unmodifiableList(problems));
    }

    /**
     * Hashes every {@code data/**} file shipped by this mod, keyed by path
     * relative to {@code data/} (e.g. {@code larion/worldgen/noise/terrain/hills.json}).
     *
     * <p>Enumeration is anchored on <em>our own</em> {@code /twg/spec/world.json}
     * resource — never on a bare {@code data} lookup, which would resolve to
     * whichever mod jar happens to come first on the classpath.
     */
    public static Map<String, String> shippedDataFiles() {
        Map<String, String> out = new LinkedHashMap<>();
        URL specUrl = TwgSpec.class.getResource(TwgSpec.RESOURCE);
        if (specUrl != null && "file".equals(specUrl.getProtocol())) {
            // dev run: exploded build/resources/main/{twg/spec/world.json,data/**}
            try {
                Path specPath = Paths.get(specUrl.toURI());
                Path resourcesRoot = specPath.getParent() // twg/spec
                    .getParent()                          // twg
                    .getParent();                         // resources root
                Path dataDir = resourcesRoot.resolve("data");
                if (Files.isDirectory(dataDir)) {
                    walkDirectory(dataDir, "", out);
                }
            } catch (URISyntaxException e) {
                throw new IllegalStateException("cannot resolve data directory " + specUrl, e);
            }
        } else if (specUrl != null && "jar".equals(specUrl.getProtocol())) {
            // production jar: jar:file:/path/twg.jar!/twg/spec/world.json
            try {
                java.net.URLConnection connection = specUrl.openConnection();
                if (!(connection instanceof java.net.JarURLConnection jarConnection)) {
                    throw new IllegalStateException("unexpected jar URL: " + specUrl);
                }
                walkJar(Paths.get(jarConnection.getJarFileURL().toURI()), out);
            } catch (IOException | URISyntaxException e) {
                throw new IllegalStateException("cannot open jar for data enumeration", e);
            }
        } else {
            // spec resource not resolvable — fall back to the code source
            URL location = DataPin.class.getProtectionDomain().getCodeSource().getLocation();
            try {
                Path path = Paths.get(location.toURI());
                if (Files.isRegularFile(path)) {
                    walkJar(path, out);
                } else if (Files.isDirectory(path.resolve("data"))) {
                    walkDirectory(path.resolve("data"), "", out);
                }
            } catch (URISyntaxException e) {
                throw new IllegalStateException("cannot locate shipped data files", e);
            }
        }
        if (out.isEmpty()) {
            throw new IllegalStateException(
                "data pin could not enumerate any shipped data/** file (fail-closed)");
        }
        return out;
    }

    private static void walkDirectory(Path root, String prefix, Map<String, String> out) {
        try (Stream<Path> stream = Files.walk(root)) {
            stream.filter(Files::isRegularFile).forEach(file -> {
                String relative = prefix + root.relativize(file).toString().replace('\\', '/');
                out.put(relative, sha256File(file));
            });
        } catch (IOException e) {
            throw new UncheckedIo(e);
        }
    }

    private static void walkJar(Path jar, Map<String, String> out) {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory() || !entry.getName().startsWith("data/")) {
                    continue;
                }
                String relative = entry.getName().substring("data/".length());
                try (InputStream in = zip.getInputStream(entry)) {
                    out.put(relative, sha256(in.readAllBytes()));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIo(e);
        }
    }

    private static String sha256File(Path file) {
        try {
            return sha256(Files.readAllBytes(file));
        } catch (IOException e) {
            throw new UncheckedIo(e);
        }
    }

    public static String sha256(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(bytes);
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    static String shortHash(String sha256) {
        return sha256.length() <= 12 ? sha256 : sha256.substring(0, 12);
    }

    private static final class UncheckedIo extends RuntimeException {
        UncheckedIo(IOException cause) {
            super(cause);
        }
    }
}
