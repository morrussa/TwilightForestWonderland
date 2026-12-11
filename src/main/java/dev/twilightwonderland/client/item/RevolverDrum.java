package dev.twilightwonderland.client.item;

import dev.twilightwonderland.combat.revolver.RevolverItem;
import net.minecraft.util.Mth;

/** Rest orientation comes from the gun, so holstering and reload slot renumbering cannot rewind the mesh. */
record RevolverDrum(int step, float degrees) {
    static final RevolverDrum REST = new RevolverDrum(0, 0);
    private static final float STEP = 360.0F / RevolverItem.CAPACITY;
    private static final float START = 0.75F;
    private static final float TRAVEL = 4.0F;

    static RevolverDrum sample(int shots, float age) {
        int step = Math.floorMod(shots, RevolverItem.CAPACITY);
        if (!(age >= 0.0F && age < START + TRAVEL)) return new RevolverDrum(step, step * STEP);
        // Let the muzzle lift first, then snap the heavy drum firmly into its next detent.
        float t = Mth.clamp((age - START) / TRAVEL, 0.0F, 1.0F);
        float turn = t * t * t * (t * (t * 6.0F - 15.0F) + 10.0F);
        return new RevolverDrum(step, (step - 1 + turn) * STEP);
    }

    RevolverReloadMotion.Point socket(int slot, int first) {
        // Both counters advance on a shot: a surviving round stays in the same mesh-local well.
        return RevolverReloadMotion.socket(slot, first - step);
    }
}
