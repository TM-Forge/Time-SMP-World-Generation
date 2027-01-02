package studio.timeandtime.worldgen.blend;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;

/**
 * "Structures that blend" — the ground work under village buildings.
 *
 * <p>Vanilla places a village piece against the surface it estimated while
 * generating the chunk; on the Larion terrain (steep, domain-warped) that
 * estimate is frequently a block too high, so a house ends up hovering with
 * air underneath — the classic "หมู่บ้านลอย 1 บล็อก". This pass closes every
 * air gap directly beneath a solid block inside a piece: the gap is filled
 * with dirt down to the first solid ground within {@link #MAX_FILL} blocks
 * that lies below the piece box ({@code fill}), the stale dirt the earlier
 * sweeps left wedged between stone inside a piece is removed again
 * ({@code clean}), and every floating grass/sand/gravel top inside the box
 * is re-supported from below ({@code repair}).
 *
 * <p>Structures that live in the ocean or underground are on a deny-list
 * ({@link #isRepairable}): blending a monument or a mineshaft would only
 * carve their walls. Only air, water and the dirt fill are ever written;
 * a sensitive ceiling (grass, path, farmland, gravel, sand, snow) stops
 * {@code clean} from eating the block a floater stands on, which is what
 * made the first cleanup pass produce floating grass in the first place.
 */
public final class StructureBlender {
	/** Gaps deeper than this are left alone (bridges, ravine paths). */
	public static final int MAX_FILL = 8;

	private static final BlockState FILL = Blocks.DIRT.defaultBlockState();
	private static final BlockState AIR = Blocks.AIR.defaultBlockState();
	private static final BlockState WATER = Blocks.WATER.defaultBlockState();

	/** Exact ids that never blend (ocean loot / ocean portals). */
	private static final Set<String> EXCLUDED_IDS = Set.of(
		"shipwreck", "ruined_portal_ocean");

	/** Families whose exact id or {@code id_} prefix never blend. */
	private static final List<String> EXCLUDED_PREFIXES = List.of(
		"ocean_ruin", "monument", "ocean_monument", "mineshaft", "stronghold",
		"ancient_city", "trail_ruins", "trial_chambers", "buried_treasure");

	private StructureBlender() {
	}

	/** True when the structure family may be blended (overworld + not denied). */
	public static boolean isRepairable(ServerLevel level, Structure structure) {
		if (!level.dimension().equals(Level.OVERWORLD)) return false;
		Identifier id = level.registryAccess()
				.lookupOrThrow(Registries.STRUCTURE)
				.getKey(structure);
		if (id == null) return false;
		String path = id.getPath();
		if (EXCLUDED_IDS.contains(path)) return false;
		for (String family : EXCLUDED_PREFIXES) {
			if (path.equals(family) || path.startsWith(family + "_")) return false;
		}
		return true;
	}

