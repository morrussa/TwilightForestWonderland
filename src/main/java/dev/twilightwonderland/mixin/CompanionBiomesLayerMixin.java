package dev.twilightwonderland.mixin;

import dev.twilightwonderland.worldgen.WonderlandBiomeLayers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import twilightforest.init.TFBiomes;
import twilightforest.world.components.layer.CompanionBiomesLayer;
import twilightforest.world.components.layer.vanillalegacy.area.LazyArea;
import twilightforest.world.components.layer.vanillalegacy.context.LazyAreaContext;

import java.util.function.LongFunction;

@Mixin(value = CompanionBiomesLayer.Factory.class, remap = false)
public abstract class CompanionBiomesLayerMixin {
    @Inject(method = "build", at = @At("RETURN"), cancellable = true)
    private void twilightWonderland$keepNaturalHighlandCross(LongFunction<LazyAreaContext> contexts,
                                                             CallbackInfoReturnable<LazyArea> cir) {
        if (contexts instanceof WonderlandBiomeLayers.Build build
                && ((CompanionBiomesLayer.Factory) (Object) this).biomeCompanions().stream()
                .anyMatch(pair -> pair.getFirst().equals(TFBiomes.FINAL_PLATEAU))) {
            // Keep the companion arms, then let TF's later zoom, border and river layers run.
            cir.setReturnValue(build.filterFinalCores(cir.getReturnValue()));
        }
    }
}
