package dev.twilightwonderland.mixin;

import dev.twilightwonderland.WonderlandLevels;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Boat.class)
public abstract class WonderlandBoatSinkingMixin {
    @Shadow private float deltaRotation;
    @Unique private boolean twilightWonderland$warnedRider;

    @Inject(method = "floatBoat", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$sinkWoodenBoat(CallbackInfo ci) {
        Boat boat = (Boat) (Object) this;
        if (boat.getType() != EntityType.BOAT || boat.getVariant() == Boat.Type.BAMBOO
                || !WonderlandLevels.isWonderland(boat.level()) || !boat.isInWater()) {
            return;
        }

        // Boat.tick has already updated actual fluid contact. The local pilot simulates movement on the client.
        float drag = boat.isUnderWater() ? 0.45F : 0.9F;
        Vec3 motion = boat.getDeltaMovement();
        // Replace buoyancy with downward acceleration and a terminal sink speed, without teleporting.
        double y = boat.isNoGravity() ? motion.y : Math.max(-0.12D, motion.y * 0.9D - 0.015D);
        boat.setDeltaMovement(motion.x * drag, y, motion.z * drag);
        deltaRotation *= drag;

        // Visual & audio fairy-tale feedback as heavy timber sinks beneath Wonderland's waters
        if (boat.level().isClientSide()) {
            if (boat.tickCount % 3 == 0) {
                double ox = (boat.level().getRandom().nextDouble() - 0.5D) * 1.1D;
                double oz = (boat.level().getRandom().nextDouble() - 0.5D) * 1.1D;
                boat.level().addParticle(
                        boat.isUnderWater() ? ParticleTypes.BUBBLE : ParticleTypes.SPLASH,
                        boat.getX() + ox, boat.getY() + 0.35D, boat.getZ() + oz,
                        0.0D, 0.06D, 0.0D);
            }
        } else {
            if (boat.tickCount % 16 == 0) {
                boat.level().playSound(null, boat.getX(), boat.getY(), boat.getZ(),
                        boat.isUnderWater() ? SoundEvents.BUBBLE_COLUMN_BUBBLE_POP : SoundEvents.GENERIC_SPLASH,
                        SoundSource.NEUTRAL, 0.45F, 0.85F);
            }
            if (!twilightWonderland$warnedRider && boat.isVehicle()) {
                for (Entity passenger : boat.getPassengers()) {
                    if (passenger instanceof Player player) {
                        player.displayClientMessage(
                                Component.translatable("message.twilight_wonderland.wooden_boat_sinking")
                                        .withStyle(ChatFormatting.AQUA, ChatFormatting.ITALIC),
                                true);
                        twilightWonderland$warnedRider = true;
                    }
                }
            }
        }

        ci.cancel();
    }
}
