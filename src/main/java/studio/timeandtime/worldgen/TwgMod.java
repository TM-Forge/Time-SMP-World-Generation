package studio.timeandtime.worldgen;

import com.badgerson.larion.LarionMod;
import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Time WorldGen entry point.
 *
 * <p>The world generator itself is a port of Larion World Generation (Apache-2.0) — see
 * {@code LICENSE.larion} and {@code docs/larion-modifications.md}. This class only wires the
 * vendored initializer into the {@code twg} mod id so upstream files stay diffable against
 * the Larion tag they were ported from.
 */
public class TwgMod implements ModInitializer {
	public static final String MOD_ID = "twg";

	private static final Logger LOGGER = LoggerFactory.getLogger("Time WorldGen");

	@Override
	public void onInitialize() {
		new LarionMod().onInitialize();
		LOGGER.info("Time WorldGen initialized (world generation: Larion 4.3.0 port)");
	}
}
