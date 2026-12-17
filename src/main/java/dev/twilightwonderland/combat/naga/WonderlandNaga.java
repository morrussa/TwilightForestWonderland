package dev.twilightwonderland.combat.naga;

import net.minecraft.advancements.Advancement;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;
import twilightforest.entity.ai.goal.NagaMovementPattern;
import twilightforest.entity.ai.goal.NagaSmashGoal;
import twilightforest.entity.ai.goal.SimplifiedAttackGoal;
import twilightforest.entity.boss.Naga;
import twilightforest.entity.boss.NagaSegment;
import twilightforest.init.TFEntities;

import java.util.UUID;

/**
 * Wonderland's standalone reworked Naga boss ({@code twilight_wonderland:wonderland_naga}).
 *
 * <p>Extends {@link Naga} so Twilight Forest's courtyard conquest, boss chest, trophy/scale loot,
 * and segment parts remain compatible while leaving upstream {@code twilightforest:naga} completely
 * untouched in the original Twilight Forest and any other dimension.
 */
public class WonderlandNaga extends Naga implements NagaAccess, GeoEntity {
    private static final UUID TF_SEGMENT_SPEED_UUID = UUID.fromString("1fe84ad2-3b63-4922-ade7-546aae84a9e1");
    private static final ResourceLocation TF_PROGRESS_NAGA = new ResourceLocation("twilightforest", "progress_naga");
    private static final int TICKS_BEFORE_HEALING = 600;

    private NagaCombat combat;
    private AnimatableInstanceCache animatableCache;
    private float healthBeforeHit;

    public WonderlandNaga(EntityType<? extends WonderlandNaga> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder registerWonderlandAttributes() {
        return Naga.registerAttributes().add(Attributes.MAX_HEALTH, NagaCombat.MAX_HEALTH);
    }

    @Override
    public NagaCombat twilightWonderland$combat() {
        if (this.combat == null) {
            this.combat = new NagaCombat(this);
        }
        return this.combat;
    }

    @Override
    public void twilightWonderland$creditPlayer(ServerPlayer player) {
        var hurtBy = internal().twilightWonderland$hurtBy();
        if (!hurtBy.contains(player)) {
            hurtBy.add(player);
        }
    }

    private NagaInternalAccess internal() {
        return (NagaInternalAccess) this;
    }

    @Override
    protected ResourceLocation getDefaultLootTable() {
        return TFEntities.NAGA.get().getDefaultLootTable();
    }

    @Override
    protected float getStandingEyeHeight(Pose pose, EntityDimensions dimensions) {
        return 1.8F;
    }

    @Override
    protected void registerGoals() {
        super.registerGoals();
        this.goalSelector.getAvailableGoals().stream()
                .map(wrapped -> wrapped.getGoal())
                .filter(goal -> goal instanceof NagaMovementPattern
                        || goal instanceof SimplifiedAttackGoal
                        || goal instanceof NagaSmashGoal)
                .toList()
                .forEach(this.goalSelector::removeGoal);
        NagaCombatGoal goal = new NagaCombatGoal(this);
        internal().twilightWonderland$setMovementAI(goal);
        this.goalSelector.addGoal(2, goal);
        this.moveControl = new NagaMoveControl(this);
    }

    @Nullable
    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor accessor, DifficultyInstance difficulty,
                                        MobSpawnType type, @Nullable SpawnGroupData data, @Nullable CompoundTag tag) {
        // Keep the reworked fixed 500 HP pool instead of adding TF's legacy difficulty health boosts.
        var health = getAttribute(Attributes.MAX_HEALTH);
        if (health != null) {
            removeLegacyDifficultyBoost(health);
            setHealth(getMaxHealth());
        }
        return data;
    }

    private static boolean removeLegacyDifficultyBoost(AttributeInstance health) {
        var boosts = health.getModifiers().stream()
                .filter(mod -> mod.getName().equals("Difficulty Health Boost")
                        && mod.getOperation() == AttributeModifier.Operation.ADDITION
                        && (mod.getAmount() == 80 || mod.getAmount() == 130))
                .toList();
        boosts.forEach(health::removeModifier);
        return !boosts.isEmpty();
    }

    private void migrateHealth(CompoundTag tag) {
        var health = getAttribute(Attributes.MAX_HEALTH);
        if (level().isClientSide || health == null || tag.getBoolean("WonderlandNagaHealthV2")
                || !tag.contains("Health", Tag.TAG_ANY_NUMERIC)) {
            return;
        }
        var attributes = tag.getList("Attributes", Tag.TAG_COMPOUND);
        boolean savedMax = false;
        for (int i = 0; i < attributes.size(); i++) {
            savedMax |= attributes.getCompound(i).getString("Name").equals("minecraft:generic.max_health");
        }
        if (!savedMax) health.setBaseValue(120);
        float fraction = Math.max(0.0F, Math.min(1.0F, tag.getFloat("Health") / Math.max(1.0F, getMaxHealth())));
        removeLegacyDifficultyBoost(health);
        health.setBaseValue(NagaCombat.MAX_HEALTH);
        if (!twilightWonderland$combat().dismembered()) {
            setHealth(fraction * getMaxHealth());
        }
    }

    /** Called from {@link dev.twilightwonderland.mixin.NagaMixin} instead of TF's private segment sizing. */
    public void syncWonderlandSegments() {
        var acc = internal();
        NagaCombat c = twilightWonderland$combat();
        int count = c.count();
        acc.twilightWonderland$setCurrentSegmentCount(count);
        boolean posed = c.hasPose();
        NagaSegment[] segments = acc.twilightWonderland$bodySegments();
        for (int i = 0; i < segments.length; i++) {
            if (c.dismembered() || c.hidden()) {
                if (segments[i].getBbWidth() > 0) segments[i].deactivate();
            } else if (posed && i < count && segments[i].getBbWidth() == 0) {
                segments[i].activate();
            } else if (i >= count && segments[i].getBbWidth() > 0) {
                segments[i].deactivate();
            }
        }
        var speed = getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.removeModifier(TF_SEGMENT_SPEED_UUID);
    }

