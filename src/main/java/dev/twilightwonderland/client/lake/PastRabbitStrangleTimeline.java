package dev.twilightwonderland.client.lake;

import net.minecraft.util.Mth;

/**
 * Pure deterministic timeline for the Embodied Vessel Hijack / Past Rabbit Strangulation cinematic.
 * Zero jumpscare, zero clipping (strict camera-to-face clearance >= 0.48 blocks throughout),
 * and smooth anti-control resistance scaling so trying to pull back only drives the lace-sleeved
 * hands deeper onto her stitched throat.
 *
 * All durations are in seconds (total 10.80s = 216 server ticks).
 */
public final class PastRabbitStrangleTimeline {
    public static final float DURATION_SEC = 10.80F;
    public static final int DURATION_TICKS = 216;

    public static final float BEAT0_LOCK_SEC = 0.45F;
    public static final float BEAT1_POUNCE_SEC = 0.85F;
    public static final float BEAT1_IMPACT_SEC = 1.45F;
    public static final float BEAT2_GRIP_SEC = 1.75F;
    public static final float BEAT2_PEEL_SEC = 2.05F;
    public static final float BEAT2_PEEL_END_SEC = 2.35F;
    public static final float STRUGGLE_START_SEC = 2.45F;
    public static final float BEAT3_CHOKE_SEC = 3.10F;
    public static final float BEAT3_LAUGH_SEC = 5.05F;
    public static final float BEAT3_SNAP_SEC = 6.90F;
    public static final float BEAT4_DEAD_SEC = 7.40F;
    public static final int KILL_SETTLE_TICKS = 148;
    public static final float BEAT4_RELEASE_SEC = 8.40F;
    public static final int DISSOLVE_START_TICKS = 172;
    public static final float BEAT4_HANDS_GAZE_SEC = 9.35F;

    /** Minimum 3D clearance between camera eye and Past Rabbit's pinned face/throat anchor. */
    public static final float MIN_CAMERA_CLEARANCE = 0.48F;

    public record ArmPose(
            float x,
            float y,
            float z,
            float rotXDeg,
            float rotYDeg,
            float rotZDeg
    ) {}

    public record Pose(
            float approachBlend,      // 0 = player's initial eye, 1 = anchored strangle rig
            float camForwardDist,     // blocks along +frontDir (rabbit -> player side)
            float camHeight,          // blocks above rabbitPos.y
            float lookForwardOffset,  // target look point along +frontDir from rabbitPos
            float lookHeight,         // target look point above rabbitPos.y
            float rollDeg,            // camera roll in degrees
            float fovScale,           // FOV multiplier
            float blurStrength,       // GPU defocus / chromatic split (GuillotinePostEffect)
            float veinAlpha,          // VEIN_VIGNETTE arterial capillary alpha
            float clockAlpha,         // faint 00:00 dark crimson dial phantom alpha
            float peelFlickerAlpha,   // brief 0.30s crimson-black water-ripple peel transition
            float vignetteDarkAlpha,  // cold claustrophobic underwater vignette
            float pulseShock,         // heartbeat / chest-clock rhythmic surge
            float gripTremor,         // fine high-frequency hand tremble amplitude
            boolean forcePeeled,      // forces sea_bunny_peeled.png once hands clamp onto throat
            boolean struggleWindow,   // true while anti-control resistance is actively armed
            ArmPose leftArm,
            ArmPose rightArm
    ) {
        /** Computes exact 3D distance in blocks between the pinned camera and her face/neck anchor. */
        public float cameraToTargetDistance() {
            float df = camForwardDist - lookForwardOffset;
            float dy = camHeight - lookHeight;
            return (float) Math.hypot(df, dy);
        }
    }

