package dev.twilightwonderland.companion;

import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.messenger.MessengerBook;
import dev.twilightwonderland.narrative.WonderlandArchiveBooks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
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
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.*;
import software.bernie.geckolib.util.GeckoLibUtil;
import top.theillusivec4.curios.api.CuriosApi;

import javax.annotation.Nullable;
import java.lang.ref.WeakReference;
import java.util.Optional;
import java.util.UUID;

/**
 * Manifested Alice White-Rabbit companion bound to a player's Soul-Vessel (Rabbit Charm).
 * Supports full equipment, player-identical Curios slots, 27-slot backpack, TouhouLittleMaid-inspired
 * tactical AI (Focus Small / Focus Boss / Balanced / Survival + Melee / Ranged), and Pocket Watch
 * drag-teleport tactical anchoring.
 */
public final class WonderlandCompanion extends PathfinderMob implements GeoEntity {
    private static final EntityDataAccessor<Optional<UUID>> OWNER =
            SynchedEntityData.defineId(WonderlandCompanion.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<String> TASK_ID =
            SynchedEntityData.defineId(WonderlandCompanion.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Byte> TARGET_STRATEGY =
            SynchedEntityData.defineId(WonderlandCompanion.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> COMBAT_STYLE =
            SynchedEntityData.defineId(WonderlandCompanion.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Boolean> PICKUP_ENABLED =
            SynchedEntityData.defineId(WonderlandCompanion.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> BOND_SYNC =
            SynchedEntityData.defineId(WonderlandCompanion.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ARCHIVE_COUNT_SYNC =
            SynchedEntityData.defineId(WonderlandCompanion.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> RUNNING =
            SynchedEntityData.defineId(WonderlandCompanion.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> TALK_TICKS =
            SynchedEntityData.defineId(WonderlandCompanion.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ATTACK_TICKS =
            SynchedEntityData.defineId(WonderlandCompanion.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> HURT_ANIM_TICKS =
            SynchedEntityData.defineId(WonderlandCompanion.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> PAT_TICKS =
            SynchedEntityData.defineId(WonderlandCompanion.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> PEEK_SHY_TICKS =
            SynchedEntityData.defineId(WonderlandCompanion.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> HAPPY_TICKS =
            SynchedEntityData.defineId(WonderlandCompanion.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> CURIOUS_BEG =
            SynchedEntityData.defineId(WonderlandCompanion.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> SLEEPY_DOZE =
            SynchedEntityData.defineId(WonderlandCompanion.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> HUG_TICKS =
            SynchedEntityData.defineId(WonderlandCompanion.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> HUG_KISS =
            SynchedEntityData.defineId(WonderlandCompanion.class, EntityDataSerializers.BOOLEAN);

    private final AnimatableInstanceCache animationCache = GeckoLibUtil.createInstanceCache(this);
    private final CompanionTactics tactics = new CompanionTactics();
    private WeakReference<ServerPlayer> cachedOwner = new WeakReference<>(null);
    private int strikeCooldown;
    private int rangedCooldown;
    private int eatCooldown;
    private int defensiveBlinkCooldown;
    private int peekSustainedTicks;
    private int peekCooldownTicks;
    private int peekCount;
    private int patStreak;
    private long lastPatGameTime = Long.MIN_VALUE;
    private long nextPatBondGameTime = Long.MIN_VALUE;
    private int begWhisperCooldown;
    private int seatedIdleTicks;
    private int sleepyWhisperCooldown;
    private int victoryCheerCooldown;
    private int dialogueFocusTicks;
    private boolean rewound;
    @Nullable
    private Vec3 anchorPos;
    private int anchorTicks;

    public WonderlandCompanion(EntityType<? extends WonderlandCompanion> type, Level level) {
        super(type, level);
        setCanPickUpLoot(false);
        setMaxUpStep(1.1F);
        xpReward = 0;
        if (getNavigation() instanceof GroundPathNavigation nav) {
            nav.setCanOpenDoors(true);
            nav.setCanPassDoors(true);
        }
        setPathfindingMalus(BlockPathTypes.DANGER_FIRE, 16.0F);
        setPathfindingMalus(BlockPathTypes.DAMAGE_FIRE, -1.0F);
        setPathfindingMalus(BlockPathTypes.LAVA, -1.0F);
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            setDropChance(slot, 0.0F);
        }
    }

    public static AttributeSupplier.Builder attributes() {
        return createMobAttributes()
                .add(Attributes.MAX_HEALTH, CompanionRecord.MAX_HEALTH)
                .add(Attributes.ARMOR, 6.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.31D)
                .add(Attributes.FOLLOW_RANGE, 32.0D)
                .add(Attributes.ATTACK_DAMAGE, 6.0D);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new OpenDoorGoal(this, true));
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(OWNER, Optional.empty());
        entityData.define(TASK_ID, CompanionRecord.DEFAULT_TASK.toString());
        entityData.define(TARGET_STRATEGY, (byte) CompanionTargetStrategy.BALANCED.ordinal());
        entityData.define(COMBAT_STYLE, (byte) CompanionCombatStyle.MELEE.ordinal());
        entityData.define(PICKUP_ENABLED, true);
        entityData.define(BOND_SYNC, 0);
        entityData.define(ARCHIVE_COUNT_SYNC, 0);
        entityData.define(RUNNING, false);
        entityData.define(TALK_TICKS, 0);
        entityData.define(ATTACK_TICKS, 0);
        entityData.define(HURT_ANIM_TICKS, 0);
        entityData.define(PAT_TICKS, 0);
        entityData.define(PEEK_SHY_TICKS, 0);
        entityData.define(HAPPY_TICKS, 0);
        entityData.define(CURIOUS_BEG, false);
        entityData.define(SLEEPY_DOZE, false);
        entityData.define(HUG_TICKS, 0);
        entityData.define(HUG_KISS, false);
    }

    public void bind(ServerPlayer owner, CompanionRecord record) {
        this.cachedOwner = new WeakReference<>(owner);
        entityData.set(OWNER, Optional.of(owner.getUUID()));
        syncRecordFlags(record);
        loadEquipmentFromRecord(record);
        loadCuriosFromRecord(record);
        applyTask(CompanionTasks.byId(record.taskId()), owner);
        setHealth(Math.min(record.health(), getMaxHealth()));
    }

    public void syncRecordFlags(CompanionRecord record) {
        entityData.set(TARGET_STRATEGY, (byte) record.targetStrategy().ordinal());
        entityData.set(COMBAT_STYLE, (byte) record.combatStyle().ordinal());
        entityData.set(PICKUP_ENABLED, record.pickupEnabled());
        entityData.set(BOND_SYNC, record.bond());
        entityData.set(ARCHIVE_COUNT_SYNC, record.archiveCount());
    }

    public void loadEquipmentFromRecord(CompanionRecord record) {
        boolean enabled = WonderlandConfig.COMPANION_EQUIPMENT_ENABLED.get();
        SimpleContainer eq = record.equipment();
        for (int i = 0; i < CompanionRecord.EQUIPMENT_ORDER.length; i++) {
            EquipmentSlot slot = CompanionRecord.EQUIPMENT_ORDER[i];
            ItemStack stack = enabled ? eq.getItem(i).copy() : ItemStack.EMPTY;
            super.setItemSlot(slot, stack);
        }
    }

    public void saveEquipmentToRecord(CompanionRecord record) {
        if (!WonderlandConfig.COMPANION_EQUIPMENT_ENABLED.get()) return;
        SimpleContainer eq = record.equipment();
        for (int i = 0; i < CompanionRecord.EQUIPMENT_ORDER.length; i++) {
            EquipmentSlot slot = CompanionRecord.EQUIPMENT_ORDER[i];
            eq.setItem(i, getItemBySlot(slot).copy());
        }
    }

    public void loadCuriosFromRecord(CompanionRecord record) {
        CuriosApi.getCuriosInventory(this).ifPresent(handler -> {
            handler.reset();
            if (WonderlandConfig.COMPANION_CURIOS_ENABLED.get()) {
                ListTag saved = record.curiosInventory();
                if (saved != null && !saved.isEmpty()) {
                    handler.loadInventory(saved.copy());
                }
            }
        });
    }

    public void saveCuriosToRecord(CompanionRecord record) {
        if (!WonderlandConfig.COMPANION_CURIOS_ENABLED.get()) return;
        CuriosApi.getCuriosInventory(this).ifPresent(handler ->
                record.setCuriosInventory(handler.saveInventory(false)));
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
        stopCombat();
        tactics.clearOrders(this, owner);
        entityData.set(TASK_ID, task.id().toString());
        if (task.seated()) {
            clearTacticalAnchor();
        }
        refreshDimensions();
        task.onActivated(this, owner);
    }

    public CompanionTargetStrategy targetStrategy() {
        return CompanionTargetStrategy.byOrdinal(entityData.get(TARGET_STRATEGY));
    }

    public void setTargetStrategy(CompanionTargetStrategy strategy) {
        entityData.set(TARGET_STRATEGY, (byte) strategy.ordinal());
    }

    public CompanionCombatStyle combatStyle() {
        return CompanionCombatStyle.byOrdinal(entityData.get(COMBAT_STYLE));
    }

    public void setCombatStyle(CompanionCombatStyle style) {
        entityData.set(COMBAT_STYLE, (byte) style.ordinal());
        stopCombat();
    }

    public boolean pickupEnabled() {
        return entityData.get(PICKUP_ENABLED);
    }

    public void setPickupEnabled(boolean enabled) {
        entityData.set(PICKUP_ENABLED, enabled);
    }

    public int syncedBond() {
        return entityData.get(BOND_SYNC);
    }

    public int syncedArchiveCount() {
        return entityData.get(ARCHIVE_COUNT_SYNC);
    }

    public void setTacticalAnchor(Vec3 pos, int durationTicks) {
        this.anchorPos = pos;
        this.anchorTicks = Math.max(0, durationTicks);
    }

    public void clearTacticalAnchor() {
        this.anchorPos = null;
        this.anchorTicks = 0;
    }

    @Nullable
    public Vec3 activeAnchorPos() {
        return anchorTicks > 0 ? anchorPos : null;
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

    public void triggerAttackAnim() {
        entityData.set(ATTACK_TICKS, 9);
    }

    public int hurtAnimTicks() {
        return entityData.get(HURT_ANIM_TICKS);
    }

    public int patTicks() {
        return entityData.get(PAT_TICKS);
    }

    public int peekShyTicks() {
        return entityData.get(PEEK_SHY_TICKS);
    }

    public int happyTicks() {
        return entityData.get(HAPPY_TICKS);
    }

    public boolean curiousBeg() {
        return entityData.get(CURIOUS_BEG);
    }

    public boolean sleepyDoze() {
        return entityData.get(SLEEPY_DOZE);
    }

    public int hugTicks() {
        return entityData.get(HUG_TICKS);
    }

    void cancelHugSequence() {
        entityData.set(HUG_TICKS, 0);
        entityData.set(HUG_KISS, false);
    }

    public boolean hugKiss() {
        return entityData.get(HUG_KISS);
    }

    public void startHugSequence(ServerPlayer owner, boolean kiss, int durationTicks) {
        wakeFromDoze();
        stopCombat();
        getNavigation().stop();
        setDeltaMovement(Vec3.ZERO);
        entityData.set(HUG_KISS, kiss);
        entityData.set(HUG_TICKS, Math.max(20, durationTicks));
        double dx = owner.getX() - getX();
        double dz = owner.getZ() - getZ();
        float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
        setYRot(yaw);
        setYBodyRot(yaw);
        setYHeadRot(yaw);
        getLookControl().setLookAt(owner, 90.0F, 90.0F);
    }

    public void triggerHappy(int ticks) {
        entityData.set(HAPPY_TICKS, Math.max(happyTicks(), ticks));
        wakeFromDoze();
    }

    public void wakeFromDoze() {
        seatedIdleTicks = 0;
        if (sleepyDoze()) entityData.set(SLEEPY_DOZE, false);
    }

    public boolean canTriggerVictoryCheer() {
        if (victoryCheerCooldown > 0) return false;
        victoryCheerCooldown = 500;
        return true;
    }

    public void enterDialogueFocus(ServerPlayer owner, int ticks) {
        wakeFromDoze();
        dialogueFocusTicks = Math.max(dialogueFocusTicks, Math.max(20, ticks));
        if (getTarget() == null) {
            getNavigation().stop();
            setRunning(false);
        }
        getLookControl().setLookAt(owner, 45.0F, 45.0F);
    }

    public static boolean isGentlePatItem(ItemStack stack) {
        return stack.isEmpty() || stack.is(Items.FEATHER) || stack.is(ItemTags.FLOWERS);
    }

    public static boolean isRightClickPatItem(ItemStack stack) {
        return !stack.isEmpty() && (stack.is(Items.FEATHER) || stack.is(ItemTags.FLOWERS));
    }

    public void triggerPat(ServerPlayer owner) {
        triggerPat(owner, ItemStack.EMPTY);
    }

    public void triggerPat(ServerPlayer owner, ItemStack patItem) {
        triggerPatForDialogue(owner, patItem, true);
    }

    public CompanionDialogue.Reply triggerPatForDialogue(ServerPlayer owner, ItemStack patItem, boolean emitBubble) {
        long now = owner.serverLevel().getGameTime();
        boolean wasDozing = sleepyDoze();
        wakeFromDoze();
        entityData.set(PAT_TICKS, 52);
        getLookControl().setLookAt(owner, 35.0F, 35.0F);

        if (now - lastPatGameTime <= 140L) {
            patStreak = Math.min(4, patStreak + 1);
        } else {
            patStreak = 1;
        }
        lastPatGameTime = now;

        CompanionRecord rec = CompanionVessel.record(owner);
        int sen = dev.twilightwonderland.sen.PlayerSen.get(owner);
        int lowThreshold = dev.twilightwonderland.config.WonderlandConfig.LOW_SEN_THRESHOLD.get();
        boolean pastStrangledSlip = !wasDozing && !rec.sedated() && rec.pastRabbitStrangledInVessel()
                && owner.getRandom().nextFloat() < (sen <= lowThreshold ? 0.32F : 0.18F);
        boolean pastEarSlip = !wasDozing && !rec.sedated() && !pastStrangledSlip && rec.pastRabbitMet()
                && owner.getRandom().nextFloat() < 0.22F;
        boolean uncannySlip = pastStrangledSlip || pastEarSlip || (!wasDozing && !rec.sedated()
                && (sen <= lowThreshold + 15 || rec.reversedCount() > 0)
                && owner.getRandom().nextFloat() < (sen <= lowThreshold ? 0.24F : 0.14F));

        if (level() instanceof ServerLevel server) {
            if (uncannySlip) {
                server.sendParticles(ParticleTypes.ASH,
                        getX(), getY() + getBbHeight() * 0.9, getZ(),
                        8, 0.22, 0.18, 0.22, 0.01);
                server.sendParticles(ParticleTypes.CRIMSON_SPORE,
                        getX(), getY() + getBbHeight() * 0.85, getZ(),
                        5, 0.20, 0.14, 0.20, 0.01);
            } else {
                server.sendParticles(ParticleTypes.HEART,
                        getX(), getY() + getBbHeight() + 0.12, getZ(),
                        patStreak >= 3 ? 4 : 2, 0.24, 0.14, 0.24, 0.01);
                server.sendParticles(ParticleTypes.END_ROD,
                        getX(), getY() + getBbHeight() * 0.82, getZ(),
                        2, 0.20, 0.15, 0.20, 0.01);
            }
        }
        if (uncannySlip) {
            if (dev.twilightwonderland.sound.WonderlandSounds.WET_SQUELCH.isPresent()) {
                owner.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.WET_SQUELCH.get(),
                        SoundSource.NEUTRAL, 0.44F, 0.82F);
            }
            if (dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE.isPresent()) {
                owner.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE.get(),
                        SoundSource.NEUTRAL, 0.42F, 0.96F);
            }
        } else {
            var voice = patStreak >= 3
                    ? dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GASP
                    : dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE;
            if (voice.isPresent()) {
                owner.playNotifySound(voice.get(), SoundSource.NEUTRAL,
                        0.40F, 0.98F + Math.min(2, patStreak) * 0.03F);
            }
            owner.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL,
                    0.22F, 1.22F + Math.min(3, patStreak) * 0.08F);
        }

        int newTier = -1;
        if (now >= nextPatBondGameTime) {
            nextPatBondGameTime = now + 6000L;
            newTier = rec.addBond(1);
            CompanionVessel.commitChanges(owner);
        }

        String key;
        CompanionDialogue.Mood mood;
        if (!wasDozing && !rec.sedated() && RuleFortyTwo.remember(owner)) {
            key = "rule.twilight_wonderland.enough";
            mood = CompanionDialogue.Mood.FLUSTERED;
        } else if (pastStrangledSlip) {
            key = "dialogue.twilight_wonderland.companion.pat.past_strangled";
            mood = CompanionDialogue.Mood.UNCANNY;
        } else if (pastEarSlip) {
            key = "dialogue.twilight_wonderland.companion.pat.past_slip";
            mood = CompanionDialogue.Mood.UNCANNY;
        } else if (uncannySlip) {
            key = "dialogue.twilight_wonderland.companion.pat.uncanny." + owner.getRandom().nextInt(3);
            mood = CompanionDialogue.Mood.UNCANNY;
        } else if (wasDozing) {
            key = "dialogue.twilight_wonderland.companion.wake_fake_sleep";
            mood = CompanionDialogue.Mood.FLUSTERED;
        } else if (!patItem.isEmpty() && patItem.is(ItemTags.FLOWERS)) {
            key = "dialogue.twilight_wonderland.companion.pat.flower";
            mood = CompanionDialogue.Mood.BLUSH;
        } else if (patStreak >= 3) {
            key = "dialogue.twilight_wonderland.companion.pat.flustered";
            mood = CompanionDialogue.Mood.FLUSTERED;
        } else if (rec.covenantLevel() >= 2) {
            key = "dialogue.twilight_wonderland.companion.pat.high_" + (owner.getRandom().nextInt(2));
            mood = CompanionDialogue.Mood.BLUSH;
        } else {
            key = "dialogue.twilight_wonderland.companion.pat.low_" + (owner.getRandom().nextInt(2));
            mood = CompanionDialogue.Mood.HAPPY;
        }
        Component line = Component.translatable(key).withStyle(
                mood == CompanionDialogue.Mood.UNCANNY ? ChatFormatting.DARK_RED
                        : (mood == CompanionDialogue.Mood.BLUSH ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.WHITE));
        if (emitBubble) {
            CompanionSync.sendRabbitLine(owner, this, line);
        }
        if (newTier > 0) {
            CompanionSync.announceCalibrationRankUp(owner, this, newTier);
        }
        return new CompanionDialogue.Reply(line, mood);
    }

    public int strikeCooldown() { return strikeCooldown; }
    public void setStrikeCooldown(int ticks) { this.strikeCooldown = Math.max(0, ticks); }

    public int rangedCooldown() { return rangedCooldown; }
    public void setRangedCooldown(int ticks) { this.rangedCooldown = Math.max(0, ticks); }

    public int eatCooldown() { return eatCooldown; }
    public void setEatCooldown(int ticks) { this.eatCooldown = Math.max(0, ticks); }

    public int defensiveBlinkCooldown() { return defensiveBlinkCooldown; }
    public void setDefensiveBlinkCooldown(int ticks) { this.defensiveBlinkCooldown = Math.max(0, ticks); }

    public void stopBlockingOrDrawing() {
        if (isUsingItem()) {
            stopUsingItem();
        }
    }

    CompanionTactics tactics() {
        return tactics;
    }

    void engage(@Nullable LivingEntity target) {
        if (getTarget() != target) {
            setTarget(target);
            stopCombatMotion();
        }
    }

    void stopCombat() {
        if (getTarget() != null) setTarget(null);
        stopCombatMotion();
    }

    private void stopCombatMotion() {
        getNavigation().stop();
        stopBlockingOrDrawing();
        setRunning(false);
        tactics.resetMovement();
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
        if (patTicks() > 0) entityData.set(PAT_TICKS, patTicks() - 1);
        if (peekShyTicks() > 0) entityData.set(PEEK_SHY_TICKS, peekShyTicks() - 1);
        if (happyTicks() > 0) entityData.set(HAPPY_TICKS, happyTicks() - 1);
        if (hugTicks() > 0) {
            entityData.set(HUG_TICKS, hugTicks() - 1);
            getNavigation().stop();
            setRunning(false);
            setDeltaMovement(Vec3.ZERO);
            ServerPlayer owner = resolveOwner();
            if (owner != null) {
                getLookControl().setLookAt(owner, 45.0F, 45.0F);
            }
            return;
        }
        if (strikeCooldown > 0) strikeCooldown--;
        if (rangedCooldown > 0) rangedCooldown--;
        if (eatCooldown > 0) eatCooldown--;
        if (defensiveBlinkCooldown > 0) defensiveBlinkCooldown--;
        if (peekCooldownTicks > 0) peekCooldownTicks--;
        if (begWhisperCooldown > 0) begWhisperCooldown--;
        if (sleepyWhisperCooldown > 0) sleepyWhisperCooldown--;
        if (victoryCheerCooldown > 0) victoryCheerCooldown--;
        if (dialogueFocusTicks > 0) dialogueFocusTicks--;
        if (anchorTicks > 0) {
            anchorTicks--;
            if (anchorTicks == 0) anchorPos = null;
        }

        ServerPlayer owner = resolveOwner();
        if (owner == null || !owner.isAlive() || owner.level() != level() || owner.isSpectator()) {
            boolean hadFocus = tactics.focus() != null;
            tactics.clearOrders(this, owner);
            if (hadFocus && owner != null) CompanionVessel.publishWatchState(owner);
            stopCombat();
            return;
        }
        // Release tactical anchor if owner moves far away
        if (anchorPos != null && owner.position().distanceToSqr(anchorPos) > 36 * 36) {
            clearTacticalAnchor();
        }

        // Passive out-of-combat regeneration (1 HP every 5 seconds)
        if (tickCount % 100 == 0 && getHealth() < getMaxHealth() && hurtTime == 0) {
            heal(1.0F);
            CompanionVessel.record(owner).setHealth(getHealth());
        }
        // Periodically sync Curios & equipment durability back to persistent vessel record
        if (tickCount % 100 == 40) {
            CompanionRecord rec = CompanionVessel.record(owner);
            saveEquipmentToRecord(rec);
            saveCuriosToRecord(rec);
            syncRecordFlags(rec);
        }

        if (seated() && combatStyle() == CompanionCombatStyle.MELEE) {
            CompanionOrders.activeFocus(this, owner);
        }
        CompanionAI.tickAuxiliarySurvival(this, owner);
        if (dialogueFocusTicks > 0 && getTarget() == null && distanceToSqr(owner) <= 10.0 * 10.0) {
            getNavigation().stop();
            setRunning(false);
            getLookControl().setLookAt(owner, 40.0F, 40.0F);
        } else {
            currentTask().tick(this, owner);
        }
        tickCuteInteractions(owner);
    }

    private void tickCuteInteractions(ServerPlayer owner) {
        boolean busy = getTarget() != null || attackAnimTicks() > 0 || hurtAnimTicks() > 0;

        // 1. Detect owner peeking up under her skirt
        if (!busy && peekShyTicks() <= 0 && peekCooldownTicks <= 0
                && CompanionSync.isPeekingUnderSkirt(owner.getEyePosition(), owner.getLookAngle(), owner.getXRot(),
                position(), getBbHeight(), seated())) {
            peekSustainedTicks++;
            if (peekSustainedTicks >= 8) {
                peekSustainedTicks = 0;
                peekCooldownTicks = 160;
                peekCount++;
                wakeFromDoze();
                entityData.set(PEEK_SHY_TICKS, 54);
                getNavigation().stop();
                setRunning(false);
                getLookControl().setLookAt(owner, 45.0F, 45.0F);
                if (level() instanceof ServerLevel server) {
                    server.sendParticles(ParticleTypes.POOF,
                            getX(), getY() + 0.65, getZ(), 4, 0.18, 0.12, 0.18, 0.015);
                }
                owner.playNotifySound(SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.NEUTRAL, 0.45F, 1.55F);
                String lineKey = "dialogue.twilight_wonderland.companion.peek_shy." + ((peekCount - 1) % 4);
                CompanionSync.sendRabbitLine(owner, this, Component.translatable(lineKey).withStyle(ChatFormatting.WHITE));
            }
        } else {
            peekSustainedTicks = Math.max(0, peekSustainedTicks - 1);
        }

        // 2. Eager kuudere treat-begging when owner holds a favorite snack nearby
        boolean holdingTreat = CompanionSync.isCareItem(owner.getMainHandItem())
                || CompanionSync.isCareItem(owner.getOffhandItem());
        boolean wantsTreat = !busy && !seated() && patTicks() <= 0 && peekShyTicks() <= 0 && happyTicks() <= 0
                && holdingTreat && distanceToSqr(owner) <= 5.5 * 5.5 && hasLineOfSight(owner);
        if (curiousBeg() != wantsTreat) {
            entityData.set(CURIOUS_BEG, wantsTreat);
        }
        if (wantsTreat) {
            getLookControl().setLookAt(owner, 30.0F, 30.0F);
            if (begWhisperCooldown <= 0) {
                begWhisperCooldown = 480;
                String key = "dialogue.twilight_wonderland.companion.beg." + owner.getRandom().nextInt(2);
                CompanionSync.sendRabbitLine(owner, this, Component.translatable(key).withStyle(ChatFormatting.GRAY));
            }
        }

        // 3. Seated fake-sleeping easter egg (homage to Node feigning sleep)
        if (seated() && !busy && patTicks() <= 0 && peekShyTicks() <= 0 && talkTicks() <= 0 && happyTicks() <= 0) {
            seatedIdleTicks++;
            if (seatedIdleTicks >= 300) {
                if (!sleepyDoze()) {
                    entityData.set(SLEEPY_DOZE, true);
                }
                if (sleepyWhisperCooldown <= 0 && distanceToSqr(owner) <= 7.0 * 7.0) {
                    sleepyWhisperCooldown = 800;
                    String key = "dialogue.twilight_wonderland.companion.sleepy." + owner.getRandom().nextInt(2);
                    CompanionSync.sendRabbitLine(owner, this, Component.translatable(key).withStyle(ChatFormatting.GRAY));
                }
            }
        } else {
            wakeFromDoze();
        }
    }

    public boolean tryStrike(LivingEntity target) {
        return CompanionAI.performMeleeStrike(this, target);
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
            // TouhouLittleMaid & vanilla companion muscle memory: Shift + Right-Click toggles Sit / Follow.
            CompanionVessel.toggleSitFollow(serverPlayer, this, true);
            return InteractionResult.CONSUME;
        }
        if (held.is(WonderlandItems.RABBIT_CHARM.get())) {
            CompanionVessel.cycleTask(serverPlayer, held);
            return InteractionResult.CONSUME;
        }
        if (dev.twilightwonderland.lake.PastWatchItem.isPastRelic(held)) {
            wakeFromDoze();
            gestureTalk(55);
            if (dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE.isPresent()) {
                serverPlayer.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE.get(),
                        SoundSource.NEUTRAL, 0.38F, 0.92F);
            }
            CompanionSync.sendRabbitLine(serverPlayer, this,
                    Component.translatable("dialogue.twilight_wonderland.companion.reject_past_relic")
                            .withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC));
            return InteractionResult.CONSUME;
        }
        Optional<WonderlandArchiveBooks.Folio> folio = WonderlandArchiveBooks.identify(held);
        if (folio.isPresent()) {
            CompanionSync.presentFolio(serverPlayer, this, folio.get());
            return InteractionResult.CONSUME;
        }
        if (CompanionSync.isCareItem(held)) {
            CompanionSync.feedCareItem(serverPlayer, this, held);
            return InteractionResult.CONSUME;
        }
        if (isRightClickPatItem(held)) {
            triggerPat(serverPlayer, held);
            return InteractionResult.CONSUME;
        }
        boolean holdingMemoryItem = held.is(Items.CLOCK)
                || (held.is(Items.WRITTEN_BOOK) && held.hasTag() && held.getTag().getBoolean(MessengerBook.MARKER));
        if (held.isEmpty() || holdingMemoryItem) {
            // Empty hand or memory item: open live 3D visual-novel dialogue & interaction overlay!
            CompanionSync.openDialogueMenu(serverPlayer, this);
            return InteractionResult.CONSUME;
        }

        // Holding gear, armor, curios, or loot: open her Equipment / Backpack / Curios GUI directly!
        wakeFromDoze();
        gestureTalk(30);
        CompanionMenus.openCompanionScreen(serverPlayer, this, CompanionMenu.defaultTab(), 0);
        serverPlayer.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 0.65F, 1.2F);
        return InteractionResult.CONSUME;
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
        if (!level().isClientSide && !rewound
                && source.getEntity() instanceof ServerPlayer owner && belongsTo(owner)) {
            ItemStack mainHand = owner.getMainHandItem();
            if (isGentlePatItem(mainHand)) {
                triggerPat(owner, mainHand);
            }
            return false;
        }
        if (rewound || isInvulnerableTo(source)) return false;

        // Offhand Shield blocking (TouhouLittleMaid style)
        float effectiveAmount = amount;
        if (!level().isClientSide
                && !source.is(DamageTypeTags.BYPASSES_SHIELD)
                && isUsingItem()
                && getUsedItemHand() == InteractionHand.OFF_HAND
                && getOffhandItem().getItem() instanceof ShieldItem) {
            effectiveAmount *= 0.35F;
            getOffhandItem().hurtAndBreak(Math.max(1, Mth.floor(amount / 4.0F)), this,
                    e -> e.broadcastBreakEvent(InteractionHand.OFF_HAND));
            level().playSound(null, blockPosition(), SoundEvents.SHIELD_BLOCK, SoundSource.NEUTRAL, 0.8F, 1.1F);
        }

        if (!level().isClientSide && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            if (getHealth() - effectiveAmount <= 0.5F) {
                triggerZeroHourRewind();
                return false;
            }
        }
        boolean damaged = super.hurt(source, effectiveAmount);
        if (damaged && !level().isClientSide) {
            entityData.set(HURT_ANIM_TICKS, 9);
            ServerPlayer owner = resolveOwner();
            if (owner != null) {
                if (dev.twilightwonderland.sound.WonderlandSounds.RABBIT_HURT.isPresent()) {
                    owner.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.RABBIT_HURT.get(),
                            SoundSource.NEUTRAL, 0.44F, 0.98F);
                }
                CompanionRecord rec = CompanionVessel.record(owner);
                rec.setHealth(Math.max(1.0F, getHealth()));
                saveEquipmentToRecord(rec);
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
    @Override public boolean shouldBeSaved() { return dev.twilightwonderland.morrow.Handover.resident(this); }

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
            if (hugTicks() > 0) {
                return state.setAndContinue(RawAnimation.begin()
                        .then(hugKiss() ? "animation.rabbit_messenger.kiss" : "animation.rabbit_messenger.hug",
                                Animation.LoopType.HOLD_ON_LAST_FRAME));
            }
            if (attackAnimTicks() > 0) {
                return state.setAndContinue(RawAnimation.begin()
                        .then("animation.rabbit_messenger.attack", Animation.LoopType.HOLD_ON_LAST_FRAME));
            }
            if (hurtAnimTicks() > 0) {
                return state.setAndContinue(RawAnimation.begin()
                        .then("animation.rabbit_messenger.hurt", Animation.LoopType.PLAY_ONCE));
            }
            if (peekShyTicks() > 0) {
                return state.setAndContinue(RawAnimation.begin()
                        .then("animation.rabbit_messenger.peek_shy", Animation.LoopType.HOLD_ON_LAST_FRAME));
            }
            if (patTicks() > 0) {
                return state.setAndContinue(RawAnimation.begin().thenLoop("animation.rabbit_messenger.pat"));
            }
            if (happyTicks() > 0) {
                return state.setAndContinue(RawAnimation.begin().thenLoop("animation.rabbit_messenger.happy"));
            }
            if (seated()) {
                return state.setAndContinue(RawAnimation.begin().thenLoop(
                        sleepyDoze() ? "animation.rabbit_messenger.sleepy" : "animation.rabbit_messenger.sit"));
            }
            if (talkTicks() > 0 && !state.isMoving()) {
                return state.setAndContinue(RawAnimation.begin().thenLoop("animation.rabbit_messenger.talk"));
            }
            if (curiousBeg() && !state.isMoving()) {
                return state.setAndContinue(RawAnimation.begin().thenLoop("animation.rabbit_messenger.curious"));
            }
            if (state.isMoving()) {
                return state.setAndContinue(RawAnimation.begin().thenLoop(
                        running() ? "animation.rabbit_messenger.run" : "animation.rabbit_messenger.walk"));
            }
            return state.setAndContinue(RawAnimation.begin().thenLoop("animation.rabbit_messenger.idle"));
        }));
        controllers.add(new AnimationController<>(this, "expression", 2, state -> {
            if (hugTicks() > 0) {
                return state.setAndContinue(RawAnimation.begin().thenLoop("animation.rabbit_messenger.expr_blush"));
            }
            if (peekShyTicks() > 0) {
                return state.setAndContinue(RawAnimation.begin().thenLoop("animation.rabbit_messenger.expr_flustered"));
            }
            if (patTicks() > 0 || happyTicks() > 0) {
                return state.setAndContinue(RawAnimation.begin().thenLoop("animation.rabbit_messenger.expr_happy"));
            }
            if (curiousBeg()) {
                return state.setAndContinue(RawAnimation.begin().thenLoop("animation.rabbit_messenger.expr_blush"));
            }
            return state.setAndContinue(RawAnimation.begin().thenLoop("animation.rabbit_messenger.expr_neutral"));
        }));
        controllers.add(new AnimationController<>(this, "blink", 0, state ->
                (seated() && sleepyDoze()) || hugTicks() > 0
                        ? software.bernie.geckolib.core.object.PlayState.STOP
                        : state.setAndContinue(RawAnimation.begin().thenLoop("animation.rabbit_messenger.blink"))));
    }
}
