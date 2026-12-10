package dev.twilightwonderland.combat.revolver;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public final class RevolverTiming {
    public static final int SETTLE_TICKS = 20;
    public static final float MAX_SPREAD_DEGREES = 2.1F;

    private static final int OPEN_TICKS = 22;
    private static final int INSERT_TICKS = 7;
    private static final int SEAT_OFFSET_TICKS = 5;
    private static final int CLOSE_TICKS = 12;
    public static final float INSERTION_SEAT_PROGRESS = (float) SEAT_OFFSET_TICKS / INSERT_TICKS;

    private static final float CYLINDER_OPEN_START = 0.18F;
    private static final float CYLINDER_OPEN_END = 0.39F;
    private static final float CYLINDER_CLOSE_START = 0.27F;
    private static final float CYLINDER_CLOSE_END = 0.52F;

    public static float spreadDegrees(boolean grounded, boolean sprinting, float shotAge) {
        float stance = grounded ? (sprinting ? 0.70F : 0.0F) : 1.15F;
        float unsettled = 1.35F * (1.0F - Mth.clamp(shotAge / SETTLE_TICKS, 0.0F, 1.0F));
        return Math.min(stance + unsettled, MAX_SPREAD_DEGREES);
    }

    /** Only the server samples the cone. The HUD displays its angular radius, not the sampled direction. */
    static Vec3 sampleDirection(Vec3 forward, float degrees, double radius, double azimuth) {
        if (degrees <= 0.0F) return forward;
        Vec3 tangent = forward.cross(Math.abs(forward.y) > 0.99D ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        Vec3 bitangent = forward.cross(tangent);
        double cos = 1.0D - radius * (1.0D - Math.cos(Math.toRadians(degrees)));
        double sin = Math.sqrt(Math.max(0.0D, 1.0D - cos * cos));
        double angle = azimuth * (2.0D * Math.PI);
        return forward.scale(cos).add(tangent.scale(sin * Math.cos(angle))).add(bitangent.scale(sin * Math.sin(angle)));
    }

    public static int reloadDuration(int rounds) {
        return insertionStart(Math.max(0, rounds)) + CLOSE_TICKS;
    }

    public static float reloadProgress(float elapsedTicks, int duration) {
        return Mth.clamp(elapsedTicks / Math.max(1, duration), 0.0F, 1.0F);
    }

    public static int openingEndTick() {
        return OPEN_TICKS;
    }

    public static int closingStartTick(int duration) {
        return duration - CLOSE_TICKS;
    }

    public static float openingProgress(float elapsedTicks) {
        return reloadProgress(elapsedTicks, openingEndTick());
    }

    public static float closingProgress(float elapsedTicks, int duration) {
        return reloadProgress(elapsedTicks - closingStartTick(duration), CLOSE_TICKS);
    }

    public static int insertionCount(int duration) {
        return Math.max(0, (closingStartTick(duration) - openingEndTick()) / INSERT_TICKS);
    }

    /** Zero-based insertion window, or -1 during the opening and closing phases. */
    public static int insertionIndex(float elapsedTicks, int duration) {
        if (!(elapsedTicks >= openingEndTick() && elapsedTicks < closingStartTick(duration))) return -1;
        return (int) ((elapsedTicks - openingEndTick()) / INSERT_TICKS);
    }

    /** The current insertion's progress in [0, 1), or -1 outside the insertion loop. */
    public static float insertionProgress(float elapsedTicks, int duration) {
        int index = insertionIndex(elapsedTicks, duration);
        return index < 0 ? -1.0F : (elapsedTicks - insertionStart(index)) / INSERT_TICKS;
    }

    private static int insertionStart(int index) {
        return openingEndTick() + index * INSERT_TICKS;
    }

    /** Elapsed server use tick at which a round in the zero-based insertion window is seated. */
    public static int insertionSeatTick(int index) {
        return insertionStart(index) + SEAT_OFFSET_TICKS;
    }

    /** Shared swing-out/catch curve for the cylinder, distinct from the broader hand pose. */
    public static float cylinderOpen(float elapsedTicks, int duration) {
        return ease(openingProgress(elapsedTicks), CYLINDER_OPEN_START, CYLINDER_OPEN_END)
                * (1.0F - ease(closingProgress(elapsedTicks, duration), CYLINDER_CLOSE_START, CYLINDER_CLOSE_END));
    }

    /** First whole use tick at or beyond the end of the cylinder swing-out. */
    public static int cylinderOpenedTick() {
        return Mth.ceil(OPEN_TICKS * CYLINDER_OPEN_END);
    }

    /** First whole use tick at or beyond the catch; the hand can still be returning to rest. */
    public static int cylinderClosedTick(int duration) {
        return closingStartTick(duration) + Mth.ceil(CLOSE_TICKS * CYLINDER_CLOSE_END);
    }

    public static float reloadPose(float elapsedTicks, int duration) {
        return ease(openingProgress(elapsedTicks), 0.0F, 1.0F)
                * (1.0F - ease(closingProgress(elapsedTicks, duration), 0.0F, 1.0F));
    }

    public static float recoil(float age) {
        if (age < 0.0F || age >= 12.0F) return 0.0F;
        if (age < 1.0F) return Mth.lerp(ease(age, 0.0F, 1.0F), 0.42F, 1.0F);
        if (age < 5.0F) return Mth.lerp(ease(age, 1.0F, 5.0F), 1.0F, 0.24F);
        if (age < 8.0F) return Mth.lerp(ease(age, 5.0F, 8.0F), 0.24F, -0.078F);
        return Mth.lerp(ease(age, 8.0F, 12.0F), -0.078F, 0.0F);
    }

    public static float muzzleFlash(float age) {
        return age >= 0.0F && age < 1.25F ? 1.0F - age / 1.25F : 0.0F;
    }

    private static float ease(float tick, float start, float end) {
        float p = Mth.clamp((tick - start) / Math.max(0.001F, end - start), 0.0F, 1.0F);
        return p * p * (3.0F - 2.0F * p);
    }

    private RevolverTiming() {}
}
