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
            case CHARGE -> 100;
            case TAIL -> 50;
            case RESONATE -> 100;
            case BURROW -> 500;
            default -> 0;
        };
        cooldowns.put(action, action.duration + rest);
    }

    static boolean safeToRoar(double range, double projectedRange, double width, boolean phaseChange, boolean threatening) {
        double danger = (threatening ? 18 : phaseChange ? 8 : 6.5) + width * .65;
        return Math.min(range, projectedRange) > danger;
    }

    void hurry(NagaAction action) { cooldowns.computeIfPresent(action, (key, ticks) -> Math.max(0, ticks - 1)); }

    static boolean canHurry(NagaAction action, int age, boolean pressured) {
        if (!pressured) return false;
        if (action == NagaAction.ROAR) return age > action.eventTick() + NagaRoar.WAVE_TICKS + 4;
        return (action == NagaAction.BITE || action == NagaAction.DOUBLE_BITE || action == NagaAction.CHARGE)
                && age > action.lastActiveTick() + 12;
    }

    /** The authored recovery is the opening. Only an actual counter adds a brief stop. */
    public int recovery(NagaAction action, boolean interrupted) {
        return interrupted || action == NagaAction.STAGGER ? 6 : 0;
    }
}
