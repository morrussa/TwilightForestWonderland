package dev.twilightwonderland.combat.naga;

import net.minecraft.world.Difficulty;

import java.util.Arrays;

/** Independent, persistent structural damage. Boss health never determines the body length. */
public final class NagaTailState {
    public static final int MAX_SEGMENTS = 12, MIN_SEGMENTS = 0;
    private int count = MAX_SEGMENTS;
    private final float[] damage = new float[MAX_SEGMENTS];

    public int count() { return count; }
    public float damage(int index) { return damage[index]; }
    public static float threshold(Difficulty difficulty) {
        return switch (difficulty) {
            case PEACEFUL, EASY -> 120;
            case NORMAL -> 200;
            case HARD -> 250;
        };
    }

    /** Durability is local. The combat controller decides what survives either side of the cut. */
    public boolean hurt(int index, float acceptedDamage, Difficulty difficulty) {
        if (index < MIN_SEGMENTS || index >= count || !Float.isFinite(acceptedDamage) || acceptedDamage <= 0)
            return false;
        damage[index] = Math.min(1, damage[index] + acceptedDamage / threshold(difficulty));
        if (damage[index] < 1 - 1e-6F) return false;
        damage[index] = 1;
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