    public static Pose sample(float tSec, float struggleLevel) {
        float t = Mth.clamp(tSec, 0.0F, DURATION_SEC);
        float struggle = Mth.clamp(struggleLevel, 0.0F, 1.0F);
        boolean struggleWindow = t >= STRUGGLE_START_SEC && t < BEAT4_DEAD_SEC;
        float activeStruggle = struggleWindow ? struggle : struggle * (1.0F - smoothstep(BEAT4_DEAD_SEC, BEAT4_DEAD_SEC + 0.55F, t));

        // 1. Camera rig framing (relative to rabbitPos & frontDir pointing toward player)
        float approachBlend = smoothstep(0.0F, 0.72F, t);

        // Beat 0 (0.00 - 0.85): gentle leaning closer to soothe her
        float b0Lean = smoothstep(0.0F, BEAT1_POUNCE_SEC, t);
        float camForward = Mth.lerp(b0Lean, 0.96F, 0.64F);
        float camHeight = Mth.lerp(b0Lean, 1.24F, 1.04F);
        float lookForward = 0.0F;
        float lookHeight = 0.76F;

        // Beat 1 (0.85 - 1.75): violent pounce & slamming her onto the wet tiles
        float pounce = smoothstep(BEAT1_POUNCE_SEC, BEAT1_IMPACT_SEC, t);
        float settlePin = smoothstep(BEAT1_IMPACT_SEC, BEAT2_GRIP_SEC, t);
        camForward = Mth.lerp(pounce, camForward, 0.14F);
        camHeight = Mth.lerp(pounce, camHeight, 0.86F);
        lookForward = Mth.lerp(pounce, lookForward, -0.20F);
        lookHeight = Mth.lerp(pounce, lookHeight, 0.32F);

        // Slight heavy impact recoil bounce right at 1.45s
        float impactBounce = bell(t, BEAT1_IMPACT_SEC, 0.18F);
        camHeight -= impactBounce * 0.055F;

        // Beat 2 (1.75 - 3.10): forcing her arms apart and leaning closer as hands clamp on her throat
        float clampPress = smoothstep(BEAT2_GRIP_SEC + 0.20F, BEAT3_CHOKE_SEC, t);
        camHeight -= clampPress * 0.06F;
        camForward = Mth.lerp(settlePin, camForward, 0.13F);

        // Beat 3 (3.10 - 7.40): relentless downward pressure + anti-control struggle surge
        float chokeProgress = smoothstep(BEAT3_CHOKE_SEC, BEAT4_DEAD_SEC, t);
        float chokeActive = smoothstep(BEAT3_CHOKE_SEC - 0.25F, BEAT3_CHOKE_SEC + 0.15F, t)
                * (1.0F - smoothstep(BEAT4_DEAD_SEC - 0.15F, BEAT4_DEAD_SEC + 0.15F, t));
        // Rhythmic pulse pressure — accelerates slightly when player struggles
        float pulseFreq = 6.2F + activeStruggle * 4.5F;
        float chokePulse = chokeActive * Math.max(0.0F, Mth.sin((t - BEAT3_CHOKE_SEC) * pulseFreq));
        camHeight -= chokeProgress * 0.025F + activeStruggle * 0.065F + chokePulse * 0.014F;

        // Beat 4 (7.40 - 10.80): dead stillness -> elegant withdrawal -> staring down at own trembling hands
        float riseAway = smoothstep(BEAT4_RELEASE_SEC, BEAT4_HANDS_GAZE_SEC + 0.65F, t);
        float gazeHands = smoothstep(BEAT4_HANDS_GAZE_SEC, 9.95F, t)
                * (1.0F - smoothstep(10.45F, DURATION_SEC, t));
        camForward = Mth.lerp(riseAway, camForward, 0.34F);
        camHeight = Mth.lerp(riseAway, camHeight, 1.02F);
        lookForward = Mth.lerp(riseAway, lookForward, -0.06F);
        lookHeight = Mth.lerp(riseAway, lookHeight, 0.44F);
        // Dip look target slightly closer/lower while inspecting your own trembling hands
        lookForward += gazeHands * 0.18F;
        lookHeight -= gazeHands * 0.08F;

        // Hard non-clipping safety invariant: camera eye ALWAYS stays >= MIN_CAMERA_CLEARANCE from target
        float df = camForward - lookForward;
        float dy = camHeight - lookHeight;
        float dist = (float) Math.hypot(df, dy);
        if (dist < MIN_CAMERA_CLEARANCE) {
            float neededDy = (float) Math.sqrt(Math.max(0.0F, MIN_CAMERA_CLEARANCE * MIN_CAMERA_CLEARANCE - df * df));
            camHeight = lookHeight + Math.max(neededDy, MIN_CAMERA_CLEARANCE);
        }

        // 2. Camera Roll & FOV
        float lockJerk = bell(t, BEAT0_LOCK_SEC + 0.04F, 0.12F);
        float lungeRoll = bell(t, 1.15F, 0.32F) * 11.0F - bell(t, BEAT1_IMPACT_SEC + 0.08F, 0.24F) * 6.0F;
        float chokeRoll = chokeActive * (Mth.sin(t * 9.5F) * (0.45F + activeStruggle * 1.15F)
                + Mth.cos(t * 17.0F) * activeStruggle * 0.45F);
        float snapJolt = bell(t, BEAT3_SNAP_SEC, 0.14F) * -3.4F;
        float rollDeg = lockJerk * -2.2F + lungeRoll + chokeRoll + snapJolt;

        float fov = Mth.lerp(b0Lean, 1.00F, 0.92F);
        float lungeFov = bell(t, 1.12F, 0.28F);
        fov = Mth.lerp(lungeFov, fov, 1.16F);
        float impactFov = smoothstep(1.30F, BEAT1_IMPACT_SEC + 0.08F, t)
                * (1.0F - smoothstep(BEAT1_IMPACT_SEC + 0.12F, BEAT2_GRIP_SEC + 0.20F, t));
        fov = Mth.lerp(impactFov, fov, 0.82F);
        float chokeFovTarget = Mth.lerp(chokeProgress, 0.85F, 0.76F) - activeStruggle * 0.045F - chokePulse * 0.015F;
        float chokeFovWeight = smoothstep(BEAT2_GRIP_SEC, BEAT3_CHOKE_SEC, t) * (1.0F - riseAway);
        fov = Mth.lerp(chokeFovWeight, fov, chokeFovTarget);
        fov = Mth.lerp(riseAway, fov, 0.96F);
        fov = Mth.lerp(smoothstep(10.35F, DURATION_SEC, t), fov, 1.00F);

        // 3. Sensory overlays (GPU defocus, arterial veins, 00:00 dial phantom, peel ripple flicker)
        float peelFlicker = bell(t, (BEAT2_PEEL_SEC + BEAT2_PEEL_END_SEC) * 0.5F, 0.16F);
        float blur = impactBounce * 0.95F
                + peelFlicker * 0.78F
                + chokeActive * (0.18F + chokeProgress * 0.20F + activeStruggle * 0.34F)
                + bell(t, BEAT3_SNAP_SEC, 0.24F) * 0.55F;

        float veinBase = smoothstep(BEAT2_GRIP_SEC, BEAT3_CHOKE_SEC + 0.40F, t)
                * (1.0F - smoothstep(BEAT4_DEAD_SEC + 0.30F, BEAT4_RELEASE_SEC + 0.90F, t));
        float veinAlpha = veinBase * (0.34F + chokeProgress * 0.38F + activeStruggle * 0.26F + chokePulse * 0.10F);

        float clockBase = smoothstep(BEAT3_CHOKE_SEC - 0.15F, BEAT3_CHOKE_SEC + 0.90F, t)
                * (1.0F - smoothstep(BEAT4_DEAD_SEC + 0.10F, BEAT4_RELEASE_SEC + 0.65F, t));
        float clockAlpha = clockBase * (0.16F + chokeProgress * 0.24F + activeStruggle * 0.36F);

        float vignetteDark = smoothstep(BEAT0_LOCK_SEC, BEAT1_IMPACT_SEC, t) * 0.42F
                + chokeActive * (0.18F + activeStruggle * 0.16F);
        vignetteDark *= (1.0F - smoothstep(BEAT4_HANDS_GAZE_SEC, DURATION_SEC, t) * 0.85F);

        float pulseShock = bell(t, BEAT0_LOCK_SEC, 0.16F) * 0.35F
                + impactBounce * 0.55F
                + peelFlicker * 0.48F
                + chokePulse * (0.28F + activeStruggle * 0.45F)
                + bell(t, BEAT3_SNAP_SEC, 0.22F) * 0.62F;

        float gripTremor = chokeActive * (0.0045F + chokeProgress * 0.0040F + activeStruggle * 0.0115F)
                + gazeHands * 0.0042F;

        boolean forcePeeled = t >= BEAT2_PEEL_SEC;

        // 4. First-person lace-sleeved arm choreography (Left & Right)
        ArmPose leftArm = sampleLeftArm(t, chokeProgress, chokePulse, activeStruggle, gazeHands);
        ArmPose rightArm = sampleRightArm(t, chokeProgress, chokePulse, activeStruggle, gazeHands);

        return new Pose(
                approachBlend,
                camForward,
                camHeight,
                lookForward,
                lookHeight,
                rollDeg,
                Mth.clamp(fov, 0.68F, 1.24F),
                Mth.clamp(blur, 0.0F, 1.35F),
                Mth.clamp(veinAlpha, 0.0F, 0.96F),
                Mth.clamp(clockAlpha, 0.0F, 0.88F),
                Mth.clamp(peelFlicker, 0.0F, 1.0F),
                Mth.clamp(vignetteDark, 0.0F, 0.82F),
                Mth.clamp(pulseShock, 0.0F, 1.0F),
                gripTremor,
                forcePeeled,
                struggleWindow,
                leftArm,
                rightArm
        );
    }

