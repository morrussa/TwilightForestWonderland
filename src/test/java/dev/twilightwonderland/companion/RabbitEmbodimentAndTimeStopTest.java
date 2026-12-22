package dev.twilightwonderland.companion;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.twilightwonderland.client.companion.RabbitHugTimeline;
import dev.twilightwonderland.timestop.TimeStopSphere;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RabbitEmbodimentAndTimeStopTest {

    @Test
    void slainMessengerCannotRewindOrRebindEvenWithStaleVesselData() {
        var record = new CompanionRecord();
        record.setBond(100);
        assertTrue(record.unlockPocketWatchLanding(15));
        assertTrue(record.claimMorrowKeyGrant());
        record.triggerRewind(120);
        record.markWhiteRabbitSlain();
        var saved = record.save();
        saved.putBoolean("Manifested", true);
        saved.putBoolean("EmbodiedAsRabbit", true);
        saved.putInt("RewindTicks", 1);
        saved.putBoolean("TeleportWatchGranted", true);
        var restored = CompanionRecord.load(saved);
        restored.clearRewind();
        restored.triggerRewind(20);
        restored.setManifested(true);
        restored.setEmbodiedAsRabbit(true);
        restored.setHealth(40);
        restored.addBond(100);
        restored.resetPastRabbitState();
        assertTrue(restored.whiteRabbitSlain());
        assertFalse(restored.manifested() || restored.embodiedAsRabbit() || restored.rewinding());
        assertEquals(0, restored.health());
        assertEquals(0, restored.bond());
        assertFalse(restored.hasUnlockedPocketWatch(0));
        assertFalse(restored.morrowKeyGranted() || restored.claimMorrowKeyGrant());
        assertFalse(restored.claimCommandWatchGrant());
        assertFalse(restored.pastRabbitSlain());
    }

    @Test
    void companionRecordPersistsEmbodiedAsRabbitFlag() {
        CompanionRecord rec = new CompanionRecord();
        assertFalse(rec.embodiedAsRabbit());

        rec.setEmbodiedAsRabbit(true);
        CompoundTag saved = rec.save();
        CompanionRecord loaded = CompanionRecord.load(saved);
        assertTrue(loaded.embodiedAsRabbit());

        loaded.setEmbodiedAsRabbit(false);
        assertFalse(CompanionRecord.load(loaded.save()).embodiedAsRabbit());
    }

    @Test
    void rewindOwnsTheVesselEvenInLegacyConflictingSaves() {
        var record = new CompanionRecord();
        record.setEmbodiedAsRabbit(true);
        record.triggerRewind(120);
        assertFalse(record.embodiedAsRabbit());
        record.setEmbodiedAsRabbit(true);
        assertFalse(record.embodiedAsRabbit());
        var legacy = record.save();
        legacy.putBoolean("Manifested", true);
        legacy.putBoolean("EmbodiedAsRabbit", true);
        var restored = CompanionRecord.load(legacy);
        assertEquals(120, restored.rewindTicks());
        assertFalse(restored.manifested());
        assertFalse(restored.embodiedAsRabbit());
        restored.clearRewind();
        assertFalse(restored.embodiedAsRabbit());
        restored.setManifested(true);
        restored.setEmbodiedAsRabbit(true);
        assertTrue(restored.embodiedAsRabbit());
        assertFalse(restored.manifested());
    }

    @Test
    void hugTimelineAdvancesThroughEmbraceStumbleAndSilentRealization() {
        RabbitHugTimeline.Pose start = RabbitHugTimeline.sample(0.0F, false);
        assertEquals(0.0F, start.forwardProgress(), 1e-4F);
        assertEquals(0.0F, start.blackoutAlpha(), 1e-4F);

        RabbitHugTimeline.Pose atPass = RabbitHugTimeline.sample(RabbitHugTimeline.HUG_PASS_THROUGH_SEC, false);
        assertTrue(atPass.blackoutAlpha() > 0.6F, "Pass-through moment should trigger brief abyssal fold");
        assertTrue(atPass.blurStrength() > 0.8F, "Pass-through moment should peak optical double-vision");
        assertTrue(atPass.eyelidClose() > 0.5F, "Eyelids should flutter shut at pass-through");

        RabbitHugTimeline.Pose stumblePeak = RabbitHugTimeline.sample(RabbitHugTimeline.HUG_PASS_THROUGH_SEC + 0.12F, false);
        assertTrue(stumblePeak.forwardProgress() > 1.0F, "Stumble should carry camera past rabbit center");
        assertTrue(stumblePeak.verticalOffset() < -0.15F, "Stumble should dip vertically");

        RabbitHugTimeline.Pose glanceBack = RabbitHugTimeline.sample(RabbitHugTimeline.HUG_PASS_THROUGH_SEC + 0.82F, false);
        assertTrue(glanceBack.yawOffsetDeg() > 25.0F, "Should glance back over shoulder at empty air");

        RabbitHugTimeline.Pose end = RabbitHugTimeline.sample(RabbitHugTimeline.HUG_DURATION_SEC, false);
        assertEquals(1.0F, end.forwardProgress(), 1e-3F);
        assertEquals(1.0F, end.fovScale(), 1e-3F);
    }

    @Test
    void kissTimelineBlendsIntimateWarmthIntoEldritchVeinsAndEyelids() {
        assertTrue(RabbitHugTimeline.KISS_DURATION_SEC > RabbitHugTimeline.HUG_DURATION_SEC);
        assertTrue(RabbitHugTimeline.KISS_PASS_THROUGH_TICKS > RabbitHugTimeline.HUG_PASS_THROUGH_TICKS);

        RabbitHugTimeline.Pose duringKiss = RabbitHugTimeline.sample(1.75F, true);
        assertTrue(duringKiss.warmAlpha() > 0.35F, "High-calibration kiss should show velvet rose warmth");
        assertTrue(duringKiss.veinAlpha() > 0.20F, "Eldritch capillary veins should creep beneath the kiss");
        assertTrue(duringKiss.eyelidClose() > 0.45F, "Eyelids should tenderly half-close during the kiss");
        assertTrue(duringKiss.fovScale() < 0.88F, "Kiss should gently zoom FOV");
    }

    @Test
    void timeStopSphereContainsBoundaryAndExpiresDeterministically() {
        TimeStopSphere sphere = new TimeStopSphere(UUID.randomUUID(), null, new Vec3(10, 64, -5), 14.0, 5);
        assertTrue(sphere.contains(new Vec3(10, 64, -5)));
        assertTrue(sphere.contains(new Vec3(24, 64, -5)));
        assertFalse(sphere.contains(new Vec3(24.1, 64, -5)));

        assertTrue(TimeStopSphere.expansionScale(0.0F) < TimeStopSphere.expansionScale(3.5F));
        assertEquals(1.0F, TimeStopSphere.expansionScale(10.0F), 1e-4F);

        for (int i = 0; i < 4; i++) {
            assertFalse(sphere.tick());
        }
        assertTrue(sphere.tick());
        assertEquals(0, sphere.remainingTicks());
    }

    @Test
    void timeStopSphereIntersectsLargeEntityBoundingBoxesEvenWhenOriginIsOutside() {
        TimeStopSphere sphere = new TimeStopSphere(UUID.randomUUID(), null, new Vec3(0, 80, 0), 14.0, 20);
        // Giant boss centered at z=16 (outside radius 14), but bounding box reaches z=12.5 (inside radius 14)
        var giantBox = new net.minecraft.world.phys.AABB(-3, 78, 12.5, 3, 86, 19.5);
        assertFalse(sphere.contains(new Vec3(0, 80, 16)));
        assertTrue(sphere.intersects(giantBox));

        // Completely outside diagonally (closest point at (11, 80, 11) -> dist ~15.55 > 14)
        var farBox = new net.minecraft.world.phys.AABB(11, 79, 11, 15, 83, 15);
        assertFalse(sphere.intersects(farBox));
    }

    @Test
    void rabbitBodyTexturesArmGeoAndAnimationsArePackagedAndValid() throws Exception {
        try (InputStream skinIn = getClass().getResourceAsStream(
                "/assets/twilight_wonderland/textures/entity/rabbit_body_alex.png")) {
            assertNotNull(skinIn, "rabbit_body_alex.png must exist");
            BufferedImage skin = ImageIO.read(skinIn);
            assertEquals(64, skin.getWidth());
            assertEquals(64, skin.getHeight());
        }

        try (InputStream accIn = getClass().getResourceAsStream(
                "/assets/twilight_wonderland/textures/entity/rabbit_body_accessories.png")) {
            assertNotNull(accIn, "rabbit_body_accessories.png must exist");
            BufferedImage acc = ImageIO.read(accIn);
            assertEquals(64, acc.getWidth());
            assertEquals(64, acc.getHeight());
        }

        try (InputStream armIn = getClass().getResourceAsStream(
                "/assets/twilight_wonderland/geo/rabbit_messenger_maiden_arm.geo.json")) {
            assertNotNull(armIn, "rabbit_messenger_maiden_arm.geo.json must exist");
            JsonObject root = JsonParser.parseReader(new InputStreamReader(armIn, StandardCharsets.UTF_8)).getAsJsonObject();
            var bones = root.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones");
            assertEquals(6, bones.size(), "Extracted arm model should contain 6 arm/forearm/locator bones");
        }

        try (InputStream animIn = getClass().getResourceAsStream(
                "/assets/twilight_wonderland/animations/rabbit_messenger_maiden.animation.json")) {
            assertNotNull(animIn, "rabbit_messenger_maiden.animation.json must exist");
            JsonObject anims = JsonParser.parseReader(new InputStreamReader(animIn, StandardCharsets.UTF_8))
                    .getAsJsonObject().getAsJsonObject("animations");
            for (String required : new String[]{
                    "animation.rabbit_messenger.hug",
                    "animation.rabbit_messenger.kiss",
                    "animation.rabbit_messenger.sneak",
                    "animation.rabbit_messenger.jump",
                    "animation.rabbit_messenger.swim",
                    "animation.rabbit_messenger.fly",
                    "animation.rabbit_messenger.swing_hand",
                    "animation.rabbit_messenger.use_mainhand",
                    "animation.rabbit_messenger.use_offhand",
                    "animation.rabbit_messenger.timestop_cast"
            }) {
                assertTrue(anims.has(required), "Missing animation: " + required);
            }
        }
    }
}
