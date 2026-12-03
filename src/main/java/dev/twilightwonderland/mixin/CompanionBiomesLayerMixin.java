package dev.twilightwonderland.mixin;

import dev.twilightwonderland.worldgen.UniqueFinalRegion;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import twilightforest.init.TFDimensionSettings;
import twilightforest.world.components.layer.CompanionBiomesLayer;
import twilightforest.world.components.layer.vanillalegacy.area.LazyArea;

@Mixin(value = CompanionBiomesLayer.Factory.class, remap = false)
public abstract class CompanionBiomesLayerMixin {
    @Inject(method = "build", at = @At("RETURN"), cancellable = true)
    private void twilightWonderland$keepNaturalHighlandCross(CallbackInfoReturnable<LazyArea> cir) {
        LazyArea upstream = cir.getReturnValue();
        UniqueFinalRegion region = UniqueFinalRegion.select(TFDimensionSettings.seed, upstream);
        // Let the original companion layer create all four highland arms first.
        // Only duplicate plateau cores become highlands; all later zoom/border/river stages stay intact.
        cir.setReturnValue(new LazyArea(new Long2ObjectLinkedOpenHashMap<>(), 1024,
                (x, z) -> region.filterCore(x, z, upstream.getBiome(x, z))));
    }
}
