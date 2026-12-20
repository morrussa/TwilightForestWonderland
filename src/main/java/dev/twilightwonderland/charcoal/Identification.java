package dev.twilightwonderland.charcoal;

/** The portrait is free until release. Damage and price use the same, unrounded snapshot. */
public record Identification(float damage, float cost) {
    public static final int RANGE = 24;
    public static final int FULL_TICKS = 30;

    public static int percent(int ticks) {
        if (ticks >= FULL_TICKS) return 15;
        if (ticks >= 20) return 30;
        return ticks >= 10 ? 50 : 0;
    }

    public static Identification quote(int ticks, float absorption) {
        int rate = percent(ticks);
        if (rate == 0 || !Float.isFinite(absorption) || absorption <= 0) return new Identification(0, 0);
        return new Identification(absorption, absorption * (rate / 100.0F));
    }

    public float remaining() {
        return damage - cost;
    }
}