    private static ArmPose sampleRightArm(float t, float chokeProg, float chokePulse, float struggle, float gazeHands) {
        // Waypoint 0: Gentle soothing reach forward (0.00 - 0.45s)
        float reach = smoothstep(0.0F, BEAT0_LOCK_SEC - 0.04F, t);
        float x = Mth.lerp(reach, 0.44F, 0.15F);
        float y = Mth.lerp(reach, -0.52F, -0.18F);
        float z = Mth.lerp(reach, -0.68F, -0.56F);
        float rx = Mth.lerp(reach, 12.0F, 22.0F);
        float ry = Mth.lerp(reach, 14.0F, 16.0F);
        float rz = Mth.lerp(reach, 26.0F, 34.0F);

        // Waypoint 1: Sudden clockwork wrist lock & iron-clamp stance (0.45 - 0.85s)
        float lock = smoothstep(BEAT0_LOCK_SEC, BEAT0_LOCK_SEC + 0.18F, t);
        x = Mth.lerp(lock, x, 0.19F);
        y = Mth.lerp(lock, y, -0.22F);
        z = Mth.lerp(lock, z, -0.54F);
        rx = Mth.lerp(lock, rx, 34.0F);
        ry = Mth.lerp(lock, ry, 26.0F);
        rz = Mth.lerp(lock, rz, 52.0F);

        // Waypoint 2: Pounce slam thrust (0.85 - 1.75s)
        float thrust = smoothstep(BEAT1_POUNCE_SEC, 1.32F, t);
        x = Mth.lerp(thrust, x, 0.25F);
        y = Mth.lerp(thrust, y, -0.27F);
        z = Mth.lerp(thrust, z, -0.49F);
        rx = Mth.lerp(thrust, rx, 30.0F);
        rz = Mth.lerp(thrust, rz, 46.0F);

        // Waypoint 3: Pry apart her forearms, then clamp onto her throat (1.75 - 2.35s)
        float pry = bell(t, 1.88F, 0.18F);
        float clamp = smoothstep(BEAT2_GRIP_SEC + 0.12F, 2.38F, t);
        x = Mth.lerp(clamp, x, 0.105F) + pry * 0.08F;
        y = Mth.lerp(clamp, y, -0.255F) + pry * 0.025F;
        z = Mth.lerp(clamp, z, -0.54F);
        rx = Mth.lerp(clamp, rx, 39.0F);
        ry = Mth.lerp(clamp, ry, 28.0F);
        rz = Mth.lerp(clamp, rz, 58.0F) - pry * 14.0F;

        // Waypoint 4: Sustained crushing strangulation + anti-control deeper squeeze (2.40 - 7.40s)
        float chokeActive = smoothstep(2.38F, BEAT3_CHOKE_SEC, t)
                * (1.0F - smoothstep(BEAT4_DEAD_SEC, BEAT4_RELEASE_SEC, t));
        x -= chokeActive * (chokeProg * 0.012F + struggle * 0.018F);
        y -= chokeActive * (chokeProg * 0.022F + struggle * 0.052F + chokePulse * 0.016F);
        z -= chokeActive * (struggle * 0.024F + chokePulse * 0.010F);
        rx += chokeActive * (struggle * 8.0F + chokePulse * 3.5F);
        rz += chokeActive * (struggle * 5.0F);

        // Waypoint 5: Fastidious graceful release (8.40 - 9.35s)
        float release = smoothstep(BEAT4_RELEASE_SEC, BEAT4_HANDS_GAZE_SEC, t);
        x = Mth.lerp(release, x, 0.34F);
        y = Mth.lerp(release, y, -0.44F);
        z = Mth.lerp(release, z, -0.64F);
        rx = Mth.lerp(release, rx, 16.0F);
        ry = Mth.lerp(release, ry, 14.0F);
        rz = Mth.lerp(release, rz, 34.0F);

        // Waypoint 6: Trembling hands held up in view as gaze drops to them (9.35 - 10.80s)
        x = Mth.lerp(gazeHands, x, 0.21F);
        y = Mth.lerp(gazeHands, y, -0.24F);
        z = Mth.lerp(gazeHands, z, -0.57F);
        rx = Mth.lerp(gazeHands, rx, 20.0F);
        ry = Mth.lerp(gazeHands, ry, 12.0F);
        rz = Mth.lerp(gazeHands, rz, 28.0F);

        // Smooth exit downward right at the end (10.45 - 10.80s)
        float exit = smoothstep(10.45F, DURATION_SEC, t);
        y = Mth.lerp(exit, y, -0.78F);
        x = Mth.lerp(exit, x, 0.50F);

        return new ArmPose(x, y, z, rx, ry, rz);
    }

