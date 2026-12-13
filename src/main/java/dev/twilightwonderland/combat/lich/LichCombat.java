package dev.twilightwonderland.combat.lich;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ToolActions;
import twilightforest.entity.boss.Lich;
import twilightforest.entity.monster.LichMinion;
import twilightforest.entity.projectile.LichBolt;
import twilightforest.entity.projectile.LichBomb;
import twilightforest.init.TFSounds;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Authoritative combat director and interactive boss state machine for {@link WonderlandLich}.
 *
 * <p>Design pillars:
 * <ul>
 *   <li><b>Ignis-tier perceived intensity</b>: 520 HP, heavy armor/poise, delayed roll-catch swings,
 *       dynamic combo extensions, gap-closing leap slams, Necrotic Brand stacking pressure, and an
 *       arena-sweeping Excalibur Beam climax.</li>
 *   <li><b>High-agency interaction</b>: Every dangerous mechanic has a rewarding counterplay loop —
 *       bat back Crown Orbs / Lich Bolts to shatter Fortification Shields or cancel Excalibur Beam,
 *       shield-parry melee swings to chip shields, kill minions or burst the planted sword during
 *       {@link LichAction#RUNE_PLANT_EXTRACT} to trigger backfire stagger, and read real vs. clone
 *       silhouettes.</li>
 *   <li><b>Unmistakable Twilight Forest Lich heritage</b>: Orbiting Fortification Shields, Shadow
 *       Clones, Zombie Minions + Lifedrain absorption, Twilight Blink teleportation, four-scepter
 *       color-coded blade infusions, and Yellow -> Purple -> Red boss bar progression.</li>
 * </ul>
 */
public final class LichCombat {
    public static final float MAX_HEALTH = 520.0F;
    public static final double BASE_ATTACK_DAMAGE = 15.0D;
    public static final double BASE_ARMOR = 12.0D;
    public static final double BASE_ARMOR_TOUGHNESS = 4.0D;
    public static final int INITIAL_SHIELDS = 5;
    public static final int PHASE3_REFORGE_SHIELDS = 2;
    public static final int MAGIC_SHIELD_BREAK_HITS_PER_SHIELD = 1;
    public static final int SHIELD_BREAK_HITS_PER_SHIELD = 3;
    public static final float PHASE2_HP_RATIO = 0.60F;
    public static final float PHASE2_SHIELDLESS_HP_RATIO = 0.68F;
    public static final float PHASE3_HP_RATIO = 0.30F;
    public static final float STAGGER_DAMAGE_MULTIPLIER = 1.50F;
    public static final float NORMAL_HIT_CAP = 28.0F;
    public static final float PUNISH_HIT_CAP = 44.0F;
    public static final float EXTRACT_INTERRUPT_DAMAGE = 24.0F;
    public static final float POISE_STAGGER_THRESHOLD = 95.0F;
    public static final int MAX_CLONES = 2;
    public static final int MAX_MINIONS = 4;

    public enum CastMode {
        ORB_VOLLEY,
        CLONE_SPLIT,
        MINION_SUMMON
    }

    private final WonderlandLich lich;
    private final Set<UUID> struckThisWindow = new HashSet<>();
    private final Map<UUID, Integer> necroticBrandStacks = new HashMap<>();
    private final Map<UUID, Long> necroticBrandExpiry = new HashMap<>();

    private LichAction action = LichAction.IDLE;
    private int actionTick;
    private int sequence;
    private int phase = 1;
    private boolean phase3Reforged;
    private boolean strafing;
    private int strafeDir = 1;
    private int strafeTimer;

    private int decisionCooldown = 16;
    private int teleportCooldown = 90;
    private int cloneCooldown = 140;
    private int minionCooldown = 120;
    private int extractCooldown = 200;
    private int beamCooldown = 180;
    private int leapCooldown = 100;
    private int stompCooldown = 80;
    private int arrivalGraceTicks;

    private static final class ShieldTags {
        private static final TagKey<DamageType> BREAKS_LICH_SHIELDS =
                TagKey.create(Registries.DAMAGE_TYPE, new ResourceLocation("twilightforest", "breaks_lich_shields"));
    }

    private CastMode currentCastMode = CastMode.ORB_VOLLEY;
    private int shieldBreakHits;
    private int blockedShieldHits;
    private float poiseDamage;
    private float extractChannelDamage;
    private boolean comboQueued;
    private float beamYaw;
    private float extractProgress;
    private Vec3 leapTarget = Vec3.ZERO;
    private boolean leapLaunched;
    private int cloneLifetime = 240;
    private LichAction lastPrimaryAttack = LichAction.IDLE;
    private boolean dirtySync = true;

    public LichCombat(WonderlandLich lich) {
        this.lich = lich;
    }

    public LichAction action() {
        return action;
    }

    public int actionTick() {
        return actionTick;
    }

    public int sequence() {
        return sequence;
    }

    public int phase() {
        return phase;
    }

    public boolean isStrafing() {
        return strafing;
    }

    public int shieldBreakHits() {
        return shieldBreakHits;
    }

    /** Edge-to-edge separation between two bounding boxes, never negative. */
    public static double edgeDistance(double centerDistance, double selfWidth, double targetWidth) {
        return Math.max(0.0, centerDistance - (selfWidth + targetWidth) * 0.5);
    }

    private double edgeDistanceTo(LivingEntity target) {
        return edgeDistance(lich.distanceTo(target), lich.getBbWidth(), target.getBbWidth());
    }

    private void setStrafing(boolean value) {
        if (this.strafing != value) {
            this.strafing = value;
            this.dirtySync = true;
        }
    }

    public float beamYaw() {
        return beamYaw;
    }

    public float extractProgress() {
        return extractProgress;
    }

    public boolean busy() {
        return action != LichAction.IDLE;
    }

    public boolean isClone() {
        return lich.isShadowClone();
    }

    public boolean validTarget(LivingEntity target) {
        if (target == null || !target.isAlive() || target.level() != lich.level()) {
            return false;
        }
        if (target instanceof Lich || target instanceof LichMinion) {
            return false;
        }
        if (target instanceof Player p && (p.isCreative() || p.isSpectator())) {
            return false;
        }
        return lich.distanceToSqr(target) <= 48.0 * 48.0;
    }

    public void receiveClientState(LichNetwork.State state) {
        if (state.sequence() != this.sequence || state.action() != this.action) {
            this.sequence = state.sequence();
            this.action = state.action();
            lich.onClientActionChanged(this.action);
        }
        this.actionTick = state.actionTick();
        this.phase = state.phase();
        this.shieldBreakHits = state.shieldBreakHits();
        this.strafing = state.strafing();
        this.beamYaw = state.beamYaw();
        this.extractProgress = state.extractProgress();
    }

    /** Pure rule: compute the damage that reaches health after the Lich's own caps. Shields are a separate gate. */
    public static float computeEffectiveDamage(
            float rawAmount,
            LichAction currentAction,
            boolean bypassInvulnerability,
            boolean isDeflectedResonance
    ) {
        if (bypassInvulnerability) {
            return rawAmount;
        }
        if (currentAction == LichAction.PHASE_TRANSITION) {
            return rawAmount * 0.15F;
        }
        if (isDeflectedResonance) {
            return Math.min(PUNISH_HIT_CAP, Math.max(24.0F, rawAmount));
        }
        if (currentAction == LichAction.STAGGER) {
            return Math.min(PUNISH_HIT_CAP, rawAmount * STAGGER_DAMAGE_MULTIPLIER);
        }
        return Math.min(NORMAL_HIT_CAP, rawAmount);
    }

    /** Pure rule: determine whether a Phase 1 -> Phase 2 transition should trigger. */
    public static boolean shouldEnterPhase2(int currentPhase, float healthRatio, int shields) {
        if (currentPhase >= 2) {
            return false;
        }
        return healthRatio <= PHASE2_HP_RATIO || (shields <= 0 && healthRatio <= PHASE2_SHIELDLESS_HP_RATIO);
    }

    /** Pure rule: determine whether Phase 3 (Crown Overdrive) should activate. */
    public static boolean shouldEnterPhase3(int currentPhase, float healthRatio) {
        return currentPhase == 2 && healthRatio <= PHASE3_HP_RATIO;
    }

    /** Pure geometric check: is point {@code targetOffset} inside a horizontal beam box of given length & half-width? */
    public static boolean isInsideBeam(Vec3 origin, float yawDeg, double length, double halfWidth, double maxHeightDelta, Vec3 targetPos) {
        Vec3 delta = targetPos.subtract(origin);
        if (Math.abs(delta.y) > maxHeightDelta) {
            return false;
        }
        double rad = Math.toRadians(yawDeg);
        double fx = -Math.sin(rad);
        double fz = Math.cos(rad);
        double forward = delta.x * fx + delta.z * fz;
        if (forward < 0.4 || forward > length) {
            return false;
        }
        double lateral = Math.abs(delta.x * fz - delta.z * fx);
        return lateral <= halfWidth;
    }

    /** Called by {@link WonderlandLich#tick()} on the server every tick. */
    public void tickServer() {
        if (lich.level().isClientSide) {
            return;
        }

        // Shadow clones have a brief autonomous lifespan and dissolve if master dies or enters P2.
        if (lich.isShadowClone()) {
            tickShadowClone();
            return;
        }

        if (lich.isDeadOrDying()) {
            if (action != LichAction.DEATH) {
                startAction(LichAction.DEATH);
            } else {
                actionTick++;
            }
            flushSyncIfNeeded();
            return;
        }

        decrementCooldowns();
        pruneExpiredBrands();

        // Check phase escalation thresholds cleanly outside transition/death.
        float hpRatio = lich.getHealth() / Math.max(1.0F, lich.getMaxHealth());
        if (shouldEnterPhase2(phase, hpRatio, lich.getShieldStrength())
                && action != LichAction.PHASE_TRANSITION
                && action != LichAction.STAGGER) {
            beginPhase2Transition();
        } else if (shouldEnterPhase3(phase, hpRatio) && !phase3Reforged && action == LichAction.IDLE) {
            enterPhase3Overdrive();
        }

        LivingEntity target = lich.getTarget();
        if (target != null && !validTarget(target)) {
            lich.setTarget(null);
            target = null;
        }

        if (action != LichAction.IDLE) {
            tickActiveAction(target);
        } else {
            this.extractProgress = 0.0F;
            tickIdleLocomotion(target);
        }

        // Phase 2/3 sword-drag spark trail while sprinting!
        double stepX = lich.getX() - lich.xo;
        double stepZ = lich.getZ() - lich.zo;
        double stepSq = stepX * stepX + stepZ * stepZ;
        if (phase >= 2 && action == LichAction.IDLE
                && ((stepSq > 0.012 && stepSq < 1.0) || lich.getDeltaMovement().horizontalDistanceSqr() > 0.012)
                && lich.tickCount % 2 == 0 && lich.level() instanceof ServerLevel sl) {
            float yawRad = (float) Math.toRadians(lich.yBodyRot);
            double sx = lich.getX() - Math.cos(yawRad) * 0.9 - Math.sin(yawRad) * -0.5;
            double sz = lich.getZ() - Math.sin(yawRad) * 0.9 + Math.cos(yawRad) * -0.5;
            sl.sendParticles(phase >= 3 ? ParticleTypes.FLAME : ParticleTypes.WITCH,
                    sx, lich.getY() + 0.15, sz, 2, 0.1, 0.05, 0.1, 0.03);
        }

        if (lich.tickCount % 4 == 0) {
            dirtySync = true;
        }
        flushSyncIfNeeded();
    }

    private void tickShadowClone() {
        cloneLifetime--;
        Lich master = lich.getMasterLich();
        boolean masterInvalid = master == null || !master.isAlive()
                || (master instanceof WonderlandLich wl && wl.twilightWonderland$combat().phase() >= 2);
        if (cloneLifetime <= 0 || masterInvalid) {
            dissolveClone();
            return;
        }
        LivingEntity target = master.getTarget();
        if (target != null && validTarget(target)) {
            lich.setTarget(target);
        }
        if (decisionCooldown > 0) {
            decisionCooldown--;
        }
        if (action != LichAction.IDLE) {
            tickActiveAction(lich.getTarget());
        } else if (target != null) {
            faceTarget(target, 14.0F);
            double edgeDist = edgeDistanceTo(target);
            if (decisionCooldown <= 0) {
                if (edgeDist <= 3.5) {
                    startAction(LichAction.P1_SWEEP_QUICK);
                    decisionCooldown = 48;
                } else {
                    currentCastMode = CastMode.ORB_VOLLEY;
                    startAction(LichAction.P1_RUNE_CAST);
                    decisionCooldown = 60;
                }
            } else if (edgeDist > 3.4) {
                lich.getNavigation().moveTo(target, 1.0);
            } else {
                stopMovement();
            }
        }
        if (lich.tickCount % 4 == 0) {
            dirtySync = true;
        }
        flushSyncIfNeeded();
    }

    private void dissolveClone() {
        if (lich.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.WITCH, lich.getX(), lich.getY() + 1.5, lich.getZ(), 22, 0.5, 0.9, 0.5, 0.08);
            sl.sendParticles(ParticleTypes.POOF, lich.getX(), lich.getY() + 1.2, lich.getZ(), 10, 0.4, 0.7, 0.4, 0.04);
        }
        lich.playSound(TFSounds.LICH_CLONE_HURT.get(), 0.9F, 1.4F);
        lich.discard();
    }

    private void decrementCooldowns() {
        if (decisionCooldown > 0) decisionCooldown--;
        if (teleportCooldown > 0) teleportCooldown--;
        if (cloneCooldown > 0) cloneCooldown--;
        if (minionCooldown > 0) minionCooldown--;
        if (extractCooldown > 0) extractCooldown--;
        if (beamCooldown > 0) beamCooldown--;
        if (leapCooldown > 0) leapCooldown--;
        if (stompCooldown > 0) stompCooldown--;
        if (arrivalGraceTicks > 0) arrivalGraceTicks--;
        if (poiseDamage > 0.0F && action == LichAction.IDLE) {
            poiseDamage = Math.max(0.0F, poiseDamage - 0.25F);
        }
    }

    private void tickIdleLocomotion(LivingEntity target) {
        if (target == null) {
            setStrafing(false);
            stopMovement();
            return;
        }
        double dist = lich.distanceTo(target);
        double edgeDist = edgeDistanceTo(target);
        faceTarget(target, phase >= 2 ? 18.0F : 12.0F);

        if (arrivalGraceTicks > 0) {
            setStrafing(false);
            stopMovement();
            if (lich.level() instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.PORTAL, lich.getX(), lich.getY() + 0.4, lich.getZ(), 4, 0.6, 0.1, 0.6, 0.04);
            }
            return;
        }

        // Choose next attack when decision timer expires.
        if (decisionCooldown <= 0) {
            chooseNextAction(target, dist, edgeDist);
            if (action != LichAction.IDLE) {
                setStrafing(false);
                stopMovement();
                return;
            }
        }

        // Between attacks: Phase 1 walks in from mid/far range, blinks free if smothered, and circles deliberately;
        // Phase 2/3 drags its greatsword relentlessly toward prey and blinks free if wedged chest-to-chest!
        if (phase == 1) {
            if (edgeDist > 3.5) {
                setStrafing(false);
                lich.getNavigation().moveTo(target, 1.04);
            } else if (edgeDist < 1.45) {
                if (teleportCooldown <= 0 && performTwilightBlinkDisengage(target, 6.5, 10.5)) {
                    teleportCooldown = 140;
                    decisionCooldown = 26;
                    setStrafing(false);
                    return;
                }
                // Plant feet instead of roller-skating backwards into walls or oversized bosses; counter promptly!
                setStrafing(false);
                stopMovement();
                if (decisionCooldown > 8) {
                    decisionCooldown = 8;
                }
            } else {
                setStrafing(true);
                if (--strafeTimer <= 0) {
                    strafeDir = -strafeDir;
                    strafeTimer = 32 + lich.getRandom().nextInt(28);
                }
                applyGroundedStrafe(edgeDist);
            }
        } else {
            setStrafing(false);
            double speed = phase >= 3 ? 1.38 : 1.24;
            if (edgeDist > 2.3) {
                lich.getNavigation().moveTo(target, speed);
            } else if (edgeDist < 1.1 && teleportCooldown <= 0 && performTwilightBlinkDisengage(target, 6.0, 9.5)) {
                teleportCooldown = phase >= 3 ? 130 : 160;
                decisionCooldown = 22;
            } else {
                stopMovement();
            }
        }
    }

    private void stopMovement() {
        lich.getNavigation().stop();
        lich.setZza(0.0F);
        lich.setXxa(0.0F);
    }

    /** Uses vanilla MoveControl strafing so circling respects ground friction, ledges, and step cadence. */
    private void applyGroundedStrafe(double edgeDist) {
        lich.getNavigation().stop();
        float radial = edgeDist < 2.15 ? -0.08F : (edgeDist > 3.1 ? 0.10F : 0.0F);
        lich.getMoveControl().strafe(radial, strafeDir * 0.42F);
    }

    private boolean performTwilightBlinkDisengage(LivingEntity target, double minEdgeDist, double maxEdgeDist) {
        double pad = (lich.getBbWidth() + target.getBbWidth()) * 0.5;
        return performTwilightBlink(target, minEdgeDist + pad, maxEdgeDist + pad);
    }

    private void chooseNextAction(LivingEntity target, double dist, double edgeDist) {
        var rng = lich.getRandom();
        double verticalGap = target.getY() - lich.getY();
        boolean targetHuggingBehind = edgeDist < 1.8 && !isInFrontCone(target, 85.0);

        // Anti-hugging / back-camp counter in any phase.
        if ((targetHuggingBehind || edgeDist < 1.3) && stompCooldown <= 0 && rng.nextFloat() < 0.65F) {
            startAction(LichAction.GROUND_STOMP);
            stompCooldown = phase >= 2 ? 95 : 130;
            return;
        }

        if (phase == 1) {
            choosePhase1Action(target, edgeDist, verticalGap);
        } else {
            choosePhase2Or3Action(target, edgeDist, verticalGap);
        }
    }

    private void choosePhase1Action(LivingEntity target, double edgeDist, double verticalGap) {
        var rng = lich.getRandom();

        // Signature TF Lich: summon Shadow Clones + Twilight Blink reposition.
        if (cloneCooldown <= 0 && countActiveClones() == 0 && rng.nextFloat() < 0.55F) {
            currentCastMode = CastMode.CLONE_SPLIT;
            startAction(LichAction.P1_RUNE_CAST);
            cloneCooldown = 340;
            return;
        }

        // Signature TF Lich disengage when smothered nose-to-nose so both fighters have room to maneuver.
        if (edgeDist < 1.5 && teleportCooldown <= 0 && rng.nextFloat() < 0.55F) {
            if (performTwilightBlinkDisengage(target, 6.5, 10.5)) {
                teleportCooldown = 140;
                decisionCooldown = 26;
                return;
            }
        }

        // Anti-pillar / long range: deflectable Crown Orb + Lich Bomb volley, or Blink closer.
        if (edgeDist > 7.5 || verticalGap > 3.2) {
            if (teleportCooldown <= 0 && rng.nextFloat() < 0.42F) {
                if (performTwilightBlinkDisengage(target, 4.8, 7.5)) {
                    teleportCooldown = 160;
                    decisionCooldown = 16;
                    return;
                }
            }
            currentCastMode = CastMode.ORB_VOLLEY;
            startAction(LichAction.P1_RUNE_CAST);
            return;
        }

        // Mid-range: mix orb volley (so player ALWAYS gets deflection opportunities in P1!), closing cleaves, and stalking walks.
        if (edgeDist > 4.2) {
            float roll = rng.nextFloat();
            if (roll < 0.46F) {
                currentCastMode = CastMode.ORB_VOLLEY;
                startAction(LichAction.P1_RUNE_CAST);
            } else if (roll < 0.74F) {
                startAction(LichAction.P1_OVERHEAD_CLEAVE);
            } else if (roll < 0.88F) {
                startAction(LichAction.P1_SWEEP_DELAYED);
            } else {
                // Brief stalking walk forward to close distance purposefully.
                decisionCooldown = 18;
            }
            return;
        }

        // Close range melee mixups: Quick Sweep vs Delayed Roll-Catch Sweep vs Overhead Cleave vs Orb Cast.
        float roll = rng.nextFloat();
        if (roll < 0.24F && lastPrimaryAttack != LichAction.P1_RUNE_CAST) {
            currentCastMode = CastMode.ORB_VOLLEY;
            startAction(LichAction.P1_RUNE_CAST);
        } else if (roll < 0.52F && lastPrimaryAttack != LichAction.P1_SWEEP_QUICK) {
            startAction(LichAction.P1_SWEEP_QUICK);
        } else if (roll < 0.78F && lastPrimaryAttack != LichAction.P1_SWEEP_DELAYED) {
            startAction(LichAction.P1_SWEEP_DELAYED);
        } else {
            startAction(LichAction.P1_OVERHEAD_CLEAVE);
        }
    }

    private void choosePhase2Or3Action(LivingEntity target, double edgeDist, double verticalGap) {
        var rng = lich.getRandom();
        boolean p3 = phase >= 3;

        // Phase 3 signature climax: Excalibur Beam (with 2 deflectable counter-orbs!).
        if (p3 && beamCooldown <= 0 && edgeDist >= 2.6 && edgeDist <= 16.5 && rng.nextFloat() < 0.55F) {
            startAction(LichAction.EXCALIBUR_BEAM);
            beamCooldown = 340;
            return;
        }

        // Signature TF Lich Phase 2: summon Zombie Minions if room for more.
        if (minionCooldown <= 0 && countActiveMinions() < 2 && rng.nextFloat() < 0.48F) {
            currentCastMode = CastMode.MINION_SUMMON;
            startAction(LichAction.P1_RUNE_CAST);
            minionCooldown = 440;
            return;
        }

        // Signature Interactive Lifedrain Ritual: Rune Plant Extract (harvests minions or drains nearby players!).
        boolean injured = lich.getHealth() < lich.getMaxHealth() * 0.55F;
        if (extractCooldown <= 0 && (countActiveMinions() > 0 || (injured && edgeDist < 7.5)) && rng.nextFloat() < 0.45F) {
            startAction(LichAction.RUNE_PLANT_EXTRACT);
            extractCooldown = p3 ? 280 : 340;
            return;
        }

        // Break free from chest-to-chest wedging so berserker charges & leap slams have runway.
        if (edgeDist < 1.15 && teleportCooldown <= 0 && rng.nextFloat() < 0.45F) {
            if (performTwilightBlinkDisengage(target, 6.0, 9.5)) {
                teleportCooldown = p3 ? 125 : 155;
                decisionCooldown = 22;
                return;
            }
        }

        // Gap closer: Leap Slam (ceiling-aware!) or Blink -> Drag Uppercut ambush.
        if (edgeDist > 5.4 || verticalGap > 2.8) {
            if (leapCooldown <= 0 && edgeDist <= 14.0 && hasLeapHeadroom()) {
                leapTarget = target.position();
                leapLaunched = false;
                startAction(LichAction.P2_LEAP_SLAM);
                leapCooldown = p3 ? 130 : 170;
                return;
            }
            if (teleportCooldown <= 0) {
                if (performTwilightBlinkDisengage(target, 3.4, 5.4)) {
                    teleportCooldown = p3 ? 115 : 155;
                    decisionCooldown = p3 ? 12 : 16;
                    return;
                }
            }
            currentCastMode = CastMode.ORB_VOLLEY;
            startAction(LichAction.P1_RUNE_CAST);
            return;
        }

        // Relentless close-range berserker pressure.
        float roll = rng.nextFloat();
        if (roll < 0.38F && lastPrimaryAttack != LichAction.P2_DRAG_UPPERCUT) {
            startAction(LichAction.P2_DRAG_UPPERCUT);
        } else if (roll < 0.68F && lastPrimaryAttack != LichAction.P2_DELAYED_EXECUTION) {
            startAction(LichAction.P2_DELAYED_EXECUTION);
        } else if (roll < 0.85F && leapCooldown <= 0 && edgeDist >= 2.2 && hasLeapHeadroom()) {
            leapTarget = target.position();
            leapLaunched = false;
            startAction(LichAction.P2_LEAP_SLAM);
            leapCooldown = p3 ? 130 : 170;
        } else if (roll < 0.94F && stompCooldown <= 0) {
            startAction(LichAction.GROUND_STOMP);
            stompCooldown = 95;
        } else {
            currentCastMode = CastMode.ORB_VOLLEY;
            startAction(LichAction.P1_RUNE_CAST);
        }
    }

    public void startAction(LichAction next) {
        this.action = next;
        this.actionTick = 0;
        this.sequence++;
        this.struckThisWindow.clear();
        this.comboQueued = false;
        this.extractChannelDamage = 0.0F;
        this.extractProgress = 0.0F;
        if (next.isAttack() && next != LichAction.P1_COMBO_BACKHAND && next != LichAction.P2_COMBO_FRENZY) {
            this.lastPrimaryAttack = next;
        }
        this.dirtySync = true;
    }

    private void beginPhase2Transition() {
        this.phase = 2;
        this.shieldBreakHits = 0;
        lich.setShieldStrength(0);
        clearShadowClones();
        startAction(LichAction.PHASE_TRANSITION);
        lich.playSound(SoundEvents.WITHER_SPAWN, 1.15F, 0.78F);
        lich.playSound(TFSounds.SHIELD_BREAK.get(), 1.2F, 0.75F);
    }

    private void enterPhase3Overdrive() {
        this.phase = 3;
        this.phase3Reforged = true;
        this.shieldBreakHits = 0;
        lich.setShieldStrength(PHASE3_REFORGE_SHIELDS);
        lich.playSound(SoundEvents.BEACON_ACTIVATE, 1.3F, 0.75F);
        lich.playSound(SoundEvents.ENDER_DRAGON_GROWL, 0.95F, 0.82F);
        if (lich.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.END_ROD, lich.getX(), lich.getY() + 2.0, lich.getZ(), 42, 1.4, 1.2, 1.4, 0.18);
            sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, lich.getX(), lich.getY() + 1.5, lich.getZ(), 32, 1.2, 0.8, 1.2, 0.12);
        }
        startAction(LichAction.EXCALIBUR_BEAM);
        beamCooldown = 360;
    }

    private void tickActiveAction(LivingEntity target) {
        actionTick++;

        switch (action) {
            case P1_SWEEP_QUICK -> tickSweep(target, 13, 19, 21, 0.95F, 4.6, 130.0, true);
            case P1_SWEEP_DELAYED -> tickSweep(target, 25, 32, 34, 1.30F, 5.0, 145.0, true);
            case P1_COMBO_BACKHAND -> tickBackhand(target);
            case P1_OVERHEAD_CLEAVE -> tickOverheadCleave(target);
            case P1_RUNE_CAST -> tickRuneCast(target);
            case GROUND_STOMP -> tickGroundStomp();
            case STAGGER -> tickStagger();
            case PHASE_TRANSITION -> tickPhaseTransition();
            case P2_DRAG_UPPERCUT -> tickDragUppercut(target);
            case P2_COMBO_FRENZY -> tickComboFrenzy(target);
            case P2_LEAP_SLAM -> tickLeapSlam(target);
            case P2_DELAYED_EXECUTION -> tickDelayedExecution(target);
            case RUNE_PLANT_EXTRACT -> tickRunePlantExtract(target);
            case EXCALIBUR_BEAM -> tickExcaliburBeam(target);
            default -> {
            }
        }

        if (actionTick >= action.durationTicks && !action.looping && action != LichAction.DEATH) {
            if (comboQueued && action == LichAction.P1_SWEEP_QUICK || comboQueued && action == LichAction.P1_SWEEP_DELAYED) {
                startAction(LichAction.P1_COMBO_BACKHAND);
                return;
            }
            if (comboQueued && action == LichAction.P2_DRAG_UPPERCUT) {
                startAction(LichAction.P2_COMBO_FRENZY);
                return;
            }
            finishAction();
        }
    }

    private void finishAction() {
        LichAction ended = this.action;
        this.action = LichAction.IDLE;
        this.actionTick = 0;
        this.extractProgress = 0.0F;
        this.sequence++;
        this.dirtySync = true;

        int baseRest = switch (phase) {
            case 1 -> 18 + lich.getRandom().nextInt(14);
            case 2 -> 11 + lich.getRandom().nextInt(10);
            default -> 7 + lich.getRandom().nextInt(8);
        };
        if (ended == LichAction.STAGGER || ended == LichAction.EXCALIBUR_BEAM) {
            baseRest += 10;
        }
        this.decisionCooldown = baseRest;
    }

    private void tickSweep(LivingEntity target, int hitStart, int hitEnd, int chainTick,
                           float dmgMult, double range, double arcDeg, boolean canChain) {
        if (target != null && actionTick < hitStart) {
            faceTarget(target, action == LichAction.P1_SWEEP_DELAYED ? 9.0F : 15.0F);
        }
        if (actionTick == hitStart) {
            lungeForward(target, 0.55);
            lich.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.3F, 0.78F);
        }
        if (actionTick >= hitStart && actionTick <= hitEnd) {
            float mult = isClone() ? dmgMult * 0.42F : dmgMult;
            dealArcMelee(range, arcDeg, mult, 0.45, false, false);
        }
        // Dynamic combo extension: seamlessly chain into P1_COMBO_BACKHAND if player stays within sword reach!
        if (canChain && !isClone() && actionTick == chainTick && target != null && edgeDistanceTo(target) <= 4.5
                && lich.getRandom().nextFloat() < 0.72F) {
            startAction(LichAction.P1_COMBO_BACKHAND);
        }
    }

    private void tickBackhand(LivingEntity target) {
        if (target != null && actionTick < 6) {
            faceTarget(target, 16.0F);
        }
        if (actionTick == 6) {
            lungeForward(target, 0.50);
            lich.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.35F, 0.92F);
        }
        if (actionTick >= 6 && actionTick <= 13) {
            dealArcMelee(4.8, 145.0, 1.05F, 0.55, false, false);
        }
    }

    private void tickOverheadCleave(LivingEntity target) {
        if (target != null && actionTick < 19) {
            faceTarget(target, 11.0F);
        }
        if (actionTick == 14 && lich.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.WITCH, lich.getX(), lich.getY() + 3.2, lich.getZ(), 10, 0.4, 0.4, 0.4, 0.06);
        }
        if (actionTick == 20) {
            lungeForward(target, 0.45);
            lich.playSound(SoundEvents.GENERIC_EXPLODE, 0.95F, 1.15F);
            lich.playSound(SoundEvents.ANVIL_LAND, 0.75F, 0.65F);
            spawnLinearRuneFissure(lich.getYRot(), 9.0, 1.15F);
        }
        if (actionTick >= 20 && actionTick <= 27) {
            dealArcMelee(5.2, 85.0, 1.45F, 0.65, true, false);
        }
    }

    private void tickRuneCast(LivingEntity target) {
        if (target != null && actionTick < 22) {
            faceTarget(target, 14.0F);
        }
        if (actionTick == 10 && lich.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.ENCHANT, lich.getX(), lich.getY() + 2.2, lich.getZ(), 16, 0.7, 0.6, 0.7, 0.2);
        }
        if (actionTick == 21 && target != null) {
            switch (currentCastMode) {
                case ORB_VOLLEY -> fireOrbVolley(target);
                case CLONE_SPLIT -> spawnShadowClonesAndBlink(target);
                case MINION_SUMMON -> summonLichMinions(phase >= 3 ? 3 : 2);
            }
        }
        // Second quick bolt in P2/P3 volley for higher pressure.
        if (actionTick == 28 && !isClone() && currentCastMode == CastMode.ORB_VOLLEY && target != null && phase >= 2) {
            launchCrownOrb(target, 0.0F, false);
        }
    }

    private void fireOrbVolley(LivingEntity target) {
        lich.playSound(TFSounds.LICH_SHOOT.get(), 1.25F, 0.95F);
        if (isClone()) {
            launchCrownOrb(target, 0.0F, false);
            return;
        }
        // Fire 1-2 deflectable Crown Orbs + optional classic Twilight Forest LichBomb!
        launchCrownOrb(target, -10.0F, false);
        launchCrownOrb(target, 10.0F, false);
        if (lich.getRandom().nextFloat() < (phase >= 2 ? 0.65F : 0.42F)) {
            LichBomb bomb = new LichBomb(lich.level(), lich);
            Vec3 eye = lich.getEyePosition();
            Vec3 dir = target.getEyePosition().subtract(eye).normalize();
            bomb.setPos(eye.x + dir.x * 1.1, eye.y - 0.1, eye.z + dir.z * 1.1);
            bomb.shoot(dir.x, dir.y + 0.04, dir.z, 0.95F, 2.0F);
            lich.level().addFreshEntity(bomb);
        }
    }

    private void launchCrownOrb(LivingEntity target, float yawOffsetDeg, boolean counterOrb) {
        LichCrownOrb orb = new LichCrownOrb(lich.level(), lich, counterOrb, isClone());
        Vec3 spawn = lich.getEyePosition().add(0, -0.25, 0);
        Vec3 dir = target.getEyePosition().subtract(spawn).normalize();
        Vec3 rotated = rotateY(dir, yawOffsetDeg);
        orb.setPos(spawn.x + rotated.x * 1.1, spawn.y, spawn.z + rotated.z * 1.1);
        orb.shoot(rotated.x, rotated.y, rotated.z, isClone() ? 0.72F : 0.86F, 1.0F);
        lich.level().addFreshEntity(orb);
    }

    private void spawnShadowClonesAndBlink(LivingEntity target) {
        if (!(lich.level() instanceof ServerLevel sl)) {
            return;
        }
        int existing = countActiveClones();
        int toSpawn = Math.max(0, MAX_CLONES - existing);
        for (int i = 0; i < toSpawn; i++) {
            WonderlandLich clone = LichEntities.WONDERLAND_LICH.get().create(sl);
            if (clone == null) {
                continue;
            }
            clone.setShadowClone(true);
            clone.setMaster(lich);
            clone.setShieldStrength(0);
            clone.setHealth(1.0F);
            Vec3 spot = findValidRoomSpot(target, 4.5, 8.0);
            clone.moveTo(spot.x, spot.y, spot.z, lich.getYRot(), 0.0F);
            clone.setTarget(target);
            sl.addFreshEntity(clone);
            sl.sendParticles(ParticleTypes.WITCH, spot.x, spot.y + 1.4, spot.z, 20, 0.5, 0.9, 0.5, 0.06);
        }
        // Master also blinks to a fresh vantage point so players must spot the golden crown!
        performTwilightBlinkDisengage(target, 6.5, 10.0);
        lich.playSound(SoundEvents.ILLUSIONER_MIRROR_MOVE, 1.3F, 0.85F);
    }

    private void summonLichMinions(int count) {
        if (!(lich.level() instanceof ServerLevel sl)) {
            return;
        }
        int room = Math.max(0, MAX_MINIONS - countActiveMinions());
        int spawnCount = Math.min(count, room);
        for (int i = 0; i < spawnCount; i++) {
            LichMinion minion = new LichMinion(sl, lich);
            double angle = lich.getRandom().nextDouble() * Math.PI * 2.0;
            Vec3 pos = findFloorNear(lich.getX() + Math.cos(angle) * 3.5, lich.getY(), lich.getZ() + Math.sin(angle) * 3.5);
            minion.moveTo(pos.x, pos.y, pos.z, lich.getYRot(), 0.0F);
            minion.setTarget(lich.getTarget());
            sl.addFreshEntity(minion);
            sl.sendParticles(ParticleTypes.SOUL, pos.x, pos.y + 1.0, pos.z, 16, 0.4, 0.6, 0.4, 0.06);
        }
        if (spawnCount > 0) {
            lich.playSound(SoundEvents.EVOKER_PREPARE_SUMMON, 1.25F, 0.8F);
        }
    }

    private void tickGroundStomp() {
        if (actionTick == 12) {
            lich.playSound(SoundEvents.RAVAGER_ROAR, 0.85F, 0.72F);
            lich.playSound(SoundEvents.GENERIC_EXPLODE, 0.85F, 1.25F);
            dealRadialShockwave(4.8, 0.95F, 0.85, 0.45, false);
            if (lich.level() instanceof ServerLevel sl) {
                for (int i = 0; i < 24; i++) {
                    double a = i * (Math.PI * 2.0 / 24.0);
                    sl.sendParticles(ParticleTypes.WITCH,
                            lich.getX() + Math.cos(a) * 3.8, lich.getY() + 0.25, lich.getZ() + Math.sin(a) * 3.8,
                            2, 0.15, 0.1, 0.15, 0.05);
                }
            }
        }
    }

    private void tickStagger() {
        lich.getNavigation().stop();
        if (actionTick == 1) {
            // Staggering the Lich cleanses Necrotic Brand off all nearby players as a huge tactical reward!
            necroticBrandStacks.clear();
            necroticBrandExpiry.clear();
        }
        if (actionTick % 5 == 0 && lich.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.CRIT, lich.getX(), lich.getY() + 2.3, lich.getZ(), 6, 0.5, 0.4, 0.5, 0.08);
        }
    }

    private void tickPhaseTransition() {
        lich.getNavigation().stop();
        if (actionTick % 4 == 0 && lich.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.WITCH, lich.getX(), lich.getY() + 1.8, lich.getZ(), 14, 0.9, 1.0, 0.9, 0.1);
        }
        if (actionTick == 32) {
            lich.playSound(SoundEvents.WARDEN_SONIC_BOOM, 1.15F, 0.78F);
            lich.playSound(SoundEvents.WITHER_BREAK_BLOCK, 1.1F, 0.8F);
            dealRadialShockwave(6.8, 1.15F, 1.15, 0.55, false);
            summonLichMinions(2);
            if (lich.level() instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, lich.getX(), lich.getY() + 1.5, lich.getZ(), 1, 0, 0, 0, 0);
                for (int i = 0; i < 36; i++) {
                    double a = i * (Math.PI * 2.0 / 36.0);
                    sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                            lich.getX() + Math.cos(a) * 5.2, lich.getY() + 0.4, lich.getZ() + Math.sin(a) * 5.2,
                            2, 0.1, 0.2, 0.1, 0.08);
                }
            }
        }
    }

    private void tickDragUppercut(LivingEntity target) {
        if (target != null && actionTick < 14) {
            faceTarget(target, 16.0F);
        }
        if (actionTick == 14) {
            lungeForward(target, 0.75);
            lich.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.4F, 0.68F);
        }
        if (actionTick >= 14 && actionTick <= 20) {
            dealArcMelee(5.2, 130.0, 1.25F, 0.65, false, true);
        }
        if (actionTick == 22 && target != null && edgeDistanceTo(target) <= 5.0
                && lich.getRandom().nextFloat() < (phase >= 3 ? 0.85F : 0.70F)) {
            startAction(LichAction.P2_COMBO_FRENZY);
        }
    }

    private void tickComboFrenzy(LivingEntity target) {
        // Hit 1: quick reverse backhand (ticks 5-9)
        if (target != null && (actionTick < 5 || (actionTick >= 11 && actionTick < 19))) {
            faceTarget(target, 16.0F);
        }
        if (actionTick == 5) {
            struckThisWindow.clear();
            lungeForward(target, 0.55);
            lich.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.35F, 0.95F);
        }
        if (actionTick >= 5 && actionTick <= 9) {
            dealArcMelee(5.0, 140.0, 1.05F, 0.45, false, false);
        }
        // Hit 2: brutal overhead slam finisher (ticks 19-25)
        if (actionTick == 19) {
            struckThisWindow.clear();
            lungeForward(target, 0.65);
            lich.playSound(SoundEvents.GENERIC_EXPLODE, 1.0F, 1.05F);
            spawnLinearRuneFissure(lich.getYRot(), 8.0, 1.20F);
        }
        if (actionTick >= 19 && actionTick <= 25) {
            dealArcMelee(5.4, 105.0, 1.45F, 0.75, true, false);
        }
    }

    private void tickLeapSlam(LivingEntity target) {
        if (target != null && actionTick < 11) {
            faceTarget(target, 16.0F);
            leapTarget = target.position();
        }
        if (actionTick == 10 && !leapLaunched) {
            leapLaunched = true;
            Vec3 to = leapTarget.subtract(lich.position());
            Vec3 flat = new Vec3(to.x, 0, to.z);
            double pad = (lich.getBbWidth() + (target != null ? target.getBbWidth() : 0.6)) * 0.5 + 1.0;
            double dist = Mth.clamp(flat.length() - pad, 1.6, 11.0);
            Vec3 dir = flat.lengthSqr() > 1.0E-4 ? flat.normalize() : lich.getLookAngle();
            double headroom = measureCeilingClearance();
            double upVel = headroom >= 5.5 ? 0.68 : 0.44;
            double horizSpeed = Math.min(1.10, dist / 14.0);
            lich.setDeltaMovement(dir.x * horizSpeed, upVel, dir.z * horizSpeed);
            lich.playSound(SoundEvents.ENDER_DRAGON_FLAP, 1.0F, 0.75F);
        }
        if (actionTick == 26) {
            lich.setDeltaMovement(0, -0.65, 0);
            lich.playSound(SoundEvents.GENERIC_EXPLODE, 1.25F, 0.85F);
            dealRadialShockwave(5.6, 1.45F, 0.90, 0.48, true);
            spawnLinearRuneFissure(lich.getYRot(), 8.5, 1.0F);
            spawnLinearRuneFissure(lich.getYRot() - 32.0F, 7.0, 0.9F);
            spawnLinearRuneFissure(lich.getYRot() + 32.0F, 7.0, 0.9F);
        }
    }

    private void tickDelayedExecution(LivingEntity target) {
        if (target != null && actionTick < 29) {
            faceTarget(target, 10.0F);
        }
        if (actionTick >= 14 && actionTick <= 29 && actionTick % 3 == 0 && lich.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.CRIMSON_SPORE, lich.getX(), lich.getY() + 3.1, lich.getZ(), 8, 0.45, 0.45, 0.45, 0.05);
        }
        if (actionTick == 31) {
            lungeForward(target, 0.85);
            lich.playSound(SoundEvents.WARDEN_ATTACK_IMPACT, 1.2F, 0.72F);
            lich.playSound(SoundEvents.GENERIC_EXPLODE, 1.05F, 0.85F);
            spawnLinearRuneFissure(lich.getYRot(), 10.0, 1.35F);
        }
        if (actionTick >= 31 && actionTick <= 38) {
            dealArcMelee(5.8, 105.0, 1.75F, 0.90, true, false);
        }
    }

    private void tickRunePlantExtract(LivingEntity target) {
        if (target != null && actionTick < 28) {
            faceTarget(target, 12.0F);
        }
        if (actionTick == 29) {
            lich.playSound(SoundEvents.ANVIL_LAND, 1.15F, 0.58F);
            lich.playSound(SoundEvents.RESPAWN_ANCHOR_CHARGE, 1.25F, 0.72F);
        }
        if (actionTick >= 29 && actionTick <= 46) {
            this.extractProgress = (actionTick - 29) / 17.0F;
            this.dirtySync = true;
            if (actionTick % 4 == 0 && lich.level() instanceof ServerLevel sl) {
                // Visual crimson ring + lifedrain ticks on players who stay inside the 6.2-block circle.
                for (int i = 0; i < 20; i++) {
                    double a = i * (Math.PI * 2.0 / 20.0) + actionTick * 0.15;
                    sl.sendParticles(ParticleTypes.DAMAGE_INDICATOR,
                            lich.getX() + Math.cos(a) * 6.0, lich.getY() + 0.2, lich.getZ() + Math.sin(a) * 6.0,
                            1, 0, 0.08, 0, 0.02);
                }
                List<LivingEntity> inside = sl.getEntitiesOfClass(LivingEntity.class,
                        lich.getBoundingBox().inflate(6.2, 2.5, 6.2),
                        e -> validTarget(e) && e.distanceTo(lich) <= 6.2);
                for (LivingEntity victim : inside) {
                    if (victim.hurt(lich.damageSources().magic(), 3.0F)) {
                        lich.heal(3.0F);
                    }
                }
            }
        }
        if (actionTick == 46) {
            this.extractProgress = 0.0F;
            // Harvest surviving LichMinions (classic Twilight Forest Lich minion-absorb!)
            int harvested = 0;
            if (lich.level() instanceof ServerLevel sl) {
                List<LichMinion> minions = sl.getEntitiesOfClass(LichMinion.class,
                        lich.getBoundingBox().inflate(18.0),
                        m -> m.isAlive() && m.master == lich);
                for (LichMinion minion : minions) {
                    harvested++;
                    sl.sendParticles(ParticleTypes.SOUL, minion.getX(), minion.getY() + 1.0, minion.getZ(), 18, 0.3, 0.6, 0.3, 0.08);
                    minion.discard();
                }
            }
            if (harvested > 0) {
                lich.heal(harvested * 22.0F);
                lich.playSound(SoundEvents.WITHER_AMBIENT, 1.1F, 0.8F);
            }
            lich.playSound(SoundEvents.GENERIC_EXPLODE, 1.3F, 0.72F);
            dealRadialShockwave(6.5, 1.35F, 0.95, 0.42, true);
        }
    }

    private void tickExcaliburBeam(LivingEntity target) {
        // Ticks 11-31: four-scepter infusion cycle + spawn 2 deflectable Counter Orbs!
        if (actionTick == 12) {
            lich.playSound(SoundEvents.BEACON_POWER_SELECT, 1.4F, 0.85F);
            spawnExcaliburCounterOrbs();
        }
        if (actionTick == 20 || actionTick == 28) {
            lich.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.2F, actionTick == 20 ? 1.1F : 1.45F);
        }
        // Track target smoothly until lock-on at tick 47, then sweep slowly at 32 deg/sec during firing.
        if (target != null && actionTick < 47) {
            faceTarget(target, 12.0F);
            this.beamYaw = lich.getYRot();
            this.dirtySync = true;
        }
        if (actionTick == 35) {
            lich.playSound(SoundEvents.WARDEN_SONIC_CHARGE, 1.45F, 0.92F);
        }
        if (actionTick >= 53 && actionTick <= 71) {
            if (actionTick == 53) {
                lich.playSound(SoundEvents.WARDEN_SONIC_BOOM, 1.6F, 0.82F);
                lich.playSound(SoundEvents.BEACON_DEACTIVATE, 1.4F, 0.65F);
            }
            if (target != null) {
                float desired = yawToward(target);
                float delta = Mth.clamp(Mth.wrapDegrees(desired - beamYaw), -1.6F, 1.6F);
                beamYaw = Mth.wrapDegrees(beamYaw + delta);
                lich.setYRot(beamYaw);
                lich.yBodyRot = beamYaw;
                lich.yHeadRot = beamYaw;
                this.dirtySync = true;
            }
            if ((actionTick - 53) % 3 == 0) {
                strikeExcaliburBeamLine();
            }
        }
    }

    private void spawnExcaliburCounterOrbs() {
        for (int i = 0; i < 2; i++) {
            LichCrownOrb orb = new LichCrownOrb(lich.level(), lich, true, false);
            double angle = Math.toRadians(lich.getYRot()) + (i == 0 ? 1.2 : -1.2);
            orb.setPos(lich.getX() + Math.cos(angle) * 3.2, lich.getY() + 1.8, lich.getZ() + Math.sin(angle) * 3.2);
            orb.configureOrbit(angle, 3.4, 42);
            lich.level().addFreshEntity(orb);
        }
    }

    private void strikeExcaliburBeamLine() {
        if (!(lich.level() instanceof ServerLevel sl)) {
            return;
        }
        Vec3 origin = lich.position().add(0, 1.45, 0);
        double rad = Math.toRadians(beamYaw);
        Vec3 fwd = new Vec3(-Math.sin(rad), 0, Math.cos(rad));
        for (double d = 1.5; d <= 16.0; d += 1.25) {
            Vec3 p = origin.add(fwd.scale(d));
            sl.sendParticles(ParticleTypes.END_ROD, p.x, p.y, p.z, 3, 0.35, 0.35, 0.35, 0.04);
            sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, p.x, p.y - 0.3, p.z, 2, 0.4, 0.2, 0.4, 0.03);
        }
        AABB box = lich.getBoundingBox().inflate(16.5, 3.5, 16.5);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box, this::validTarget)) {
            if (isInsideBeam(origin, beamYaw, 16.5, 1.65, 2.8, e.position().add(0, e.getBbHeight() * 0.5, 0))) {
                float dmg = applyBrandAmplifier(e, (float) (BASE_ATTACK_DAMAGE * 0.72));
                if (e.hurt(lich.damageSources().indirectMagic(lich, lich), dmg)) {
                    applyNecroticBrand(e);
                    if (e instanceof Player p && p.isBlocking()) {
                        p.disableShield(true);
                    }
                }
            }
        }
    }

    private void dealArcMelee(double range, double arcDeg, float damageMultiplier, double knockback,
                              boolean shieldBreaker, boolean launchUp) {
        if (!(lich.level() instanceof ServerLevel sl)) {
            return;
        }
        double attackBase = lich.getAttributeValue(Attributes.ATTACK_DAMAGE);
        AABB box = lich.getBoundingBox().inflate(range, 2.2, range);
        for (LivingEntity target : sl.getEntitiesOfClass(LivingEntity.class, box, this::validTarget)) {
            if (struckThisWindow.contains(target.getUUID())) {
                continue;
            }
            if (lich.distanceTo(target) > range + target.getBbWidth() * 0.5) {
                continue;
            }
            if (!isInFrontCone(target, arcDeg)) {
                continue;
            }
            struckThisWindow.add(target.getUUID());

            // Interactive Melee Shield-Parry: blocking a non-breaker swing chips Lich's Fortification Shield!
            if (target instanceof Player player && player.isBlocking() && !shieldBreaker) {
                Vec3 facing = player.getViewVector(1.0F);
                Vec3 incoming = lich.position().subtract(player.position()).normalize();
                if (facing.dot(incoming) > 0.25) {
                    player.level().playSound(null, player.blockPosition(), SoundEvents.SHIELD_BLOCK,
                            player.getSoundSource(), 1.1F, 1.25F);
                    if (!isClone() && lich.getShieldStrength() > 0 && player.getTicksUsingItem() <= 9) {
                        shatterShield(1, player, false);
                    }
                    continue;
                }
            }

            float dmg = applyBrandAmplifier(target, (float) (attackBase * damageMultiplier));
            if (shieldBreaker && target instanceof Player player && player.isBlocking()) {
                player.disableShield(true);
                player.playSound(SoundEvents.SHIELD_BREAK, 1.1F, 0.9F);
                dmg *= 0.45F;
            }
            if (target.hurt(lich.damageSources().mobAttack(lich), dmg)) {
                Vec3 push = target.position().subtract(lich.position());
                Vec3 flat = new Vec3(push.x, 0, push.z);
                if (flat.lengthSqr() > 1.0E-4) {
                    Vec3 dir = flat.normalize();
                    target.push(dir.x * knockback, launchUp ? 0.52 : 0.18, dir.z * knockback);
                    target.hurtMarked = true;
                }
                if (phase >= 2 && !isClone()) {
                    applyNecroticBrand(target);
                }
            }
        }
    }

    private void dealRadialShockwave(double radius, float damageMultiplier, double knockback, double lift, boolean applyBrand) {
        if (!(lich.level() instanceof ServerLevel sl)) {
            return;
        }
        double attackBase = lich.getAttributeValue(Attributes.ATTACK_DAMAGE);
        AABB box = lich.getBoundingBox().inflate(radius, 2.5, radius);
        for (LivingEntity target : sl.getEntitiesOfClass(LivingEntity.class, box, this::validTarget)) {
            if (lich.distanceTo(target) > radius) {
                continue;
            }
            float dmg = applyBrandAmplifier(target, (float) (attackBase * damageMultiplier));
            if (target.hurt(lich.damageSources().mobAttack(lich), dmg)) {
                Vec3 push = target.position().subtract(lich.position());
                Vec3 flat = new Vec3(push.x, 0, push.z);
                Vec3 dir = flat.lengthSqr() > 1.0E-4 ? flat.normalize() : new Vec3(1, 0, 0);
                target.push(dir.x * knockback, lift, dir.z * knockback);
                target.hurtMarked = true;
                if (applyBrand) {
                    applyNecroticBrand(target);
                }
            }
        }
    }

    private void spawnLinearRuneFissure(float yawDeg, double length, float dmgMultiplier) {
        if (!(lich.level() instanceof ServerLevel sl)) {
            return;
        }
        double rad = Math.toRadians(yawDeg);
        Vec3 fwd = new Vec3(-Math.sin(rad), 0, Math.cos(rad));
        Vec3 origin = lich.position();
        for (double d = 1.6; d <= length; d += 1.15) {
            Vec3 p = origin.add(fwd.scale(d));
            sl.sendParticles(phase >= 2 ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.WITCH,
                    p.x, p.y + 0.25, p.z, 5, 0.25, 0.25, 0.25, 0.06);
        }
        AABB box = lich.getBoundingBox().inflate(length + 1.0, 2.5, length + 1.0);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box, this::validTarget)) {
            if (struckThisWindow.contains(e.getUUID())) {
                continue;
            }
            if (isInsideBeam(origin, yawDeg, length, 1.35, 2.2, e.position().add(0, 0.5, 0))) {
                struckThisWindow.add(e.getUUID());
                float dmg = applyBrandAmplifier(e, (float) (BASE_ATTACK_DAMAGE * dmgMultiplier));
                if (e.hurt(lich.damageSources().indirectMagic(lich, lich), dmg) && phase >= 2) {
                    applyNecroticBrand(e);
                }
            }
        }
    }

    private void applyNecroticBrand(LivingEntity victim) {
        long now = lich.level().getGameTime();
        int stacks = Math.min(3, necroticBrandStacks.getOrDefault(victim.getUUID(), 0) + 1);
        necroticBrandStacks.put(victim.getUUID(), stacks);
        necroticBrandExpiry.put(victim.getUUID(), now + 180);
        victim.addEffect(new MobEffectInstance(MobEffects.WITHER, 80, stacks >= 3 ? 1 : 0));
    }

    private float applyBrandAmplifier(LivingEntity victim, float baseDamage) {
        int stacks = necroticBrandStacks.getOrDefault(victim.getUUID(), 0);
        return baseDamage * (1.0F + stacks * 0.12F);
    }

    private void pruneExpiredBrands() {
        long now = lich.level().getGameTime();
        necroticBrandExpiry.entrySet().removeIf(entry -> {
            if (entry.getValue() <= now) {
                necroticBrandStacks.remove(entry.getKey());
                return true;
            }
            return false;
        });
    }

    /** Called when a player deflects a {@link LichCrownOrb} back into the master Lich. */
    public void onDeflectedOrbHit(LichCrownOrb orb, Entity deflector) {
        if (lich.level().isClientSide || !lich.isAlive()) {
            return;
        }
        if (deflector instanceof net.minecraft.server.level.ServerPlayer sp) {
            lich.twilightWonderland$creditPlayer(sp);
        }

        // Deflecting an orb during Excalibur Beam charge cancels the ultimate and triggers full Stagger!
        if (action == LichAction.EXCALIBUR_BEAM && actionTick < 53) {
            if (lich.getShieldStrength() > 0) {
                shatterShield(1, deflector, true);
            }
            lich.hurtFromDeflectedResonance(deflector, 38.0F);
            triggerStagger();
            return;
        }

        // Standard shield shatter + resonance burst + cast interrupt!
        if (lich.getShieldStrength() > 0) {
            shatterShield(1, deflector, true);
        }
        lich.hurtFromDeflectedResonance(deflector, 24.0F);
        poiseDamage += 45.0F;
        if (action == LichAction.P1_RUNE_CAST || action == LichAction.RUNE_PLANT_EXTRACT
                || poiseDamage >= POISE_STAGGER_THRESHOLD) {
            triggerStagger();
        }
    }

    /**
     * Called when the invincibility shields fully stop a hit.
     * Magic / Twilight Forest shield-breaking damage shatters 1 shield immediately (1 hit);
     * shield-breaking weapons (charged player axes or enemy shield-breakers) shatter 1 shield every 3 hits.
     */
    public void onShieldHit(DamageSource source, float amount) {
        if (lich.level().isClientSide || isClone() || !lich.isAlive() || lich.getShieldStrength() <= 0) {
            return;
        }
        this.blockedShieldHits++;
        if (isMagicShieldBreaker(source, amount)) {
            this.shieldBreakHits = 0;
            shatterShield(1, source.getEntity(), false);
            return;
        }
        if (!isWeaponShieldBreaker(source, amount)) {
            lich.playSound(SoundEvents.SHIELD_BLOCK, 0.9F, 0.82F);
            return;
        }
        this.shieldBreakHits++;
        this.dirtySync = true;
        if (this.shieldBreakHits >= SHIELD_BREAK_HITS_PER_SHIELD) {
            this.shieldBreakHits = 0;
            shatterShield(1, source.getEntity(), false);
            return;
        }
        lich.playSound(SoundEvents.SHIELD_BLOCK, 1.0F, 1.06F + this.shieldBreakHits * 0.16F);
    }

    public int blockedShieldHits() {
        return blockedShieldHits;
    }

    /** Magic and classic Twilight Forest Lich shield-breaking damage shatter a shield in 1 hit. */
    private boolean isMagicShieldBreaker(DamageSource source, float amount) {
        if (amount <= 2.0F || source.getEntity() == lich) {
            return false;
        }
        return source.is(ShieldTags.BREAKS_LICH_SHIELDS)
                || source.getDirectEntity() instanceof LichBolt
                || source.getDirectEntity() instanceof LichBomb;
    }

    /** Main-hand axes and shield-disabling weapons chip shields (3 hits per shield; players need full charge). */
    private boolean isWeaponShieldBreaker(DamageSource source, float amount) {
        if (amount <= 2.0F || source.getEntity() == lich) {
            return false;
        }
        if (!(source.getDirectEntity() instanceof LivingEntity living)
                || !isShieldBreakerWeapon(living.getMainHandItem(), living)) {
            return false;
        }
        // Players must land a fully charged swing; enemy shield-breaking attacks always count.
        return !(living instanceof Player player) || player.getAttackStrengthScale(0.5F) >= 1.0F;
    }

    private boolean isShieldBreakerWeapon(ItemStack stack, LivingEntity attacker) {
        if (stack.isEmpty()) {
            return false;
        }
        return stack.getItem() instanceof AxeItem
                || stack.canPerformAction(ToolActions.AXE_DIG)
                || stack.canDisableShield(new ItemStack(Items.SHIELD), lich, attacker);
    }

    /** Called after {@link WonderlandLich#hurt(DamageSource, float)} applies real HP loss. */
    public void onDamageTaken(DamageSource source, float actualDamage) {
        if (lich.level().isClientSide || isClone() || !lich.isAlive()) {
            return;
        }

        // Interruptible Rune Plant Extract channel!
        if (action == LichAction.RUNE_PLANT_EXTRACT && actionTick >= 29 && actionTick <= 45) {
            extractChannelDamage += actualDamage;
            if (extractChannelDamage >= EXTRACT_INTERRUPT_DAMAGE) {
                extractChannelDamage = 0.0F;
                lich.hurtFromDeflectedResonance(source.getEntity(), 28.0F);
                triggerStagger();
                return;
            }
        }

        // Poise stagger buildup when unshielded.
        if (lich.getShieldStrength() <= 0 && action != LichAction.STAGGER && action != LichAction.PHASE_TRANSITION) {
            poiseDamage += actualDamage * 1.15F;
            if (poiseDamage >= POISE_STAGGER_THRESHOLD) {
                triggerStagger();
            }
        }
    }

    public void shatterShield(int count, Entity breaker, boolean fromDeflect) {
        int current = lich.getShieldStrength();
        if (current <= 0) {
            return;
        }
        this.shieldBreakHits = 0;
        int next = Math.max(0, current - count);
        lich.setShieldStrength(next);
        this.dirtySync = true;
        lich.playSound(TFSounds.SHIELD_BREAK.get(), 1.35F, fromDeflect ? 1.15F : 0.9F);
        if (lich.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.END_ROD, lich.getX(), lich.getY() + 2.0, lich.getZ(), 24, 0.9, 1.0, 0.9, 0.14);
            sl.sendParticles(ParticleTypes.CRIT, lich.getX(), lich.getY() + 1.8, lich.getZ(), 16, 0.8, 0.8, 0.8, 0.12);
        }
        clearShadowClones();
        if (next == 0 && action != LichAction.PHASE_TRANSITION) {
            triggerStagger();
        }
    }

    public void triggerStagger() {
        this.poiseDamage = 0.0F;
        startAction(LichAction.STAGGER);
        lich.playSound(SoundEvents.RAVAGER_STUNNED, 1.25F, 0.88F);
        if (lich.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.FLASH, lich.getX(), lich.getY() + 2.1, lich.getZ(), 1, 0, 0, 0, 0);
            sl.sendParticles(ParticleTypes.END_ROD, lich.getX(), lich.getY() + 2.0, lich.getZ(), 28, 0.8, 0.9, 0.8, 0.16);
        }
    }

    private boolean performTwilightBlink(LivingEntity target, double minRange, double maxRange) {
        Vec3 dest = findValidRoomSpot(target, minRange, maxRange);
        if (dest.distanceToSqr(lich.position()) < 4.0) {
            return false;
        }
        double oldX = lich.getX();
        double oldY = lich.getY();
        double oldZ = lich.getZ();
        lich.teleportTo(dest.x, dest.y, dest.z);
        lich.makeTeleportTrail(oldX, oldY, oldZ, dest.x, dest.y, dest.z);
        lich.playSound(TFSounds.LICH_TELEPORT.get(), 1.15F, 0.95F);
        this.arrivalGraceTicks = 10;
        faceTarget(target, 180.0F);
        return true;
    }

    private Vec3 findValidRoomSpot(LivingEntity target, double minDist, double maxDist) {
        Vec3 center = target.position();
        for (int attempt = 0; attempt < 16; attempt++) {
            double angle = lich.getRandom().nextDouble() * Math.PI * 2.0;
            double radius = minDist + lich.getRandom().nextDouble() * (maxDist - minDist);
            double x = center.x + Math.cos(angle) * radius;
            double z = center.z + Math.sin(angle) * radius;
            Vec3 floor = findFloorNear(x, target.getY(), z);
            if (!isWithinHomeBounds(floor)) {
                continue;
            }
            AABB box = lich.getType().getDimensions().makeBoundingBox(floor);
            if (!lich.level().noCollision(lich, box)) {
                continue;
            }
            if (hasLineOfSight(floor.add(0, 2.2, 0), target.getEyePosition())) {
                return floor;
            }
        }
        return lich.position();
    }

    private Vec3 findFloorNear(double x, double baseY, double z) {
        Level level = lich.level();
        int bx = Mth.floor(x);
        int bz = Mth.floor(z);
        int startY = Mth.floor(baseY) + 3;
        for (int y = startY; y >= startY - 7; y--) {
            BlockPos ground = new BlockPos(bx, y - 1, bz);
            BlockPos feet = new BlockPos(bx, y, bz);
            if (level.getBlockState(ground).isSolidRender(level, ground)
                    && level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()) {
                return new Vec3(bx + 0.5, y, bz + 0.5);
            }
        }
        return new Vec3(x, baseY, z);
    }

    private boolean isWithinHomeBounds(Vec3 pos) {
        if (!lich.isRestrictionPointValid(lich.level().dimension())) {
            return true;
        }
        BlockPos home = lich.getRestrictionPoint().pos();
        return Math.abs(pos.x - home.getX()) <= 14.0
                && Math.abs(pos.z - home.getZ()) <= 14.0
                && Math.abs(pos.y - home.getY()) <= 8.0;
    }

    private boolean hasLineOfSight(Vec3 from, Vec3 to) {
        return lich.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, lich))
                .getType() == HitResult.Type.MISS;
    }

    private boolean hasLeapHeadroom() {
        return measureCeilingClearance() >= 4.2;
    }

    private double measureCeilingClearance() {
        Vec3 start = lich.position().add(0, 1.0, 0);
        Vec3 end = start.add(0, 8.0, 0);
        var hit = lich.level().clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, lich));
        return hit.getType() == HitResult.Type.MISS ? 8.0 : hit.getLocation().y - lich.getY();
    }

    private int countActiveClones() {
        return lich.level().getEntitiesOfClass(WonderlandLich.class,
                lich.getBoundingBox().inflate(24.0),
                e -> e != lich && e.isAlive() && e.isShadowClone() && e.getMasterLich() == lich).size();
    }

    private int countActiveMinions() {
        return lich.level().getEntitiesOfClass(LichMinion.class,
                lich.getBoundingBox().inflate(24.0),
                m -> m.isAlive() && m.master == lich).size();
    }

    public void clearShadowClones() {
        if (lich.level().isClientSide) {
            return;
        }
        for (WonderlandLich clone : lich.level().getEntitiesOfClass(WonderlandLich.class,
                lich.getBoundingBox().inflate(32.0),
                e -> e != lich && e.isShadowClone() && e.getMasterLich() == lich)) {
            clone.twilightWonderland$combat().dissolveClone();
        }
    }

    private void lungeForward(LivingEntity target, double speed) {
        if (target != null) {
            double edge = edgeDistanceTo(target);
            if (edge <= 1.25) {
                return;
            }
            speed = Math.min(speed, (edge - 1.0) * 0.32);
            if (speed <= 0.06) {
                return;
            }
        }
        double rad = Math.toRadians(lich.getYRot());
        lich.setDeltaMovement(-Math.sin(rad) * speed, lich.getDeltaMovement().y, Math.cos(rad) * speed);
    }

    private void faceTarget(LivingEntity target, float maxTurnDeg) {
        float desired = yawToward(target);
        float next = lich.getYRot() + Mth.clamp(Mth.wrapDegrees(desired - lich.getYRot()), -maxTurnDeg, maxTurnDeg);
        lich.setYRot(next);
        lich.yBodyRot = next;
        lich.yHeadRot = next;
    }

    private float yawToward(LivingEntity target) {
        double dx = target.getX() - lich.getX();
        double dz = target.getZ() - lich.getZ();
        return (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
    }

    private boolean isInFrontCone(LivingEntity target, double totalArcDeg) {
        float desired = yawToward(target);
        return Math.abs(Mth.wrapDegrees(desired - lich.getYRot())) <= totalArcDeg * 0.5;
    }

    private static Vec3 rotateY(Vec3 v, float deg) {
        double rad = Math.toRadians(deg);
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        return new Vec3(v.x * cos - v.z * sin, v.y, v.x * sin + v.z * cos);
    }

    private void flushSyncIfNeeded() {
        if (dirtySync) {
            dirtySync = false;
            LichNetwork.sync(lich);
        }
    }
}
