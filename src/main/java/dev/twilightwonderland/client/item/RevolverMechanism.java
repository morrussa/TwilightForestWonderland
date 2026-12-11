package dev.twilightwonderland.client.item;

import net.minecraft.util.Mth;

/**
 * Mechanical state of the hammer, trigger, and spent-casing ejection during opening.
 * Angles are in degrees around item +Z (positive cocks the hammer back; negative pulls the trigger).
 */
final class RevolverMechanism {
    static final float HAMMER_COCKED = 24.0F;
    static final float TRIGGER_PULLED = -22.0F;
    static final float HAMMER_PIVOT_X = (3.28F - 8.0F) / 16.0F;
    static final float HAMMER_PIVOT_Y = (10.50F - 8.0F) / 16.0F;
    static final float TRIGGER_PIVOT_X = (6.02F - 8.0F) / 16.0F;
    static final float TRIGGER_PIVOT_Y = (8.10F - 8.0F) / 16.0F;

    record State(float hammerDegrees, float triggerDegrees) {
        static final State REST = new State(0.0F, 0.0F);
    }

    /** Ejection state of a spent casing during reload opening: axial slide in cylinder space + view-space gravity drop. */
    record Ejection(boolean visible, float slideX, float viewDropY, float viewDriftX, float tumbleDegrees) {
        static final Ejection NONE = new Ejection(false, 0.0F, 0.0F, 0.0F, 0.0F);
    }

    static State sample(boolean hasRounds, float open, float shotAge, float dryAge, float inward, float time) {
        float hammer;
        float trigger = 0.0F;

        if (shotAge >= 0.0F && shotAge < 11.5F) {
            // Hammer slams flat onto the firing pin at ignition, then re-cocks deliberately if rounds remain.
            if (shotAge < 0.7F) {
                float bite = Mth.sin(Mth.PI * (shotAge / 0.7F));
                hammer = -3.0F * bite;
            } else if (shotAge < 5.0F || !hasRounds) {
                hammer = 0.0F;
            } else {
                float t = Mth.clamp((shotAge - 5.0F) / 5.2F, 0.0F, 1.0F);
                float cock = smoother(t);
                // Crisp mechanical sear settle at the top of the stroke.
                float sear = Mth.sin(Mth.PI * Mth.clamp((shotAge - 9.2F) / 1.8F, 0.0F, 1.0F));
                hammer = HAMMER_COCKED * cock + 2.5F * sear;
            }
            if (shotAge < 5.5F) {
                float release = smooth((shotAge - 1.5F) / 4.0F);
                trigger = TRIGGER_PULLED * (1.0F - release);
            }
        } else if (dryAge >= 0.0F && dryAge < RevolverRecoil.DRY_TICKS) {
            // Double-action click: quick pull back, hard snap down onto the empty chamber.
            if (dryAge < 0.85F) {
                hammer = 21.0F * smooth(dryAge / 0.85F);
            } else if (dryAge < 1.35F) {
                hammer = Mth.lerp((dryAge - 0.85F) / 0.50F, 21.0F, -2.5F);
            } else {
                hammer = Mth.lerp(smooth((dryAge - 1.35F) / 1.4F), -2.5F, 0.0F);
            }
            float pull = smooth(dryAge / 1.0F) * (1.0F - smooth((dryAge - 1.6F) / 2.2F));
            trigger = TRIGGER_PULLED * pull;
        } else {
            // Loaded cylinder sits cocked and ready; empty cylinder visibly drops the hammer forward.
            hammer = hasRounds ? HAMMER_COCKED : 0.0F;
            if (hasRounds && inward > 0.01F) {
                // Tense pull-back with subtle tremor when turning the barrel inward.
                hammer += 3.5F * inward + 0.45F * inward * Mth.sin(time * 2.1F);
            }
        }

        // Safely lower the hammer as the cylinder swings open for reloading.
        if (open > 0.001F) {
            hammer *= 1.0F - smooth(open / 0.35F);
        }
        return new State(hammer, trigger);
    }

    /**
     * Computes spent brass casing position in empty chambers during the reload opening phase.
     * Casings slide flush out of the chamber mouths as the rod engages, then spill downward under
     * true view-space gravity clear of the grip.
     */
    static Ejection spentCasing(boolean using, float opening, float press, int slot) {
        if (!using || opening <= 0.18F || opening >= 0.90F) return Ejection.NONE;
        // Casing length is 1.28 px (0.08 blocks): keep casings emerging flush with no mid-air gap before release.
        float maxExtract = 1.15F / 16.0F;
        if (opening <= 0.645F) {
            float push = Mth.clamp(press * 1.35F, 0.0F, 1.0F);
            return new Ejection(true, -maxExtract * push, 0.0F, 0.0F, 0.0F);
        }
        float fall = Mth.clamp((opening - 0.645F) / 0.255F, 0.0F, 1.0F);
        // Slight per-chamber stagger so heavy brass shells tumble out organically instead of as a rigid grid.
        float stagger = (slot % 3) * 0.06F;
        float t = Mth.clamp((fall - stagger) / (1.0F - stagger), 0.0F, 1.0F);
        float slideX = -maxExtract - 0.045F * t;
        float viewDropY = -0.44F * t * t;
        // Drift slightly outward (away from the grip/frame) as gravity pulls them down.
        float viewDriftX = (-0.045F - 0.018F * (slot % 3)) * t;
        float tumble = (34.0F + 14.0F * (slot % 3)) * t * t;
        return new Ejection(true, slideX, viewDropY, viewDriftX, tumble);
    }

    private static float smooth(float t) {
        t = Mth.clamp(t, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    private static float smoother(float t) {
        t = Mth.clamp(t, 0.0F, 1.0F);
        return t * t * t * (t * (t * 6.0F - 15.0F) + 10.0F);
    }

    private RevolverMechanism() {}
}
