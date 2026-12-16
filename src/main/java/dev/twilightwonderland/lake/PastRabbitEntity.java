package dev.twilightwonderland.lake;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.lake.PastRabbitStrangleTimeline;
import dev.twilightwonderland.companion.CompanionRecord;
import dev.twilightwonderland.companion.CompanionSync;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.sound.WonderlandSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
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
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

/**
 * The Past Rabbit ("海兔子 / 过去兔", 23:59 — the silenced former Timekeeper Rabbit):
 * Strictly per-player transient entity anchored inside a lighthouse-free Sunken Ward-115 Sanctum
 * vault. Completely mute, immobile, and non-hostile; she only materializes when the Zero-Hour
 * White Rabbit is absent, recoils in silent terror if approached inside White Rabbit's vessel,
 * and silently collapses into salt crystals and bubbles if slain.
 */
public final class PastRabbitEntity extends PathfinderMob implements GeoEntity {
    public static final int POSE_SIT_BACK = 0;
    public static final int POSE_SLOW_TURN = 1;
    public static final int POSE_THROAT_GESTURE = 2;
    public static final int POSE_RECOIL_EMBODIED = 3;
    public static final int POSE_DISSOLVING = 4;
    public static final int POSE_STARTLED = 5;
    public static final int POSE_STRANGLED = 6;

    public static final int DISSOLVE_DURATION_TICKS = 32;
    private static final int GESTURE_DURATION_TICKS = 72;
    private static final int STARTLE_DURATION_TICKS = 36;

