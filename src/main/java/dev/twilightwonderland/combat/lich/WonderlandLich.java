package dev.twilightwonderland.combat.lich;

import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.worldgen.LichSealBlock;
import dev.twilightwonderland.worldgen.LichStudioAnchorBlockEntity;
import dev.twilightwonderland.worldgen.LichTower;
import net.minecraft.advancements.Advancement;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;
import twilightforest.entity.boss.Lich;
import twilightforest.init.TFEntities;
import twilightforest.init.TFSounds;

import java.util.UUID;

/**
 * Wonderland's standalone reworked Lich boss ({@code twilight_wonderland:wonderland_lich}).
 *
 * <p>Extends {@link Lich} so Twilight Forest's Lich Tower conquest, boss chest, trophy &amp; scepter
 * loot, and home-point boundaries remain 100% compatible while leaving upstream
 * {@code twilightforest:lich} completely untouched in the original Twilight Forest.
 */
public class WonderlandLich extends Lich implements GeoEntity {
    private static final ResourceLocation TF_PROGRESS_LICH = new ResourceLocation("twilightforest", "progress_lich");
    private static final int TICKS_BEFORE_HEALING = 600;
    private static final UUID LOST_MEMORY = UUID.fromString("9acb3b64-6ec0-4c29-aa52-36a961bcaf0e");

    private LichCombat combat;
    private AnimatableInstanceCache animatableCache;
    private int ticksWithoutTarget;
    private boolean applyingResonanceDamage;
    private int severedLinks;
    private boolean checkedTower;
    private boolean towerBoss;

    public WonderlandLich(EntityType<? extends WonderlandLich> type, Level level) {
        super(type, level);
        this.setMaxUpStep(1.25F);
    }

