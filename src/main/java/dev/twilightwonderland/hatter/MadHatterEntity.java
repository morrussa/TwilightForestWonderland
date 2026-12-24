package dev.twilightwonderland.hatter;

import dev.twilightwonderland.bond.BondScene;
import dev.twilightwonderland.client.hatter.MadHatterTeaTimeline;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

import javax.annotation.Nullable;

/**
 * Mad Hatter ("疯帽酱") — eccentric milliner & host of Six O'Clock Tea.
 * Spawns naturally on Floor 5 (Tea Party Deck) of Six O'Clock Mushroom Tower without depending
 * on intact furniture, and interacts strictly via player-initiated right-click dialogue & cinematics.
 */
public final class MadHatterEntity extends PathfinderMob implements GeoEntity, BondScene.Actor {
    public static final int ANIM_IDLE = 0;
    public static final int ANIM_TALK = 1;
    public static final int ANIM_OFFER_TEA = 2;
    public static final int ANIM_HAPPY = 3;
    public static final int ANIM_EMBRACE_TEA = 4;

    private static final EntityDataAccessor<Integer> ANIM_STATE =
            SynchedEntityData.defineId(MadHatterEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> TEA_YAW =
            SynchedEntityData.defineId(MadHatterEntity.class, EntityDataSerializers.FLOAT);

    private static final RawAnimation CLIP_IDLE = RawAnimation.begin().thenLoop("animation.mad_hatter.idle");
    private static final RawAnimation CLIP_WALK = RawAnimation.begin().thenLoop("animation.mad_hatter.walk");
    private static final RawAnimation CLIP_TALK = RawAnimation.begin().thenLoop("animation.mad_hatter.talk");
    private static final RawAnimation CLIP_OFFER_TEA = RawAnimation.begin().thenPlay("animation.mad_hatter.offer_tea");
    private static final RawAnimation CLIP_HAPPY = RawAnimation.begin().thenPlay("animation.mad_hatter.happy");
    private static final RawAnimation CLIP_TEA = RawAnimation.begin().thenPlayAndHold("animation.mad_hatter.embrace_tea");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    @Nullable private BlockPos homePos;
    private int animTimerTicks;
    private int focusTicks;
    private int clientTeaTicks;
    @Nullable private Player talkingPlayer;
    @Nullable private BondScene tea;

    public MadHatterEntity(EntityType<? extends MadHatterEntity> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 40.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.25D)
                .add(Attributes.FOLLOW_RANGE, 24.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.7D);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(ANIM_STATE, ANIM_IDLE);
        entityData.define(TEA_YAW, 0F);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new LookAtPlayerGoal(this, Player.class, 8.0F, 0.35F));
        goalSelector.addGoal(2, new TeaDeckStrollGoal(this, 0.58D));
        goalSelector.addGoal(3, new RandomLookAroundGoal(this));
    }

    public void setHomePos(BlockPos pos) {
        this.homePos = pos.immutable();
    }

    @Nullable
    public BlockPos homePos() {
        return homePos;
    }

    public int animState() {
        return entityData.get(ANIM_STATE);
    }

    @Override public boolean inBondScene() { return animState() == ANIM_EMBRACE_TEA; }
    @Override public float sceneYaw() { return entityData.get(TEA_YAW); }
    @Override public boolean performingFor(ServerPlayer player) { return tea != null && tea.viewer() == player; }
    public int clientTeaTicks() { return clientTeaTicks; }

    void beginTea(ServerPlayer player) {
        tea = BondScene.begin(this, player, MadHatterTeaTimeline.DURATION_TICKS);
        talkingPlayer = null;
        focusTicks = animTimerTicks = 0;
        entityData.set(TEA_YAW, tea.yaw());
        entityData.set(ANIM_STATE, ANIM_EMBRACE_TEA);
    }

    public void triggerAnimState(int state, int durationTicks, @Nullable Player focus) {
        if (inBondScene()) return;
        entityData.set(ANIM_STATE, state);
        animTimerTicks = Math.max(10, durationTicks);
        if (focus != null) {
            talkingPlayer = focus;
            focusTicks = Math.max(focusTicks, durationTicks + 20);
            getNavigation().stop();
            getLookControl().setLookAt(focus, 40.0F, 35.0F);
        }
    }

    @Override
    protected float getStandingEyeHeight(Pose pose, EntityDimensions size) {
        return 1.48F;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.WOOL_HIT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.WOOL_BREAK;
    }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || !isAlive() || player.isSpectator()) {
            return InteractionResult.PASS;
        }
        if (inBondScene()) return InteractionResult.CONSUME;
        if (level().isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer sp) {
            getNavigation().stop();
            talkingPlayer = sp;
            focusTicks = 120;
            if (animState() == ANIM_IDLE) {
                triggerAnimState(ANIM_TALK, 60, sp);
            }
            MadHatterDialogue.openDialogue(sp, this);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void aiStep() {
        // Skip the entire server goal/control/travel pass, including float, look-at and home return.
        // Do not set NoAI: interrupted scenes must never leave a persistent frozen NPC.
        if (tea != null) {
            if (tea.tick(this)) return;
            if (level().getGameTime() >= tea.endTick() && tea.valid(this)) {
                MadHatterDialogue.returnCup(tea.viewer());
            }
            tea = null;
            entityData.set(ANIM_STATE, ANIM_IDLE);
        }
        super.aiStep();
        if (level().isClientSide) {
            clientTeaTicks = inBondScene() ? clientTeaTicks + 1 : 0;
            if (inBondScene()) BondScene.face(this, sceneYaw());
            return;
        }

        if (animTimerTicks > 0) {
            animTimerTicks--;
            if (animTimerTicks == 0) {
                entityData.set(ANIM_STATE, ANIM_IDLE);
            }
        }
        if (focusTicks > 0) {
            focusTicks--;
            if (talkingPlayer != null && talkingPlayer.isAlive() && talkingPlayer.level() == level()
                    && distanceToSqr(talkingPlayer) <= 100.0D) {
                float facing = BondScene.facing(position(), talkingPlayer.position(), talkingPlayer.getYRot());
                setYRot(Mth.approachDegrees(getYRot(), facing, 12));
                setYBodyRot(getYRot());
                getLookControl().setLookAt(talkingPlayer, 35.0F, 30.0F);
                getNavigation().stop();
            } else {
                talkingPlayer = null;
                focusTicks = 0;
            }
        }
        // Gentle tether back to her Tea Deck home if pushed far away
        if (homePos != null && tickCount % 60 == 0 && focusTicks == 0 && animState() == ANIM_IDLE) {
            double distSq = distanceToSqr(homePos.getX() + 0.5D, homePos.getY(), homePos.getZ() + 0.5D);
            if (distSq > 16.0D * 16.0D && getNavigation().isDone()) {
                getNavigation().moveTo(homePos.getX() + 0.5D, homePos.getY(), homePos.getZ() + 0.5D, 0.72D);
            }
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (homePos != null) {
            tag.putLong("HomePos", homePos.asLong());
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("HomePos")) {
            homePos = BlockPos.of(tag.getLong("HomePos"));
        }
    }

    // ── GeckoLib Animation Controller ──

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 4, this::predicate));
    }

    private PlayState predicate(AnimationState<MadHatterEntity> state) {
        int s = animState();
        state.getController().setTransitionLength(s == ANIM_EMBRACE_TEA ? 0 : 4);
        if (s == ANIM_EMBRACE_TEA) return state.setAndContinue(CLIP_TEA);
        if (s == ANIM_OFFER_TEA) return state.setAndContinue(CLIP_OFFER_TEA);
        if (s == ANIM_HAPPY) return state.setAndContinue(CLIP_HAPPY);
        if (s == ANIM_TALK) return state.setAndContinue(CLIP_TALK);
        if (state.isMoving()) return state.setAndContinue(CLIP_WALK);
        return state.setAndContinue(CLIP_IDLE);
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    /** Gentle short-range tea deck wander that pauses cleanly while talking or embracing. */
    private static final class TeaDeckStrollGoal extends WaterAvoidingRandomStrollGoal {
        private final MadHatterEntity hatter;

        TeaDeckStrollGoal(MadHatterEntity hatter, double speed) {
            super(hatter, speed, 0.008F);
            this.hatter = hatter;
        }

        @Override
        public boolean canUse() {
            if (hatter.focusTicks > 0 || hatter.animState() != ANIM_IDLE) return false;
            return super.canUse();
        }

        @Override
        @Nullable
        protected Vec3 getPosition() {
            BlockPos home = hatter.homePos();
            if (home == null) return super.getPosition();
            if (!home.closerToCenterThan(hatter.position(), 4)) return Vec3.atBottomCenterOf(home);
            // The vanilla stroll goal treats a cake, fence or table as a possible lookout.
            // Pick a nearby floor tile instead, without depending on the original floor material.
            for (int i = 0; i < 6; i++) {
                var at = home.offset(hatter.getRandom().nextInt(7) - 3, 0, hatter.getRandom().nextInt(7) - 3);
                if (at.equals(hatter.blockPosition()) || !hatter.level().hasChunkAt(at)
                        || !hatter.level().getBlockState(at.below()).isFaceSturdy(hatter.level(), at.below(),
                        net.minecraft.core.Direction.UP)) continue;
                var point = Vec3.atBottomCenterOf(at);
                if (hatter.level().noCollision(hatter, hatter.getDimensions(hatter.getPose()).makeBoundingBox(point))) {
                    return point;
                }
            }
            return null;
        }

        @Override public void start() {
            var home = hatter.homePos();
            if (home == null || hatter.blockPosition().getY() != home.getY()) {
                super.start();
                return;
            }
            // Check the actual path too: both ends can be on the floor with a table between them.
            var path = hatter.getNavigation().createPath(BlockPos.containing(wantedX, wantedY, wantedZ), 0);
            if (path == null || !path.canReach()) return;
            for (int i = 0; i < path.getNodeCount(); i++) {
                if (path.getNode(i).y != home.getY()) return;
            }
            hatter.getNavigation().moveTo(path, speedModifier);
        }
    }
}
