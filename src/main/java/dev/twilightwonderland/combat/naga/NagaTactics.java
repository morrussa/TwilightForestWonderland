package dev.twilightwonderland.combat.naga;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;

/**
 * Naga-specific encounter pacing, not a reconstruction of MHGU's command tables.
 * Geometry supplies legal choices; memory changes their value without bypassing that geometry.
 */
public final class NagaTactics {
    private final Map<NagaAction, Integer> cooldowns = new EnumMap<>(NagaAction.class);
    private NagaAction last = NagaAction.IDLE, beforeLast = NagaAction.IDLE;
    private int exertion;

    public void tick() { cooldowns.replaceAll((action, ticks) -> Math.max(0, ticks - 1)); }
    public boolean ready(NagaAction action) { return cooldowns.getOrDefault(action, 0) == 0; }

    public NagaAction choose(Set<NagaAction> legal, double distance, boolean guarding, boolean retreating, double roll) {
        return choose(legal,distance,guarding,retreating,roll,new NagaAirMemory());
    }
    public NagaAction choose(Set<NagaAction> legal,double distance,boolean guarding,boolean retreating,double roll,NagaAirMemory air) {
        Map<NagaAction, Double> weights = new EnumMap<>(NagaAction.class);
        for (NagaAction action : NagaAction.values()) {
            if (!legal.contains(action) || !ready(action)&&!(action==NagaAction.BURROW&&air.persistent())) continue;
            double weight = switch (action) {
                case BITE -> 5;
                case DOUBLE_BITE -> guarding ? 2 : 5;
                case TAIL -> 9; // Only offered when the actual tail sweep can connect.
                case CHARGE -> retreating ? 8 : 4;
                case SCATTER -> guarding || retreating ? 7 : 3;
                case RESONATE -> last == NagaAction.SCATTER ? 16 : 11;
                case BURROW -> air.weight();
                default -> 0;
            };
            if(action==NagaAction.BURROW&&air.persistent())weight*=1.5;
            else if (action == last) weight *= .18;
            else if (action == beforeLast) weight *= .55;
            if (weight > 0) weights.put(action, weight);
        }
        double remaining = Math.max(0, Math.min(.999999, roll)) * weights.values().stream().mapToDouble(v -> v).sum();
        for (var entry : weights.entrySet()) {
            remaining -= entry.getValue();
            if (remaining < 0) return entry.getKey();
        }
        return NagaAction.IDLE;
    }

    public void started(NagaAction action) {
        if (action == NagaAction.ROAR || action == NagaAction.STAGGER || action == NagaAction.IDLE
                ||action==NagaAction.OBSERVE||action.locomotion()||action.turning()) return;
        beforeLast = last; last = action;
        int rest = switch (action) {
            case SCATTER -> 240;
            case CHARGE -> 140;
            case TAIL -> 75;
            case RESONATE -> 100;
            case BURROW -> 500;
            default -> 42;
        };
        cooldowns.put(action, action.duration + rest);
    }

    /** Guaranteed idle time starts AFTER the accepted recovery has finished. */
    public int recovery(NagaAction action, boolean interrupted, boolean enraged) {
        if (interrupted || action == NagaAction.STAGGER) { exertion = 0; return 40; }
        if (action == NagaAction.ROAR) { exertion = 0; return 32; }
        exertion += action == NagaAction.CHARGE || action == NagaAction.RESONATE ? 2 : 1;
        if (exertion >= (enraged ? 5 : 4)) { exertion = 0; return 64; }
        return switch (action) {
            case CHARGE -> 42;
            case RESONATE -> 34;
            default -> enraged ? 16 : 26;
        };
    }
}
