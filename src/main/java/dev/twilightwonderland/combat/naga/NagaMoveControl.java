package dev.twilightwonderland.combat.naga;

import net.minecraft.world.entity.ai.control.MoveControl;
import twilightforest.entity.boss.Naga;

/** The combat controller owns source motion and crawling; vanilla navigation cannot slide either. */
public final class NagaMoveControl extends MoveControl {
    private final Naga naga;
    public NagaMoveControl(Naga naga) { super(naga); this.naga = naga; }
    @Override public void tick() { stop(naga); }
    public static void stop(Naga naga) {
        if (naga.getMoveControl() instanceof NagaMoveControl control) control.operation = Operation.WAIT;
        naga.setSpeed(0); naga.xxa = naga.zza = 0; naga.setJumping(false);
        naga.setDeltaMovement(naga.getDeltaMovement().multiply(0,1,0));
    }
}
