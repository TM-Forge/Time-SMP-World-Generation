package studio.timeandtime.worldgen.mixin;

import net.minecraft.world.level.dimension.DimensionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Lets a pinned {@code twg} world reach block Y 2047.
 *
 * <p>Minecraft 26.3 packs a block position's Y into 12 signed bits, so Y 2047
 * is the absolute addressable ceiling. {@link DimensionType} is stricter than
 * that ceiling: its constructor rejects {@code min_y + height > MAX_Y + 1}
 * (2032) even though the public codec already accepts {@code min_y >= -2032}
 * and {@code height <= 4064}. The frozen world needs {@code height = 2112}
 * so the 2048-block heightmap fits, therefore the two comparisons against
 * {@code MAX_Y} are relaxed to the real BlockPos limit.
 *
 * <p>Only the constructor guard is touched; all dimension maths, packing and
 * codec limits stay vanilla. Worlds that do not use the twg pin are unaffected
 * because they never ask for a height above the vanilla guard.
 */
@Mixin(DimensionType.class)
public abstract class DimensionTypeMixin {
    /** 12 signed bits: BlockPos can address Y in [-2048, 2047]. */
    private static final int TWG_MAX_BLOCK_Y = 2047;

    @Redirect(
        method = "<init>",
        at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/dimension/DimensionType;MAX_Y:I", ordinal = 0)
    )
    private int twgRelaxMinYPlusHeightGuard() {
        return TWG_MAX_BLOCK_Y;
    }
}
