package dev.twilightwonderland.lake;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.bond.BondScene;
import dev.twilightwonderland.client.lake.PastRabbitEmbraceTimeline;
import dev.twilightwonderland.client.lake.PastRabbitStrangleTimeline;
import dev.twilightwonderland.companion.CompanionNetwork;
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
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The Past Rabbit ("海兔子 / 过去兔", 23:59 — the silenced former Timekeeper Rabbit):
 * Strictly per-player transient entity anchored inside a lighthouse-free Sunken Ward-115 Sanctum
 * vault. Completely mute, immobile, and non-hostile; she only materializes when the Zero-Hour
 * White Rabbit is absent, recoils in silent terror if approached inside White Rabbit's vessel,
 * and silently collapses into salt crystals and bubbles if slain.
 */
public final class PastRabbitEntity extends PathfinderMob implements GeoEntity, BondScene.Actor {
    public static final int POSE_SIT_BACK = 0;
    public static final int POSE_SLOW_TURN = 1;
    public static final int POSE_THROAT_GESTURE = 2;
    public static final int POSE_RECOIL_EMBODIED = 3;
    public static final int POSE_DISSOLVING = 4;
    public static final int POSE_STARTLED = 5;
    public static final int POSE_STRANGLED = 6;
    /** Killed outside the vessel-hijack cinematic: a short collapse, then a lootable body on the tiles. */
    public static final int POSE_SLAIN_CORPSE = 7;
    public static final int POSE_LISTEN = 8;
    private static final RawAnimation LISTEN = RawAnimation.begin().thenPlayAndHold("animation.sea_bunny.listen_tide");

