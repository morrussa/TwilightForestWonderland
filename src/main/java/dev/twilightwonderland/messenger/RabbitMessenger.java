package dev.twilightwonderland.messenger;

import dev.twilightwonderland.companion.CompanionNetwork;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.companion.RabbitMemoryEvents;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.*;
import software.bernie.geckolib.util.GeckoLibUtil;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

/** This entity owns its personal encounter; it never changes tracking or AI of unrelated mobs. */
public final class RabbitMessenger extends PathfinderMob implements GeoEntity {
    private static final EntityDataAccessor<Optional<UUID>> RECIPIENT =
            SynchedEntityData.defineId(RabbitMessenger.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Boolean> MAIDEN =
            SynchedEntityData.defineId(RabbitMessenger.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> PHASE =
            SynchedEntityData.defineId(RabbitMessenger.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> FADE =
            SynchedEntityData.defineId(RabbitMessenger.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ATTACK =
            SynchedEntityData.defineId(RabbitMessenger.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> GIFT =
            SynchedEntityData.defineId(RabbitMessenger.class, EntityDataSerializers.BOOLEAN);
    private final AnimatableInstanceCache animationCache = GeckoLibUtil.createInstanceCache(this);
    private MessengerLifecycle lifecycle;
    private boolean settled;
    private int attackCooldown = 30;
    private int pathCooldown;

    public RabbitMessenger(EntityType<? extends RabbitMessenger> type, Level level) {
        super(type, level);
        setSilent(true);
        setCanPickUpLoot(false);
        xpReward = 0;
    }

    public static AttributeSupplier.Builder attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 12)
                .add(Attributes.MOVEMENT_SPEED, .28).add(Attributes.FOLLOW_RANGE, 24)
                .add(Attributes.ATTACK_DAMAGE, 3);
    }

    @Override protected void registerGoals() { goalSelector.addGoal(0, new FloatGoal(this)); }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(RECIPIENT, Optional.empty());
        entityData.define(MAIDEN, false);
        entityData.define(PHASE, 0);
        entityData.define(FADE, 0);
        entityData.define(ATTACK, 0);
        entityData.define(GIFT, false);
    }

    public void bind(ServerPlayer player) {
        entityData.set(RECIPIENT, Optional.of(player.getUUID()));
        lifecycle = new MessengerLifecycle(WonderlandConfig.RABBIT_MESSENGER_LIFETIME.get());
        updateForm(player);
    }

    public boolean belongsTo(Player player) {
        return recipientId().map(player.getUUID()::equals).orElse(false);
    }

    public Optional<UUID> recipientId() { return entityData.get(RECIPIENT); }
    public boolean maiden() { return entityData.get(MAIDEN); }
    public boolean talking() { return entityData.get(PHASE) == MessengerLifecycle.Phase.TALKING.ordinal(); }
    public boolean leaving() { return entityData.get(PHASE) >= MessengerLifecycle.Phase.LEAVING.ordinal(); }
    public boolean givingKeepsake() { return entityData.get(GIFT); }
    public int fadeTicks() { return entityData.get(FADE); }
    public int attackTicks() { return entityData.get(ATTACK); }

    @Nullable
    private ServerPlayer recipient() {
        return level() instanceof ServerLevel server
                ? recipientId().map(server.getServer().getPlayerList()::getPlayer).orElse(null) : null;
    }

    private void updateForm(ServerPlayer player) {
        boolean calm = PlayerSen.get(player) <= WonderlandConfig.LOW_SEN_THRESHOLD.get();
        if (maiden() != calm) {
            entityData.set(MAIDEN, calm);
            refreshDimensions();
            attackCooldown = 30;
            entityData.set(ATTACK, 0);
            getNavigation().stop();
            smoke(player, 10);
        }
        if (calm) setTarget(null);
    }

    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (key.equals(MAIDEN)) {
            refreshDimensions();
            if (level().isClientSide && animationCache != null)
                animationCache.getManagerForId(getId()).getAnimationControllers().values()
                        .forEach(AnimationController::forceAnimationReset);
        }
    }

    @Override public EntityDimensions getDimensions(Pose pose) {
        return EntityDimensions.scalable(.55F, maiden() ? 1.8F : .65F);
    }

    @Override protected float getStandingEyeHeight(Pose pose, EntityDimensions dimensions) {
        return maiden() ? 1.45F : .42F;
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        advanceEncounter(recipient());
    }

    /** Also used by the dedicated-server integration fixture with a real ServerPlayer subclass. */
    public void advanceEncounter(@Nullable ServerPlayer player) {
        if (settled || !isAlive()) return;
        if (lifecycle == null) {
            lifecycle = new MessengerLifecycle(1);
            lifecycle.leave(false);
        }
        boolean available = player != null && belongsTo(player) && player.isAlive()
                && player.level() == level() && !player.isSpectator() && distanceToSqr(player) <= 48 * 48;
        if (available && !leaving() && dev.twilightwonderland.dealer.Dealer.seated(player)) {
            getNavigation().stop();
            setTarget(null);
            entityData.set(ATTACK, 0);
            attackCooldown = 28;
            return;
        }
        if (available && !leaving()) updateForm(player);
        int line = lifecycle.tick(available, maiden(), available && distanceToSqr(player) <= 8 * 8 && hasLineOfSight(player));
        entityData.set(PHASE, lifecycle.phase().ordinal());
        entityData.set(FADE, lifecycle.fade());
        entityData.set(GIFT, lifecycle.gift());
        if (attackTicks() > 0) entityData.set(ATTACK, attackTicks() - 1);
        if (line >= 0 && available) say(player, line);
        if (lifecycle.phase() == MessengerLifecycle.Phase.FINISHED) {
            settled = true;
            if (lifecycle.gift() && available && MessengerEncounters.claimDelivery(player)) {
                RabbitMemoryEvents.accepted(player);
                give(player, MessengerBook.create());
                give(player, new ItemStack(WonderlandItems.RABBIT_CHARM.get()));
                player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, .6F, 1.4F);
            }
            if (available) smoke(player, 28);
            discard();
            return;
        }
        if (leaving()) {
            getNavigation().stop();
            setTarget(null);
            setDeltaMovement(getDeltaMovement().multiply(.6, 1, .6));
            if (available && lifecycle.fade() % 4 == 0) smoke(player, 3);
            return;
        }
        if (!available) return;
        getLookControl().setLookAt(player, 30, 30);
        if (talking()) {
            getNavigation().stop();
            setTarget(null);
            return;
        }
        if (maiden()) {
            setTarget(null);
            if (--pathCooldown <= 0) {
                pathCooldown = 20;
                if (distanceToSqr(player) > 4 * 4) getNavigation().moveTo(player, .65);
                else getNavigation().stop();
            }
            if (tickCount % 100 == 20 && distanceToSqr(player) < 7 * 7)
                player.displayClientMessage(Component.translatable("message.twilight_wonderland.rabbit_invitation"), true);
        } else if (!player.isCreative()) {
            setTarget(player);
            if (--pathCooldown <= 0) {
                pathCooldown = 10;
                getNavigation().moveTo(player, 1.25);
            }
            if (--attackCooldown <= 0 && hasLineOfSight(player) && distanceToSqr(player) < 2.2 * 2.2) {
                attackCooldown = 28;
                entityData.set(ATTACK, 12);
                if (onGround()) {
                    Vec3 leap = player.position().subtract(position()).multiply(1, 0, 1).normalize().scale(.35);
                    setDeltaMovement(leap.add(0, .3, 0));
                }
                player.playNotifySound(SoundEvents.RABBIT_ATTACK, SoundSource.HOSTILE, .6F, .8F);
            }
            if (attackTicks() == 6 && distanceToSqr(player) < 1.65 * 1.65 && hasLineOfSight(player))
                doHurtTarget(player);
        }
    }

