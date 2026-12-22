package dev.twilightwonderland.mixin;

import dev.twilightwonderland.charcoal.PainterCharcoalItem;
import dev.twilightwonderland.companion.AbsorptionPools;
import dev.twilightwonderland.companion.SevenCursesWatch;
import dev.twilightwonderland.relic.PhantomStep;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
public abstract class PlayerHealthMixin {
    // Let FoodData run its own regeneration timer, gamerule checks and exhaustion rules.
    @Inject(method = "isHurt", at = @At("RETURN"), cancellable = true)
    private void twilightWonderland$missingWatchHealth(CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() && (Object) this instanceof ServerPlayer player
                && SevenCursesWatch.needsHealing(player)) cir.setReturnValue(true);
    }

    // Count even completely absorbed hits. Comparing totals on tick would miss damage with other sources of absorption.
    @ModifyArg(method = "actuallyHurt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;setAbsorptionAmount(F)V"))
    private float twilightWonderland$trackAbsorbedHit(float remaining) {
        if ((Object) this instanceof ServerPlayer player) {
            PainterCharcoalItem.absorbed(player, remaining);
            PhantomStep.broken(player, remaining);
            AbsorptionPools.beforeHit(player, remaining);
        }
        return remaining;
    }

    @Inject(method = "setAbsorptionAmount", at = @At("RETURN"))
    private void twilightWonderland$reconcileAbsorption(float amount, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer player) AbsorptionPools.afterSet(player);
    }
}
