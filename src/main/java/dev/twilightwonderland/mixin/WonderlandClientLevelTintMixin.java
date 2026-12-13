package dev.twilightwonderland.mixin;

import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.client.forest.ClientForestAtmosphere;
import dev.twilightwonderland.client.forest.ForestAtmospherePalette;
import dev.twilightwonderland.config.WonderlandClientConfig;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ColorResolver;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Shifts grass and tree foliage tints in Wonderland's ordinary woodlands toward an enchanted
 * emerald-teal and moonlit twilight palette, without affecting the Overworld or native Twilight Forest.
 */
@Mixin(ClientLevel.class)
public abstract class WonderlandClientLevelTintMixin {
    @Inject(method = "calculateBlockTint", at = @At("RETURN"), cancellable = true)
    private void twilightWonderland$enchantWoodlandTint(BlockPos pos, ColorResolver resolver,
                                                        CallbackInfoReturnable<Integer> cir) {
        if (resolver != BiomeColors.FOLIAGE_COLOR_RESOLVER && resolver != BiomeColors.GRASS_COLOR_RESOLVER) {
            return;
        }
        ClientLevel self = (ClientLevel) (Object) this;
        if (!WonderlandLevels.isWonderland(self) || !WonderlandClientConfig.magicForestFoliageTintEnabled()) {
            return;
        }
        ResourceLocation biomeId = self.getBiome(pos).unwrapKey().map(ResourceKey::location).orElse(null);
        int base = cir.getReturnValueI();
        float senFactor = ClientForestAtmosphere.currentTintSenFactor();
        int tinted = resolver == BiomeColors.FOLIAGE_COLOR_RESOLVER
                ? ForestAtmospherePalette.tintFoliage(base, biomeId, pos.getX(), pos.getZ(), senFactor)
                : ForestAtmospherePalette.tintGrass(base, biomeId, pos.getX(), pos.getZ(), senFactor);
        if (tinted != base) {
            cir.setReturnValue(tinted);
        }
    }
}
