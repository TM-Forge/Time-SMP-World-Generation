package studio.timeandtime.worldgen.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.DataLayerStorageMap;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Makes the light storage safe for the topmost section of a frozen twg world.
 *
 * <p>A {@code twg} world fills its highest section: the natural summit lands on
 * the top block of the last section, so the heightmap reaches exactly one above
 * it. For the classic {@code -64/2112} shape that is Y 2047 / heightmap 2048;
 * for the encodable {@code -64/2096} shape (twg_v6 onward) it is Y 2031 /
 * heightmap 2032. Vanilla never does that (its terrain stays below the top
 * section), so the light engine assumes every section it touches already owns a
 * {@link DataLayer}. Touching a section without one throws:
 *
 * <ul>
 *   <li>{@code getStoredLevel} - {@code "... \"layer\" is null"}</li>
 *   <li>{@code setStoredLevel} - {@code copyDataLayer} dereferences a missing map entry</li>
 * </ul>
 *
 * <p>Reads fall back to vanilla's own "no data above" semantics (climb to the
 * nearest stored layer, otherwise full sky light). Writes allocate the missing
 * layer first, so normal light propagation continues unchanged.
 */
@Mixin(LayerLightSectionStorage.class)
public abstract class LayerLightSectionStorageMixin {
    @Shadow
    protected DataLayerStorageMap<?> updatingSectionData;

    @Shadow
    protected abstract DataLayer getDataLayer(long sectionNode, boolean updating);

    @Shadow
    protected abstract DataLayer createDataLayer(long sectionNode);

    @Inject(method = "getStoredLevel", at = @At("HEAD"), cancellable = true)
    private void twg$nullSafeStoredLevel(long blockNode, CallbackInfoReturnable<Integer> cir) {
        long sectionNode = SectionPos.blockToSection(blockNode);
        if (this.getDataLayer(sectionNode, true) != null) {
            return;
        }
        // Model vanilla's "above all stored light" path: use the nearest layer
        // above this one, else report full sky light.
        long above = sectionNode;
        for (int guard = 0; guard <= 512; guard++) {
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
        cir.setReturnValue(15);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Inject(method = "setStoredLevel", at = @At("HEAD"), cancellable = true)
    private void twg$allocateLayerBeforeWrite(long blockNode, int level, CallbackInfo ci) {
        long sectionNode = SectionPos.blockToSection(blockNode);
        DataLayer layer = this.getDataLayer(sectionNode, true);
        if (layer == null) {
            // Section never materialised a layer (top-of-world section): make
            // one so the write lands instead of throwing.
            layer = this.createDataLayer(sectionNode);
            ((DataLayerStorageMap) this.updatingSectionData).setLayer(sectionNode, layer);
        }
        layer.set(
            SectionPos.sectionRelative(BlockPos.getX(blockNode)),
            SectionPos.sectionRelative(BlockPos.getY(blockNode)),
            SectionPos.sectionRelative(BlockPos.getZ(blockNode)),
            level
        );
        ci.cancel();
    }
}