    /** Called from {@link dev.twilightwonderland.mixin.NagaMixin} instead of TF's private chain movement. */
    public void tickWonderlandSegments() {
        for (NagaSegment part : internal().twilightWonderland$bodySegments()) {
            part.tick();
        }
        twilightWonderland$combat().updateBody();
    }

    /** Called from {@link dev.twilightwonderland.mixin.NagaMixin} after {@code Monster.customServerAiStep()}. */
    public void tickWonderlandServerAi() {
        var acc = internal();
        acc.twilightWonderland$setDamageDuringCurrentStun(0);
        NagaCombat c = twilightWonderland$combat();
        if (c.dismembered()) {
            acc.twilightWonderland$setTicksSinceDamaged(0);
            acc.twilightWonderland$bossInfo().setProgress(c.battleProgress());
            acc.twilightWonderland$bossInfo().setName(
                    Component.translatable("boss.twilight_wonderland.naga_remnants", c.remainingRemnants()));
            return;
        }
        if (getTarget() != null && (distanceToSqr(getTarget()) > 80.0 * 80.0 || !areSelfAndTargetInHome(getTarget()))) {
            setTarget(null);
        }
        if (getTarget() != null) {
            acc.twilightWonderland$setTicksSinceDamaged(0);
        } else {
            int since = acc.twilightWonderland$ticksSinceDamaged() + 1;
            acc.twilightWonderland$setTicksSinceDamaged(since);
            if (since > TICKS_BEFORE_HEALING && since % 20 == 0) {
                heal(1.0F);
            }
        }
        acc.twilightWonderland$bossInfo().setProgress(getHealth() / getMaxHealth());
    }

    @Override
    public boolean isPushable() {
        return !twilightWonderland$combat().hidden() && super.isPushable();
    }

    @Override
    public boolean isInvisible() {
        return twilightWonderland$combat().hidden() || super.isInvisible();
    }

    @Override
    public boolean isPickable() {
        return !twilightWonderland$combat().hidden() && super.isPickable();
    }

    @Override
    public LivingEntity getControllingPassenger() {
        return null;
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return twilightWonderland$combat().air().canCarry(passenger);
    }

    @Override
    protected void positionRider(Entity passenger, Entity.MoveFunction move) {
        var air = twilightWonderland$combat().air();
        if (air.isCaptured(passenger) && twilightWonderland$combat().hasPose()) {
            Vec3 seat = air.seat(passenger);
            move.accept(passenger, seat.x, seat.y, seat.z);
        } else {
            super.positionRider(passenger, move);
        }
    }

    @Override
    public boolean isOtherEntityWithinHomeArea(Entity entity) {
        if (isRestrictionPointValid(level().dimension())) {
            var home = getRestrictionPoint().pos();
            return Math.abs(entity.getX() - home.getX()) <= 46
                    && Math.abs(entity.getZ() - home.getZ()) <= 46
                    && entity.getY() >= home.getY() - 64
                    && entity.getY() <= home.getY() + 64;
        }
        return super.isOtherEntityWithinHomeArea(entity);
    }

    @Override
    public boolean isMobWithinHomeArea(Entity entity) {
        if (isRestrictionPointValid(level().dimension())) {
            var home = getRestrictionPoint().pos();
            return Math.abs(entity.getX() - home.getX()) <= 46
                    && Math.abs(entity.getZ() - home.getZ()) <= 46
                    && Math.abs(entity.getY() - home.getY()) <= 64;
        }
        return super.isMobWithinHomeArea(entity);
    }

    @Override
    public boolean doHurtTarget(Entity target) {
        return false;
    }

    @Override
    public boolean shouldDestroyAllBlocks() {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        NagaCombat c = twilightWonderland$combat();
        if (c.dismembered()
                || (!c.headExposed() && !c.bodyDamage() && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY))
                || c.suppressesRetaliation(source)) {
            return false;
        }
        this.healthBeforeHit = getHealth();
        boolean accepted = super.hurt(source, amount);
        if (accepted) {
            c.onDamage(source, Math.max(0.0F, this.healthBeforeHit - getHealth()));
        }
        return accepted;
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        NagaNetwork.send(player, this);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        twilightWonderland$combat().saveTail(tag);
        tag.putBoolean("WonderlandNagaHealthV2", true);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        twilightWonderland$combat().loadTail(tag);
        migrateHealth(tag);
    }

    @Override
    public void die(DamageSource cause) {
        if (twilightWonderland$combat().deferDeath(cause)) {
            return;
        }
        if (level() instanceof ServerLevel serverLevel) {
            twilightWonderland$combat().dropIntactParts(serverLevel, cause);
        }
        twilightWonderland$combat().cleanUp();
        super.die(cause);
        if (level() instanceof ServerLevel serverLevel) {
            Advancement tfNagaAdv = serverLevel.getServer().getAdvancements().getAdvancement(TF_PROGRESS_NAGA);
            if (tfNagaAdv != null) {
                for (ServerPlayer participant : internal().twilightWonderland$hurtBy()) {
                    var progress = participant.getAdvancements().getOrStartProgress(tfNagaAdv);
                    if (!progress.isDone()) {
                        participant.getAdvancements().award(tfNagaAdv, "was_in_fight");
                    }
                }
            }
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        twilightWonderland$combat().cleanUp();
        super.remove(reason);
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
    }
}
