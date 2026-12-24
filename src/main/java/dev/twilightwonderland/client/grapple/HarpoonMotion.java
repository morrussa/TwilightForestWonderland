package dev.twilightwonderland.client.grapple;

import net.minecraft.util.Mth;

/** Time in ticks. Only the presentation interpolates travel; hits are still server-authoritative. */
record HarpoonMotion(float flight, float kick, float load, float lock, float friction) {
    static final HarpoonMotion REST = new HarpoonMotion(0, 0, 0, 0, 0);
    static final float RETURN = 3.5F;

    static HarpoonMotion cast(float age, float tension, boolean hauling) {
        float punch = pulse(age, 0, .85F, 4.2F);
        float check = pulse(age, 2.5F, 3.4F, 6);
        float load = smooth(1, 4, age) * (.35F + .65F * tension);
        return new HarpoonMotion(hauling ? 1 : smooth(0, 2.4F, age),
                hauling ? -.4F * punch : punch - .32F * check,
                hauling ? 1 : load, 0, hauling ? 1 : 0);
    }

    static HarpoonMotion retract(float age) {
        if (age >= 8) return REST;
        float lock = pulse(age, RETURN - .4F, RETURN + .45F, 7.8F);
        return new HarpoonMotion(1 - smooth(0, RETURN, age), 0, 1 - smooth(0, 4, age),
                lock, 1 - smooth(RETURN, RETURN + 1.5F, age));
    }

    private static float pulse(float time, float start, float peak, float end) {
        return smooth(start, peak, time) * (1 - smooth(peak, end, time));
    }

    private static float smooth(float start, float end, float time) {
        float t = Mth.clamp((time - start) / (end - start), 0, 1);
        return t * t * (3 - 2 * t);
    }
}
