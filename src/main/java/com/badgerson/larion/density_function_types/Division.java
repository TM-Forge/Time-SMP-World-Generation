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

public record Division(DensityFunction argument1, DensityFunction argument2) implements DensityFunction {

    public static final MapCodec<Division> CODEC = RecordCodecBuilder.mapCodec((instance) -> instance
            .group(DensityFunction.CODEC.fieldOf("argument1").forGetter(Division::argument1),
                    DensityFunction.CODEC.fieldOf("argument2").forGetter(Division::argument2))
            .apply(instance, (Division::new)));

    @Override
    public DensitySampler compileSampler(final CompileContext context) {
        return new Division.Sampler(this.argument1.compileSampler(context), this.argument2.compileSampler(context));
    }

    @Override
    public DensityFunction rewriteChildren(final DfRewriteRule rule) {
        DensityFunction argument1 = rule.rewrite(this.argument1);
        DensityFunction argument2 = rule.rewrite(this.argument2);
        return argument1 == this.argument1 && argument2 == this.argument2
            ? this
            : new Division(argument1, argument2);
    }

    @Override
    public Interval range() {
        // Division by a constant zero has no meaningful bound; report the
        // widest possible interval rather than NaN so downstream interval
        // propagation stays well defined.
        Interval divisor = this.argument2.range();
        if (divisor.isNaI() || (divisor.min() == 0.0F && divisor.max() == 0.0F)) {
            return Interval.INFINITE;
        }

        return Interval.div(this.argument1.range(), divisor);
    }

    @Override
    public int domainAxes() {
        return this.argument1.domainAxes() | this.argument2.domainAxes();
    }

    @Override
    public MapCodec<? extends DensityFunction> codec() {
        return CODEC;
    }

    public record Sampler(DensitySampler argument1, DensitySampler argument2) implements DensitySampler {
        @Override
        public void sampleVolume(final SamplerContext context, final DensityBuffer outputBuffer, final DensityVolume volume) {
            this.argument1.sampleVolume(context, outputBuffer, volume);

            try (var divisorBuffer = context.acquireBuffer(volume)) {
                this.argument2.sampleVolume(context, divisorBuffer, volume);

                for (int i = 0; i < outputBuffer.size(); i++) {
                    float divisor = divisorBuffer.get(i);
                    outputBuffer.set(i, divisor == 0.0F ? 0.0F : outputBuffer.get(i) / divisor);
                }
            }
        }

        @Override
        public float sampleValue(final SamplerContext context, final int blockX, final int blockY, final int blockZ) {
            float divisorValue = this.argument2.sampleValue(context, blockX, blockY, blockZ);
            if (divisorValue == 0.0F) {
                return 0.0F;
            }

            return this.argument1.sampleValue(context, blockX, blockY, blockZ) / divisorValue;
        }
    }
}
