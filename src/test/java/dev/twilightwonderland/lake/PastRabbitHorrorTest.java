package dev.twilightwonderland.lake;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.twilightwonderland.companion.CompanionDialogue;
import dev.twilightwonderland.companion.CompanionRecord;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PastRabbitHorrorTest {

    @Test
    void manifestationRequiresEvadingZeroHourWhiteRabbitInsideSanctum() {
        // Never manifests outside the sanctum vault or after being slain
        assertFalse(PastRabbitLogic.canManifestForPlayer(false, false, false, true, false, false, false, 10, 30));
        assertFalse(PastRabbitLogic.canManifestForPlayer(true, false, true, true, false, false, false, 10, 30));
        // Never manifests while Zero-Hour White Rabbit is physically watching
        assertFalse(PastRabbitLogic.canManifestForPlayer(true, true, false, true, true, false, true, 0, 30));
        // Never manifests at calm high SEN without sedation, meltdown, or embodiment
        assertFalse(PastRabbitLogic.canManifestForPlayer(true, false, false, false, false, false, false, 100, 30));
        assertFalse(PastRabbitLogic.canManifestForPlayer(true, false, false, false, false, false, true, 40, 30));

        // All four valid evasion paths succeed when White Rabbit is absent
        assertTrue(PastRabbitLogic.canManifestForPlayer(true, false, false, true, false, false, false, 100, 30));
        assertTrue(PastRabbitLogic.canManifestForPlayer(true, false, false, false, true, false, false, 80, 30));
        assertTrue(PastRabbitLogic.canManifestForPlayer(true, false, false, false, false, true, false, 90, 30));
        assertTrue(PastRabbitLogic.canManifestForPlayer(true, false, false, false, false, false, true, 25, 30));
    }

    @Test
    void dissolutionRulesImmediatelyHideHerWhenWhiteRabbitAppears() {
        assertTrue(PastRabbitLogic.shouldDissolve(false, true, false, true, true, true));
        assertTrue(PastRabbitLogic.shouldDissolve(true, true, false, true, false, false));
        assertTrue(PastRabbitLogic.shouldDissolve(false, false, true, true, true, true));
        assertTrue(PastRabbitLogic.shouldDissolve(false, false, false, false, true, true));
        assertTrue(PastRabbitLogic.shouldDissolve(false, false, false, true, false, true));
        assertTrue(PastRabbitLogic.shouldDissolve(false, false, false, true, true, false));

        assertFalse(PastRabbitLogic.shouldDissolve(false, false, false, true, true, true));
        assertFalse(PastRabbitLogic.shouldDissolve(true, false, false, true, false, false));
    }

    @Test
    void lowSenCloseGazePeelsFairytaleOverlayWithoutJumpscare() {
        assertFalse(PastRabbitLogic.shouldPeelTexture(31, 30, 120, 4.0D));
        assertFalse(PastRabbitLogic.shouldPeelTexture(20, 30, 59, 4.0D));
        assertFalse(PastRabbitLogic.shouldPeelTexture(20, 30, 80, 36.0D));
        assertTrue(PastRabbitLogic.shouldPeelTexture(30, 30, 60, 25.0D));
        assertTrue(PastRabbitLogic.shouldPeelTexture(5, 30, 90, 9.0D));
    }

    @Test
    void keepsakeQualificationAndSlayingAftermathConstants() {
        assertFalse(PastRabbitLogic.canGrantKeepsake(true, true, 4));
        assertFalse(PastRabbitLogic.canGrantKeepsake(false, false, 1));
        assertTrue(PastRabbitLogic.canGrantKeepsake(false, true, 0));
        assertTrue(PastRabbitLogic.canGrantKeepsake(false, false, 2));
        assertEquals(15, PastRabbitLogic.SLAY_BOND_GAIN);
        assertEquals(25, PastRabbitLogic.SLAY_SEN_DROP);
        assertEquals(20, PastRabbitLogic.STRANGLE_BOND_GAIN);
        assertEquals(35, PastRabbitLogic.STRANGLE_SEN_DROP);

        assertFalse(PastRabbitLogic.isFriendlyVesselGesture(false, false, false, false, false, false, false));
        assertTrue(PastRabbitLogic.isFriendlyVesselGesture(true, false, false, false, false, false, false));
        assertTrue(PastRabbitLogic.isFriendlyVesselGesture(false, true, false, false, false, false, false));
        assertTrue(PastRabbitLogic.isFriendlyVesselGesture(false, false, false, true, false, false, false));
        assertTrue(PastRabbitLogic.isFriendlyVesselGesture(false, false, false, false, true, false, false));
    }

    @Test
    void companionRecordPersistsPastRabbitFlagsAndMuteTimer() {
        CompanionRecord rec = new CompanionRecord();
        rec.setPastRabbitMet(true);
        rec.setPastRabbitSlain(false);
        rec.setPastRabbitEmbodiedSeen(true);
        rec.setPastWatchClaimed(true);
        rec.setPastRabbitConfronted(true);
        rec.setPastRabbitStrangledInVessel(true);
        rec.setPastRabbitStrangleConfrontStep(1);
        rec.setPastWatchMuteTicks(3);

        CompoundTag saved = rec.save();
        CompanionRecord loaded = CompanionRecord.load(saved);
        assertTrue(loaded.pastRabbitMet());
        assertFalse(loaded.pastRabbitSlain());
        assertTrue(loaded.pastRabbitEmbodiedSeen());
        assertTrue(loaded.pastWatchClaimed());
        assertTrue(loaded.pastRabbitConfronted());
        assertTrue(loaded.pastRabbitStrangledInVessel());
        assertEquals(1, loaded.pastRabbitStrangleConfrontStep());
        assertTrue(loaded.pastWatchSilencing());
        assertEquals(3, loaded.pastWatchMuteTicks());

        loaded.tickAuxiliary();
        loaded.tickAuxiliary();
        loaded.tickAuxiliary();
        assertFalse(loaded.pastWatchSilencing());
        assertEquals(0, loaded.pastWatchMuteTicks());

        loaded.setPastRabbitSlain(true);
        loaded.resetPastRabbitState();
        assertFalse(loaded.pastRabbitMet());
        assertFalse(loaded.pastRabbitSlain());
        assertFalse(loaded.pastRabbitEmbodiedSeen());
        assertFalse(loaded.pastWatchClaimed());
        assertFalse(loaded.pastRabbitConfronted());
        assertFalse(loaded.pastRabbitStrangledInVessel());
        assertEquals(0, loaded.pastRabbitStrangleConfrontStep());
    }

    @Test
    void aliceLoreDialogueUnlocksPastVoiceAndEmbodiedFractures() {
        List<String> base = CompanionDialogue.buildAliceLoreKeys(0, 0, 0, false, false);
        assertFalse(base.contains("dialogue.twilight_wonderland.companion.alice_lore.past_voice"));
        assertFalse(base.contains("dialogue.twilight_wonderland.companion.alice_lore.past_embodied"));

        List<String> met = CompanionDialogue.buildAliceLoreKeys(0, 0, 0, true, false);
        assertTrue(met.contains("dialogue.twilight_wonderland.companion.alice_lore.past_voice"));
        assertFalse(met.contains("dialogue.twilight_wonderland.companion.alice_lore.past_embodied"));

        List<String> embodied = CompanionDialogue.buildAliceLoreKeys(0, 0, 0, true, true);
        assertTrue(embodied.contains("dialogue.twilight_wonderland.companion.alice_lore.past_voice"));
        assertTrue(embodied.contains("dialogue.twilight_wonderland.companion.alice_lore.past_embodied"));
        assertFalse(embodied.contains("dialogue.twilight_wonderland.companion.alice_lore.past_strangled"));

        List<String> strangled = CompanionDialogue.buildAliceLoreKeys(0, 0, 0, true, true, true);
        assertTrue(strangled.contains("dialogue.twilight_wonderland.companion.alice_lore.past_strangled"));
    }

    @Test
    void lookBackHysteresisPreventsRearMidlineSnapAndRecruitsTorso() {
        // Approaching from right-rear (+175 deg) locks right shoulder (+1) and reaches full 146 deg over-the-shoulder turn
        PastRabbitLogic.TurnTargets fromRightRear = PastRabbitLogic.computeLookBackTargets(175.0F, 5.0F, 1, true, false);
        assertEquals(1, fromRightRear.turnSide());
        float total = fromRightRear.waistYawDeg() + fromRightRear.bodyYawDeg() + fromRightRear.headYawDeg();
        assertEquals(PastRabbitLogic.MAX_TURN_TOTAL_DEG, total, 0.05F);
        assertTrue(fromRightRear.bodyYawDeg() > 25.0F);
        assertTrue(fromRightRear.waistYawDeg() > 15.0F);

        // Stepping 1 degree across dead-behind to -179 deg MUST NOT snap-flip to negative shoulder!
        PastRabbitLogic.TurnTargets acrossMidline = PastRabbitLogic.computeLookBackTargets(-179.0F, 5.0F, fromRightRear.turnSide(), true, false);
        assertEquals(1, acrossMidline.turnSide());
        assertTrue(acrossMidline.headYawDeg() > 0.0F);
        assertTrue(acrossMidline.bodyYawDeg() > 0.0F);

        // Walking clearly around to her left side (-95 deg) smoothly switches preferred shoulder to -1
        PastRabbitLogic.TurnTargets leftSide = PastRabbitLogic.computeLookBackTargets(-95.0F, 0.0F, 1, true, false);
        assertEquals(-1, leftSide.turnSide());
        assertEquals(-95.0F, leftSide.waistYawDeg() + leftSide.bodyYawDeg() + leftSide.headYawDeg(), 0.05F);

        // Fearful recoil/startled glance still looks back smoothly over her shoulder (smaller max reach)
        PastRabbitLogic.TurnTargets recoilRear = PastRabbitLogic.computeLookBackTargets(180.0F, 10.0F, 1, false, true);
        assertEquals(PastRabbitLogic.MAX_RECOIL_TOTAL_DEG,
                recoilRear.waistYawDeg() + recoilRear.bodyYawDeg() + recoilRear.headYawDeg(), 0.05F);

        // Idle / dissolving relaxes back to zero cleanly
        PastRabbitLogic.TurnTargets idle = PastRabbitLogic.computeLookBackTargets(180.0F, 10.0F, 1, false, false);
        assertEquals(0.0F, idle.waistYawDeg());
        assertEquals(0.0F, idle.bodyYawDeg());
        assertEquals(0.0F, idle.headYawDeg());
    }

    @Test
    void seaBunnyModelAnimationsTexturesAndLocalizationsAreComplete() throws Exception {
        List<String> requiredResources = List.of(
                "/assets/twilight_wonderland/geo/sea_bunny.geo.json",
                "/assets/twilight_wonderland/textures/entity/sea_bunny.png",
                "/assets/twilight_wonderland/textures/entity/sea_bunny_peeled.png",
                "/assets/twilight_wonderland/animations/sea_bunny.animation.json",
                "/assets/twilight_wonderland/textures/item/past_watch.png",
                "/assets/twilight_wonderland/models/item/past_watch.json"
        );
        for (String res : requiredResources) {
            assertNotNull(PastRabbitHorrorTest.class.getResource(res), "Missing packaged asset: " + res);
        }

        // Every bone animated in sea_bunny.animation.json must exist in sea_bunny.geo.json
        JsonObject geo = readJson("/assets/twilight_wonderland/geo/sea_bunny.geo.json");
        JsonArray bones = geo.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones");
        Set<String> validBones = new HashSet<>();
        for (JsonElement el : bones) {
            JsonObject b = el.getAsJsonObject();
            String name = b.get("name").getAsString();
            validBones.add(name);
            // Verify Blockbench edits from sea_bunny.bbmodel are preserved (hidden Face_4 & FringeMiddle_5/6 omitted, eye pivots shifted)
            if ("Face".equals(name)) {
                assertEquals(8, b.getAsJsonArray("cubes").size(), "Hidden Face_4 from bbmodel must be omitted");
            } else if ("FringeMiddle".equals(name)) {
                assertEquals(5, b.getAsJsonArray("cubes").size(), "Hidden FringeMiddle_5/6 from bbmodel must be omitted");
            } else if ("EyeRight".equals(name)) {
                assertEquals(-1.925F, b.getAsJsonArray("pivot").get(0).getAsFloat(), 0.002F);
            } else if ("EyeLeft".equals(name)) {
                assertEquals(1.95F, b.getAsJsonArray("pivot").get(0).getAsFloat(), 0.002F);
            }
        }
        assertTrue(validBones.contains("RhinophoreLeft"));
        assertTrue(validBones.contains("RhinophoreRight"));
        assertTrue(validBones.contains("Hip_Pocket_Watch"));

        JsonObject anims = readJson("/assets/twilight_wonderland/animations/sea_bunny.animation.json")
                .getAsJsonObject("animations");
        List<String> expectedClips = List.of(
                "animation.sea_bunny.sit_still",
                "animation.sea_bunny.slow_turn",
                "animation.sea_bunny.throat_gesture",
                "animation.sea_bunny.recoil_embodied",
                "animation.sea_bunny.startled",
                "animation.sea_bunny.strangled_pinned",
                "animation.sea_bunny.slain_corpse",
                "animation.sea_bunny.corpse_dissolve",
                "animation.sea_bunny.slain_corpse_dissolve",
                "animation.sea_bunny.dissolve",
                "animation.sea_bunny.blink",
                "animation.sea_bunny.blink_peeled"
        );
        for (String clip : expectedClips) {
            assertTrue(anims.has(clip), "Missing animation clip: " + clip);
            JsonObject clipBones = anims.getAsJsonObject(clip).getAsJsonObject("bones");
            for (String boneName : clipBones.keySet()) {
                assertTrue(validBones.contains(boneName),
                        "Animation " + clip + " targets unknown bone: " + boneName);
            }
        }

        // Every new zh_cn / en_us localization key must exist in both languages
        JsonObject zh = readJson("/assets/twilight_wonderland/lang/zh_cn.json");
        JsonObject en = readJson("/assets/twilight_wonderland/lang/en_us.json");
        List<String> requiredKeys = List.of(
                "entity.twilight_wonderland.past_rabbit",
                "item.twilight_wonderland.past_watch",
                "tooltip.twilight_wonderland.past_watch.1",
                "tooltip.twilight_wonderland.past_watch.2",
                "tooltip.twilight_wonderland.past_watch.lore",
                "tooltip.twilight_wonderland.past_watch.low",
                "message.twilight_wonderland.past_watch_used",
                "book.twilight_wonderland.past_folio.title",
                "book.twilight_wonderland.past_folio.page1",
                "book.twilight_wonderland.past_folio.page2",
                "book.twilight_wonderland.past_folio.page3",
                "book.twilight_wonderland.past_folio.page4",
                "message.twilight_wonderland.past_rabbit.trace_time",
                "message.twilight_wonderland.past_rabbit.warn_silence",
                "message.twilight_wonderland.past_rabbit.need_proof",
                "message.twilight_wonderland.past_rabbit.grant_keepsake",
                "message.twilight_wonderland.past_rabbit.after_grant",
                "message.twilight_wonderland.past_rabbit.embodied_recoil",
                "message.twilight_wonderland.past_rabbit.embodied_refuse",
                "message.twilight_wonderland.past_rabbit.corpse_loot",
                "message.twilight_wonderland.past_rabbit.corpse_empty",
                "message.twilight_wonderland.past_rabbit.debug_summoned",
                "message.twilight_wonderland.past_rabbit.debug_reset",
                "dialogue.twilight_wonderland.companion.past_confrontation",
                "dialogue.twilight_wonderland.companion.past_slain_applause",
                "dialogue.twilight_wonderland.companion.past_watch_silence",
                "dialogue.twilight_wonderland.companion.reject_past_relic",
                "dialogue.twilight_wonderland.companion.pat.past_slip",
                "dialogue.twilight_wonderland.companion.feed.past_slip",
                "dialogue.twilight_wonderland.companion.alice_lore.past_voice",
                "dialogue.twilight_wonderland.companion.alice_lore.past_embodied",
                "dialogue.twilight_wonderland.companion.alice_lore.past_strangled",
                "message.twilight_wonderland.past_rabbit.strangle_aftermath_self",
                "dialogue.twilight_wonderland.companion.past_strangled_resonance",
                "dialogue.twilight_wonderland.companion.past_strangle_confrontation",
                "dialogue.twilight_wonderland.companion.past_strangle_confrontation_followup",
                "dialogue.twilight_wonderland.companion.pat.past_strangled",
                "dialogue.twilight_wonderland.companion.feed.past_strangled",
                "dialogue.twilight_wonderland.companion.recalled_past_strangled",
                "message.twilight_wonderland.overworld_bleed.past",
                "gui.twilight_wonderland.dialogue.speaker.past_rabbit",
                "gui.twilight_wonderland.dialogue.speaker.inner_voice",
                "gui.twilight_wonderland.dialogue.speaker.record",
                "gui.twilight_wonderland.dialogue.btn.close",
                "gui.twilight_wonderland.dialogue.btn.next"
        );
        for (String key : requiredKeys) {
            assertTrue(zh.has(key), "Missing zh_cn key: " + key);
            assertTrue(en.has(key), "Missing en_us key: " + key);
        }
    }

    @Test
    void corpseEndsWithLimbsFlatApartAndNoSelfIntersection() throws Exception {
        JsonObject anims = readJson("/assets/twilight_wonderland/animations/sea_bunny.animation.json")
                .getAsJsonObject("animations");
        for (String clip : List.of("animation.sea_bunny.strangled_pinned", "animation.sea_bunny.slain_corpse")) {
            JsonObject bones = anims.getAsJsonObject(clip).getAsJsonObject("bones");
            // GeckoLib 4 negates animation X/Y when baking rotation, so raw Waist X = -88 is the
            // actual +88° supine lay (face up, head away from the player, back resting on the tiles).
            JsonArray waist = lastVector(bones, "Waist", "rotation");
            assertEquals(-88.0F, waist.get(0).getAsFloat(), 0.6F, clip + " waist must rest supine");
            assertEquals(-15.52F, lastVector(bones, "Waist", "position").get(1).getAsFloat(), 0.05F,
                    clip + " waist must rest on the porcelain");
            // Arms rest limp beside her on the tiles, palms up: the shoulders relax open just a
            // little (instead of folding the forearms through the torso/skirt) while the hands
            // stay out on her own side of the body, clear of her face, throat and skirt.
            JsonArray armR = lastVector(bones, "RightArm", "rotation");
            JsonArray armL = lastVector(bones, "LeftArm", "rotation");
            assertVector(new float[]{-4F, 0F, 16F}, armR, 0.6F, clip + " right arm should rest relaxed beside the body");
            assertVector(new float[]{-6F, 2F, -20F}, armL, 0.6F, clip + " left arm should mirror the right");
            JsonArray foreR = lastVector(bones, "RightForearm", "rotation");
            JsonArray foreL = lastVector(bones, "LeftForearm", "rotation");
            assertVector(new float[]{-6F, 0F, -14F}, foreR, 0.6F, clip + " right forearm droops outward, not across the belly");
            assertVector(new float[]{-3F, -2F, 16F}, foreL, 0.6F, clip + " left forearm droops outward");
            // Legs lie slightly apart with a soft, natural knee bend (no folded-through-body knees).
            assertVector(new float[]{-4F, 6F, 5F}, lastVector(bones, "RightLeg", "rotation"), 0.6F, clip + " right leg");
            assertVector(new float[]{-6F, -8F, -6F}, lastVector(bones, "LeftLeg", "rotation"), 0.6F, clip + " left leg");
            assertEquals(6.0F, lastVector(bones, "RightShin", "rotation").get(0).getAsFloat(), 0.6F, clip + " right knee soft bend");
            assertEquals(10.0F, lastVector(bones, "LeftShin", "rotation").get(0).getAsFloat(), 0.6F, clip + " left knee soft bend");
        }
    }

    private static JsonArray lastVector(JsonObject bones, String bone, String path) {
        JsonObject track = bones.getAsJsonObject(bone).getAsJsonObject(path);
        double bestT = Double.NEGATIVE_INFINITY;
        JsonArray result = null;
        for (String key : track.keySet()) {
            double t = Double.parseDouble(key);
            if (t > bestT) {
                bestT = t;
                JsonObject frame = track.getAsJsonObject(key);
                result = frame.has("post") ? frame.getAsJsonArray("post") : frame.getAsJsonArray();
            }
        }
        assertNotNull(result, "Missing final keyframe " + bone + "." + path);
        return result;
    }

    private static void assertVector(float[] expected, JsonArray actual, float eps, String message) {
        assertEquals(expected.length, actual.size(), message);
        for (int i = 0; i < expected.length; i++) {
            assertEquals(expected[i], actual.get(i).getAsFloat(), eps, message + " component " + i);
        }
    }

    private static JsonObject readJson(String path) throws Exception {
        try (var reader = new InputStreamReader(
                Objects.requireNonNull(PastRabbitHorrorTest.class.getResourceAsStream(path), "Missing: " + path),
                StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
}
