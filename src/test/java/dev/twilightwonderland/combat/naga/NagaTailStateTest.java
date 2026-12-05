package dev.twilightwonderland.combat.naga;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NagaTailStateTest {
    @Test void segmentDamageDoesNotAccumulateAcrossDifferentSections() {
        var tail = new NagaTailState();
        assertFalse(tail.hurt(7, 75, 120));
        assertFalse(tail.hurt(8, 75, 120));
        assertEquals(12, tail.count());
        assertTrue(tail.hurt(7, 75, 120));
        assertEquals(7, tail.count());
        assertFalse(tail.hurt(8, 50, 120), "Already detached tail must not take another hit");
    }
    @Test void rejectedDamageCannotSeverAndNeckCanBreakWithEnoughDamage() {
        var tail = new NagaTailState();
        for (int part : new int[]{-1, 12}) assertFalse(tail.hurt(part, 1000, 120));
        for (float damage : new float[]{0, -1, Float.NaN, Float.POSITIVE_INFINITY})
            assertFalse(tail.hurt(10, damage, 120));
        assertEquals(12, tail.count());
        assertTrue(tail.hurt(0,150,120));
        assertEquals(0,tail.count());
    }
    @Test void damageAndCutSurviveRestoreWithoutRegrowing() {
        var tail = new NagaTailState();
        tail.hurt(6, 65, 120);
        tail.hurt(10, 150, 120);
        var loaded = new NagaTailState();
        loaded.restore(tail.count(), tail.damageSnapshot());
        assertEquals(10, loaded.count());
        assertTrue(loaded.hurt(6, 85, 120));
        assertEquals(6, loaded.count());
    }
    @Test void corruptSavedValuesAreBounded() {
        var tail = new NagaTailState();
        tail.restore(-50, new float[]{Float.NaN, Float.POSITIVE_INFINITY, -2, 3});
        assertEquals(0, tail.count());
        assertEquals(0, tail.damage(0));
        assertEquals(0, tail.damage(1));
        assertEquals(0, tail.damage(2));
        assertEquals(1, tail.damage(3));
    }
    @Test void singleSectionRequiresSustainedHighDamage(){
        var tail=new NagaTailState();
        assertEquals(150,NagaTailState.threshold(120));
        for(int i=0;i<14;i++)assertFalse(tail.hurt(5,10,120));
        assertTrue(tail.hurt(5,10,120));
    }
}
