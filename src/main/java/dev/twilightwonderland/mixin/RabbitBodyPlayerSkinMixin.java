package dev.twilightwonderland.mixin;

import dev.twilightwonderland.client.companion.ClientRabbitBodyState;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Provides the modern 64x64 Alex (slim) White Rabbit skin whenever a player inhabits
 * the White Rabbit's body. Used directly by COMPAT_ALEX mode (100% compatible with
 * vanilla armor, first-person item rigs, Curios, shaders, and animation mods) and as
 * a clean matching wrist skin for first-person item rigs in FULL_MODEL mode.
 */
@Mixin(AbstractClientPlayer.class)
public abstract class RabbitBodyPlayerSkinMixin {

    @Inject(method = "getSkinTextureLocation", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$rabbitBodySkin(CallbackInfoReturnable<ResourceLocation> cir) {
        AbstractClientPlayer self = (AbstractClientPlayer) (Object) this;
        if (ClientRabbitBodyState.isEmbodied(self)) {
            cir.setReturnValue(ClientRabbitBodyState.ALEX_SKIN_TEXTURE);
        }
    }

    @Inject(method = "getModelName", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$rabbitBodySlimModel(CallbackInfoReturnable<String> cir) {
        AbstractClientPlayer self = (AbstractClientPlayer) (Object) this;
        if (ClientRabbitBodyState.isEmbodied(self)) {
            cir.setReturnValue("slim");
        }
    }
}