    public boolean beginConversation(ServerPlayer player) {
        if (!belongsTo(player) || player.level() != level() || !player.isAlive() || player.isSpectator()
                || distanceToSqr(player) > 4 * 4 || !hasLineOfSight(player) || settled || !isAlive()) return false;
        if (!leaving()) updateForm(player);
        if (lifecycle == null || !lifecycle.beginTalk(maiden())) return false;
        entityData.set(PHASE, lifecycle.phase().ordinal());
        getNavigation().stop();
        setTarget(null);
        entityData.set(ATTACK, 0);
        say(player, 0);
        return true;
    }

    private void say(ServerPlayer player, int line) {
        CompanionNetwork.sendRabbitSpeech(player, this,
                Component.translatable("dialogue.twilight_wonderland.rabbit." + line).withStyle(ChatFormatting.WHITE),
                MessengerLifecycle.LINE_TICKS);
        if (line == 3 && dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE.isPresent()) {
            player.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE.get(),
                    SoundSource.NEUTRAL, 0.42F, 0.98F);
        } else if (line == 0 && dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GASP.isPresent()) {
            player.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GASP.get(),
                    SoundSource.NEUTRAL, 0.36F, 0.96F);
        } else if (dev.twilightwonderland.sound.WonderlandSounds.RABBIT_BREATH.isPresent()) {
            player.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.RABBIT_BREATH.get(),
                    SoundSource.NEUTRAL, 0.32F, 0.98F);
        }
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, .24F, .7F + line * .13F);
    }

    private void smoke(ServerPlayer player, int count) {
        if (level() instanceof ServerLevel server && player.connection != null)
            server.sendParticles(player, ParticleTypes.POOF, true, getX(), getY() + getBbHeight() * .45, getZ(),
                    count, .23, .35, .23, .025);
    }

    private void give(ServerPlayer player, ItemStack item) {
        if (!player.getInventory().add(item)) {
            ItemEntity dropped = spawnAtLocation(item, .3F);
            if (dropped != null) {
                dropped.setTarget(player.getUUID());
                dropped.setDefaultPickUpDelay();
            }
        }
        player.inventoryMenu.broadcastChanges();
    }

    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (!belongsTo(player)) return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer server) {
            if (!beginConversation(server) && !talking() && !leaving()) {
                CompanionNetwork.sendRabbitSpeech(server, this,
                        Component.translatable("message.twilight_wonderland.rabbit_hostile")
                                .withStyle(ChatFormatting.GRAY));
            }
        }
        return InteractionResult.CONSUME;
    }

    @Override public boolean doHurtTarget(Entity target) {
        return target instanceof ServerPlayer player && belongsTo(player) && !maiden() && !talking() && !leaving()
                && PlayerSen.get(player) > WonderlandConfig.LOW_SEN_THRESHOLD.get() && super.doHurtTarget(target);
    }

    @Override public boolean hurt(DamageSource source, float amount) {
        if (settled || leaving()) return false;
        if (source.getEntity() instanceof Player player && !belongsTo(player)) return false;
        if (source.getEntity() instanceof LivingEntity && !(source.getEntity() instanceof Player)) return false;
        return super.hurt(source, amount);
    }

    @Override public void die(DamageSource source) {
        if (level().isClientSide) { super.die(source); return; }
        if (settled) return;
        super.die(source);
        if (!dead) return; // A canceled Forge death must not close the player's route.
        settled = true;
        if (lifecycle != null) lifecycle.finishWithoutReward();
        if (source.getEntity() instanceof ServerPlayer player && belongsTo(player)
                && MessengerEncounters.claimDelivery(player)) {
            CompanionVessel.onMessengerSlain(player);
            RabbitMemoryEvents.slain(player, source);
            ItemEntity book = spawnAtLocation(MessengerBook.create(), .25F);
            if (book != null) {
                book.setTarget(player.getUUID());
                book.setDefaultPickUpDelay();
            }
            if (dev.twilightwonderland.sound.WonderlandSounds.RABBIT_HURT.isPresent()) {
                player.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.RABBIT_HURT.get(),
                        SoundSource.NEUTRAL, 0.48F, 0.94F);
            }
            if (dev.twilightwonderland.sound.WonderlandSounds.WET_SQUELCH.isPresent()) {
                player.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.WET_SQUELCH.get(),
                        SoundSource.HOSTILE, 0.55F, 0.85F);
            }
        }
    }

    @Override protected void dropFromLootTable(DamageSource source, boolean recentlyHit) {}
    @Override protected void dropCustomDeathLoot(DamageSource source, int looting, boolean recentlyHit) {}
    @Override public boolean canBeLeashed(Player player) { return false; }
    @Override public boolean canChangeDimensions() { return false; }
    @Override public boolean isPushable() { return false; }
    @Override public void push(Entity entity) {}
    @Override public boolean canCollideWith(Entity entity) { return false; }
    @Override public boolean removeWhenFarAway(double distance) { return false; }
    @Override public boolean shouldBeSaved() { return false; }
    @Override public boolean broadcastToPlayer(ServerPlayer player) { return belongsTo(player) && super.broadcastToPlayer(player); }
    @Override public boolean isInvisibleTo(Player player) { return !belongsTo(player) || super.isInvisibleTo(player); }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        recipientId().ifPresent(id -> tag.putUUID("Recipient", id));
        tag.putBoolean("Settled", settled);
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("Recipient")) entityData.set(RECIPIENT, Optional.of(tag.getUUID("Recipient")));
        // An explicitly serialized transient messenger cannot repeat an interrupted payout.
        settled = false;
        lifecycle = new MessengerLifecycle(1);
        lifecycle.leave(false);
        entityData.set(PHASE, MessengerLifecycle.Phase.LEAVING.ordinal());
    }

    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() { return NetworkHooks.getEntitySpawningPacket(this); }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return animationCache; }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "encounter", 4, state -> {
            String action = leaving() ? "vanish" : attackTicks() > 0 ? "attack" : talking() ? "talk"
                    : state.isMoving() ? "walk" : "idle";
            return state.setAndContinue(RawAnimation.begin().then("animation.rabbit_messenger." + action,
                    leaving() || attackTicks() > 0 ? Animation.LoopType.HOLD_ON_LAST_FRAME : Animation.LoopType.LOOP));
        }));
        controllers.add(new AnimationController<>(this, "expression", 0, state ->
                maiden()
                        ? state.setAndContinue(RawAnimation.begin().thenLoop("animation.rabbit_messenger.expr_neutral"))
                        : software.bernie.geckolib.core.object.PlayState.STOP));
        controllers.add(new AnimationController<>(this, "blink", 0, state ->
                maiden() && !leaving()
                        ? state.setAndContinue(RawAnimation.begin().thenLoop("animation.rabbit_messenger.blink"))
                        : software.bernie.geckolib.core.object.PlayState.STOP));
    }
}
