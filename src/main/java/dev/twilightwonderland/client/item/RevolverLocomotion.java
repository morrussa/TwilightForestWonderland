package dev.twilightwonderland.client.item;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

/**
 * Heavy-steel locomotion feel: damped look inertia, weighted stride sway, sprint low-ready carry,
 * crouch steadiness, landing dip, and distinct melee kinematics (pistol-whip vs tied scalpel thrust).
 */
final class RevolverLocomotion {
    record Pose(float x, float y, float z, float pitch, float yaw, float roll, float wrist, float breathScale) {
        static final Pose REST = new Pose(0, 0, 0, 0, 0, 0, 0, 1.0F);
    }

    record Melee(float x, float y, float z, float pitch, float yaw, float roll, float wrist) {
        static final Melee REST = new Melee(0, 0, 0, 0, 0, 0, 0);

        static Melee sample(float swingProgress, boolean tiedScalpel) {
            if (!(swingProgress > 0.0F && swingProgress < 1.0F)) return REST;
            if (tiedScalpel) {
                // Coiled pull-back -> sharp forward bayonet lunge -> crisp pull-back.
                float wind = pulse(swingProgress, 0.0F, 0.16F, 0.30F);
                float thrust = pulse(swingProgress, 0.16F, 0.38F, 0.96F);
                float slash = pulse(swingProgress, 0.28F, 0.50F, 0.96F);
                return new Melee(
                        0.032F * wind - 0.075F * thrust - 0.045F * slash,
                        -0.025F * wind + 0.042F * thrust + 0.035F * slash,
                        0.070F * wind - 0.265F * thrust,
                        -8.0F * wind + 11.0F * thrust + 6.0F * slash,
                        6.0F * wind - 14.0F * thrust - 8.0F * slash,
                        -10.0F * wind + 16.0F * thrust,
                        -8.0F * wind + 14.0F * thrust);
            }
            // Bare revolver: heavy diagonal steel pistol-whip with weighty follow-through.
            float wind = pulse(swingProgress, 0.0F, 0.18F, 0.34F);
            float strike = pulse(swingProgress, 0.18F, 0.44F, 0.96F);
            return new Melee(
                    0.055F * wind - 0.165F * strike,
                    0.048F * wind - 0.095F * strike,
                    0.035F * wind - 0.095F * strike,
                    12.0F * wind - 26.0F * strike,
                    -10.0F * wind - 28.0F * strike,
                    14.0F * wind - 34.0F * strike,
                    10.0F * wind - 18.0F * strike);
        }
    }

    static final class Tracker {
        private float lastYaw;
        private float lastPitch;
        private boolean initialized;
        private boolean wasOnGround = true;
        private float swayYaw;
        private float swayPitch;
        private float prevSwayYaw;
        private float prevSwayPitch;
        private float sprint;
        private float prevSprint;
        private float crouch;
        private float prevCrouch;
        private float walkAmp;
        private float prevWalkAmp;
        private float walkPhase;
        private float prevWalkPhase;
        private float landAge = 10.0F;
        private float landStrength;

        void tick(LocalPlayer player) {
            float yRot = player.getYRot();
            float xRot = player.getXRot();
            if (!initialized) {
                lastYaw = yRot;
                lastPitch = xRot;
                wasOnGround = player.onGround();
                initialized = true;
            }
            prevSwayYaw = swayYaw;
            prevSwayPitch = swayPitch;
            prevSprint = sprint;
            prevCrouch = crouch;
            prevWalkAmp = walkAmp;
            prevWalkPhase = walkPhase;

            float dy = Mth.clamp(Mth.wrapDegrees(yRot - lastYaw), -18.0F, 18.0F);
            float dp = Mth.clamp(xRot - lastPitch, -14.0F, 14.0F);
            lastYaw = yRot;
            lastPitch = xRot;

            // Critically-feeling heavy inertia: lags turn input and settles like machined steel.
            swayYaw = swayYaw * 0.62F + dy * 0.38F;
            swayPitch = swayPitch * 0.62F + dp * 0.38F;

            boolean onGround = player.onGround();
            if (onGround && !wasOnGround) {
                float impact = Mth.clamp((float) (-player.getDeltaMovement().y) * 1.4F, 0.35F, 1.25F);
                landAge = 0.0F;
                landStrength = impact;
            } else if (landAge < 10.0F) {
                landAge += 1.0F;
            }
            wasOnGround = onGround;

            double speed = Math.hypot(player.getDeltaMovement().x, player.getDeltaMovement().z);
            float targetSprint = player.isSprinting() && onGround && speed > 0.08 ? 1.0F : 0.0F;
            float targetCrouch = player.isCrouching() && onGround ? 1.0F : 0.0F;
            float targetWalk = onGround ? Mth.clamp((float) (speed / 0.22), 0.0F, 1.35F) : 0.0F;

            sprint += (targetSprint - sprint) * 0.24F;
            crouch += (targetCrouch - crouch) * 0.28F;
            walkAmp += (targetWalk - walkAmp) * 0.26F;
            walkPhase += onGround ? Mth.clamp((float) speed * 2.15F, 0.0F, 0.68F) : 0.0F;
        }

