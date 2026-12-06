package dev.twilightwonderland.isolation;

/** Admission policy only: existing worlds continue ticking at their normal rate. */
public final class IsolationLoadBudget {
    public record Load(int chunkHolders, int entities, int blockEntities, int preparing, int tickSamples, double p95Ms) {}
    public record Limits(int chunks, int entities, int blockEntities, int preparing, double p95Ms) {}
    public static boolean allows(Load load, Limits limits) {
        return load.chunkHolders < limits.chunks && load.entities < limits.entities
                && load.blockEntities < limits.blockEntities && load.preparing < limits.preparing
                && (load.tickSamples < 40 || load.p95Ms < limits.p95Ms);
    }
    private IsolationLoadBudget() {}
}
