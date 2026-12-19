package dev.twilightwonderland.client.item;

import dev.twilightwonderland.combat.revolver.RevolverTiming;
import dev.twilightwonderland.dealer.Roulette;
import dev.twilightwonderland.dealer.Roulette.Scene;
import net.minecraft.util.Mth;

/**
 * Pure first-person choreography for the Devil's Roulette table.
 * Synchronized with the dealer's 28-tick handoff across the felt. All poses are hand-relative.
 */
public record DealerMotion(RevolverReloadMotion.Frame frame, RevolverDraw.Offset draw, float inward,
                           RevolverDrum drum, boolean supportHand, WatchPose watch) {
    public static final int FIRE = Roulette.FIRE_TICK;
    static int seatTick(int index) { return 5 + 2 * index; }

    static DealerMotion ready(float self, float other, float peek, float rewind, float pickup, float side) {
        float drop = Math.max(1 - pickup, ease(rewind, 0, .54F));
        float watch = ease(rewind, .45F, 1);
        var tilt = RevolverReloadMotion.REST.towards(
                new RevolverReloadMotion.Pose(-.14F, .055F, .03F, 16, 21, -29, -10, 0), peek);
        var frame = new RevolverReloadMotion.Frame(tilt, .28F * peek, 0,
                RevolverReloadMotion.idle(0, 0, side).support(), 0, 0, -1, false);
        float low = 1 - Math.max(self, Math.max(other, peek));
        var draw = new RevolverDraw.Offset(-.32F * other - .045F * low,
                -.055F * low + .08F * other - .72F * drop, -.13F * other - .06F * drop,
                -5 * low + 20 * other - 18 * drop, 12 * low + 2 * other + 16 * drop,
                -9 * low - 4 * other + 16 * drop, other);
        return new DealerMotion(frame, draw, .96F * self, RevolverDrum.REST, other > .001F,
                new WatchPose(watch > 0, watch, 115 * watch, 0, 0, .35F * watch, 0, 0));
    }

    /** Blend from the last rendered grip, including partially opened lids and the off hand. */
    DealerMotion towards(DealerMotion b, float f) {
        if (f >= 1) return b;
        if (f <= 0) return this;
        var pose = new RevolverReloadMotion.Frame(frame.pose().towards(b.frame.pose(), f),
                Mth.lerp(f, frame.open(), b.frame.open()), b.frame.press(), frame.support().towards(b.frame.support(), f),
                b.frame.first(), b.frame.seated(), b.frame.carriedSlot(), b.frame.using());
        var grip = new RevolverDraw.Offset(Mth.lerp(f, draw.x(), b.draw.x()), Mth.lerp(f, draw.y(), b.draw.y()),
                Mth.lerp(f, draw.z(), b.draw.z()), Mth.lerp(f, draw.pitch(), b.draw.pitch()),
                Mth.lerp(f, draw.yaw(), b.draw.yaw()), Mth.lerp(f, draw.roll(), b.draw.roll()),
                Mth.lerp(f, draw.brace(), b.draw.brace()));
        var w = new WatchPose(watch.visible || b.watch.visible, Mth.lerp(f, watch.lift, b.watch.lift),
                Mth.lerp(f, watch.lid, b.watch.lid), Mth.lerp(f, watch.needle, b.watch.needle),
                Mth.lerp(f, watch.project, b.watch.project), Mth.lerp(f, watch.glow, b.watch.glow),
                Mth.lerp(f, watch.pitchKick, b.watch.pitchKick), Mth.lerp(f, watch.rollKick, b.watch.rollKick));
        return new DealerMotion(pose, grip, Mth.lerp(f, inward, b.inward), b.drum,
                supportHand || b.supportHand, w);
    }

    /** Held 3D Rabbit Pocket Watch pose during REVERSE (rewinding the previous chamber). */
    public record WatchPose(boolean visible, float lift, float lid, float needle, float project,
                            float glow, float pitchKick, float rollKick) {
        static final WatchPose HIDDEN = new WatchPose(false, 0, 0, 0, 0, 0, 0, 0);
    }

    public static DealerMotion sample(Scene scene, float t, float spareSide) {
        if (scene == Scene.REVERSE) {
            return sampleWatchRewind(t, spareSide);
        }
        float lower = ease(t, 21.5F, 28.0F);
        float catchGrip = Mth.sin(Mth.PI * ease(t, 5.5F, 11.5F));

        if (scene == Scene.PLAYER_SELF) {
            // Deliberate, trembling turn inward toward the player's own temple/brow.
            float inward = 1.0F - ease(t, 19.2F, 25.5F);
            float settle = ease(t, 7.0F, 12.0F) * (1.0F - ease(t, 19.5F, 24.5F));
            var draw = new RevolverDraw.Offset(
                    -0.10F * lower,
                    0.015F * settle - .68F * lower,
                    -0.10F * lower,
                    -18.0F * lower,
                    22.0F * lower,
                    24.0F * lower - 10.0F * catchGrip,
                    settle * (1.0F - inward));
            return new DealerMotion(RevolverReloadMotion.idle(0, 0, spareSide), draw, inward,
                    t < FIRE ? RevolverDrum.REST : RevolverDrum.sample(1, t - FIRE), false, WatchPose.HIDDEN);
        }

        if (scene == Scene.PLAYER_OTHER) {
            // Center the heavy barrel squarely on the Dealer's smiling face with a firm two-hand brace.
            float aim = 1.0F - ease(t, 19.0F, 25.5F);
            var draw = new RevolverDraw.Offset(
                    -0.32F * aim - 0.12F * lower,
                    -0.70F * lower + 0.08F * aim,
                    -0.12F * lower - 0.13F * aim,
                    -20.0F * lower + 20.0F * aim,
                    22.0F * lower + 2F * aim,
                    25.0F * lower - 3.0F * catchGrip - 4.0F * aim,
                    aim);
            return new DealerMotion(RevolverReloadMotion.idle(0, 0, spareSide), draw, 0.0F,
                    t < FIRE ? RevolverDrum.REST : RevolverDrum.sample(1, t - FIRE), true, WatchPose.HIDDEN);
        }

        if (scene == Scene.INSPECT) {
            // Crack the cylinder open in the right hand only (no obstructing left arm across the screen)
            // and tilt the rear of the drum toward the camera so the chamber rim is clearly readable.
            float open = (.28F + .72F * ease(t, 6F, 10.8F)) * (1.0F - ease(t, 19.0F, 22.5F));
            float inspectTilt = ease(t, 8.5F, 12.0F) * (1.0F - ease(t, 18.2F, 21.8F));
            var inspectPose = new RevolverReloadMotion.Pose(
                    -0.18F, 0.075F, 0.08F,
                    15.0F + 6.0F * inspectTilt,
                    18.0F + 6.0F * inspectTilt,
                    -28.0F - 8.0F * inspectTilt,
                    -14.0F, 0.0F);
            var pose = RevolverReloadMotion.REST.towards(inspectPose, Math.min(1, open * 3));
            var draw = new RevolverDraw.Offset(0, 0, 0, 0, 0, -4 * catchGrip, 0);
            var idleHand = RevolverReloadMotion.idle(0, 1, spareSide).support();
            var frame = new RevolverReloadMotion.Frame(pose, open, 0.0F, idleHand, 0, 1, -1, true);
            float microRoll = 12.0F * Mth.sin(Mth.PI * ease(t, 11.0F, 18.0F));
            return new DealerMotion(frame, draw, 0.0F, new RevolverDrum(0, microRoll), false, WatchPose.HIDDEN);
        }

        if (scene == Scene.EXCHANGE) {
            // Sleight-of-hand cartridge swap: keep gun tilted lower-right using the tested WORK reload pose
            // so the support hand reaches cleanly into the top chamber without clipping across the camera.
            float open = ease(t, 7.0F, 10.5F) * (1.0F - ease(t, 19.5F, 22.8F));
            var swapPose = new RevolverReloadMotion.Pose(
                    -0.156F, 0.028F, -0.095F,
                    24.0F, 17.0F, -12.0F,
                    4.0F, 0.0F);
            var pose = RevolverReloadMotion.REST.towards(swapPose, open);
            var draw = new RevolverDraw.Offset(0, 0, 0, 0, 0, -6 * catchGrip, 0);
            float insertion = ease(t, 10.0F, 19.2F);
            boolean carried = t >= 10.0F && insertion < RevolverTiming.INSERTION_SEAT_PROGRESS;
            var slot = RevolverReloadMotion.slot(0);
            var gesture = RevolverReloadMotion.gesture(slot, insertion);
            var idleHand = RevolverReloadMotion.idle(0, 0, spareSide).support();
            var hand = idleHand.towards(gesture, ease(t, 9.0F, 11.5F) * (1.0F - ease(t, 18.5F, 21.0F)));
            float press = ease(t, 10.0F, 11.5F) * (1.0F - ease(t, 11.8F, 13.5F)) * 0.65F;
            var frame = new RevolverReloadMotion.Frame(pose, open, press, hand, 0,
                    t < 10.5F ? 0 : 1, carried ? 0 : -1, true);
            return new DealerMotion(frame, draw, 0.0F, RevolverDrum.REST, true, WatchPose.HIDDEN);
        }

        // Default fallback (non-player scenes).
        var draw = new RevolverDraw.Offset(-0.12F * lower, -0.66F * lower, -0.12F * lower,
                -20.0F * lower, 23.0F * lower, 26.0F * lower, 0.0F);
        return new DealerMotion(RevolverReloadMotion.idle(0, 0, spareSide), draw, 0.0F,
                RevolverDrum.REST, false, WatchPose.HIDDEN);
    }

    private static DealerMotion sampleWatchRewind(float t, float spareSide) {
        boolean visible = t >= 2.0F && t <= 26.5F;
        float lift = 1.0F - ease(t, 20.0F, 24.0F);
        float lid = (115 + 33 * ease(t, 5.5F, 10.0F)) * (1.0F - ease(t, 19.5F, 23.5F));
        // Rapid counter-clockwise spin of the brass needle during ticks 9..19.
        float spin = ease(t, 9.0F, 19.0F);
        float needle = -420.0F * spin;
        float project = Mth.sin(Mth.PI * ease(t, 8.5F, 20.5F));
        float glow = ease(t, 8.0F, 13.0F) * (1.0F - ease(t, 18.0F, 23.0F));
        float pitchKick = -6.0F * Mth.sin(Mth.PI * ease(t, 5.5F, 10.5F))
                + 5.0F * Mth.sin(Mth.PI * ease(t, 19.0F, 23.5F));
        float rollKick = -10.0F * Mth.sin(Mth.PI * ease(t, 9.0F, 18.5F));
        var watch = new WatchPose(visible, lift, lid, needle, project, glow, pitchKick, rollKick);
        var draw = new RevolverDraw.Offset(0, -1, 0, 0, 0, 0, 0);
        return new DealerMotion(RevolverReloadMotion.idle(0, 0, spareSide), draw, 0.0F,
                RevolverDrum.REST, false, watch);
    }

    static float ease(float t, float start, float end) {
        float f = Mth.clamp((t - start) / Math.max(0.001F, end - start), 0.0F, 1.0F);
        return f * f * (3.0F - 2.0F * f);
    }
}
