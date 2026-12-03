package dev.twilightwonderland.mixin;

import dev.twilightwonderland.portal.PortalActivation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import twilightforest.TFTickHandler;

@Mixin(value = TFTickHandler.class, remap = false)
public abstract class TFTickHandlerMixin {
    @Inject(method = "checkForPortalCreation", at = @At("HEAD"), cancellable = true)
    private static void twilightWonderland$rabbitRitual(
            ServerPlayer player, Level world, float range, CallbackInfo ci) {
        if (world instanceof ServerLevel level) PortalActivation.check(player, level, range);
        ci.cancel();
    }
}
