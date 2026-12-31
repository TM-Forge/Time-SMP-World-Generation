package studio.timeandtime.worldgen.blend;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/**
 * "Structures that blend" — the ground work under village buildings.
 *
 * <p>Vanilla places a village piece against the surface it estimated while
 * generating the chunk; on the Larion terrain (steep, domain-warped) that
 * estimate is frequently a block too high, so a house ends up hovering with
 * air underneath — the classic "หมู่บ้านลอย 1 บล็อก". This pass closes every
 * air gap directly beneath a solid block inside a village piece: the gap is
 * filled with dirt down to the first solid ground within {@link #MAX_FILL}
 * blocks.
 *
 * <p>Only air is ever written. The building, the existing terrain and gaps
 * deeper than the limit (village bridges over ravines, paths over holes) are
 * untouched, water stops a column outright, and re-running the pass places
 * nothing — the routine is idempotent, which is what lets it run both from
 * the chunk-load hook and from {@code /twg blend}.
 */
public final class StructureBlender {
	/** Gaps deeper than this are left alone (bridges, ravine paths). */
	public static final int MAX_FILL = 8;

	private static final BlockState FILL = Blocks.DIRT.defaultBlockState();

	private StructureBlender() {
	}

	/** True when the structure is one of the vanilla village families. */
	public static boolean isVillage(ServerLevel level, Structure structure) {
		Identifier id = level.registryAccess()
				.lookupOrThrow(Registries.STRUCTURE)
				.getKey(structure);
		return id != null && id.getPath().contains("village");
	}

	/**
	 * Blends every village whose start lives in {@code chunk}. Pieces span
	 * chunk borders, so columns outside the chunk are written through
	 * {@code level} as well — call this deferred from a chunk-load event (or
	 * from a command), never from inside the load itself.
	 *
	 * @return the number of dirt blocks placed
	 */
	public static int blendStartChunk(ServerLevel level, ChunkAccess chunk) {
		int placed = 0;
		for (Map.Entry<Structure, StructureStart> entry : chunk.getAllStarts().entrySet()) {
			if (!isVillage(level, entry.getKey())) continue;
			StructureStart start = entry.getValue();
			if (start == null || !start.isValid()) continue;
			for (StructurePiece piece : start.getPieces()) {
				placed += blendPiece(level, piece.getBoundingBox());
			}
		}
		return placed;
	}

	private static int blendPiece(ServerLevel level, BoundingBox box) {
		int placed = 0;
		for (int x = box.minX(); x <= box.maxX(); x++) {
			for (int z = box.minZ(); z <= box.maxZ(); z++) {
				placed += fillColumn(level, x, z, box.minY(), box.maxY());
			}
		}
		return placed;
	}

	/**
	 * One column: every solid block with air directly under it gets that air
	 * closed down to solid ground, at most {@link #MAX_FILL} deep. Columns
	 * that end in water, a plant or nothing solid within the limit are left
	 * exactly as they are.
	 *
	 * @return dirt blocks placed in this column
	 */
	private static int fillColumn(ServerLevel level, int x, int z, int minY, int maxY) {
		int placed = 0;
		for (int y = minY; y <= maxY; y++) {
			BlockPos here = new BlockPos(x, y, z);
			BlockState solid = level.getBlockState(here);
			if (!solid.isSolid() || !solid.getFluidState().isEmpty()) continue;
			if (!level.getBlockState(here.below()).isAir()) continue;

			// Walk down through pure air; stop at the first non-air block.
			int depth = 0;
			boolean grounded = false;
			while (depth < MAX_FILL) {
				BlockState floor = level.getBlockState(new BlockPos(x, y - 1 - depth, z));
				if (floor.isAir()) {
					depth++;
					continue;
				}
				grounded = floor.isSolid() && floor.getFluidState().isEmpty();
				break;
			}
			if (!grounded) continue;

			for (int i = 0; i < depth; i++) {
				// UPDATE_CLIENTS (2) only: dirt has no physics, and neighbour
				// updates under a building are exactly what we do not want;
				// 512 is the neighbour-update depth, unused with that flag.
				level.setBlock(new BlockPos(x, y - 1 - i, z), FILL, 2, 512);
				placed++;
			}
		}
		return placed;
	}
}
