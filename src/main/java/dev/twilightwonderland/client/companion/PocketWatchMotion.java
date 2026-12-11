package dev.twilightwonderland.client.companion;

import net.minecraft.util.Mth;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** Tick-driven spring kinematics, detents, and synchronized foley cues for the pocket watch. */
final class PocketWatchMotion {
    static final int REPLY_TICKS = 80;
    private static final int RESULT_TICKS = 13;
    private static final int ACCEPT_CLOSE_AGE = 8;
    private static final int CANCEL_TICKS = 8;
    private static final int LOCKED_TICKS = 10;
    private static final float OPEN_DEGREES = 148.0F;

    enum Signal { IDLE, READY, PENDING, ACCEPT, REJECT }

    enum Phase {
        REST(Signal.IDLE), SELECTING(Signal.IDLE), AIMING(Signal.IDLE), READY(Signal.READY),
        BLOCKED(Signal.REJECT), PENDING(Signal.PENDING), ACCEPTED(Signal.ACCEPT),
        REJECTED(Signal.REJECT), CANCELLED(Signal.IDLE), LOCKED(Signal.IDLE),
        TIME_STOP_SPIN(Signal.READY);

        final Signal signal;

        Phase(Signal signal) {
            this.signal = signal;
        }
    }

    enum SoundKind { OPEN, CLOSE, TICK, LOCK, CONFIRM, REJECT }

    record AudioCue(SoundKind kind, float volume, float pitch) {}

    record Decision(Phase phase, float angle, boolean deploying, long eventId) {
        Decision(Phase phase, float angle) {
            this(phase, angle, false, 0L);
        }
    }

    record Pose(float lift, float lid, float needle, float pitchKick, float rollKick,
                float project, float glow, Signal signal) {
        /** Combined primary rock value kept for compatibility with diagnostics/tests. */
        float rock() {
            return pitchKick;
        }
    }

    private Pose previous;
    private Pose current;
    private Phase phase = Phase.REST;
    private int age;
    private long lastEventId;
    private float lastTargetAngle;
    private boolean wasLidOpen;
    private boolean closeSoundArmed;

    private float liftVel;
    private float lidVel;
    private float needleVel;
    private float pitchVel;
    private float rollVel;
    private float projectVel;

    private final List<AudioCue> cues = new ArrayList<>(4);

    PocketWatchMotion(float angle) {
        float wrapped = wrapPositive(angle);
        previous = current = new Pose(0, 0, wrapped, 0, 0, 0, 0, Signal.IDLE);
        lastTargetAngle = wrapped;
    }

