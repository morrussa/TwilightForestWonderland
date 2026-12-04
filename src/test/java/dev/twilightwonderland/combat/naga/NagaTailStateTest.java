package dev.twilightwonderland.combat.naga;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NagaTailStateTest {
    @Test void segmentDamageDoesNotAccumulateAcrossDifferentSections() {
        var tail = new NagaTailState();
        assertFalse(tail.hurt(7, 6, 120));
        assertFalse(tail.hurt(8, 6, 120));
        assertEquals(12, tail.count());
        assertTrue(tail.hurt(7, 6, 120));
        assertEquals(7, tail.count());
        assertFalse(tail.hurt(8, 50, 120), "Already detached tail must not take another hit");
    }
    @Test void protectedNeckAndRejectedDamageCannotSever() {
        var tail = new NagaTailState();
        for (int part : new int[]{-1, 0, 1, 12}) assertFalse(tail.hurt(part, 1000, 120));
        for (float damage : new float[]{0, -1, Float.NaN, Float.POSITIVE_INFINITY})
            assertFalse(tail.hurt(10, damage, 120));
        assertEquals(12, tail.count());
    }
    @Test void damageAndCutSurviveRestoreWithoutRegrowing() {
        var tail = new NagaTailState();
        tail.hurt(6, 5, 120);
        tail.hurt(10, 12, 120);
        var loaded = new NagaTailState();
        loaded.restore(tail.count(), tail.damageSnapshot());
        assertEquals(10, loaded.count());
        assertTrue(loaded.hurt(6, 7, 120));
        assertEquals(6, loaded.count());
    }
    @Test void corruptSavedValuesAreBounded() {
        var tail = new NagaTailState();
        tail.restore(-50, new float[]{Float.NaN, Float.POSITIVE_INFINITY, -2, 3});
        assertEquals(2, tail.count());
        assertEquals(0, tail.damage(0));
        assertEquals(0, tail.damage(1));
        assertEquals(0, tail.damage(2));
        assertEquals(1, tail.damage(3));
    }
}