        Pose sample(float partialTick, float side, boolean suppressSprint, boolean suppressSway) {
            if (!initialized) return Pose.REST;
            float sy = Mth.lerp(partialTick, prevSwayYaw, swayYaw);
            float sp = Mth.lerp(partialTick, prevSwayPitch, swayPitch);
            float spr = suppressSprint ? 0.0F : Mth.lerp(partialTick, prevSprint, sprint);
            float cr = suppressSway ? 0.0F : Mth.lerp(partialTick, prevCrouch, crouch);
            float amp = suppressSway ? 0.0F : Mth.lerp(partialTick, prevWalkAmp, walkAmp);
            float phase = Mth.lerp(partialTick, prevWalkPhase, walkPhase);
            float lAge = landAge + partialTick;
            float land = lAge < 8.5F ? landStrength * RevolverRecoil.impulse(lAge, 0.56F, 1.45F) : 0.0F;
            return evaluate(sy, sp, spr, cr, amp, phase, land, side, suppressSway);
        }

        void reset() {
            initialized = false;
            wasOnGround = true;
            swayYaw = swayPitch = prevSwayYaw = prevSwayPitch = 0.0F;
            sprint = prevSprint = crouch = prevCrouch = walkAmp = prevWalkAmp = 0.0F;
            walkPhase = prevWalkPhase = 0.0F;
            landAge = 10.0F;
            landStrength = 0.0F;
        }
    }

    static Pose evaluate(float swayYaw, float swayPitch, float sprint, float crouch,
                         float walkAmp, float walkPhase, float land, float side, boolean suppressSway) {
        float swayScale = suppressSway ? 0.22F : 1.0F;
        // Turn lag in canonical right-hand space (side flips horizontal turn direction cleanly).
        float turnX = -swayYaw * side * 0.0024F * swayScale;
        float turnY = swayPitch * 0.0018F * swayScale;
        float turnYaw = -swayYaw * side * 0.34F * swayScale;
        float turnPitch = -swayPitch * 0.26F * swayScale;
        float turnRoll = -swayYaw * side * 0.44F * swayScale;

        // Weighted figure-8 walk swing (heavier downward arc on footstep).
        float bobX = Mth.cos(walkPhase) * 0.011F * walkAmp;
        float bobY = -Math.abs(Mth.sin(walkPhase)) * 0.013F * walkAmp;
        float bobRoll = Mth.cos(walkPhase) * 1.15F * walkAmp;
        float bobPitch = Mth.sin(walkPhase * 2.0F) * 0.70F * walkAmp;

        // Sprint low-ready carry: tucked inward and lowered, echoing the sprint spread penalty.
        float sp = smooth(sprint);
        float sprintX = -0.105F * sp + Mth.cos(walkPhase) * 0.018F * sp;
        float sprintY = -0.075F * sp - Math.abs(Mth.sin(walkPhase)) * 0.016F * sp;
        float sprintZ = 0.030F * sp;
        float sprintPitch = -14.0F * sp + Mth.sin(walkPhase * 2.0F) * 1.8F * sp;
        float sprintYaw = 24.0F * sp;
        float sprintRoll = -16.0F * sp + Mth.cos(walkPhase) * 3.0F * sp;

        // Crouch steadies the gun slightly inward and lowers breathing sway.
        float c = smooth(crouch);
        float crouchX = -0.018F * c;
        float crouchY = 0.012F * c;
        float crouchRoll = 2.2F * c;

        // Landing dip sells solid steel mass when hitting the ground.
        float landY = -0.036F * land;
        float landPitch = -4.2F * land;
        float landRoll = 1.8F * land;

        return new Pose(
                turnX + bobX + sprintX + crouchX,
                turnY + bobY + sprintY + crouchY + landY,
                sprintZ,
                turnPitch + bobPitch + sprintPitch + landPitch,
                turnYaw + sprintYaw,
                turnRoll + bobRoll + sprintRoll + crouchRoll + landRoll,
                turnRoll * 0.45F - 6.0F * sp,
                1.0F - 0.45F * c);
    }

    private static float pulse(float t, float start, float peak, float end) {
        return ease(t, start, peak) * (1.0F - ease(t, peak, end));
    }

    private static float ease(float t, float start, float end) {
        return smooth((t - start) / Math.max(0.001F, end - start));
    }

    private static float smooth(float t) {
        t = Mth.clamp(t, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    private RevolverLocomotion() {}
}
