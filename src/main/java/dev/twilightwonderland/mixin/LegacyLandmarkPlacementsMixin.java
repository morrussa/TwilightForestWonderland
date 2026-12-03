package dev.twilightwonderland.mixin;

import dev.twilightwonderland.worldgen.FinalRegionSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import twilightforest.init.TFLandmark;
import twilightforest.util.LegacyLandmarkPlacements;

@Mixin(value = LegacyLandmarkPlacements.class, remap = false)
public abstract class LegacyLandmarkPlacementsMixin {
    @Inject(method = "pickLandmarkForChunk", at = @At("RETURN"), cancellable = true)
    private static void twilightWonderland$matchCastleMap(
            int chunkX, int chunkZ, WorldGenLevel world, CallbackInfoReturnable<TFLandmark> cir) {
        if (cir.getReturnValue() != TFLandmark.FINAL_CASTLE) return;
        var source = world.getLevel().getChunkSource().getGenerator().getBiomeSource();
        if (source instanceof FinalRegionSource finalSource) {
            ChunkPos center = new ChunkPos(LegacyLandmarkPlacements.getNearestCenterXZ(chunkX, chunkZ));
            if (!finalSource.twilightWonderland$finalRegion().isCastleChunk(center.x, center.z))
                cir.setReturnValue(TFLandmark.NOTHING);
        }
    }
}