	/**
	 * True for the blocks a floater stands on: {@code clean} must never delete
	 * the dirt underneath them, and {@code repair} looks for exactly these
	 * when re-supporting a floating top.
	 */
	private static boolean isSensitive(BlockState state) {
		return state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT_PATH)
			|| state.is(Blocks.FARMLAND) || state.is(Blocks.GRAVEL)
			|| state.is(Blocks.SAND) || state.is(Blocks.RED_SAND)
			|| state.is(Blocks.SNOW_BLOCK);
	}

	/**
	 * Blends every repairable structure whose start lives in {@code chunk}.
	 * Pieces span chunk borders, so columns outside the chunk are written
	 * through {@code level} as well — call this deferred from a chunk-load
	 * event (or from a command), never from inside the load itself.
	 *
	 * <p>The three passes run over <em>all</em> repairable pieces in strict
	 * order — clean, then fill, then repair. Interleaving them per piece
	 * would let a later piece's {@code clean} delete the dirt an earlier
	 * piece just filled (a village path box usually starts lower than the
	 * house box that overlaps it): the counters then reported 947/947 every
	 * run while the net block change was zero and the hover gap reopened
	 * at the end of each pass. With clean first, the fill is always the
	 * last word.
	 *
	 * <p>Two rescue passes run over <em>every</em> piece box, including the
	 * denied ocean ones: {@code rescueElders} carves the water pocket an
	 * elder guardian is wedged in (the manual escape fix, now automatic),
	 * and {@code supportKelp} re-lands a kelp/seagrass stalk whose floor
	 * was removed without a neighbour update. Neither touches the
	 * structure itself, so the deny-list still protects monuments and
	 * ocean ruins from fill/clean/repair.
	 *
	 * <p>Two more passes cover the denied boxes only, where fill/clean/
	 * repair never go: {@code supportFloaters} re-supports the gravel/sand
	 * floaters the first cleanup sweep left in ocean and underground
	 * boxes (same walk as {@code repair}), and {@code settleShipwreck}
	 * sinks a floating shipwreck onto the seafloor it was placed above
	 * (vanilla samples one heightmap point at the chunk centre; on this
	 * terrain the floor under the hull ends up 3–6 blocks lower).
	 *
	 * @return the counts per counter plus the families that were seen
	 */
	public static Result blendStartChunk(ServerLevel level, ChunkAccess chunk) {
		if (!level.dimension().equals(Level.OVERWORLD)) return Result.NONE;
		LinkedHashMap<String, Integer> families = new LinkedHashMap<>();
		List<BoundingBox> boxes = new ArrayList<>();
		List<BoundingBox> allBoxes = new ArrayList<>();
		List<BoundingBox> deniedBoxes = new ArrayList<>();
		List<BoundingBox> shipBoxes = new ArrayList<>();
		for (Map.Entry<Structure, StructureStart> entry : chunk.getAllStarts().entrySet()) {
			boolean repairable = isRepairable(level, entry.getKey());
			StructureStart start = entry.getValue();
			if (start == null || !start.isValid()) continue;
			Identifier id = level.registryAccess()
					.lookupOrThrow(Registries.STRUCTURE)
					.getKey(entry.getKey());
			String family = id == null ? "?" : id.getPath();
			if (repairable) families.merge(family, start.getPieces().size(), Integer::sum);
			BoundingBox shipBox = null;
			for (StructurePiece piece : start.getPieces()) {
				BoundingBox box = piece.getBoundingBox();
				allBoxes.add(box);
				if (repairable) boxes.add(box);
				else deniedBoxes.add(box);
				if ("shipwreck".equals(family)) shipBox = union(shipBox, box);
			}
			if (shipBox != null) shipBoxes.add(shipBox);
		}
		int filled = 0;
		int cleaned = 0;
		int repaired = 0;
		for (BoundingBox box : boxes) cleaned += cleanPiece(level, box);
		for (BoundingBox box : boxes) filled += fillPiece(level, box);
		for (BoundingBox box : boxes) repaired += repairPiece(level, box);
		int rescued = 0;
		int kelpSupported = 0;
		for (BoundingBox box : allBoxes) rescued += rescueElders(level, box);
		for (BoundingBox box : allBoxes) kelpSupported += supportKelp(level, box);
		int floatersSupported = 0;
		for (BoundingBox box : deniedBoxes) floatersSupported += supportFloaters(level, box);
		int shipsSettled = 0;
		for (BoundingBox box : shipBoxes) shipsSettled += settleShipwreck(level, box);
		return new Result(filled, cleaned, repaired, rescued, kelpSupported,
			floatersSupported, shipsSettled, families);
	}

	/** Union of two piece boxes ({@code a} may be null for the first piece). */
	private static BoundingBox union(BoundingBox a, BoundingBox b) {
		if (a == null) return b;
		return new BoundingBox(
			Math.min(a.minX(), b.minX()), Math.min(a.minY(), b.minY()),
			Math.min(a.minZ(), b.minZ()), Math.max(a.maxX(), b.maxX()),
			Math.max(a.maxY(), b.maxY()), Math.max(a.maxZ(), b.maxZ()));
	}

	// ---------------------------------------------------------------- fill

	private static int fillPiece(ServerLevel level, BoundingBox box) {
		int filled = 0;
		for (int x = box.minX(); x <= box.maxX(); x++) {
			for (int z = box.minZ(); z <= box.maxZ(); z++) {
				filled += fillColumn(level, x, z, box.minY(), box.maxY(), box.minY());
			}
		}
		return filled;
	}

	/**
	 * One column: every solid block with air directly under it gets that air
	 * closed down to solid ground, at most {@link #MAX_FILL} deep — but only
	 * when the ground lies below the piece box, so the fill never wedges dirt
	 * inside the structure itself (that is {@code clean}'s job to refuse, and
	 * a fill that touched the box floor would be deleted again by the next
	 * piece that overlaps this column).
	 *
	 * @return dirt blocks placed in this column
	 */
	private static int fillColumn(ServerLevel level, int x, int z, int minY,
			int maxY, int pieceMinY) {
		int filled = 0;
		for (int y = minY; y <= maxY; y++) {
			BlockPos here = new BlockPos(x, y, z);
			BlockState solid = level.getBlockState(here);
			if (!solid.isSolid() || !solid.getFluidState().isEmpty()) continue;
			if (!level.getBlockState(here.below()).isAir()) continue;

			// Walk down through pure air; stop at the first non-air block.
			int depth = 0;
			int groundY = y - 1;
			boolean grounded = false;
			for (depth = 0; depth < MAX_FILL; depth++) {
				groundY = y - 1 - depth;
				BlockState floor = level.getBlockState(new BlockPos(x, groundY, z));
				if (floor.isAir()) continue;
				grounded = floor.isSolid() && floor.getFluidState().isEmpty();
				break;
			}
			if (!grounded || groundY >= pieceMinY) continue;

			for (int i = 0; i < depth; i++) {
				// UPDATE_CLIENTS (2) only: dirt has no physics, and neighbour
				// updates under a building are exactly what we do not want;
				// 512 is the neighbour-update depth, unused with that flag.
				level.setBlock(new BlockPos(x, y - 1 - i, z), FILL, 2, 512);
				filled++;
			}
		}
		return filled;
	}

	// --------------------------------------------------------------- clean

	private static int cleanPiece(ServerLevel level, BoundingBox box) {
		int cleaned = 0;
		for (int x = box.minX(); x <= box.maxX(); x++) {
			for (int z = box.minZ(); z <= box.maxZ(); z++) {
				cleaned += cleanColumn(level, x, z, box.minY(), box.maxY(), box.minY());
			}
		}
		return cleaned;
	}

	/**
	 * Removes a run of plain dirt that sits entirely inside the piece box
	 * ({@code low > pieceMinY}) wedged between a solid floor and a solid,
	 * non-sensitive ceiling — the leftovers of an earlier fill pass that
	 * dirtied the inside of a structure. A sensitive ceiling (grass, sand,
	 * gravel…) stops the removal: that dirt is what a floater stands on.
	 *
	 * @return dirt blocks removed in this column
	 */
	private static int cleanColumn(ServerLevel level, int x, int z, int minY,
			int maxY, int pieceMinY) {
		int cleaned = 0;
		int y = minY;
		while (y <= maxY) {
			if (!isDirt(level, x, y, z)) {
				y++;
				continue;
			}
			int low = y;
			int high = y;
			while (high + 1 <= maxY && isDirt(level, x, high + 1, z)) high++;
			boolean sandwiched = low > pieceMinY
				&& isSolidNonDirt(level, x, high + 1, z)
				&& !isSensitive(level.getBlockState(new BlockPos(x, high + 1, z)))
				&& isSolidNonDirt(level, x, low - 1, z);
			if (sandwiched) {
				for (int dy = low; dy <= high; dy++) {
					// UPDATE_CLIENTS (2) only — see fillColumn.
					level.setBlock(new BlockPos(x, dy, z), AIR, 2, 512);
					cleaned++;
				}
			}
			y = high + 1;
		}
		return cleaned;
	}

	// ------------------------------------------------------------- repair

	private static int repairPiece(ServerLevel level, BoundingBox box) {
		int repaired = 0;
		for (int x = box.minX(); x <= box.maxX(); x++) {
			for (int z = box.minZ(); z <= box.maxZ(); z++) {
				repaired += repairColumn(level, x, z, box.minY(), box.maxY());
			}
		}
		return repaired;
	}

	/**
	 * Re-supports a floating sensitive top (grass, sand, gravel — the
	 * floaters the first cleanup pass left behind): below a sensitive block,
	 * walk down through air/water and plain dirt up to {@link #MAX_FILL};
	 * when the walk reaches real ground, every air or water cell in the gap
	 * becomes dirt. The dirt cells already in the column are left alone.
	 *
	 * @return dirt blocks placed in this column
	 */
	private static int repairColumn(ServerLevel level, int x, int z, int minY, int maxY) {
		int repaired = 0;
		for (int y = minY; y <= maxY; y++) {
			if (!isSensitive(level.getBlockState(new BlockPos(x, y, z)))) continue;
			int depth = 0;
			int groundY = y - 1;
			boolean grounded = false;
			boolean gap = false;
			while (depth < MAX_FILL) {
				groundY = y - 1 - depth;
				BlockState s = level.getBlockState(new BlockPos(x, groundY, z));
				if (s.isAir() || s.is(Blocks.WATER)) {
					gap = true;
					depth++;
					continue;
				}
				if (isDirt(level, x, groundY, z)) {
					depth++;
					continue;
				}
				grounded = s.isSolid() && s.getFluidState().isEmpty();
				break;
			}
			if (!gap || !grounded) continue;
			for (int i = 0; i < depth; i++) {
				BlockPos here = new BlockPos(x, y - 1 - i, z);
				BlockState s = level.getBlockState(here);
				if (!s.isAir() && !s.is(Blocks.WATER)) continue;
				// UPDATE_CLIENTS (2) only — see fillColumn.
				level.setBlock(here, FILL, 2, 512);
				repaired++;
			}
		}
		return repaired;
	}

	// -------------------------------------------------------- rescue passes

	/**
	 * Elder guardians that spawn wedged into the monument stone (the
	 * classic "elder จม" — vanilla's surface estimate is off by a block on
	 * this terrain). For every elder in the box, any solid cell inside its
	 * 3×3×2 body box becomes water — the exact carve the manual escape
	 * fix ran, so the fish can swim out on its own AI instead of
	 * suffocating. Elders are only seen when their chunk is loaded, so
	 * this is best-effort: a file/radius sweep covers every monument, the
	 * chunk-load hook covers the ones it happens to load.
	 *
	 * @return elders that had at least one solid cell carved away
	 */
	private static int rescueElders(ServerLevel level, BoundingBox box) {
		int rescued = 0;
		AABB area = new AABB(box.minX(), box.minY(), box.minZ(),
			box.maxX() + 1, box.maxY() + 1, box.maxZ() + 1);
		for (var elder : level.getEntitiesOfClass(
				net.minecraft.world.entity.monster.ElderGuardian.class, area, e -> true)) {
			BlockPos feet = elder.blockPosition();
			boolean stuck = false;
			for (int dy = 0; dy <= 1 && !stuck; dy++) {
				for (int dx = -1; dx <= 1 && !stuck; dx++) {
					for (int dz = -1; dz <= 1 && !stuck; dz++) {
						stuck = isSolidNonDirt(level,
							feet.getX() + dx, feet.getY() + dy, feet.getZ() + dz);
					}
				}
			}
			if (!stuck) continue;
			for (int dy = 0; dy <= 1; dy++) {
				for (int dx = -1; dx <= 1; dx++) {
					for (int dz = -1; dz <= 1; dz++) {
						BlockPos cell = new BlockPos(
							feet.getX() + dx, feet.getY() + dy, feet.getZ() + dz);
						if (isSolidNonDirt(level, cell.getX(), cell.getY(), cell.getZ())) {
							// UPDATE_CLIENTS (2) only — see fillColumn.
							level.setBlock(cell, WATER, 2, 512);
						}
					}
				}
			}
			rescued++;
		}
		return rescued;
	}

	/**
	 * Re-lands a kelp/seagrass stalk whose floor vanished. The blend
	 * writes with UPDATE_CLIENTS only (no neighbour updates — a building
	 * must not shake), so a stalk whose support was removed keeps standing
	 * in mid-water: this pass finds the break and fills it with dirt, the
	 * same fix the manual kelp repair ran on disk. Only plain air or water
	 * is replaced; a stalk that already reaches a floor is left alone.
	 *
	 * @return dirt blocks placed under stalks
	 */
	private static int supportKelp(ServerLevel level, BoundingBox box) {
		int supported = 0;
		for (int x = box.minX(); x <= box.maxX(); x++) {
			for (int z = box.minZ(); z <= box.maxZ(); z++) {
				for (int y = box.minY(); y <= box.maxY(); y++) {
					if (!isKelp(level.getBlockState(new BlockPos(x, y, z)))) continue;
					BlockState below = level.getBlockState(new BlockPos(x, y - 1, z));
					boolean floating = below.isAir() || below.is(Blocks.WATER);
					if (!floating) continue;
					// Walk down through the gap; stop at the first real floor.
					int depth = 0;
					int groundY = y - 1;
					boolean grounded = false;
					for (depth = 0; depth < MAX_FILL; depth++) {
						groundY = y - 1 - depth;
						BlockState floor = level.getBlockState(new BlockPos(x, groundY, z));
						if (floor.isAir() || floor.is(Blocks.WATER)) continue;
						grounded = floor.isSolid() && floor.getFluidState().isEmpty();
						break;
					}
					if (!grounded) continue;
					for (int i = 0; i < depth; i++) {
						BlockPos here = new BlockPos(x, y - 1 - i, z);
						BlockState s = level.getBlockState(here);
						if (!s.isAir() && !s.is(Blocks.WATER)) continue;
						// UPDATE_CLIENTS (2) only — see fillColumn.
						level.setBlock(here, FILL, 2, 512);
						supported++;
					}
				}
			}
		}
		return supported;
	}

	// -------------------------------------------------------- ocean passes

	/**
	 * Re-supports a gravel/sand/gravel floater inside a <em>denied</em>
	 * box (ocean structure, mineshaft, …) — the floaters the first
	 * cleanup sweep left there before the deny-list existed and that
	 * {@code repair} can no longer reach. Same walk as
	 * {@link #repairColumn}: through air/water/plain dirt, at most
	 * {@link #MAX_FILL} down, dirt into the gap once real ground is hit.
	 *
	 * @return dirt blocks placed under floaters
	 */
	private static int supportFloaters(ServerLevel level, BoundingBox box) {
		int supported = 0;
		for (int x = box.minX(); x <= box.maxX(); x++) {
			for (int z = box.minZ(); z <= box.maxZ(); z++) {
				supported += repairColumn(level, x, z, box.minY(), box.maxY());
			}
		}
		return supported;
	}

	/** Gaps below this are a normal dent in the seafloor, not a floating wreck. */
	private static final int MIN_SETTLE = 3;
	/** Never sink a wreck further than this, however deep the gap is. */
	private static final int MAX_SETTLE = 8;

	/**
	 * Sinks a floating shipwreck onto the seafloor. Vanilla samples the
	 * floor height at exactly one point (the start chunk's centre,
	 * {@code getFirstOccupiedHeight} — the noise prediction, before caves
	 * chew it); on this terrain the floor under the rest of the hull ends
	 * up 3–6 blocks lower, so the wreck hangs over the dip.
	 *
	 * <p>Measure the deepest water/air gap under the hull; when it is at
	 * least {@value #MIN_SETTLE}, read the whole wreck into memory (block
	 * states plus every container's contents), clear the old cells to
	 * water, write the same states {@code k} blocks lower
	 * ({@code k = min(gap, MAX_SETTLE, seaLevel - top)} so the mast never
	 * breaks the surface), then put the stashes back. Wrecks whose top
	 * reaches above sea level (beached) are left alone. Idempotent: a
	 * settled wreck measures gap 0 and is skipped next time.
	 *
	 * @return 1 when the wreck was sunk, 0 when it was left alone
	 */
	private static int settleShipwreck(ServerLevel level, BoundingBox box) {
		if (box.maxY() > level.getSeaLevel()) return 0; // beached or mast above water

		// 1) deepest gap under the hull, over every column of the box
		int maxGap = 0;
		for (int x = box.minX(); x <= box.maxX() && maxGap < 64; x++) {
			for (int z = box.minZ(); z <= box.maxZ(); z++) {
				int hullY = -1;
				for (int y = box.maxY(); y >= box.minY(); y--) {
					if (isHull(level.getBlockState(new BlockPos(x, y, z)))) {
						hullY = y;
						break;
					}
				}
				if (hullY < 0) continue;
				int gap = 0;
				boolean grounded = false;
				for (int d = 1; d <= 64; d++) {
					BlockState s = level.getBlockState(new BlockPos(x, hullY - d, z));
					if (s.isAir() || s.is(Blocks.WATER)) {
						gap++;
						continue;
					}
					grounded = s.isSolid() && s.getFluidState().isEmpty();
					break;
				}
				if (grounded && gap > maxGap) maxGap = gap;
			}
		}
		if (maxGap < MIN_SETTLE) return 0;
		int k = Math.min(maxGap, MAX_SETTLE);
		k = Math.min(k, level.getSeaLevel() - box.maxY());
		if (k < 1) return 0;

		// 2) read the wreck into memory: states + container contents
		record HullCell(int x, int y, int z, BlockState state) { }
		List<HullCell> cells = new ArrayList<>();
		Map<BlockPos, List<net.minecraft.world.item.ItemStack>> stashes = new LinkedHashMap<>();
		for (int x = box.minX(); x <= box.maxX(); x++) {
			for (int z = box.minZ(); z <= box.maxZ(); z++) {
				for (int y = box.minY(); y <= box.maxY(); y++) {
					BlockPos pos = new BlockPos(x, y, z);
					BlockState s = level.getBlockState(pos);
					if (!isHull(s)) continue;
					cells.add(new HullCell(x, y, z, s));
					if (level.getBlockEntity(pos)
							instanceof net.minecraft.world.Container container) {
						List<net.minecraft.world.item.ItemStack> stash = new ArrayList<>();
						for (int i = 0; i < container.getContainerSize(); i++) {
							stash.add(container.getItem(i).copy());
						}
						stashes.put(pos, stash);
					}
				}
			}
		}
		if (cells.isEmpty()) return 0;

		// 3) clear the old hull, write it k lower, restore the stashes
		for (HullCell c : cells) {
			// UPDATE_CLIENTS (2) only — see fillColumn.
			level.setBlock(new BlockPos(c.x(), c.y(), c.z()), WATER, 2, 512);
		}
		for (HullCell c : cells) {
			level.setBlock(new BlockPos(c.x(), c.y() - k, c.z()), c.state(), 2, 512);
		}
		for (Map.Entry<BlockPos, List<net.minecraft.world.item.ItemStack>> e : stashes.entrySet()) {
			BlockPos below = e.getKey().below(k);
			if (level.getBlockEntity(below)
					instanceof net.minecraft.world.Container container) {
				List<net.minecraft.world.item.ItemStack> stash = e.getValue();
				for (int i = 0; i < container.getContainerSize() && i < stash.size(); i++) {
					container.setItem(i, stash.get(i));
				}
			}
		}
		return 1;
	}

	/** A shipwreck hull block — anything on the box that is not sea floor. */
	private static boolean isHull(BlockState state) {
		return !isSeaFloor(state);
	}

	/**
	 * Sea floor / water / marine plants: the natural material a wreck can
	 * sit in. Anything else inside a shipwreck box is hull and moves with
	 * the wreck (wood, chests, barrels, crafting tables, …). Waterlogged
	 * hull blocks are decided by their <em>block</em>, not their fluid.
	 */
	private static boolean isSeaFloor(BlockState s) {
		if (s.is(Blocks.WATER) || s.is(Blocks.AIR) || s.is(Blocks.CAVE_AIR)) return true;
		if (isKelp(s)) return true;
		return s.is(Blocks.GRAVEL) || s.is(Blocks.SAND) || s.is(Blocks.RED_SAND)
			|| s.is(Blocks.STONE) || s.is(Blocks.DIRT) || s.is(Blocks.COARSE_DIRT)
			|| s.is(Blocks.ROOTED_DIRT) || s.is(Blocks.GRASS_BLOCK)
			|| s.is(Blocks.DEEPSLATE) || s.is(Blocks.ANDESITE) || s.is(Blocks.DIORITE)
			|| s.is(Blocks.GRANITE) || s.is(Blocks.CLAY) || s.is(Blocks.MUD)
			|| s.is(Blocks.TUFF) || s.is(Blocks.CALCITE) || s.is(Blocks.BEDROCK)
			|| s.is(Blocks.ICE) || s.is(Blocks.PACKED_ICE) || s.is(Blocks.BLUE_ICE)
			|| s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.MOSS_BLOCK)
			|| s.is(Blocks.SEA_PICKLE) || s.is(Blocks.CAVE_VINES)
			|| s.is(Blocks.CAVE_VINES_PLANT)
			|| s.is(Blocks.COAL_ORE) || s.is(Blocks.IRON_ORE) || s.is(Blocks.COPPER_ORE)
			|| s.is(Blocks.GOLD_ORE) || s.is(Blocks.REDSTONE_ORE) || s.is(Blocks.LAPIS_ORE)
			|| s.is(Blocks.DIAMOND_ORE) || s.is(Blocks.EMERALD_ORE)
			|| s.is(Blocks.DEEPSLATE_COAL_ORE) || s.is(Blocks.DEEPSLATE_IRON_ORE)
			|| s.is(Blocks.DEEPSLATE_COPPER_ORE) || s.is(Blocks.DEEPSLATE_GOLD_ORE)
			|| s.is(Blocks.DEEPSLATE_REDSTONE_ORE) || s.is(Blocks.DEEPSLATE_LAPIS_ORE)
			|| s.is(Blocks.DEEPSLATE_DIAMOND_ORE) || s.is(Blocks.DEEPSLATE_EMERALD_ORE)
			|| s.is(Blocks.BRAIN_CORAL_BLOCK) || s.is(Blocks.BUBBLE_CORAL_BLOCK)
			|| s.is(Blocks.FIRE_CORAL_BLOCK) || s.is(Blocks.HORN_CORAL_BLOCK)
			|| s.is(Blocks.TUBE_CORAL_BLOCK) || s.is(Blocks.DEAD_BRAIN_CORAL_BLOCK)
			|| s.is(Blocks.DEAD_BUBBLE_CORAL_BLOCK) || s.is(Blocks.DEAD_FIRE_CORAL_BLOCK)
			|| s.is(Blocks.DEAD_HORN_CORAL_BLOCK) || s.is(Blocks.DEAD_TUBE_CORAL_BLOCK);
	}

	// -------------------------------------------------------------- tools

	private static boolean isDirt(ServerLevel level, int x, int y, int z) {
		return level.getBlockState(new BlockPos(x, y, z)).is(Blocks.DIRT);
	}

	/** Kelp and seagrass — the stalks that keep standing over a removed floor. */
	private static boolean isKelp(BlockState state) {
		return state.is(Blocks.KELP) || state.is(Blocks.KELP_PLANT)
			|| state.is(Blocks.SEAGRASS) || state.is(Blocks.TALL_SEAGRASS);
	}

	private static boolean isSolidNonDirt(ServerLevel level, int x, int y, int z) {
		BlockState state = level.getBlockState(new BlockPos(x, y, z));
		return state.isSolid() && state.getFluidState().isEmpty()
			&& !state.is(Blocks.DIRT);
	}

	/** The blend counters plus the structure families that were seen. */
	public record Result(int filled, int cleaned, int repaired,
			int eldersRescued, int kelpSupported,
			int floatersSupported, int shipsSettled,
			Map<String, Integer> structures) {
		static final Result NONE = new Result(0, 0, 0, 0, 0, 0, 0, Map.of());
	}
}
