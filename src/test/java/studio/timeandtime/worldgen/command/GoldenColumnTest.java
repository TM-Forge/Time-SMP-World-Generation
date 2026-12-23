package studio.timeandtime.worldgen.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import studio.timeandtime.worldgen.pregen.PregenAdvisor;

/**
 * The golden column samples a fixed set of coordinates that must all sit
 * inside the default pregen square (2000 blocks), so {@code /twg golden}
 * reads chunks that are already on disk instead of generating new ones.
 */
class GoldenColumnTest {
    @Test
    void coordinatesAreStableAndInsideDefaultPregenRadius() {
        assertEquals(16, TwgCommand.GOLDEN_COORDS.length,
            "golden column size is part of the pin format");
        for (int[] coord : TwgCommand.GOLDEN_COORDS) {
            assertTrue(Math.abs(coord[0]) <= PregenAdvisor.DEFAULT_RADIUS_BLOCKS,
                "x outside default pregen radius: " + coord[0]);
            assertTrue(Math.abs(coord[1]) <= PregenAdvisor.DEFAULT_RADIUS_BLOCKS,
                "z outside default pregen radius: " + coord[1]);
        }
    }
}
