package dev.twilightwonderland.client.item;

import dev.twilightwonderland.combat.revolver.Cartridge;
import dev.twilightwonderland.combat.revolver.RevolverItem;
import dev.twilightwonderland.combat.revolver.RevolverTiming;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

final class RevolverReloadMotion {
    private static final int SLOTS = RevolverItem.CAPACITY;
    private static final float SEAT = RevolverTiming.INSERTION_SEAT_PROGRESS;
    private static final float LINE_UP = 0.43F;
    private static final float WITHDRAW = SEAT + 0.025F;
    private static final float RECOVER = 0.99F;
    private static final float PRESS_START = 0.60F;
    private static final float PRESS_END = 0.68F;
    private static final float SPRING_START = 0.72F;
    private static final float SPRING_END = 0.80F;
    static final int RETURN_TICKS = 6;
    static final int REENTRY_TICKS = 3;
    static final float DRUM_Y = model(10.43F);
    static final float ROD_TRAVEL = 2.55F / 16.0F;
    private static final float SLOT_REAR = model(4.395F);
    private static final Point ROD_TIP = new Point(model(13.0F), DRUM_Y, 0.0F);
    private static final Point CRADLE = new Point(model(6.8F), DRUM_Y - 1.25F / 16.0F, -0.070F);
    private static final Gesture READY = new Gesture(ROD_TIP, 1.0F, 1.0F, 18.0F, 0.0F);
    private static final Gesture REST_HAND = new Gesture(ROD_TIP, 1.0F, 0.0F, 18.0F, 0.0F);
    static final Pose REST = new Pose(0, 0, 0, 0, 0, 0, 0, 0);
    private static final Pose WORK = new Pose(-0.156F, 0.025F, -0.105F, 24, 17, -12, 4, 0);

    // Phase, right-hand view offsets from the grip, pitch/yaw/roll,
    // firing wrist twist, and cylinder rock. +Y lifts the grip; +Z brings it toward the camera.
    // Follow the recorded sequence (turn, dip, raised stroke, fall) rather than its transforms.
    private static final float[][] INTRO = {
            key(0.00F, REST),
            {0.09F,       -0.018F, 0.058F, 0.012F, 18,  -6,   7,  -7,  0},
            {0.19F,        0.036F, 0.046F, 0.022F, 25, -23, -20, -21,  0},
            {0.34F,       -0.094F,-0.105F,-0.043F,  6,   0,  -8,  10, -3},
            {0.48F,       -0.145F,-0.026F,-0.094F, 47,  12,   7,   4,  4},
            {0.58F,       -0.171F, 0.027F,-0.134F, 58,  16,   8,  -5,  1},
            {PRESS_END,   -0.176F, 0.018F,-0.137F, 55,  17,   9,  -3, -2},
            {SPRING_START,-0.176F, 0.018F,-0.137F, 55,  17,   9,  -3, -2},
            {SPRING_END,  -0.173F, 0.026F,-0.134F, 57,  16,   8,  -5,  0},
            key(1.00F, WORK)
    };
    private static final float[][] CLOSE = {
            key(0.00F, WORK),
            {0.22F,-0.166F, 0.036F,-0.084F, 29, 13,  -9,  4,  0},
            {0.34F,-0.124F, 0.079F,-0.054F, 36,  9,   1, -8, -2},
            {0.52F,-0.089F, 0.018F,-0.037F, 17,  6, -11,  9,  0},
            {0.69F,-0.025F,-0.012F,-0.012F,  1, -1,   2, -2,  0},
            {0.80F,-0.009F, 0.003F, 0.003F, -2, -1,  -1,  1,  0},
            key(0.92F, REST),
            key(1.00F, REST)
    };

    static Point slot(int index) {
        // Clockwise from the top well in revolver_parts/cylinder.json.
        float angle = Mth.TWO_PI * index / SLOTS;
        float radius = 0.98F / 16.0F;
        return new Point(SLOT_REAR, DRUM_Y + radius * Mth.cos(angle), radius * Mth.sin(angle));
    }

    // Keep the next shot at the top even when the server renumbers the slots on reload completion.
    static Point socket(int absoluteSlot, int first) {
        return slot(Math.floorMod(first - absoluteSlot, SLOTS));
    }

    static boolean occupied(int slot, int first, int loaded) {
        return Math.floorMod(slot - first, SLOTS) < loaded;
    }

    static int workingSlot(int insertion, int first, int loaded, int committed) {
        // Both counters are synchronized together. Their difference stays fixed across a seat update.
        int offset = loaded - committed + insertion;
        return insertion >= 0 && offset >= 0 && offset < SLOTS ? (first + offset) % SLOTS : -1;
    }

