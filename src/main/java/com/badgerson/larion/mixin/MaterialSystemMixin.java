package com.badgerson.larion.mixin;

import com.badgerson.larion.SurfaceChunk;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.levelgen.densityfunction.DensitySamplerSet;
import net.minecraft.world.level.levelgen.material.MaterialSystem;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Publishes the chunk being surface-built to {@link SurfaceChunk} for the duration of the
 * two {@link MaterialSystem} entry points that evaluate material rules.
 *
 * <p>26.3's {@code MaterialRuleContext} no longer holds a {@code ChunkAccess}, so this is the
 * only place the slope predicates can still reach the heightmap. Replaces the
 * {@code MaterialRuleContextMixin} field plumbing of Larion 4.3.0 — see
 * {@code docs/larion-modifications.md}.
 */
@Mixin(MaterialSystem.class)
public class MaterialSystemMixin {

	@Inject(method = "buildSurface", at = @At("HEAD"))
	private void twg$captureChunkForBuildSurface(
		final RandomState randomState,
		final BiomeManager biomeManager,
		final WorldGenerationContext generationContext,
		final ChunkAccess protoChunk,
		final NoiseChunk noiseChunk,
		final MaterialRule ruleSource,
		final Set<Holder<Biome>> possibleBiomes,
		final CallbackInfo ci
	) {
		SurfaceChunk.CURRENT.set(protoChunk);
	}

	@Inject(method = "buildSurface", at = @At("RETURN"))
	private void twg$releaseChunkAfterBuildSurface(final CallbackInfo ci) {
		SurfaceChunk.CURRENT.remove();
	}

	@Inject(method = "topMaterial", at = @At("HEAD"))
	private void twg$captureChunkForTopMaterial(
		final MaterialRule ruleSource,
		final RandomState randomState,
		final WorldGenerationContext worldGenerationContext,
		final Function<BlockPos, Holder<Biome>> biomeGetter,
		final ChunkAccess chunk,
		final DensitySamplerSet densitySamplers,
		final BlockPos pos,
		final boolean underFluid,
		final CallbackInfoReturnable<Optional<BlockState>> cir
	) {
		SurfaceChunk.CURRENT.set(chunk);
	}

	@Inject(method = "topMaterial", at = @At("RETURN"))
	private void twg$releaseChunkAfterTopMaterial(final CallbackInfoReturnable<Optional<BlockState>> cir) {
		SurfaceChunk.CURRENT.remove();
	}
}
