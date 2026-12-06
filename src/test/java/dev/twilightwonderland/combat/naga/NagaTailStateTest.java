package dev.twilightwonderland.combat.naga;

import net.minecraft.world.Difficulty;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NagaTailStateTest {
    @Test void segmentDamageDoesNotAccumulateAcrossDifferentSections() {
        var tail = new NagaTailState();
        assertFalse(tail.hurt(7, 100, Difficulty.NORMAL));
        assertFalse(tail.hurt(8, 100, Difficulty.NORMAL));
        assertEquals(12, tail.count());
        assertTrue(tail.hurt(7, 100, Difficulty.NORMAL));
        assertEquals(7, tail.count());
        assertFalse(tail.hurt(8, 200, Difficulty.NORMAL), "Already detached tail must not take another hit");
    }
    @Test void rejectedDamageCannotSeverAndNeckCanBreakWithEnoughDamage() {
        var tail = new NagaTailState();
        for (int part : new int[]{-1, 12}) assertFalse(tail.hurt(part, 1000, Difficulty.EASY));
        for (float damage : new float[]{0, -1, Float.NaN, Float.POSITIVE_INFINITY})
            assertFalse(tail.hurt(10, damage, Difficulty.EASY));
        assertEquals(12, tail.count());
        assertTrue(tail.hurt(0, 120, Difficulty.EASY));
        assertEquals(0,tail.count());
    }
    @Test void damageAndCutSurviveRestoreWithoutRegrowing() {
        var tail = new NagaTailState();
        tail.hurt(6, 100, Difficulty.NORMAL);
        tail.hurt(10, 200, Difficulty.NORMAL);
        var loaded = new NagaTailState();
        loaded.restore(tail.count(), tail.damageSnapshot());
        assertEquals(10, loaded.count());
        assertTrue(loaded.hurt(6, 125, Difficulty.HARD), "Wear stays at half durability when difficulty changes");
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
    @Test void eachDifficultyHasItsOwnStructuralThreshold() {
        Difficulty[] levels = {Difficulty.EASY, Difficulty.NORMAL, Difficulty.HARD};
        int[] thresholds = {120, 200, 250};
        for(int i=0;i<levels.length;i++){
            var tail=new NagaTailState();
            assertEquals(thresholds[i],NagaTailState.threshold(levels[i]));
            for(int j=1;j<thresholds[i]/10;j++)assertFalse(tail.hurt(5,10,levels[i]));
            assertTrue(tail.hurt(5,10,levels[i]));
        }
    }
}
