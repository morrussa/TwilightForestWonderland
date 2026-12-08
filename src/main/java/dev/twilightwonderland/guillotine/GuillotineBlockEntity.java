package dev.twilightwonderland.guillotine;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

import javax.annotation.Nullable;

public final class GuillotineBlockEntity extends BlockEntity implements GeoBlockEntity {
    public static final int ANIM_IDLE = 0;
    public static final int ANIM_EXECUTING = 1;
    public static final int ANIM_RESETTING = 2;

    /** Execution holds blade at bottom for 156 ticks (7.8s), then resets for 24 ticks (1.2s). */
    public static final int EXECUTION_TICKS = 156;
    public static final int RESET_TICKS = 24;

    private static final RawAnimation IDLE_ARMED = RawAnimation.begin().thenLoop("idle_armed");
    private static final RawAnimation IDLE_UNARMED = RawAnimation.begin().thenLoop("idle_unarmed");
    private static final RawAnimation EXECUTION = RawAnimation.begin().thenPlayAndHold("execution");
    private static final RawAnimation RESET = RawAnimation.begin().thenPlay("reset");

    private final AnimatableInstanceCache animationCache = GeckoLibUtil.createInstanceCache(this);
    private int animState = ANIM_IDLE;
    private int animTimer = 0;

    public GuillotineBlockEntity(BlockPos pos, BlockState state) {
        super(GuillotineContent.FRAME_ENTITY.get(), pos, state);
    }

    public boolean hasBlade() {
        return level != null && level.hasChunkAt(worldPosition.above(3))
                && GuillotineStructure.isMountedBlade(level.getBlockState(worldPosition.above(3)),
                getBlockState().getValue(GuillotineStructure.FACING));
    }

    public boolean isBusy() {
        return animState != ANIM_IDLE;
    }

    public int animState() {
        return animState;
    }

    /** Server-side entry point to begin the synchronized execution animation. */
    public void startExecutionAnimation() {
        if (level == null || level.isClientSide) return;
        setAnimState(ANIM_EXECUTING, EXECUTION_TICKS);
    }

    /** Server-side reset when a sequence is aborted early. */
    public void cancelExecutionAnimation() {
        if (level == null || level.isClientSide) return;
        if (animState != ANIM_IDLE) {
            setAnimState(ANIM_RESETTING, RESET_TICKS);
        }
    }

    private void setAnimState(int nextState, int durationTicks) {
        this.animState = nextState;
        this.animTimer = durationTicks;
        setChanged();
        if (level instanceof ServerLevel server) {
            server.blockEvent(worldPosition, getBlockState().getBlock(), 1, nextState);
            server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, GuillotineBlockEntity entity) {
        if (level.isClientSide || entity.animState == ANIM_IDLE) return;
        if (entity.animTimer > 0) {
            entity.animTimer--;
        }
        if (entity.animTimer <= 0) {
            if (entity.animState == ANIM_EXECUTING) {
                entity.setAnimState(ANIM_RESETTING, RESET_TICKS);
            } else {
                entity.setAnimState(ANIM_IDLE, 0);
            }
        }
    }

    @Override
    public boolean triggerEvent(int id, int param) {
        if (id == 1) {
            this.animState = param;
            return true;
        }
        return super.triggerEvent(id, param);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("AnimState", animState);
        tag.putInt("AnimTimer", animTimer);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        animState = tag.getInt("AnimState");
        animTimer = tag.getInt("AnimTimer");
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = super.getUpdateTag();
        tag.putInt("AnimState", animState);
        return tag;
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public AABB getRenderBoundingBox() {
        return new AABB(worldPosition.offset(-2, 0, -2), worldPosition.offset(3, 6, 3));
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "guillotine_controller", 2, state -> {
            if (animState == ANIM_EXECUTING) {
                return state.setAndContinue(EXECUTION);
            }
            if (animState == ANIM_RESETTING) {
                return state.setAndContinue(RESET);
            }
            return state.setAndContinue(hasBlade() ? IDLE_ARMED : IDLE_UNARMED);
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return animationCache;
    }
}
