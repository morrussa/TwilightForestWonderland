package dev.twilightwonderland.companion;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.twilightwonderland.messenger.MessengerResources;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class CompanionSystemTest {
    @Test
    void packagedModelsAndPublicAnimationsAreComplete() throws Exception {
        assertTrue(MessengerResources.packaged(), "Both maiden and beast geo/png/animation resources must be packaged");

        try (var reader = new InputStreamReader(Objects.requireNonNull(
                CompanionSystemTest.class.getResourceAsStream(
                        "/assets/twilight_wonderland/animations/rabbit_messenger_maiden.animation.json")),
                StandardCharsets.UTF_8)) {
            JsonObject animRoot = JsonParser.parseReader(reader).getAsJsonObject();
            JsonObject anims = animRoot.getAsJsonObject("animations");
            for (String clip : List.of("idle", "walk", "run", "sit", "talk", "attack", "hurt", "vanish", "blink")) {
                assertTrue(anims.has("animation.rabbit_messenger." + clip), "Missing clip: " + clip);
            }
        }
    }

    @Test
    void taskRegistryCyclesDeterministicallyAndSupportsCustomTasks() {
        assertEquals(CompanionTasks.IDLE_ID, CompanionTasks.byId(null).id());
        assertEquals(CompanionTasks.GUARD_ID, CompanionTasks.next(CompanionTasks.IDLE_ID).id());
        assertEquals(CompanionTasks.GUIDE_ID, CompanionTasks.next(CompanionTasks.GUARD_ID).id());
        assertEquals(CompanionTasks.STAY_ID, CompanionTasks.next(CompanionTasks.GUIDE_ID).id());
        assertTrue(CompanionTasks.STAY.seated());
        assertFalse(CompanionTasks.STAY.followsOwner());
        assertTrue(CompanionTasks.GUARD.followsOwner());
    }

    @Test
    void zeroHourRewindAndIsolationWarningMemoryBehaveBoundedly() {
        CompanionRecord record = new CompanionRecord();
        record.setManifested(true);
        record.setHealth(38.0F);
        record.triggerRewind(25);
        assertFalse(record.manifested());
        assertTrue(record.rewinding());
        for (int i = 0; i < 24; i++) {
            assertFalse(record.tickRewind());
        }
        assertTrue(record.tickRewind());
        assertFalse(record.rewinding());
        assertTrue(record.health() >= CompanionRecord.MAX_HEALTH * 0.6F);

        // Isolation region warning fires once on fork entry, and escalates once if resetPending flips true
        assertTrue(record.shouldWarnIsolation(42L, false));
        assertFalse(record.shouldWarnIsolation(42L, false));
        assertTrue(record.shouldWarnIsolation(42L, true));
        assertFalse(record.shouldWarnIsolation(42L, true));
        assertTrue(record.shouldWarnIsolation(99L, false));
    }
}
