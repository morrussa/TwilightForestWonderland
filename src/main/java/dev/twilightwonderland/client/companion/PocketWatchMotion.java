package dev.twilightwonderland.client.companion;

import net.minecraft.util.Mth;

import javax.annotation.Nullable;

/** Tick-driven detents and feedback for the watch's independent lid and hand. */
final class PocketWatchMotion {
    static final int REPLY_TICKS = 80;
    private static final int RESULT_TICKS = 18;
    private static final int CANCEL_TICKS = 8;
    private static final float OPEN_DEGREES = 148.0F;

    enum Signal { IDLE, READY, PENDING, ACCEPT, REJECT }

    enum Phase {
        REST(Signal.IDLE), SELECTING(Signal.IDLE), AIMING(Signal.IDLE), READY(Signal.READY),
        BLOCKED(Signal.REJECT), PENDING(Signal.PENDING), ACCEPTED(Signal.ACCEPT),
        REJECTED(Signal.REJECT), CANCELLED(Signal.IDLE);

        final Signal signal;

        Phase(Signal signal) {
            this.signal = signal;
        }
    }

    record Decision(Phase phase, float angle) {}

    record Pose(float lift, float lid, float needle, float rock, Signal signal) {}

    private Pose previous;
    private Pose current;
    private Phase phase = Phase.REST;
    private int age;

    PocketWatchMotion(float angle) {
        previous = current = new Pose(0, 0, angle, 0, Signal.IDLE);
    }

    void tick(Decision decision) {
        if (phase != decision.phase()) {
            phase = decision.phase();
            age = 0;
        }
        previous = current;
        boolean opening = phase != Phase.REST && phase != Phase.CANCELLED;
        float kick = Math.max(0, 1.0F - age / 7.0F);
        float offset = switch (phase) {
            case AIMING -> 12.0F * Mth.sin(age * 0.28F);
            case PENDING -> 5.0F * Mth.sin(age * 0.75F);
            case ACCEPTED -> 9.0F * kick;
            case REJECTED -> -20.0F * kick * Mth.cos(age * 1.1F);
            default -> 0.0F;
        };
        float delta = Mth.wrapDegrees(decision.angle() + offset - current.needle());
        float needle = Math.abs(delta) < 0.4F ? decision.angle() + offset : current.needle() + delta * 0.58F;
        float lid = opening ? OPEN_DEGREES : 0.0F;
        float rock = switch (phase) {
            case ACCEPTED -> 8.0F * kick;
            case REJECTED -> -9.0F * kick * Mth.cos(age * 0.95F);
            case CANCELLED -> -4.0F * kick;
            default -> 0.0F;
        };
        current = new Pose(approach(current.lift(), opening ? 1.0F : 0.0F, 0.38F),
                approach(current.lid(), lid, opening ? 0.49F : 0.56F), needle, rock, phase.signal);
        age++;
    }

    Pose sample(float partialTick) {
        return new Pose(Mth.lerp(partialTick, previous.lift(), current.lift()),
                Mth.lerp(partialTick, previous.lid(), current.lid()),
                previous.needle() + Mth.wrapDegrees(current.needle() - previous.needle()) * partialTick,
                Mth.lerp(partialTick, previous.rock(), current.rock()), current.signal());
    }

    private static float approach(float from, float to, float speed) {
        return Math.abs(from - to) < 0.005F ? to : Mth.lerp(speed, from, to);
    }

    /** A reply can complete only the outstanding request; expiration is not a rejection. */
    static final class Feedback {
        private long sequence;
        private int remaining;
        @Nullable private Decision decision;

        long begin(float angle) {
            decision = new Decision(Phase.PENDING, angle);
            remaining = REPLY_TICKS;
            return ++sequence;
        }

        boolean resolve(long id, boolean accepted) {
            if (decision == null || decision.phase() != Phase.PENDING || id != sequence) return false;
            finish(decision.angle(), accepted ? Phase.ACCEPTED : Phase.REJECTED);
            return true;
        }

        void finish(float angle, Phase phase) {
            decision = new Decision(phase, angle);
            remaining = phase == Phase.CANCELLED ? CANCEL_TICKS : RESULT_TICKS;
        }

        void tick() {
            if (remaining > 0 && --remaining == 0) clear();
        }

        @Nullable Decision decision() {
            return decision;
        }

        void clear() {
            decision = null;
            remaining = 0;
        }
    }
}
