package studio.timeandtime.worldgen;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Time WorldGen entrypoint.
 *
 * <p>M0 skeleton only: the mod loads and identifies itself. Generator bundles
 * ({@code twg_v1}, ...), world pinning, blending and the pregen bridge are
 * planned in {@code PLAN-worldgen.md} at the repository root.
 */
public final class TimeWorldGen implements ModInitializer {
	public static final String MOD_ID = "twg";
	public static final Logger LOG = LoggerFactory.getLogger("TimeWorldGen");

	@Override
	public void onInitialize() {
		LOG.info("Time WorldGen {} loaded (skeleton; no generator bundle pinned yet)", MOD_ID);
	}
}
