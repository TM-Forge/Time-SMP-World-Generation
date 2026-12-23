package com.badgerson.larion.mixin;

import com.badgerson.larion.SlopePredicate;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.condition.ConditionEvaluator;
import net.minecraft.world.level.levelgen.material.condition.SteepCondition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Port of Larion 4.3.0's {@code SteepSlopePredicateMixin}.
 *
 * <p>Larion replaces vanilla's steep test with a symmetric four-neighbour heightmap
 * comparison at threshold 3. Vanilla 26.3's {@link SteepCondition} still uses the older
 * one-sided gradient test ({@code surfaceGradientX <= -4 || surfaceGradientZ >= 4}), which
 * reports different columns, so the override is kept to hold terrain parity.
 *
 * <p>The target method is the real {@code compile} implementation on the enum (not an
 * interface default), and the returned evaluator keeps the same per-(x, z) caching as
 * vanilla because it extends {@code MaterialRuleContext.LazyXZCondition}.
 */
@Mixin(SteepCondition.class)
public class SteepConditionMixin {

	@Inject(method = "compile", at = @At("HEAD"), cancellable = true)
	private void twg$larionSteepSlope(
		final MaterialRuleContext context,
		final CallbackInfoReturnable<ConditionEvaluator> cir
	) {
		cir.setReturnValue(new SlopePredicate(context, SlopePredicate.STEEP_THRESHOLD));
	}
}
