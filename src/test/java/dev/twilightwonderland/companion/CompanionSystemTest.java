package dev.twilightwonderland.companion;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.twilightwonderland.messenger.MessengerResources;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class CompanionSystemTest {
    @Test
    void packagedModelsAnimationsAndFutureRabbitAssetsAreComplete() throws Exception {
        assertTrue(MessengerResources.packaged(), "Both maiden and beast geo/png/animation resources must be packaged");
        assertNotNull(CompanionSystemTest.class.getResource(
                "/assets/twilight_wonderland/textures/item/rabbit_charm_future.png"));
        assertNotNull(CompanionSystemTest.class.getResource(
                "/assets/twilight_wonderland/textures/item/rabbit_charm_future.png.mcmeta"));
        assertNotNull(CompanionSystemTest.class.getResource(
                "/assets/twilight_wonderland/models/item/rabbit_charm_future.json"));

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
    void taskRegistryCyclesDeterministically() {
        assertEquals(CompanionTasks.IDLE_ID, CompanionTasks.byId(null).id());
        assertEquals(CompanionTasks.GUARD_ID, CompanionTasks.next(CompanionTasks.IDLE_ID).id());
        assertEquals(CompanionTasks.GUIDE_ID, CompanionTasks.next(CompanionTasks.GUARD_ID).id());
        assertEquals(CompanionTasks.STAY_ID, CompanionTasks.next(CompanionTasks.GUIDE_ID).id());
        assertTrue(CompanionTasks.STAY.seated());
        assertFalse(CompanionTasks.STAY.followsOwner());
    }

    @Test
    void sevenCursesDamageAndHealReversalMathAndFutureSealStateMachine() {
        // Unreversed curses: +25% incoming damage, -35% healing
        assertEquals(12.5F, SevenCursesWatch.adjustIncomingDamage(10.0F, 0), 1e-4F);
        assertEquals(6.5F, SevenCursesWatch.adjustHealing(10.0F, 0), 1e-4F);

        // Reversed blessings (Ur-Ghast & Glacier bits unlocked): -20% incoming damage, +50% healing
        int reversedMask = SevenCursesWatch.Stage.UR_GHAST.bit() | SevenCursesWatch.Stage.GLACIER.bit();
        assertEquals(8.0F, SevenCursesWatch.adjustIncomingDamage(10.0F, reversedMask), 1e-4F);
        assertEquals(15.0F, SevenCursesWatch.adjustHealing(10.0F, reversedMask), 1e-4F);

        // Future Rabbit 10-minute mutation & post-recovery seal dialogue state machine
        CompanionRecord record = new CompanionRecord();
        assertFalse(record.futureIncidentSeen());
        assertFalse(record.shouldOfferFutureDialogue());

        record.triggerRewind(12000);
        assertTrue(record.rewinding());
        assertEquals(12000, record.rewindTicks());
        assertTrue(record.futureIncidentSeen());
        assertTrue(record.shouldOfferFutureDialogue());

        record.setFutureLeakSealed(true);
        assertTrue(record.futureLeakSealed());
        assertFalse(record.shouldOfferFutureDialogue());
    }
}
