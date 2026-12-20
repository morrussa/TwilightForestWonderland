package dev.twilightwonderland.combat.lich;

import dev.twilightwonderland.cognitive.LichCognitivePerception;
import dev.twilightwonderland.cognitive.SenTier;
import dev.twilightwonderland.combat.naga.NagaBloodStain;
import dev.twilightwonderland.companion.CompanionSync;
import dev.twilightwonderland.sen.WonderlandParticles;
import dev.twilightwonderland.sound.WonderlandSounds;
import dev.twilightwonderland.worldgen.LichChandelierBlock;
import dev.twilightwonderland.worldgen.LichSealBlock;
import dev.twilightwonderland.worldgen.LichStudioAnchorBlockEntity;
import dev.twilightwonderland.worldgen.LichStudioEaselBlock;
import dev.twilightwonderland.worldgen.LichTowerBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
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
    public static final int GRAB_COOLDOWN_P1_P2 = 340;
    public static final int GRAB_COOLDOWN_P3 = 280;
    public static final int GRAB_VICTIM_IMMUNITY_TICKS = 260;
    public static final int GRAB_STRUGGLE_MIN_INTERVAL_TICKS = 2;
    public static final int GRAB_STRUGGLE_THRESHOLD_PIN = 10;
    public static final int GRAB_STRUGGLE_THRESHOLD_EXEC = 8;
    public static final int DEATH_PAINTING_REVEAL_TICK = LichAction.DEATH.durationTicks + 12;

    public enum GrabSizeClass {
        SMALL_OR_MEDIUM,
        PEER_SIZED,
        TOO_LARGE
    }

    public enum CastMode {
        ORB_VOLLEY,
        CLONE_SPLIT,
        MINION_SUMMON
    }

    private final WonderlandLich lich;
    private final Set<UUID> struckThisWindow = new HashSet<>();
    private final Map<UUID, Integer> necroticBrandStacks = new HashMap<>();
    private final Map<UUID, Long> necroticBrandExpiry = new HashMap<>();
    private final Map<UUID, Long> grabImmunityExpiry = new HashMap<>();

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
    private int grabCooldown = 140;
    private int arrivalGraceTicks;

    private @Nullable UUID grabVictimUuid;
    private @Nullable UUID grabHeavyStaggeredUuid;
    private Vec3 grabAnchor = Vec3.ZERO;
    private boolean grabHeavy;
    private boolean grabSlamConnected;
    private int grabBlinkTicks;
    private int grabWalkTicks;
    private int grabStruggleCount;
    private long lastGrabStruggleTick = Long.MIN_VALUE / 4;

    private static final class ShieldTags {
        private static final TagKey<DamageType> BREAKS_LICH_SHIELDS =
                TagKey.create(Registries.DAMAGE_TYPE, new ResourceLocation("twilightforest", "breaks_lich_shields"));
    }

    private CastMode currentCastMode = CastMode.ORB_VOLLEY;
    private int shieldBreakHits;
    private int blockedShieldHits;
    private float poiseDamage;
    private float extractChannelDamage;
    private enum Contact { MISS, BLOCK, HIT }
    private Contact contact = Contact.MISS;
    private @Nullable UUID intendedTarget;
    private @Nullable UUID guardTarget;
    private int consecutiveBlocks;
    private long guardMemoryUntil;
    private float committedYaw;
    private boolean flankOpening;
    private float beamYaw;
    private float extractProgress;
    private Vec3 leapTarget = Vec3.ZERO;
    private boolean leapLaunched;
    private int cloneLifetime = 240;
    private LichAction lastPrimaryAttack = LichAction.IDLE;
    private boolean dirtySync = true;

    // Pre-combat Painter Studio & Post-Death Painting Reveal state
    private @Nullable BlockPos studioAnchorPos;
    private @Nullable BlockPos studioEaselPos;
    private @Nullable BlockPos studioSwordPos;
    private float studioFacingYaw = 90.0F;
    private @Nullable UUID studioTriggerPlayer;
    private boolean studioBlackoutFlipped;
    private boolean deathPaintingRevealed;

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

    void restorePhase(int saved) {
        phase = Mth.clamp(saved, 1, 3);
        phase3Reforged = phase == 3;
        dirtySync = true;
    }

    public boolean exposesCoreTo(LivingEntity attacker) {
        if (action == LichAction.STAGGER || action == LichAction.PARRY_RECOIL || action == LichAction.GRAB_MISS) {
            return true;
        }
        if (flankOpening) {
            return Math.abs(Mth.wrapDegrees(yawToward(attacker) - committedYaw)) >= 70.0F;
        }
        return action == LichAction.EXCALIBUR_BEAM && actionTick >= action.activeStartTick
                && Math.abs(Mth.wrapDegrees(yawToward(attacker) - beamYaw)) >= 110.0F;
    }

    public boolean flankOpening() {
        return flankOpening;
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

    public boolean isStudioIntro() {
        return action.isStudioIntro();
    }

    @Nullable
    public BlockPos studioAnchorPos() {
        return studioAnchorPos;
    }

    @Nullable
    public BlockPos studioEaselPos() {
        return studioEaselPos;
    }

    @Nullable
    public BlockPos studioSwordPos() {
        return studioSwordPos;
    }

    public float studioFacingYaw() {
        return studioFacingYaw;
    }

    public void enterStudioPainter(BlockPos anchor, @Nullable BlockPos easel, @Nullable BlockPos sword, float facingYaw) {
        this.studioAnchorPos = anchor.immutable();
        this.studioEaselPos = easel != null ? easel.immutable() : null;
        this.studioSwordPos = sword != null ? sword.immutable() : null;
        this.studioFacingYaw = facingYaw;
        this.studioTriggerPlayer = null;
        this.studioBlackoutFlipped = false;
        this.deathPaintingRevealed = false;
        this.action = LichAction.DORMANT_PAINTER;
        this.actionTick = 0;
        this.sequence++;
        this.dirtySync = true;
        lich.setTarget(null);
        lich.setYRot(facingYaw);
        lich.setYBodyRot(facingYaw);
        lich.setYHeadRot(facingYaw);
        stopMovement();
    }

    public void restoreStudio(@Nullable BlockPos anchor, @Nullable BlockPos easel, @Nullable BlockPos sword,
                              float facingYaw, @Nullable LichAction savedIntroAction) {
        this.studioAnchorPos = anchor != null ? anchor.immutable() : null;
        this.studioEaselPos = easel != null ? easel.immutable() : null;
        this.studioSwordPos = sword != null ? sword.immutable() : null;
        this.studioFacingYaw = facingYaw;
        if (savedIntroAction != null && savedIntroAction.isStudioIntro()) {
            this.action = savedIntroAction;
            this.actionTick = 0;
            this.sequence++;
            this.dirtySync = true;
        }
    }

    public boolean beginStudioAwaken(@Nullable LivingEntity trigger) {
        if (action != LichAction.DORMANT_PAINTER) {
            return false;
        }
        this.studioTriggerPlayer = trigger != null ? trigger.getUUID() : null;
        this.studioBlackoutFlipped = false;
        startAction(LichAction.AWAKEN_GLANCE);
        return true;
    }

    public void receiveClientState(LichNetwork.State state) {
        if (state.sequence() != this.sequence || state.action() != this.action) {
            this.sequence = state.sequence();
            this.action = state.action();
            lich.onClientActionChanged(this.action);
        }
        this.actionTick = state.actionTick();
        if (action == LichAction.DEATH) {
            // A player who starts tracking during TF's reward sequence must not see the body reappear.
            lich.deathTime = Math.max(lich.deathTime, actionTick);
        }
        this.phase = state.phase();
        this.shieldBreakHits = state.shieldBreakHits();
        this.flankOpening = state.flankOpening();
        this.strafing = state.strafing();
        this.beamYaw = state.beamYaw();
        this.extractProgress = state.extractProgress();
        this.studioEaselPos = state.studioEaselPos();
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

    /**
     * Pure rule: classify any living target's grab eligibility relative to Wonderland Lich (1.15W x 3.65H).
     * Players and smaller mobs take the shoulder check; peer-sized titans (Iron Golem, Warden, Ignis, etc.)
     * take the heavy two-handed takedown; truly gigantic entities remain grab-immune.
     */
    public static GrabSizeClass classifyGrabSize(double width, double height) {
        if (width <= 0.0 || height <= 0.0) {
            return GrabSizeClass.TOO_LARGE;
        }
        if (height < 2.55 && width <= 1.85) {
            return GrabSizeClass.SMALL_OR_MEDIUM;
        }
        if (height <= 4.65 && width <= 2.65) {
            return GrabSizeClass.PEER_SIZED;
        }
        return GrabSizeClass.TOO_LARGE;
    }

    /** Pure rule: choose the physically convincing grab starter animation for a target's size, or null if immune. */
    public static @Nullable LichAction selectGrabTrigger(double width, double height) {
        return switch (classifyGrabSize(width, height)) {
            case SMALL_OR_MEDIUM -> LichAction.GRAB_SLAM;
            case PEER_SIZED -> LichAction.GRAB_SLAM_HEAVY;
            case TOO_LARGE -> null;
        };
    }

    /** Pure anti-chain rule: prevents shadow clones, back-to-back grabs, and grabbing immune/oversized targets. */
    public static boolean canStartGrab(
            int grabCooldown,
            boolean isClone,
            boolean victimImmune,
            GrabSizeClass sizeClass,
            @Nullable LichAction lastPrimary
    ) {
        return grabCooldown <= 0
                && !isClone
                && !victimImmune
                && sizeClass != GrabSizeClass.TOO_LARGE
                && (lastPrimary == null || !lastPrimary.isGrabAction());
    }

    /** Pure counterplay rule: Spacebar presses required to break free at the given grab stage. */
    public static int struggleThresholdFor(LichAction action) {
        return action == LichAction.GRAB_EXECUTE ? GRAB_STRUGGLE_THRESHOLD_EXEC : GRAB_STRUGGLE_THRESHOLD_PIN;
    }

    /** Pure rate-limit check preventing single-tick macro cheese on struggle packets. */
    public static boolean canAcceptStruggleTick(long nowTick, long lastStruggleTick) {
        return nowTick - lastStruggleTick >= GRAB_STRUGGLE_MIN_INTERVAL_TICKS;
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

    /** Combat AI never advances the death sequence; Twilight Forest owns the death clock. */
    public void tickServer() {
        if (lich.level().isClientSide || lich.isDeadOrDying()) {
            return;
        }

        // Shadow clones have a brief autonomous lifespan and dissolve if master dies or enters P2.
        if (lich.isShadowClone()) {
            tickShadowClone();
            return;
        }

        // Pre-combat Painter Studio & Awakening sequence (no boss bar / no combat AI until sword is drawn).
        if (action.isStudioIntro()) {
            tickStudioIntro();
            if (lich.tickCount % 4 == 0) {
                dirtySync = true;
            }
            flushSyncIfNeeded();
            return;
        }

        decrementCooldowns();
        pruneExpiredBrands();

        // Check phase escalation thresholds cleanly outside transition/death.
        float hpRatio = lich.getHealth() / Math.max(1.0F, lich.getMaxHealth());
        if (shouldEnterPhase2(phase, hpRatio, lich.getShieldStrength()) && action == LichAction.IDLE) {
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
        if (grabCooldown > 0) grabCooldown--;
        if (arrivalGraceTicks > 0) arrivalGraceTicks--;
        if (!grabImmunityExpiry.isEmpty()) {
            long now = lich.level().getGameTime();
            grabImmunityExpiry.entrySet().removeIf(e -> e.getValue() <= now);
        }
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

        // Repeated ordinary blocks invite a fully telegraphed, sidesteppable overhead.
        // Never read the player's current input or inherit another player's habits.
        if (edgeDist <= 4.2 && repeatedGuard(target) && rng.nextFloat() < 0.60F) {
            startGuardBreaker();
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

        // Close range melee mixups: Quick Sweep vs Delayed Roll-Catch Sweep vs Overhead Cleave vs Orb Cast vs Grab.
        if (tryStartGrab(target, edgeDist, 0.22F)) {
            return;
        }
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

        // Relentless close-range berserker pressure (with anti-chained grab mixup).
        if (tryStartGrab(target, edgeDist, p3 ? 0.28F : 0.24F)) {
            return;
        }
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
        this.contact = Contact.MISS;
        this.flankOpening = false;
        this.intendedTarget = lich.getTarget() == null ? null : lich.getTarget().getUUID();
        this.committedYaw = lich.getYRot();
        if (next == LichAction.EXCALIBUR_BEAM) beamYaw = committedYaw;
        stopMovement();
        this.extractChannelDamage = 0.0F;
        this.extractProgress = 0.0F;
        if (next.isAttack() && next != LichAction.P1_COMBO_BACKHAND && next != LichAction.P2_COMBO_FRENZY) {
            this.lastPrimaryAttack = next;
        }
        this.dirtySync = true;
    }

    private void beginPhase2Transition() {
        releaseGrabOnInterrupt(false);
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
        lich.setShieldStrength(PHASE3_REFORGE_SHIELDS - (lich.wardSevered() ? 1 : 0));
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
        if (action.commitLead > 0 && !grabSlamConnected) {
            if (target != null && !target.getUUID().equals(intendedTarget)) target = null;
            aimCommittedAttack(target);
            if (actionTick == action.activeEndTick + 1 && intendedTarget != null
                    && (action == LichAction.P1_OVERHEAD_CLEAVE || action == LichAction.P2_DELAYED_EXECUTION
                    || action == LichAction.P2_DRAG_UPPERCUT) && !struckThisWindow.contains(intendedTarget)) {
                flankOpening = true;
                dirtySync = true;
            }
        }

        switch (action) {
            case P1_SWEEP_QUICK -> tickSweep(target, 21, 0.95F, 4.6, 130.0);
            case P1_SWEEP_DELAYED -> tickSweep(target, 34, 1.30F, 5.0, 145.0);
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
            case GRAB_SLAM -> tickGrabSlam(target);
            case GRAB_SLAM_HEAVY -> tickGrabSlamHeavy(target);
            case GRAB_SLOW_WALK -> tickGrabSlowWalk();
            case GRAB_PLANT -> tickGrabPlant();
            case GRAB_EXECUTE -> tickGrabExecute();
            case GRAB_RECOVER -> tickGrabRecover();
            case GRAB_MISS, PARRY_RECOIL -> stopMovement();
            default -> {
            }
        }

        if (actionTick >= action.durationTicks && !action.looping && action != LichAction.DEATH) {
            if (action == LichAction.GRAB_PLANT) {
                LivingEntity victim = resolveGrabVictim();
                if (victim != null) {
                    startAction(LichAction.GRAB_EXECUTE);
                    notifyGrabStage(victim, LichNetwork.GrabStage.EXECUTE, 0, false);
                } else {
                    releaseGrab(false, false);
                    startAction(LichAction.GRAB_RECOVER);
                }
                return;
            }
            finishAction();
        }
    }

    private void finishAction() {
        LichAction ended = this.action;
        if (ended.isGrabAction()) {
            releaseGrab(false, false);
        }
        this.action = LichAction.IDLE;
        this.flankOpening = false;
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
        } else if (ended.isGrabAction()) {
            baseRest += 16;
        }
        this.decisionCooldown = baseRest;
    }

    private void aimCommittedAttack(@Nullable LivingEntity target) {
        int lock = action.activeStartTick - action.commitLead;
        // A second stroke can adjust between swings, never during contact.
        if (action == LichAction.P2_COMBO_FRENZY && actionTick > action.activeEndTick) lock = 14;
        if (action == LichAction.GRAB_SLAM_HEAVY && actionTick > action.activeEndTick) lock = 14;
        if (actionTick <= lock && target != null && visible(target)) {
            float rate = switch (action) {
                case P1_SWEEP_DELAYED, P2_DELAYED_EXECUTION -> 8;
                case P1_OVERHEAD_CLEAVE, GRAB_SLAM, GRAB_SLAM_HEAVY -> 10;
                default -> 14;
            };
            faceTarget(target, rate);
            committedYaw = lich.getYRot();
            if (action == LichAction.P2_LEAP_SLAM) leapTarget = target.position();
        }
        lich.setYRot(committedYaw);
        lich.yBodyRot = lich.yHeadRot = committedYaw;
        if (actionTick == lock && (action == LichAction.P1_OVERHEAD_CLEAVE
                || action == LichAction.P2_DELAYED_EXECUTION || action == LichAction.P2_COMBO_FRENZY && lock == 14)) {
            lich.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 0.7F);
            if (lich.level() instanceof ServerLevel sl) {
                Vec3 forward = forwardVec(committedYaw);
                Vec3 start = lich.position().add(0, 0.18, 0);
                for (double d = 1; d <= 8; d += 0.6) {
                    Vec3 p = start.add(forward.scale(d));
                    if (!hasLineOfSight(start, p)) break;
                    sl.sendParticles(ParticleTypes.ENCHANTED_HIT, p.x, p.y, p.z, 2, 0.06, 0.03, 0.06, 0.01);
                }
            }
        }
    }

    private boolean repeatedGuard(LivingEntity target) {
        return target.getUUID().equals(guardTarget) && consecutiveBlocks >= 2
                && lich.level().getGameTime() < guardMemoryUntil;
    }

    private void startGuardBreaker() {
        consecutiveBlocks = 0;
        startAction(phase == 1 ? LichAction.P1_OVERHEAD_CLEAVE : LichAction.P2_DELAYED_EXECUTION);
    }

    private void followUp(@Nullable LivingEntity target, LichAction next, double reach, float chance) {
        if (isClone() || contact == Contact.MISS || target == null || !target.getUUID().equals(intendedTarget)
                || !validTarget(target) || edgeDistanceTo(target) > reach || !isInFrontCone(target, 120)
                || !visible(target)) return;
        if (contact == Contact.BLOCK) {
            if (repeatedGuard(target) || lich.getRandom().nextFloat() < 0.35F) startGuardBreaker();
        } else if (lich.getRandom().nextFloat() < chance) {
            startAction(next);
        }
    }

    private void tickSweep(LivingEntity target, int chainTick, float dmgMult, double range, double arcDeg) {
        if (actionTick == action.activeStartTick) {
            lungeForward(target, 0.55);
            lich.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.3F, 0.78F);
        }
        if (action.isActive(actionTick)) {
            float mult = isClone() ? dmgMult * 0.42F : dmgMult;
            dealArcMelee(range, arcDeg, mult, 0.45, false, false);
        }
        if (actionTick == chainTick) followUp(target, LichAction.P1_COMBO_BACKHAND, 4.5, 0.72F);
    }

    private void tickBackhand(LivingEntity target) {
        if (actionTick == action.activeStartTick) {
            lungeForward(target, 0.50);
            lich.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.35F, 0.92F);
        }
        if (action.isActive(actionTick)) {
            dealArcMelee(4.8, 145.0, 1.05F, 0.55, false, false);
        }
    }

    private void tickOverheadCleave(LivingEntity target) {
        if (actionTick == 14 && lich.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.WITCH, lich.getX(), lich.getY() + 3.2, lich.getZ(), 10, 0.4, 0.4, 0.4, 0.06);
        }
        if (actionTick == action.activeStartTick) {
            lungeForward(target, 0.45);
            lich.playSound(SoundEvents.GENERIC_EXPLODE, 0.95F, 1.15F);
            lich.playSound(SoundEvents.ANVIL_LAND, 0.75F, 0.65F);
        }
        if (action.isActive(actionTick)) {
            dealArcMelee(4.5, 65.0, 1.45F, 0.65, true, false);
            if (actionTick == action.activeStartTick) spawnLinearRuneFissure(committedYaw, 9.0, 1.15F);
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
        if (actionTick == action.activeStartTick) {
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
        if (actionTick == action.activeStartTick) {
            lungeForward(target, 0.75);
            lich.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.4F, 0.68F);
        }
        if (action.isActive(actionTick)) {
            dealArcMelee(4.8, 80.0, 1.25F, 0.65, false, true);
        }
        if (actionTick == 22) followUp(target, LichAction.P2_COMBO_FRENZY, 5.0, phase >= 3 ? 0.85F : 0.70F);
    }

    private void tickComboFrenzy(LivingEntity target) {
        if (actionTick == action.activeStartTick) {
            struckThisWindow.clear();
            lungeForward(target, 0.55);
            lich.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.35F, 0.95F);
        }
        if (action.isActive(actionTick) && actionTick <= action.activeEndTick) {
            dealArcMelee(5.0, 140.0, 1.05F, 0.45, false, false);
        }
        if (actionTick == 21) {
            struckThisWindow.clear();
            lungeForward(target, 0.65);
            lich.playSound(SoundEvents.GENERIC_EXPLODE, 1.0F, 1.05F);
        }
        if (actionTick >= 21 && action.isActive(actionTick)) {
            dealArcMelee(4.8, 70.0, 1.45F, 0.75, true, false);
            if (actionTick == 21) spawnLinearRuneFissure(committedYaw, 8.0, 1.20F);
        }
    }

    private void tickLeapSlam(LivingEntity target) {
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
        if (actionTick == action.activeStartTick) {
            lich.setDeltaMovement(0, -0.65, 0);
            lich.playSound(SoundEvents.GENERIC_EXPLODE, 1.25F, 0.85F);
            dealRadialShockwave(5.6, 1.45F, 0.90, 0.48, true);
            spawnLinearRuneFissure(lich.getYRot(), 8.5, 1.0F);
            spawnLinearRuneFissure(lich.getYRot() - 32.0F, 7.0, 0.9F);
            spawnLinearRuneFissure(lich.getYRot() + 32.0F, 7.0, 0.9F);
        }
    }

    private void tickDelayedExecution(LivingEntity target) {
        if (actionTick >= 14 && actionTick <= 29 && actionTick % 3 == 0 && lich.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.CRIMSON_SPORE, lich.getX(), lich.getY() + 3.1, lich.getZ(), 8, 0.45, 0.45, 0.45, 0.05);
        }
        if (actionTick == action.activeStartTick) {
            lungeForward(target, 0.85);
            lich.playSound(SoundEvents.WARDEN_ATTACK_IMPACT, 1.2F, 0.72F);
            lich.playSound(SoundEvents.GENERIC_EXPLODE, 1.05F, 0.85F);
        }
        if (action.isActive(actionTick)) {
            dealArcMelee(5.0, 76.0, 1.75F, 0.90, true, false);
            if (actionTick == action.activeStartTick) spawnLinearRuneFissure(committedYaw, 10.0, 1.35F);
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
                        e -> validTarget(e) && e.distanceTo(lich) <= 6.2 && visible(e));
                for (LivingEntity victim : inside) {
                    if (victim.hurt(lich.damageSources().magic(), 3.0F)) {
                        lich.heal(lich.siphonHealing(3.0F));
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
                lich.heal(lich.siphonHealing(harvested * 22.0F));
                lich.playSound(SoundEvents.WITHER_AMBIENT, 1.1F, 0.8F);
            }
            lich.playSound(SoundEvents.GENERIC_EXPLODE, 1.3F, 0.72F);
            dealRadialShockwave(6.5, 1.35F, 0.95, 0.42, true);
        }
    }

    // ========================================================================
    // GRAB & EXECUTION SYSTEM (anti-chained, multi-size, Spacebar counterplay)
    // ========================================================================

    private boolean isVictimGrabImmune(UUID uuid) {
        Long until = grabImmunityExpiry.get(uuid);
        return until != null && until > lich.level().getGameTime();
    }

    private void grantGrabImmunity(UUID uuid) {
        grabImmunityExpiry.put(uuid, lich.level().getGameTime() + GRAB_VICTIM_IMMUNITY_TICKS);
    }

    private boolean tryStartGrab(LivingEntity target, double edgeDist, float chance) {
        if (edgeDist > 3.1 || Math.abs(target.getY() - lich.getY()) > 2.2 || !visible(target)) {
            return false;
        }
        GrabSizeClass size = classifyGrabSize(target.getBbWidth(), target.getBbHeight());
        if (!canStartGrab(grabCooldown, isClone(), isVictimGrabImmune(target.getUUID()), size, lastPrimaryAttack)) {
            return false;
        }
        if (lich.getRandom().nextFloat() >= chance) {
            return false;
        }
        LichAction trigger = selectGrabTrigger(target.getBbWidth(), target.getBbHeight());
        if (trigger == null) {
            return false;
        }
        this.grabCooldown = phase >= 3 ? GRAB_COOLDOWN_P3 : GRAB_COOLDOWN_P1_P2;
        this.grabVictimUuid = null;
        this.grabHeavyStaggeredUuid = null;
        this.grabSlamConnected = false;
        this.grabHeavy = (trigger == LichAction.GRAB_SLAM_HEAVY);
        this.grabBlinkTicks = 0;
        this.grabWalkTicks = 0;
        this.grabStruggleCount = 0;
        startAction(trigger);
        return true;
    }

    /** Deterministic grab initiator for opt-in visual validation fixtures (never called in normal gameplay). */
    public boolean forceStartGrabForFixture(LivingEntity target) {
        if (lich.level().isClientSide || isClone() || target == null || !target.isAlive()) {
            return false;
        }
        LichAction trigger = selectGrabTrigger(target.getBbWidth(), target.getBbHeight());
        if (trigger == null) {
            return false;
        }
        faceTarget(target, 180.0F);
        this.grabImmunityExpiry.remove(target.getUUID());
        this.grabCooldown = phase >= 3 ? GRAB_COOLDOWN_P3 : GRAB_COOLDOWN_P1_P2;
        this.grabVictimUuid = null;
        this.grabHeavyStaggeredUuid = null;
        this.grabSlamConnected = false;
        this.grabHeavy = (trigger == LichAction.GRAB_SLAM_HEAVY);
        this.grabBlinkTicks = 0;
        this.grabWalkTicks = 0;
        this.grabStruggleCount = 0;
        startAction(trigger);
        return true;
    }

    private void tickGrabSlam(@Nullable LivingEntity target) {
        if (!grabSlamConnected) {
            if (actionTick == 5) {
                lich.playSound(SoundEvents.WARDEN_TENDRIL_CLICKS, 1.0F, 0.78F);
                if (lich.level() instanceof ServerLevel sl) {
                    sl.sendParticles(ParticleTypes.CRIMSON_SPORE, lich.getX(), lich.getY() + 2.1, lich.getZ(), 10, 0.45, 0.45, 0.45, 0.04);
                }
            }
            if (actionTick == action.activeStartTick) {
                lungeForward(target, 0.65);
                lich.playSound(SoundEvents.RAVAGER_ATTACK, 1.15F, 0.78F);
            }
            if (action.isActive(actionTick)) {
                if (canCatch(target, 2.35, 72.0)) {
                    captureGrabVictim(target, false);
                }
            }
            if (!grabSlamConnected && actionTick == action.activeEndTick) missGrab();
            return;
        }

        LivingEntity victim = resolveGrabVictim();
        if (victim == null) {
            releaseGrab(false, false);
            return;
        }
        facePosition(grabAnchor, 14.0F);
        holdVictimAtAnchor(victim, grabAnchor, true);
        if (actionTick == 36) {
            beginGrabBlinkAndWalk(victim);
        }
    }

    private void tickGrabSlamHeavy(@Nullable LivingEntity target) {
        if (!grabSlamConnected) {
            if (actionTick == 5) {
                lich.playSound(SoundEvents.WARDEN_TENDRIL_CLICKS, 1.1F, 0.68F);
                lich.playSound(SoundEvents.IRON_GOLEM_REPAIR, 0.85F, 0.65F);
                if (lich.level() instanceof ServerLevel sl) {
                    sl.sendParticles(ParticleTypes.CRIMSON_SPORE, lich.getX(), lich.getY() + 2.2, lich.getZ(), 14, 0.55, 0.5, 0.55, 0.05);
                }
            }
            // Hit 1 (ticks 11-13): Two-handed horizontal crossguard battering-ram + high armored knee!
            if (actionTick == 11) {
                lungeForward(target, 0.68);
                lich.playSound(SoundEvents.RAVAGER_ATTACK, 1.25F, 0.66F);
                lich.playSound(SoundEvents.ANVIL_PLACE, 0.85F, 0.72F);
            }
            if (action.isActive(actionTick) && actionTick <= action.activeEndTick && grabHeavyStaggeredUuid == null) {
                if (canCatch(target, 2.65, 78.0)) {
                    LivingEntity hit1 = target;
                    if (!hit1.hurt(lich.damageSources().mobAttack(lich),
                            applyBrandAmplifier(hit1, (float) (BASE_ATTACK_DAMAGE * 0.65)))) return;
                    grabHeavyStaggeredUuid = hit1.getUUID();
                    hit1.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 26, 2));
                    hit1.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 26, 1));
                    hit1.setDeltaMovement(Vec3.ZERO);
                    hit1.hurtMarked = true;
                    if (lich.level() instanceof ServerLevel sl) {
                        sl.sendParticles(ParticleTypes.CRIT, hit1.getX(), hit1.getY() + hit1.getBbHeight() * 0.55, hit1.getZ(), 16, 0.4, 0.4, 0.4, 0.14);
                    }
                }
            }
            // Hit 2 (ticks 20-22): Towering two-handed overhead hammer-slam flattening the rival titan!
            if (actionTick == 20) {
                lungeForward(target, 0.45);
                lich.playSound(SoundEvents.WARDEN_ATTACK_IMPACT, 1.25F, 0.68F);
                lich.playSound(SoundEvents.GENERIC_EXPLODE, 0.95F, 0.85F);
            }
            if (actionTick >= 20 && action.isActive(actionTick)) {
                if (canCatch(target, 2.85, 82.0) && target.getUUID().equals(grabHeavyStaggeredUuid)) {
                    captureGrabVictim(target, true);
                }
            }
            if (!grabSlamConnected && actionTick == 22) missGrab();
            return;
        }

        LivingEntity victim = resolveGrabVictim();
        if (victim == null) {
            releaseGrab(false, false);
            return;
        }
        facePosition(grabAnchor, 14.0F);
        holdVictimAtAnchor(victim, grabAnchor, true);
        if (actionTick == 36) {
            beginGrabBlinkAndWalk(victim);
        }
    }

    private void missGrab() {
        lich.setDeltaMovement(0, lich.getDeltaMovement().y, 0);
        startAction(LichAction.GRAB_MISS);
        lich.playSound(SoundEvents.IRON_GOLEM_STEP, 1.0F, 0.65F);
    }

    private boolean canCatch(@Nullable LivingEntity target, double maxEdgeDist, double coneDeg) {
        return target != null && target.getUUID().equals(intendedTarget) && validTarget(target)
                && !isVictimGrabImmune(target.getUUID())
                && selectGrabTrigger(target.getBbWidth(), target.getBbHeight()) == action
                && edgeDistanceTo(target) <= maxEdgeDist && isInFrontCone(target, coneDeg) && visible(target);
    }

    private void captureGrabVictim(LivingEntity victim, boolean heavy) {
        double forwardDist = 2.95 + victim.getBbWidth() * 0.45;
        Vec3 rawAnchor = lich.position().add(forwardVec(lich.getYRot()).scale(forwardDist));
        Vec3 anchor = findExactFloorNear(rawAnchor.x, Math.min(lich.getY(), victim.getY()), rawAnchor.z);
        if (!safeAnchor(victim, anchor)) return;
        if (victim.isPassenger()) {
            victim.stopRiding();
        }
        this.grabSlamConnected = true;
        this.grabVictimUuid = victim.getUUID();
        this.grabStruggleCount = 0;
        this.lastGrabStruggleTick = lich.level().getGameTime() - GRAB_STRUGGLE_MIN_INTERVAL_TICKS;
        grantGrabImmunity(victim.getUUID());

        // Halt forward lunge immediately on impact and seat victim cleanly in front of Lich's leaning silhouette
        // so both the towering ribcage AND glaring crowned skull stay framed (zero near-plane clipping!).
        lich.setDeltaMovement(0.0, lich.getDeltaMovement().y, 0.0);
        this.grabAnchor = anchor;

        float impactDmg = applyBrandAmplifier(victim, (float) (BASE_ATTACK_DAMAGE * (heavy ? 0.85 : 0.55)));
        if (victim instanceof Player p && p.isBlocking()) {
            p.disableShield(true);
            p.playSound(SoundEvents.SHIELD_BREAK, 1.0F, 0.85F);
        }
        victim.hurt(lich.damageSources().mobAttack(lich), impactDmg);
        if (!victim.isAlive()) {
            releaseGrab(false, false);
            startAction(LichAction.GRAB_RECOVER);
            return;
        }
        victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 45, 5));
        victim.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60, 1));
        holdVictimAtAnchor(victim, grabAnchor, true);

        lich.playSound(SoundEvents.WARDEN_ATTACK_IMPACT, 1.1F, heavy ? 0.68F : 0.86F);
        if (lich.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.EXPLOSION, grabAnchor.x, grabAnchor.y + 0.5, grabAnchor.z, 1, 0, 0, 0, 0);
            sl.sendParticles(ParticleTypes.WITCH, grabAnchor.x, grabAnchor.y + 0.8, grabAnchor.z, 14, 0.5, 0.4, 0.5, 0.08);
            spawnBloodSpray(sl, grabAnchor.add(0, 0.65, 0), 10, 4, 0.35);
        }
        notifyGrabStage(victim, LichNetwork.GrabStage.SLAM, 0, false);
    }

    private void beginGrabBlinkAndWalk(LivingEntity victim) {
        double oldX = lich.getX();
        double oldY = lich.getY();
        double oldZ = lich.getZ();
        Vec3 spot = findValidRoomSpot(victim, 4.8, 6.2);
        if (spot.distanceToSqr(lich.position()) < 4.0) {
            spot = findValidRoomSpot(victim, 3.4, 4.8);
        }
        if (spot.distanceToSqr(lich.position()) >= 2.25) {
            lich.teleportTo(spot.x, spot.y, spot.z);
            lich.makeTeleportTrail(oldX, oldY, oldZ, spot.x, spot.y, spot.z);
        }
        lich.playSound(TFSounds.LICH_TELEPORT.get(), 1.2F, 0.80F);
        facePosition(grabAnchor, 180.0F);
        stopMovement();
        this.grabBlinkTicks = 10;
        this.grabWalkTicks = 0;
        startAction(LichAction.GRAB_SLOW_WALK);
        notifyGrabStage(victim, LichNetwork.GrabStage.BLINK, 0, false);
    }

    private void tickGrabSlowWalk() {
        LivingEntity victim = resolveGrabVictim();
        if (victim == null) {
            finishAction();
            return;
        }
        facePosition(grabAnchor, 18.0F);
        holdVictimAtAnchor(victim, grabAnchor, true);

        // Standalone 10-tick materialize beat after Twilight Blink before the slow stalk begins.
        if (grabBlinkTicks > 0) {
            grabBlinkTicks--;
            stopMovement();
            if (lich.level() instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.PORTAL, lich.getX(), lich.getY() + 1.6, lich.getZ(), 10, 0.55, 0.9, 0.55, 0.08);
                sl.sendParticles(ParticleTypes.WITCH, lich.getX(), lich.getY() + 1.2, lich.getZ(), 5, 0.45, 0.7, 0.45, 0.04);
            }
            if (grabBlinkTicks == 0) {
                notifyGrabStage(victim, LichNetwork.GrabStage.WALK, 0, false);
            }
            return;
        }

        grabWalkTicks++;

        Vec3 toAnchor = grabAnchor.subtract(lich.position());
        double horizDist = Math.hypot(toAnchor.x, toAnchor.z);
        // Exact alignment to the solved diagonal blade shaft (crater z=-64.6u = 2.34b) without purple tabard clipping camera!
        double desiredStrikeDist = 2.16 + victim.getBbWidth() * 0.42;
        int stridePhase = grabWalkTicks % 16;
        if (horizDist > desiredStrikeDist - 0.08) {
            Vec3 dir = new Vec3(toAnchor.x, 0, toAnchor.z).normalize();
            // Heavy boot-cadence pulse: plant pause -> deliberate stride -> weight settle (eliminates skating!).
            double stepSpeed = stridePhase <= 4 ? 0.048 : (stridePhase <= 12 ? 0.215 : 0.085);
            lich.setDeltaMovement(dir.x * stepSpeed, lich.getDeltaMovement().y, dir.z * stepSpeed);
        } else {
            stopMovement();
        }

        // Menacing rhythmic heavy armor footfalls & low stone greatsword-drag scrape!
        if (stridePhase == 1) {
            lich.playSound(SoundEvents.IRON_GOLEM_STEP, 1.05F, 0.58F);
            lich.playSound(SoundEvents.NETHERITE_BLOCK_STEP, 0.75F, 0.62F);
        } else if (stridePhase == 7) {
            lich.playSound(SoundEvents.GRINDSTONE_USE, 0.42F, 0.46F);
        }
        if (grabWalkTicks % 2 == 0 && lich.level() instanceof ServerLevel sl) {
            float yawRad = (float) Math.toRadians(lich.yBodyRot);
            double sx = lich.getX() - Math.cos(yawRad) * 1.15 + Math.sin(yawRad) * 1.45;
            double sz = lich.getZ() - Math.sin(yawRad) * 1.15 - Math.cos(yawRad) * 1.45;
            sl.sendParticles(phase >= 2 ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.WITCH,
                    sx, lich.getY() + 0.12, sz, 2, 0.10, 0.04, 0.10, 0.02);
            sl.sendParticles(ParticleTypes.FLAME, sx, lich.getY() + 0.08, sz, 1, 0.08, 0.03, 0.08, 0.02);
        }

        if ((grabWalkTicks >= 16 && horizDist <= desiredStrikeDist) || grabWalkTicks >= 52) {
            stopMovement();
            facePosition(grabAnchor, 180.0F);
            startAction(LichAction.GRAB_PLANT);
            notifyGrabStage(victim, LichNetwork.GrabStage.PLANT, 0, false);
        }
    }

    private void tickGrabPlant() {
        LivingEntity victim = resolveGrabVictim();
        if (victim == null) {
            if (actionTick >= 22) {
                releaseGrab(false, false);
                startAction(LichAction.GRAB_RECOVER);
            } else {
                finishAction();
            }
            return;
        }
        if (actionTick < 21) {
            facePosition(grabAnchor, 16.0F);
        }
        holdVictimAtAnchor(victim, grabAnchor, true);

        if (actionTick == 5) {
            lich.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.2F, 0.60F);
        }
        if (actionTick == 12) {
            lich.playSound(SoundEvents.TRIDENT_THROW, 1.1F, 0.62F);
            lich.playSound(SoundEvents.BEACON_POWER_SELECT, 0.55F, 0.58F);
            if (lich.level() instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.END_ROD, lich.getX(), lich.getY() + 3.4, lich.getZ(), 12, 0.45, 0.4, 0.45, 0.06);
            }
        }
        // Guillotine suspension apex (ticks 13..19): eerie crimson motes drifting down from overhead blade.
        if (actionTick >= 13 && actionTick <= 19 && actionTick % 2 == 0 && lich.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.CRIMSON_SPORE, lich.getX(), lich.getY() + 3.5, lich.getZ(), 7, 0.35, 0.3, 0.35, 0.02);
        }
        // Tick 22 (1.10s): Cataclysmic 2H diagonal chest-impale impact!
        if (actionTick == 22) {
            Vec3 fwd = forwardVec(lich.getYRot());
            Vec3 impaleSpot = findExactFloorNear(
                    lich.getX() + fwd.x * (2.22 + victim.getBbWidth() * 0.38),
                    lich.getY(),
                    lich.getZ() + fwd.z * (2.22 + victim.getBbWidth() * 0.38));
            if (!safeAnchor(victim, impaleSpot) || grabAnchor.distanceTo(impaleSpot) > 1.5) {
                releaseGrabOnInterrupt(false);
                missGrab();
                return;
            }
            this.grabAnchor = impaleSpot;
            holdVictimAtAnchor(victim, grabAnchor, true);

            playHorrorSound(WonderlandSounds.FLESH_RIP, SoundEvents.PLAYER_ATTACK_CRIT, 1.45F, 0.88F);
            lich.playSound(SoundEvents.WARDEN_ATTACK_IMPACT, 1.3F, 0.64F);
            lich.playSound(SoundEvents.ANVIL_LAND, 0.95F, 0.54F);
            applyGrabPulseDamage(victim, false, (float) (BASE_ATTACK_DAMAGE * 0.70));
            applyGrabPulseDamage(victim, true, (float) (BASE_ATTACK_DAMAGE * 0.35));
            applyNecroticBrand(victim);
            if (lich.level() instanceof ServerLevel sl) {
                NagaBloodStain.spawn(sl, grabAnchor);
                spawnBloodSpray(sl, grabAnchor.add(0, 0.38, 0), 28, 12, 0.45);
                sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, grabAnchor.x, grabAnchor.y + 0.22, grabAnchor.z, 16, 0.55, 0.16, 0.55, 0.05);
                sl.sendParticles(ParticleTypes.CRIT, grabAnchor.x, grabAnchor.y + 0.38, grabAnchor.z, 14, 0.38, 0.22, 0.38, 0.12);
            }
        }
    }

    private void tickGrabExecute() {
        LivingEntity victim = resolveGrabVictim();
        if (victim != null && actionTick < 60) {
            holdVictimAtAnchor(victim, grabAnchor, true);
        }

        // Stomp 1 (tick 15 impact, tick 18 visceral twist-grind): Crimson Blood/Wither crush
        if (actionTick == 15) {
            lich.playSound(SoundEvents.ANVIL_LAND, 1.10F, 0.56F);
            lich.playSound(SoundEvents.WARDEN_ATTACK_IMPACT, 1.05F, 0.74F);
            playHorrorSound(WonderlandSounds.WET_SQUELCH, SoundEvents.SLIME_SQUISH, 1.30F, 0.86F);
            spawnStompVfx(1);
            if (victim != null) {
                applyGrabPulseDamage(victim, false, 3.2F);
                applyGrabDebuffs(victim, 1);
            }
        } else if (actionTick == 18 && victim != null) {
            playHorrorSound(WonderlandSounds.FLESH_TUG, SoundEvents.SLIME_SQUISH_SMALL, 1.15F, 0.82F);
            if (lich.level() instanceof ServerLevel sl) {
                spawnBloodSpray(sl, grabAnchor.add(0, 0.50, 0), 14, 6, 0.35);
            }
            applyGrabPulseDamage(victim, true, 2.8F);
        } else if (actionTick == 20 && victim != null) {
            applyGrabPulseDamage(victim, false, 2.4F);
            applyGrabPulseDamage(victim, true, 2.2F);
        }

        // Stomp 2 (tick 23 rapid crush interrupting victim's gasp): Cyan Frost/Curse burst
        if (actionTick == 23) {
            lich.playSound(SoundEvents.ANVIL_LAND, 1.18F, 0.52F);
            lich.playSound(SoundEvents.PLAYER_HURT_FREEZE, 1.2F, 0.72F);
            lich.playSound(SoundEvents.GLASS_BREAK, 0.88F, 0.65F);
            playHorrorSound(WonderlandSounds.WET_SQUELCH, SoundEvents.SLIME_SQUISH, 1.35F, 0.78F);
            spawnStompVfx(2);
            if (victim != null) {
                applyGrabPulseDamage(victim, false, 3.6F);
                applyGrabDebuffs(victim, 2);
            }
        } else if (actionTick == 25 && victim != null) {
            applyGrabPulseDamage(victim, true, 3.4F);
        } else if (actionTick == 27 && victim != null) {
            applyGrabPulseDamage(victim, false, 2.8F);
            applyGrabPulseDamage(victim, true, 2.6F);
        }

        // Stomp 3 looming knee suspension cue (tick 31) -> Cataclysmic Final Verdict Crush (tick 39)!
        if (actionTick == 31) {
            lich.playSound(SoundEvents.WARDEN_TENDRIL_CLICKS, 1.05F, 0.58F);
        }
        if (actionTick == 39) {
            lich.playSound(SoundEvents.GENERIC_EXPLODE, 1.15F, 0.70F);
            lich.playSound(SoundEvents.WITHER_BREAK_BLOCK, 1.15F, 0.68F);
            playHorrorSound(WonderlandSounds.FLESH_RIP, SoundEvents.PLAYER_ATTACK_CRIT, 1.55F, 0.80F);
            playHorrorSound(WonderlandSounds.WET_SQUELCH, SoundEvents.SLIME_SQUISH, 1.40F, 0.72F);
            spawnStompVfx(3);
            if (victim != null) {
                applyGrabPulseDamage(victim, false, 4.8F);
                applyGrabDebuffs(victim, 3);
            }
        } else if (actionTick == 41 && victim != null) {
            applyGrabPulseDamage(victim, true, 4.2F);
        } else if (actionTick == 43 && victim != null) {
            applyGrabPulseDamage(victim, false, 3.4F);
        } else if (actionTick == 45 && victim != null) {
            applyGrabPulseDamage(victim, true, 4.0F);
        }

        // If victim died mid-execution, cleanly release client cinematic immediately while Lich finishes wrench-out.
        if (grabVictimUuid != null && victim == null) {
            releaseGrab(false, false);
        }

        // Two-beat viscous ribcage-catch tug (ticks 55, 58) -> Explosive rip-out & shove (tick 60)!
        if (actionTick == 55) {
            playHorrorSound(WonderlandSounds.FLESH_TUG, SoundEvents.SLIME_SQUISH, 1.35F, 0.84F);
            if (lich.level() instanceof ServerLevel sl) {
                spawnBloodSpray(sl, grabAnchor.add(0, 0.65, 0), 16, 6, 0.35);
            }
        } else if (actionTick == 58) {
            lich.playSound(SoundEvents.GRINDSTONE_USE, 0.95F, 0.55F);
            playHorrorSound(WonderlandSounds.FLESH_TUG, SoundEvents.SLIME_SQUISH, 1.40F, 0.76F);
        } else if (actionTick == 60) {
            playHorrorSound(WonderlandSounds.FLESH_RIP, SoundEvents.PLAYER_ATTACK_STRONG, 1.55F, 0.92F);
            playHorrorSound(WonderlandSounds.WET_SQUELCH, SoundEvents.SLIME_SQUISH, 1.25F, 0.88F);
            lich.playSound(SoundEvents.PLAYER_ATTACK_STRONG, 1.15F, 0.72F);
            if (lich.level() instanceof ServerLevel sl) {
                spawnBloodSpray(sl, grabAnchor.add(0, 0.75, 0), 34, 14, 0.55);
            }
            if (victim != null) {
                Vec3 pushDir = forwardVec(lich.getYRot());
                releaseGrab(false, false);
                victim.push(pushDir.x * 0.78, 0.26, pushDir.z * 0.78);
                victim.hurtMarked = true;
            }
        }
    }

    private void tickGrabRecover() {
        stopMovement();
        if (actionTick == 12) {
            lich.playSound(SoundEvents.GRINDSTONE_USE, 1.0F, 0.72F);
            playHorrorSound(WonderlandSounds.FLESH_RIP, SoundEvents.SLIME_SQUISH, 1.0F, 0.95F);
        }
    }

    private void playHorrorSound(net.minecraftforge.registries.RegistryObject<SoundEvent> custom,
                                 SoundEvent fallback, float volume, float pitch) {
        SoundEvent se = custom.isPresent() ? custom.get() : fallback;
        lich.level().playSound(null, grabAnchor.x, grabAnchor.y + 0.6, grabAnchor.z,
                se, SoundSource.HOSTILE, volume, pitch);
    }

    private void spawnBloodSpray(ServerLevel sl, Vec3 origin, int droplets, int mist, double spread) {
        if (WonderlandParticles.BLOOD_DROPLET.isPresent()) {
            sl.sendParticles(WonderlandParticles.BLOOD_DROPLET.get(),
                    origin.x, origin.y, origin.z, droplets, spread, spread * 0.65, spread, 0.16);
        }
        if (WonderlandParticles.BLOOD_MIST.isPresent()) {
            sl.sendParticles(WonderlandParticles.BLOOD_MIST.get(),
                    origin.x, origin.y - 0.15, origin.z, mist, spread * 1.15, 0.22, spread * 1.15, 0.03);
        }
    }

    private void spawnStompVfx(int stompTier) {
        if (!(lich.level() instanceof ServerLevel sl)) {
            return;
        }
        int ringCount = stompTier == 3 ? 30 : (stompTier == 2 ? 22 : 16);
        double radius = stompTier == 3 ? 2.4 : (stompTier == 2 ? 1.9 : 1.5);
        for (int i = 0; i < ringCount; i++) {
            double a = i * (Math.PI * 2.0 / ringCount);
            double px = grabAnchor.x + Math.cos(a) * radius;
            double pz = grabAnchor.z + Math.sin(a) * radius;
            sl.sendParticles(stompTier == 2 ? ParticleTypes.SNOWFLAKE : ParticleTypes.SOUL_FIRE_FLAME,
                    px, grabAnchor.y + 0.18, pz, 1, 0.08, 0.06, 0.08, 0.04);
        }
        spawnBloodSpray(sl, grabAnchor.add(0, 0.55, 0),
                18 + stompTier * 14, 8 + stompTier * 6, 0.38 + stompTier * 0.12);
        sl.sendParticles(ParticleTypes.WITCH, grabAnchor.x, grabAnchor.y + 0.6, grabAnchor.z,
                8 + stompTier * 5, 0.55, 0.45, 0.55, 0.09);
        if (stompTier == 3) {
            NagaBloodStain.spawn(sl, grabAnchor);
            sl.sendParticles(ParticleTypes.EXPLOSION, grabAnchor.x, grabAnchor.y + 0.5, grabAnchor.z, 1, 0, 0, 0, 0);
            sl.sendParticles(ParticleTypes.END_ROD, grabAnchor.x, grabAnchor.y + 0.8, grabAnchor.z, 16, 0.6, 0.5, 0.6, 0.14);
        }
    }

    private void applyGrabPulseDamage(LivingEntity victim, boolean magic, float rawAmount) {
        if (!victim.isAlive()) {
            return;
        }
        victim.invulnerableTime = 0;
        float dmg = applyBrandAmplifier(victim, rawAmount);
        DamageSource src = magic
                ? lich.damageSources().indirectMagic(lich, lich)
                : lich.damageSources().mobAttack(lich);
        victim.hurt(src, dmg);
        if (victim instanceof ServerPlayer player && player.isDeadOrDying()) {
            CompanionSync.rememberLichGrabFailure(player);
        }
        victim.setDeltaMovement(Vec3.ZERO);
        victim.hurtMarked = true;
    }

    /** Applies the Lich's escalating curse & necrotic debuff arsenal across the 3 boot stomps. */
    private void applyGrabDebuffs(LivingEntity victim, int stompTier) {
        if (!victim.isAlive()) {
            return;
        }
        applyNecroticBrand(victim);
        if (stompTier == 1) {
            victim.addEffect(new MobEffectInstance(MobEffects.WITHER, 140, 0));
            victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 160, 1));
            victim.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 160, 0));
            victim.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 160, 1));
        } else if (stompTier == 2) {
            victim.addEffect(new MobEffectInstance(MobEffects.POISON, 140, 0));
            victim.addEffect(new MobEffectInstance(MobEffects.HUNGER, 180, 1));
            victim.addEffect(new MobEffectInstance(MobEffects.UNLUCK, 200, 0));
            // Keep ticksFrozen below vanilla's opaque blue powder-snow vignette threshold so blood & Lich stay crisp!
            victim.setTicksFrozen(Math.max(victim.getTicksFrozen(), 42));
        } else {
            victim.addEffect(new MobEffectInstance(MobEffects.WITHER, 160, 1));
            victim.addEffect(new MobEffectInstance(MobEffects.POISON, 140, 0));
            victim.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 180, 1));
            victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 180, 1));
            victim.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 180, 1));
            victim.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 90, 0));
            victim.addEffect(new MobEffectInstance(MobEffects.HUNGER, 200, 1));
            victim.addEffect(new MobEffectInstance(MobEffects.UNLUCK, 240, 1));
            victim.setTicksFrozen(Math.max(victim.getTicksFrozen(), 58));
        }
    }

    /**
     * Implicit Spacebar-mash escape handler (no UI/prompt by design).
     * Validated strictly server-side with rate limiting so frantic mashing breaks free cleanly.
     */
    public void onGrabStruggle(ServerPlayer player) {
        if (lich.level().isClientSide || !lich.isAlive() || grabVictimUuid == null) {
            return;
        }
        if (!player.getUUID().equals(grabVictimUuid) || !action.isGrabAction() || action == LichAction.GRAB_RECOVER) {
            return;
        }
        long now = lich.level().getGameTime();
        if (!canAcceptStruggleTick(now, lastGrabStruggleTick)) {
            return;
        }
        lastGrabStruggleTick = now;
        grabStruggleCount++;

        player.level().playSound(null, player.blockPosition(), SoundEvents.ARMOR_EQUIP_NETHERITE,
                player.getSoundSource(), 0.55F, 0.90F + Math.min(0.45F, grabStruggleCount * 0.045F));
        if (lich.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.CRIT, player.getX(), player.getY() + 0.9, player.getZ(), 3, 0.3, 0.2, 0.3, 0.06);
        }

        if (grabStruggleCount >= struggleThresholdFor(action)) {
            boolean bladeAlreadyPlanted = (action == LichAction.GRAB_PLANT && actionTick >= 22)
                    || (action == LichAction.GRAB_EXECUTE && actionTick < 56);

            // Reward successful struggle with brief escape i-frames + crisp knock-free burst!
            player.invulnerableTime = Math.max(player.invulnerableTime, 24);
            player.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
            Vec3 away = player.position().subtract(lich.position());
            Vec3 flat = new Vec3(away.x, 0, away.z);
            Vec3 dir = flat.lengthSqr() > 1.0E-4 ? flat.normalize() : forwardVec(lich.getYRot());
            releaseGrab(true, false);
            player.push(dir.x * 0.85, 0.28, dir.z * 0.85);
            player.hurtMarked = true;

            player.level().playSound(null, player.blockPosition(), SoundEvents.SHIELD_BLOCK,
                    player.getSoundSource(), 1.15F, 1.35F);
            player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_ATTACK_KNOCKBACK,
                    player.getSoundSource(), 1.0F, 1.15F);
            if (lich.level() instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 1.0, player.getZ(), 16, 0.45, 0.4, 0.45, 0.12);
                sl.sendParticles(ParticleTypes.CRIT, player.getX(), player.getY() + 1.0, player.getZ(), 14, 0.4, 0.4, 0.4, 0.14);
            }

            if (bladeAlreadyPlanted) {
                startAction(LichAction.GRAB_RECOVER);
            } else {
                this.action = LichAction.IDLE;
                this.actionTick = 0;
                this.sequence++;
                this.decisionCooldown = 28;
                this.dirtySync = true;
            }
        }
    }

    public void releaseGrabOnInterrupt(boolean escaped) {
        if (grabVictimUuid != null) {
            releaseGrab(escaped, true);
        }
    }

    private void releaseGrab(boolean escaped, boolean fromInterrupt) {
        UUID victimId = this.grabVictimUuid;
        this.grabVictimUuid = null;
        this.grabHeavyStaggeredUuid = null;
        this.grabSlamConnected = false;
        this.grabBlinkTicks = 0;
        this.grabWalkTicks = 0;
        this.grabStruggleCount = 0;
        if (victimId == null) {
            return;
        }
        grantGrabImmunity(victimId);
        if (lich.level() instanceof ServerLevel sl) {
            Entity e = sl.getEntity(victimId);
            if (e instanceof ServerPlayer sp) {
                if (!escaped && !fromInterrupt && (sp.isDeadOrDying()
                        || action == LichAction.GRAB_EXECUTE && actionTick >= 60)) {
                    CompanionSync.rememberLichGrabFailure(sp);
                }
                LichNetwork.sendGrabCinematic(sp, lich, LichNetwork.GrabStage.RELEASE, 0, grabHeavy, escaped);
                if (fromInterrupt) {
                    sp.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
                }
            }
        }
    }

    private @Nullable LivingEntity resolveGrabVictim() {
        if (grabVictimUuid == null || !(lich.level() instanceof ServerLevel sl)) {
            return null;
        }
        Entity e = sl.getEntity(grabVictimUuid);
        if (!(e instanceof LivingEntity living) || !validTarget(living)) {
            return null;
        }
        if (living.distanceToSqr(lich) > 18.0 * 18.0 || !visible(living) || !safeAnchor(living, grabAnchor)) {
            return null;
        }
        return living;
    }

    private boolean safeAnchor(LivingEntity victim, Vec3 anchor) {
        Vec3 delta = anchor.subtract(victim.position());
        AABB box = victim.getBoundingBox().move(delta);
        if (Math.abs(delta.y) > 1.25 || !lich.level().noCollision(victim, box)
                || lich.level().noCollision(victim, box.move(0, -0.15, 0))) return false;
        return hasLineOfSight(victim.getBoundingBox().getCenter(), box.getCenter())
                && hasLineOfSight(lich.position().add(0, 1.45, 0), box.getCenter());
    }

    private void holdVictimAtAnchor(LivingEntity victim, Vec3 anchor, boolean faceLich) {
        victim.setDeltaMovement(Vec3.ZERO);
        victim.fallDistance = 0.0F;
        victim.hurtMarked = true;
        if (victim instanceof Mob mob) {
            mob.getNavigation().stop();
            mob.setPos(anchor.x, anchor.y, anchor.z);
            if (faceLich) {
                double dx = lich.getX() - mob.getX();
                double dz = lich.getZ() - mob.getZ();
                float yaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
                mob.setYRot(yaw);
                mob.yBodyRot = yaw;
                mob.yHeadRot = yaw;
            }
            mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 12, 6, false, false));
        } else if (victim instanceof ServerPlayer sp) {
            sp.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 12, 6, false, false));
            if (sp.position().distanceToSqr(anchor) > 0.35 * 0.35) {
                sp.connection.teleport(anchor.x, anchor.y, anchor.z, sp.getYRot(), sp.getXRot());
            }
        }
    }

    private void notifyGrabStage(LivingEntity victim, LichNetwork.GrabStage stage, int stageTick, boolean escaped) {
        if (victim instanceof ServerPlayer sp) {
            LichNetwork.sendGrabCinematic(sp, lich, stage, stageTick, grabHeavy, escaped);
        }
    }

    private void facePosition(Vec3 pos, float maxTurnDeg) {
        double dx = pos.x - lich.getX();
        double dz = pos.z - lich.getZ();
        float desired = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
        float next = lich.getYRot() + Mth.clamp(Mth.wrapDegrees(desired - lich.getYRot()), -maxTurnDeg, maxTurnDeg);
        lich.setYRot(next);
        lich.yBodyRot = next;
        lich.yHeadRot = next;
    }

    private static Vec3 forwardVec(float yawDeg) {
        double rad = Math.toRadians(yawDeg);
        return new Vec3(-Math.sin(rad), 0.0, Math.cos(rad));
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
        double length = beamLength();
        for (double d = 1.5; d <= length; d += 1.25) {
            Vec3 p = origin.add(fwd.scale(d));
            sl.sendParticles(ParticleTypes.END_ROD, p.x, p.y, p.z, 3, 0.35, 0.35, 0.35, 0.04);
            sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, p.x, p.y - 0.3, p.z, 2, 0.4, 0.2, 0.4, 0.03);
        }
        AABB box = lich.getBoundingBox().inflate(16.5, 3.5, 16.5);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box, this::validTarget)) {
            if (isInsideBeam(origin, beamYaw, length, 1.65, 2.8, e.getBoundingBox().getCenter()) && visible(e)) {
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
            if (!isInFrontCone(target, arcDeg) || !visible(target)) {
                continue;
            }
            struckThisWindow.add(target.getUUID());

            DamageSource source = lich.damageSources().mobAttack(lich);
            boolean main = target.getUUID().equals(intendedTarget);
            boolean guarding = target instanceof Player && target.isDamageSourceBlocked(source);
            if (guarding && !shieldBreaker) {
                Player player = (Player) target;
                player.level().playSound(null, player.blockPosition(), SoundEvents.SHIELD_BLOCK,
                        player.getSoundSource(), 1.1F, 1.25F);
                if (!isClone() && player.getTicksUsingItem() <= 9) {
                    consecutiveBlocks = 0;
                    shatterShield(1, player, false);
                    if (action != LichAction.STAGGER) {
                        startAction(LichAction.PARRY_RECOIL);
                        lich.playSound(SoundEvents.ANVIL_LAND, 0.65F, 1.6F);
                    }
                    return;
                }
                if (main) {
                    contact = Contact.BLOCK;
                    long now = sl.getGameTime();
                    consecutiveBlocks = player.getUUID().equals(guardTarget) && now < guardMemoryUntil
                            ? Math.min(2, consecutiveBlocks + 1) : 1;
                    guardTarget = player.getUUID();
                    guardMemoryUntil = now + 240;
                }
                continue;
            }

            float dmg = applyBrandAmplifier(target, (float) (attackBase * damageMultiplier));
            if (shieldBreaker && guarding && target instanceof Player player) {
                player.disableShield(true);
                player.playSound(SoundEvents.SHIELD_BREAK, 1.1F, 0.9F);
                dmg *= 0.45F;
            }
            if (target.hurt(source, dmg)) {
                if (main) {
                    contact = Contact.HIT;
                    consecutiveBlocks = 0;
                }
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
            if (lich.distanceTo(target) > radius || !visible(target)) {
                continue;
            }
            struckThisWindow.add(target.getUUID());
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
        Vec3 origin = lich.position().add(0, 0.25, 0);
        length = clearLength(origin, fwd, length);
        for (double d = 1.6; d <= length; d += 1.15) {
            Vec3 p = origin.add(fwd.scale(d));
            sl.sendParticles(phase >= 2 ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.WITCH,
                    p.x, p.y, p.z, 5, 0.25, 0.25, 0.25, 0.06);
        }
        AABB box = lich.getBoundingBox().inflate(length + 1.0, 2.5, length + 1.0);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box, this::validTarget)) {
            if (struckThisWindow.contains(e.getUUID())) {
                continue;
            }
            if (isInsideBeam(origin, yawDeg, length, 0.95, 2.2, e.position().add(0, 0.5, 0))
                    && hasLineOfSight(origin, e.position().add(0, 0.5, 0))) {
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
        if (action == LichAction.EXCALIBUR_BEAM && actionTick < action.activeStartTick) {
            shatterShield(lich.getShieldStrength(), deflector, true);
            lich.hurtFromDeflectedResonance(deflector, 38.0F);
            triggerStagger();
            return;
        }

        // Standard shield shatter + resonance burst + cast interrupt!
        if (lich.getShieldStrength() > 0) {
            shatterShield(1, deflector, true);
        }
        lich.hurtFromDeflectedResonance(deflector, 24.0F);
        if (action == LichAction.STAGGER || !lich.isAlive()) return;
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

        // Rescue hits build extra poise when an ally intervenes during a grab.
        if (lich.getShieldStrength() <= 0 && action != LichAction.STAGGER && action != LichAction.PHASE_TRANSITION) {
            boolean allyRescue = action.isGrabAction() && grabVictimUuid != null
                    && source.getEntity() != null && !grabVictimUuid.equals(source.getEntity().getUUID());
            poiseDamage += actualDamage * (allyRescue ? 2.15F : 1.15F);
            if (allyRescue) {
                lich.playSound(SoundEvents.SHIELD_BLOCK, 0.85F, 1.35F);
            }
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
        if (!lich.isAlive() || action == LichAction.STAGGER) return;
        releaseGrabOnInterrupt(false);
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

    private Vec3 findExactFloorNear(double x, double baseY, double z) {
        Level level = lich.level();
        int bx = Mth.floor(x);
        int bz = Mth.floor(z);
        int startY = Mth.floor(baseY) + 3;
        for (int y = startY; y >= startY - 7; y--) {
            BlockPos ground = new BlockPos(bx, y - 1, bz);
            BlockPos feet = new BlockPos(bx, y, bz);
            if (level.getBlockState(ground).isSolidRender(level, ground)
                    && level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()) {
                return new Vec3(x, y, z);
            }
        }
        return new Vec3(x, baseY, z);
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

    private boolean visible(LivingEntity target) {
        return hasLineOfSight(lich.position().add(0, 1.45, 0), target.getBoundingBox().getCenter());
    }

    public double beamLength() {
        return clearLength(lich.position().add(0, 1.45, 0), forwardVec(beamYaw), 16.5);
    }

    private double clearLength(Vec3 from, Vec3 direction, double length) {
        Vec3 end = from.add(direction.scale(length));
        return from.distanceTo(lich.level().clip(new ClipContext(from, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, lich)).getLocation());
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

    // =========================================================================
    // Pre-combat Painter Studio & Post-Death Painting Reveal
    // =========================================================================

    private void tickStudioIntro() {
        actionTick++;
        stopMovement();
        lich.setTarget(null);

        if (!(lich.level() instanceof ServerLevel server)) {
            return;
        }

        switch (action) {
            case DORMANT_PAINTER -> {
                lich.setYRot(studioFacingYaw);
                lich.yBodyRot = studioFacingYaw;
                lich.yHeadRot = studioFacingYaw;
                Player closestTrigger = findStudioTriggerPlayer(server);
                if (closestTrigger != null) {
                    beginStudioAwaken(closestTrigger);
                }
            }
            case AWAKEN_GLANCE -> {
                lich.setYRot(studioFacingYaw);
                lich.yBodyRot = studioFacingYaw;
                lich.yHeadRot = studioFacingYaw;
                if (actionTick >= action.durationTicks) {
                    startAction(LichAction.AWAKEN_BLACKOUT);
                    studioBlackoutFlipped = false;
                    extinguishStudioLights(server);
                    LichNetwork.sendBlackout(lich, LichAction.AWAKEN_BLACKOUT.durationTicks + 4);
                }
            }
            case AWAKEN_BLACKOUT -> {
                if (actionTick >= 10 && !studioBlackoutFlipped) {
                    studioBlackoutFlipped = true;
                    flipStudioPropsAndReposition(server);
                }
                if (actionTick >= action.durationTicks) {
                    reigniteStudioLights(server);
                    startAction(LichAction.AWAKEN_DRAW_SWORD);
                    lich.playSound(SoundEvents.GRINDSTONE_USE, 1.4F, 0.58F);
                    lich.playSound(SoundEvents.RESPAWN_ANCHOR_CHARGE, 1.1F, 0.65F);
                }
            }
            case AWAKEN_DRAW_SWORD -> {
                LivingEntity trigger = resolveStudioTrigger(server);
                if (trigger != null && validTarget(trigger)) {
                    faceTarget(trigger, 14.0F);
                }
                if (actionTick >= action.durationTicks) {
                    finishAction();
                    if (trigger != null && validTarget(trigger)) {
                        lich.setTarget(trigger);
                    }
                    decisionCooldown = 12;
                }
            }
            default -> finishAction();
        }
    }

    @Nullable
    private Player findStudioTriggerPlayer(ServerLevel server) {
        Player best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (Player p : server.getEntitiesOfClass(Player.class, lich.getBoundingBox().inflate(12.0, 5.0, 12.0))) {
            if (!p.isAlive() || p.isSpectator() || p.isCreative()) {
                continue;
            }
            double triggerRadius = LichCognitivePerception.studioTriggerRadius(SenTier.ofPlayer(p));
            double dSq = lich.distanceToSqr(p);
            if (dSq > triggerRadius * triggerRadius) {
                continue;
            }
            // Respect tower progression silently (don't spam hints while just standing near him).
            if (studioAnchorPos != null && !LichSealBlock.hasTowerProgress(server, p)) {
                continue;
            }
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                best = p;
            }
        }
        return best;
    }

    @Nullable
    private LivingEntity resolveStudioTrigger(ServerLevel server) {
        if (studioTriggerPlayer != null && server.getEntity(studioTriggerPlayer) instanceof LivingEntity le && validTarget(le)) {
            return le;
        }
        return server.getNearestPlayer(lich, 24.0);
    }

    @Nullable
    private LichStudioAnchorBlockEntity resolveStudioAnchor(ServerLevel server) {
        if (studioAnchorPos != null && server.hasChunkAt(studioAnchorPos)
                && server.getBlockEntity(studioAnchorPos) instanceof LichStudioAnchorBlockEntity be
                && be.owns(lich)) {
            return be;
        }
        return null;
    }

    private void extinguishStudioLights(ServerLevel server) {
        LichStudioAnchorBlockEntity anchor = resolveStudioAnchor(server);
        if (anchor != null) {
            anchor.extinguishCourtLights(server);
            return;
        }
        BlockPos origin = lich.blockPosition();
        for (BlockPos p : BlockPos.betweenClosed(origin.offset(-14, -2, -14), origin.offset(14, 14, 14))) {
            if (!server.hasChunkAt(p)) continue;
            BlockState s = server.getBlockState(p);
            if (s.getBlock() instanceof CandleBlock && s.hasProperty(CandleBlock.LIT) && s.getValue(CandleBlock.LIT)) {
                server.setBlock(p, s.setValue(CandleBlock.LIT, false), Block.UPDATE_ALL);
            } else if (s.getBlock() instanceof LichChandelierBlock && s.getValue(LichChandelierBlock.LIT)) {
                server.setBlock(p, s.setValue(LichChandelierBlock.LIT, false), Block.UPDATE_ALL);
            }
        }
        server.playSound(null, origin, SoundEvents.CANDLE_EXTINGUISH, SoundSource.BLOCKS, 2.0F, 0.65F);
    }

    private void flipStudioPropsAndReposition(ServerLevel server) {
        Vec3 drawPoint = null;
        LichStudioAnchorBlockEntity anchor = resolveStudioAnchor(server);
        if (anchor != null) {
            drawPoint = anchor.flipStudioPropsToCombat(server);
            if (anchor.easelPos() != null) {
                this.studioEaselPos = anchor.easelPos();
            }
        } else if (studioEaselPos != null && server.hasChunkAt(studioEaselPos)) {
            BlockState es = server.getBlockState(studioEaselPos);
            if (es.getBlock() instanceof LichStudioEaselBlock) {
                server.setBlock(studioEaselPos, es.setValue(LichStudioEaselBlock.STAGE, LichStudioEaselBlock.Stage.TOPPLED), Block.UPDATE_ALL);
            }
        }
        if (drawPoint != null) {
            Vec3 safe = findFloorNear(drawPoint.x, drawPoint.y, drawPoint.z);
            lich.teleportTo(safe.x, safe.y, safe.z);
        }
        LivingEntity trigger = resolveStudioTrigger(server);
        if (trigger != null) {
            float yaw = yawToward(trigger);
            lich.setYRot(yaw);
            lich.yBodyRot = yaw;
            lich.yHeadRot = yaw;
        }
        dirtySync = true;
    }

    private void reigniteStudioLights(ServerLevel server) {
        LichStudioAnchorBlockEntity anchor = resolveStudioAnchor(server);
        if (anchor != null) {
            anchor.reigniteCourtLights(server);
            return;
        }
        BlockPos origin = lich.blockPosition();
        for (BlockPos p : BlockPos.betweenClosed(origin.offset(-14, -2, -14), origin.offset(14, 14, 14))) {
            if (!server.hasChunkAt(p)) continue;
            BlockState s = server.getBlockState(p);
            if (s.getBlock() instanceof CandleBlock && s.hasProperty(CandleBlock.LIT) && !s.getValue(CandleBlock.LIT)) {
                server.setBlock(p, s.setValue(CandleBlock.LIT, true), Block.UPDATE_ALL);
            } else if (s.getBlock() instanceof LichChandelierBlock && !s.getValue(LichChandelierBlock.LIT)) {
                server.setBlock(p, s.setValue(LichChandelierBlock.LIT, true), Block.UPDATE_ALL);
            }
        }
        server.playSound(null, origin, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1.0F, 0.72F);
    }

    /** Enter once at death, or recover after loading a dying entity. No separate AI timer. */
    void syncDeath() {
        if (action != LichAction.DEATH) {
            startAction(LichAction.DEATH);
            ensureDeathEaselPresent();
        }
        actionTick = lich.deathTime;
        if (!deathPaintingRevealed && actionTick >= DEATH_PAINTING_REVEAL_TICK) {
            revealDeathPainting();
        }
        flushSyncIfNeeded();
    }

    /** Ensures a toppled easel exists on death even if this Lich was summoned outside a Lich Tower. */
    private void ensureDeathEaselPresent() {
        if (studioAnchorPos != null || !(lich.level() instanceof ServerLevel server)) {
            return;
        }
        if (studioEaselPos != null && server.hasChunkAt(studioEaselPos)
                && server.getBlockState(studioEaselPos).getBlock() instanceof LichStudioEaselBlock) {
            return;
        }
        Vec3 side = findFloorNear(lich.getX() + 1.8, lich.getY(), lich.getZ() + 0.6);
        BlockPos candidate = BlockPos.containing(side.x, side.y, side.z);
        if (server.hasChunkAt(candidate) && server.getBlockState(candidate).canBeReplaced()) {
            Direction facing = Direction.fromYRot(lich.getYRot()).getOpposite();
            server.setBlock(candidate, LichTowerBlocks.LICH_STUDIO_EASEL.get().defaultBlockState()
                    .setValue(LichStudioEaselBlock.FACING, facing)
                    .setValue(LichStudioEaselBlock.STAGE, LichStudioEaselBlock.Stage.TOPPLED), Block.UPDATE_ALL);
            this.studioEaselPos = candidate.immutable();
            this.dirtySync = true;
        }
    }

    /** Safety net: if a dying Lich is removed before tick 80, ensure the revealed painting still stands. */
    public void ensurePaintingRevealedOnRemoval() {
        if (!deathPaintingRevealed) {
            ensureDeathEaselPresent();
            revealDeathPainting();
        }
    }

    /** Reveal the Alice-on-Naga canvas after the Lich has faded. */
    private void revealDeathPainting() {
        deathPaintingRevealed = true;
        if (!(lich.level() instanceof ServerLevel server)) {
            return;
        }
        if (studioAnchorPos != null) {
            LichStudioAnchorBlockEntity.finishEncounter(server, studioAnchorPos, lich, true);
            return;
        }
        if (studioEaselPos != null && server.hasChunkAt(studioEaselPos)) {
            BlockState es = server.getBlockState(studioEaselPos);
            Direction face = es.getBlock() instanceof LichStudioEaselBlock
                    ? es.getValue(LichStudioEaselBlock.FACING)
                    : Direction.EAST;
            Player nearest = server.getNearestPlayer(studioEaselPos.getX() + 0.5, studioEaselPos.getY() + 0.5, studioEaselPos.getZ() + 0.5, 24.0, false);
            if (nearest != null) {
                double dx = nearest.getX() - (studioEaselPos.getX() + 0.5);
                double dz = nearest.getZ() - (studioEaselPos.getZ() + 0.5);
                face = Math.abs(dx) >= Math.abs(dz)
                        ? (dx >= 0 ? Direction.EAST : Direction.WEST)
                        : (dz >= 0 ? Direction.SOUTH : Direction.NORTH);
            }
            server.setBlock(studioEaselPos, LichTowerBlocks.LICH_STUDIO_EASEL.get().defaultBlockState()
                    .setValue(LichStudioEaselBlock.FACING, face)
                    .setValue(LichStudioEaselBlock.STAGE, LichStudioEaselBlock.Stage.REVEALED), Block.UPDATE_ALL);
            server.sendParticles(ParticleTypes.END_ROD,
                    studioEaselPos.getX() + 0.5, studioEaselPos.getY() + 1.1, studioEaselPos.getZ() + 0.5,
                    18, 0.35, 0.45, 0.35, 0.02);
        }
    }

    private void flushSyncIfNeeded() {
        if (dirtySync) {
            dirtySync = false;
            LichNetwork.sync(lich);
        }
    }
}
