package studio.timeandtime.worldgen.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps the light engine null-safe for the topmost world section.
 *
 * <p>{@code LayerLightSectionStorage.getStoredLevel} dereferences the stored
 * {@link DataLayer} without a null check. Vanilla never queries a section
 * without a layer, but a frozen {@code twg} world fills its highest section
 * (the 2048-heightmap summit at Y 2047) and {@code SkyLightEngine}'s source
 * walk can then ask for a section whose layer was never materialised. That
 * threw {@code NullPointerException: ... "layer" is null} on the light thread
 * as soon as a summit chunk loaded.
 *
 * <p>The fallback mirrors {@code SkyLightSectionStorage.getLightValue}: walk up
 * to the nearest section that does own a layer and read that one, otherwise
 * report full sky light (15), which is what a column above all stored light
 * data means.
 */
@Mixin(LayerLightSectionStorage.class)
public abstract class LayerLightSectionStorageMixin {
    @Shadow
    protected abstract DataLayer getDataLayer(long sectionNode, boolean updating);

    @Inject(method = "getStoredLevel", at = @At("HEAD"), cancellable = true)
    private void twg$nullSafeStoredLevel(long blockNode, CallbackInfoReturnable<Integer> cir) {
        DataLayer layer = this.getDataLayer(SectionPos.blockToSection(blockNode), true);
        if (layer != null) {
            return;
        }
        // No layer for this section: climb until a stored layer exists, bounded
        // by the height of the world's section space.
        long above = SectionPos.blockToSection(blockNode);
        for (int guard = 0; guard < 4096; guard++) {
            above = SectionPos.offset(above, net.minecraft.core.Direction.UP);
            DataLayer found = this.getDataLayer(above, true);
            if (found != null) {
                cir.setReturnValue(found.get(
                    SectionPos.sectionRelative(BlockPos.getX(blockNode)),
                    SectionPos.sectionRelative(BlockPos.getY(blockNode)),
                    SectionPos.sectionRelative(BlockPos.getZ(blockNode))
                ));
                return;
            }
        }
        // Above every stored layer: a column there is open to the sky.
        cir.setReturnValue(15);
    }
}
