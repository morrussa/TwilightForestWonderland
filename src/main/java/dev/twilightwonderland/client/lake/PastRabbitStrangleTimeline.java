package dev.twilightwonderland.client.lake;

import net.minecraft.util.Mth;

/**
 * Pure deterministic timeline for the Embodied Vessel Hijack / Past Rabbit Strangulation cinematic.
 *
 * <p>Choreography (18.40s / 368 ticks — cornered retreat, mute helpless pleading, tender-cruel
 * foreplay, sudden violent pounce-pin, desperate futile struggle softening into breathless
 * exhaustion, then lingering post-death caress):
 * <ol>
 *   <li><b>0.00–3.15s (Cornered &amp; Trapped)</b>: As you step forward, she scrabbles backward twice
 *       across the wet tiles until her back hits a dead end (2.40s). Trapped with nowhere left to
 *       hide, she huddles clutching her stitched throat, shaking her head in mute, tearful pleading
 *       as fragile bubbles slip from her lips.</li>
 *   <li><b>3.15–4.90s (Tender-Cruel Foreplay in the Corner)</b>: Leaning down right before her
 *       cornered face, your right lace hand tenderly strokes her cold cheek and traces down her jaw
 *       while she squeezes her eyes shut trembling, then peeks up in helpless dread.</li>
 *   <li><b>4.90–5.38s (Sudden Clockwork Pounce-Pin)</b>: A sharp watch-lock snaps at 4.90s. The
 *       vessel lunges suddenly (0.42s), pinning her straight onto the tiles beneath you with both
 *       unstretched lace hands clamping directly onto her throat flanks.</li>
 *   <li><b>5.38–8.40s (Desperate Mute Struggle &amp; Peel)</b>: She fights back — wrenching her head
 *       side to side, clawing frantically at the outside of your lace wrists, kicking and twisting
 *       her knees against the tiles while frantic bubbles burst from her sewn-shut throat. At 6.75s
 *       a crimson-water ripple peels away the fairytale glaze ({@code sea_bunny_peeled.png}).</li>
 *   <li><b>8.40–13.10s (Exhaustion, Warm Flush &amp; Whispered Giggle)</b>: Her kicking and pushing
 *       slow into weak trembling and soft clinging; warm rose-wine blush and languid half-closed
 *       eyelids deepen as the vessel savors her weakening pulse. At 9.95s a breathy giggle spills
 *       out beside her ear. Resisting drags your eyes back onto hers and tightens both hands.</li>
 *   <li><b>13.10–18.40s (Final Arch, Cold Stillness &amp; Lingering Stroke)</b>: One last silent arch
 *       at 13.10s, authoritative death at 13.80s (276 ticks), warmth drains to icy slate-blue, right
 *       hand lingers to stroke her cooling cheek (14.75–15.70s), then you rise over her body.</li>
 * </ol>
 */
public final class PastRabbitStrangleTimeline {
    public static final float DURATION_SEC = 18.40F;
    public static final int DURATION_TICKS = 368;

