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

public record Sqrt(DensityFunction df) implements DensityFunction {

    public static final MapCodec<Sqrt> CODEC = RecordCodecBuilder.mapCodec(
            (instance) -> instance.group(DensityFunction.CODEC.fieldOf("argument").forGetter(Sqrt::df))
                    .apply(instance, (Sqrt::new)));

    @Override
    public DensitySampler compileSampler(final CompileContext context) {
        return new Sqrt.Sampler(this.df.compileSampler(context));
    }

    @Override
    public DensityFunction rewriteChildren(final DfRewriteRule rule) {
        DensityFunction df = rule.rewrite(this.df);
        return df == this.df ? this : new Sqrt(df);
    }

    @Override
    public Interval range() {
        // The sampler clamps non-positive input to 0, so the lower bound is
        // always 0 and the upper bound is sqrt of the input's upper bound.
        float max = this.df.range().max();
        return max <= 0.0F ? Interval.ofExact(0.0F) : Interval.of(0.0F, (float)Math.sqrt(max));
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
                float density = outputBuffer.get(i);
                outputBuffer.set(i, density <= 0.0F ? 0.0F : (float)Math.sqrt(density));
            }
        }

        @Override
        public float sampleValue(final SamplerContext context, final int blockX, final int blockY, final int blockZ) {
            float density = this.input.sampleValue(context, blockX, blockY, blockZ);
            return density <= 0.0F ? 0.0F : (float)Math.sqrt(density);
        }
    }
}