    // Side stays in the renderer-facing API; the pose and cylinder anchors are canonical.
    static Frame keyframe(float elapsed, int duration, int first, int loaded, int committed, float side) {
        float opening = RevolverTiming.openingProgress(elapsed);
        float closing = RevolverTiming.closingProgress(elapsed, duration);
        int index = RevolverTiming.insertionIndex(elapsed, duration);
        float phase = RevolverTiming.insertionProgress(elapsed, duration);
        int target = workingSlot(index, first, loaded, committed);
        Pose pose;
        float press = 0.0F;
        Gesture support;

        if (opening < 1.0F) {
            pose = track(INTRO, opening);
            press = ease(opening, PRESS_START, PRESS_END) * (1.0F - ease(opening, SPRING_START, SPRING_END));
            float attach = ease(opening, 0.445F, PRESS_START) * (1.0F - ease(opening, SPRING_END, 0.94F));
            support = attached(rodTip(press), attach, ease(opening, 0.39F, 0.53F), 0.18F, -23.0F);
        } else if (index >= 0) {
            // Only the wrist and cylinder respond to each seat; the grip root stays at WORK.
            float seat = pulse(phase, LINE_UP, SEAT, RECOVER);
            pose = WORK.withDetails(WORK.grip + 1.5F * seat, WORK.drum - 1.25F * seat);
            support = target >= 0 ? gesture(socket(target, first), phase) : READY;
        } else {
            pose = track(CLOSE, closing);
            float attach = ease(closing, 0.02F, 0.22F) * (1.0F - ease(closing, 0.53F, 0.75F));
            support = attached(CRADLE, attach, 1.0F - ease(closing, 0.61F, 0.84F), 0.42F, -32.0F);
        }

        // Preview seating here even if the packet is late. The HUD and inventory use server state.
        int inserted = index >= 0 ? index + (phase >= SEAT ? 1 : 0)
                : opening < 1.0F ? 0 : RevolverTiming.insertionCount(duration);
        int seated = Mth.clamp(loaded - committed + inserted, 0, SLOTS);
        return new Frame(pose, RevolverTiming.cylinderOpen(elapsed, duration), press, support,
                first, seated, target >= 0 && phase < SEAT ? target : -1, true);
    }

    static Frame idle(int first, int loaded, float side) {
        return new Frame(REST, 0.0F, 0.0F, REST_HAND, first, loaded, -1, false);
    }

    static Gesture gesture(Point slot, float phase) {
        float attach = ease(phase, 0.045F, LINE_UP) * (1.0F - ease(phase, WITHDRAW, RECOVER));
        // The renderer blends from its own home once. At full contact only the chamber axis moves.
        float travel = ease(phase, LINE_UP, SEAT);
        Point target = slot.offset(-0.106F * (1.0F - travel), 0.0F, 0.0F);
        return attached(target, attach, 1.0F, 0.0F, -4.0F);
    }

    private static Gesture attached(Point target, float contact, float presence, float tilt, float roll) {
        return new Gesture(target, Mth.lerp(contact, READY.tilt, tilt), presence,
                Mth.lerp(contact, READY.wristRoll, roll), contact);
    }

    private static Point rodTip(float press) {
        return ROD_TIP.offset(-press * ROD_TRAVEL, 0.0F, 0.0F);
    }

    private static float[] key(float phase, Pose pose) {
        return new float[]{phase, pose.x, pose.y, pose.z, pose.pitch, pose.yaw, pose.roll, pose.grip, pose.drum};
    }

    private static Pose track(float[][] keys, float time) {
        int end = 1;
        while (end < keys.length - 1 && time > keys[end][0]) end++;
        float[] a = keys[end - 1];
        float[] b = keys[end];
        float[] before = keys[Math.max(0, end - 2)];
        float[] after = keys[Math.min(keys.length - 1, end + 1)];
        float span = b[0] - a[0];
        float t = Mth.clamp((time - a[0]) / span, 0.0F, 1.0F);
        return new Pose(channel(before, a, b, after, 1, t, span), channel(before, a, b, after, 2, t, span),
                channel(before, a, b, after, 3, t, span), channel(before, a, b, after, 4, t, span),
                channel(before, a, b, after, 5, t, span), channel(before, a, b, after, 6, t, span),
                channel(before, a, b, after, 7, t, span), channel(before, a, b, after, 8, t, span));
    }

    private static float channel(float[] before, float[] a, float[] b, float[] after, int i, float t, float span) {
        float rate = (b[i] - a[i]) / span;
        float m0 = a == before ? 0.0F : tangent((a[i] - before[i]) / (a[0] - before[0]), rate) * span;
        float m1 = b == after ? 0.0F : tangent(rate, (after[i] - b[i]) / (after[0] - b[0])) * span;
        float smooth = t * t * (3.0F - 2.0F * t);
        return Mth.lerp(smooth, a[i], b[i]) + t * (1.0F - t) * ((1.0F - t) * m0 - t * m1);
    }

    // Continue through keys moving in the same direction; settle at deliberate reversals.
    private static float tangent(float before, float after) {
        return before * after <= 0.0F ? 0.0F : 2.0F * before * after / (before + after);
    }

    private static float pulse(float t, float start, float peak, float end) {
        return ease(t, start, peak) * (1.0F - ease(t, peak, end));
    }

