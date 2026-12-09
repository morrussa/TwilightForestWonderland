package dev.twilightwonderland.mixin;

import dev.twilightwonderland.WonderlandLevels;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Boat.class)
public abstract class WonderlandBoatSinkingMixin {
    @Shadow private float deltaRotation;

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
        ci.cancel();
    }
}
