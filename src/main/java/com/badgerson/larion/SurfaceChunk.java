package com.badgerson.larion;

import net.minecraft.world.level.chunk.ChunkAccess;

/**
 * The chunk whose surface is currently being built on this thread.
 *
 * <p>Minecraft 26.3 moved surface rules out of {@code SurfaceRules.Context} and into
 * {@code material.MaterialRuleContext}, which no longer carries a {@link ChunkAccess}.
 * The slope conditions still need the {@code WORLD_SURFACE_WG} heightmap though, and the
 * two values the new context does expose ({@code surfaceGradientX}/{@code surfaceGradientZ})
 * are two-wide differences that cannot reconstruct the per-cell heights the predicates use.
 *
 * <p>{@code MaterialSystem} still receives the chunk on every rule evaluation entry point
 * ({@code buildSurface}, {@code topMaterial}), so the mixin records it here for the duration
 * of that call. Surface building runs one chunk per worker thread and never re-enters, so a
 * plain thread local is sufficient.
 *
 * <p>Port note: this replaces the {@code MaterialRuleContextMixin}/{@code SteepSlopePredicateMixin}
 * field plumbing of Larion 4.3.0. See {@code docs/larion-modifications.md}.
 */
public final class SurfaceChunk {
	/** The chunk being surface-built on the calling thread, or {@code null} outside one. */
	public static final ThreadLocal<ChunkAccess> CURRENT = new ThreadLocal<>();

	private SurfaceChunk() {
	}

	/** The chunk being surface-built; fails loudly if no surface build is in progress. */
	public static ChunkAccess require() {
		ChunkAccess chunk = CURRENT.get();
		if (chunk == null) {
			throw new IllegalStateException(
				"twg: slope material condition evaluated outside MaterialSystem.buildSurface/topMaterial"
			);
		}
		return chunk;
	}
}
