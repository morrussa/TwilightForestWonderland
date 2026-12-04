package dev.twilightwonderland.combat.naga;

import java.util.Arrays;

/** Independent, persistent structural damage. Boss health never determines the body length. */
public final class NagaTailState {
    public static final int MAX_SEGMENTS = 12, MIN_SEGMENTS = 2;
    private int count = MAX_SEGMENTS;
    private final float[] damage = new float[MAX_SEGMENTS];

    public int count() { return count; }
    public float damage(int index) { return damage[index]; }
    public static float threshold(float maximumHealth) { return Math.max(8, maximumHealth * 0.10F); }

    /** The two neck segments cannot sever. A broken segment takes its distal tail with it. */
    public boolean hurt(int index, float acceptedDamage, float maximumHealth) {
        if (index < MIN_SEGMENTS || index >= count || !Float.isFinite(acceptedDamage) || acceptedDamage <= 0)
            return false;
        damage[index] = Math.min(1, damage[index] + acceptedDamage / threshold(maximumHealth));
        if (damage[index] < 1) return false;
        count = index;
        return true;
    }

    public float[] damageSnapshot() { return damage.clone(); }

    public void restore(int savedCount, float[] savedDamage) {
        count = Math.max(MIN_SEGMENTS, Math.min(MAX_SEGMENTS, savedCount));
        Arrays.fill(damage, 0);
        for (int i = 0; i < Math.min(damage.length, savedDamage.length); i++)
            if (Float.isFinite(savedDamage[i])) damage[i] = Math.max(0, Math.min(1, savedDamage[i]));
    }
}