    /** First frightened scoot backward across the wet tiles. */
    public static final float BEAT0_RETREAT1_START_SEC = 0.50F;
    public static final float BEAT0_RETREAT1_END_SEC = 1.32F;
    /** Second hurried scoot backward until her back hits the corner at 2.40s. */
    public static final float BEAT0_RETREAT2_START_SEC = 1.52F;
    public static final float BEAT0_CORNERED_SEC = 2.40F;
    /** Right lace hand glides into the corner to stroke her trembling cheek. */
    public static final float BEAT0_CARESS_SEC = 2.95F;
    public static final float BEAT0_TOUCH_SEC = 3.45F;
    /** Fingers trace down her jawline to brush her throat-guarding hands. */
    public static final float BEAT0_JAW_SLIDE_SEC = 4.25F;
    /** Crisp clockwork lock shatters the tender illusion — followed immediately by a sudden pounce! */
    public static final float BEAT1_LOCK_SEC = 4.90F;
    public static final float BEAT1_POUNCE_START_SEC = 4.96F;
    public static final float BEAT1_PIN_IMPACT_SEC = 5.38F;
    /** Both unstretched lace hands clamped hard on her throat flanks as she struggles fiercely. */
    public static final float BEAT2_STRUGGLE_PEAK_SEC = 5.65F;
    /** Quiet crimson-water cognitive peel revealing sea_bunny_peeled.png mid-struggle. */
    public static final float BEAT2_PEEL_SEC = 6.75F;
    public static final float BEAT2_PEEL_END_SEC = 7.20F;
    /** Window where the player's own resistance is felt and punished by the vessel. */
    public static final float STRUGGLE_START_SEC = 7.15F;
    /** Her frantic kicking & clawing begin giving way to breathless, languid exhaustion. */
    public static final float BEAT3_SUFFOCATE_SEC = 8.20F;
    /** White Rabbit leans toward her ear and spills a warm, breathy giggle through your lips. */
    public static final float BEAT3_WHISPER_SEC = 9.95F;
    /** Her remaining hand slips off your sleeve and her knees soften. */
    public static final float BEAT3_WEAKEN_SEC = 11.55F;
    /** Final silent arch, suture/cartilage give, and twin bubble plumes. */
    public static final float BEAT4_ARCH_SEC = 13.10F;
    /** Authoritative death settlement (276 ticks). */
    public static final float BEAT4_DEAD_SEC = 13.80F;
    public static final int KILL_SETTLE_TICKS = 276;
    /** Left hand leaves first; right lingers to brush her cooling cheek one last time. */
    public static final float BEAT5_LINGER_CARESS_SEC = 14.75F;
    /** Both hands withdraw and the drowsy eyelids open as you rise back to standing. */
    public static final float BEAT5_RELEASE_SEC = 15.70F;
    public static final float BEAT5_RISE_START_SEC = 15.95F;
    public static final float BEAT5_HANDS_GAZE_SEC = 16.55F;
    public static final float BEAT5_RISE_END_SEC = 17.95F;

    public static final float MIN_CAMERA_CLEARANCE = 0.44F;

    /** Supine stitched throat landmark relative to her cornered waist position (+front toward player). */
    public static final float THROAT_FORWARD_REL = -0.264F;
    public static final float THROAT_HEIGHT = 0.395F;
    /** Supine face/eye focal point relative to her cornered waist position. */
    public static final float FACE_LOOK_FORWARD_REL = -0.310F;
    public static final float FACE_LOOK_HEIGHT = 0.455F;
    /** Total backward retreat in blocks as she scrabbles into the corner (5.0 model units * 0.0475). */
    public static final float CORNER_RETREAT_BLOCKS = 0.2375F;

    public record ArmPose(
            float x,
            float y,
            float z,
            float twistDeg,
            float elbowFlair,
            float alpha
    ) {}

    public record Pose(
            float approachBlend,
            float camForwardDist,
            float camHeight,
            float camSideOffset,
            float lookForwardOffset,
            float lookHeight,
            float lookSideOffset,
            float rollDeg,
            float fovScale,
            float blurStrength,
            float eyelidClose,
            float blushWarmth,
            float veinAlpha,
            float clockAlpha,
            float peelFlickerAlpha,
            float vignetteDarkAlpha,
            float pulseShock,
            float gripTremor,
            boolean forcePeeled,
            boolean struggleWindow,
            ArmPose leftArm,
            ArmPose rightArm
    ) {
        public float cameraToTargetDistance() {
            float df = camForwardDist - lookForwardOffset;
            float dy = camHeight - lookHeight;
            float ds = camSideOffset - lookSideOffset;
            return (float) Math.sqrt(df * df + dy * dy + ds * ds);
        }
    }

    /**
     * Exact backward displacement (in blocks, along -front) matching her two frightened scoots into
     * the corner in {@code animation.sea_bunny.strangled_pinned} (Waist z: 0.0 -> 2.4 -> 5.0 units).
     */
    public static float bodyBackoffBlocks(float tSec) {
        float step1 = 0.1140F * smoothstep(BEAT0_RETREAT1_START_SEC, BEAT0_RETREAT1_END_SEC, tSec);
        float step2 = (CORNER_RETREAT_BLOCKS - 0.1140F)
                * smoothstep(BEAT0_RETREAT2_START_SEC, BEAT0_CORNERED_SEC, tSec);
        return step1 + step2;
    }

