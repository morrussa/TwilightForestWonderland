package dev.twilightwonderland.combat.lich;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class LichCombatTest {
    private static final Path ASSETS = Path.of("src/main/resources/assets/twilight_wonderland");

    @Test
    void allAnimationsAndModelAssetsExist() throws Exception {
        Path geo = ASSETS.resolve("geo/wonderland_lich.geo.json");
        Path anim = ASSETS.resolve("animations/wonderland_lich.animation.json");
        Path tex = ASSETS.resolve("textures/entity/wonderland_lich.png");

        assertTrue(Files.exists(geo), "Missing wonderland_lich.geo.json");
        assertTrue(Files.exists(anim), "Missing wonderland_lich.animation.json");
        assertTrue(Files.exists(tex), "Missing wonderland_lich.png");

        for (String shieldTex : List.of(
                "textures/entity/wonderland_lich_shield.png",
                "textures/entity/wonderland_lich_shield_overdrive.png",
                "textures/entity/wonderland_lich_shield_crack_1.png",
                "textures/entity/wonderland_lich_shield_crack_2.png")) {
            assertTrue(Files.exists(ASSETS.resolve(shieldTex)), "Missing shield texture: " + shieldTex);
        }

        JsonObject root = JsonParser.parseString(Files.readString(anim)).getAsJsonObject();
        JsonObject animations = root.getAsJsonObject("animations");
        assertNotNull(animations, "Animation file missing 'animations' root");

        for (LichAction action : LichAction.values()) {
            assertTrue(animations.has(action.animationName), "Missing animation for " + action + ": " + action.animationName);
            if (!action.looping) {
                assertTrue(action.durationTicks > 0, action + " must have positive duration");
                assertTrue(action.activeStartTick <= action.activeEndTick, action + " activeStart > activeEnd");
                assertTrue(action.activeEndTick <= action.durationTicks, action + " activeEnd > duration");
            }
        }
        for (String loco : List.of(
                "animation.lich.p1_idle",
                "animation.lich.p1_walk",
                "animation.lich.p1_strafe_stalk",
                "animation.lich.p2_idle",
                "animation.lich.p2_run_drag")) {
            assertTrue(animations.has(loco), "Missing locomotion animation: " + loco);
        }

        // Verify p1_strafe_stalk actually lifts both knees/legs instead of skating with frozen feet.
        JsonObject strafeBones = animations.getAsJsonObject("animation.lich.p1_strafe_stalk").getAsJsonObject("bones");
        assertTrue(rotationXSpan(strafeBones, "leg_left") >= 25.0, "p1_strafe_stalk leg_left must step visibly");
        assertTrue(rotationXSpan(strafeBones, "leg_right") >= 25.0, "p1_strafe_stalk leg_right must step visibly");
        assertTrue(rotationXSpan(strafeBones, "shin_left") >= 35.0, "p1_strafe_stalk shin_left must bend/lift visibly");
        assertTrue(rotationXSpan(strafeBones, "shin_right") >= 35.0, "p1_strafe_stalk shin_right must bend/lift visibly");
    }

    private static double rotationXSpan(JsonObject bones, String boneName) {
        JsonObject rot = bones.getAsJsonObject(boneName).getAsJsonObject("rotation");
        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        for (var entry : rot.entrySet()) {
            double x = entry.getValue().getAsJsonObject().getAsJsonArray("vector").get(0).getAsDouble();
            min = Math.min(min, x);
            max = Math.max(max, x);
        }
        return max - min;
    }

    @Test
    void damageRulesBalanceCounterplayAndCaps() {
        // Deflected orb resonance ignores normal caps and uses the higher punish cap.
        float deflected = LichCombat.computeEffectiveDamage(38.0F, LichAction.EXCALIBUR_BEAM, false, true);
        assertEquals(38.0F, deflected, 0.01F);
        assertEquals(24.0F, LichCombat.computeEffectiveDamage(5.0F, LichAction.IDLE, false, true), 0.01F);

        // Stagger amplifies damage by 1.5x up to the punish cap.
        float staggered = LichCombat.computeEffectiveDamage(24.0F, LichAction.STAGGER, false, false);
        assertEquals(36.0F, staggered, 0.01F);

        // Soft single-hit cap protects phases from absurd one-shots once shields are down.
        float cappedNormal = LichCombat.computeEffectiveDamage(999.0F, LichAction.IDLE, false, false);
        assertEquals(LichCombat.NORMAL_HIT_CAP, cappedNormal, 0.01F);

        // /kill and void bypass caps cleanly.
        float bypassed = LichCombat.computeEffectiveDamage(1000.0F, LichAction.PHASE_TRANSITION, true, false);
        assertEquals(1000.0F, bypassed, 0.01F);
    }

    @Test
    void invincibilityShieldsNeedOneMagicOrThreeBreakerHitsPerShield() {
        assertEquals(1, LichCombat.MAGIC_SHIELD_BREAK_HITS_PER_SHIELD);
        assertEquals(3, LichCombat.SHIELD_BREAK_HITS_PER_SHIELD);
        assertEquals(15, LichCombat.INITIAL_SHIELDS * LichCombat.SHIELD_BREAK_HITS_PER_SHIELD);
    }

    @Test
    void edgeDistanceAccountsForOversizedBossHitboxes() {
        // Player (0.6 wide) vs Wonderland Lich (1.15 wide): combined radius = 0.875
        assertEquals(2.125, LichCombat.edgeDistance(3.0, 1.15, 0.6), 0.001);
        // Oversized boss like Ignis (2.25 wide) vs Wonderland Lich (1.15 wide): combined radius = 1.70
        assertEquals(0.30, LichCombat.edgeDistance(2.0, 1.15, 2.25), 0.001);
        // Overlapping hitboxes clamp cleanly at zero
        assertEquals(0.0, LichCombat.edgeDistance(1.0, 1.15, 2.25), 0.001);
    }

    @Test
    void phaseTransitionsEscalateCorrectly() {
        assertFalse(LichCombat.shouldEnterPhase2(1, 0.80F, 3));
        assertTrue(LichCombat.shouldEnterPhase2(1, 0.60F, 2));
        // Breaking all shields allows Phase 2 to trigger slightly earlier as a skill reward.
        assertTrue(LichCombat.shouldEnterPhase2(1, 0.66F, 0));
        assertFalse(LichCombat.shouldEnterPhase2(2, 0.40F, 0));

        assertFalse(LichCombat.shouldEnterPhase3(1, 0.25F));
        assertFalse(LichCombat.shouldEnterPhase3(2, 0.35F));
        assertTrue(LichCombat.shouldEnterPhase3(2, 0.30F));
    }

    @Test
    void excaliburBeamHitboxRewardsLateralAndBackFlanking() {
        Vec3 origin = new Vec3(0, 1.45, 0);
        // yaw = 0 faces +Z in Minecraft
        assertTrue(LichCombat.isInsideBeam(origin, 0.0F, 16.5, 1.65, 2.8, new Vec3(0.5, 1.5, 10.0)));
        assertFalse(LichCombat.isInsideBeam(origin, 0.0F, 16.5, 1.65, 2.8, new Vec3(3.0, 1.5, 10.0)));
        // Flanking directly behind the Lich is completely safe.
        assertFalse(LichCombat.isInsideBeam(origin, 0.0F, 16.5, 1.65, 2.8, new Vec3(0.0, 1.5, -2.5)));
        // Beyond beam length is safe.
        assertFalse(LichCombat.isInsideBeam(origin, 0.0F, 16.5, 1.65, 2.8, new Vec3(0.0, 1.5, 18.0)));
    }

    @Test
    void grabSizeClassificationSplitsSmallPeerAndTooLargeTargets() {
        // Players and standard mobs take the Iron Mountain Lean shoulder check.
        assertEquals(LichCombat.GrabSizeClass.SMALL_OR_MEDIUM, LichCombat.classifyGrabSize(0.6, 1.8));
        assertEquals(LichAction.GRAB_SLAM, LichCombat.selectGrabTrigger(0.6, 1.8));
        assertEquals(LichAction.GRAB_SLAM, LichCombat.selectGrabTrigger(0.6, 1.95));

        // Peer-sized titans (Iron Golem, Warden, Cataclysm Ignis, rival ~4-block bosses) take the heavy takedown.
        assertEquals(LichCombat.GrabSizeClass.PEER_SIZED, LichCombat.classifyGrabSize(1.4, 2.7));
        assertEquals(LichAction.GRAB_SLAM_HEAVY, LichCombat.selectGrabTrigger(1.4, 2.7));
        assertEquals(LichAction.GRAB_SLAM_HEAVY, LichCombat.selectGrabTrigger(0.9, 2.9));
        assertEquals(LichAction.GRAB_SLAM_HEAVY, LichCombat.selectGrabTrigger(2.25, 3.5));

        // Oversized giants / dragons remain completely grab-immune.
        assertEquals(LichCombat.GrabSizeClass.TOO_LARGE, LichCombat.classifyGrabSize(16.0, 8.0));
        assertEquals(LichCombat.GrabSizeClass.TOO_LARGE, LichCombat.classifyGrabSize(3.6, 12.0));
        assertNull(LichCombat.selectGrabTrigger(16.0, 8.0));
        assertNull(LichCombat.selectGrabTrigger(0.0, 1.8));
    }

    @Test
    void grabAntiChainAndCounterplayRulesHold() {
        // Valid grab allowed when off cooldown, not a clone, target not immune, eligible size, and not chaining.
        assertTrue(LichCombat.canStartGrab(0, false, false, LichCombat.GrabSizeClass.SMALL_OR_MEDIUM, LichAction.P1_SWEEP_QUICK));
        assertTrue(LichCombat.canStartGrab(0, false, false, LichCombat.GrabSizeClass.PEER_SIZED, LichAction.P2_DRAG_UPPERCUT));

        // Strict anti-chain: NEVER allow grab -> grab -> grab!
        assertFalse(LichCombat.canStartGrab(0, false, false, LichCombat.GrabSizeClass.SMALL_OR_MEDIUM, LichAction.GRAB_SLAM));
        assertFalse(LichCombat.canStartGrab(0, false, false, LichCombat.GrabSizeClass.SMALL_OR_MEDIUM, LichAction.GRAB_SLAM_HEAVY));
        assertFalse(LichCombat.canStartGrab(0, false, false, LichCombat.GrabSizeClass.SMALL_OR_MEDIUM, LichAction.GRAB_EXECUTE));
        assertFalse(LichCombat.canStartGrab(0, false, false, LichCombat.GrabSizeClass.SMALL_OR_MEDIUM, LichAction.GRAB_PLANT));

        // Cooldown, clone, per-victim immunity, and oversized targets all block grab initiation.
        assertFalse(LichCombat.canStartGrab(10, false, false, LichCombat.GrabSizeClass.SMALL_OR_MEDIUM, LichAction.P1_SWEEP_QUICK));
        assertFalse(LichCombat.canStartGrab(0, true, false, LichCombat.GrabSizeClass.SMALL_OR_MEDIUM, LichAction.P1_SWEEP_QUICK));
        assertFalse(LichCombat.canStartGrab(0, false, true, LichCombat.GrabSizeClass.SMALL_OR_MEDIUM, LichAction.P1_SWEEP_QUICK));
        assertFalse(LichCombat.canStartGrab(0, false, false, LichCombat.GrabSizeClass.TOO_LARGE, LichAction.P1_SWEEP_QUICK));

        // Spacebar struggle rate-limiting and thresholds.
        assertEquals(LichCombat.GRAB_STRUGGLE_THRESHOLD_PIN, LichCombat.struggleThresholdFor(LichAction.GRAB_SLOW_WALK));
        assertEquals(LichCombat.GRAB_STRUGGLE_THRESHOLD_EXEC, LichCombat.struggleThresholdFor(LichAction.GRAB_EXECUTE));
        assertFalse(LichCombat.canAcceptStruggleTick(100, 100));
        assertFalse(LichCombat.canAcceptStruggleTick(101, 100));
        assertTrue(LichCombat.canAcceptStruggleTick(102, 100));
    }

    @Test
    void grabAnimationsHaveValidMotionAndSeamGeometry() throws Exception {
        JsonObject root = JsonParser.parseString(Files.readString(ASSETS.resolve("animations/wonderland_lich.animation.json"))).getAsJsonObject();
        JsonObject animations = root.getAsJsonObject("animations");

        for (LichAction act : List.of(
                LichAction.GRAB_SLAM,
                LichAction.GRAB_SLAM_HEAVY,
                LichAction.GRAB_SLOW_WALK,
                LichAction.GRAB_PLANT,
                LichAction.GRAB_EXECUTE,
                LichAction.GRAB_RECOVER)) {
            assertTrue(act.isGrabAction(), act + " should be marked isGrabAction()");
            JsonObject clip = animations.getAsJsonObject(act.animationName);
            assertNotNull(clip, "Missing grab clip " + act.animationName);
            assertTrue(clip.get("animation_length").getAsDouble() >= 1.0, act.animationName + " length too short");
            assertTrue(clip.getAsJsonObject("bones").has("weapon_root"), act.animationName + " missing weapon_root");
        }

        // Verify grab_execute actually drives the world-locked diagonal sword via weapon_root position tracks and stomps with leg_right.
        JsonObject execBones = animations.getAsJsonObject("animation.lich.grab_execute").getAsJsonObject("bones");
        assertTrue(execBones.getAsJsonObject("weapon_root").has("position"), "grab_execute must world-lock weapon_root position");
        assertTrue(rotationXSpan(execBones, "leg_right") >= 75.0, "grab_execute must lift & stomp leg_right visibly");
    }
}