    public static final int CORPSE_NONE = 0;
    /** Body is still there and can be right-clicked once for its remaining belongings. */
    public static final int CORPSE_LOOTABLE = 1;
    public static final int CORPSE_LOOTED = 2;
    /** Continuous seconds unseen before a corpse is allowed to vanish. */
    public static final int CORPSE_UNSEEN_GRACE_TICKS = 10;
    public static final double CORPSE_VANISH_DISTANCE = 48.0D;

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
    private static final EntityDataAccessor<Float> LISTEN_YAW =
            SynchedEntityData.defineId(PastRabbitEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> STRANGLE_TICKS =
            SynchedEntityData.defineId(PastRabbitEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> STRANGLE_SEQ =
            SynchedEntityData.defineId(PastRabbitEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> CORPSE_STATE =
            SynchedEntityData.defineId(PastRabbitEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> CORPSE_TICKS =
            SynchedEntityData.defineId(PastRabbitEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> CORPSE_STRANGLED =
            SynchedEntityData.defineId(PastRabbitEntity.class, EntityDataSerializers.INT);

    private final AnimatableInstanceCache animationCache = GeckoLibUtil.createInstanceCache(this);
    private boolean debugSummoned;
    private boolean settled;
    private boolean greetedThisVisit;
    private boolean embodiedWarnedThisVisit;
    private boolean strangleKillSettled;
    private final List<ItemStack> corpseLoot = new ArrayList<>();
    private boolean corpseBoxActive;
    private boolean corpseHasBeenSeen;
    private int corpseUnseenTicks;
    private int interactStep;
    private int interactCooldown;
    private int rushStartleCooldown;
    @Nullable private BondScene listening;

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
        entityData.define(LISTEN_YAW, 0.0F);
        entityData.define(STRANGLE_TICKS, 0);
        entityData.define(STRANGLE_SEQ, 0);
        entityData.define(CORPSE_STATE, CORPSE_NONE);
        entityData.define(CORPSE_TICKS, 0);
        entityData.define(CORPSE_STRANGLED, 0);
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

    @Override public boolean inBondScene() { return poseState() == POSE_LISTEN; }
    @Override public float sceneYaw() { return entityData.get(LISTEN_YAW); }
    @Override public boolean performingFor(ServerPlayer player) { return listening != null && listening.viewer() == player; }

    void beginListening(ServerPlayer player) {
        listening = BondScene.begin(this, player, PastRabbitEmbraceTimeline.DURATION_TICKS);
        entityData.set(LISTEN_YAW, listening.yaw());
        entityData.set(STARTLE_TICKS, 0);
        entityData.set(GESTURE_TICKS, 0);
        entityData.set(POSE_STATE, POSE_LISTEN);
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

    public boolean isCorpse() {
        return entityData.get(CORPSE_STATE) != CORPSE_NONE;
    }

    public int corpseState() {
        return entityData.get(CORPSE_STATE);
    }

    public int corpseTicks() {
        return entityData.get(CORPSE_TICKS);
    }

    public boolean corpseLooted() {
        return corpseState() == CORPSE_LOOTED;
    }

    /** True when this body died in the vessel-hijack strangulation rather than by a weapon. */
    public boolean strangledCorpse() {
        return entityData.get(CORPSE_STRANGLED) != 0;
    }

    /** True once the pinned body has finished its death throes and can be looted by right-click. */
    public boolean canLootCorpse() {
        return isCorpse() && !dissolving()
                && (poseState() != POSE_STRANGLED || strangleTicks() >= PastRabbitStrangleTimeline.DURATION_TICKS);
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
        if (settled || dissolving() || inBondScene() || isStrangling() || isCorpse()) return false;
        if (!CompanionVessel.record(owner).embodiedAsRabbit()) return false;

        Vec3 toPlayer = new Vec3(owner.getX() - getX(), 0.0D, owner.getZ() - getZ());
        float facePlayerYaw = toPlayer.lengthSqr() > 1.0E-4D
                ? (float) (Mth.atan2(toPlayer.z, toPlayer.x) * Mth.RAD_TO_DEG) - 90.0F
                : Mth.wrapDegrees(owner.getYRot() + 180.0F);
        entityData.set(ANCHOR_YAW, facePlayerYaw);
        setYRot(facePlayerYaw);
        yRotO = facePlayerYaw;
        setYBodyRot(facePlayerYaw);
        yBodyRotO = facePlayerYaw;
        setYHeadRot(facePlayerYaw);
        yHeadRotO = facePlayerYaw;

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

        // Guide the owner to the standing spot the cinematic will rise back into, so releasing the
        // camera never snaps. The client camera still starts from whatever eye position it receives.
        Vec3 front = Vec3.directionFromRotation(0.0F, facePlayerYaw);
        Vec3 idealSpot = new Vec3(getX() + front.x * 0.98D, getY(), getZ() + front.z * 0.98D);
        if (owner.distanceToSqr(this) <= 8.0D * 8.0D && isSafeStandPos(idealSpot)) {
            owner.teleportTo(owner.serverLevel(), idealSpot.x, idealSpot.y, idealSpot.z,
                    Mth.wrapDegrees(facePlayerYaw + 180.0F), 24.0F);
            owner.setDeltaMovement(Vec3.ZERO);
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
        if (dissolving() || settled || inBondScene()) return;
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
        listening = null;
        entityData.set(POSE_STATE, POSE_DISSOLVING);
        entityData.set(DISSOLVE_TICKS, 0);
    }

    @Override
    public void tick() {
        super.tick();
        int poseNow = poseState();
        if (poseNow == POSE_LISTEN) BondScene.face(this, sceneYaw());
        if (poseNow == POSE_STRANGLED || poseNow == POSE_SLAIN_CORPSE || isCorpse()) {
            float anchor = anchorYaw();
            setYRot(anchor);
            yRotO = anchor;
            yBodyRot = anchor;
            yBodyRotO = anchor;
            yHeadRot = anchor;
            yHeadRotO = anchor;
        }
        if (level().isClientSide && !corpseBoxActive && isCorpse()) {
            corpseBoxActive = true;
            setBoundingBox(lyingBoundingBox());
        }
    }

    @Override
    protected AABB makeBoundingBox() {
        if (corpseBoxActive) {
            return lyingBoundingBox();
        }
        return super.makeBoundingBox();
    }

    /**
     * While the body lies across the wet tiles, the vanilla standing hitbox would only cover the
     * waist pivot and right-clicking her head or hem would miss. This world-aligned box wraps the
     * whole reclined silhouette (head toward -front, skirt and feet toward the player).
     */
    private AABB lyingBoundingBox() {
        Vec3 front = Vec3.directionFromRotation(0.0F, anchorYaw());
        Vec3 right = new Vec3(-front.z, 0.0D, front.x);
        double centerX = getX() + front.x * 0.30D;
        double centerZ = getZ() + front.z * 0.30D;
        double halfLen = 0.86D;
        double halfWid = 0.40D;
        double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
        for (int along = -1; along <= 1; along += 2) {
            for (int across = -1; across <= 1; across += 2) {
                double cx = centerX + front.x * halfLen * along + right.x * halfWid * across;
                double cz = centerZ + front.z * halfLen * along + right.z * halfWid * across;
                minX = Math.min(minX, cx);
                maxX = Math.max(maxX, cx);
                minZ = Math.min(minZ, cz);
                maxZ = Math.max(maxZ, cz);
            }
        }
        return new AABB(minX, getY(), minZ, maxX, getY() + 0.62D, maxZ);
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
    public void aiStep() {
        if (listening != null) {
            ServerPlayer viewer = listening.viewer();
            if (belongsTo(viewer) && !CompanionVessel.record(viewer).embodiedAsRabbit() && listening.tick(this)) {
                viewer.setAirSupply(viewer.getMaxAirSupply());
                return;
            }
            listening = null;
            // The original away-facing anchor belongs to the encounter, not the performance.
            BondScene.face(this, anchorYaw());
            entityData.set(POSE_STATE, POSE_SIT_BACK);
        }
        super.aiStep();
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (settled || !isAlive()) return;
        if (interactCooldown > 0) interactCooldown--;
        if (rushStartleCooldown > 0) rushStartleCooldown--;

        ServerPlayer owner = resolveRecipient();
        if (dissolving()) {
            int next = dissolveTicks() + 1;
            entityData.set(DISSOLVE_TICKS, next);
            if (owner != null && next % 4 == 0) {
                emitBubbles(owner, isCorpse() ? 2 : 4);
            }
            if (next >= DISSOLVE_DURATION_TICKS) {
                if (owner != null) emitBubbles(owner, 14);
                settled = true;
                discard();
            }
            return;
        }
        if (isStrangling()) {
            tickVesselStrangle(owner);
            return;
        }
        if (poseState() == POSE_SLAIN_CORPSE || isCorpse()) {
            tickCorpse(owner);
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
                narrate(owner, Component.translatable("message.twilight_wonderland.past_rabbit.embodied_recoil")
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
        if (isCorpse()) {
            return lootCorpse(serverPlayer);
        }
        if (interactCooldown > 0 || inBondScene()) return InteractionResult.CONSUME;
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
            narrate(serverPlayer, Component.translatable("message.twilight_wonderland.past_rabbit.embodied_refuse")
                    .withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
            return InteractionResult.CONSUME;
        }

        // Trigger mute throat-touch + wet-tile tracing gesture (zero vocalization; sequence increments so repeat clicks replay)
        triggerSilentGesture(serverPlayer, 7);
        if (WonderlandSounds.MUSIC_BOX_BROKEN.isPresent() && interactStep == 0) {
            serverPlayer.playNotifySound(WonderlandSounds.MUSIC_BOX_BROKEN.get(), SoundSource.AMBIENT, 0.18F, 0.84F);
        }

        boolean hasLocket = DrownedLocketItem.isEquipped(serverPlayer)
                || serverPlayer.getMainHandItem().is(WonderlandLakeContent.DROWNED_LOCKET.get())
                || serverPlayer.getOffhandItem().is(WonderlandLakeContent.DROWNED_LOCKET.get());
        int lakeNotes = Integer.bitCount(serverPlayer.getPersistentData()
                .getCompound(TwilightWonderland.MOD_ID).getInt("lakeNoteMask"));

        Component initialLine;
        if (interactStep == 0) {
            interactStep = 1;
            initialLine = Component.translatable("message.twilight_wonderland.past_rabbit.trace_time");
        } else if (PastRabbitLogic.canGrantKeepsake(rec.pastWatchClaimed(), hasLocket, lakeNotes)) {
            grantPastWatchKeepsake(serverPlayer);
            interactStep = 2;
            initialLine = Component.translatable("message.twilight_wonderland.past_rabbit.grant_keepsake");
        } else {
            initialLine = null;
        }
        PastRabbitDialogue.openDialogue(serverPlayer, this, initialLine);
        return InteractionResult.CONSUME;
    }

    /** Replays her silent throat/bubble gesture cleanly when comforted or gifted via the bond UI. */
    void triggerSilentGesture(ServerPlayer player, int bubbleCount) {
        if (inBondScene()) return;
        entityData.set(STARTLE_TICKS, 0);
        entityData.set(GESTURE_TICKS, GESTURE_DURATION_TICKS);
        entityData.set(GESTURE_SEQ, gestureSeq() + 1);
        entityData.set(POSE_STATE, POSE_THROAT_GESTURE);
        emitBubbles(player, bubbleCount);
        player.playNotifySound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.AMBIENT, 0.34F, 0.72F);
    }

    /** Grants Past Watch & Case Note -01 once, preserving the original proof path and supporting Lv.2 bond. */
    void grantPastWatchKeepsake(ServerPlayer serverPlayer) {
        CompanionRecord rec = CompanionVessel.record(serverPlayer);
        if (rec.pastWatchClaimed()) return;
        rec.setPastWatchClaimed(true);
        CompanionVessel.commitChanges(serverPlayer);
        giveItem(serverPlayer, new ItemStack(WonderlandLakeContent.PAST_WATCH.get()));
        giveItem(serverPlayer, PastWatchItem.createPastFolio());
        emitBubbles(serverPlayer, 16);
        if (WonderlandSounds.GLASS_KNOCK.isPresent()) {
            serverPlayer.playNotifySound(WonderlandSounds.GLASS_KNOCK.get(), SoundSource.AMBIENT, 0.30F, 0.74F);
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (settled || dissolving() || inBondScene() || isStrangling() || isCorpse()) return false;
        if (source.getEntity() instanceof Player player && !belongsTo(player)) return false;
        if (source.getEntity() instanceof LivingEntity && !(source.getEntity() instanceof Player)) return false;

        // Lethal blows do not enter vanilla death/removal. The Past Rabbit collapses into a
        // persistent, right-clickable body; her belongings are taken from the corpse itself.
        if (!level().isClientSide && amount >= getHealth()) {
            ServerPlayer owner = resolveRecipient();
            if (owner != null && belongsTo(owner)) {
                setHealth(1.0F);
                invulnerableTime = 20;
                hurtTime = 10;
                settleSlainCorpse(owner, source);
                return true;
            }
        }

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

    private void settleSlainCorpse(ServerPlayer owner, DamageSource source) {
        entityData.set(POSE_STATE, POSE_SLAIN_CORPSE);
        entityData.set(CORPSE_TICKS, 0);
        markCorpse(false);
        if (WonderlandSounds.WET_SQUELCH.isPresent()) {
            owner.playNotifySound(WonderlandSounds.WET_SQUELCH.get(), SoundSource.AMBIENT, 0.46F, 0.70F);
        }
        owner.playNotifySound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.AMBIENT, 0.42F, 0.62F);
        emitCollapseParticles(owner);
        PastRabbitEncounters.onPastRabbitSlain(owner);
    }

    @Override
    public void die(DamageSource source) {
        if (level().isClientSide) {
            super.die(source);
            return;
        }
        if (settled || isCorpse()) return;
        // Fallback path only (normal lethal damage is intercepted in hurt before vanilla death).
        ServerPlayer owner = resolveRecipient();
        if (owner != null && belongsTo(owner)) {
            settleSlainCorpse(owner, source);
            return;
        }
        super.die(source);
        discard();
    }

    private void markCorpse(boolean strangled) {
        corpseLoot.clear();
        corpseLoot.add(new ItemStack(WonderlandLakeContent.TEAR_SALT_CRYSTAL.get(), 4));
        if (!strangled) {
            // Direct slaying is the colder, "strict" route: the 23:59 watch and the soaked folio
            // remain in her sleeves and must be prised out of the body by right-clicking it.
            corpseLoot.add(new ItemStack(WonderlandLakeContent.PAST_WATCH.get()));
            corpseLoot.add(PastWatchItem.createPastFolio());
        }
        entityData.set(CORPSE_STATE, CORPSE_LOOTABLE);
        entityData.set(CORPSE_TICKS, 0);
        entityData.set(CORPSE_STRANGLED, strangled ? 1 : 0);
        corpseHasBeenSeen = false;
        corpseUnseenTicks = 0;
        corpseBoxActive = true;
        setBoundingBox(lyingBoundingBox());
    }

    private InteractionResult lootCorpse(ServerPlayer player) {
        if (!canLootCorpse()) return InteractionResult.CONSUME;
        if (corpseState() == CORPSE_LOOTED) {
            narrate(player, Component.translatable("message.twilight_wonderland.past_rabbit.corpse_empty")
                    .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
            return InteractionResult.CONSUME;
        }
        for (ItemStack stack : corpseLoot) {
            if (stack.isEmpty()) continue;
            ItemStack give = stack.copy();
            if (!player.getInventory().add(give)) {
                ItemEntity dropped = spawnAtLocation(give, 0.35F);
                if (dropped != null) {
                    dropped.setTarget(player.getUUID());
                    dropped.setDefaultPickUpDelay();
                }
            }
        }
        corpseLoot.clear();
        entityData.set(CORPSE_STATE, CORPSE_LOOTED);
        player.inventoryMenu.broadcastChanges();
        player.playNotifySound(SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.55F, 0.72F);
        if (WonderlandSounds.WET_SQUELCH.isPresent()) {
            player.playNotifySound(WonderlandSounds.WET_SQUELCH.get(), SoundSource.PLAYERS, 0.30F, 0.64F);
        }
        narrate(player, Component.translatable("message.twilight_wonderland.past_rabbit.corpse_loot")
                .withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
        return InteractionResult.CONSUME;
    }

    private void tickVesselStrangle(@Nullable ServerPlayer owner) {
        if (strangleTicks() >= PastRabbitStrangleTimeline.DURATION_TICKS) {
            // The pinned animation has finished; the body is now a resting corpse regulated by
            // who can actually still see it rather than a timer.
            tickCorpse(owner);
            return;
        }
        boolean validOwner = owner != null && belongsTo(owner) && owner.isAlive()
                && owner.level() == level() && !owner.isSpectator()
                && CompanionVessel.record(owner).embodiedAsRabbit();
        if (!validOwner) {
            if (owner != null) {
                PastRabbitNetwork.sendAbortStrangle(owner);
            }
            if (isCorpse()) {
                tickCorpse(owner);
            } else {
                beginSilentDissolve();
            }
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

        int next = Math.min(PastRabbitStrangleTimeline.DURATION_TICKS, strangleTicks() + 1);
        entityData.set(STRANGLE_TICKS, next);

        Vec3 front = Vec3.directionFromRotation(0.0F, baseYaw);
        Vec3 side = new Vec3(front.z, 0.0D, -front.x);
        float tSec = next / 20.0F;
        double backoff = PastRabbitStrangleTimeline.bodyBackoffBlocks(tSec);
        float pounceBlend = PastRabbitStrangleTimeline.smoothstep(
                PastRabbitStrangleTimeline.BEAT1_POUNCE_START_SEC, PastRabbitStrangleTimeline.BEAT1_PIN_IMPACT_SEC, tSec);
        // Exact seated -> supine lips & stitched-throat landmarks (seated torso sits forward of Waist pivot)
        double mouthAlong = Mth.lerp(pounceBlend, 0.255F, -0.305F) - backoff;
        double mouthX = getX() + front.x * mouthAlong;
        double mouthY = getY() + Mth.lerp(pounceBlend, 0.710F, 0.505F);
        double mouthZ = getZ() + front.z * mouthAlong;
        double throatAlong = Mth.lerp(pounceBlend, 0.135F, PastRabbitStrangleTimeline.THROAT_FORWARD_REL) - backoff;
        double throatX = getX() + front.x * throatAlong;
        double throatY = getY() + Mth.lerp(pounceBlend, 0.640F, 0.405F);
        double throatZ = getZ() + front.z * throatAlong;
        int cornerTick = Math.round(PastRabbitStrangleTimeline.BEAT0_CORNERED_SEC * 20.0F);
        int foreplayTick = Math.round(PastRabbitStrangleTimeline.BEAT0_CARESS_SEC * 20.0F);
        int pinTick = Math.round(PastRabbitStrangleTimeline.BEAT1_PIN_IMPACT_SEC * 20.0F);
        int suffocateTick = Math.round(PastRabbitStrangleTimeline.BEAT3_SUFFOCATE_SEC * 20.0F);
        int weakenTick = Math.round(PastRabbitStrangleTimeline.BEAT3_WEAKEN_SEC * 20.0F);
        int archTick = Math.round(PastRabbitStrangleTimeline.BEAT4_ARCH_SEC * 20.0F);

        if (level() instanceof ServerLevel server && owner.connection != null) {
            if (next >= cornerTick && next < pinTick - 4) {
                // Urgent mute strings of small tearful bubbles spilling straight from her sewn lips in the corner
                int period = next < foreplayTick ? 5 : 7;
                if ((next - cornerTick) % period == 0) {
                    double lateral = (((next - cornerTick) / period) % 2 == 0 ? 0.045D : -0.045D);
                    server.sendParticles(owner, ParticleTypes.BUBBLE_POP, true,
                            mouthX + side.x * lateral, mouthY, mouthZ + side.z * lateral,
                            next < foreplayTick ? 3 : 2, 0.032D, 0.028D, 0.032D, 0.014D);
                }
            } else if (next == pinTick) {
                // Twin flank porcelain ripples + choked gasp of trapped bubbles from her lips on pounce impact
                server.sendParticles(owner, ParticleTypes.BUBBLE_POP, true,
                        throatX + side.x * 0.34D, getY() + 0.15D, throatZ + side.z * 0.34D,
                        8, 0.14D, 0.04D, 0.14D, 0.018D);
                server.sendParticles(owner, ParticleTypes.BUBBLE_POP, true,
                        throatX - side.x * 0.34D, getY() + 0.15D, throatZ - side.z * 0.34D,
                        8, 0.14D, 0.04D, 0.14D, 0.018D);
                server.sendParticles(owner, ParticleTypes.BUBBLE_POP, true,
                        mouthX, mouthY, mouthZ,
                        5, 0.045D, 0.035D, 0.045D, 0.020D);
            } else if (next >= pinTick + 2 && next <= archTick - 6) {
                // Frantic broken bubbles from lips & throat sutures during fierce struggle -> slower fragile bubbles as she weakens
                boolean frantic = next < suffocateTick;
                boolean fading = next >= weakenTick;
                int period = frantic ? 4 : (fading ? 14 : 9);
                if (next % period == 0) {
                    int count = frantic ? 3 : (fading ? 1 : 2);
                    boolean fromLips = ((next / period) % 2 == 0);
                    double lateral = (((next / period) % 3) - 1) * (fromLips ? 0.045D : 0.085D);
                    double px = (fromLips ? mouthX : throatX) + side.x * lateral;
                    double py = fromLips ? mouthY : throatY;
                    double pz = (fromLips ? mouthZ : throatZ) + side.z * lateral;
                    server.sendParticles(owner, ParticleTypes.BUBBLE_POP, true,
                            px, py, pz,
                            count, 0.040D, 0.032D, 0.040D, frantic ? 0.018D : 0.010D);
                }
            } else if (next == archTick) {
                // Final silent arch -> surging twin plumes of trapped air bubbles along the collar flanks & lips
                server.sendParticles(owner, ParticleTypes.BUBBLE_POP, true,
                        throatX + side.x * 0.16D, throatY, throatZ + side.z * 0.16D,
                        9, 0.10D, 0.07D, 0.10D, 0.022D);
                server.sendParticles(owner, ParticleTypes.BUBBLE_POP, true,
                        throatX - side.x * 0.16D, throatY, throatZ - side.z * 0.16D,
                        9, 0.10D, 0.07D, 0.10D, 0.022D);
                server.sendParticles(owner, ParticleTypes.BUBBLE_POP, true,
                        mouthX, mouthY, mouthZ,
                        6, 0.05D, 0.04D, 0.05D, 0.020D);
            }
        }

        // 13.80s (276 ticks): authoritative death settlement. Nothing pops out of the body and the
        // corpse does NOT dissolve: it remains on the tiles, lootable by right-click, until nobody
        // who can perceive her is looking any more.
        if (next == PastRabbitStrangleTimeline.KILL_SETTLE_TICKS && !strangleKillSettled) {
            strangleKillSettled = true;
            markCorpse(true);
            emitCollapseParticles(owner);
            PastRabbitEncounters.onPastRabbitStrangledInVessel(owner);
        }
    }

    /**
     * Corpse stewardship: stays exactly where it fell while anyone can see it, starts its silent
     * dissolve only after every viewer has lost sight of it (with a tiny grace window so a single
     * blink or a particle flicker does not erase it), and never drops its loot on the floor.
     */
    private void tickCorpse(@Nullable ServerPlayer owner) {
        if (!(level() instanceof ServerLevel server)) return;
        if (corpseTicks() < 600) {
            entityData.set(CORPSE_TICKS, corpseTicks() + 1);
        }

        boolean seen = false;
        for (ServerPlayer viewer : server.players()) {
            if (viewer.level() != level() || viewer.isSpectator()) continue;
            if (isInvisibleTo(viewer)) continue;
            if (isCorpseVisibleTo(viewer)) {
                seen = true;
                break;
            }
        }

        if (seen) {
            corpseHasBeenSeen = true;
            corpseUnseenTicks = 0;
        } else {
            corpseUnseenTicks++;
            int grace = corpseHasBeenSeen ? CORPSE_UNSEEN_GRACE_TICKS : 120;
            if (corpseUnseenTicks >= grace) {
                beginSilentDissolve();
                return;
            }
        }

        // A thin bubble of trapped air breaks from the stitched throat every so often while she
        // still has something left in her sleeves.
        if (!corpseLooted() && corpseTicks() > 24 && corpseTicks() % 38 == 0
                && owner != null && owner.level() == level() && owner.connection != null) {
            Vec3 front = Vec3.directionFromRotation(0.0F, anchorYaw());
            server.sendParticles(owner, ParticleTypes.BUBBLE_POP, true,
                    getX() - front.x * 0.25D, getY() + 0.35D, getZ() - front.z * 0.25D,
                    1, 0.08D, 0.03D, 0.08D, 0.004D);
        }
    }

    private boolean isCorpseVisibleTo(ServerPlayer viewer) {
        Vec3 eye = viewer.getEyePosition();
        Vec3 front = Vec3.directionFromRotation(0.0F, anchorYaw());
        Vec3 target = new Vec3(getX() + front.x * 0.15D, getY() + 0.32D, getZ() + front.z * 0.15D);
        Vec3 to = target.subtract(eye);
        double distSq = to.lengthSqr();
        if (distSq > CORPSE_VANISH_DISTANCE * CORPSE_VANISH_DISTANCE) return false;
        if (distSq < 1.0E-4D) return true;
        double dot = viewer.getLookAngle().dot(to.scale(1.0D / Math.sqrt(distSq)));
        // Generous ~80 degree cone: peripheral vision still counts as seeing her, so she only
        // vanishes when the player has genuinely turned away or left.
        if (dot < 0.16D) return false;
        BlockHitResult hit = viewer.level().clip(new ClipContext(
                eye, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, viewer));
        return hit.getType() == HitResult.Type.MISS || hit.getLocation().distanceToSqr(target) < 0.36D;
    }

    /** Presents Past Rabbit prose in the fixed whisper strip; she never speaks through chat or a modal box. */
    private void narrate(ServerPlayer viewer, Component line) {
        CompanionNetwork.sendRabbitWhisper(viewer, CompanionNetwork.DialogueSpeaker.PAST_RABBIT, line);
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
            if (pose == POSE_LISTEN) {
                state.getController().setTransitionLength(0);
                return state.setAndContinue(LISTEN);
            }
            if (pose == POSE_STRANGLED) {
                state.getController().setTransitionLength(0);
                int seq = strangleSeq();
                if (seq != clientLastStrangleSeq) {
                    clientLastStrangleSeq = seq;
                    state.getController().forceAnimationReset();
                }
                return state.setAndContinue(RawAnimation.begin()
                        .then("animation.sea_bunny.strangled_pinned", Animation.LoopType.HOLD_ON_LAST_FRAME));
            }
            state.getController().setTransitionLength(6);
            if (pose == POSE_SLAIN_CORPSE) {
                return state.setAndContinue(RawAnimation.begin()
                        .then("animation.sea_bunny.slain_corpse", Animation.LoopType.HOLD_ON_LAST_FRAME));
            }
            if (pose == POSE_DISSOLVING) {
                String clip;
                if (!isCorpse()) {
                    clip = "animation.sea_bunny.dissolve";
                } else if (strangledCorpse()) {
                    clip = "animation.sea_bunny.corpse_dissolve";
                } else {
                    clip = "animation.sea_bunny.slain_corpse_dissolve";
                }
                return state.setAndContinue(RawAnimation.begin()
                        .then(clip, Animation.LoopType.HOLD_ON_LAST_FRAME));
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
            if (dissolving() || inBondScene() || isStrangling() || isCorpse() || poseState() == POSE_SLAIN_CORPSE) {
                return software.bernie.geckolib.core.object.PlayState.STOP;
            }
            String anim = clientPeeled ? "animation.sea_bunny.blink_peeled" : "animation.sea_bunny.blink";
            return state.setAndContinue(RawAnimation.begin().thenLoop(anim));
        }));
    }
}
