package studio.timeandtime.worldgen;

import com.badgerson.larion.LarionMod;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.world.level.ChunkPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import studio.timeandtime.worldgen.blend.StructureBlender;
import studio.timeandtime.worldgen.command.TwgCommand;
import studio.timeandtime.worldgen.guard.ContractLock;
import studio.timeandtime.worldgen.guard.DataPin;
import studio.timeandtime.worldgen.guard.WorldPin;
import studio.timeandtime.worldgen.spec.TwgSpec;

/**
 * Time WorldGen entry point.
 *
 * <p>The world generator itself is a port of Larion World Generation (Apache-2.0) — see
 * {@code LICENSE.larion} and {@code docs/larion-modifications.md}. This class wires the
 * vendored initializer into the {@code twg} mod id and arms the two fail-closed
 * guards of the "world never gets cut" system (decision D3):
 *
 * <ol>
 *   <li>{@link DataPin} — sha256 pin of every shipped {@code data/**} file,
 *       verified at init before anything worldgen-related registers;</li>
 *   <li>{@link ContractLock} — asserts the loaded dimension/noise settings
 *       equal {@code spec/world.json} at server start (gate G4).</li>
 * </ol>
 */
public class TwgMod implements ModInitializer {
	public static final String MOD_ID = "twg";

	private static final Logger LOGGER = LoggerFactory.getLogger("Time WorldGen");

	@Override
	public void onInitialize() {
		// Fail-closed first: a tampered or stale datapack must never reach worldgen.
		DataPin.Result dataPin = DataPin.verifyOrThrow();
		LOGGER.info(dataPin.describe());

		new LarionMod().onInitialize();

		CommandRegistrationCallback.EVENT.register(
			(dispatcher, registryAccess, environment) -> TwgCommand.register(dispatcher));

		// Structures that blend: the moment a chunk carrying a structure start
		// enters the level, close the air gap under its village buildings.
		// Fresh chunks are covered as they generate and the already-pregenerated
		// ones are repaired as players (or /twg blend) load them. Deferred one
		// tick: writing blocks from inside the load itself would race the chunk
		// system, and the chunk may be gone again by the time the tick runs.
		ServerChunkEvents.CHUNK_LOAD.register((level, chunk, existing) -> {
			if (chunk.getAllStarts().isEmpty()) return;
			int repairable = 0;
			for (var entry : chunk.getAllStarts().entrySet()) {
				if (StructureBlender.isRepairable(level, entry.getKey())) repairable++;
			}
			if (repairable == 0) return;
			ChunkPos pos = chunk.getPos();
			LOGGER.info("[blend] hook: chunk ({}, {}) has {} repairable structure start(s),"
				+ " waiting for full load", pos.x(), pos.z(), repairable);
			// The event fires while the chunk system is still promoting the
			// chunk, so getChunkNow can miss it for a tick or two; retry on the
			// server thread instead of giving up (the first version did, which
			// is why the hook never blended anything).
			level.getServer().execute(() -> blendWhenReady(level, pos, 40));
		});

		// Stage 1: datapack registries are loaded, no level exists yet — a
		// mismatch stops the server before the first chunk can generate.
		ServerLifecycleEvents.SERVER_STARTING.register(server -> {
			ContractLock.assertRegistries(server, TwgSpec.get());
			LOGGER.info("TWG contract lock OK (registries): min_y={} height={}"
				+ " logical_height={} sea_level={}",
				TwgSpec.get().contract.minY,
				TwgSpec.get().contract.height,
				TwgSpec.get().contract.logicalHeight,
				TwgSpec.get().contract.seaLevel);
		});
		// Stage 2: the level that was actually built obeys the same contract,
		// and the world's own pin (terrain/content digests) is created,
		// auto-updated for content-only changes, or the boot is blocked.
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			// A Flashback replay server is not a real world: its overworld uses
			// Flashback's EmptyLevelSource (chunks come from the replay file), so the
			// worldgen contract and the world pin don't apply. Skipping the check
			// here is what stops opening a replay from crashing the server tick loop.
			if (isFlashbackReplay(server)) {
				LOGGER.info("TWG contract lock skipped (Flashback replay server)");
				return;
			}
			ContractLock.assertLevel(server, TwgSpec.get());
			LOGGER.info("TWG contract lock OK (overworld level)");
			WorldPin.Outcome worldPin = WorldPin.checkOrUpdate(server, TwgSpec.get());
			LOGGER.info(worldPin.describe());
		});

		LOGGER.info("Time WorldGen initialized (world generation: Larion 4.3.0 port,"
			+ " data pin + contract lock armed)");
	}

	/**
	 * Blends a structure-start chunk once the chunk system has finished with
	 * it. The chunk-load event fires while the chunk is still being promoted,
	 * so {@code getChunkNow} can miss it; each retry is one server tick later,
	 * up to {@code tries} times. A chunk that never becomes ready is left to
	 * the next load event, which starts a fresh round of retries.
	 */
	private static void blendWhenReady(net.minecraft.server.level.ServerLevel level, ChunkPos pos, int tries) {
		var now = level.getChunkSource().getChunkNow(pos.x(), pos.z());
		if (now != null) {
			int repairable = 0;
			for (var entry : now.getAllStarts().entrySet()) {
				if (StructureBlender.isRepairable(level, entry.getKey())) repairable++;
			}
			if (repairable == 0) {
				LOGGER.warn("[blend] hook: chunk ({}, {}) is ready but has no repairable"
					+ " structure starts", pos.x(), pos.z());
				return;
			}
			var result = StructureBlender.blendStartChunk(level, now);
			LOGGER.info("[blend] hook: chunk ({}, {}) filled={} cleaned={} repaired={}"
				+ " elders-rescued={} kelp-supported={} floaters-supported={} ships-settled={} {}",
				pos.x(), pos.z(), result.filled(), result.cleaned(), result.repaired(),
				result.eldersRescued(), result.kelpSupported(), result.floatersSupported(),
				result.shipsSettled(), result.structures());
			return;
		}
		if (tries <= 0) {
			LOGGER.warn("[blend] hook: chunk ({}, {}) never became ready, skipped until its next load",
				pos.x(), pos.z());
			return;
		}
		level.getServer().execute(() -> blendWhenReady(level, pos, tries - 1));
	}

	/**
	 * True when the running server is a Flashback replay viewer. Checked by class
	 * name so twg does not need a compile dependency on Flashback: the replay
	 * server itself (com.moulberry.flashback.playback.ReplayServer) and its
	 * overworld generator (com.moulberry.flashback.playback.EmptyLevelSource) both
	 * live under that package.
	 */
	private static boolean isFlashbackReplay(net.minecraft.server.MinecraftServer server) {
		if (server.getClass().getName().startsWith("com.moulberry.flashback.")) return true;
		var overworld = server.overworld();
		if (overworld == null) return false;
		return overworld.getChunkSource().getGenerator().getClass().getName()
			.startsWith("com.moulberry.flashback.");
	}
}
