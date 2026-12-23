package studio.timeandtime.worldgen.spec;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import studio.timeandtime.worldgen.pregen.PeakScanner;

/**
 * Gate G4 (static half): the contract in {@code spec/world.json} must equal
 * the values actually declared by the shipped datapack — dimension_type,
 * noise_settings and the find_top_surface override — plus the in-code
 * heightmap constants. (The runtime half is {@code ContractLock}, which runs
 * against the loaded registries at server start.)
 */
class ContractSpecTest {
    private static final Path SPEC = Path.of("spec/world.json");
    private static final Path DATA = Path.of("src/main/resources/data");

    private static JsonObject parse(Path path) throws IOException {
        return JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8))
            .getAsJsonObject();
    }

    @Test
    void dimensionTypeMatchesContract() throws IOException {
        TwgSpec spec = TwgSpec.parse(Files.readString(SPEC, StandardCharsets.UTF_8));
        JsonObject dimension = parse(
            DATA.resolve("minecraft/dimension_type/overworld.json"));
        assertEquals(spec.contract.minY, dimension.get("min_y").getAsInt(), "min_y");
        assertEquals(spec.contract.height, dimension.get("height").getAsInt(), "height");
        assertEquals(spec.contract.logicalHeight,
            dimension.get("logical_height").getAsInt(), "logical_height");

        JsonObject caves = parse(
            DATA.resolve("minecraft/dimension_type/overworld_caves.json"));
        assertEquals(spec.contract.minY, caves.get("min_y").getAsInt(), "caves min_y");
        assertEquals(spec.contract.height, caves.get("height").getAsInt(), "caves height");
        assertEquals(spec.contract.logicalHeight,
            caves.get("logical_height").getAsInt(), "caves logical_height");
    }

    @Test
    void noiseSettingsMatchContract() throws IOException {
        TwgSpec spec = TwgSpec.parse(Files.readString(SPEC, StandardCharsets.UTF_8));
        JsonObject settings = parse(
            DATA.resolve("minecraft/worldgen/noise_settings/overworld.json"));
        JsonObject noise = settings.getAsJsonObject("noise");
        assertEquals(spec.contract.minY, noise.get("min_y").getAsInt(), "noise min_y");
        assertEquals(spec.contract.height, noise.get("height").getAsInt(), "noise height");
        assertEquals(spec.contract.seaLevel,
            settings.get("sea_level").getAsInt(), "sea_level");
    }

    @Test
    void preliminarySurfaceBoundMatchesTopY() throws IOException {
        TwgSpec spec = TwgSpec.parse(Files.readString(SPEC, StandardCharsets.UTF_8));
        JsonObject preliminary = parse(DATA.resolve(
            "minecraft/worldgen/density_function/overworld/preliminary_surface_level.json"));
        assertEquals("minecraft:find_top_surface", preliminary.get("type").getAsString());
        assertEquals(spec.contract.topY,
            preliminary.get("upper_bound").getAsInt(), "upper_bound == top_y");
        assertEquals(spec.contract.minY,
            preliminary.get("lower_bound").getAsInt(), "lower_bound == min_y");
    }

    @Test
    void heightmapConstantsMatchContract() throws IOException {
        TwgSpec spec = TwgSpec.parse(Files.readString(SPEC, StandardCharsets.UTF_8));
        assertEquals(spec.contract.minY, PeakScanner.MIN_Y, "PeakScanner.MIN_Y");
        assertEquals(spec.contract.height, PeakScanner.HEIGHT, "PeakScanner.HEIGHT");
        assertEquals(10, PeakScanner.bitsPerEntry(spec.contract.height),
            "heightmap bits for the contract height (O6: ceil(log2(641)) = 10)");
    }

    @Test
    void preliminarySurfaceUses1211ParityForm() throws IOException {
        JsonObject p = parse(DATA.resolve(
            "minecraft/worldgen/density_function/overworld/preliminary_surface_level.json"));
        assertEquals(4, p.get("cell_height").getAsInt(),
            "1.21.1 NoiseChunk scans in steps of getCellHeight() = "
                + "QuartPos.toBlock(size_vertical=1) = 4 blocks");
        JsonObject density = p.getAsJsonObject("density");
        assertEquals("minecraft:sub", density.get("type").getAsString(),
            "threshold must be folded into the density (find_top_surface "
                + "tests > 0, 1.21.1 tested > 0.390625)");
        assertEquals(0.390625, density.get("right").getAsDouble(), 0.0,
            "1.21.1 preliminary-surface threshold");
    }

    @Test
    void specParsesWithAllPins() throws IOException {
        TwgSpec spec = TwgSpec.parse(Files.readString(SPEC, StandardCharsets.UTF_8));
        assertEquals(2, spec.schema);
        assertEquals("twg-larion-1", spec.kernel);
        // manifest must be populated (G5 depends on it); golden/peak fill on /twg pin
        org.junit.jupiter.api.Assertions.assertTrue(spec.manifestPinned(),
            "manifest missing — run tools/gen_datapin.py");
    }
}
