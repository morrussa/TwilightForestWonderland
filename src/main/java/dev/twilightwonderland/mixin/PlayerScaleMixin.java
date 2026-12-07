package dev.twilightwonderland.mixin;

import dev.twilightwonderland.scale.PlayerScaleState;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Scales player bounding box and eye height smoothly when the Twin Mushroom Charm alters size.
 */
@Mixin(Player.class)
public abstract class PlayerScaleMixin {
    @Inject(method = "getDimensions", at = @At("RETURN"), cancellable = true)
    private void twilightWonderland$scaleDimensions(Pose pose, CallbackInfoReturnable<EntityDimensions> cir) {
        Player self = (Player) (Object) this;
        float scale = PlayerScaleState.getScale(self);
        if (Math.abs(scale - 1.0F) > 0.001F) {
            cir.setReturnValue(cir.getReturnValue().scale(scale));
        }
    }

    @Inject(method = "getStandingEyeHeight", at = @At("RETURN"), cancellable = true)
    private void twilightWonderland$scaleEyeHeight(Pose pose, EntityDimensions dimensions, CallbackInfoReturnable<Float> cir) {
        Player self = (Player) (Object) this;
        float scale = PlayerScaleState.getScale(self);
        if (Math.abs(scale - 1.0F) > 0.001F) {
            cir.setReturnValue(cir.getReturnValue() * scale);
        }
    }
}
