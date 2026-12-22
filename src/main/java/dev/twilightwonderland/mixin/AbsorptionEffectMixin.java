package dev.twilightwonderland.mixin;

import dev.twilightwonderland.companion.AbsorptionPools;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.AbsoptionMobEffect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraftforge.common.util.FakePlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.20.1 removes the entire original grant even if the player already spent those hearts. */
@Mixin(AbsoptionMobEffect.class)
public abstract class AbsorptionEffectMixin {
    @Inject(method = "addAttributeModifiers", at = @At("RETURN"))
    private void twilightWonderland$recordGrant(LivingEntity entity, AttributeMap attributes, int amplifier, CallbackInfo ci) {
        if (entity instanceof ServerPlayer player && !(player instanceof FakePlayer))
            AbsorptionPools.effectAdded(player, 4.0F * (amplifier + 1));
    }

    @Redirect(method = "removeAttributeModifiers", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;setAbsorptionAmount(F)V"))
    private void twilightWonderland$expireRemainingGrant(LivingEntity entity, float vanillaTarget) {
        if (entity instanceof ServerPlayer player && !(player instanceof FakePlayer))
            AbsorptionPools.removeEffect(player, vanillaTarget);
        else entity.setAbsorptionAmount(vanillaTarget);
    }
}