    private static final EntityDataAccessor<Optional<UUID>> RECIPIENT =
            SynchedEntityData.defineId(PastRabbitEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Integer> POSE_STATE =
            SynchedEntityData.defineId(PastRabbitEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> GESTURE_TICKS =
            SynchedEntityData.defineId(PastRabbitEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> GESTURE_SEQ =
            SynchedEntityData.defineId(PastRabbitEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> STARTLE_TICKS =
            SynchedEntityData.defineId(PastRabbitEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> STARTLE_SEQ =
            SynchedEntityData.defineId(PastRabbitEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DISSOLVE_TICKS =
            SynchedEntityData.defineId(PastRabbitEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> ANCHOR_YAW =
            SynchedEntityData.defineId(PastRabbitEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> STRANGLE_TICKS =
            SynchedEntityData.defineId(PastRabbitEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> STRANGLE_SEQ =
            SynchedEntityData.defineId(PastRabbitEntity.class, EntityDataSerializers.INT);

    private final AnimatableInstanceCache animationCache = GeckoLibUtil.createInstanceCache(this);
    private boolean debugSummoned;
    private boolean settled;
    private boolean greetedThisVisit;
    private boolean embodiedWarnedThisVisit;
    private boolean strangleKillSettled;
    private int interactStep;
    private int interactCooldown;
    private int rushStartleCooldown;

    /** Client-side subtle peel & PLAY_ONCE sequence tracking (zero network overhead, strictly per-viewer). */
    private boolean clientPeeled;
    private int clientLastGestureSeq = -1;
    private int clientLastStartleSeq = -1;
    private int clientLastStrangleSeq = -1;

    public PastRabbitEntity(EntityType<? extends PastRabbitEntity> type, Level level) {
        super(type, level);
        setSilent(true);
        setCanPickUpLoot(false);
        xpReward = 0;
    }

    public static AttributeSupplier.Builder attributes() {
        return createMobAttributes()
                .add(Attributes.MAX_HEALTH, 6.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0D);
    }

    @Override
    protected void registerGoals() {
        // Deliberately immobile — she remains seated silently on the cold Ward-115 floor tiles.
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(RECIPIENT, Optional.empty());
        entityData.define(POSE_STATE, POSE_SIT_BACK);
        entityData.define(GESTURE_TICKS, 0);
        entityData.define(GESTURE_SEQ, 0);
        entityData.define(STARTLE_TICKS, 0);
        entityData.define(STARTLE_SEQ, 0);
        entityData.define(DISSOLVE_TICKS, 0);
        entityData.define(ANCHOR_YAW, 0.0F);
        entityData.define(STRANGLE_TICKS, 0);
        entityData.define(STRANGLE_SEQ, 0);
    }

    public void bind(ServerPlayer player, float awayYaw, boolean debugSummoned) {
        this.debugSummoned = debugSummoned;
        entityData.set(RECIPIENT, Optional.of(player.getUUID()));
        entityData.set(ANCHOR_YAW, awayYaw);
        setYRot(awayYaw);
        setYBodyRot(awayYaw);
        setYHeadRot(awayYaw);
    }

    public boolean belongsTo(Player player) {
        return recipientId().map(player.getUUID()::equals).orElse(false);
    }

    public Optional<UUID> recipientId() {
        return entityData.get(RECIPIENT);
    }

    public boolean debugSummoned() {
        return debugSummoned;
    }

    public int poseState() {
        return entityData.get(POSE_STATE);
    }

    public boolean dissolving() {
        return poseState() == POSE_DISSOLVING;
    }

    public boolean recoiling() {
        return poseState() == POSE_RECOIL_EMBODIED;
    }

    public boolean startled() {
        return poseState() == POSE_STARTLED;
    }

    public boolean isStrangling() {
        return poseState() == POSE_STRANGLED;
    }

    public int strangleTicks() {
        return entityData.get(STRANGLE_TICKS);
    }

    public int strangleSeq() {
        return entityData.get(STRANGLE_SEQ);
    }

    /**
     * Initiates the server-authoritative vessel-hijack strangulation sequence when the player,
     * wearing White Rabbit's vessel, attempts any gentle/friendly interaction with Past Rabbit.
     */
    public boolean beginVesselStrangle(ServerPlayer owner, ItemStack offeredItem) {
        if (owner == null || !belongsTo(owner) || !owner.isAlive() || owner.isSpectator()) return false;
        if (settled || dissolving() || isStrangling()) return false;
        if (!CompanionVessel.record(owner).embodiedAsRabbit()) return false;

        Vec3 toPlayer = new Vec3(owner.getX() - getX(), 0.0D, owner.getZ() - getZ());
        float facePlayerYaw = toPlayer.lengthSqr() > 1.0E-4D
                ? (float) (Mth.atan2(toPlayer.z, toPlayer.x) * Mth.RAD_TO_DEG) - 90.0F
                : Mth.wrapDegrees(owner.getYRot() + 180.0F);
        entityData.set(ANCHOR_YAW, facePlayerYaw);
        setYRot(facePlayerYaw);
        setYBodyRot(facePlayerYaw);
        setYHeadRot(facePlayerYaw);

        entityData.set(GESTURE_TICKS, 0);
        entityData.set(STARTLE_TICKS, 0);
        entityData.set(STRANGLE_TICKS, 0);
        entityData.set(STRANGLE_SEQ, strangleSeq() + 1);
        entityData.set(POSE_STATE, POSE_STRANGLED);
        strangleKillSettled = false;

        // Goodwill slips out of the hijacked hand into the water (non-relic consumable/flower/feather only)
        if (!offeredItem.isEmpty() && !owner.getAbilities().instabuild
                && !offeredItem.is(WonderlandLakeContent.DROWNED_LOCKET.get())
                && !offeredItem.is(WonderlandLakeContent.SOAKED_CASE_NOTE.get())
                && !PastWatchItem.isPastRelic(offeredItem)) {
            ItemStack droppedStack = offeredItem.split(1);
            Vec3 side = Vec3.directionFromRotation(0.0F, facePlayerYaw + 90.0F);
            ItemEntity slipped = new ItemEntity(level(),
                    owner.getX() + side.x * 0.25D,
                    owner.getY() + 0.85D,
                    owner.getZ() + side.z * 0.25D,
                    droppedStack);
            slipped.setDeltaMovement(side.x * 0.06D, 0.02D, side.z * 0.06D);
            slipped.setPickUpDelay(65);
            slipped.setTarget(owner.getUUID());
            level().addFreshEntity(slipped);
            owner.inventoryMenu.broadcastChanges();
        }

        // Gently keep owner close to the wet tiles & protected from underwater suffocation during the cinematic
        Vec3 front = Vec3.directionFromRotation(0.0F, facePlayerYaw);
        Vec3 idealSpot = new Vec3(getX() + front.x * 0.92D, getY(), getZ() + front.z * 0.92D);
        if (owner.distanceToSqr(this) > 2.25D * 2.25D && isSafeStandPos(idealSpot)) {
            owner.teleportTo(owner.serverLevel(), idealSpot.x, idealSpot.y, idealSpot.z,
                    Mth.wrapDegrees(facePlayerYaw + 180.0F), 22.0F);
        }
        owner.setDeltaMovement(Vec3.ZERO);
        owner.hurtMarked = true;
        owner.setAirSupply(owner.getMaxAirSupply());
        owner.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 300, 0, true, false, false));
        owner.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 240, 4, true, false, false));

        emitBubbles(owner, 8);
        PastRabbitNetwork.sendStartStrangle(owner, getId(), position(), facePlayerYaw, PastRabbitStrangleTimeline.DURATION_TICKS);
        return true;
    }

    private boolean isSafeStandPos(Vec3 pos) {
        BlockPos feet = BlockPos.containing(pos);
        return !level().getBlockState(feet).isSuffocating(level(), feet)
                && !level().getBlockState(feet.above()).isSuffocating(level(), feet.above());
    }

    public int gestureSeq() {
        return entityData.get(GESTURE_SEQ);
    }

    public int startleSeq() {
        return entityData.get(STARTLE_SEQ);
    }

    public void triggerStartled(ServerPlayer owner, boolean fromDamage) {
        if (dissolving() || settled) return;
        entityData.set(STARTLE_TICKS, STARTLE_DURATION_TICKS);
        entityData.set(STARTLE_SEQ, startleSeq() + 1);
        entityData.set(GESTURE_TICKS, 0);
        entityData.set(POSE_STATE, POSE_STARTLED);
        if (owner != null) {
            emitBubbles(owner, fromDamage ? 10 : 6);
            owner.playNotifySound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.AMBIENT,
                    fromDamage ? 0.36F : 0.24F, fromDamage ? 0.68F : 0.78F);
        }
    }

    public int dissolveTicks() {
        return entityData.get(DISSOLVE_TICKS);
    }

    public float anchorYaw() {
        return entityData.get(ANCHOR_YAW);
    }

    public boolean clientPeeled() {
        return clientPeeled;
    }

    public void setClientPeeled(boolean peeled) {
        this.clientPeeled = peeled;
    }

    public void beginSilentDissolve() {
        if (dissolving()) return;
        entityData.set(POSE_STATE, POSE_DISSOLVING);
        entityData.set(DISSOLVE_TICKS, 0);
    }

    @Nullable
    private ServerPlayer resolveRecipient() {
        return level() instanceof ServerLevel server
                ? recipientId().map(server.getServer().getPlayerList()::getPlayer).orElse(null)
                : null;
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        // Seated floor height at 0.76x model scale (crown + rhinophores ~ 1.18 blocks)
        return EntityDimensions.scalable(0.58F, 1.18F);
    }

    @Override
    protected float getStandingEyeHeight(Pose pose, EntityDimensions dimensions) {
        return 0.78F;
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (settled || !isAlive()) return;
        if (interactCooldown > 0) interactCooldown--;
        if (rushStartleCooldown > 0) rushStartleCooldown--;

        ServerPlayer owner = resolveRecipient();
        if (isStrangling()) {
            tickVesselStrangle(owner);
            return;
        }
        if (dissolving()) {
            int next = dissolveTicks() + 1;
            entityData.set(DISSOLVE_TICKS, next);
            if (owner != null && next % 4 == 0) {
                emitBubbles(owner, 4);
            }
            if (next >= DISSOLVE_DURATION_TICKS) {
                if (owner != null) emitBubbles(owner, 14);
                settled = true;
                discard();
            }
            return;
        }

        boolean available = owner != null && belongsTo(owner) && owner.isAlive()
                && owner.level() == level() && !owner.isSpectator()
                && distanceToSqr(owner) <= 28.0D * 28.0D;
        if (!available) {
            beginSilentDissolve();
            return;
        }

        // Lock torso orientation steadily to the vault away-facing anchor so turning feels slow and underwater
        float baseYaw = anchorYaw();
        setYRot(baseYaw);
        setYBodyRot(baseYaw);

        CompanionRecord rec = CompanionVessel.record(owner);
        boolean embodied = rec.embodiedAsRabbit();
        double distSq = distanceToSqr(owner);

        // Occasional delicate underwater salt bubbles rising from her sleeves & hem
        if (tickCount % 26 == 0) {
            emitBubbles(owner, embodied ? 3 : 1);
        }

        // First close approach (< 5.0 blocks): quiet glass knock + record meeting
        if (distSq <= 5.0D * 5.0D && !greetedThisVisit) {
            greetedThisVisit = true;
            if (!rec.pastRabbitMet()) {
                rec.setPastRabbitMet(true);
                CompanionVessel.commitChanges(owner);
            }
            if (WonderlandSounds.GLASS_KNOCK.isPresent()) {
                owner.playNotifySound(WonderlandSounds.GLASS_KNOCK.get(), SoundSource.AMBIENT, 0.24F, 0.78F);
            }
            owner.playNotifySound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.AMBIENT, 0.30F, 0.72F);
            emitBubbles(owner, 5);
        }

        // Embodiment reaction: if the player wears White Rabbit's vessel, she silently shrinks back clutching her throat
        if (embodied && distSq <= 6.2D * 6.2D) {
            entityData.set(POSE_STATE, POSE_RECOIL_EMBODIED);
            entityData.set(GESTURE_TICKS, 0);
            entityData.set(STARTLE_TICKS, 0);
            if (!embodiedWarnedThisVisit) {
                embodiedWarnedThisVisit = true;
                if (!rec.pastRabbitEmbodiedSeen()) {
                    rec.setPastRabbitEmbodiedSeen(true);
                    CompanionVessel.commitChanges(owner);
                }
                if (WonderlandSounds.WET_SQUELCH.isPresent()) {
                    owner.playNotifySound(WonderlandSounds.WET_SQUELCH.get(), SoundSource.AMBIENT, 0.22F, 0.76F);
                }
                emitBubbles(owner, 10);
                owner.sendSystemMessage(Component.translatable("message.twilight_wonderland.past_rabbit.embodied_recoil")
                        .withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
            }
            return;
        }

        // Silent startled flinch if the player sprints suddenly right up behind her (zero jumpscare)
        int sTicks = entityData.get(STARTLE_TICKS);
        if (sTicks > 0) {
            entityData.set(STARTLE_TICKS, sTicks - 1);
            entityData.set(POSE_STATE, POSE_STARTLED);
            return;
        }

        int gTicks = entityData.get(GESTURE_TICKS);
        if (gTicks > 0) {
            entityData.set(GESTURE_TICKS, gTicks - 1);
            entityData.set(POSE_STATE, POSE_THROAT_GESTURE);
            return;
        }

        if (rushStartleCooldown == 0 && owner.isSprinting() && distSq <= 3.2D * 3.2D) {
            rushStartleCooldown = 140;
            triggerStartled(owner, false);
            return;
        }

        if (distSq <= 5.2D * 5.2D) {
            entityData.set(POSE_STATE, POSE_SLOW_TURN);
        } else {
            entityData.set(POSE_STATE, POSE_SIT_BACK);
        }
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!belongsTo(player)) return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer serverPlayer) || dissolving() || settled) {
            return InteractionResult.CONSUME;
        }
        if (interactCooldown > 0) return InteractionResult.CONSUME;
        interactCooldown = 28;

        CompanionRecord rec = CompanionVessel.record(serverPlayer);
        if (!rec.pastRabbitMet()) {
            rec.setPastRabbitMet(true);
            CompanionVessel.commitChanges(serverPlayer);
        }

        // Vessel hijack: if wearing White Rabbit's vessel and offering ANY gentle/friendly interaction,
        // the vessel's muscle memory seizes control and forces the player to pin & strangle her.
        if (rec.embodiedAsRabbit()) {
            ItemStack held = serverPlayer.getMainHandItem();
            boolean friendly = PastRabbitLogic.isFriendlyVesselGesture(
                    held.isEmpty(),
                    held.is(ItemTags.FLOWERS),
                    held.is(Items.FEATHER),
                    CompanionSync.isCareItem(held),
                    held.is(WonderlandLakeContent.DROWNED_LOCKET.get()),
                    held.is(WonderlandLakeContent.SOAKED_CASE_NOTE.get()),
                    PastWatchItem.isPastRelic(held));
            if (friendly && beginVesselStrangle(serverPlayer, held)) {
                return InteractionResult.CONSUME;
            }
            emitBubbles(serverPlayer, 8);
            serverPlayer.playNotifySound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.AMBIENT, 0.35F, 0.65F);
            serverPlayer.displayClientMessage(
                    Component.translatable("message.twilight_wonderland.past_rabbit.embodied_refuse")
                            .withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC),
                    true);
            return InteractionResult.CONSUME;
        }

