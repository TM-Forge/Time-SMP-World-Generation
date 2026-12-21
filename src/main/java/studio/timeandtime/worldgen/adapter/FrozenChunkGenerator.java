package studio.timeandtime.worldgen.adapter;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.util.Util;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.jspecify.annotations.Nullable;
import studio.timeandtime.worldgen.kernel.Bundles;
import studio.timeandtime.worldgen.kernel.KernelEvaluator;
import studio.timeandtime.worldgen.kernel.KernelMath;
import studio.timeandtime.worldgen.kernel.SpecBundle;
import studio.timeandtime.worldgen.migrate.BlendKernel;
import studio.timeandtime.worldgen.migrate.FrontierSnapshot;

/**
 * The {@code twg:frozen} chunk generator: terrain, surface, heightmaps and
 * biome source all come from the frozen kernel bundle. It never calls vanilla
 * noise/density/surface systems, so updating Minecraft cannot change already
 * generated terrain.
 */
public final class FrozenChunkGenerator extends ChunkGenerator {
    public static final MapCodec<FrozenChunkGenerator> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
        Codec.STRING.fieldOf("bundle").forGetter(FrozenChunkGenerator::bundleId),
        RegistryOps.retrieveGetter(Registries.BIOME)
    ).apply(instance, FrozenChunkGenerator::new));

    /** Maximum offset of the jagged detail term above the column height. */
    private static final int TOP_SCAN_MARGIN = 24;

    private final String bundleId;
    private final SpecBundle spec;
    private final KernelBiomeSource kernelSource;
    private final int minY;
    private final int height;
    private final int seaLevel;
    private final int terrainMaxY;
    private final BlockState stone;
    private final BlockState water;
    private final BlockState bedrock;
    private final BlockState air;
    private final Map<String, BlockState> blockCache = new ConcurrentHashMap<>();

    /** Non-null only while a migration is in progress; see {@link #attachMigration}. */
    private volatile studio.timeandtime.worldgen.migrate.BlendKernel blend;
    private volatile studio.timeandtime.worldgen.migrate.FrontierSnapshot frontier;

    private interface StateSink {
        void accept(int y, BlockState state);
    }

    private record SourceAndSpec(KernelBiomeSource source, SpecBundle spec) {
    }

    public FrozenChunkGenerator(String bundleId, HolderGetter<Biome> biomeGetter) {
        this(bundleId, createSourceAndSpec(bundleId, biomeGetter));
    }

    private static SourceAndSpec createSourceAndSpec(String bundleId, HolderGetter<Biome> biomeGetter) {
        SpecBundle spec = Bundles.require(bundleId);
        return new SourceAndSpec(new KernelBiomeSource(bundleId, spec, biomeGetter), spec);
    }

    private FrozenChunkGenerator(String bundleId, SourceAndSpec both) {
        this(bundleId, both.spec(), both.source());
    }

    private FrozenChunkGenerator(String bundleId, SpecBundle spec, KernelBiomeSource source) {
        super(source);
        this.bundleId = bundleId;
        this.spec = spec;
        this.kernelSource = source;
        this.minY = spec.minY();
        this.height = spec.height();
        this.seaLevel = spec.seaLevel();
        this.terrainMaxY = spec.terrainMaxY();
        this.stone = Blocks.STONE.defaultBlockState();
        this.water = Blocks.WATER.defaultBlockState();
        this.bedrock = Blocks.BEDROCK.defaultBlockState();
        this.air = Blocks.AIR.defaultBlockState();
    }

    public String bundleId() {
        return bundleId;
    }

    /**
     * Chooses between one kernel and a blend for this chunk.
     *
     * <p>The blend is attached lazily and per generator instance, because the
     * frontier is per world and this generator is recreated whenever the
     * dimension is loaded. When no migration is in progress the cost is one
     * volatile read, and every call below is the same direct kernel call it was
     * before blending existed.
     */
    private ColumnSource columnSource(KernelEvaluator evaluator) {
        BlendKernel blend = this.blend;
        if (blend == null) {
            return ColumnSource.plain(evaluator);
        }
        return new ColumnSource.Blended(blend, (blockX, blockZ) -> weightFor(blend, blockX, blockZ));
    }

    /** Chunk-resolution weight, resolved once per band cell and cached. */
    private double weightFor(BlendKernel blend, int blockX, int blockZ) {
        int chunkX = blockX >> 4;
        int chunkZ = blockZ >> 4;
        FrontierSnapshot frontier = this.frontier;
        if (frontier == null) {
            return 1.0;
        }
        return frontier.weight(chunkX, chunkZ);
    }

    /**
     * Attaches a migration to this generator. Called once at boot from the pin
     * reader when {@code data/twg/frontier.json} exists.
     */
    public void attachMigration(BlendKernel blend, FrontierSnapshot frontier) {
        this.blend = blend;
        this.frontier = frontier;
    }

    /** Whether this generator is currently blending two bundles. */
    public boolean migrating() {
        return blend != null;
    }

    public SpecBundle spec() {
        return spec;
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    @Override
    public int getGenDepth() {
        return height;
    }

    @Override
    public int getMinY() {
        return minY;
    }

    @Override
    public int getSeaLevel() {
        return seaLevel;
    }

    @Override
    public ChunkGeneratorStructureState createState(
        HolderLookup<StructureSet> structureSets, RandomState randomState, long legacyLevelSeed
    ) {
        kernelSource.evaluatorFor(randomState.seed());
        return super.createState(structureSets, randomState, legacyLevelSeed);
    }

    @Override
    public CompletableFuture<ChunkAccess> createBiomes(
        RandomState randomState, Blender blender, StructureManager structureManager, ChunkAccess protoChunk
    ) {
        kernelSource.evaluatorFor(randomState.seed());
        return super.createBiomes(randomState, blender, structureManager, protoChunk);
    }

    @Override
    public CompletableFuture<ChunkAccess> buildTerrain(
        ChunkAccess chunk,
        Blender blender,
        RandomState randomState,
        StructureManager structureManager,
        BiomeManager biomeManager,
        @Nullable WorldGenRegion carverBiomeRegion,
        Set<Holder<Biome>> possibleBiomes
    ) {
        KernelEvaluator evaluator = kernelSource.evaluatorFor(randomState.seed());
        ColumnSource source = columnSource(evaluator);
        return CompletableFuture.supplyAsync(() -> {
            fillChunk(chunk, source);
            return chunk;
        }, Util.backgroundExecutor().forName("twgTerrain"));
    }

    private void fillChunk(ChunkAccess chunk, ColumnSource source) {
        ChunkPos chunkPos = chunk.getPos();
        int minBlockX = chunkPos.getMinBlockX();
        int minBlockZ = chunkPos.getMinBlockZ();
        int maxY = chunk.getMaxY();
        Heightmap oceanFloor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        Heightmap worldSurface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        LevelChunkSection[] sections = chunk.getSections();
        for (LevelChunkSection section : sections) {
            section.acquire();
        }
        try {
            for (int z = 0; z < 16; z++) {
                int blockZ = minBlockZ + z;
                for (int x = 0; x < 16; x++) {
                    int blockX = minBlockX + x;
                    KernelEvaluator.Column col = source.column(blockX, blockZ);
                    final int localX = x;
                    final int localZ = z;
                    generateColumn(source, col, minY, maxY, (y, state) -> {
                        LevelChunkSection section = sections[chunk.getSectionIndex(y)];
                        section.setBlockState(localX, SectionPos.sectionRelative(y), localZ, state, false);
                        oceanFloor.update(localX, y, localZ, state);
                        worldSurface.update(localX, y, localZ, state);
                    });
                }
            }
        } finally {
            for (LevelChunkSection section : sections) {
                section.release();
            }
        }
        // Feature placement reads the FINAL heightmaps (OCEAN_FLOOR, WORLD_SURFACE,
        // MOTION_BLOCKING[_NO_LEAVES]). ProtoChunk.setBlockState only updates the
        // heightmaps listed in the chunk's persisted status, so a custom generator
        // has to prime them after the terrain pass or every heightmap-driven
        // placement (trees especially) anchors at min Y and silently places nothing.
        Heightmap.primeHeightmaps(chunk, EnumSet.allOf(Heightmap.Types.class));
    }

    /**
     * Generates one vertical column. Terrain top comes from the kernel column
     * height plus the 3D density term; everything above is air, water below the
     * sea level, and a deterministic bedrock floor caps the world bottom.
     */
    private void generateColumn(ColumnSource source, KernelEvaluator.Column col, int minYLimit, int maxYLimit, StateSink sink) {
        KernelEvaluator.SurfaceProfile profile = source.surfaceProfile(col);
        long seed = source.seed();
        int topBound = Math.min(terrainMaxY, col.height() + TOP_SCAN_MARGIN);
        int yStart = Math.min(maxYLimit, Math.max(topBound, seaLevel));
        int topSolid = Integer.MIN_VALUE;
        for (int y = yStart; y >= minYLimit; y--) {
            BlockState state = null;
            if (y <= minY + 3 && isBedrock(seed, col.x(), y, col.z())) {
                state = bedrock;
            } else if (y > topBound) {
                if (y <= seaLevel) {
                    state = water;
                }
            } else {
                double density = source.density(col, y);
                if (topSolid == Integer.MIN_VALUE) {
                    if (density > 0.0) {
                        topSolid = y;
                        state = blockAtDepth(col, profile, 0);
                    } else if (y <= seaLevel) {
                        state = water;
                    }
                } else if (density > 0.0) {
                    state = blockAtDepth(col, profile, topSolid - y);
                }
            }
            if (state != null) {
                sink.accept(y, state);
            }
        }
    }

    private boolean isBedrock(long seed, double x, int y, double z) {
        if (y <= minY) {
            return true;
        }
        long h = KernelMath.splitmix64(
            seed
                ^ ((long) x * 0x632BE59BD9B4E019L)
                ^ ((long) z * 0x9E3779B97F4A7C15L)
                ^ ((long) y * 0xC2B2AE3D27D4EB4FL)
        );
        return (h & 3L) != 0L;
    }

    private BlockState blockAtDepth(KernelEvaluator.Column col, KernelEvaluator.SurfaceProfile profile, int depth) {
        if (depth > 16) {
            return stone;
        }
        String id = profile.blockAt(depth);
        return id == null ? stone : stateFor(id);
    }

    private BlockState stateFor(String id) {
        BlockState cached = blockCache.get(id);
        if (cached != null) {
            return cached;
        }
        Block block = BuiltInRegistries.BLOCK.getOptional(Identifier.parse(id)).orElseThrow(
            () -> new IllegalStateException("twg surface references unknown block " + id)
        );
        BlockState state = block.defaultBlockState();
        blockCache.put(id, state);
        return state;
    }

    /** Highest solid terrain block in the column (or {@code minY - 1} when none). */
    private int findTopSolid(ColumnSource source, KernelEvaluator.Column col) {
        int topBound = Math.min(terrainMaxY, col.height() + TOP_SCAN_MARGIN);
        for (int y = topBound; y >= minY; y--) {
            if (source.density(col, y) > 0.0) {
                return y;
            }
        }
        return minY - 1;
    }

    private static boolean heightmapIncludesFluid(Heightmap.Types type) {
        return type == Heightmap.Types.WORLD_SURFACE_WG
            || type == Heightmap.Types.WORLD_SURFACE
            || type == Heightmap.Types.MOTION_BLOCKING
            || type == Heightmap.Types.MOTION_BLOCKING_NO_LEAVES;
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor heightAccessor, RandomState randomState) {
        KernelEvaluator evaluator = kernelSource.evaluatorFor(randomState.seed());
        ColumnSource source = columnSource(evaluator);
        KernelEvaluator.Column col = source.column(x, z);
        int topSolid = findTopSolid(source, col);
        int result = topSolid + 1;
        if (topSolid < seaLevel && heightmapIncludesFluid(type)) {
            result = seaLevel + 1;
        }
        int min = heightAccessor.getMinY();
        int max = heightAccessor.getMaxY() + 1;
        if (result < min) {
            return min;
        }
        return Math.min(result, max);
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor heightAccessor, RandomState randomState) {
        KernelEvaluator evaluator = kernelSource.evaluatorFor(randomState.seed());
        ColumnSource source = columnSource(evaluator);
        KernelEvaluator.Column col = source.column(x, z);
        int baseMinY = heightAccessor.getMinY();
        BlockState[] states = new BlockState[heightAccessor.getHeight()];
        Arrays.fill(states, air);
        generateColumn(source, col, baseMinY, heightAccessor.getMaxY(), (y, state) -> {
            int index = y - baseMinY;
            if (index >= 0 && index < states.length) {
                states[index] = state;
            }
        });
        return new NoiseColumn(baseMinY, states);
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion worldGenRegion) {
        // No vanilla feature decoration in v1 yet; vanilla spawning handles mobs after generation.
    }

    /**
     * Structure gating, consulted at generate time.
     *
     * <p>Structures are placed in a separate pass from terrain, and a structure that
     * straddles the seam is the one thing a blend cannot smooth: its pieces are
     * placed from a single bundle's template, so a half-placed village would be
     * visibly wrong even where the ground is smooth. Rather than mix two bundles'
     * structures, anything belonging to the new bundle waits until the chunk is
     * past the band, where its terrain is pure new bundle.
     *
     * <p>This is a strict guard on purpose: during a migration the band chunks
     * generate with the OLD bundle's structures (or none), and only fully new
     * terrain gets the new bundle's. A migration therefore never places a
     * structure it cannot finish.
     */
    private boolean structureGateAllows(ChunkPos pos) {
        ColumnSource.Blended blended = blendedSourceIfMigrating();
        if (blended == null) {
            return true;
        }
        // Structures are chunk-granular; a chunk that is not yet at full weight is
        // still being blended, so it must not receive new-bundle structures.
        return blended.acceptsNewFeatures(pos.getMinBlockX(), pos.getMinBlockZ());
    }

    /** The blended source, or null when no migration is attached. */
    private ColumnSource.Blended blendedSourceIfMigrating() {
        studio.timeandtime.worldgen.migrate.BlendKernel local = this.blend;
        if (local == null) {
            return null;
        }
        return new ColumnSource.Blended(local, (blockX, blockZ) -> weightFor(local, blockX, blockZ));
    }

    @Override
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager) {
        if (!structureGateAllows(chunk.getPos())) {
            // The chunk is inside the band. Features from the new bundle are held
            // back because their placed features were authored against new-bundle
            // terrain that does not exist here yet; placing them on blended ground
            // is how trees end up floating.
            return;
        }
        super.applyBiomeDecoration(level, chunk, structureManager);
    }

    @Override
    public void createStructures(
        RegistryAccess registryAccess,
        ChunkGeneratorStructureState structureState,
        StructureManager structureManager,
        ChunkAccess chunk,
        StructureTemplateManager templateManager,
        ResourceKey<Level> dimension
    ) {
        if (!structureGateAllows(chunk.getPos())) {
            return;
        }
        super.createStructures(registryAccess, structureState, structureManager, chunk, templateManager, dimension);
    }

    @Override
    public void addDebugScreenInfo(List<String> result, RandomState randomState, BlockPos feetPos, SamplerContext samplerContext) {
        KernelEvaluator evaluator = kernelSource.evaluatorFor(randomState.seed());
        ColumnSource source = columnSource(evaluator);
        KernelEvaluator.Column col = source.column(feetPos.getX(), feetPos.getZ());
        result.add("TWG " + spec.id() + " height=" + col.height() + " biome=" + col.biome()
            + " density=" + String.format(Locale.ROOT, "%.4f", source.density(col, feetPos.getY()))
            + " blend=" + String.format(Locale.ROOT, "%.3f", source.weightAt(feetPos.getX(), feetPos.getZ())));
    }
}