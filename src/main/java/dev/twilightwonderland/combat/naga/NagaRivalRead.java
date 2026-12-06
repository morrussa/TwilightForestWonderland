package dev.twilightwonderland.combat.naga;

/** A short-lived read of native frontal defense, not a shield or an immunity check. */
final class NagaRivalRead {
    private long frontClosedAt, frontClosedUntil, sweepRetryAt;

    void reset() { frontClosedAt = frontClosedUntil = sweepRetryAt = 0; }
    boolean frontClosed(long now) { return now < frontClosedUntil; }
    boolean canSweep(long now) { return now >= sweepRetryAt; }
    boolean sustainedDefense(long now) { return frontClosed(now) && now - frontClosedAt >= 40; }

    void contact(NagaAction action, NagaHit.Kind kind, NagaHit.Outcome outcome, double bearing,
                 boolean mayBeDamageCooldown, long now) {
        if (kind != NagaHit.Kind.STRIKE && kind != NagaHit.Kind.CAPTURE && kind != NagaHit.Kind.SLAM) return;
        if (bearing <= .2) return;
        if (outcome == NagaHit.Outcome.HIT) reset();
        else if (outcome == NagaHit.Outcome.REFUSED && !mayBeDamageCooldown) {
            if (!frontClosed(now)) frontClosedAt = now;
            frontClosedUntil = now + 120;
            if (action == NagaAction.TAIL && kind == NagaHit.Kind.STRIKE) sweepRetryAt = now + 180;
        }
    }
}
