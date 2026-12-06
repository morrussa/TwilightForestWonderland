package dev.twilightwonderland.companion;

import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.messenger.MessengerBook;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkHooks;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.*;
import software.bernie.geckolib.util.GeckoLibUtil;

import javax.annotation.Nullable;
import java.lang.ref.WeakReference;
import java.util.Optional;
import java.util.UUID;

/**
 * Manifested Alice White-Rabbit companion bound to a player's Soul-Vessel (Rabbit Charm).
 * Transient in world chunk storage so unloaded chunks or retiring Isolation ForkLevels
 * can never strand, duplicate, or wipe the NPC or her 9-slot satchel.
 */
public final class WonderlandCompanion extends PathfinderMob implements GeoEntity {
    private static final EntityDataAccessor<Optional<UUID>> OWNER =
            SynchedEntityData.defineId(WonderlandCompanion.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<String> TASK_ID =
            SynchedEntityData.defineId(WonderlandCompanion.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> RUNNING =
            SynchedEntityData.defineId(WonderlandCompanion.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> TALK_TICKS =
            SynchedEntityData.defineId(WonderlandCompanion.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ATTACK_TICKS =
            SynchedEntityData.defineId(WonderlandCompanion.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> HURT_ANIM_TICKS =
            SynchedEntityData.defineId(WonderlandCompanion.class, EntityDataSerializers.INT);

    private final AnimatableInstanceCache animationCache = GeckoLibUtil.createInstanceCache(this);
    private WeakReference<ServerPlayer> cachedOwner = new WeakReference<>(null);
    private int strikeCooldown;
    private boolean rewound;

    public WonderlandCompanion(EntityType<? extends WonderlandCompanion> type, Level level) {
        super(type, level);
        setCanPickUpLoot(false);
        setMaxUpStep(1.1F);
        xpReward = 0;
    }

    public static AttributeSupplier.Builder attributes() {
        return createMobAttributes()
                .add(Attributes.MAX_HEALTH, CompanionRecord.MAX_HEALTH)
                .add(Attributes.ARMOR, 6.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.30D)
                .add(Attributes.FOLLOW_RANGE, 28.0D)
                .add(Attributes.ATTACK_DAMAGE, 6.0D);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(OWNER, Optional.empty());
        entityData.define(TASK_ID, CompanionRecord.DEFAULT_TASK.toString());
        entityData.define(RUNNING, false);
        entityData.define(TALK_TICKS, 0);
        entityData.define(ATTACK_TICKS, 0);
        entityData.define(HURT_ANIM_TICKS, 0);
    }

    public void bind(ServerPlayer owner, CompanionRecord record) {
        this.cachedOwner = new WeakReference<>(owner);
        entityData.set(OWNER, Optional.of(owner.getUUID()));
        applyTask(CompanionTasks.byId(record.taskId()), owner);
        setHealth(record.health());
    }

    public Optional<UUID> ownerId() {
        return entityData.get(OWNER);
    }

    public boolean belongsTo(Player player) {
        return ownerId().map(player.getUUID()::equals).orElse(false);
    }

    @Nullable
    public ServerPlayer resolveOwner() {
        if (!(level() instanceof ServerLevel server)) return null;
        Optional<UUID> id = ownerId();
        if (id.isEmpty()) return null;
        ServerPlayer listed = server.getServer().getPlayerList().getPlayer(id.get());
        if (listed != null) return listed;
        ServerPlayer fallback = cachedOwner.get();
        return fallback != null && !fallback.isRemoved() && id.get().equals(fallback.getUUID()) ? fallback : null;
    }

    public CompanionTask currentTask() {
        return CompanionTasks.byId(ResourceLocation.tryParse(entityData.get(TASK_ID)));
    }

    public void applyTask(CompanionTask task, @Nullable ServerPlayer owner) {
        entityData.set(TASK_ID, task.id().toString());
        refreshDimensions();
        task.onActivated(this, owner);
    }

    public boolean seated() {
        return currentTask().seated();
    }

    public boolean running() {
        return entityData.get(RUNNING);
    }

    public void setRunning(boolean value) {
        if (running() != value) entityData.set(RUNNING, value);
    }

    public int talkTicks() {
        return entityData.get(TALK_TICKS);
    }

    public void gestureTalk(int ticks) {
        entityData.set(TALK_TICKS, Math.max(talkTicks(), ticks));
    }

    public int attackAnimTicks() {
        return entityData.get(ATTACK_TICKS);
    }

    public int hurtAnimTicks() {
        return entityData.get(HURT_ANIM_TICKS);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (key.equals(TASK_ID)) {
            refreshDimensions();
        }
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return EntityDimensions.scalable(0.55F, seated() ? 1.28F : 1.78F);
    }

    @Override
    protected float getStandingEyeHeight(Pose pose, EntityDimensions dimensions) {
        return seated() ? 1.05F : 1.45F;
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (rewound || !isAlive()) return;
        if (talkTicks() > 0) entityData.set(TALK_TICKS, talkTicks() - 1);
        if (attackAnimTicks() > 0) entityData.set(ATTACK_TICKS, attackAnimTicks() - 1);
        if (hurtAnimTicks() > 0) entityData.set(HURT_ANIM_TICKS, hurtAnimTicks() - 1);
        if (strikeCooldown > 0) strikeCooldown--;

        ServerPlayer owner = resolveOwner();
        if (owner == null || !owner.isAlive()) {
            getNavigation().stop();
            setRunning(false);
            return;
        }
        // Passive out-of-combat regeneration (1 HP every 5 seconds)
        if (tickCount % 100 == 0 && getHealth() < getMaxHealth() && hurtTime == 0) {
            heal(1.0F);
            CompanionVessel.record(owner).setHealth(getHealth());
        }
        if (owner.level() == level() && !owner.isSpectator()) {
            currentTask().tick(this, owner);
        }
    }

    public boolean tryStrike(LivingEntity target) {
        if (strikeCooldown > 0 || target == null || !target.isAlive() || target.level() != level()) {
            return false;
        }
        strikeCooldown = 18;
        entityData.set(ATTACK_TICKS, 9);
        boolean hit = doHurtTarget(target);
        if (hit && level() instanceof ServerLevel server) {
            ServerPlayer owner = resolveOwner();
            if (owner != null && CompanionVessel.record(owner).hasStage(SevenCursesWatch.Stage.HIGHLANDS.ordinal())) {
                target.hurt(damageSources().mobAttack(this), 3.0F);
            }
            server.playSound(null, blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.55F, 1.35F);
        }
        return hit;
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!belongsTo(player)) {
            if (!level().isClientSide && player instanceof ServerPlayer other) {
                other.displayClientMessage(Component.translatable("message.twilight_wonderland.companion_not_owner")
                        .withStyle(ChatFormatting.GRAY), true);
            }
            return InteractionResult.CONSUME;
        }
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer serverPlayer)) return InteractionResult.CONSUME;

        ItemStack held = player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            CompanionVessel.recall(serverPlayer, false);
            return InteractionResult.CONSUME;
        }
        if (held.is(WonderlandItems.RABBIT_CHARM.get())) {
            CompanionVessel.cycleTask(serverPlayer, held);
            return InteractionResult.CONSUME;
        }
        CompanionRecord rec = CompanionVessel.record(serverPlayer);
        boolean holdingMemoryItem = held.is(Items.CLOCK)
                || (held.is(Items.WRITTEN_BOOK) && held.hasTag() && held.getTag().getBoolean(MessengerBook.MARKER));
        if (WonderlandConfig.FUTURE_LEAK_ENABLED.get()
                && (rec.shouldOfferFutureDialogue() || (holdingMemoryItem && rec.futureIncidentSeen()))) {
            CompanionVessel.offerFutureLeakDialogue(serverPlayer, this);
            return InteractionResult.CONSUME;
        }
        if (isCareItem(held) && getHealth() < getMaxHealth()) {
            heal(10.0F);
            CompanionVessel.record(serverPlayer).setHealth(getHealth());
            CompanionVessel.saveRecord(serverPlayer);
            if (!player.getAbilities().instabuild) held.shrink(1);
            gestureTalk(40);
            if (level() instanceof ServerLevel server) {
                server.sendParticles(ParticleTypes.HEART, getX(), getY() + 1.4, getZ(), 5, 0.25, 0.2, 0.25, 0.02);
            }
            serverPlayer.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.6F, 1.5F);
            serverPlayer.displayClientMessage(Component.translatable(
                    "message.twilight_wonderland.companion_healed",
                    (int) Math.ceil(getHealth()), (int) getMaxHealth()).withStyle(ChatFormatting.LIGHT_PURPLE), true);
            return InteractionResult.CONSUME;
        }

        // Default right-click: open her 9-slot Pocket-Watch Satchel
        gestureTalk(30);
        serverPlayer.openMenu(new SimpleMenuProvider(
                (containerId, inv, p) -> new ChestMenu(
                        MenuType.GENERIC_9x1, containerId, inv, CompanionVessel.satchel(serverPlayer), 1),
                Component.translatable("container.twilight_wonderland.companion_satchel")));
        serverPlayer.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 0.65F, 1.2F);
        return InteractionResult.CONSUME;
    }

    private static boolean isCareItem(ItemStack stack) {
        return stack.is(WonderlandItems.EAT_ME.get())
                || stack.is(WonderlandItems.DRINK_ME.get())
                || stack.is(Items.SUGAR)
                || stack.is(Items.GOLDEN_CARROT)
                || stack.is(Items.COOKIE)
                || stack.is(Items.PUMPKIN_PIE);
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        if (source.is(DamageTypes.FALL) || source.is(DamageTypes.IN_WALL)
                || source.is(DamageTypes.CRAMMING) || source.is(DamageTypes.CACTUS)
                || source.is(DamageTypes.SWEET_BERRY_BUSH)) {
            return true;
        }
        if (source.getEntity() instanceof Player player && belongsTo(player)) {
            return true;
        }
        return super.isInvulnerableTo(source);
    }

    @Override
    public boolean causeFallDamage(float fallDistance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (rewound || isInvulnerableTo(source)) return false;
        if (!level().isClientSide && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            if (getHealth() - amount <= 0.5F) {
                triggerZeroHourRewind();
                return false;
            }
        }
        boolean damaged = super.hurt(source, amount);
        if (damaged && !level().isClientSide) {
            entityData.set(HURT_ANIM_TICKS, 9);
            ServerPlayer owner = resolveOwner();
            if (owner != null) {
                CompanionVessel.record(owner).setHealth(Math.max(1.0F, getHealth()));
            }
        }
        return damaged;
    }

    @Override
    public void die(DamageSource source) {
        if (!level().isClientSide && !rewound) {
            triggerZeroHourRewind();
            return;
        }
        super.die(source);
    }

    private void triggerZeroHourRewind() {
        if (rewound) return;
        rewound = true;
        CompanionVessel.rewindFromLethalDamage(this);
    }

    public void smoke(int count) {
        if (level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.POOF, getX(), getY() + getBbHeight() * 0.5, getZ(),
                    count, 0.25, 0.38, 0.25, 0.025);
        }
    }

    @Override protected void dropFromLootTable(DamageSource source, boolean recentlyHit) {}
    @Override protected void dropCustomDeathLoot(DamageSource source, int looting, boolean recentlyHit) {}
    @Override public boolean canBeLeashed(Player player) { return false; }
    @Override public boolean canChangeDimensions() { return false; }
    @Override public boolean removeWhenFarAway(double distance) { return false; }
    @Override public boolean shouldBeSaved() { return false; }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        ownerId().ifPresent(id -> tag.putUUID("Owner", id));
        tag.putString("Task", entityData.get(TASK_ID));
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("Owner")) entityData.set(OWNER, Optional.of(tag.getUUID("Owner")));
        if (tag.contains("Task")) entityData.set(TASK_ID, tag.getString("Task"));
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return animationCache;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "motion", 4, state -> {
            if (attackAnimTicks() > 0) {
                return state.setAndContinue(RawAnimation.begin()
                        .then("animation.rabbit_messenger.attack", Animation.LoopType.HOLD_ON_LAST_FRAME));
            }
            if (hurtAnimTicks() > 0) {
                return state.setAndContinue(RawAnimation.begin()
                        .then("animation.rabbit_messenger.hurt", Animation.LoopType.PLAY_ONCE));
            }
            if (seated()) {
                return state.setAndContinue(RawAnimation.begin().thenLoop("animation.rabbit_messenger.sit"));
            }
            if (talkTicks() > 0 && !state.isMoving()) {
                return state.setAndContinue(RawAnimation.begin().thenLoop("animation.rabbit_messenger.talk"));
            }
            if (state.isMoving()) {
                return state.setAndContinue(RawAnimation.begin().thenLoop(
                        running() ? "animation.rabbit_messenger.run" : "animation.rabbit_messenger.walk"));
            }
            return state.setAndContinue(RawAnimation.begin().thenLoop("animation.rabbit_messenger.idle"));
        }));
        controllers.add(new AnimationController<>(this, "blink", 0, state ->
                state.setAndContinue(RawAnimation.begin().thenLoop("animation.rabbit_messenger.blink"))));
    }
}
