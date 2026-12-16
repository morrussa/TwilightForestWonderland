package dev.twilightwonderland.lake;

/**
 * Pure deterministic rules governing the Past Rabbit ("海兔子 / 过去兔", 23:59):
 * manifestation thresholds (hidden from the Zero-Hour White Rabbit), silent dissolution,
 * low-SEN cognitive texture peeling, keepsake qualification, and Black-Souls-style slaying aftermath.
 */
public final class PastRabbitLogic {
    public static final int PEEL_GAZE_TICKS = 60;          // 3 seconds of quiet close gaze
    public static final double PEEL_MAX_DISTANCE = 5.5D;
    public static final double PEEL_MAX_DIST_SQ = PEEL_MAX_DISTANCE * PEEL_MAX_DISTANCE;
    public static final int ANCHOR_SEN_CEILING = 25;
    public static final int KEEPSAKE_MIN_LAKE_NOTES = 2;

    public static final int SLAY_BOND_GAIN = 15;
    public static final int SLAY_SEN_DROP = 25;
    public static final int SLAY_APPLAUSE_DELAY_TICKS = 80; // 4 seconds after silent collapse

    public static final int STRANGLE_BOND_GAIN = 20;
    public static final int STRANGLE_SEN_DROP = 35;
    /**
     * 3.0s after the 18.40s (368t) cinematic ends, measured from the 13.80s (276t) kill-settle tick:
     * the remaining (368 - 276) = 92 ticks of cinematic + 60 ticks of dead silence = 152 ticks.
     */
    public static final int STRANGLE_WHISPER_DELAY_TICKS = 152;
    /** 4.0s after the self-whisper: 152 + 80 = 232 ticks after the kill-settle tick (7s after the cutscene). */
    public static final int STRANGLE_VOICE_DELAY_TICKS = 232;

    public static final int PAST_WATCH_MUTE_TICKS = 1200;     // 60 seconds outside 00:00
    public static final int PAST_WATCH_COOLDOWN_TICKS = 2400; // 120 seconds cooldown

    public static final float MAX_TURN_WAIST_DEG = 30.0F;
    public static final float MAX_TURN_BODY_DEG = 42.0F;
    public static final float MAX_TURN_HEAD_DEG = 74.0F;
    public static final float MAX_TURN_TOTAL_DEG = MAX_TURN_WAIST_DEG + MAX_TURN_BODY_DEG + MAX_TURN_HEAD_DEG;

    public static final float MAX_RECOIL_WAIST_DEG = 20.0F;
    public static final float MAX_RECOIL_BODY_DEG = 32.0F;
    public static final float MAX_RECOIL_HEAD_DEG = 60.0F;
    public static final float MAX_RECOIL_TOTAL_DEG = MAX_RECOIL_WAIST_DEG + MAX_RECOIL_BODY_DEG + MAX_RECOIL_HEAD_DEG;

    private PastRabbitLogic() {}

    /**
     * Resolves a wrapped viewer relative yaw in (-180, 180] with back-midline hysteresis so standing
     * directly behind her never causes her head/torso to snap-flip between left and right shoulders.
     */
    public static TurnTargets computeLookBackTargets(
            float wrappedRelYawDeg,
            float rawPitchDeg,
            int previousTurnSide,
            boolean attentive,
            boolean fearfulGlance) {
        int side = previousTurnSide >= 0 ? 1 : -1;
        float absYaw = Math.abs(wrappedRelYawDeg);
        // Only flip preferred shoulder when viewer clearly moves out of the rear dead-zone (< 135 deg)
        // and is not dead-ahead (> 12 deg).
        if (absYaw > 12.0F && absYaw < 135.0F) {
            side = wrappedRelYawDeg >= 0.0F ? 1 : -1;
        }

        if (!attentive && !fearfulGlance) {
            return new TurnTargets(0.0F, 0.0F, 0.0F, 0.0F, side);
        }

        float effectiveYaw = absYaw >= 135.0F ? side * absYaw : wrappedRelYawDeg;
        float maxWaist = fearfulGlance ? MAX_RECOIL_WAIST_DEG : MAX_TURN_WAIST_DEG;
        float maxBody = fearfulGlance ? MAX_RECOIL_BODY_DEG : MAX_TURN_BODY_DEG;
        float maxHead = fearfulGlance ? MAX_RECOIL_HEAD_DEG : MAX_TURN_HEAD_DEG;
        float maxTotal = maxWaist + maxBody + maxHead;

        float clamped = Math.max(-maxTotal, Math.min(maxTotal, effectiveYaw));
        float sign = clamped < 0.0F ? -1.0F : 1.0F;
        float mag = Math.abs(clamped);

        // Progressive recruitment: small angles move head first; deeper rear angles recruit upper body and seated hips.
        float headMag = Math.min(maxHead, mag * 0.72F);
        float remAfterHead = Math.max(0.0F, mag - headMag);
        float bodyMag = Math.min(maxBody, remAfterHead * 0.72F);
        float waistMag = Math.min(maxWaist, Math.max(0.0F, remAfterHead - bodyMag));
        // Distribute any leftover capacity back into body/head so total tracks mag cleanly up to maxTotal
        float deficit = mag - (headMag + bodyMag + waistMag);
        if (deficit > 1.0E-4F) {
            float addBody = Math.min(deficit, maxBody - bodyMag);
            bodyMag += addBody;
            deficit -= addBody;
            float addHead = Math.min(deficit, maxHead - headMag);
            headMag += addHead;
            deficit -= addHead;
            waistMag = Math.min(maxWaist, waistMag + deficit);
        }

        float pitchMin = fearfulGlance ? -14.0F : -20.0F;
        float pitchMax = fearfulGlance ? 20.0F : 26.0F;
        float pitch = Math.max(pitchMin, Math.min(pitchMax, rawPitchDeg));
        return new TurnTargets(sign * waistMag, sign * bodyMag, sign * headMag, pitch, side);
    }

