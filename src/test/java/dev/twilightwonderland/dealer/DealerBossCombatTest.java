package dev.twilightwonderland.dealer;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class DealerBossCombatTest {

    @Test
    void cylinderLoadsExactLiveCountsPerPhaseAndTracksSpentMask() {
        for (int seed = 0; seed < 128; seed++) {
            var cyl = new DealerBossCombat.Cylinder(new Random(seed));
            assertEquals(6, cyl.remaining());
            assertEquals(3, cyl.liveRemaining());
            assertEquals(0, cyl.spentMask());

            int drawnLive = 0;
            for (int i = 0; i < 6; i++) {
                if (cyl.draw()) drawnLive++;
                assertEquals(5 - i, cyl.remaining());
                assertEquals((1 << (i + 1)) - 1, cyl.spentMask());
            }
            assertEquals(3, drawnLive);
            assertTrue(cyl.isEmpty());
            assertThrows(IllegalStateException.class, cyl::draw);

            cyl.reload(2);
            assertEquals(6, cyl.remaining());
            assertEquals(4, cyl.liveRemaining());
            int p2Live = 0;
            while (!cyl.isEmpty()) if (cyl.draw()) p2Live++;
            assertEquals(4, p2Live);
        }
    }

    @Test
    void effectiveDamageRespectsSoftCapsStaggerMultiplierAndPhaseShield() {
        assertEquals(12.0F, DealerBossCombat.computeEffectiveDamage(12.0F, DealerBossAction.IDLE, false, false), 0.001F);
        assertEquals(DealerBossCombat.NORMAL_HIT_CAP,
                DealerBossCombat.computeEffectiveDamage(80.0F, DealerBossAction.IDLE, false, false), 0.001F);
        assertEquals(21.0F,
                DealerBossCombat.computeEffectiveDamage(14.0F, DealerBossAction.STAGGER, false, false), 0.001F);
        assertEquals(DealerBossCombat.PUNISH_HIT_CAP,
                DealerBossCombat.computeEffectiveDamage(60.0F, DealerBossAction.STAGGER, false, false), 0.001F);
        assertEquals(3.0F,
                DealerBossCombat.computeEffectiveDamage(20.0F, DealerBossAction.PHASE_SHIFT, false, false), 0.001F);
        assertEquals(DealerBossCombat.TRUMP_CARD_RESONANCE_DAMAGE,
                DealerBossCombat.computeEffectiveDamage(10.0F, DealerBossAction.IDLE, false, true), 0.001F);
        assertEquals(500.0F,
                DealerBossCombat.computeEffectiveDamage(500.0F, DealerBossAction.PHASE_SHIFT, true, false), 0.001F);
    }

    @Test
    void phase2ReloadAndWagerCounterplayRulesTriggerAtExactThresholds() {
        assertFalse(DealerBossCombat.shouldEnterPhase2(1, 0.51F));
        assertTrue(DealerBossCombat.shouldEnterPhase2(1, 0.50F));
        assertFalse(DealerBossCombat.shouldEnterPhase2(2, 0.20F));

        assertFalse(DealerBossCombat.shouldInterruptReload(DealerBossAction.RELOAD, 19.5F));
        assertTrue(DealerBossCombat.shouldInterruptReload(DealerBossAction.RELOAD, 20.0F));
        assertFalse(DealerBossCombat.shouldInterruptReload(DealerBossAction.IDLE, 50.0F));

        assertTrue(DealerBossCombat.shouldInterruptWager(DealerBossAction.DEVILS_WAGER, 30, 24.0F));
        assertFalse(DealerBossCombat.shouldInterruptWager(DealerBossAction.DEVILS_WAGER, 30, 23.5F));
        assertFalse(DealerBossCombat.shouldInterruptWager(DealerBossAction.DEVILS_WAGER, 44, 50.0F));

        assertTrue(DealerBossCombat.isBlankFollowupEligible(false, DealerBossAction.REVOLVER_DRAW));
        assertFalse(DealerBossCombat.isBlankFollowupEligible(true, DealerBossAction.REVOLVER_DRAW));
        assertFalse(DealerBossCombat.isBlankFollowupEligible(false, DealerBossAction.FAN_HAMMER));
    }
}