        // Trigger mute throat-touch + wet-tile tracing gesture (zero vocalization; sequence increments so repeat clicks replay)
        entityData.set(STARTLE_TICKS, 0);
        entityData.set(GESTURE_TICKS, GESTURE_DURATION_TICKS);
        entityData.set(GESTURE_SEQ, gestureSeq() + 1);
        entityData.set(POSE_STATE, POSE_THROAT_GESTURE);
        emitBubbles(serverPlayer, 7);
        serverPlayer.playNotifySound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.AMBIENT, 0.34F, 0.72F);
        if (WonderlandSounds.MUSIC_BOX_BROKEN.isPresent() && interactStep == 0) {
            serverPlayer.playNotifySound(WonderlandSounds.MUSIC_BOX_BROKEN.get(), SoundSource.AMBIENT, 0.18F, 0.84F);
        }

        boolean hasLocket = DrownedLocketItem.isEquipped(serverPlayer)
                || serverPlayer.getMainHandItem().is(WonderlandLakeContent.DROWNED_LOCKET.get())
                || serverPlayer.getOffhandItem().is(WonderlandLakeContent.DROWNED_LOCKET.get());
        int lakeNotes = Integer.bitCount(serverPlayer.getPersistentData()
                .getCompound(TwilightWonderland.MOD_ID).getInt("lakeNoteMask"));

        if (interactStep == 0) {
            interactStep = 1;
            serverPlayer.sendSystemMessage(Component.translatable("message.twilight_wonderland.past_rabbit.trace_time")
                    .withStyle(ChatFormatting.AQUA, ChatFormatting.ITALIC));
            return InteractionResult.CONSUME;
        }

        if (PastRabbitLogic.canGrantKeepsake(rec.pastWatchClaimed(), hasLocket, lakeNotes)) {
            rec.setPastWatchClaimed(true);
            CompanionVessel.commitChanges(serverPlayer);
            giveItem(serverPlayer, new ItemStack(WonderlandLakeContent.PAST_WATCH.get()));
            giveItem(serverPlayer, PastWatchItem.createPastFolio());
            emitBubbles(serverPlayer, 16);
            if (WonderlandSounds.GLASS_KNOCK.isPresent()) {
                serverPlayer.playNotifySound(WonderlandSounds.GLASS_KNOCK.get(), SoundSource.AMBIENT, 0.30F, 0.74F);
            }
            serverPlayer.sendSystemMessage(Component.translatable("message.twilight_wonderland.past_rabbit.grant_keepsake")
                    .withStyle(ChatFormatting.AQUA, ChatFormatting.ITALIC));
            interactStep = 2;
            return InteractionResult.CONSUME;
        }

        if (rec.pastWatchClaimed()) {
            serverPlayer.displayClientMessage(
                    Component.translatable("message.twilight_wonderland.past_rabbit.after_grant")
                            .withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC),
                    true);
        } else if (interactStep == 1) {
            interactStep = 2;
            serverPlayer.sendSystemMessage(Component.translatable("message.twilight_wonderland.past_rabbit.warn_silence")
                    .withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
        } else {
            serverPlayer.displayClientMessage(
                    Component.translatable("message.twilight_wonderland.past_rabbit.need_proof")
                            .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC),
                    true);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (settled || dissolving() || isStrangling()) return false;
        if (source.getEntity() instanceof Player player && !belongsTo(player)) return false;
        if (source.getEntity() instanceof LivingEntity && !(source.getEntity() instanceof Player)) return false;
        boolean damaged = super.hurt(source, amount);
        if (damaged && !level().isClientSide && source.getEntity() instanceof ServerPlayer owner && belongsTo(owner)) {
            // Completely mute: zero scream, only wet sea-slug flinch and pale salt bubbles
            if (WonderlandSounds.WET_SQUELCH.isPresent()) {
                owner.playNotifySound(WonderlandSounds.WET_SQUELCH.get(), SoundSource.AMBIENT, 0.36F, 0.78F);
            }
            if (isAlive()) {
                triggerStartled(owner, true);
            } else {
                emitBubbles(owner, 10);
            }
        }
        return damaged;
    }

    @Override
    public void die(DamageSource source) {
        if (level().isClientSide) {
            super.die(source);
            return;
        }
        if (settled) return;
        settled = true;

        ServerPlayer owner = resolveRecipient();
        if (owner != null && belongsTo(owner)) {
            if (WonderlandSounds.WET_SQUELCH.isPresent()) {
                owner.playNotifySound(WonderlandSounds.WET_SQUELCH.get(), SoundSource.AMBIENT, 0.50F, 0.72F);
            }
            owner.playNotifySound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.AMBIENT, 0.55F, 0.62F);
            emitCollapseParticles(owner);
            ItemEntity salt = spawnAtLocation(new ItemStack(WonderlandLakeContent.TEAR_SALT_CRYSTAL.get(), 4), 0.25F);
            if (salt != null) {
                salt.setTarget(owner.getUUID());
                salt.setDefaultPickUpDelay();
            }
            PastRabbitEncounters.onPastRabbitSlain(owner);
        }
        discard();
    }

    private void tickVesselStrangle(@Nullable ServerPlayer owner) {
        boolean validOwner = owner != null && belongsTo(owner) && owner.isAlive()
                && owner.level() == level() && !owner.isSpectator()
                && CompanionVessel.record(owner).embodiedAsRabbit();
        if (!validOwner) {
            if (owner != null) {
                PastRabbitNetwork.sendAbortStrangle(owner);
            }
            beginSilentDissolve();
            return;
        }

        float baseYaw = anchorYaw();
        setYRot(baseYaw);
        setYBodyRot(baseYaw);
        setYHeadRot(baseYaw);

        // Stabilize player against underwater buoyancy drift & prevent drowning mid-scene
        owner.setAirSupply(owner.getMaxAirSupply());
        owner.setDeltaMovement(0.0D, Math.min(0.0D, owner.getDeltaMovement().y), 0.0D);
        owner.hurtMarked = true;

        int next = strangleTicks() + 1;
        entityData.set(STRANGLE_TICKS, next);

        Vec3 front = Vec3.directionFromRotation(0.0F, baseYaw);
        double throatX = getX() - front.x * 0.20D;
        double throatY = getY() + 0.34D;
        double throatZ = getZ() - front.z * 0.20D;

        if (level() instanceof ServerLevel server && owner.connection != null) {
            if (next == 29) {
                // Beat 1 slam onto the wet Ward-115 porcelain tiles
                server.sendParticles(owner, ParticleTypes.BUBBLE_POP, true,
                        throatX, throatY, throatZ, 14, 0.32D, 0.14D, 0.32D, 0.03D);
                server.sendParticles(owner, ParticleTypes.SPLASH, true,
                        throatX, throatY + 0.05D, throatZ, 12, 0.34D, 0.12D, 0.34D, 0.04D);
            } else if (next >= 41 && next <= 136 && next % 6 == 0) {
                // Fine desperate bubbles squeezing out through her stitched throat under pressure
                int count = next < 98 ? 5 : 3;
                server.sendParticles(owner, ParticleTypes.BUBBLE_POP, true,
                        throatX, throatY, throatZ, count, 0.10D, 0.08D, 0.10D, 0.025D);
            } else if (next == 138) {
                // 6.90s final suture/cartilage snap -> surging plume of trapped air bubbles
                server.sendParticles(owner, ParticleTypes.BUBBLE_POP, true,
                        throatX, throatY, throatZ, 22, 0.18D, 0.16D, 0.18D, 0.04D);
            }
        }

        // 7.40s (148 ticks): authoritative death settlement — drops only tear salt (Option A: 23:59 watch lost forever)
        if (next == PastRabbitStrangleTimeline.KILL_SETTLE_TICKS && !strangleKillSettled) {
            strangleKillSettled = true;
            emitCollapseParticles(owner);
            ItemEntity salt = spawnAtLocation(new ItemStack(WonderlandLakeContent.TEAR_SALT_CRYSTAL.get(), 4), 0.20F);
            if (salt != null) {
                salt.setTarget(owner.getUUID());
                salt.setDefaultPickUpDelay();
            }
            PastRabbitEncounters.onPastRabbitStrangledInVessel(owner);
        }

        // 8.60s (172 ticks): after 1.2s of dead stillness, silently dissolve into salt & bubbles right before her eyes
        if (next >= PastRabbitStrangleTimeline.DISSOLVE_START_TICKS) {
            beginSilentDissolve();
        }
    }

    private void emitBubbles(ServerPlayer viewer, int count) {
        if (level() instanceof ServerLevel server && viewer.connection != null) {
            server.sendParticles(viewer, ParticleTypes.BUBBLE_POP, true,
                    getX(), getY() + 0.85D, getZ(), count, 0.26D, 0.28D, 0.26D, 0.02D);
        }
    }

    private void emitCollapseParticles(ServerPlayer viewer) {
        if (level() instanceof ServerLevel server && viewer.connection != null) {
            server.sendParticles(viewer, ParticleTypes.SNOWFLAKE, true,
                    getX(), getY() + 0.70D, getZ(), 22, 0.32D, 0.38D, 0.32D, 0.02D);
            server.sendParticles(viewer, ParticleTypes.BUBBLE_POP, true,
                    getX(), getY() + 0.65D, getZ(), 18, 0.30D, 0.32D, 0.30D, 0.03D);
        }
    }

    private void giveItem(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack)) {
            ItemEntity dropped = spawnAtLocation(stack, 0.25F);
            if (dropped != null) {
                dropped.setTarget(player.getUUID());
                dropped.setDefaultPickUpDelay();
            }
        }
        player.inventoryMenu.broadcastChanges();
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
    @Override public boolean canBreatheUnderwater() { return true; }
    @Override public boolean isPushedByFluid() { return false; }
    @Override public boolean broadcastToPlayer(ServerPlayer player) { return belongsTo(player) && super.broadcastToPlayer(player); }
    @Override public boolean isInvisibleTo(Player player) { return !belongsTo(player) || super.isInvisibleTo(player); }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        recipientId().ifPresent(id -> tag.putUUID("Recipient", id));
        tag.putFloat("AnchorYaw", anchorYaw());
        tag.putBoolean("DebugSummoned", debugSummoned);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("Recipient")) entityData.set(RECIPIENT, Optional.of(tag.getUUID("Recipient")));
        if (tag.contains("AnchorYaw")) entityData.set(ANCHOR_YAW, tag.getFloat("AnchorYaw"));
        debugSummoned = tag.getBoolean("DebugSummoned");
        // Transient personal entity — dissolve cleanly if unexpectedly reloaded
        beginSilentDissolve();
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
        controllers.add(new AnimationController<>(this, "body", 6, state -> {
            int pose = poseState();
            if (pose == POSE_STRANGLED) {
                int seq = strangleSeq();
                if (seq != clientLastStrangleSeq) {
                    clientLastStrangleSeq = seq;
                    state.getController().forceAnimationReset();
                }
                return state.setAndContinue(RawAnimation.begin()
                        .then("animation.sea_bunny.strangled_pinned", Animation.LoopType.HOLD_ON_LAST_FRAME));
            }
            if (pose == POSE_DISSOLVING) {
                return state.setAndContinue(RawAnimation.begin()
                        .then("animation.sea_bunny.dissolve", Animation.LoopType.HOLD_ON_LAST_FRAME));
            }
            if (pose == POSE_RECOIL_EMBODIED) {
                return state.setAndContinue(RawAnimation.begin().thenLoop("animation.sea_bunny.recoil_embodied"));
            }
            if (pose == POSE_STARTLED) {
                int seq = startleSeq();
                if (seq != clientLastStartleSeq) {
                    clientLastStartleSeq = seq;
                    state.getController().forceAnimationReset();
                }
                return state.setAndContinue(RawAnimation.begin()
                        .then("animation.sea_bunny.startled", Animation.LoopType.PLAY_ONCE));
            }
            if (pose == POSE_THROAT_GESTURE) {
                int seq = gestureSeq();
                if (seq != clientLastGestureSeq) {
                    clientLastGestureSeq = seq;
                    state.getController().forceAnimationReset();
                }
                return state.setAndContinue(RawAnimation.begin()
                        .then("animation.sea_bunny.throat_gesture", Animation.LoopType.PLAY_ONCE));
            }
            if (pose == POSE_SLOW_TURN) {
                return state.setAndContinue(RawAnimation.begin().thenLoop("animation.sea_bunny.slow_turn"));
            }
            return state.setAndContinue(RawAnimation.begin().thenLoop("animation.sea_bunny.sit_still"));
        }));

        controllers.add(new AnimationController<>(this, "blink", 0, state -> {
            if (dissolving() || isStrangling()) {
                return software.bernie.geckolib.core.object.PlayState.STOP;
            }
            String anim = clientPeeled ? "animation.sea_bunny.blink_peeled" : "animation.sea_bunny.blink";
            return state.setAndContinue(RawAnimation.begin().thenLoop(anim));
        }));
    }
}