    void tick(Decision decision) {
        cues.clear();
        Phase prevPhase = phase;
        boolean phaseChanged = prevPhase != decision.phase();
        boolean newEvent = decision.eventId() != 0L && decision.eventId() != lastEventId;
        if (phaseChanged || newEvent) {
            phase = decision.phase();
            age = 0;
            if (decision.eventId() != 0L) lastEventId = decision.eventId();
        }
        previous = current;

        boolean isLocked = phase == Phase.LOCKED;
        boolean isTimeStopSpin = phase == Phase.TIME_STOP_SPIN;
        boolean handRaised = phase != Phase.REST && phase != Phase.CANCELLED && !isLocked;
        // Start snapping the lid shut partway through ACCEPTED so the watch does not freeze motionless.
        boolean lidOpenTarget = handRaised && !(phase == Phase.ACCEPTED && age >= ACCEPT_CLOSE_AGE);

        // Phase / event impulses & synchronized audio cues
        if (lidOpenTarget && !wasLidOpen) {
            cues.add(new AudioCue(SoundKind.OPEN, 0.56F, 1.0F));
            pitchVel += 2.2F;
        }
        if (phaseChanged || newEvent) {
            switch (phase) {
                case ACCEPTED -> {
                    pitchVel += 7.8F;
                    cues.add(new AudioCue(SoundKind.CONFIRM, 0.62F, 1.0F));
                }
                case REJECTED -> {
                    rollVel -= 11.8F;
                    pitchVel -= 2.4F;
                    cues.add(new AudioCue(SoundKind.REJECT, 0.58F, 0.98F));
                }
                case CANCELLED -> {
                    pitchVel -= 4.2F;
                    rollVel += 2.2F;
                }
                case READY -> {
                    if (prevPhase == Phase.AIMING || prevPhase == Phase.BLOCKED || prevPhase == Phase.SELECTING) {
                        pitchVel += 2.8F;
                        cues.add(new AudioCue(SoundKind.LOCK, 0.48F, 1.04F));
                    }
                }
                case LOCKED -> {
                    rollVel -= 9.5F;
                    pitchVel += 2.0F;
                    lidVel += 12.0F;
                    cues.add(new AudioCue(SoundKind.REJECT, 0.52F, 0.86F));
                }
                default -> {}
            }
        }

        // Scroll detent tick when selecting a different sector while open
        float wrappedTarget = wrapPositive(decision.angle());
        float angleStep = Mth.wrapDegrees(wrappedTarget - lastTargetAngle);
        if (lidOpenTarget && Math.abs(angleStep) > 5.0F) {
            float dir = Math.signum(angleStep);
            pitchVel += 1.5F;
            rollVel += dir * 1.6F;
            boolean blocked = phase == Phase.BLOCKED;
            cues.add(new AudioCue(SoundKind.TICK, blocked ? 0.34F : 0.42F, blocked ? 0.84F : 1.02F));
        }
        lastTargetAngle = wrappedTarget;

        // 1. Staggered lift spring: rises first when opening, lowers right after lid snaps shut when closing.
        float liftTarget;
        if (isLocked) {
            liftTarget = age < 3 ? 0.20F : 0.0F;
        } else if (handRaised) {
            liftTarget = 1.0F;
        } else {
            // Brief stagger on close so the player sees the brass lid latch shut before the hand drops.
            liftTarget = current.lid() > 92.0F ? 0.72F : 0.0F;
        }
        float liftK = handRaised ? 0.56F : 0.62F;
        float liftD = handRaised ? 0.42F : 0.38F;
        liftVel = (liftVel + (liftTarget - current.lift()) * liftK) * liftD;
        float lift = current.lift() + liftVel;
        if (!handRaised && !isLocked && lift <= 0.004F && Math.abs(liftVel) < 0.008F) {
            lift = 0.0F;
            liftVel = 0.0F;
        } else {
            lift = Mth.clamp(lift, 0.0F, 1.06F);
        }

        // 2. Staggered spring-loaded lid with overshoot on open and crisp metallic latch on close.
        float lid;
        if (isLocked) {
            float rattleTarget = age < 2 ? 8.5F : 0.0F;
            lidVel = (lidVel + (rattleTarget - current.lid()) * 0.95F) * 0.36F;
            lid = Math.max(0.0F, current.lid() + lidVel);
            if (age >= 2 && lid <= 0.2F) {
                lid = 0.0F;
                lidVel = 0.0F;
            }
        } else if (lidOpenTarget) {
            // Slight stagger on tick 0 so the watch begins rising before the lid pops all the way open.
            float desiredLid = lift < 0.28F ? 22.0F : OPEN_DEGREES;
            lidVel = (lidVel + (desiredLid - current.lid()) * 0.82F) * 0.38F;
            lid = Mth.clamp(current.lid() + lidVel, 0.0F, 160.0F);
            if (Math.abs(OPEN_DEGREES - lid) < 0.12F && Math.abs(lidVel) < 0.12F) {
                lid = OPEN_DEGREES;
                lidVel = 0.0F;
            }
            if (lid >= 18.0F) closeSoundArmed = true;
        } else {
            lidVel = (lidVel + (0.0F - current.lid()) * 1.05F) * 0.44F;
            lid = current.lid() + lidVel;
            if (lid <= 0.5F) {
                if (closeSoundArmed) {
                    closeSoundArmed = false;
                    pitchVel -= 2.8F;
                    cues.add(new AudioCue(SoundKind.CLOSE, 0.54F, 1.0F));
                }
                lid = 0.0F;
                lidVel = 0.0F;
            } else if (closeSoundArmed && lid < 24.0F) {
                // Trigger latch sound once right as the lid meets the bezel.
                closeSoundArmed = false;
                pitchVel -= 2.4F;
                cues.add(new AudioCue(SoundKind.CLOSE, 0.54F, 1.0F));
            }
        }
        wasLidOpen = lidOpenTarget;

        // 3. Needle escapement spring with subtle overshoot — or wild runaway spin during Time Stop!
        float needle;
        if (isTimeStopSpin) {
            // Wild frantic spinning (>3 revolutions/sec) with irregular escapement jerks & ticking foley!
            float spinSpeed = 58.0F + 26.0F * Mth.sin(age * 0.55F) + 14.0F * Mth.cos(age * 1.15F);
            needleVel = spinSpeed;
            needle = wrapPositive(current.needle() + spinSpeed);
            if (age % 3 == 0) {
                cues.add(new AudioCue(SoundKind.TICK, 0.36F, 1.15F + 0.35F * Mth.sin(age * 0.7F)));
            }
        } else {
            float kick = Math.max(0.0F, 1.0F - age / 7.0F);
            float offset = switch (phase) {
                case AIMING -> 12.0F * Mth.sin(age * 0.30F);
                case PENDING -> 6.0F * Mth.sin(age * 0.82F);
                case BLOCKED -> 3.2F * Mth.sin(age * 1.45F);
                case ACCEPTED -> 8.5F * kick;
                case REJECTED -> -19.0F * kick * Mth.cos(age * 1.15F);
                default -> 0.0F;
            };
            float needleTarget = wrapPositive(wrappedTarget + offset);
            float needleErr = Mth.wrapDegrees(needleTarget - current.needle());
            needleVel = (needleVel + needleErr * 0.84F) * 0.36F;
            needle = wrapPositive(current.needle() + needleVel);
            if (Math.abs(needleErr) < 0.15F && Math.abs(needleVel) < 0.15F) {
                needle = needleTarget;
                needleVel = 0.0F;
            }
        }

        // 4. Damped two-axis wrist kick springs (X-pitch for nod/latch, Z-roll for reject/blocked shake).
        float kick = Math.max(0.0F, 1.0F - age / 7.0F);
        float pitchTarget = switch (phase) {
            case BLOCKED -> -2.2F;
            case PENDING -> 1.2F * Mth.sin(age * 0.55F);
            case TIME_STOP_SPIN -> 2.4F * Mth.sin(age * 0.95F);
            default -> 0.0F;
        };
        float rollTarget = switch (phase) {
            case BLOCKED -> 2.1F * Mth.sin(age * 1.35F);
            case REJECTED -> -5.5F * kick * Mth.cos(age * 1.05F);
            case LOCKED -> -4.5F * Math.max(0.0F, 1.0F - age / 6.0F) * Mth.cos(age * 1.45F);
            case TIME_STOP_SPIN -> 3.2F * Mth.cos(age * 1.35F);
            default -> 0.0F;
        };
        pitchVel = (pitchVel + (pitchTarget - current.pitchKick()) * 0.58F) * 0.44F;
        float pitchKick = current.pitchKick() + pitchVel;
        if (Math.abs(pitchTarget - pitchKick) < 0.04F && Math.abs(pitchVel) < 0.04F) {
            pitchKick = pitchTarget;
            pitchVel = 0.0F;
        }
        rollVel = (rollVel + (rollTarget - current.rollKick()) * 0.64F) * 0.46F;
        float rollKick = current.rollKick() + rollVel;
        if (Math.abs(rollTarget - rollKick) < 0.04F && Math.abs(rollVel) < 0.04F) {
            rollKick = rollTarget;
            rollVel = 0.0F;
        }

        // 5. Deploy world-projection pose blend (tilts watch slightly forward/outward during landing preview or Time Stop).
        float projectTarget = (decision.deploying() || isTimeStopSpin) && lidOpenTarget ? 1.0F : 0.0F;
        projectVel = (projectVel + (projectTarget - current.project()) * 0.52F) * 0.42F;
        float project = Mth.clamp(current.project() + projectVel, 0.0F, 1.0F);
        if (Math.abs(projectTarget - project) < 0.005F && Math.abs(projectVel) < 0.005F) {
            project = projectTarget;
            projectVel = 0.0F;
        }

        // 6. Emissive jewel brightness/pulse for readability in Twilight Forest gloom.
        float glowTarget = switch (phase.signal) {
            case IDLE -> 0.0F;
            case READY -> 0.88F + 0.12F * Mth.sin(age * 0.35F);
            case PENDING -> 0.62F + 0.38F * Mth.sin(age * 0.90F);
            case ACCEPT -> 1.0F;
            case REJECT -> 0.72F + 0.28F * Mth.cos(age * 1.15F);
        };
        float glow = approach(current.glow(), lid > 10.0F ? glowTarget : 0.0F, 0.45F);

        current = new Pose(lift, lid, needle, pitchKick, rollKick, project, glow, phase.signal);
        age++;
    }