    public static Pose sample(float tSec, float struggleLevel) {
        float t = Mth.clamp(tSec, 0.0F, DURATION_SEC);
        float struggle = Mth.clamp(struggleLevel, 0.0F, 1.0F);
        boolean struggleWindow = t >= STRUGGLE_START_SEC && t < BEAT4_DEAD_SEC;
        float activeStruggle = struggleWindow
                ? struggle
                : struggle * (1.0F - smoothstep(BEAT4_DEAD_SEC, BEAT4_DEAD_SEC + 0.65F, t));
        float backoff = bodyBackoffBlocks(t);

        // ---------------------------------------------------------------- phase envelopes
        float approachBlend = smoothstep(0.0F, 0.55F, t);
        float stalkStep1 = smoothstep(0.08F, BEAT0_RETREAT1_END_SEC + 0.15F, t);
        float stalkCorner = smoothstep(BEAT0_RETREAT2_START_SEC, BEAT0_CORNERED_SEC + 0.45F, t);
        float foreplayClose = smoothstep(BEAT0_CARESS_SEC, BEAT0_JAW_SLIDE_SEC + 0.35F, t);

        float lockJerk = bell(t, BEAT1_LOCK_SEC + 0.04F, 0.09F);
        float pounceBlend = smoothstep(BEAT1_POUNCE_START_SEC, BEAT1_PIN_IMPACT_SEC, t);
        float pinImpact = bell(t, BEAT1_PIN_IMPACT_SEC, 0.16F);

        // Victim's own fierce, weakening struggle wave (5.40s -> 11.60s)
        float victimFight = smoothstep(BEAT1_PIN_IMPACT_SEC, BEAT2_STRUGGLE_PEAK_SEC + 0.15F, t)
                * (1.0F - smoothstep(BEAT3_SUFFOCATE_SEC + 0.40F, BEAT3_WEAKEN_SEC + 0.55F, t));
        float fightWave = victimFight * Mth.sin((t - BEAT1_PIN_IMPACT_SEC) * 9.8F);

        float peelFlicker = bell(t, (BEAT2_PEEL_SEC + BEAT2_PEEL_END_SEC) * 0.5F, 0.22F);
        float chokeProgress = smoothstep(BEAT3_SUFFOCATE_SEC, BEAT4_DEAD_SEC, t);
        float chokeActive = smoothstep(BEAT1_PIN_IMPACT_SEC + 0.15F, BEAT2_STRUGGLE_PEAK_SEC + 0.35F, t)
                * (1.0F - smoothstep(BEAT4_DEAD_SEC - 0.10F, BEAT4_DEAD_SEC + 0.25F, t));
        float breathWave = chokeActive * (0.5F + 0.5F * Mth.sin((t - BEAT3_SUFFOCATE_SEC) * 2.15F));
        float pulseFreq = 5.0F + chokeProgress * 2.2F + activeStruggle * 3.8F;
        float chokePulse = chokeActive * Math.max(0.0F, Mth.sin((t - BEAT2_STRUGGLE_PEAK_SEC) * pulseFreq));
        float whisperDip = bell(t, BEAT3_WHISPER_SEC + 0.35F, 1.15F);
        float archJolt = bell(t, BEAT4_ARCH_SEC, 0.24F);
        float lingerActive = smoothstep(BEAT4_DEAD_SEC, BEAT5_LINGER_CARESS_SEC, t)
                * (1.0F - smoothstep(BEAT5_RELEASE_SEC - 0.15F, BEAT5_RISE_START_SEC + 0.25F, t));
        float riseAway = smoothstep(BEAT5_RISE_START_SEC, BEAT5_RISE_END_SEC, t);

        // ---------------------------------------------------------------- camera rig
        // Phase 0 (0.00..4.90s): Calm, oppressive step-by-step stalk forward as she scrabbles back twice
        // into the corner, then lowering eye-to-eye in the corner for morbidly tender cheek/jaw foreplay.
        float stepDip1 = bell(t, 0.44F, 0.24F);
        float stepDip2 = bell(t, 1.44F, 0.26F);
        float camForward = Mth.lerp(stalkStep1, 1.300F, 0.940F);
        float camHeight = Mth.lerp(stalkStep1, 1.560F, 1.240F) - (stepDip1 + stepDip2) * 0.024F;
        float camSide = stalkStep1 * 0.022F + (stepDip1 - stepDip2) * 0.014F;
        float lookForward = 0.060F - backoff;
        float lookHeight = Mth.lerp(stalkStep1, 0.785F, 0.755F);
        float lookSide = 0.0F;

        // Follow her cleanly into the dead-end corner (keeping full face, ears & throat-guarding hands framed)
        camForward = Mth.lerp(stalkCorner, camForward, 0.560F);
        camHeight = Mth.lerp(stalkCorner, camHeight, 0.920F);
        camSide = Mth.lerp(stalkCorner, camSide, 0.045F);
        lookHeight = Mth.lerp(stalkCorner, lookHeight, 0.735F);

        // Lean in intimately close while slowly stroking her cold cheek -> jawline -> trembling hands
        camForward = Mth.lerp(foreplayClose, camForward, 0.465F);
        camHeight = Mth.lerp(foreplayClose, camHeight, 0.875F);
        camSide = Mth.lerp(foreplayClose, camSide, -0.024F);
        lookHeight = Mth.lerp(foreplayClose, lookHeight, 0.720F);

        // Phase 1 (4.96..5.38s): SUDDEN 0.42s high-arc predatory pounce-pin!
        // Camera vaults UP over her falling head arc (cresting ~1.16 blocks high at 5.15s — mathematically
        // guaranteeing zero head clipping) before slamming down over her pinned upper chest & face.
        float pounceArc = bell(t, 5.15F, 0.21F);
        float pinCamForward = 0.018F;
        float pinCamHeight = 0.928F;
        float pinLookForward = -0.478F;
        float pinLookHeight = 0.440F;
        camForward = Mth.lerp(pounceBlend, camForward, pinCamForward);
        camHeight = Mth.lerp(pounceBlend, camHeight, pinCamHeight) + pounceArc * 0.255F;
        camSide = Mth.lerp(pounceBlend, camSide, 0.010F);
        lookForward = Mth.lerp(pounceBlend, lookForward, pinLookForward);
        lookHeight = Mth.lerp(pounceBlend, lookHeight, pinLookHeight);

        // Tactile jolt as she hits the wet porcelain beneath your hands + jostle while she struggles
        camHeight -= pinImpact * 0.048F;
        camForward -= pinImpact * 0.020F;
        camSide += fightWave * 0.016F;
        camHeight -= Math.abs(fightWave) * 0.009F;

        // Phase 2 -> 3: Keep wider upper-body view during fierce struggle & 6.75s peel so her outer
        // cuff-grabbing, twisting waist & unobstructed stitches all read clearly, then lean closer onto
        // her softening, tear-blurred half-lidded eyes as oxygen runs out.
        float leanClose = smoothstep(6.90F, 10.60F, t)
                * (1.0F - smoothstep(BEAT5_RELEASE_SEC, BEAT5_RISE_START_SEC + 0.35F, t));
        camForward = Mth.lerp(leanClose, camForward, -0.095F);
        camHeight = Mth.lerp(leanClose, camHeight, 0.835F);
        lookForward = Mth.lerp(leanClose, lookForward, FACE_LOOK_FORWARD_REL - CORNER_RETREAT_BLOCKS);
        lookHeight = Mth.lerp(leanClose, lookHeight, FACE_LOOK_HEIGHT);

        // Whisper beat: dip tenderly beside her ear as White Rabbit's warm wet giggle spills out
        camSide += whisperDip * 0.062F;
        camHeight -= whisperDip * 0.028F;
        lookSide += whisperDip * 0.020F;

        // Sticky breathing swell + punishment tightening on player struggle
        camHeight -= breathWave * 0.012F + activeStruggle * 0.018F + chokePulse * 0.006F;
        camForward -= activeStruggle * 0.020F;
        camHeight -= archJolt * 0.014F;

        // Lingering caress beat: tilt softly left to watch your right hand stroke her cooling cheek
        camSide -= lingerActive * 0.028F;
        lookHeight -= lingerActive * 0.012F;

        // Phase 5: wake from the trance and rise cleanly back to standing over her cornered body
        camForward = Mth.lerp(riseAway, camForward, 1.250F);
        camHeight = Mth.lerp(riseAway, camHeight, 1.580F);
        camSide = Mth.lerp(riseAway, camSide, 0.0F);
        lookForward = Mth.lerp(riseAway, lookForward, -0.340F);
        lookHeight = Mth.lerp(riseAway, lookHeight, 0.310F);
        lookSide = Mth.lerp(riseAway, lookSide, 0.0F);

        // Hard non-clipping safety invariant
        float df = camForward - lookForward;
        float dy = camHeight - lookHeight;
        float ds = camSide - lookSide;
        float dist = (float) Math.sqrt(df * df + dy * dy + ds * ds);
        if (dist < MIN_CAMERA_CLEARANCE) {
            float horizSq = df * df + ds * ds;
            float neededDy = (float) Math.sqrt(Math.max(0.0F, MIN_CAMERA_CLEARANCE * MIN_CAMERA_CLEARANCE - horizSq));
            camHeight = lookHeight + Math.max(neededDy, MIN_CAMERA_CLEARANCE * 0.85F);
        }

        // ---------------------------------------------------------------- roll & FOV
        float stalkStepRoll = (stepDip1 - stepDip2) * 1.3F;
        float stalkRoll = (stalkStepRoll + stalkCorner * 3.6F - foreplayClose * 6.8F) * (1.0F - pounceBlend);
        float lockRoll = lockJerk * -3.2F;
        // Sharp, sudden lunge tilt on the high-arc pounce-pin
        float pounceRoll = bell(t, 5.14F, 0.22F) * 8.6F - pinImpact * 4.8F;
        float fightRoll = fightWave * 2.2F;
        float cradleSway = chokeActive * (1.0F - victimFight * 0.65F)
                * (Mth.sin((t - BEAT3_SUFFOCATE_SEC) * 1.15F) * 3.8F
                + Mth.cos((t - BEAT3_SUFFOCATE_SEC) * 2.8F) * activeStruggle * 1.3F);
        float whisperRoll = whisperDip * -5.4F;
        float archRoll = archJolt * 2.8F;
        float lingerRoll = lingerActive * 2.6F;
        float rollDeg = (stalkRoll + lockRoll + pounceRoll + fightRoll + cradleSway
                + whisperRoll + archRoll + lingerRoll) * (1.0F - riseAway);

        float fov = Mth.lerp(stalkCorner, 1.00F, 0.94F);
        fov = Mth.lerp(foreplayClose, fov, 0.91F);
        // Brief speed-rush widen mid-pounce -> snap tight on impact!
        fov += bell(t, 5.12F, 0.19F) * 0.115F;
        fov = Mth.lerp(pounceBlend, fov, 0.94F);
        fov -= pinImpact * 0.060F;
        float chokeFovTarget = Mth.lerp(chokeProgress, 0.935F, 0.880F)
                - whisperDip * 0.025F - activeStruggle * 0.036F - chokePulse * 0.008F;
        float chokeFovWeight = smoothstep(BEAT2_STRUGGLE_PEAK_SEC, BEAT3_SUFFOCATE_SEC, t)
                * (1.0F - smoothstep(BEAT5_RELEASE_SEC, BEAT5_RISE_END_SEC - 0.30F, t));
        fov = Mth.lerp(chokeFovWeight, fov, chokeFovTarget);
        fov = Mth.lerp(riseAway, fov, 0.99F);
        fov = Mth.lerp(smoothstep(BEAT5_RISE_END_SEC, DURATION_SEC, t), fov, 1.00F);

        // ---------------------------------------------------------------- dark-fairytale sensory layers
        float foreplayLid = smoothstep(BEAT0_TOUCH_SEC, BEAT1_LOCK_SEC - 0.12F, t)
                * (1.0F - pounceBlend) * 0.09F;
        float eyelidBase = smoothstep(BEAT2_PEEL_SEC + 0.15F, BEAT3_SUFFOCATE_SEC + 1.20F, t)
                * (1.0F - smoothstep(BEAT5_RELEASE_SEC - 0.10F, BEAT5_RISE_END_SEC - 0.40F, t));
        float eyelidClose = foreplayLid
                + eyelidBase * (0.20F + chokeProgress * 0.14F + whisperDip * 0.14F
                + breathWave * 0.045F + activeStruggle * 0.13F)
                + lingerActive * 0.12F
                + peelFlicker * 0.16F;

        float blushBase = smoothstep(BEAT0_TOUCH_SEC, BEAT3_SUFFOCATE_SEC + 0.50F, t)
                * (1.0F - smoothstep(BEAT4_DEAD_SEC - 0.15F, BEAT5_LINGER_CARESS_SEC + 0.45F, t));
        float blushWarmth = blushBase * (0.20F + victimFight * 0.12F + chokeProgress * 0.35F
                + whisperDip * 0.18F + chokePulse * 0.16F + activeStruggle * 0.18F);

        float blur = pinImpact * 0.52F
                + peelFlicker * 0.42F
                + victimFight * 0.05F
                + chokeActive * (0.02F + chokeProgress * 0.05F + whisperDip * 0.06F + activeStruggle * 0.20F)
                + archJolt * 0.32F;
        blur *= 1.0F - smoothstep(BEAT5_RELEASE_SEC, BEAT5_RISE_END_SEC - 0.20F, t) * 0.90F;

        float veinBase = smoothstep(BEAT2_PEEL_SEC, BEAT3_SUFFOCATE_SEC + 0.70F, t)
                * (1.0F - smoothstep(BEAT4_DEAD_SEC + 0.20F, BEAT5_RELEASE_SEC + 0.30F, t));
        float veinAlpha = veinBase * (0.04F + chokeProgress * 0.07F + activeStruggle * 0.22F + chokePulse * 0.03F);

        float clockBase = smoothstep(BEAT2_PEEL_SEC, BEAT3_SUFFOCATE_SEC + 0.55F, t)
                * (1.0F - smoothstep(BEAT4_DEAD_SEC, BEAT5_LINGER_CARESS_SEC + 0.30F, t));
        float clockAlpha = lockJerk * 0.30F + peelFlicker * 0.38F
                + clockBase * (0.06F + whisperDip * 0.16F + activeStruggle * 0.36F);

        float vignetteDark = smoothstep(BEAT0_CORNERED_SEC, BEAT1_LOCK_SEC, t) * 0.12F
                + smoothstep(BEAT1_LOCK_SEC, BEAT1_PIN_IMPACT_SEC, t) * 0.20F
                + chokeActive * (0.14F + chokeProgress * 0.10F + activeStruggle * 0.12F)
                + lingerActive * 0.16F;
        vignetteDark *= 1.0F - smoothstep(BEAT5_RISE_START_SEC, BEAT5_RISE_END_SEC, t) * 0.84F;

        float pulseShock = lockJerk * 0.36F + pinImpact * 0.68F + peelFlicker * 0.52F
                + chokePulse * (0.20F + activeStruggle * 0.42F)
                + archJolt * 0.62F;

        float afterTremor = smoothstep(BEAT5_RELEASE_SEC, BEAT5_HANDS_GAZE_SEC, t)
                * (1.0F - smoothstep(BEAT5_RISE_END_SEC - 0.30F, DURATION_SEC, t));
        float gripTremor = victimFight * 0.0045F
                + chokeActive * (0.0020F + chokeProgress * 0.0026F + activeStruggle * 0.0090F + chokePulse * 0.0012F)
                + archJolt * 0.0046F
                + afterTremor * 0.0052F;

        boolean forcePeeled = t >= BEAT2_PEEL_SEC;

        // ---------------------------------------------------------------- unstretched gripping lace arms
        ArmPose leftArm = sampleArm(t, LEFT_ARM_KEYS);
        ArmPose rightArm = sampleArm(t, RIGHT_ARM_KEYS);

        float squeezeWeight = smoothstep(BEAT1_PIN_IMPACT_SEC, BEAT2_STRUGGLE_PEAK_SEC + 0.25F, t)
                * (1.0F - smoothstep(BEAT4_DEAD_SEC + 0.30F, BEAT5_LINGER_CARESS_SEC + 0.10F, t));
        float squeezeIn = squeezeWeight * (chokeProgress * 0.008F + activeStruggle * 0.012F + chokePulse * 0.003F);
        float squeezeDown = squeezeWeight * (chokeProgress * 0.007F + activeStruggle * 0.014F + chokePulse * 0.004F);
        float squeezeTwist = squeezeWeight * (activeStruggle * 8.0F + chokePulse * 2.5F);
        // Subtle tactile push-back against her frantic wrist-clawing before overpowering her
        float fightJitter = fightWave * 0.0065F;

        rightArm = new ArmPose(
                rightArm.x() - squeezeIn + fightJitter,
                rightArm.y() - squeezeDown,
                rightArm.z() - squeezeIn * 0.40F,
                rightArm.twistDeg() + squeezeTwist,
                rightArm.elbowFlair(),
                rightArm.alpha());
        leftArm = new ArmPose(
                leftArm.x() + squeezeIn + fightJitter,
                leftArm.y() - squeezeDown,
                leftArm.z() - squeezeIn * 0.40F,
                leftArm.twistDeg() - squeezeTwist,
                leftArm.elbowFlair(),
                leftArm.alpha());

        return new Pose(
                approachBlend,
                camForward,
                camHeight,
                camSide,
                lookForward,
                lookHeight,
                lookSide,
                rollDeg,
                Mth.clamp(fov, 0.72F, 1.22F),
                Mth.clamp(blur, 0.0F, 1.20F),
                Mth.clamp(eyelidClose, 0.0F, 0.56F),
                Mth.clamp(blushWarmth, 0.0F, 0.90F),
                Mth.clamp(veinAlpha, 0.0F, 0.52F),
                Mth.clamp(clockAlpha, 0.0F, 0.65F),
                Mth.clamp(peelFlicker, 0.0F, 1.0F),
                Mth.clamp(vignetteDark, 0.0F, 0.78F),
                Mth.clamp(pulseShock, 0.0F, 1.0F),
                gripTremor,
                forcePeeled,
                struggleWindow,
                leftArm,
                rightArm
        );
    }