    public static AttributeSupplier.Builder registerWonderlandAttributes() {
        return Lich.registerAttributes()
                .add(Attributes.MAX_HEALTH, LichCombat.MAX_HEALTH)
                .add(Attributes.ATTACK_DAMAGE, LichCombat.BASE_ATTACK_DAMAGE)
                .add(Attributes.ARMOR, LichCombat.BASE_ARMOR)
                .add(Attributes.ARMOR_TOUGHNESS, LichCombat.BASE_ARMOR_TOUGHNESS)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.34D)
                .add(Attributes.FOLLOW_RANGE, 48.0D);
    }

    public LichCombat twilightWonderland$combat() {
        if (this.combat == null) {
            this.combat = new LichCombat(this);
        }
        return this.combat;
    }

    public void twilightWonderland$creditPlayer(ServerPlayer player) {
        var hurtBy = internal().twilightWonderland$lichHurtBy();
        if (!hurtBy.contains(player)) {
            hurtBy.add(player);
        }
    }

    public void twilightWonderland$enterStudioPainter(BlockPos anchor, @Nullable BlockPos easel,
                                                      @Nullable BlockPos sword, float facingYaw) {
        twilightWonderland$combat().enterStudioPainter(anchor, easel, sword, facingYaw);
        ServerBossEvent bar = internal().twilightWonderland$lichBossInfo();
        if (bar != null) {
            bar.setVisible(false);
        }
    }

    private LichInternalAccess internal() {
        return (LichInternalAccess) this;
    }

    @Override
    public ResourceLocation getDefaultLootTable() {
        return TFEntities.LICH.get().getDefaultLootTable();
    }

    @Override
    protected float getStandingEyeHeight(Pose pose, EntityDimensions dimensions) {
        return 3.15F;
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(1, new LichCombatGoal(this));
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this) {
            @Override
            public boolean canUse() {
                return !twilightWonderland$combat().isStudioIntro() && super.canUse();
            }
        });
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true) {
            @Override
            public boolean canUse() {
                return !twilightWonderland$combat().isStudioIntro() && super.canUse();
            }
        });
    }

    @Nullable
    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor accessor, DifficultyInstance difficulty,
                                        MobSpawnType type, @Nullable SpawnGroupData data, @Nullable CompoundTag tag) {
        SpawnGroupData result = super.finalizeSpawn(accessor, difficulty, type, data, tag);
        if (!isShadowClone()) {
            setShieldStrength(LichCombat.INITIAL_SHIELDS);
            setMinionsToSummon(0);
            setHealth(getMaxHealth());
        }
        return result;
    }

    /** Called by {@link dev.twilightwonderland.mixin.LichMixin} instead of vanilla TF Lich's AI step. */
    public void tickWonderlandServerAi() {
        if (!isShadowClone() && severedLinks != LichSealBlock.ALL && (!checkedTower || tickCount % 20 == 0)) {
            refreshTowerLinks();
        }
        LichCombat c = twilightWonderland$combat();
        c.tickServer();
        if (isShadowClone()) {
            return;
        }

        if (getTarget() != null) {
            ticksWithoutTarget = 0;
        } else {
            ticksWithoutTarget++;
            if (ticksWithoutTarget > TICKS_BEFORE_HEALING && ticksWithoutTarget % 20 == 0 && getHealth() < getMaxHealth()) {
                heal(2.0F);
            }
        }
        updateBossBar(c);
    }

    private void refreshTowerLinks() {
        if (!checkedTower) {
            checkedTower = true;
            towerBoss = level() instanceof ServerLevel server && WonderlandLevels.isWonderland(server)
                    && isRestrictionPointValid(server.dimension())
                    && server.structureManager().getStructureWithPieceAt(getRestrictionPoint().pos(), LichTower.KEY).isValid();
        }
        if (!towerBoss || !(level() instanceof ServerLevel server) || getRestrictionPoint() == null) return;
        var home = getRestrictionPoint().pos();
        if (!server.hasChunkAt(home)) return;
        int added = LichSealBlock.severedAt(server, home) & ~severedLinks;
        if ((added & LichSealBlock.MEMORY) != 0) {
            var health = getAttribute(Attributes.MAX_HEALTH);
            if (health != null && health.getModifier(LOST_MEMORY) == null) {
                float fraction = getHealth() / getMaxHealth();
                health.addPermanentModifier(new AttributeModifier(LOST_MEMORY, "Severed memory", -0.2,
                        AttributeModifier.Operation.MULTIPLY_TOTAL));
                setHealth(getMaxHealth() * fraction);
            }
        }
        if ((added & LichSealBlock.WARD) != 0) {
            setShieldStrength(Math.max(0, getShieldStrength() - (getPhase() == 3 ? 1 : 2)));
        }
        severedLinks |= added;
    }

    boolean wardSevered() {
        return (severedLinks & LichSealBlock.WARD) != 0;
    }

    float siphonHealing(float amount) {
        return (severedLinks & LichSealBlock.DRAIN) != 0 ? amount * 0.25F : amount;
    }

    private void updateBossBar(LichCombat c) {
        ServerBossEvent bar = internal().twilightWonderland$lichBossInfo();
        if (bar == null) {
            return;
        }
        // The bar belongs to combat, from the sword draw until the lethal hit.
        boolean showBar = isAlive() && (!c.isStudioIntro() || c.action() == LichAction.AWAKEN_DRAW_SWORD);
        bar.setVisible(showBar);
        if (!showBar) {
            return;
        }
        bar.setProgress(Math.max(0.0F, Math.min(1.0F, getHealth() / Math.max(1.0F, getMaxHealth()))));
        switch (c.phase()) {
            case 1 -> {
                bar.setColor(BossEvent.BossBarColor.YELLOW);
                bar.setOverlay(BossEvent.BossBarOverlay.NOTCHED_6);
                bar.setName(Component.translatable("boss.twilight_wonderland.lich_phase1", getShieldStrength()));
            }
            case 2 -> {
                bar.setColor(BossEvent.BossBarColor.PURPLE);
                bar.setOverlay(BossEvent.BossBarOverlay.PROGRESS);
                bar.setName(Component.translatable("boss.twilight_wonderland.lich_phase2"));
            }
            default -> {
                bar.setColor(BossEvent.BossBarColor.RED);
                bar.setOverlay(BossEvent.BossBarOverlay.PROGRESS);
                bar.setName(Component.translatable("boss.twilight_wonderland.lich_phase3"));
            }
        }
    }

    @Override
    public int getPhase() {
        return twilightWonderland$combat().phase();
    }

    @Override
    public boolean doHurtTarget(Entity target) {
        return false;
    }

    @Override
    public void teleportToSightOfEntity(@Nullable Entity target) {
        // TF's hurt() also calls this at random. Only keep its suffocation rescue;
        // deliberate blinks belong to the encounter, never to a successful punish.
        if (isInWall()) {
            super.teleportToSightOfEntity(target);
        }
    }

    /** Direct resonance burst applied by deflected orbs or ritual backfire. */
    public void hurtFromDeflectedResonance(@Nullable Entity attacker, float amount) {
        // A ritual backfire occurs inside the interrupting hit. Keep both the reward and
        // the existing melee cooldown; neither should consume the other.
        int cooldown = invulnerableTime;
        float previousDamage = lastHurt;
        this.applyingResonanceDamage = true;
        try {
            invulnerableTime = 0;
            DamageSource src = attacker != null
                    ? damageSources().indirectMagic(attacker, attacker)
                    : damageSources().magic();
            hurt(src, amount);
        } finally {
            invulnerableTime = cooldown;
            lastHurt = previousDamage;
            this.applyingResonanceDamage = false;
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide) {
            return false;
        }
        if (source.getEntity() instanceof Lich) {
            return false;
        }

        // Shadow clones dissolve cleanly on 1 hit and reward the observant player with a brief speed/haste edge.
        if (isShadowClone()) {
            if (!source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
                if (source.getEntity() instanceof Player player) {
                    player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 60, 0));
                    player.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 60, 0));
                }
                playSound(TFSounds.LICH_CLONE_HURT.get(), 1.0F, 1.4F);
                twilightWonderland$combat().clearShadowClones();
                discard();
                return true;
            }
            return super.hurt(source, amount);
        }

        LichCombat c = twilightWonderland$combat();
        boolean bypass = source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);

        // Attacking the dormant Painter triggers the blackout transformation cleanly without free damage.
        if (!bypass && c.isStudioIntro()) {
            if (c.action() == LichAction.DORMANT_PAINTER) {
                if (source.getEntity() instanceof Player p && level() instanceof ServerLevel sl
                        && c.studioAnchorPos() != null && !LichSealBlock.canInteractWithTower(sl, p)) {
                    return false;
                }
                c.beginStudioAwaken(source.getEntity() instanceof LivingEntity le ? le : null);
            }
            return false;
        }

        if (source.getEntity() instanceof ServerPlayer sp) {
            twilightWonderland$creditPlayer(sp);
        }

        boolean opening = source.getDirectEntity() instanceof LivingEntity attacker
                && c.exposesCoreTo(attacker);
        if (!bypass && !applyingResonanceDamage && !opening && getShieldStrength() > 0) {
            c.onShieldHit(source, amount);
            return false;
        }

        float effective = LichCombat.computeEffectiveDamage(
                amount, c.action(), bypass, applyingResonanceDamage);

        float before = getHealth();
        int savedShields = getShieldStrength();
        boolean accepted;
        if (savedShields > 0 && !bypass) {
            // Bypass the superclass shield gate for this one resonance or exposed-core hit.
            setShieldStrength(0);
            try {
                accepted = super.hurt(source, effective);
            } finally {
                if (getShieldStrength() == 0) {
                    setShieldStrength(savedShields);
                }
            }
        } else {
            accepted = super.hurt(source, effective);
        }

        if (accepted && !applyingResonanceDamage) {
            float lost = Math.max(0.0F, before - getHealth());
            c.onDamageTaken(source, lost);
        }
        return accepted;
    }

    @Override
    public void die(DamageSource cause) {
        if (!level().isClientSide && !isShadowClone()) {
            LichCombat combat = twilightWonderland$combat();
            combat.releaseGrabOnInterrupt(false);
            combat.clearShadowClones();
            combat.syncDeath();
            updateBossBar(combat);
        }
        super.die(cause);
        if (!isShadowClone() && level() instanceof ServerLevel serverLevel) {
            Advancement tfLichAdv = serverLevel.getServer().getAdvancements().getAdvancement(TF_PROGRESS_LICH);
            if (tfLichAdv != null) {
                for (ServerPlayer participant : internal().twilightWonderland$lichHurtBy()) {
                    var progress = participant.getAdvancements().getOrStartProgress(tfLichAdv);
                    if (!progress.isDone()) {
                        participant.getAdvancements().award(tfLichAdv, "was_in_fight");
                    }
                }
            }
        }
    }

    @Override
    protected void tickDeath() {
        // Preserve TF's particles, loot and removal, and read the clock it just advanced.
        super.tickDeath();
        if (!level().isClientSide && !isShadowClone() && !isRemoved()) {
            twilightWonderland$combat().syncDeath();
        }
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        if (!isShadowClone()) {
            super.startSeenByPlayer(player);
        }
        LichNetwork.send(player, this);
    }

    @Override
    public void checkDespawn() {
        // TF replaces its home block with a spawner in peaceful. Only the studio
        // may restage a painter; never replace its persistent anchor.
        if (level().getDifficulty() == Difficulty.PEACEFUL && combat != null && combat.studioAnchorPos() != null) {
            discard();
            return;
        }
        super.checkDespawn();
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!isShadowClone()) {
            if (level() instanceof ServerLevel server && reason.shouldDestroy()) {
                LichCombat state = twilightWonderland$combat();
                if (isDeadOrDying()) {
                    state.ensurePaintingRevealedOnRemoval();
                } else if (state.studioAnchorPos() != null) {
                    LichStudioAnchorBlockEntity.finishEncounter(server, state.studioAnchorPos(), this, false);
                }
            }
            twilightWonderland$combat().releaseGrabOnInterrupt(false);
            twilightWonderland$combat().clearShadowClones();
        }
        super.remove(reason);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        LichCombat c = twilightWonderland$combat();
        tag.putInt("WonderlandLichPhase", c.phase());
        if (severedLinks != 0) tag.putInt("SeveredTowerLinks", severedLinks);
        if (c.studioAnchorPos() != null) tag.putLong("StudioAnchorPos", c.studioAnchorPos().asLong());
        if (c.studioEaselPos() != null) tag.putLong("StudioEaselPos", c.studioEaselPos().asLong());
        if (c.studioSwordPos() != null) tag.putLong("StudioSwordPos", c.studioSwordPos().asLong());
        if (c.isStudioIntro()) {
            tag.putString("StudioIntroAction", c.action().name());
            tag.putFloat("StudioFacingYaw", c.studioFacingYaw());
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        severedLinks = tag.getInt("SeveredTowerLinks") & LichSealBlock.ALL;
        LichCombat c = twilightWonderland$combat();
        if (tag.contains("WonderlandLichPhase")) {
            c.restorePhase(tag.getInt("WonderlandLichPhase"));
        }
        BlockPos anchor = tag.contains("StudioAnchorPos") ? BlockPos.of(tag.getLong("StudioAnchorPos")) : null;
        BlockPos easel = tag.contains("StudioEaselPos") ? BlockPos.of(tag.getLong("StudioEaselPos")) : null;
        BlockPos sword = tag.contains("StudioSwordPos") ? BlockPos.of(tag.getLong("StudioSwordPos")) : null;
        LichAction introAct = null;
        if (tag.contains("StudioIntroAction")) {
            try {
                introAct = LichAction.valueOf(tag.getString("StudioIntroAction"));
            } catch (IllegalArgumentException ignored) {
                introAct = null;
            }
        }
        if (anchor != null || easel != null || introAct != null) {
            c.restoreStudio(anchor, easel, sword, tag.getFloat("StudioFacingYaw"), introAct);
        }
    }

    public void onClientActionChanged(LichAction next) {
        if (this.animatableCache != null) {
            this.animatableCache.getManagerForId(getId()).getAnimationControllers().values()
                    .forEach(AnimationController::forceAnimationReset);
        }
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        if (this.animatableCache == null) {
            this.animatableCache = GeckoLibUtil.createInstanceCache(this);
        }
        return this.animatableCache;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 3, state -> {
            LichCombat c = twilightWonderland$combat();
            LichAction act = c.action();
            // GeckoLib 4 starts the clip clock AFTER blending. Contact clips already include anticipation.
            state.getController().setTransitionLength(act == LichAction.IDLE ? 3
                    : act == LichAction.PARRY_RECOIL || act == LichAction.GRAB_MISS ? 1 : 0);

            if (isDeadOrDying() || act == LichAction.DEATH) {
                return state.setAndContinue(RawAnimation.begin()
                        .then(LichAction.DEATH.animationName, Animation.LoopType.HOLD_ON_LAST_FRAME));
            }
            if (act != LichAction.IDLE) {
                if (act.looping) {
                    return state.setAndContinue(RawAnimation.begin().thenLoop(act.animationName));
                }
                return state.setAndContinue(RawAnimation.begin()
                        .then(act.animationName, Animation.LoopType.HOLD_ON_LAST_FRAME));
            }

            boolean moving = isVisuallyMoving(state);
            if (c.phase() >= 2) {
                String anim = moving ? "animation.lich.p2_run_drag" : "animation.lich.p2_idle";
                return state.setAndContinue(RawAnimation.begin().thenLoop(anim));
            }
            if (c.isStrafing() && moving) {
                return state.setAndContinue(RawAnimation.begin().thenLoop("animation.lich.p1_strafe_stalk"));
            }
            String anim = moving ? "animation.lich.p1_walk" : "animation.lich.p1_idle";
            return state.setAndContinue(RawAnimation.begin().thenLoop(anim));
        }));
    }

    /**
     * Detects horizontal motion reliably on the client even when server-driven mobs translate via
     * position-lerp packets rather than synced deltaMovement vectors.
     */
    private boolean isVisuallyMoving(AnimationState<WonderlandLich> state) {
        if (state.isMoving() || state.getLimbSwingAmount() > 0.06F) {
            return true;
        }
        double dx = getX() - xo;
        double dz = getZ() - zo;
        double stepSq = dx * dx + dz * dz;
        if (stepSq > 0.00025 && stepSq < 1.0) {
            return true;
        }
        return getDeltaMovement().horizontalDistanceSqr() > 0.0025;
    }
}
