package dev.twilightwonderland.combat.revolver;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static dev.twilightwonderland.combat.revolver.Cartridge.BLANK;
import static dev.twilightwonderland.combat.revolver.Cartridge.SCATTER;
import static dev.twilightwonderland.combat.revolver.Cartridge.STANDARD;
import static dev.twilightwonderland.combat.revolver.Cartridge.TRACER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CylinderDataTest {
    private static final int CAPACITY = RevolverItem.CAPACITY;

    @Test
    void legacyChambersDecodeAsStandardWithoutRewritingTheTag() {
        CompoundTag tag = legacy(3, -2);
        CompoundTag before = tag.copy();

        CylinderData cylinder = CylinderData.read(tag, CAPACITY);
        assertEquals(4, cylinder.index());
        assertEquals(3, cylinder.loaded());
        assertEquals(STANDARD, cylinder.chamber(4));
        assertEquals(STANDARD, cylinder.chamber(5));
        assertEquals(STANDARD, cylinder.chamber(0));
        assertNull(cylinder.chamber(1));
        assertNull(cylinder.chamber(-1));
        assertNull(cylinder.chamber(CAPACITY));
        assertEquals(STANDARD, CylinderData.selected(tag));
        assertEquals(before, tag);

        assertEquals(0, CylinderData.read(null, CAPACITY).loaded());
        assertEquals(0, CylinderData.read(legacy(-1, 2), CAPACITY).loaded());
        assertEquals(CAPACITY, CylinderData.read(legacy(9, 4), CAPACITY).loaded());
    }

    @Test
    void interruptionKeepsTheSeatedRoundAtTheWorkingSlotAndFinishRotatesInFiringOrder() {
        CompoundTag tag = legacy(2, 4);
        CylinderData cylinder = CylinderData.read(tag, CAPACITY);
        assertTrue(cylinder.seat(TRACER));
        assertEquals(TRACER, cylinder.chamber(0)); // (4 + 2 + 0) % 6
        cylinder.write(tag);

        // A stopped reload has written only the first seat and has not moved the index.
        cylinder = CylinderData.read(tag, CAPACITY);
        assertEquals(4, cylinder.index());
        assertEquals(3, cylinder.loaded());
        assertNull(cylinder.chamber(1));
        assertTrue(cylinder.seat(SCATTER));
        assertTrue(cylinder.seat(BLANK));
        assertEquals(SCATTER, cylinder.chamber(1));
        assertEquals(BLANK, cylinder.chamber(2));
        assertNull(cylinder.chamber(3));

        cylinder.resetIndex();
        cylinder.write(tag);
        assertFalse(tag.contains("Chambers"));
        cylinder = CylinderData.read(tag, CAPACITY);
        assertEquals(0, cylinder.index());
        assertNull(cylinder.chamber(5));
        for (Cartridge cartridge : new Cartridge[]{STANDARD, STANDARD, TRACER, SCATTER, BLANK}) {
            int slot = cylinder.index();
            assertEquals(cartridge, cylinder.takeNext());
            assertNull(cylinder.chamber(slot));
        }
        assertEquals(0, cylinder.loaded());
        assertNull(cylinder.takeNext());
        assertEquals(5, cylinder.index());
    }

    @Test
    void selectionDoesNotReplaceTheCurrentChamberAndSurvivesCylinderWrites() {
        CompoundTag tag = legacy(1, 5);
        tag.putString("Unrelated", "retain me");
        CylinderData.select(tag, BLANK);
        CompoundTag visibleBefore = tag.copy();
        CylinderData.stripDynamicTags(visibleBefore);
        CylinderData cylinder = CylinderData.read(tag, CAPACITY);
        assertEquals(STANDARD, cylinder.takeNext());
        assertEquals(0, cylinder.index());
        for (int i = 0; i < CAPACITY; i++) assertTrue(cylinder.seat(SCATTER));
        assertFalse(cylinder.seat(TRACER));
        cylinder.write(tag);

        assertEquals(BLANK, CylinderData.selected(tag));
        assertEquals(SCATTER, CylinderData.read(tag, CAPACITY).chamber(0));
        CompoundTag visible = tag.copy();
        CylinderData.stripDynamicTags(visible);
        assertEquals(visibleBefore, visible);
        assertEquals("retain me", visible.getString("Unrelated"));
        assertEquals(1, visible.getAllKeys().size());
    }

    @Test
    void cartridgeMetadataAndShotPatternsAreAvailableWithoutTheItemRegistry() {
        assertEquals("standard", STANDARD.id());
        assertEquals("tracer", TRACER.id());
        assertEquals("scatter", SCATTER.id());
        assertEquals("blank", BLANK.id());
        for (Cartridge cartridge : Cartridge.values()) {
            assertEquals(255, cartridge.color() >>> 24);
            assertEquals(cartridge, Cartridge.fromId(cartridge.id()));
            assertEquals(cartridge, Cartridge.fromCode(cartridge.code()));
        }

        var tuning = new FirearmProfile.Tuning(7.0F, 32.0D, 14, 1.0F);
        var standard = tuning.pattern(STANDARD);
        assertEquals(standard, tuning.pattern(TRACER));
        assertEquals(tuning.damage(), standard.damageForHits(1));
        assertEquals(tuning.range(), standard.range());
        var scatter = tuning.pattern(SCATTER);
        assertTrue(scatter.range() < standard.range());
        assertTrue(scatter.samples() > 1);
        assertTrue(scatter.additionalSpread() > standard.additionalSpread());
        assertEquals(scatter.damage(), scatter.damageForHits(scatter.samples()));
        assertTrue(scatter.damageForHits(2) > scatter.damageForHits(1));
        assertEquals(0, tuning.pattern(BLANK).samples());
        assertEquals(0.0F, tuning.pattern(BLANK).damageForHits(0));
    }

    private static CompoundTag legacy(int count, int index) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Chambers", count);
        tag.putInt("CylinderIndex", index);
        return tag;
    }
}