    private record ArmKey(float t, float x, float y, float z, float twist, float elbowFlair, float alpha) {}

    private static ArmKey K(float t, float x, float y, float z, float twist, float elbowFlair, float alpha) {
        return new ArmKey(t, x, y, z, twist, elbowFlair, alpha);
    }

    /**
     * Right lace hand:
     * stays hidden while stalking her into the corner -> enters softly to stroke her trembling cheek &
     * trace her jaw -> 4.90s sharp watch-lock -> sudden pounce clamping right onto her throat flank ->
     * holds firmly through her desperate struggle and weakening -> lingers post-death to stroke her cheek.
     */
    private static final ArmKey[] RIGHT_ARM_KEYS = {
            K(2.650F, 0.390F, -0.400F, 0.300F, 12.0F, 0.90F, 0.000F),
            K(3.050F, 0.280F, -0.150F, 0.210F, -2.0F, 0.96F, 0.820F),
            // 3.45..4.05s tender cold-cheek caress along the outer cheek surface (zero eye/mesh poke)
            K(3.450F, 0.168F, 0.066F, 0.088F, -14.0F, 1.00F, 1.000F),
            K(3.950F, 0.160F, 0.072F, 0.082F, -18.0F, 1.00F, 1.000F),
            // 4.25..4.85s glides slowly down her jawline and brushes her throat-guarding trembling hands
            K(4.400F, 0.132F, 0.016F, 0.120F, -8.0F, 1.02F, 1.000F),
            K(4.820F, 0.106F, -0.032F, 0.165F, 2.0F, 1.04F, 1.000F),
            // 4.90s watch-lock -> 4.96..5.38s SUDDEN pounce-clamp onto her supine throat flank
            K(4.960F, 0.100F, -0.016F, 0.100F, 14.0F, 1.08F, 1.000F),
            K(5.380F, 0.064F, -0.022F, 0.008F, 25.0F, 1.18F, 1.000F),
            // Sustained flush grip through fierce struggle -> exhaustion -> final arch
            K(6.750F, 0.060F, -0.024F, 0.004F, 27.0F, 1.18F, 1.000F),
            K(8.200F, 0.056F, -0.026F, 0.002F, 29.0F, 1.20F, 1.000F),
            K(9.950F, 0.054F, -0.028F, 0.000F, 31.0F, 1.22F, 1.000F),
            K(11.550F, 0.052F, -0.030F, -0.002F, 33.0F, 1.22F, 1.000F),
            K(13.100F, 0.048F, -0.034F, -0.004F, 36.0F, 1.24F, 1.000F),
            K(13.800F, 0.056F, -0.026F, 0.004F, 24.0F, 1.16F, 1.000F),
            // Lingering post-death caress across her cooling cheek (outer surface, zero mesh poke)
            K(14.450F, 0.070F, -0.016F, 0.016F, 14.0F, 1.10F, 1.000F),
            K(14.980F, 0.122F, 0.042F, 0.040F, -10.0F, 1.02F, 1.000F),
            K(15.500F, 0.142F, 0.052F, 0.052F, -16.0F, 0.98F, 1.000F),
            // Clean, complete withdrawal as you rise to overlook her still cornered body
            K(16.000F, 0.240F, -0.160F, 0.180F, -6.0F, 0.90F, 0.820F),
            K(16.450F, 0.355F, -0.350F, 0.270F, 4.0F, 0.84F, 0.300F),
            K(16.800F, 0.450F, -0.520F, 0.330F, 10.0F, 0.78F, 0.000F)
    };

