package dev.twilightwonderland.dealer;

import dev.twilightwonderland.combat.revolver.RevolverSounds;
import dev.twilightwonderland.companion.CompanionNetwork;
import dev.twilightwonderland.companion.PocketWatchSounds;
import dev.twilightwonderland.sen.PlayerSen;
import dev.twilightwonderland.sound.WonderlandSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Authoritative Six-Chamber Duel combat director for {@link DealerBoss}.
 *
 * <p>Core loop:
 * <ul>
 *   <li>Maintains a real 6-chamber revolver drum (Phase 1: 3 Live / 3 Blank; Phase 2: 4 Live / 2 Blank).</li>
 *   <li>Live draws fire luminous cursed bullets; Blank dry-clicks immediately chain into a bare-claw
 *       {@link DealerBossAction#CLAW_LUNGE} ambush!</li>
 *   <li>Every dangerous move has high-reward counterplay: deflect Golden Trump Cards from
 *       {@link DealerBossAction#CARD_FAN} or {@link DealerBossAction#DEVILS_WAGER}, interrupt
 *       {@link DealerBossAction#RELOAD} for a 1.5x {@link DealerBossAction#STAGGER}, shield-parry
 *       claw combos or bullets, and strike {@link DealerChipEntity} mines to cash them in for +SEN.</li>
 * </ul>
 */
public final class DealerBossCombat {
    public static final float MAX_HEALTH = 260.0F;
    public static final double BASE_ATTACK_DAMAGE = 9.0D;
    public static final double BASE_ARMOR = 8.0D;
    public static final double BASE_ARMOR_TOUGHNESS = 2.0D;
    public static final float PHASE2_HP_RATIO = 0.50F;
    public static final float NORMAL_HIT_CAP = 24.0F;
    public static final float PUNISH_HIT_CAP = 38.0F;
    public static final float STAGGER_MULTIPLIER = 1.50F;
    public static final float RELOAD_INTERRUPT_DAMAGE = 20.0F;
    public static final float WAGER_INTERRUPT_DAMAGE = 24.0F;
    public static final float WAGER_BACKFIRE_DAMAGE = 34.0F;
    public static final float TRUMP_CARD_RESONANCE_DAMAGE = 20.0F;
    public static final float POISE_STAGGER_THRESHOLD = 65.0F;

    /** Pure server-side 6-chamber cylinder (also testable standalone). */
    public static final class Cylinder {
        private final Random random;
        private final boolean[] chambers = new boolean[6];
        private int next = 6;

        public Cylinder(Random random) {
            this.random = random;
            reload(1);
        }

        public void reload(int phase) {
            int liveCount = phase >= 2 ? 4 : 3;
            next = 0;
            for (int i = 0; i < 6; i++) {
                chambers[i] = random.nextInt(6 - i) < liveCount;
                if (chambers[i]) liveCount--;
            }
        }

        public int remaining() { return 6 - next; }
        public boolean isEmpty() { return next >= 6; }

        public int liveRemaining() {
            int c = 0;
            for (int i = next; i < 6; i++) if (chambers[i]) c++;
            return c;
        }

        public boolean draw() {
            if (next >= 6) throw new IllegalStateException("Cylinder empty");
            return chambers[next++];
        }

        /** Bitmask of spent chambers (bits 0..5 = 1 when spent). */
        public int spentMask() {
            int mask = 0;
            for (int i = 0; i < next && i < 6; i++) mask |= (1 << i);
            return mask;
        }

        public void restore(int remaining) {
            int rem = Mth.clamp(remaining, 0, 6);
            reload(1);
            next = 6 - rem;
        }
    }

    private final DealerBoss boss;
    private final Cylinder cylinder;
    private final Set<UUID> struckThisSwing = new HashSet<>();

    private DealerBossAction action = DealerBossAction.IDLE;
    private int actionTick;
    private int sequence;
    private int phase = 1;
    private boolean strafing;
    private int strafeDir = 1;
    private int strafeTimer;

    private int decisionCooldown = 14;
    private int clawCooldown;
    private int shotCooldown;
    private int cardCooldown = 30;
    private int chipCooldown = 80;
    private int stepCooldown = 90;
    private int fanCooldown = 100;
    private int wagerCooldown = 160;
    private DealerBossAction lastAttack = DealerBossAction.IDLE;

    private float poiseDamage;
    private float reloadDamageAccum;
    private float wagerDamageAccum;
    private boolean aiming;
    private float aimYaw;
    private float aimPitch;
    private float wagerProgress;
    private Vec3 stepDest = Vec3.ZERO;
    private boolean dirtySync = true;

    public DealerBossCombat(DealerBoss boss) {
        this.boss = boss;
        this.cylinder = new Cylinder(new Random(boss.getRandom().nextLong()));
    }

    public DealerBossAction action() { return action; }
    public int actionTick() { return actionTick; }
    public int sequence() { return sequence; }
    public int phase() { return phase; }
    public int remainingChambers() { return cylinder.remaining(); }
    public int spentMask() { return cylinder.spentMask(); }
    public boolean isStrafing() { return strafing; }
    public boolean isAiming() { return aiming; }
    public float aimYaw() { return aimYaw; }
    public float aimPitch() { return aimPitch; }
    public float wagerProgress() { return wagerProgress; }
    public boolean busy() { return action != DealerBossAction.IDLE; }

    /** Pure rule: effective health damage after soft caps, stagger bonus, and phase-shift mitigation. */
    public static float computeEffectiveDamage(
            float rawAmount,
            DealerBossAction currentAction,
            boolean bypassInvuln,
            boolean isResonance
    ) {
        if (bypassInvuln) return rawAmount;
        if (currentAction == DealerBossAction.PHASE_SHIFT || currentAction == DealerBossAction.EMERGE) {
            return rawAmount * 0.15F;
        }
        if (isResonance) {
            return Math.min(PUNISH_HIT_CAP, Math.max(TRUMP_CARD_RESONANCE_DAMAGE, rawAmount));
        }
        if (currentAction == DealerBossAction.STAGGER || currentAction == DealerBossAction.PARRY_RECOIL) {
            return Math.min(PUNISH_HIT_CAP, rawAmount * STAGGER_MULTIPLIER);
        }
        return Math.min(NORMAL_HIT_CAP, rawAmount);
    }

    public static boolean shouldEnterPhase2(int currentPhase, float healthRatio) {
        return currentPhase < 2 && healthRatio <= PHASE2_HP_RATIO;
    }

    public static boolean shouldInterruptReload(DealerBossAction action, float accumulatedDamage) {
        return action == DealerBossAction.RELOAD && accumulatedDamage >= RELOAD_INTERRUPT_DAMAGE;
    }

    public static boolean shouldInterruptWager(DealerBossAction action, int actionTick, float accumulatedDamage) {
        return action == DealerBossAction.DEVILS_WAGER
                && actionTick < DealerBossAction.DEVILS_WAGER.activeStartTick
                && accumulatedDamage >= WAGER_INTERRUPT_DAMAGE;
    }

    public static boolean isBlankFollowupEligible(boolean chamberWasLive, DealerBossAction action) {
        return !chamberWasLive && action == DealerBossAction.REVOLVER_DRAW;
    }

    void restoreSaved(int savedPhase, int savedRemaining) {
        this.phase = Mth.clamp(savedPhase, 1, 2);
        this.cylinder.restore(savedRemaining);
        this.dirtySync = true;
    }

    public void receiveClientState(DealerBossNetwork.State s) {
        if (s.sequence() != this.sequence || s.action() != this.action) {
            this.sequence = s.sequence();
            this.action = s.action();
            boss.onClientActionChanged(this.action);
        }
        this.actionTick = s.actionTick();
        this.phase = s.phase();
        this.cylinder.restore(s.remainingChambers());
        this.strafing = s.strafing();
        this.aiming = s.aiming();
        this.aimYaw = s.aimYaw();
        this.aimPitch = s.aimPitch();
        this.wagerProgress = s.wagerProgress();
    }

    public void startEmerge() {
        startAction(DealerBossAction.EMERGE);
    }

    public void onDamageTaken(float effectiveAmount, boolean isResonance) {
        if (boss.isDeadOrDying()) return;
        if (action == DealerBossAction.RELOAD) {
            reloadDamageAccum += effectiveAmount;
            if (shouldInterruptReload(action, reloadDamageAccum)) {
                triggerReloadJamStagger();
                return;
            }
        } else if (action == DealerBossAction.DEVILS_WAGER && actionTick < action.activeStartTick) {
            wagerDamageAccum += effectiveAmount;
            if (shouldInterruptWager(action, actionTick, wagerDamageAccum)) {
                triggerWagerBackfire();
                return;
            }
        }
        if (action != DealerBossAction.STAGGER && action != DealerBossAction.PHASE_SHIFT
                && action != DealerBossAction.DEATH && action != DealerBossAction.EMERGE) {
            poiseDamage += isResonance ? effectiveAmount * 1.4F : effectiveAmount * 0.55F;
            if (poiseDamage >= POISE_STAGGER_THRESHOLD) {
                poiseDamage = 0.0F;
                triggerStagger();
            }
        }
    }

    public void onDeflectedTrumpCardHit(DealerCardProjectile card) {
        if (boss.isDeadOrDying()) return;
        if (action == DealerBossAction.DEVILS_WAGER && actionTick < action.activeStartTick) {
            triggerWagerBackfire();
            return;
        }
        poiseDamage += 36.0F;
        if (poiseDamage >= POISE_STAGGER_THRESHOLD || action == DealerBossAction.RELOAD) {
            poiseDamage = 0.0F;
            triggerStagger();
        } else if (action != DealerBossAction.PHASE_SHIFT && action != DealerBossAction.STAGGER) {
            startAction(DealerBossAction.PARRY_RECOIL);
        }
    }

    public void onPerfectShieldParry() {
        if (boss.isDeadOrDying()) return;
        poiseDamage += 24.0F;
        if (poiseDamage >= POISE_STAGGER_THRESHOLD) {
            poiseDamage = 0.0F;
            triggerStagger();
        }
    }

    private void triggerReloadJamStagger() {
        reloadDamageAccum = 0.0F;
        poiseDamage = 0.0F;
        boss.level().playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                SoundEvents.ITEM_BREAK, SoundSource.HOSTILE, 1.0F, 0.72F);
        boss.level().playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                RevolverSounds.DRY.get(), SoundSource.HOSTILE, 1.0F, 0.65F);
        if (boss.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.CRIT, boss.getX(), boss.getY() + 1.5, boss.getZ(), 20, 0.45, 0.35, 0.45, 0.14);
            sl.sendParticles(ParticleTypes.LARGE_SMOKE, boss.getX(), boss.getY() + 1.4, boss.getZ(), 10, 0.3, 0.3, 0.3, 0.04);
        }
        startAction(DealerBossAction.STAGGER);
    }

    private void triggerWagerBackfire() {
        wagerDamageAccum = 0.0F;
        poiseDamage = 0.0F;
        aiming = false;
        wagerProgress = 0.0F;
        boss.applyBackfireDamage(WAGER_BACKFIRE_DAMAGE);
        boss.level().playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                RevolverSounds.FIRE.get(), SoundSource.HOSTILE, 1.1F, 0.62F);
        boss.level().playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                SoundEvents.CHAIN_BREAK, SoundSource.HOSTILE, 1.0F, 0.75F);
        if (boss.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.FLAME, boss.getX(), boss.getY() + 1.5, boss.getZ(), 28, 0.5, 0.4, 0.5, 0.12);
            sl.sendParticles(ParticleTypes.ENCHANTED_HIT, boss.getX(), boss.getY() + 1.5, boss.getZ(), 24, 0.6, 0.5, 0.6, 0.14);
        }
        startAction(DealerBossAction.STAGGER);
    }

    private void triggerStagger() {
        aiming = false;
        wagerProgress = 0.0F;
        boss.level().playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 0.65F, 0.55F);
        startAction(DealerBossAction.STAGGER);
    }

    public void tickServer() {
        if (boss.level().isClientSide) return;

        if (boss.isDeadOrDying()) {
            if (action != DealerBossAction.DEATH) {
                aiming = false;
                wagerProgress = 0.0F;
                startAction(DealerBossAction.DEATH);
            } else {
                actionTick++;
            }
            flushSyncIfNeeded();
            return;
        }

        decrementCooldowns();

        float hpRatio = boss.getHealth() / Math.max(1.0F, boss.getMaxHealth());
        if (shouldEnterPhase2(phase, hpRatio) && action == DealerBossAction.IDLE) {
            enterPhase2();
        }

        LivingEntity target = boss.getTarget();
        if (target != null && !validTarget(target)) {
            boss.setTarget(null);
            target = null;
        }

        if (action != DealerBossAction.IDLE) {
            tickActiveAction(target);
        } else {
            aiming = false;
            wagerProgress = 0.0F;
            tickIdleAndSelect(target);
        }

        if (phase >= 2 && boss.tickCount % 4 == 0 && boss.level() instanceof ServerLevel sl) {
            double angle = boss.tickCount * 0.12;
            sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                    boss.getX() + Math.cos(angle) * 0.9, boss.getY() + 0.3, boss.getZ() + Math.sin(angle) * 0.9,
                    1, 0, 0.03, 0, 0);
        }

        flushSyncIfNeeded();
    }

    private void decrementCooldowns() {
        if (decisionCooldown > 0) decisionCooldown--;
        if (clawCooldown > 0) clawCooldown--;
        if (shotCooldown > 0) shotCooldown--;
        if (cardCooldown > 0) cardCooldown--;
        if (chipCooldown > 0) chipCooldown--;
        if (stepCooldown > 0) stepCooldown--;
        if (fanCooldown > 0) fanCooldown--;
        if (wagerCooldown > 0) wagerCooldown--;
        if (strafeTimer > 0) strafeTimer--;
    }

    public boolean validTarget(LivingEntity target) {
        if (target == null || !target.isAlive() || target.level() != boss.level()) return false;
        if (target instanceof DealerBoss) return false;
        if (target instanceof Player p && (p.isCreative() || p.isSpectator())) return false;
        return boss.distanceToSqr(target) <= 48.0 * 48.0;
    }

    private void enterPhase2() {
        phase = 2;
        poiseDamage = 0.0F;
        wagerCooldown = 80;
        fanCooldown = 40;
        boss.getNavigation().stop();
        startAction(DealerBossAction.PHASE_SHIFT);
        boss.level().playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                SoundEvents.CHAIN_BREAK, SoundSource.HOSTILE, 1.0F, 0.65F);
        if (WonderlandSounds.VOID_HUM.isPresent()) {
            boss.level().playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                    WonderlandSounds.VOID_HUM.get(), SoundSource.HOSTILE, 0.9F, 0.85F);
        }
        if (boss.getTarget() instanceof ServerPlayer sp) {
            CompanionNetwork.sendRabbitWhisper(sp, CompanionNetwork.DialogueSpeaker.INNER_VOICE,
                    Dealer.text("boss.phase2_line"));
        }
    }

    private void tickIdleAndSelect(LivingEntity target) {
        if (target == null) {
            setStrafing(false);
            boss.getNavigation().stop();
            return;
        }
        faceTarget(target, 18.0F);
        double dist = boss.distanceTo(target);

        // Must reload when all 6 chambers are empty!
        if (cylinder.isEmpty() && decisionCooldown <= 0) {
            startAction(DealerBossAction.RELOAD);
            return;
        }

        // Smooth duelist positioning: prefer 5.5-9.5 blocks when loaded, close in slightly for pressure
        if (dist > 10.5) {
            setStrafing(false);
            boss.getNavigation().moveTo(target, phase >= 2 ? 1.22 : 1.08);
        } else if (dist < 3.6) {
            setStrafing(false);
            boss.getNavigation().stop();
        } else {
            boss.getNavigation().stop();
            setStrafing(true);
            if (strafeTimer <= 0) {
                strafeDir = boss.getRandom().nextBoolean() ? 1 : -1;
                strafeTimer = 26 + boss.getRandom().nextInt(26);
            }
            double speed = phase >= 2 ? 0.16 : 0.12;
            Vec3 toTarget = target.position().subtract(boss.position());
            Vec3 flat = new Vec3(toTarget.x, 0, toTarget.z).normalize();
            Vec3 side = new Vec3(-flat.z * strafeDir, 0, flat.x * strafeDir);
            double radial = dist < 5.5 ? -0.35 : (dist > 8.5 ? 0.35 : 0.0);
            Vec3 move = side.scale(speed).add(flat.scale(speed * radial));
            boss.setDeltaMovement(boss.getDeltaMovement().lerp(new Vec3(move.x, boss.getDeltaMovement().y, move.z), 0.35));
        }

        if (decisionCooldown > 0) return;

        // Weighted move selection with cooldowns & anti-repeat
        if (phase >= 2 && wagerCooldown <= 0 && dist >= 5.0 && dist <= 22.0 && boss.hasLineOfSight(target)) {
            startAction(DealerBossAction.DEVILS_WAGER);
            wagerCooldown = 440;
            return;
        }
        if (dist <= 3.7 && clawCooldown <= 0) {
            startAction(DealerBossAction.CLAW_COMBO);
            clawCooldown = phase >= 2 ? 52 : 68;
            return;
        }
        if (dist <= 4.2 && stepCooldown <= 0 && boss.getRandom().nextFloat() < 0.55F) {
            beginShadowStep(target);
            return;
        }

        // Mid/long-range rotation
        int roll = boss.getRandom().nextInt(100);
        if (phase >= 2 && fanCooldown <= 0 && cylinder.remaining() >= 3 && boss.hasLineOfSight(target) && roll < 32) {
            startAction(DealerBossAction.FAN_HAMMER);
            fanCooldown = 140;
            return;
        }
        if (shotCooldown <= 0 && !cylinder.isEmpty() && boss.hasLineOfSight(target) && lastAttack != DealerBossAction.REVOLVER_DRAW && roll < 58) {
            startAction(DealerBossAction.REVOLVER_DRAW);
            shotCooldown = phase >= 2 ? 42 : 58;
            return;
        }
        if (cardCooldown <= 0 && boss.hasLineOfSight(target) && lastAttack != DealerBossAction.CARD_FAN && roll < 80) {
            startAction(DealerBossAction.CARD_FAN);
            cardCooldown = phase >= 2 ? 72 : 95;
            return;
        }
        if (chipCooldown <= 0 && dist <= 18.0) {
            startAction(DealerBossAction.CHIP_TOSS);
            chipCooldown = phase >= 2 ? 130 : 165;
            return;
        }
        if (stepCooldown <= 0 && dist > 11.0) {
            beginShadowStep(target);
            return;
        }
        // Fallback: revolver draw or card fan
        if (!cylinder.isEmpty() && boss.hasLineOfSight(target)) {
            startAction(DealerBossAction.REVOLVER_DRAW);
            shotCooldown = 48;
        } else if (cardCooldown <= 10) {
            startAction(DealerBossAction.CARD_FAN);
            cardCooldown = 80;
        }
    }

    private void beginShadowStep(LivingEntity target) {
        stepDest = chooseFlankPosition(target);
        stepCooldown = phase >= 2 ? 105 : 140;
        startAction(DealerBossAction.SHADOW_STEP);
    }

    private void tickActiveAction(LivingEntity target) {
        actionTick++;
        boss.getNavigation().stop();
        setStrafing(false);

        switch (action) {
            case EMERGE -> {
                if (target != null) faceTarget(target, 24.0F);
                if (actionTick == 5) {
                    boss.level().playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                            RevolverSounds.SPIN.get(), SoundSource.HOSTILE, 0.85F, 1.05F);
                    if (boss.level() instanceof ServerLevel sl) {
                        sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, boss.getX(), boss.getY() + 1.4, boss.getZ(),
                                8, 0.35, 0.45, 0.35, 0.03);
                    }
                }
            }
            case CLAW_COMBO -> {
                if (target != null && (actionTick < 10 || (actionTick >= 16 && actionTick < 25))) {
                    faceTarget(target, 22.0F);
                }
                if (actionTick == 9 || actionTick == 24) {
                    lungeForward(actionTick == 9 ? 0.38 : 0.50);
                    boss.level().playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                            SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 0.95F, actionTick == 9 ? 1.15F : 0.78F);
                    spawnClawArcParticles(actionTick == 24);
                }
                if (actionTick == 11) struckThisSwing.clear();
                if (actionTick >= 11 && actionTick <= 13) performClawSweep(3.4, 90.0, 8.0F, false);
                if (actionTick == 26) struckThisSwing.clear();
                if (actionTick >= 26 && actionTick <= 29) performClawSweep(3.9, 125.0, 12.0F, true);
            }
            case CLAW_LUNGE -> {
                if (target != null && actionTick < 9) faceTarget(target, 30.0F);
                if (actionTick == 6) {
                    lungeToward(target, 1.15);
                    if (boss.level() instanceof ServerLevel sl) {
                        sl.sendParticles(ParticleTypes.LARGE_SMOKE, boss.getX(), boss.getY() + 1.1, boss.getZ(), 14, 0.35, 0.45, 0.35, 0.04);
                        sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, boss.getX(), boss.getY() + 1.15, boss.getZ(), 8, 0.3, 0.35, 0.3, 0.03);
                    }
                    boss.level().playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                            SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 1.0F, 0.88F);
                }
                if (actionTick == 10) {
                    struckThisSwing.clear();
                    spawnClawArcParticles(true);
                }
                if (actionTick >= 10 && actionTick <= 13) performClawSweep(3.8, 115.0, 11.0F, true);
            }
            case REVOLVER_DRAW -> {
                if (target != null && actionTick < 13) {
                    faceTarget(target, 26.0F);
                    updateAimLine(target);
                }
                if (actionTick == 4) {
                    aiming = true;
                    dirtySync = true;
                    boss.level().playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                            RevolverSounds.COCK.get(), SoundSource.HOSTILE, 0.95F, 0.92F);
                }
                if (actionTick == 14) {
                    aiming = false;
                    dirtySync = true;
                    boolean live = !cylinder.isEmpty() && cylinder.draw();
                    if (live) {
                        fireBullet(target, false);
                    } else {
                        // Signature Blank Mindgame: crisp dry-fire click -> immediate bare-claw ambush lunge!
                        boss.level().playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                                RevolverSounds.DRY.get(), SoundSource.HOSTILE, 1.0F, 1.06F);
                        if (boss.level() instanceof ServerLevel sl) {
                            sl.sendParticles(ParticleTypes.SMOKE, boss.getX(), boss.getY() + 1.55, boss.getZ(), 8, 0.15, 0.15, 0.15, 0.03);
                        }
                        if (target != null && isBlankFollowupEligible(false, action) && boss.distanceTo(target) <= 13.0) {
                            startAction(DealerBossAction.CLAW_LUNGE);
                            return;
                        }
                    }
                }
            }
            case FAN_HAMMER -> {
                if (target != null && actionTick < 32) {
                    faceTarget(target, 22.0F);
                    updateAimLine(target);
                }
                if (actionTick == 5) {
                    aiming = true;
                    dirtySync = true;
                    boss.level().playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                            RevolverSounds.COCK.get(), SoundSource.HOSTILE, 0.9F, 1.08F);
                }
                if (actionTick == 12 || actionTick == 21 || actionTick == 30) {
                    if (!cylinder.isEmpty()) {
                        boolean live = cylinder.draw();
                        if (live) {
                            fireBullet(target, false);
                        } else {
                            boss.level().playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                                    RevolverSounds.DRY.get(), SoundSource.HOSTILE, 0.95F, 1.12F);
                        }
                        dirtySync = true;
                    }
                }
                if (actionTick >= 32 && aiming) {
                    aiming = false;
                    dirtySync = true;
                }
            }
            case CARD_FAN -> {
                if (target != null && actionTick < 14) faceTarget(target, 24.0F);
                if (actionTick == 14 && target != null) {
                    fireCardFan(target);
                }
            }
            case CHIP_TOSS -> {
                if (target != null && actionTick < 12) faceTarget(target, 22.0F);
                if (actionTick == 12 && target != null) {
                    spawnChipMines(target);
                }
            }
            case SHADOW_STEP -> {
                if (actionTick == 1 && boss.level() instanceof ServerLevel sl) {
                    // 0.50s arrival card-shimmer telegraph at destination (zero jumpscare!)
                    sl.sendParticles(ParticleTypes.ENCHANTED_HIT, stepDest.x, stepDest.y + 1.0, stepDest.z, 18, 0.35, 0.6, 0.35, 0.05);
                }
                if (actionTick % 2 == 0 && actionTick < 10 && boss.level() instanceof ServerLevel sl) {
                    sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, stepDest.x, stepDest.y + 0.5, stepDest.z, 4, 0.25, 0.45, 0.25, 0.02);
                }
                if (actionTick == 10) {
                    if (boss.level() instanceof ServerLevel sl) {
                        sl.sendParticles(ParticleTypes.LARGE_SMOKE, boss.getX(), boss.getY() + 1.2, boss.getZ(), 18, 0.4, 0.7, 0.4, 0.04);
                        sl.sendParticles(ParticleTypes.CRIT, boss.getX(), boss.getY() + 1.2, boss.getZ(), 12, 0.35, 0.5, 0.35, 0.08);
                    }
                    boss.teleportTo(stepDest.x, stepDest.y, stepDest.z);
                    if (target != null) faceTarget(target, 180.0F);
                    boss.level().playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                            SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 0.75F, 1.35F);
                    if (boss.level() instanceof ServerLevel sl) {
                        sl.sendParticles(ParticleTypes.LARGE_SMOKE, boss.getX(), boss.getY() + 1.2, boss.getZ(), 16, 0.4, 0.7, 0.4, 0.04);
                    }
                }
            }
            case RELOAD -> {
                if (target != null) faceTarget(target, 10.0F);
                if (actionTick == 5) {
                    boss.level().playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                            RevolverSounds.OPEN.get(), SoundSource.HOSTILE, 0.95F, 0.95F);
                } else if (actionTick == 12 || actionTick == 17 || actionTick == 22 || actionTick == 27) {
                    boss.level().playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                            RevolverSounds.SEAT.get(), SoundSource.HOSTILE, 0.85F, 0.92F + actionTick * 0.008F);
                    if (boss.level() instanceof ServerLevel sl) {
                        Vec3 chest = boss.position().add(Vec3.directionFromRotation(0, boss.yBodyRot).scale(0.65)).add(0, 1.38, 0);
                        sl.sendParticles(ParticleTypes.CRIT, chest.x, chest.y, chest.z, 3, 0.12, 0.1, 0.12, 0.04);
                    }
                } else if (actionTick == 32) {
                    boss.level().playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                            RevolverSounds.SPIN.get(), SoundSource.HOSTILE, 0.95F, 1.0F);
                } else if (actionTick == 39) {
                    cylinder.reload(phase);
                    dirtySync = true;
                    boss.level().playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                            RevolverSounds.CLOSE.get(), SoundSource.HOSTILE, 0.95F, 1.0F);
                    if (boss.level() instanceof ServerLevel sl) {
                        Vec3 chest = boss.position().add(Vec3.directionFromRotation(0, boss.yBodyRot).scale(0.65)).add(0, 1.45, 0);
                        sl.sendParticles(ParticleTypes.ENCHANTED_HIT, chest.x, chest.y, chest.z, 10, 0.25, 0.2, 0.25, 0.08);
                    }
                }
            }
            case PHASE_SHIFT -> {
                if (target != null) faceTarget(target, 14.0F);
                if (actionTick >= 4 && actionTick < 26 && actionTick % 3 == 0 && boss.level() instanceof ServerLevel sl) {
                    // Swirling converging dark-flame buildup while hunched before the explosion
                    double r = 2.6 - (actionTick / 26.0) * 1.6;
                    for (int i = 0; i < 6; i++) {
                        double a = actionTick * 0.22 + i * (Math.PI * 2.0 / 6.0);
                        sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                                boss.getX() + Math.cos(a) * r, boss.getY() + 0.5 + (actionTick / 26.0) * 0.9,
                                boss.getZ() + Math.sin(a) * r, 1, 0, 0.02, 0, 0.01);
                    }
                }
                if (actionTick == 26 && boss.level() instanceof ServerLevel sl) {
                    cylinder.reload(2);
                    dirtySync = true;
                    // Six phantom candles erupt in a circle around the Dealer
                    for (int i = 0; i < 6; i++) {
                        double a = (i / 6.0) * Math.PI * 2.0;
                        double px = boss.getX() + Math.cos(a) * 2.4;
                        double pz = boss.getZ() + Math.sin(a) * 2.4;
                        sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, px, boss.getY() + 0.9, pz, 16, 0.12, 0.55, 0.12, 0.04);
                        sl.sendParticles(ParticleTypes.FLAME, px, boss.getY() + 1.1, pz, 10, 0.1, 0.25, 0.1, 0.03);
                    }
                    sl.sendParticles(ParticleTypes.LARGE_SMOKE, boss.getX(), boss.getY() + 1.4, boss.getZ(), 20, 0.7, 0.7, 0.7, 0.06);
                    sl.playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                            RevolverSounds.SPIN.get(), SoundSource.HOSTILE, 1.0F, 0.85F);
                    sl.playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                            SoundEvents.FIRECHARGE_USE, SoundSource.HOSTILE, 0.95F, 0.72F);
                    // Gentle knockback pulse so players prepare for Phase 2 tempo
                    for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, boss.getBoundingBox().inflate(4.5),
                            ent -> ent.isAlive() && ent != boss)) {
                        Vec3 push = e.position().subtract(boss.position()).normalize();
                        e.push(push.x * 0.8, 0.35, push.z * 0.8);
                    }
                }
            }
            case DEVILS_WAGER -> {
                wagerProgress = Mth.clamp(actionTick / (float) action.activeStartTick, 0.0F, 1.0F);
                if (target != null && actionTick < 42) {
                    faceTarget(target, 20.0F);
                    updateAimLine(target);
                }
                if (actionTick == 6) {
                    aiming = true;
                    dirtySync = true;
                    boss.level().playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                            RevolverSounds.SPIN.get(), SoundSource.HOSTILE, 1.0F, 0.82F);
                    spawnWagerOrbitCards();
                }
                if (actionTick == 16 || actionTick == 28 || actionTick == 38) {
                    boss.level().playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                            PocketWatchSounds.TICK.get(), SoundSource.HOSTILE, 0.9F, 0.85F + actionTick * 0.015F);
                    if (boss.level() instanceof ServerLevel sl) {
                        Vec3 muzzle = bossMuzzlePos();
                        sl.sendParticles(ParticleTypes.END_ROD, muzzle.x, muzzle.y, muzzle.z, 6, 0.14, 0.14, 0.14, 0.05);
                    }
                }
                if (actionTick == 40) {
                    // Crisp hammer cock right before discharge so players can time a last-millisecond dodge/parry!
                    boss.level().playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                            RevolverSounds.COCK.get(), SoundSource.HOSTILE, 1.05F, 0.78F);
                }
                if (actionTick == 44) {
                    aiming = false;
                    wagerProgress = 0.0F;
                    dirtySync = true;
                    fireBullet(target, true);
                }
            }
            case STAGGER, PARRY_RECOIL, DEATH, IDLE -> {}
        }

        if (actionTick >= action.durationTicks) {
            DealerBossAction finished = action;
            aiming = false;
            wagerProgress = 0.0F;
            reloadDamageAccum = 0.0F;
            wagerDamageAccum = 0.0F;
            if (finished.isAttack()) lastAttack = finished;
            action = DealerBossAction.IDLE;
            actionTick = 0;
            decisionCooldown = finished == DealerBossAction.STAGGER ? 26 : (phase >= 2 ? 12 : 18);
            dirtySync = true;
        }
    }

    private void performClawSweep(double range, double arcDeg, float damage, boolean parryableHeavy) {
        if (!(boss.level() instanceof ServerLevel sl)) return;
        Vec3 forward = Vec3.directionFromRotation(0, boss.yBodyRot);
        double cosHalf = Math.cos(Math.toRadians(arcDeg * 0.5));
        AABB box = boss.getBoundingBox().inflate(range, 1.4, range);
        for (LivingEntity victim : sl.getEntitiesOfClass(LivingEntity.class, box,
                e -> e.isAlive() && e != boss && !(e instanceof DealerBoss))) {
            if (struckThisSwing.contains(victim.getUUID())) continue;
            Vec3 delta = victim.position().subtract(boss.position());
            double dist = delta.horizontalDistance();
            if (dist > range) continue;
            Vec3 flat = dist > 1e-4 ? new Vec3(delta.x / dist, 0, delta.z / dist) : forward;
            if (flat.dot(forward) < cosHalf && dist > 1.2) continue;

            struckThisSwing.add(victim.getUUID());
            if (victim instanceof Player player && player.isBlocking()) {
                Vec3 toBoss = boss.position().subtract(player.position()).normalize();
                if (player.getLookAngle().dot(toBoss) > 0.15) {
                    sl.playSound(null, player.getX(), player.getY(), player.getZ(),
                            SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 1.0F, 1.15F);
                    sl.sendParticles(ParticleTypes.CRIT, player.getX(), player.getY() + 1.1, player.getZ(), 10, 0.2, 0.2, 0.2, 0.1);
                    if (parryableHeavy) {
                        onPerfectShieldParry();
                        if (action != DealerBossAction.STAGGER) {
                            startAction(DealerBossAction.PARRY_RECOIL);
                        }
                    }
                    return;
                }
            }
            if (victim.hurt(boss.damageSources().mobAttack(boss), damage)) {
                sl.sendParticles(ParticleTypes.DAMAGE_INDICATOR, victim.getX(), victim.getY() + 1.0, victim.getZ(), 5, 0.25, 0.25, 0.25, 0.08);
                if (victim instanceof ServerPlayer sp && parryableHeavy) {
                    PlayerSen.set(sp, Math.max(0, PlayerSen.get(sp) - 3));
                }
            }
        }
    }

    private Vec3 bossMuzzlePos() {
        Vec3 forward = Vec3.directionFromRotation(0, boss.yBodyRot);
        Vec3 right = new Vec3(-forward.z, 0, forward.x);
        double yOff = action == DealerBossAction.FAN_HAMMER ? 1.38 : 1.62;
        return boss.position().add(forward.scale(1.18)).add(right.scale(0.32)).add(0, yOff, 0);
    }

    private void spawnClawArcParticles(boolean heavy) {
        if (!(boss.level() instanceof ServerLevel sl)) return;
        Vec3 forward = Vec3.directionFromRotation(0, boss.yBodyRot);
        double r = heavy ? 2.2 : 1.75;
        int steps = heavy ? 9 : 6;
        for (int i = 0; i < steps; i++) {
            float deg = -55.0F + (110.0F * i / Math.max(1, steps - 1));
            Vec3 p = boss.position().add(forward.yRot(deg * Mth.DEG_TO_RAD).scale(r)).add(0, 1.35, 0);
            sl.sendParticles(heavy ? ParticleTypes.CRIT : ParticleTypes.SMOKE, p.x, p.y, p.z, 2, 0.08, 0.08, 0.08, 0.04);
            if (heavy && i % 2 == 0) {
                sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, p.x, p.y, p.z, 1, 0.05, 0.05, 0.05, 0.01);
            }
        }
    }

    private void fireBullet(LivingEntity target, boolean goldenWager) {
        if (!(boss.level() instanceof ServerLevel sl)) return;
        Vec3 muzzle = bossMuzzlePos();
        Vec3 dir;
        if (target != null && target.isAlive()) {
            dir = target.getEyePosition().add(0, -0.2, 0).subtract(muzzle).normalize();
        } else {
            dir = Vec3.directionFromRotation(aimPitch, aimYaw);
        }
        DealerBulletProjectile bullet = new DealerBulletProjectile(sl, boss, goldenWager);
        bullet.setPos(muzzle.x, muzzle.y, muzzle.z);
        bullet.setDeltaMovement(dir.scale(goldenWager ? 2.15 : 1.75));
        sl.addFreshEntity(bullet);
        sl.playSound(null, muzzle.x, muzzle.y, muzzle.z, RevolverSounds.FIRE.get(),
                SoundSource.HOSTILE, goldenWager ? 1.15F : 0.95F, goldenWager ? 0.72F : 0.92F);
        sl.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, goldenWager ? 18 : 10, 0.1, 0.1, 0.1, 0.05);
        sl.sendParticles(ParticleTypes.LARGE_SMOKE, muzzle.x, muzzle.y, muzzle.z, goldenWager ? 12 : 8, 0.14, 0.14, 0.14, 0.03);
        if (goldenWager) {
            sl.sendParticles(ParticleTypes.END_ROD, muzzle.x, muzzle.y, muzzle.z, 14, 0.2, 0.2, 0.2, 0.08);
        }
    }

    private void fireCardFan(LivingEntity target) {
        if (!(boss.level() instanceof ServerLevel sl)) return;
        int count = phase >= 2 ? 5 : 3;
        int goldenIdx = boss.getRandom().nextInt(count);
        Vec3 origin = boss.getEyePosition().add(0, -0.2, 0);
        Vec3 baseDir = target.getEyePosition().add(0, -0.2, 0).subtract(origin).normalize();
        double spreadDeg = phase >= 2 ? 12.0 : 15.0;
        for (int i = 0; i < count; i++) {
            double yawOffset = (i - (count - 1) * 0.5) * spreadDeg;
            Vec3 dir = baseDir.yRot((float) Math.toRadians(yawOffset)).normalize();
            boolean golden = (i == goldenIdx);
            DealerCardProjectile card = new DealerCardProjectile(sl, boss, golden, false);
            card.setPos(origin.x, origin.y, origin.z);
            card.setDeltaMovement(dir.scale(golden ? 0.95 : 1.15));
            sl.addFreshEntity(card);
        }
        sl.playSound(null, origin.x, origin.y, origin.z, SoundEvents.PLAYER_ATTACK_SWEEP,
                SoundSource.HOSTILE, 0.9F, 1.55F);
        sl.playSound(null, origin.x, origin.y, origin.z, SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.HOSTILE, 0.7F, 1.35F);
    }

    private void spawnWagerOrbitCards() {
        if (!(boss.level() instanceof ServerLevel sl)) return;
        for (int i = 0; i < 2; i++) {
            DealerCardProjectile card = new DealerCardProjectile(sl, boss, true, true);
            card.configureOrbit(i * Math.PI, 2.5, 40);
            Vec3 start = boss.position().add(Math.cos(i * Math.PI) * 2.5, 1.55, Math.sin(i * Math.PI) * 2.5);
            card.setPos(start.x, start.y, start.z);
            sl.addFreshEntity(card);
        }
    }

    private void spawnChipMines(LivingEntity target) {
        if (!(boss.level() instanceof ServerLevel sl)) return;
        double baseAngle = boss.getRandom().nextDouble() * Math.PI * 2.0;
        for (int i = 0; i < 3; i++) {
            double a = baseAngle + i * (Math.PI * 2.0 / 3.0);
            double r = 1.7 + boss.getRandom().nextDouble() * 1.1;
            double x = target.getX() + Math.cos(a) * r;
            double z = target.getZ() + Math.sin(a) * r;
            double y = target.getY();
            BlockPos col = BlockPos.containing(x, y, z);
            if (!sl.getBlockState(col.below()).isSolid()) {
                int topY = sl.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, col.getX(), col.getZ());
                if (Math.abs(topY - y) <= 3.0) y = topY;
            }
            sl.addFreshEntity(new DealerChipEntity(sl, x, y + 0.05, z, boss.getUUID()));
        }
        sl.playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                RevolverSounds.WHEEL_TICK.get(), SoundSource.HOSTILE, 0.9F, 1.25F);
    }

    private Vec3 chooseFlankPosition(LivingEntity target) {
        if (!(boss.level() instanceof ServerLevel sl)) return boss.position();
        double baseAngle = Math.atan2(boss.getZ() - target.getZ(), boss.getX() - target.getX());
        for (int attempt = 0; attempt < 6; attempt++) {
            double side = (attempt % 2 == 0 ? 1 : -1) * (1.1 + attempt * 0.25);
            double r = 6.5 + boss.getRandom().nextDouble() * 2.0;
            double x = target.getX() + Math.cos(baseAngle + side) * r;
            double z = target.getZ() + Math.sin(baseAngle + side) * r;
            BlockPos pos = BlockPos.containing(x, target.getY(), z);
            for (int dy = 2; dy >= -2; dy--) {
                BlockPos p = pos.offset(0, dy, 0);
                if (sl.getBlockState(p.below()).isSolid()
                        && sl.isEmptyBlock(p) && sl.isEmptyBlock(p.above()) && sl.isEmptyBlock(p.above(2))) {
                    return Vec3.atBottomCenterOf(p);
                }
            }
        }
        return boss.position();
    }

    private void updateAimLine(LivingEntity target) {
        Vec3 from = bossMuzzlePos();
        Vec3 delta = target.getEyePosition().add(0, -0.2, 0).subtract(from);
        aimYaw = (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
        aimPitch = (float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance()));
        dirtySync = true;
    }

    private void lungeForward(double speed) {
        Vec3 dir = Vec3.directionFromRotation(0, boss.yBodyRot);
        boss.setDeltaMovement(dir.x * speed, boss.getDeltaMovement().y, dir.z * speed);
    }

    private void lungeToward(LivingEntity target, double speed) {
        Vec3 dir = target != null
                ? new Vec3(target.getX() - boss.getX(), 0, target.getZ() - boss.getZ()).normalize()
                : Vec3.directionFromRotation(0, boss.yBodyRot);
        boss.setDeltaMovement(dir.x * speed, Math.max(0.18, boss.getDeltaMovement().y), dir.z * speed);
    }

    private void faceTarget(LivingEntity target, float maxTurn) {
        double dx = target.getX() - boss.getX();
        double dz = target.getZ() - boss.getZ();
        float want = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
        float next = Mth.approachDegrees(boss.getYRot(), want, maxTurn);
        boss.setYRot(next);
        boss.yBodyRot = next;
        boss.yHeadRot = next;
    }

    private void setStrafing(boolean value) {
        if (this.strafing != value) {
            this.strafing = value;
            this.dirtySync = true;
        }
    }

    void startAction(DealerBossAction next) {
        this.action = next;
        this.actionTick = 0;
        this.sequence++;
        this.struckThisSwing.clear();
        this.reloadDamageAccum = 0.0F;
        this.wagerDamageAccum = 0.0F;
        this.aiming = false;
        this.wagerProgress = 0.0F;
        this.dirtySync = true;
    }

    void forcePhase(int targetPhase) {
        this.phase = Mth.clamp(targetPhase, 1, 2);
        this.dirtySync = true;
    }

    void resetDecisionCooldown(int ticks) {
        this.decisionCooldown = ticks;
    }

    private void flushSyncIfNeeded() {
        if (dirtySync || (action != DealerBossAction.IDLE && actionTick % 4 == 0)) {
            dirtySync = false;
            DealerBossNetwork.sync(boss, new DealerBossNetwork.State(
                    boss.getId(), boss.getUUID(), sequence, action, actionTick, phase,
                    cylinder.remaining(), cylinder.spentMask(), strafing, aiming, aimYaw, aimPitch, wagerProgress));
        }
    }
}
