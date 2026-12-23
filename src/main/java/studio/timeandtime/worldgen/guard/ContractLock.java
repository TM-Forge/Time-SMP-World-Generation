package studio.timeandtime.worldgen.guard;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import studio.timeandtime.worldgen.pregen.PeakScanner;
import studio.timeandtime.worldgen.spec.TwgSpec;

/**
 * Contract lock (gate G4): asserts that the world the server is about to
 * generate matches {@code spec/world.json} (decision D1).
 *
 * <p>Two stages, both fail-closed:
 * <ol>
 *   <li>{@link #assertRegistries} runs at {@code SERVER_STARTING} — datapack
 *       registries are loaded but no level exists yet, so a mismatch stops
 *       the server before a single chunk can generate;</li>
 *   <li>{@link #assertLevel} runs at {@code SERVER_STARTED} and re-checks the
 *       level that was actually built (catches a level.dat that points at a
 *       different dimension id than the one pinned).</li>
 * </ol>
 */
public final class ContractLock {
    private ContractLock() {
    }

    /** Stage 1: the loaded dimension_type + noise_settings registries. */
    public static void assertRegistries(MinecraftServer server, TwgSpec spec) {
        List<String> problems = new ArrayList<>();
        TwgSpec.Contract contract = spec.contract;

        Optional<DimensionType> dimension = server.registryAccess()
            .lookupOrThrow(Registries.DIMENSION_TYPE)
            .getOptional(ResourceKey.create(Registries.DIMENSION_TYPE,
                Identifier.withDefaultNamespace("overworld")));
        if (dimension.isEmpty()) {
            problems.add("dimension_type minecraft:overworld not present in registries");
        } else {
            DimensionType type = dimension.get();
            if (type.minY() != contract.minY) {
                problems.add("dimension_type min_y=" + type.minY()
                    + ", contract=" + contract.minY);
            }
            if (type.height() != contract.height) {
                problems.add("dimension_type height=" + type.height()
                    + ", contract=" + contract.height);
            }
            if (type.logicalHeight() != contract.logicalHeight) {
                problems.add("dimension_type logical_height=" + type.logicalHeight()
                    + ", contract=" + contract.logicalHeight);
            }
        }

        Optional<NoiseGeneratorSettings> settings = server.registryAccess()
            .lookupOrThrow(Registries.NOISE_SETTINGS)
            .getOptional(NoiseGeneratorSettings.OVERWORLD);
        if (settings.isEmpty()) {
            problems.add("noise_settings minecraft:overworld not present in registries");
        } else {
            NoiseGeneratorSettings noise = settings.get();
            if (noise.noiseSettings().minY() != contract.minY) {
                problems.add("noise_settings min_y=" + noise.noiseSettings().minY()
                    + ", contract=" + contract.minY);
            }
            if (noise.noiseSettings().height() != contract.height) {
                problems.add("noise_settings height=" + noise.noiseSettings().height()
                    + ", contract=" + contract.height);
            }
            if (noise.seaLevel() != contract.seaLevel) {
                problems.add("sea_level=" + noise.seaLevel()
                    + ", contract=" + contract.seaLevel);
            }
        }

        checkToolingConstants(contract, problems);
        throwIfAny(problems);
    }

    /** Stage 2: the overworld level that was actually created. */
    public static void assertLevel(MinecraftServer server, TwgSpec spec) {
        List<String> problems = new ArrayList<>();
        TwgSpec.Contract contract = spec.contract;

        ServerLevel overworld = server.overworld();
        if (overworld == null) {
            problems.add("overworld level was not created");
            throwIfAny(problems);
            return;
        }
        if (overworld.getMinY() != contract.minY) {
            problems.add("level min_y=" + overworld.getMinY()
                + ", contract=" + contract.minY);
        }
        if (overworld.getHeight() != contract.height) {
            problems.add("level height=" + overworld.getHeight()
                + ", contract=" + contract.height);
        }
        if (overworld.getLogicalHeight() != contract.logicalHeight) {
            problems.add("level logical_height=" + overworld.getLogicalHeight()
                + ", contract=" + contract.logicalHeight);
        }

        ChunkGenerator generator = overworld.getChunkSource().getGenerator();
        if (generator instanceof NoiseBasedChunkGenerator noise) {
            NoiseGeneratorSettings settings = noise.generatorSettings().value();
            if (settings.seaLevel() != contract.seaLevel) {
                problems.add("generator sea_level=" + settings.seaLevel()
                    + ", contract=" + contract.seaLevel);
            }
        } else {
            problems.add("overworld generator is " + generator.getClass().getName()
                + ", expected NoiseBasedChunkGenerator");
        }

        checkToolingConstants(contract, problems);
        throwIfAny(problems);
    }

    /** The heightmap tooling constants must mirror the spec (O6). */
    private static void checkToolingConstants(TwgSpec.Contract contract,
                                              List<String> problems) {
        if (PeakScanner.MIN_Y != contract.minY) {
            problems.add("PeakScanner.MIN_Y=" + PeakScanner.MIN_Y
                + ", contract=" + contract.minY);
        }
        if (PeakScanner.HEIGHT != contract.height) {
            problems.add("PeakScanner.HEIGHT=" + PeakScanner.HEIGHT
                + ", contract=" + contract.height);
        }
    }

    private static void throwIfAny(List<String> problems) {
        if (!problems.isEmpty()) {
            throw new IllegalStateException(
                "TWG contract lock FAILED — the loaded world does not match spec/world.json: "
                    + String.join("; ", problems));
        }
    }
}
