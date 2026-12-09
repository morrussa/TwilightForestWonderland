package dev.twilightwonderland.mixin;

import dev.twilightwonderland.worldgen.WonderlandBiomeLayers;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import twilightforest.world.components.layer.KeyBiomesLayer;
import twilightforest.world.components.layer.vanillalegacy.Area;
import twilightforest.world.components.layer.vanillalegacy.context.BigContext;

import java.util.Random;

/** Preserve upstream seed/math while keeping Wonderland's simultaneous biome layers independent. */
@Mixin(value = KeyBiomesLayer.class, remap = false)
public abstract class IsolationBiomeRandomMixin {
    @Shadow @Final private static Random RANDOM;
    @Unique private static final ThreadLocal<Random> isolation$random = ThreadLocal.withInitial(Random::new);

    @Redirect(method = "applyPixel", at = @At(value = "FIELD", target = "Ltwilightforest/world/components/layer/KeyBiomesLayer;RANDOM:Ljava/util/Random;"))
    private Random isolation$threadRandom(BigContext<?> context, Area layer, int x, int z) {
        return context instanceof WonderlandBiomeLayers.Context ? isolation$random.get() : RANDOM;
    }
}