    /**
     * Left lace hand:
     * completely hidden during stalk & tender foreplay -> snaps in abruptly during the 0.42s pounce
     * to clamp the left flank of her throat -> withdraws earlier than the right hand after death.
     */
    private static final ArmKey[] LEFT_ARM_KEYS = {
            K(0.000F, -0.430F, -0.470F, 0.330F, -10.0F, 0.85F, 0.000F),
            K(4.880F, -0.415F, -0.455F, 0.320F, -8.0F, 0.90F, 0.000F),
            K(5.060F, -0.240F, -0.210F, 0.150F, -10.0F, 1.05F, 0.820F),
            K(5.380F, -0.066F, -0.024F, 0.008F, -25.0F, 1.18F, 1.000F),
            K(6.750F, -0.060F, -0.026F, 0.004F, -27.0F, 1.18F, 1.000F),
            K(8.200F, -0.057F, -0.028F, 0.002F, -29.0F, 1.20F, 1.000F),
            K(9.950F, -0.055F, -0.030F, 0.000F, -31.0F, 1.22F, 1.000F),
            K(11.550F, -0.053F, -0.032F, -0.002F, -33.0F, 1.22F, 1.000F),
            K(13.100F, -0.049F, -0.036F, -0.004F, -36.0F, 1.24F, 1.000F),
            K(13.800F, -0.058F, -0.028F, 0.004F, -24.0F, 1.16F, 1.000F),
            K(14.450F, -0.090F, -0.054F, 0.032F, -12.0F, 1.08F, 1.000F),
            K(15.050F, -0.220F, -0.210F, 0.160F, 2.0F, 0.94F, 0.820F),
            K(15.650F, -0.360F, -0.400F, 0.270F, 6.0F, 0.84F, 0.260F),
            K(16.100F, -0.440F, -0.520F, 0.320F, 4.0F, 0.80F, 0.000F)
    };

