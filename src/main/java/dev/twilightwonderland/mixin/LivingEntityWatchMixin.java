package dev.twilightwonderland.mixin;

import dev.twilightwonderland.companion.SevenCursesWatch;
import dev.twilightwonderland.player.PlayerStateLifecycle;
import dev.twilightwonderland.timestop.TimeStopSystem;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hooks for the reversed Zero-Hour Watch:
 * 1) Stage I (Naga) reversed clamps the returned max health to 1.0F.
 * 2) Stage VI (Highlands) reversed intercepts fatal damage BEFORE Totem of Undying and grants
 *    phase protection against hurt/setHealth. ServerPlayer overrides die without calling this
 *    superclass; direct player death is handled by SevenCursesWatch's LivingDeathEvent listener.
 */
@Mixin(value = LivingEntity.class, priority = 2000)
public abstract class LivingEntityWatchMixin {

    // The call only runs for a live entity after all Forge heal listeners have accepted/adjusted it.
    @ModifyArg(method = "heal", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;setHealth(F)V"))
    private float twilightWonderland$healWatchOverflow(float target) {
        if ((Object) this instanceof ServerPlayer player && target > 1.0F && SevenCursesWatch.isOneHpActive(player)) {
            SevenCursesWatch.refillWatch(player, target - Math.max(1.0F, player.getHealth()));
            return 1.0F;
        }
        return target;
    }

    @Inject(method = "getMaxHealth", at = @At("RETURN"), cancellable = true)
    private void twilightWonderland$clampWatchMaxHealth(CallbackInfoReturnable<Float> cir) {
        if ((Object) this instanceof Player player && SevenCursesWatch.isOneHpActive(player)) {
            cir.setReturnValue(1.0F);
        }
    }

    @Inject(method = "checkTotemDeathProtection", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$preferWatchOverTotem(DamageSource source, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof ServerPlayer player
                && SevenCursesWatch.tryTriggerPhaseRevive(player, source)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$blockHurtDuringPhase(DamageSource source, float amount,
                                                         CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof ServerPlayer player
                && SevenCursesWatch.isPhaseInvulnerable(player)
                && !source.is(DamageTypes.GENERIC_KILL)) {
            cir.setReturnValue(false);
        }
    }

    // Forge returns false for a cancelled LivingAttackEvent. Only our accepted melee strike
    // should let Player.attack run vanilla durability, fire aspect and post-hit hooks once.
    @Inject(method = "hurt", at = @At("RETURN"), cancellable = true)
    private void twilightWonderland$acknowledgeDeferredMelee(DamageSource source, float amount,
                                                             CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() && TimeStopSystem.consumeMeleeReceipt((LivingEntity) (Object) this, source)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "setHealth", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$protectHealthDuringPhase(float targetHealth, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer player
                && !PlayerStateLifecycle.isRestoring(player)
                && SevenCursesWatch.isPhaseInvulnerable(player)) {
            float current = ((LivingEntity) (Object) this).getHealth();
            if (targetHealth < current && current > 0.0F) {
                ci.cancel();
            }
        }
    }

}