    public record TurnTargets(float waistYawDeg, float bodyYawDeg, float headYawDeg, float headPitchDeg, int turnSide) {}

    /**
     * She only appears inside a lighthouse-free Sunken Sanctum sub-floor vault when the Zero-Hour
     * White Rabbit is NOT manifested in the world, and the player has slipped past 00:00's surveillance
     * via Batch 115 sedation, Future Rabbit meltdown, Embodiment (wearing White Rabbit's vessel),
     * or the Zero-Hour Ballast Charm anchoring SEN deep underwater.
     */
    public static boolean canManifestForPlayer(
            boolean inSanctumVault,
            boolean whiteRabbitManifested,
            boolean pastRabbitSlain,
            boolean sedated,
            boolean rewinding,
            boolean embodied,
            boolean anchorEquipped,
            int sen,
            int lowSenThreshold) {
        if (!inSanctumVault || pastRabbitSlain) return false;
        if (whiteRabbitManifested) return false;
        if (sedated || rewinding || embodied) return true;
        return anchorEquipped && sen <= Math.min(ANCHOR_SEN_CEILING, lowSenThreshold);
    }

    /**
     * Once manifested naturally, she silently dissolves into bubbles if the Zero-Hour White Rabbit
     * is summoned into the room, the player leaves range, or her owner slays her.
     * Debug-summoned instances still dissolve if White Rabbit manifests right beside them unless
     * kept strictly for solo observation.
     */
    public static boolean shouldDissolve(
            boolean debugSummoned,
            boolean whiteRabbitManifested,
            boolean pastRabbitSlain,
            boolean ownerAvailable,
            boolean stillInVault,
            boolean conditionHeld) {
        if (pastRabbitSlain || !ownerAvailable) return true;
        if (whiteRabbitManifested) return true;
        if (debugSummoned) return false;
        return !stillInVault || !conditionHeld;
    }

    /**
     * Saya-no-Uta cognitive peel: zero jumpscare — when the player stares closely at her
     * at Low SEN for at least 3 uninterrupted seconds, the fairytale blush and clear eyes
     * quietly peel back to drowned pallor, salt-glazed irises, throat suture, and the 23:59 dial.
     */
    public static boolean shouldPeelTexture(int sen, int lowSenThreshold, int gazeTicks, double distanceSq) {
        return sen <= lowSenThreshold
                && gazeTicks >= PEEL_GAZE_TICKS
                && distanceSq <= PEEL_MAX_DIST_SQ;
    }

    /**
     * Grants the 23:59 Rusting Watch and Case Note -01 once the player has either brought her
     * Foam-Voice Locket or archived at least 2 soaked Ward-115 lake records.
     */
    public static boolean canGrantKeepsake(boolean alreadyClaimed, boolean hasLocket, int recordedLakeNotes) {
        return !alreadyClaimed && (hasLocket || recordedLakeNotes >= KEEPSAKE_MIN_LAKE_NOTES);
    }

    /**
     * Pure check for whether an interaction while wearing the Zero-Hour White Rabbit's vessel counts as
     * a gentle/friendly gesture (empty hand, crouching empty hand, flowers, feather, treats, locket,
     * soaked case notes, or 23:59 relics) that triggers the vessel-hijack strangulation scene.
     */
    public static boolean isFriendlyVesselGesture(
            boolean emptyHand,
            boolean flower,
            boolean feather,
            boolean careItem,
            boolean drownedLocket,
            boolean soakedCaseNote,
            boolean pastRelic) {
        return emptyHand || flower || feather || careItem || drownedLocket || soakedCaseNote || pastRelic;
    }
}
