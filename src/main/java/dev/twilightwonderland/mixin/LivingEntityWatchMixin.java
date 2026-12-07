package dev.twilightwonderland.mixin;

import dev.twilightwonderland.companion.SevenCursesWatch;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * High-priority final settlement for the reversed Zero-Hour Watch:
 * 1) Stage I (Naga) reversed final-clamps max health to 1.0F after all other modifiers.
 * 2) Stage VI (Highlands) reversed intercepts fatal damage BEFORE Totem of Undying and grants
 *    high-priority 10-second phase invulnerability resistant to direct hurt/die/setHealth calls.
 */
@Mixin(value = LivingEntity.class, priority = 2000)
public abstract class LivingEntityWatchMixin {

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

    @Inject(method = "setHealth", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$protectHealthDuringPhase(float targetHealth, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer player
                && SevenCursesWatch.isPhaseInvulnerable(player)) {
            float current = ((LivingEntity) (Object) this).getHealth();
            if (targetHealth < current && current > 0.0F) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "die", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$interceptDirectDie(DamageSource source, CallbackInfo ci) {
        if (!((Object) this instanceof ServerPlayer player)) return;
        if (SevenCursesWatch.isPhaseInvulnerable(player) && !source.is(DamageTypes.GENERIC_KILL)) {
            if (player.getHealth() <= 0.0F) {
                player.setHealth(1.0F);
            }
            ci.cancel();
            return;
        }
        if (SevenCursesWatch.tryTriggerPhaseRevive(player, source)) {
            ci.cancel();
        }
    }
}
