package dev.twilightwonderland.client.item;

import dev.twilightwonderland.combat.revolver.Cartridge;
import net.minecraft.util.Mth;

/**
 * Large-caliber hand-cannon recoil as multi-stage damped impulse responses:
 * a violent bore-axis punch and rifled-barrel torque twist on ignition, high muzzle climb
 * with deliberate heavy downward settle, metallic frame shudder, screen blast concussion,
 * and crisp muzzle/port/cylinder-gap gas bursts.
 */
final class RevolverRecoil {
    /** Age in ticks after which every channel is treated as settled. */
    static final float SETTLE_TICKS = 20.0F;
    static final float DRY_TICKS = 4.5F;
    private static final float FLASH_TICKS = 1.9F;
    private static final float GAP_FLASH_TICKS = 1.45F;
    private static final float CONCUSSION_TICKS = 3.6F;

    record Profile(float recoil, float flash, float gapFlash, float fov, int r, int g, int b) {
        static final Profile STANDARD = new Profile(1.00F, 1.00F, 1.00F, 1.00F, 255, 232, 186);
        static final Profile SCATTER = new Profile(1.26F, 1.32F, 1.40F, 1.28F, 255, 198, 132);
        static final Profile TRACER = new Profile(1.06F, 1.14F, 1.08F, 1.08F, 255, 224, 118);
        static final Profile BRINE = new Profile(1.08F, 1.18F, 1.10F, 1.10F, 146, 236, 255);
        static final Profile BLANK = new Profile(0.30F, 0.58F, 0.30F, 0.25F, 255, 206, 158);

        static Profile of(Cartridge cartridge) {
            if (cartridge == null) return STANDARD;
            return switch (cartridge) {
                case STANDARD -> STANDARD;
                case SCATTER -> SCATTER;
                case TRACER -> TRACER;
                case BRINE -> BRINE;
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
    record Camera(float pitch, float yaw, float roll, float fov, float concussion) {
        static final Camera REST = new Camera(0.0F, 0.0F, 0.0F, 0.0F, 0.0F);

        Camera(float pitch, float yaw, float roll, float fov) {
            this(pitch, yaw, roll, fov, 0.0F);
        }

        boolean moving() {
            return pitch != 0.0F || yaw != 0.0F || roll != 0.0F || fov != 0.0F;
        }

        Camera add(Camera other) {
            if (other == REST) return this;
            if (this == REST) return other;
            return new Camera(pitch + other.pitch, yaw + other.yaw, roll + other.roll,
                    fov + other.fov, Math.min(1.5F, concussion + other.concussion));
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
        float shudder = age < 3.0F
                ? (float) (Math.exp(-1.35F * age) * Math.sin(9.6F * age)) * scaled
                : 0.0F;
        return new State(
                // Fierce hand-cannon climb (~41 deg) with heavy, deliberate downward recovery.
                41.5F * scaled * impulse(age, 0.34F, 1.04F) + 1.25F * shudder,
                // Heavy bore-axis punch straight back into the palms.
                0.185F * scaled * impulse(age, 0.44F, 1.55F),
                0.095F * scaled * impulse(age, 0.42F, 1.15F) + 0.005F * shudder,
                // Heavy rifled-barrel torque twist.
                17.5F * scaled * impulse(age, 0.36F, 1.58F) + 1.8F * shudder,
                -6.2F * scaled * impulse(age, 0.44F, 1.48F),
                0.032F * scaled * impulse(age, 0.48F, 1.75F),
                // Firing wrist flexes deeply into the kick and recovers behind the heavy frame.
                -20.0F * scaled * impulse(age, 0.40F, 1.32F),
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
        float blast = age < CONCUSSION_TICKS
                ? Mth.clamp(strength * profile.flash() * (1.0F - age / CONCUSSION_TICKS) * (1.0F - age / CONCUSSION_TICKS), 0.0F, 1.35F)
                : 0.0F;
        // Heavy percussive camera roll, FOV pressure wave, and brief blast-wave screen concussion.
        return new Camera(
                2.25F * scaled * impulse(age, 0.46F, 0.96F),
                0.62F * scaled * impulse(age, 0.54F, 0.95F),
                2.15F * scaled * impulse(age, 0.42F, 1.32F),
                3.15F * strength * profile.fov() * impulse(age, 0.50F, 1.68F),
                blast);
    }

    static float flash(float age) {
        if (!(age >= 0.0F) || !(age < FLASH_TICKS)) return 0.0F;
        float t = age / FLASH_TICKS;
        return (1.0F - t) * (1.0F - t) * (1.0F - 0.5F * t);
    }

    /** High-pressure gas burst escaping the cylinder-to-barrel gap and barrel ports on ignition. */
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