    private static ArmPose sampleLeftArm(float t, float chokeProg, float chokePulse, float struggle, float gazeHands) {
        // Hidden off lower-left during the gentle reach (0.00 - 0.45s), then violently snaps up!
        float snapUp = smoothstep(BEAT0_LOCK_SEC, BEAT0_LOCK_SEC + 0.24F, t);
        float x = Mth.lerp(snapUp, -0.66F, -0.19F);
        float y = Mth.lerp(snapUp, -0.88F, -0.23F);
        float z = Mth.lerp(snapUp, -0.72F, -0.54F);
        float rx = Mth.lerp(snapUp, 8.0F, 34.0F);
        float ry = Mth.lerp(snapUp, -10.0F, -26.0F);
        float rz = Mth.lerp(snapUp, -24.0F, -52.0F);

        // Pounce thrust (0.85 - 1.75s)
        float thrust = smoothstep(BEAT1_POUNCE_SEC, 1.32F, t);
        x = Mth.lerp(thrust, x, -0.25F);
        y = Mth.lerp(thrust, y, -0.27F);
        z = Mth.lerp(thrust, z, -0.49F);
        rx = Mth.lerp(thrust, rx, 30.0F);
        rz = Mth.lerp(thrust, rz, -46.0F);

        // Pry apart & clamp onto throat (1.75 - 2.35s)
        float pry = bell(t, 1.88F, 0.18F);
        float clamp = smoothstep(BEAT2_GRIP_SEC + 0.12F, 2.38F, t);
        x = Mth.lerp(clamp, x, -0.105F) - pry * 0.08F;
        y = Mth.lerp(clamp, y, -0.255F) + pry * 0.025F;
        z = Mth.lerp(clamp, z, -0.54F);
        rx = Mth.lerp(clamp, rx, 39.0F);
        ry = Mth.lerp(clamp, ry, -28.0F);
        rz = Mth.lerp(clamp, rz, -58.0F) + pry * 14.0F;

        // Sustained strangulation + anti-control deeper squeeze
        float chokeActive = smoothstep(2.38F, BEAT3_CHOKE_SEC, t)
                * (1.0F - smoothstep(BEAT4_DEAD_SEC, BEAT4_RELEASE_SEC, t));
        x += chokeActive * (chokeProg * 0.012F + struggle * 0.018F);
        y -= chokeActive * (chokeProg * 0.022F + struggle * 0.052F + chokePulse * 0.016F);
        z -= chokeActive * (struggle * 0.024F + chokePulse * 0.010F);
        rx += chokeActive * (struggle * 8.0F + chokePulse * 3.5F);
        rz -= chokeActive * (struggle * 5.0F);

        // Fastidious release (8.40 - 9.35s)
        float release = smoothstep(BEAT4_RELEASE_SEC, BEAT4_HANDS_GAZE_SEC, t);
        x = Mth.lerp(release, x, -0.34F);
        y = Mth.lerp(release, y, -0.44F);
        z = Mth.lerp(release, z, -0.64F);
        rx = Mth.lerp(release, rx, 16.0F);
        ry = Mth.lerp(release, ry, -14.0F);
        rz = Mth.lerp(release, rz, -34.0F);

        // Trembling hands held up in view (9.35 - 10.80s)
        x = Mth.lerp(gazeHands, x, -0.21F);
        y = Mth.lerp(gazeHands, y, -0.24F);
        z = Mth.lerp(gazeHands, z, -0.57F);
        rx = Mth.lerp(gazeHands, rx, 20.0F);
        ry = Mth.lerp(gazeHands, ry, -12.0F);
        rz = Mth.lerp(gazeHands, rz, -28.0F);

        float exit = smoothstep(10.45F, DURATION_SEC, t);
        y = Mth.lerp(exit, y, -0.78F);
        x = Mth.lerp(exit, x, -0.50F);

        return new ArmPose(x, y, z, rx, ry, rz);
    }

    public static float smoothstep(float edge0, float edge1, float x) {
        if (edge1 <= edge0) return x >= edge1 ? 1.0F : 0.0F;
        float u = Mth.clamp((x - edge0) / (edge1 - edge0), 0.0F, 1.0F);
        return u * u * (3.0F - 2.0F * u);
    }

    public static float bell(float t, float center, float halfWidth) {
        if (halfWidth <= 0.0F) return 0.0F;
        float d = Math.abs(t - center) / halfWidth;
        if (d >= 1.0F) return 0.0F;
        float u = 1.0F - d;
        return u * u * (3.0F - 2.0F * u);
    }

    private PastRabbitStrangleTimeline() {}
}
