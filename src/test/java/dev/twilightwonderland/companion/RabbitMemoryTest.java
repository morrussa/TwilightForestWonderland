package dev.twilightwonderland.companion;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RabbitMemoryTest {
    private final CompoundTag persistent = new CompoundTag();
    private final RabbitMemory memory = RabbitMemory.of(persistent);

    private static CompoundTag item(String name) {
        CompoundTag tag = new CompoundTag();
        tag.putString("Id", "minecraft:iron_sword");
        tag.putString("Name", name);
        return tag;
    }

    private static String key(Component text) {
        return ((TranslatableContents) text.getContents()).getKey();
    }

    private static void waitStored(RabbitMemory m, int ticks) {
        for (int i = 0; i < ticks; i += RabbitMemory.STEP) m.advance(true, false, false);
    }

    @Test
    void firstMeetingAndWeaponSurviveChangedSenCloneAndSecondEncounter() {
        var blade = item("March Hare");
        memory.meet(blade);
        blade.putString("Name", "Renamed");
        persistent.getCompound(TwilightWonderland.MOD_ID).putInt("sen", 0);
        CompoundTag clone = new CompoundTag();
        clone.put(TwilightWonderland.MOD_ID, persistent.getCompound(TwilightWonderland.MOD_ID).copy());
        RabbitMemory restored = RabbitMemory.of(clone);
        restored.meet(null);
        assertEquals("slain.early", restored.conversation(0));
        assertEquals(RabbitMemory.PREFIX + "point.slain", key(restored.line("point")));
        waitStored(restored, RabbitMemory.DAY - RabbitMemory.STEP);
        assertNull(restored.pending());
        waitStored(restored, RabbitMemory.STEP);
        assertEquals("weapon", restored.pending());
        var args = ((TranslatableContents) restored.line("weapon").getContents()).getArgs();
        assertEquals("March Hare", ((Component) args[0]).getString());
        restored.delivered("weapon");
        waitStored(restored, RabbitMemory.DAY);
        assertNull(restored.pending());
        assertNull(memory.pending(), "clone must not mutate the original");
    }

    @Test
    void oldSavesDoNotGuessAndGiftProgressionDoesNotTurnIntoGrudge() {
        assertNull(memory.conversation(3));
        assertEquals(RabbitMemory.PREFIX + "point", key(memory.line("point")));
        memory.meet(null);
        memory.meet(item("sword"));
        assertEquals("gift.early", memory.conversation(0));
        memory.talked("gift.early");
        assertNull(memory.conversation(1));
        waitStored(memory, 600);
        assertNull(memory.conversation(0));
        assertEquals("gift.middle", memory.conversation(2));
        assertEquals("gift.late", memory.conversation(3));
        assertEquals(RabbitMemory.PREFIX + "point.gift", key(memory.line("point")));
        waitStored(memory, RabbitMemory.DAY);
        assertNull(memory.pending());
    }

    @Test
    void pointingWaitsForContinuousQuietSurvivesMuteAndDoesNotStealAnOlderTimer() {
        assertTrue(RabbitMemory.silentDimension(ResourceLocation.tryParse("twilight_wonderland:morrow")));
        assertFalse(RabbitMemory.silentDimension(ResourceLocation.tryParse("other:morrow")));
        var signature = RabbitMemory.fingerprint("other:helmet", null);
        memory.wore(signature);
        memory.handDown(signature, item("Helmet"));
        for (int i = 0; i < 7; i++) assertNull(memory.listen(true));
        memory.observeCharcoal(true);
        assertNull(memory.listen(true));
        for (int i = 0; i < 100; i++) assertNull(memory.listen(false));
        RabbitMemory restored = RabbitMemory.of(persistent.copy());
        for (int i = 0; i < 7; i++) {
            restored.observeCharcoal(true);
            assertNull(restored.listen(true));
        }
        assertEquals("point", restored.listen(true));
        assertEquals("point", restored.listen(true), "failed delivery must be retryable");
        restored.delivered("point");
        restored.observeCharcoal(true);
        assertFalse(restored.pointing());
        assertNull(restored.pending());
        waitStored(restored, 600);
        assertEquals("armor", restored.pending());
    }

    @Test
    void extractionProbesDebounceAndCoverOnlyOnce() {
        for (int tick = 0; tick < 200; tick++) memory.refused(tick);
        assertFalse(memory.coverReady());
        memory.refused(200);
        assertTrue(memory.coverReady());
        assertTrue(RabbitMemory.isCoverLine(key(memory.line("cover"))));
        memory.delivered("cover");
        waitStored(memory, 600);
        memory.refused(900);
        assertFalse(memory.coverReady());
    }

    @Test
    void externalArmorIsReadOnlyAndOnlyRecognizedByItsWearer() {
        String id = "other:helmet";
        var tag = new CompoundTag();
        tag.putInt("Damage", 73);
        tag.putString("Enchantments", "other:ward");
        tag.put("display", item("Autumn"));
        tag.putString("other:private", "do not copy");
        var original = tag.copy();
        var signature = RabbitMemory.fingerprint(id, tag);
        memory.wore(signature);
        assertEquals(original, tag);
        assertFalse(persistent.toString().contains("do not copy"));
        var stranger = RabbitMemory.of(new CompoundTag());
        stranger.handDown(signature, item("Autumn"));
        assertNull(stranger.pending());
        RabbitMemory restored = RabbitMemory.of(persistent.copy());
        assertFalse(restored.recognizes(RabbitMemory.fingerprint("different:helmet", tag)));
        assertFalse(restored.recognizes(RabbitMemory.fingerprint(id, null)));
        var changed = tag.copy();
        changed.putInt("Damage", 0);
        assertFalse(restored.recognizes(RabbitMemory.fingerprint(id, changed)));
        changed = tag.copy();
        changed.putString("Enchantments", "other:fire");
        assertFalse(restored.recognizes(RabbitMemory.fingerprint(id, changed)));
        changed = tag.copy();
        changed.getCompound("display").putString("Name", "Spring");
        assertFalse(restored.recognizes(RabbitMemory.fingerprint(id, changed)));
        restored.handDown(RabbitMemory.fingerprint(id, tag.copy()), item("Autumn"));
        assertEquals("armor", restored.pending());
        assertFalse(restored.recognizes(signature));
        restored.delivered("armor");
        waitStored(restored, 600);
        restored.wore(signature);
        restored.handDown(signature, item("Autumn"));
        assertNull(restored.pending());
        assertEquals(original, tag);
    }

    @Test
    void recentArmorIsBoundedDeduplicatedAndRefreshesRecency() {
        var first = RabbitMemory.fingerprint("other:helmet0", null);
        var second = RabbitMemory.fingerprint("other:helmet1", null);
        for (int i = 0; i < RabbitMemory.ARMOR_HISTORY; i++) {
            memory.wore(RabbitMemory.fingerprint("other:helmet" + i, null));
        }
        for (int i = 0; i < 30; i++) memory.wore(first);
        assertTrue(memory.recognizes(second));
        memory.wore(RabbitMemory.fingerprint("other:extra", null));
        assertFalse(memory.recognizes(second));
        assertTrue(memory.recognizes(first));
    }

    @Test
    void reunionTakesPriorityOverRestButDoesNotDiscardIt() {
        waitStored(memory, RabbitMemory.ABSENCE - RabbitMemory.STEP);
        memory.advance(false, true, false);
        assertNull(memory.pending());
        waitStored(memory, RabbitMemory.ABSENCE);
        assertEquals("rest", memory.pending());
        memory.advance(false, true, false);
        assertEquals("reunion", memory.pending());
        memory.delivered("reunion");
        assertNull(memory.pending());
        for (int i = 0; i < 100; i++) memory.advance(false, true, false);
        assertEquals("rest", memory.pending());
        memory.delivered("rest");
        waitStored(memory, RabbitMemory.ABSENCE);
        memory.advance(false, true, false);
        assertNull(memory.pending());
    }

    @Test
    void onlyDistinctPhaseRevivesCountAndOnlyAfterRecovery() {
        for (int i = 0; i < 4; i++) {
            memory.observeRewind(true, false);
            memory.observeRewind(false, false);
        }
        for (int i = 0; i < 3; i++) {
            assertNull(memory.pending());
            for (int j = 0; j < 40; j++) memory.observeRewind(true, true);
            assertNull(RabbitMemory.of(persistent.copy()).pending());
            memory.observeRewind(false, false);
        }
        assertEquals("rescue", memory.pending());
        memory.delivered("rescue");
        waitStored(memory, 600);
        assertNull(memory.pending());
    }

    @Test
    void redosingPreservesUnfinishedSentenceAndRestRestartsAfterSuppression() {
        waitStored(memory, RabbitMemory.RESTED - RabbitMemory.STEP);
        memory.dose(false);
        assertNull(memory.pending());
        assertTrue(memory.canInterrupt());
        memory.dose(true);
        memory.dose(false);
        assertFalse(memory.canInterrupt());
        for (int i = 0; i < 100; i++) {
            memory.advance(true, false, true);
            assertNull(memory.listen(false));
        }
        assertEquals("finish", memory.pending());
        memory.delivered("finish");
        waitStored(memory, RabbitMemory.RESTED - RabbitMemory.STEP);
        assertNull(memory.pending());
        waitStored(memory, RabbitMemory.STEP);
        assertEquals("rest", memory.pending());
        memory.delivered("rest");
        waitStored(memory, 600);
        assertFalse(memory.canInterrupt());
        assertNull(memory.pending());
    }
}
