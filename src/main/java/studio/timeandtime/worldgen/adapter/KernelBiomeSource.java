package studio.timeandtime.worldgen.adapter;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import studio.timeandtime.worldgen.kernel.KernelEvaluator;
import studio.timeandtime.worldgen.kernel.SpecBundle;

/**
 * Biome source backed by the frozen kernel ({@code twg:kernel} codec).
 *
 * <p>Climate/terrain are y-independent, so a biome lookup at quart
 * {@code (qx, qy, qz)} samples the kernel column at the quart centre block
 * {@code (qx*4+2, qz*4+2)}. All biome ids in the bundle are resolved eagerly
 * from the dynamic biome registry; a missing own biome fails loudly.
 */
public final class KernelBiomeSource extends BiomeSource {
    public static final MapCodec<KernelBiomeSource> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
        Codec.STRING.fieldOf("bundle").forGetter(KernelBiomeSource::bundleId),
        RegistryOps.retrieveGetter(Registries.BIOME)
    ).apply(instance, KernelBiomeSource::new));

    private static final int MAX_CACHE_ENTRIES = 262_144;

    private final String bundleId;
    private final SpecBundle spec;
    private final Map<String, Holder<Biome>> holders;
    private final ConcurrentHashMap<Long, Holder<Biome>> biomeCache = new ConcurrentHashMap<>();
    private volatile KernelEvaluator evaluator;

    public KernelBiomeSource(String bundleId, HolderGetter<Biome> biomeGetter) {
        this(bundleId, studio.timeandtime.worldgen.kernel.Bundles.require(bundleId), biomeGetter);
    }

    public KernelBiomeSource(String bundleId, SpecBundle spec, HolderGetter<Biome> biomeGetter) {
        this.bundleId = bundleId;
        this.spec = spec;
        Map<String, Holder<Biome>> resolved = new LinkedHashMap<>();
        for (JsonElement entryEl : spec.biomes().getAsJsonArray("biomes")) {
            JsonObject entry = entryEl.getAsJsonObject();
            String specId = entry.get("biome").getAsString();
            String id = entry.has("render") ? entry.get("render").getAsString() : specId;
            Identifier identifier = Identifier.parse(id);
            ResourceKey<Biome> key = ResourceKey.create(Registries.BIOME, identifier);
            Optional<? extends Holder<Biome>> holder = biomeGetter.get(key);
            if (holder.isEmpty()) {
                throw new IllegalStateException(
                    "twg bundle " + bundleId + " references biome " + id
                        + " which is not present in the dynamic biome registry"
                        + (identifier.getNamespace().equals("twg_v1") ? " (own biome JSON missing?)" : "")
                );
            }
            resolved.put(specId, holder.get());
        }
        this.holders = Map.copyOf(resolved);
    }

    public String bundleId() {
        return bundleId;
    }

    public SpecBundle spec() {
        return spec;
    }

    /** Returns (creating if needed) the kernel evaluator for this level seed. */
    public KernelEvaluator evaluatorFor(long seed) {
        KernelEvaluator current = this.evaluator;
        if (current != null && current.seed() == seed) {
            return current;
        }
        synchronized (this) {
            current = this.evaluator;
            if (current == null || current.seed() != seed) {
                current = new KernelEvaluator(spec, seed);
                this.evaluator = current;
                biomeCache.clear();
            }
            return current;
        }
    }

    public KernelEvaluator currentEvaluator() {
        return this.evaluator;
    }

    public Holder<Biome> biomeById(String id) {
        Holder<Biome> holder = holders.get(id);
        if (holder == null) {
            throw new IllegalStateException("unknown biome '" + id + "' in bundle " + bundleId);
        }
        return holder;
    }

    @Override
    protected MapCodec<? extends BiomeSource> codec() {
        return CODEC;
    }

    @Override
    protected Stream<Holder<Biome>> collectPossibleBiomes() {
        return holders.values().stream();
    }

    @Override
    public BiomeResolver createResolver(Climate.Sampler sampler) {
        return (quartX, quartY, quartZ) -> biomeAt(quartX, quartY, quartZ);
    }

    private Holder<Biome> biomeAt(int quartX, int quartY, int quartZ) {
        KernelEvaluator ev = this.evaluator;
        if (ev == null) {
            throw new IllegalStateException("twg kernel biome source used before seed was initialised");
        }
        // The key must carry Y from M21 on: one column now resolves to a
        // surface biome in its top section and to a cave biome further down,
        // so a Y-less key would hand the ceiling's biome to the cavern.
        long key = (((long) quartX) << 42) ^ (((long) quartZ) << 21) ^ (quartY & 0x1FFFFFL);
        Holder<Biome> cached = biomeCache.get(key);
        if (cached != null) {
            return cached;
        }
        double blockX = (double) quartX * 4.0 + 2.0;
        double blockZ = (double) quartZ * 4.0 + 2.0;
        double blockY = (double) quartY * 4.0 + 2.0;
        // Climate-only: biome selection never reads a terrain variable, and the
        // full column evaluation here was what made /locate stall the server.
        // Y is a parameter, not a sample: the band comes from the section's own
        // height, not from the climate field.
        String biomeId = ev.biomeAt(blockX, blockZ, blockY);
        Holder<Biome> holder = holders.get(biomeId);
        if (holder == null) {
            throw new IllegalStateException("kernel selected unknown biome '" + biomeId + "'");
        }
        if (biomeCache.size() >= MAX_CACHE_ENTRIES) {
            biomeCache.clear();
        }
        biomeCache.put(key, holder);
        return holder;
    }
}
