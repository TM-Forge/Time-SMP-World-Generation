package com.badgerson.larion;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.condition.ConditionEvaluator;
import net.minecraft.world.level.levelgen.material.condition.MaterialCondition;

/**
 * {@code larion:somewhat_steep} — the material condition Larion registers on top of vanilla.
 *
 * <p>Larion 4.3.0 implemented this as a {@code SurfaceRules.ConditionSource} whose
 * {@code apply()} pulled a lazily built predicate off {@code SurfaceRules.Context}. In 26.3
 * conditions are compiled per rule evaluation instead ({@code MaterialCondition.compile}),
 * so the predicate is built right here — the per-(x, z) caching still lives in
 * {@link MaterialRuleContext.LazyXZCondition}.
 */
public enum SomewhatSteepMaterialCondition implements MaterialCondition {
	INSTANCE;

	public static final MapCodec<SomewhatSteepMaterialCondition> CODEC = MapCodec.unit(INSTANCE);

	@Override
	public MapCodec<? extends MaterialCondition> codec() {
		return CODEC;
	}

	@Override
	public ConditionEvaluator compile(final MaterialRuleContext context) {
		return new SlopePredicate(context, SlopePredicate.SOMEWHAT_STEEP_THRESHOLD);
	}
}
