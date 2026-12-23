package com.badgerson.larion;

import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;

/**
 * A slope test over the {@code WORLD_SURFACE_WG} heightmap of the chunk being surface-built.
 *
 * <p>This is a direct port of Larion 4.3.0's {@code SomewhatSteepSlopePredicate} (threshold 1)
 * and of the predicate its {@code SteepSlopePredicateMixin} installs over vanilla's
 * {@code minecraft:steep} (threshold 3). Both compare the height of the current cell against
 * its four in-chunk neighbours, clamped at the chunk border, and report true as soon as any
 * of them is more than {@code threshold} blocks lower.
 *
 * <p>The base class is Minecraft's own {@link MaterialRuleContext.LazyXZCondition}, which
 * caches the result per (x, z) exactly like vanilla's steep condition does.
 */
public final class SlopePredicate extends MaterialRuleContext.LazyXZCondition {
	/** Threshold used by Larion's override of the vanilla {@code minecraft:steep} condition. */
	public static final int STEEP_THRESHOLD = 3;
	/** Threshold used by Larion's own {@code larion:somewhat_steep} condition. */
	public static final int SOMEWHAT_STEEP_THRESHOLD = 1;

	private final int threshold;

	public SlopePredicate(final MaterialRuleContext context, final int threshold) {
		super(context);
		this.threshold = threshold;
	}

	@Override
	protected boolean compute() {
		int x = this.context.blockX() & 15;
		int z = this.context.blockZ() & 15;

		ChunkAccess chunk = SurfaceChunk.require();

		int here = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);

		int south = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, Math.max(z - 1, 0));
		if (here - south > this.threshold) {
			return true;
		}

		int north = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, Math.min(z + 1, 15));
		if (here - north > this.threshold) {
			return true;
		}

		int west = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, Math.max(x - 1, 0), z);
		if (here - west > this.threshold) {
			return true;
		}

		int east = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, Math.min(x + 1, 15), z);
		return here - east > this.threshold;
	}
}
