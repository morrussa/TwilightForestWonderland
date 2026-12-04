package dev.twilightwonderland.combat.naga;

import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.phys.Vec3;
import twilightforest.entity.boss.Naga;

/** Lets an attack relinquish every pending navigation/strafe/jump command. */
public final class NagaMoveControl extends MoveControl {
    public NagaMoveControl(Naga naga) { super(naga); }

    @Override protected float rotlerp(float current, float wanted, float maximum) {
        int count = ((NagaAccess) mob).twilightWonderland$combat().count();
        return super.rotlerp(current, wanted, Math.min(maximum, count >= 9 ? 7 : count >= 6 ? 10 : 14));
    }

    @Override public void tick() {
        float before = mob.getSpeed();
        super.tick();
        if (mob.getSpeed() > before + .035F) mob.setSpeed(before + .035F);
    }

    public void stop(boolean scriptedFlight) {
        operation = Operation.WAIT;
        speedModifier = 0;
        strafeForwards = strafeRight = 0;
        mob.setSpeed(0);
        mob.xxa = mob.zza = 0;
        // JumpControl owns its own one-tick request in addition to LivingEntity.jumping.
        mob.getJumpControl().tick();
        mob.setJumping(false);
        Vec3 velocity = mob.getDeltaMovement();
        mob.setDeltaMovement(scriptedFlight ? Vec3.ZERO : new Vec3(0, Math.min(0, velocity.y), 0));
    }
}
