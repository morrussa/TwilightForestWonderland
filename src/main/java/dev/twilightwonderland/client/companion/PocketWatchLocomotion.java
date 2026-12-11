package dev.twilightwonderland.client.companion;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

/** Handheld brass pocket watch locomotion: gentle breath, stride bob, look inertia, sprint tuck, and lid flutter. */
final class PocketWatchLocomotion {
    record Pose(float x, float y, float z, float pitch, float yaw, float roll, float lidFlutter) {
        static final Pose REST = new Pose(0, 0, 0, 0, 0, 0, 0);
    }

    private boolean initialized;
    private float lastYaw;
    private float lastPitch;
    private boolean wasOnGround = true;

    private float swayYaw, prevSwayYaw;
    private float swayPitch, prevSwayPitch;
    private float walkAmp, prevWalkAmp;
    private float walkPhase, prevWalkPhase;
    private float sprint, prevSprint;
    private float crouch, prevCrouch;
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
        prevWalkAmp = walkAmp;
        prevWalkPhase = walkPhase;
        prevSprint = sprint;
        prevCrouch = crouch;

        float dy = Mth.clamp(Mth.wrapDegrees(yRot - lastYaw), -18.0F, 18.0F);
        float dp = Mth.clamp(xRot - lastPitch, -14.0F, 14.0F);
        lastYaw = yRot;
        lastPitch = xRot;

        // Smooth handheld inertia that trails view turns without feeling spongy.
        swayYaw = swayYaw * 0.58F + dy * 0.42F;
        swayPitch = swayPitch * 0.58F + dp * 0.42F;

        boolean onGround = player.onGround();
        if (onGround && !wasOnGround) {
            landStrength = Mth.clamp((float) (-player.getDeltaMovement().y) * 1.35F, 0.25F, 1.15F);
            landAge = 0.0F;
        } else if (landAge < 10.0F) {
            landAge += 1.0F;
        }
        wasOnGround = onGround;

        var vel = player.getDeltaMovement();
        float horizSpeed = (float) Math.hypot(vel.x, vel.z);
        float targetWalk = onGround ? Mth.clamp(horizSpeed * 4.5F, 0.0F, 1.25F) : 0.0F;
        walkAmp = Mth.lerp(0.28F, walkAmp, targetWalk);
        walkPhase += onGround ? Mth.clamp(horizSpeed * 2.15F, 0.0F, 0.58F) : 0.0F;

        sprint = Mth.lerp(0.22F, sprint, player.isSprinting() && onGround ? 1.0F : 0.0F);
        crouch = Mth.lerp(0.24F, crouch, player.isCrouching() ? 1.0F : 0.0F);
    }

    Pose sample(LocalPlayer player, float partialTick, float lift) {
        if (!initialized) return Pose.REST;
        // Steady the watch strongly while raised so the dial and jewel remain effortless to read.
        float steady = Mth.lerp(Mth.clamp(lift, 0.0F, 1.0F), 1.0F, 0.28F);
        float crouchSteady = 1.0F - Mth.lerp(partialTick, prevCrouch, crouch) * 0.35F;
        float scale = steady * crouchSteady;

        float sy = Mth.lerp(partialTick, prevSwayYaw, swayYaw);
        float sp = Mth.lerp(partialTick, prevSwayPitch, swayPitch);
        float wAmp = Mth.lerp(partialTick, prevWalkAmp, walkAmp);
        float wPhase = Mth.lerp(partialTick, prevWalkPhase, walkPhase);
        float spBlend = Mth.lerp(partialTick, prevSprint, sprint) * (1.0F - Mth.clamp(lift, 0.0F, 1.0F));

        float time = (player.tickCount + partialTick) * 0.05F;
        float breathY = Mth.sin(time * 2.2F) * 0.0042F * scale;
        float breathPitch = Mth.cos(time * 2.2F) * 0.45F * scale;

        float bobX = Mth.cos(wPhase) * 0.014F * wAmp * scale;
        float bobY = -Math.abs(Mth.sin(wPhase)) * 0.015F * wAmp * scale;
        float bobRoll = Mth.cos(wPhase) * 1.45F * wAmp * scale;

        float landT = landAge + partialTick;
        float landDip = landT < 8.0F
                ? Mth.sin(Mth.clamp(landT / 8.0F, 0.0F, 1.0F) * Mth.PI) * (1.0F - landT / 8.0F) * landStrength * scale
                : 0.0F;

        float x = bobX - sy * 0.0030F * scale;
        float y = breathY + bobY + sp * 0.0022F * scale - landDip * 0.032F - spBlend * 0.045F;
        float z = spBlend * 0.035F;
        float pitch = breathPitch + sp * 0.42F * scale - landDip * 4.2F - spBlend * 11.0F;
        float yaw = -sy * 0.55F * scale + spBlend * 6.5F;
        float roll = bobRoll - sy * 0.38F * scale - spBlend * 7.5F;

        // Subtle inertial flutter on the hinged brass lid when turning or walking.
        float lidFlutter = Mth.clamp(-sy * 0.42F + Mth.cos(wPhase) * 1.35F * wAmp - landDip * 2.8F, -5.5F, 5.5F);
        return new Pose(x, y, z, pitch, yaw, roll, lidFlutter);
    }

    void reset() {
        initialized = false;
        swayYaw = prevSwayYaw = 0.0F;
        swayPitch = prevSwayPitch = 0.0F;
        walkAmp = prevWalkAmp = 0.0F;
        walkPhase = prevWalkPhase = 0.0F;
        sprint = prevSprint = 0.0F;
        crouch = prevCrouch = 0.0F;
        landAge = 10.0F;
        landStrength = 0.0F;
    }
}
