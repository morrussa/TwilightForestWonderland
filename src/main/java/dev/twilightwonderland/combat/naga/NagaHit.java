package dev.twilightwonderland.combat.naga;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

public record NagaHit(Kind kind, LivingEntity victim, DamageSource source, float requested, Outcome outcome,
                      boolean accepted, float healthLost, float absorptionLost) {
    public enum Kind { STRIKE, GRAZE, SCALE, CAPTURE, HOLD, ESCAPE, SLAM, ROAR }
    public enum Outcome { SHIELD, REFUSED, NO_LOSS, HIT }

    public boolean landed() { return outcome == Outcome.HIT; }

    static NagaHit shield(Kind kind, LivingEntity victim, DamageSource source, float amount) {
        return new NagaHit(kind, victim, source, amount, Outcome.SHIELD, false, 0, 0);
    }

    static NagaHit hurt(Kind kind, LivingEntity victim, DamageSource source, float amount) {
        float health = victim.getHealth(), absorption = victim.getAbsorptionAmount();
        boolean accepted = victim.hurt(source, amount);
        float healthLost = Math.max(0, health - victim.getHealth());
        float absorptionLost = Math.max(0, absorption - victim.getAbsorptionAmount());
        Outcome outcome = healthLost > 0 || absorptionLost > 0 ? Outcome.HIT : accepted ? Outcome.NO_LOSS : Outcome.REFUSED;
        return new NagaHit(kind, victim, source, amount, outcome, accepted, healthLost, absorptionLost);
    }
}
