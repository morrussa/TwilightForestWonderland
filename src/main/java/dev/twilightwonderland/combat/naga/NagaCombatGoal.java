package dev.twilightwonderland.combat.naga;

import twilightforest.entity.ai.goal.NagaMovementPattern;
import twilightforest.entity.boss.Naga;

/** Keeps TF's movementAI field and legacy callbacks valid while replacing its decisions. */
public final class NagaCombatGoal extends NagaMovementPattern {
    private Naga naga;
    public NagaCombatGoal(Naga naga) {
        super(naga);
        this.naga = naga;
    }
    private NagaCombat combat() { return ((NagaAccess) naga).twilightWonderland$combat(); }
    @Override public boolean canUse() {
        return naga != null && naga.isAlive() && (combat().busy() || combat().validTarget(naga.getTarget()));
    }
    @Override public boolean canContinueToUse() { return canUse(); }
    @Override public boolean requiresUpdateEveryTick() { return true; }
    @Override public void tick() { combat().tickDecision(); }
    @Override public void stop() {
        if (naga == null) return;
        // A captured mob can disable vanilla MOVE while riding. The body clock still owns the attack.
        if (combat().subterranean()) combat().stopMovement();
        else combat().cancel();
    }
    @Override public void doDaze() { if (naga != null) combat().stagger(); }
    @Override public void doCircle() { if (naga != null) combat().cancel(); }
    @Override public void forceCircle() { if (naga != null) combat().cancel(); }
    @Override public void doCrumblePlayer() { if (naga != null) combat().cancel(); }
    @Override public MovementState getState() {
        if (naga == null) return MovementState.CIRCLE;
        return combat().action() == NagaAction.STAGGER ? MovementState.DAZE
                : combat().action() == NagaAction.CHARGE ? MovementState.CHARGE : MovementState.CIRCLE;
    }
}
