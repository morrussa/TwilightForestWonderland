package dev.twilightwonderland.client.item;

import dev.twilightwonderland.combat.revolver.Cartridge;
import net.minecraft.util.Mth;

/**
 * Large-caliber recoil as multi-stage damped impulse responses:
 * a sharp bore-axis punch and barrel torque roll on ignition, a controlled muzzle climb
 * with deliberate heavy downward settle, brief metallic frame shudder, and a crisp cylinder-gap blast.
 */
final class RevolverRecoil {
    /** Age in ticks after which every channel is treated as settled. */
    static final float SETTLE_TICKS = 16.0F;
    static final float DRY_TICKS = 4.5F;
    private static final float FLASH_TICKS = 2.6F;
    private static final float GAP_FLASH_TICKS = 1.65F;

    record Profile(float recoil, float flash, float gapFlash, float fov, int r, int g, int b) {
        static final Profile STANDARD = new Profile(1.00F, 1.00F, 1.00F, 1.00F, 255, 236, 196);
        static final Profile SCATTER = new Profile(1.22F, 1.28F, 1.35F, 1.25F, 255, 210, 146);
        static final Profile TRACER = new Profile(1.04F, 1.10F, 1.05F, 1.05F, 255, 228, 128);
        static final Profile BLANK = new Profile(0.30F, 0.55F, 0.30F, 0.25F, 255, 206, 158);

        static Profile of(Cartridge cartridge) {
            if (cartridge == null) return STANDARD;
            return switch (cartridge) {
                case STANDARD -> STANDARD;
                case SCATTER -> SCATTER;
                case TRACER -> TRACER;
                case BLANK -> BLANK;
            };
        }
    }

    record State(float pitch, float back, float rise, float roll, float yaw, float side,
                 float wrist, float flash, float gapFlash, Profile profile) {
        static final State REST = new State(0, 0, 0, 0, 0, 0, 0, 0, 0, Profile.STANDARD);

        boolean moving() {
            return pitch != 0.0F || back != 0.0F || rise != 0.0F || roll != 0.0F
                    || yaw != 0.0F || side != 0.0F || wrist != 0.0F;
        }

        State add(State other) {
            if (other == REST) return this;
            if (this == REST) return other;
            return new State(
                    pitch + other.pitch, back + other.back, rise + other.rise,
                    roll + other.roll, yaw + other.yaw, side + other.side,
                    wrist + other.wrist, Math.max(flash, other.flash),
                    Math.max(gapFlash, other.gapFlash),
                    flash >= other.flash ? profile : other.profile);
        }
    }

    /** Camera punch is slower and heavier than the gun so the horizon settles after the muzzle does. */
    record Camera(float pitch, float yaw, float roll, float fov) {
        static final Camera REST = new Camera(0.0F, 0.0F, 0.0F, 0.0F);

        boolean moving() {
            return pitch != 0.0F || yaw != 0.0F || roll != 0.0F || fov != 0.0F;
        }

        Camera add(Camera other) {
            if (other == REST) return this;
            if (this == REST) return other;
            return new Camera(pitch + other.pitch, yaw + other.yaw, roll + other.roll, fov + other.fov);
        }
    }

    static State sample(float age, float strength) {
        return sample(age, strength, Cartridge.STANDARD);
    }

    static State sample(float age, float strength, Cartridge cartridge) {
        Profile profile = Profile.of(cartridge);
        float scaled = strength * profile.recoil();
        if (!(age >= 0.0F) || !(age < SETTLE_TICKS) || !(scaled > 0.0F)) return State.REST;
        // Brief high-frequency metallic frame vibration right after ignition.
        float shudder = age < 2.6F
                ? (float) (Math.exp(-1.55F * age) * Math.sin(9.2F * age)) * scaled
                : 0.0F;
        return new State(
                // Controlled climb (~30 deg) with a weighty, lower-frequency downward counter-settle.
                30.5F * scaled * impulse(age, 0.38F, 1.32F) + 0.9F * shudder,
                // Fast bore-axis punch straight back into the palm before the barrel finishes climbing.
                0.145F * scaled * impulse(age, 0.50F, 2.15F),
                0.072F * scaled * impulse(age, 0.46F, 1.35F) + 0.004F * shudder,
                // Heavy rifled-barrel torque twist.
                13.5F * scaled * impulse(age, 0.40F, 1.85F) + 1.4F * shudder,
                -4.8F * scaled * impulse(age, 0.48F, 1.65F),
                0.026F * scaled * impulse(age, 0.52F, 2.05F),
                // Firing wrist flexes into the kick and recovers behind the frame.
                -15.0F * scaled * impulse(age, 0.44F, 1.50F),
                flash(age) * profile.flash(),
                gapFlash(age) * profile.gapFlash(),
                profile);
    }

    /** Crisp mechanical snap when the heavy hammer falls on an empty chamber. */
    static State dryFire(float age) {
        if (!(age >= 0.0F) || !(age < DRY_TICKS)) return State.REST;
        float snap = age < 0.7F ? 0.0F : impulse(age - 0.7F, 0.55F, 2.9F);
        float settle = impulse(age, 0.50F, 2.1F);
        // Hammer slamming forward nudges the heavy muzzle slightly down and twists the grip.
        return new State(-1.55F * snap, 0.008F * snap, -0.003F * snap,
                1.6F * settle, -0.45F * snap, 0.0F, -2.8F * snap, 0.0F, 0.0F, Profile.STANDARD);
    }

    static Camera camera(float age, float strength) {
        return camera(age, strength, Cartridge.STANDARD);
    }

    static Camera camera(float age, float strength, Cartridge cartridge) {
        Profile profile = Profile.of(cartridge);
        float scaled = strength * profile.recoil();
        if (!(age >= 0.0F) || !(age < SETTLE_TICKS) || !(scaled > 0.0F)) return Camera.REST;
        // Keep vertical view deflection tight, but deliver concussive weight via roll and brief FOV pressure.
        return new Camera(
                1.55F * scaled * impulse(age, 0.52F, 1.12F),
                0.42F * scaled * impulse(age, 0.58F, 1.05F),
                1.25F * scaled * impulse(age, 0.46F, 1.45F),
                2.25F * strength * profile.fov() * impulse(age, 0.58F, 1.85F));
    }

    static float flash(float age) {
        if (!(age >= 0.0F) || !(age < FLASH_TICKS)) return 0.0F;
        float t = age / FLASH_TICKS;
        return (1.0F - t) * (1.0F - t) * (1.0F - 0.6F * t);
    }

    /** High-pressure gas burst escaping the cylinder-to-barrel gap on ignition. */
    static float gapFlash(float age) {
        if (!(age >= 0.0F) || !(age < GAP_FLASH_TICKS)) return 0.0F;
        float t = age / GAP_FLASH_TICKS;
        float remain = 1.0F - t;
        return remain * remain * Mth.sqrt(remain);
    }

    /** Unit impulse response of a damped spring: 0 at t=0, 1 at its peak, then a decaying overshoot. */
    static float impulse(float t, float damping, float frequency) {
        float damped = frequency * Mth.sqrt(1.0F - damping * damping);
        float peak = (float) (Math.atan2(damped, damping * frequency) / damped);
        float norm = (float) (Math.exp(-damping * frequency * peak) * Math.sin(damped * peak));
        return (float) (Math.exp(-damping * frequency * t) * Math.sin(damped * t)) / norm;
    }

    private RevolverRecoil() {}
}
