package dev.twilightwonderland.bond;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for unified NPC affinity records, tier thresholds, reward bitmasks, cooldowns, and NBT persistence.
 */
class NpcBondRecordTest {

    @Test
    void bondClampsAndMapsExactlyToFourTiers() {
        NpcBondRecord rec = new NpcBondRecord();
        assertEquals(0, rec.bond());
        assertEquals(0, rec.level());

        rec.setBond(-25);
        assertEquals(0, rec.bond());
        assertEquals(0, rec.level());

        rec.setBond(NpcBondRecord.LV1 - 1);
        assertEquals(0, rec.level());
        rec.setBond(NpcBondRecord.LV1);
        assertEquals(1, rec.level());

        rec.setBond(NpcBondRecord.LV2 - 1);
        assertEquals(1, rec.level());
        rec.setBond(NpcBondRecord.LV2);
        assertEquals(2, rec.level());

        rec.setBond(NpcBondRecord.LV3 - 1);
        assertEquals(2, rec.level());
        rec.setBond(NpcBondRecord.LV3);
        assertEquals(3, rec.level());

        rec.addBond(999);
        assertEquals(NpcBondRecord.MAX_BOND, rec.bond());
        assertEquals(3, rec.level());
    }

    @Test
    void rewardBitsAreIdempotentAndIndependent() {
        NpcBondRecord rec = new NpcBondRecord();
        assertFalse(rec.hasRewardBit(NpcBondRecord.BIT_INTRO_GIFT));
        assertTrue(rec.claimRewardBit(NpcBondRecord.BIT_INTRO_GIFT));
        assertFalse(rec.claimRewardBit(NpcBondRecord.BIT_INTRO_GIFT));
        assertTrue(rec.hasRewardBit(NpcBondRecord.BIT_INTRO_GIFT));
        assertFalse(rec.hasRewardBit(NpcBondRecord.BIT_LV2_KEEPSAKE));

        assertTrue(rec.claimRewardBit(NpcBondRecord.BIT_LV2_KEEPSAKE));
        assertTrue(rec.hasRewardBit(NpcBondRecord.BIT_INTRO_GIFT));
        assertTrue(rec.hasRewardBit(NpcBondRecord.BIT_LV2_KEEPSAKE));
    }

    @Test
    void giftComfortAndBlessingCooldownsTrackAccurately() {
        NpcBondRecord rec = new NpcBondRecord();
        assertTrue(rec.canGift(1000L, 600L));
        rec.recordGift(1000L, 8);
        assertTrue(rec.met());
        assertEquals(8, rec.bond());
        assertEquals(1, rec.giftsGiven());
        assertFalse(rec.canGift(1200L, 600L));
        assertEquals(400L, rec.remainingGiftTicks(1200L, 600L));
        assertTrue(rec.canGift(1600L, 600L));

        assertTrue(rec.canComfort(2000L, 900L));
        rec.recordComfort(2000L, 6);
        assertEquals(14, rec.bond());
        assertFalse(rec.canComfort(2500L, 900L));
        assertTrue(rec.canComfort(2900L, 900L));

        assertTrue(rec.canBlessing(3000L, 4800L));
        rec.recordBlessing(3000L);
        assertFalse(rec.canBlessing(5000L, 4800L));
        assertEquals(2800L, rec.remainingBlessingTicks(5000L, 4800L));
        assertTrue(rec.canBlessing(7800L, 4800L));
    }

    @Test
    void nbtRoundTripPreservesAllFieldsAndResetClearsCleanly() {
        NpcBondRecord original = new NpcBondRecord();
        original.setBond(52);
        original.markMet();
        original.claimRewardBit(NpcBondRecord.BIT_INTRO_GIFT);
        original.claimRewardBit(NpcBondRecord.BIT_LV2_KEEPSAKE);
        original.recordConversation();
        original.recordGift(4200L, 5);
        original.recordComfort(4300L, 3);
        original.recordBlessing(4400L);

        CompoundTag saved = original.save();
        NpcBondRecord loaded = NpcBondRecord.load(saved);

        assertEquals(original.bond(), loaded.bond());
        assertEquals(original.level(), loaded.level());
        assertEquals(original.met(), loaded.met());
        assertEquals(original.rewardMask(), loaded.rewardMask());
        assertEquals(original.giftsGiven(), loaded.giftsGiven());
        assertEquals(original.conversations(), loaded.conversations());
        assertEquals(original.remainingGiftTicks(4500L, 600L), loaded.remainingGiftTicks(4500L, 600L));
        assertEquals(original.remainingComfortTicks(4500L, 900L), loaded.remainingComfortTicks(4500L, 900L));
        assertEquals(original.remainingBlessingTicks(4500L, 4800L), loaded.remainingBlessingTicks(4500L, 4800L));

        loaded.reset();
        assertEquals(0, loaded.bond());
        assertFalse(loaded.met());
        assertEquals(0, loaded.rewardMask());
        assertEquals(0, loaded.giftsGiven());
        assertEquals(0, loaded.conversations());
        assertTrue(loaded.canGift(0L, 600L));
    }

    @Test
    void wonderlandNpcIdsRoundTripCaseInsensitively() {
        for (WonderlandNpc npc : WonderlandNpc.values()) {
            assertSame(npc, WonderlandNpc.byId(npc.id()));
            assertSame(npc, WonderlandNpc.byId(npc.id().toUpperCase()));
            assertFalse(npc.translationKey().isBlank());
        }
        assertNull(WonderlandNpc.byId("nonexistent_npc"));
    }
}
