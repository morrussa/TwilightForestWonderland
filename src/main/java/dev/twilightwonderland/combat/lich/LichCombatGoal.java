package dev.twilightwonderland.combat.lich;

import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

/** Drives {@link WonderlandLich}'s combat state machine inside vanilla Mob's goal pipeline. */
public final class LichCombatGoal extends Goal {
    private final WonderlandLich lich;

    public LichCombatGoal(WonderlandLich lich) {
        this.lich = lich;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        return lich.isAlive() && (lich.twilightWonderland$combat().busy() || lich.getTarget() != null);
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        // Combat ticks authoritatively in WonderlandLich.customServerAiStep() so transitions & clones stay deterministic.
    }
}
