package dev.twilightwonderland.combat.lich;

import net.minecraft.advancements.Advancement;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.BossEvent;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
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

    private LichCombat combat;
    private AnimatableInstanceCache animatableCache;
    private int ticksWithoutTarget;
    private boolean applyingResonanceDamage;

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
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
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

    private void updateBossBar(LichCombat c) {
        ServerBossEvent bar = internal().twilightWonderland$lichBossInfo();
        if (bar == null) {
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

    /** Direct resonance burst applied by deflected orbs or ritual backfire. */
    public void hurtFromDeflectedResonance(@Nullable Entity attacker, float amount) {
        this.applyingResonanceDamage = true;
        try {
            DamageSource src = attacker != null
                    ? damageSources().indirectMagic(attacker, attacker)
                    : damageSources().magic();
            hurt(src, amount);
        } finally {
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

        if (source.getEntity() instanceof ServerPlayer sp) {
            twilightWonderland$creditPlayer(sp);
        }

        // Signature Twilight Forest invincibility shields: HP damage is completely blocked while a shield remains.
        // Magic shield-breaking damage shatters 1 shield per hit; shield-breaking weapons shatter 1 shield every 3 hits.
        if (!bypass && !applyingResonanceDamage && getShieldStrength() > 0) {
            c.onShieldHit(source, amount);
            return false;
        }

        float effective = LichCombat.computeEffectiveDamage(
                amount, c.action(), bypass, applyingResonanceDamage);

        float before = getHealth();
        int savedShields = getShieldStrength();
        boolean accepted;
        if (savedShields > 0 && !bypass) {
            // Deflected resonance is the only damage allowed through while shields remain; lift vanilla's gate for this call.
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

        if (accepted) {
            float lost = Math.max(0.0F, before - getHealth());
            c.onDamageTaken(source, lost);
        }
        return accepted;
    }

    @Override
    public void die(DamageSource cause) {
        if (!isShadowClone()) {
            twilightWonderland$combat().clearShadowClones();
            twilightWonderland$combat().startAction(LichAction.DEATH);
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
    public void startSeenByPlayer(ServerPlayer player) {
        if (!isShadowClone()) {
            super.startSeenByPlayer(player);
        }
        LichNetwork.send(player, this);
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!isShadowClone()) {
            twilightWonderland$combat().clearShadowClones();
        }
        super.remove(reason);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("WonderlandLichPhase", twilightWonderland$combat().phase());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("WonderlandLichPhase")) {
            // Preserve phase awareness across world reloads.
            int savedPhase = tag.getInt("WonderlandLichPhase");
            if (savedPhase >= 2 && getHealth() > getMaxHealth() * LichCombat.PHASE2_HP_RATIO) {
                setHealth(getMaxHealth() * LichCombat.PHASE2_HP_RATIO);
            }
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

            if (isDeadOrDying() || act == LichAction.DEATH) {
                return state.setAndContinue(RawAnimation.begin()
                        .then(LichAction.DEATH.animationName, Animation.LoopType.HOLD_ON_LAST_FRAME));
            }
            if (act != LichAction.IDLE) {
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
