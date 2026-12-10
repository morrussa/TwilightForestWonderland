package dev.twilightwonderland.client.item;

import net.minecraft.util.Mth;

/**
 * Recoil as a set of damped impulse responses rather than a scaled copy of one curve.
 * Every channel starts at zero, peaks within the first tick and settles through a small counter
 * motion, so the gun never snaps into or out of a pose. Channels use different damping and
 * frequency so the wrist, the frame and the muzzle do not move as one rigid block.
 */
final class RevolverRecoil {
    /** Age in ticks after which every channel is treated as settled. */
    static final float SETTLE_TICKS = 16.0F;
    private static final float DRUM_TICKS = 2.5F;
    private static final float FLASH_TICKS = 2.6F;

    record State(float pitch, float back, float rise, float roll, float yaw, float side, float drum, float flash) {
        static final State REST = new State(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);

        boolean moving() {
            return pitch != 0.0F || back != 0.0F || rise != 0.0F || roll != 0.0F || yaw != 0.0F || side != 0.0F;
        }
    }

    /** Camera punch is slower and softer than the gun so the horizon settles after the muzzle does. */
    record Camera(float pitch, float yaw, float roll) {
        static final Camera REST = new Camera(0.0F, 0.0F, 0.0F);

        boolean moving() {
            return pitch != 0.0F || yaw != 0.0F || roll != 0.0F;
        }
    }

    static State sample(float age, float strength) {
        if (!(age >= 0.0F) || !(age < SETTLE_TICKS) || !(strength > 0.0F)) return State.REST;
        return new State(
                34.0F * strength * impulse(age, 0.42F, 1.55F),
                0.13F * strength * impulse(age, 0.55F, 1.90F),
                0.08F * strength * impulse(age, 0.50F, 1.25F),
                11.0F * strength * impulse(age, 0.45F, 1.70F),
                -4.5F * strength * impulse(age, 0.50F, 1.60F),
                0.03F * strength * impulse(age, 0.55F, 1.90F),
                drum(age),
                flash(age));
    }

    static Camera camera(float age, float strength) {
        if (!(age >= 0.0F) || !(age < SETTLE_TICKS) || !(strength > 0.0F)) return Camera.REST;
        return new Camera(1.7F * strength * impulse(age, 0.55F, 1.15F),
                0.45F * strength * impulse(age, 0.60F, 1.05F),
                0.95F * strength * impulse(age, 0.50F, 1.35F));
    }

    /** The drum lags one chamber behind the index the server already advanced, then catches up. */
    static float drum(float age) {
        if (!(age >= 0.0F) || !(age < DRUM_TICKS)) return 0.0F;
        float t = 1.0F - age / DRUM_TICKS;
        return -60.0F * t * t * t;
    }

    static float flash(float age) {
        if (!(age >= 0.0F) || !(age < FLASH_TICKS)) return 0.0F;
        float t = age / FLASH_TICKS;
        return (1.0F - t) * (1.0F - t) * (1.0F - 0.6F * t);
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
