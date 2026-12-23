package com.badgerson.larion.density_function_types;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.Interval;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.DfRewriteRule;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;

public record FlatDomainWarp(DensityFunction input, DensityFunction warpX, DensityFunction warpZ)
		implements DensityFunction {

	public static final MapCodec<FlatDomainWarp> CODEC = RecordCodecBuilder.mapCodec((instance) -> instance
			.group(DensityFunction.CODEC.fieldOf("input").forGetter(FlatDomainWarp::input),
					DensityFunction.CODEC.fieldOf("warp_x").forGetter(FlatDomainWarp::warpX),
					DensityFunction.CODEC.fieldOf("warp_z").forGetter(FlatDomainWarp::warpZ))
			.apply(instance, (FlatDomainWarp::new)));

	@Override
	public DensitySampler compileSampler(final CompileContext context) {
		return new FlatDomainWarp.Sampler(
			this.input.compileSampler(context),
			this.warpX.compileSampler(context),
			this.warpZ.compileSampler(context)
		);
	}

	@Override
	public DensityFunction rewriteChildren(final DfRewriteRule rule) {
		DensityFunction input = rule.rewrite(this.input);
		DensityFunction warpX = rule.rewrite(this.warpX);
		DensityFunction warpZ = rule.rewrite(this.warpZ);
		return input == this.input && warpX == this.warpX && warpZ == this.warpZ
			? this
			: new FlatDomainWarp(input, warpX, warpZ);
	}

	@Override
	public Interval range() {
		return this.input.range();
	}

	@Override
	public int domainAxes() {
		// Union is an over-approximation of the true domain: over-declaring
		// only skips an optimisation, under-declaring would make
		// SliceUniformAxes evaluate a live coordinate at 0.
		return this.input.domainAxes() | this.warpX.domainAxes() | this.warpZ.domainAxes();
	}

	@Override
	public MapCodec<? extends DensityFunction> codec() {
		return CODEC;
	}

	public record Sampler(DensitySampler input, DensitySampler warpX, DensitySampler warpZ) implements DensitySampler {
		@Override
		public void sampleVolume(final SamplerContext context, final DensityBuffer outputBuffer, final DensityVolume volume) {
			// Every output point samples the input at a different, warped
			// coordinate, so there is no shared fill to reuse.
			DensitySampler.sampleVolumeNaive(context, outputBuffer, volume, this);
		}

		@Override
		public float sampleValue(final SamplerContext context, final int blockX, final int blockY, final int blockZ) {
			return this.input.sampleValue(
				context,
				blockX + (int)this.warpX.sampleValue(context, blockX, blockY, blockZ),
				blockY,
				blockZ + (int)this.warpZ.sampleValue(context, blockX, blockY, blockZ)
			);
		}
	}
}
