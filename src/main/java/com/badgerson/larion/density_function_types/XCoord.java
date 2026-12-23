// Original credit: https://github.com/klinbee/More-Density-Functions (thanks)
package com.badgerson.larion.density_function_types;

import com.mojang.serialization.MapCodec;
import net.minecraft.util.Interval;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.DfRewriteRule;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;

public record XCoord() implements DensityFunction {

    public static final MapCodec<XCoord> CODEC = MapCodec.unit(new XCoord());

    private static final int MIN_COORD = -30_000_000;
    private static final int MAX_COORD = 30_000_000;

    @Override
    public DensitySampler compileSampler(final CompileContext context) {
        return new XCoord.Sampler();
    }

    @Override
    public DensityFunction rewriteChildren(final DfRewriteRule rule) {
        return this;
    }

    @Override
    public Interval range() {
        return Interval.of(MIN_COORD, MAX_COORD);
    }

    @Override
    public int domainAxes() {
        return AXIS_X;
    }

    @Override
    public MapCodec<? extends DensityFunction> codec() {
        return CODEC;
    }

    public static final class Sampler implements DensitySampler {
        @Override
        public void sampleVolume(final SamplerContext context, final DensityBuffer outputBuffer, final DensityVolume volume) {
            DensitySampler.sampleVolumeNaive(context, outputBuffer, volume, this);
        }

        @Override
        public float sampleValue(final SamplerContext context, final int blockX, final int blockY, final int blockZ) {
            return Math.min(Math.max(blockX, MIN_COORD), MAX_COORD);
        }
    }
}