    List<AudioCue> drainCues() {
        if (cues.isEmpty()) return List.of();
        var out = List.copyOf(cues);
        cues.clear();
        return out;
    }

    boolean hasPendingCues() {
        return !cues.isEmpty();
    }

    Pose sample(float partialTick) {
        float interpolatedNeedle = phase == Phase.TIME_STOP_SPIN
                ? wrapPositive(previous.needle() + needleVel * partialTick)
                : wrapPositive(previous.needle() + Mth.wrapDegrees(current.needle() - previous.needle()) * partialTick);
        return new Pose(
                Mth.lerp(partialTick, previous.lift(), current.lift()),
                Mth.lerp(partialTick, previous.lid(), current.lid()),
                interpolatedNeedle,
                Mth.lerp(partialTick, previous.pitchKick(), current.pitchKick()),
                Mth.lerp(partialTick, previous.rollKick(), current.rollKick()),
                Mth.lerp(partialTick, previous.project(), current.project()),
                Mth.lerp(partialTick, previous.glow(), current.glow()),
                current.signal());
    }

    private static float wrapPositive(float deg) {
        float w = deg % 360.0F;
        return w < 0.0F ? w + 360.0F : w;
    }

    private static float approach(float from, float to, float speed) {
        return Math.abs(from - to) < 0.005F ? to : Mth.lerp(speed, from, to);
    }

    /** A reply can complete only the outstanding request; expiration is not a rejection. */
    static final class Feedback {
        private long sequence;
        private long eventCounter;
        private int remaining;
        @Nullable private Decision decision;

        long begin(float angle) {
            long id = ++sequence;
            decision = new Decision(Phase.PENDING, angle, false, ++eventCounter);
            remaining = REPLY_TICKS;
            return id;
        }

        boolean resolve(long id, boolean accepted) {
            if (decision == null || decision.phase() != Phase.PENDING || id != sequence) return false;
            finish(decision.angle(), accepted ? Phase.ACCEPTED : Phase.REJECTED);
            return true;
        }

        void finish(float angle, Phase phase) {
            decision = new Decision(phase, angle, false, ++eventCounter);
            remaining = switch (phase) {
                case CANCELLED -> CANCEL_TICKS;
                case LOCKED -> LOCKED_TICKS;
                default -> RESULT_TICKS;
            };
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
