package dev.twilightwonderland.combat.naga;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.control.MoveControl;
import twilightforest.entity.boss.Naga;

/** Ground navigation steers the root. The body accepts or rejects that same step afterwards. */
public final class NagaMoveControl extends MoveControl {
    private final Naga naga;
    public NagaMoveControl(Naga naga) { super(naga); this.naga = naga; }
    @Override public void tick() {
        if (((NagaAccess) naga).twilightWonderland$combat().busy()) { stop(naga); return; }
        if (operation != Operation.MOVE_TO) { naga.setSpeed(0); naga.zza = 0; return; }
        operation = Operation.WAIT;
        double dx = wantedX - naga.getX(), dz = wantedZ - naga.getZ();
        if (dx * dx + dz * dz < .04) { naga.setSpeed(0); naga.zza = 0; return; }
        float wanted = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float yaw = naga.getYRot() + Mth.clamp(Mth.wrapDegrees(wanted - naga.getYRot()), -2.5F, 2.5F);
        naga.setYRot(yaw); naga.yBodyRot = naga.yHeadRot = yaw;
        naga.setSpeed((float) (.28 * speedModifier)); naga.zza = 1;
    }
    public static void stop(Naga naga) {
        if (naga.getMoveControl() instanceof NagaMoveControl control) control.operation = Operation.WAIT;
        naga.setSpeed(0); naga.xxa = naga.zza = 0; naga.setJumping(false);
        naga.setDeltaMovement(naga.getDeltaMovement().multiply(0, 1, 0));
    }
}