    private static float ease(float t, float start, float end) {
        float p = Mth.clamp((t - start) / (end - start), 0.0F, 1.0F);
        return p * p * (3.0F - 2.0F * p);
    }

    private static float model(float pixels) {
        return (pixels - 8.0F) / 16.0F;
    }

    record Point(float x, float y, float z) {
        Point offset(float dx, float dy, float dz) {
            return new Point(x + dx, y + dy, z + dz);
        }

        Point towards(Point other, float t) {
            return new Point(Mth.lerp(t, x, other.x), Mth.lerp(t, y, other.y), Mth.lerp(t, z, other.z));
        }
    }

    record Pose(float x, float y, float z, float pitch, float yaw, float roll, float grip, float drum) {
        Pose withDetails(float grip, float drum) {
            return new Pose(x, y, z, pitch, yaw, roll, grip, drum);
        }

        Pose towards(Pose other, float t) {
            return new Pose(Mth.lerp(t, x, other.x), Mth.lerp(t, y, other.y), Mth.lerp(t, z, other.z),
                    Mth.lerp(t, pitch, other.pitch), Mth.lerp(t, yaw, other.yaw), Mth.lerp(t, roll, other.roll),
                    Mth.lerp(t, grip, other.grip), Mth.lerp(t, drum, other.drum));
        }
    }

    /** A cylinder-local target; at contact zero only the renderer's view-space hand pose matters. */
    record Gesture(Point point, float tilt, float presence, float wristRoll, float contact) {
        Gesture at(Point target) {
            return new Gesture(target, tilt, presence, wristRoll, contact);
        }

        Gesture towards(Gesture other, float t) {
            // A free hand contributes no model anchor to the blend.
            float attached = Mth.lerp(t, contact, other.contact);
            float targetMix = attached > 0.0F ? t * other.contact / attached : t;
            return new Gesture(point.towards(other.point, targetMix), Mth.lerp(t, tilt, other.tilt),
                    Mth.lerp(t, presence, other.presence), Mth.lerp(t, wristRoll, other.wristRoll), attached);
        }
    }

    record Frame(Pose pose, float open, float press, Gesture support,
                 int first, int seated, int carriedSlot, boolean using) {
        boolean animated() {
            return using || moving();
        }

        private boolean moving() {
            return !pose.equals(REST) || open > 0.001F || press > 0.001F
                    || support.presence > 0.001F || support.contact > 0.001F;
        }

        boolean seated(int slot) {
            return slot != carriedSlot && occupied(slot, first, seated);
        }

        @Nullable Cartridge seatedType(int slot, @Nullable Cartridge confirmed, Cartridge loading) {
            if (!seated(slot)) return null;
            // Only an active insertion may preview a round before its inventory update arrives.
            return confirmed != null || !using ? confirmed : loading;
        }

        private Frame towards(Frame other, float elapsed, int ticks) {
            float t = ease(elapsed, 0.0F, ticks);
            float letGo = t;
            float stroke = t;
            boolean releaseRod = press > 0.0F && other.press == 0.0F && other.support.contact == 0.0F;
            if (releaseRod) {
                // Rebound first on interruption, before the palm lets go or the cylinder folds in.
                float releaseTick = ticks / 3.0F;
                stroke = ease(elapsed, 0.0F, releaseTick);
                letGo = ease(elapsed, releaseTick, ticks);
            }
            float nextPress = Mth.lerp(stroke, press, other.press);
            Gesture hand = support.towards(other.support, letGo);
            if (releaseRod) hand = hand.at(rodTip(nextPress));
            // A withdrawn prop follows the old wrist out of view. It never shares a frame with its seated copy.
            int carried = other.carriedSlot >= 0 ? other.carriedSlot : carriedSlot;
            int count = first == other.first ? Math.max(seated, other.seated) : other.seated;
            return new Frame(pose.towards(other.pose, t), Mth.lerp(letGo, open, other.open), nextPress,
                    hand, other.first, count, carried, other.using);
        }
    }

    /** Blends from the displayed frame, not the previous whole tick or a fresh idle pose. */
    static final class Playback {
        private Frame last;
        private Frame from;
        private double started;
        private float lastElapsed;
        private int blendTicks;

        Frame sample(Frame keyed, float elapsed, double now) {
            if (last != null && (last.using != keyed.using || (keyed.using && elapsed + 0.5F < lastElapsed))) {
                from = last.moving() ? last : null;
                started = now;
                blendTicks = keyed.using ? REENTRY_TICKS : RETURN_TICKS;
            }
            lastElapsed = elapsed;
            if (from != null) {
                float t = (float) (now - started);
                if (t < blendTicks) return last = from.towards(keyed, t, blendTicks);
                from = null;
            }
            return last = keyed;
        }

        boolean returning(double now) {
            return last != null && last.moving() && (last.using || now < started + blendTicks);
        }

        void reset() {
            last = from = null;
        }
    }

    private RevolverReloadMotion() {}
}
