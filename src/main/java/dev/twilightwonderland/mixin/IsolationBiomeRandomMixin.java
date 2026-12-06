package dev.twilightwonderland.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import twilightforest.world.components.layer.KeyBiomesLayer;
import java.util.Random;

/** Preserve the upstream seed/math while keeping simultaneous biome layers independent. */
@Mixin(value = KeyBiomesLayer.class, remap = false)
public abstract class IsolationBiomeRandomMixin {
    @Unique private static final ThreadLocal<Random> isolation$random = ThreadLocal.withInitial(Random::new);
    @Redirect(method = "applyPixel", at = @At(value = "FIELD", target = "Ltwilightforest/world/components/layer/KeyBiomesLayer;RANDOM:Ljava/util/Random;"))
    private Random isolation$threadRandom() { return isolation$random.get(); }
}