    private static ArmPose sampleArm(float t, ArmKey[] keys) {
        if (t <= keys[0].t()) {
            ArmKey k = keys[0];
            return new ArmPose(k.x(), k.y(), k.z(), k.twist(), k.elbowFlair(), k.alpha());
        }
        int last = keys.length - 1;
        if (t >= keys[last].t()) {
            ArmKey k = keys[last];
            return new ArmPose(k.x(), k.y(), k.z(), k.twist(), k.elbowFlair(), k.alpha());
        }
        for (int i = 0; i < last; i++) {
            ArmKey a = keys[i];
            ArmKey b = keys[i + 1];
            if (t <= b.t()) {
                float span = Math.max(1.0E-5F, b.t() - a.t());
                float u = Mth.clamp((t - a.t()) / span, 0.0F, 1.0F);
                u = u * u * (3.0F - 2.0F * u);
                return new ArmPose(
                        Mth.lerp(u, a.x(), b.x()),
                        Mth.lerp(u, a.y(), b.y()),
                        Mth.lerp(u, a.z(), b.z()),
                        Mth.lerp(u, a.twist(), b.twist()),
                        Mth.lerp(u, a.elbowFlair(), b.elbowFlair()),
                        Mth.lerp(u, a.alpha(), b.alpha())
                );
            }
        }
        ArmKey k = keys[last];
        return new ArmPose(k.x(), k.y(), k.z(), k.twist(), k.elbowFlair(), k.alpha());
    }

    public static float smoothstep(float edge0, float edge1, float x) {
        if (edge1 <= edge0) return x >= edge1 ? 1.0F : 0.0F;
        float u = Mth.clamp((x - edge0) / (edge1 - edge0), 0.0F, 1.0F);
        return u * u * (3.0F - 2.0F * u);
    }

    public static float bell(float x, float center, float halfWidth) {
        if (halfWidth <= 0.0F) return 0.0F;
        float d = (x - center) / halfWidth;
        if (Math.abs(d) >= 1.0F) return 0.0F;
        float c = Mth.cos(d * Mth.HALF_PI);
        return c * c;
    }

    private PastRabbitStrangleTimeline() {}
}
