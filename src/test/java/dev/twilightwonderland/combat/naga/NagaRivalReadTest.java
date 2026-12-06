package dev.twilightwonderland.combat.naga;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NagaRivalReadTest {
    @Test void onlyCleanFrontalRefusalsCreateAnExpiringRead() {
        var read = new NagaRivalRead();
        read.contact(NagaAction.BITE, NagaHit.Kind.GRAZE, NagaHit.Outcome.REFUSED, 1, false, 10);
        read.contact(NagaAction.BITE, NagaHit.Kind.STRIKE, NagaHit.Outcome.REFUSED, -1, false, 11);
        read.contact(NagaAction.BITE, NagaHit.Kind.STRIKE, NagaHit.Outcome.REFUSED, 1, true, 12);
        read.contact(NagaAction.BITE, NagaHit.Kind.STRIKE, NagaHit.Outcome.SHIELD, 1, false, 13);
        read.contact(NagaAction.BITE, NagaHit.Kind.STRIKE, NagaHit.Outcome.NO_LOSS, 1, false, 14);
        assertFalse(read.frontClosed(15));
        read.contact(NagaAction.AIR_HUNT, NagaHit.Kind.CAPTURE, NagaHit.Outcome.REFUSED, .8, false, 16);
        assertTrue(read.frontClosed(16));
        assertFalse(read.sustainedDefense(55));
        assertTrue(read.sustainedDefense(56));
        assertTrue(read.frontClosed(135));
        assertFalse(read.frontClosed(136));
    }

    @Test void aSideHitDoesNotForgetTheFrontButAFrontalHitDoes() {
        var read = new NagaRivalRead();
        read.contact(NagaAction.TAIL, NagaHit.Kind.STRIKE, NagaHit.Outcome.REFUSED, .9, false, 10);
        read.contact(NagaAction.BITE, NagaHit.Kind.STRIKE, NagaHit.Outcome.HIT, -.5, false, 55);
        assertTrue(read.frontClosed(55));
        assertFalse(read.canSweep(55));
        read.contact(NagaAction.BITE, NagaHit.Kind.STRIKE, NagaHit.Outcome.HIT, .6, false, 56);
        assertFalse(read.frontClosed(56));
        assertTrue(read.canSweep(56));
    }
}
