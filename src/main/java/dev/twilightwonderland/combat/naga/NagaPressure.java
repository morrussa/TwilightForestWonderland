package dev.twilightwonderland.combat.naga;

import java.util.ArrayDeque;

/** Threat comes from health actually lost, not the attacker's type or raw damage. */
final class NagaPressure {
    private static final int WINDOW = 60, RESPONSE = 100, COOLDOWN = 720;
    private record Hit(long tick, float damage) {}
    private final ArrayDeque<Hit> hits = new ArrayDeque<>();
    private float total;
    private long armedUntil = Long.MIN_VALUE, readyAt;

    void hurt(long tick, float amount, float maxHealth) {
        if (tick < readyAt || !(amount > 0) || !Float.isFinite(amount)) return;
        while (!hits.isEmpty() && tick - hits.getFirst().tick() >= WINDOW)
            total -= hits.removeFirst().damage();
        total += amount;
        if (!hits.isEmpty() && hits.getLast().tick() == tick) amount += hits.removeLast().damage();
        hits.addLast(new Hit(tick, amount));
        if (total >= Math.max(12, maxHealth * .14F)) armedUntil = tick + RESPONSE;
    }

    boolean available(long tick) { return tick >= readyAt; }
    boolean ready(long tick) { return available(tick) && tick <= armedUntil; }

    void spent(long tick) {
        hits.clear();
        total = 0;
        armedUntil = Long.MIN_VALUE;
        readyAt = tick + COOLDOWN;
    }
}
