package dev.twilightwonderland.mixin;

import dev.twilightwonderland.WonderlandLevels;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fluids.FluidType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * In Wonderland's waters, heavy wooden boats sink steadily to the lakebed — and instead of ejecting
 * their rider, the sunken hull acts as an impromptu diving bell that shelters their breath and emits
 * a rising column of marker bubbles visible from the surface.
 */
@Mixin(Boat.class)
public abstract class WonderlandBoatSinkingMixin extends Entity {
    @Shadow private float deltaRotation;
    @Shadow private float outOfControlTicks;
    @Unique private boolean twilightWonderland$warnedRider;

    private WonderlandBoatSinkingMixin(EntityType<?> type, Level level) {
        super(type, level);
    }

    @Override
    public boolean canBeRiddenUnderFluidType(FluidType type, Entity rider) {
        Boat boat = (Boat) (Object) this;
        if (boat.getType() == EntityType.BOAT && boat.getVariant() != Boat.Type.BAMBOO
                && WonderlandLevels.isWonderland(boat.level())) {
            return true;
        }
        return super.canBeRiddenUnderFluidType(type, rider);
    }

    @Inject(method = "floatBoat", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$sinkWoodenBoat(CallbackInfo ci) {
        Boat boat = (Boat) (Object) this;
        if (boat.getType() != EntityType.BOAT || boat.getVariant() == Boat.Type.BAMBOO
                || !WonderlandLevels.isWonderland(boat.level()) || !boat.isInWater()) {
            return;
        }

        // Prevent vanilla's 60-tick submerged ejection so riders can ride the wooden hull down as a diving bell.
        outOfControlTicks = 0.0F;

        float drag = boat.isUnderWater() ? 0.52F : 0.9F;
        Vec3 motion = boat.getDeltaMovement();
        // Steady controlled sink speed down to the lakebed without teleporting.
        double y = boat.isNoGravity() ? motion.y : Math.max(-0.14D, motion.y * 0.9D - 0.016D);
        boat.setDeltaMovement(motion.x * drag, y, motion.z * drag);
        deltaRotation *= drag;

        if (boat.level().isClientSide()) {
            if (boat.tickCount % 3 == 0) {
                double ox = (boat.level().getRandom().nextDouble() - 0.5D) * 1.1D;
                double oz = (boat.level().getRandom().nextDouble() - 0.5D) * 1.1D;
                boat.level().addParticle(
                        boat.isUnderWater() ? ParticleTypes.BUBBLE_COLUMN_UP : ParticleTypes.SPLASH,
                        boat.getX() + ox, boat.getY() + 0.35D, boat.getZ() + oz,
                        0.0D, boat.isUnderWater() ? 0.14D : 0.06D, 0.0D);
            }
        } else {
            // Diving-bell air shelter for seated passengers riding the sunken wooden hull
            if (boat.isUnderWater() && boat.isVehicle() && boat.tickCount % 2 == 0) {
                for (Entity passenger : boat.getPassengers()) {
                    if (passenger instanceof LivingEntity living && living.getAirSupply() < living.getMaxAirSupply()) {
                        int refill = boat.onGround() ? 6 : 2;
                        living.setAirSupply(Math.min(living.getMaxAirSupply(), living.getAirSupply() + refill));
                    }
                }
            }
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
