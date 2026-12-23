// Original credit: https://github.com/klinbee/More-Density-Functions (thanks)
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

public record Signum(DensityFunction df) implements DensityFunction {

    public static final MapCodec<Signum> CODEC = RecordCodecBuilder.mapCodec((instance) -> instance
            .group(DensityFunction.CODEC.fieldOf("argument").forGetter(Signum::df))
            .apply(instance, (Signum::new)));

    @Override
    public DensitySampler compileSampler(final CompileContext context) {
        return new Signum.Sampler(this.df.compileSampler(context));
    }

    @Override
    public DensityFunction rewriteChildren(final DfRewriteRule rule) {
        DensityFunction df = rule.rewrite(this.df);
        return df == this.df ? this : new Signum(df);
    }

    @Override
    public Interval range() {
        return Interval.sign(this.df.range());
    }

    @Override
    public int domainAxes() {
        return this.df.domainAxes();
    }

    @Override
    public MapCodec<? extends DensityFunction> codec() {
        return CODEC;
    }

    public record Sampler(DensitySampler input) implements DensitySampler {
        @Override
        public void sampleVolume(final SamplerContext context, final DensityBuffer outputBuffer, final DensityVolume volume) {
            this.input.sampleVolume(context, outputBuffer, volume);

            for (int i = 0; i < outputBuffer.size(); i++) {
                outputBuffer.set(i, Math.signum(outputBuffer.get(i)));
            }
        }

        @Override
        public float sampleValue(final SamplerContext context, final int blockX, final int blockY, final int blockZ) {
            return Math.signum(this.input.sampleValue(context, blockX, blockY, blockZ));
        }
    }
}
