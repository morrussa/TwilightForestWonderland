package dev.twilightwonderland.decor;

import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.companion.CompanionNetwork;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.companion.WonderlandCompanion;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;

import javax.annotation.Nullable;

/**
 * Lightweight invisible mount entity that drives true pendulum swing physics for an intact
 * {@link WonderlandSwingBlock}, keeping the seated player's body aligned with the swinging plank.
 */
public final class SwingSeatEntity extends Entity {
    private static final EntityDataAccessor<BlockPos> DATA_ANCHOR =
            SynchedEntityData.defineId(SwingSeatEntity.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Float> DATA_ANGLE =
            SynchedEntityData.defineId(SwingSeatEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_BEAM_HEIGHT =
            SynchedEntityData.defineId(SwingSeatEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_FACING =
            SynchedEntityData.defineId(SwingSeatEntity.class, EntityDataSerializers.INT);

    public static final float MAX_SWING_RAD = 0.56F; // ~32 degrees max amplitude
    public static final float SEAT_REST_Y = 0.375F;
    private static final float GRAVITY_FACTOR = 0.052F;
    private static final float PUMP_ACCEL = 0.0145F;
    private static final float DAMPING = 0.984F;
    private static final int CALM_SEN_CAP = 60;

    private float angularVelocity = 0.0F;
    private float prevAngle = 0.0F;
    private float clientAngle = 0.0F;
    private int swingCalmTicks = 0;
    private boolean rabbitCommented = false;
    private int idleTicks = 0;

    public SwingSeatEntity(EntityType<? extends SwingSeatEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    @Nullable
    public static SwingSeatEntity createAt(Level level, BlockPos anchor, Direction facing, int beamHeight) {
        SwingSeatEntity seat = WonderlandDecorContent.SWING_SEAT.get().create(level);
        if (seat == null) return null;
        seat.entityData.set(DATA_ANCHOR, anchor.immutable());
        seat.entityData.set(DATA_FACING, facing.get2DDataValue());
        seat.entityData.set(DATA_BEAM_HEIGHT, Mth.clamp(beamHeight, 1, WonderlandSwingBlockEntity.MAX_BEAM_HEIGHT));
        seat.entityData.set(DATA_ANGLE, 0.0F);
        seat.setYRot(facing.toYRot());
        seat.updateArcPosition(0.0F);
        return seat;
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(DATA_ANCHOR, BlockPos.ZERO);
        entityData.define(DATA_ANGLE, 0.0F);
        entityData.define(DATA_BEAM_HEIGHT, WonderlandSwingBlockEntity.DEFAULT_BEAM_HEIGHT);
        entityData.define(DATA_FACING, Direction.SOUTH.get2DDataValue());
    }

    public BlockPos anchorPos() {
        return entityData.get(DATA_ANCHOR);
    }

    public Direction swingFacing() {
        Direction dir = Direction.from2DDataValue(entityData.get(DATA_FACING));
        return dir.getAxis().isHorizontal() ? dir : Direction.SOUTH;
    }

    public int beamHeight() {
        return entityData.get(DATA_BEAM_HEIGHT);
    }

    public float currentAngle() {
        return entityData.get(DATA_ANGLE);
    }

    public float interpolatedAngle(float partialTick) {
        return Mth.lerp(partialTick, prevAngle, clientAngle);
    }

    @Override
    public void tick() {
        super.tick();
        prevAngle = clientAngle;

        if (level().isClientSide) {
            clientAngle = Mth.lerp(0.55F, clientAngle, currentAngle());
            updateArcPosition(clientAngle);
            return;
        }

        BlockPos anchor = anchorPos();
        BlockState state = level().getBlockState(anchor);
        if (!state.is(WonderlandDecorContent.WONDERLAND_SWING.get()) || state.getValue(WonderlandSwingBlock.BROKEN)) {
            ejectPassengers();
            discard();
            return;
        }

        Entity passenger = getFirstPassenger();
        if (passenger == null) {
            idleTicks++;
            if (idleTicks > 10) {
                discard();
                return;
            }
        } else {
            idleTicks = 0;
        }

        int beam = WonderlandSwingBlockEntity.findBeamHeight(level(), anchor);
        if (beam != beamHeight()) {
            entityData.set(DATA_BEAM_HEIGHT, beam);
        }

        float angle = currentAngle();
        float ropeLen = Math.max(0.75F, beam - SEAT_REST_Y);
        float prevVel = angularVelocity;

        // Simple harmonic gravity restoring acceleration: alpha = -(g / L) * sin(theta)
        angularVelocity += -(GRAVITY_FACTOR / ropeLen) * Mth.sin(angle);

        if (passenger instanceof LivingEntity living) {
            float forwardInput = Mth.clamp(living.zza, -1.0F, 1.0F);
            if (Math.abs(forwardInput) > 0.05F) {
                angularVelocity += forwardInput * PUMP_ACCEL / Math.sqrt(ropeLen);
            }
        }

        angularVelocity *= DAMPING;
        angle = Mth.clamp(angle + angularVelocity, -MAX_SWING_RAD, MAX_SWING_RAD);
        if (Math.abs(angle) >= MAX_SWING_RAD - 1e-4F) {
            angularVelocity *= -0.25F;
        }

        // Subtle wooden/chain creak right as the swing peaks on a strong arc
        if (Math.abs(angle) > 0.22F && prevVel * angularVelocity <= 0.0F && Math.abs(prevVel) > 0.004F) {
            level().playSound(null, anchor, SoundEvents.CHAIN_STEP, SoundSource.BLOCKS, 0.28F,
                    0.85F + level().random.nextFloat() * 0.15F);
        }

        entityData.set(DATA_ANGLE, angle);
        clientAngle = angle;
        updateArcPosition(angle);

        // Quiet nostalgic respite: calmly swinging in Wonderland gently steadies low SEN & invites a Rabbit aside
        if (passenger instanceof ServerPlayer player && WonderlandLevels.isWonderland(level())) {
            if (Math.abs(angle) > 0.10F || Math.abs(angularVelocity) > 0.015F) {
                swingCalmTicks++;
                if (swingCalmTicks % 80 == 0) {
                    int currentSen = PlayerSen.get(player);
                    if (currentSen < CALM_SEN_CAP) {
                        PlayerSen.set(player, Math.min(CALM_SEN_CAP, currentSen + 1));
                    }
                }
                if (!rabbitCommented && swingCalmTicks >= 55) {
                    rabbitCommented = true;
                    WonderlandCompanion rabbit = CompanionVessel.active(player);
                    if (rabbit != null && rabbit.level() == player.level() && rabbit.distanceToSqr(player) <= 144.0D) {
                        int lineIdx = level().random.nextInt(2);
                        rabbit.gestureTalk(60);
                        CompanionNetwork.sendRabbitSpeech(player, rabbit,
                                Component.translatable("dialogue.twilight_wonderland.companion.swing." + lineIdx)
                                        .withStyle(ChatFormatting.WHITE));
                    }
                }
            }
        }
    }

    private void updateArcPosition(float angle) {
        BlockPos anchor = anchorPos();
        Direction facing = swingFacing();
        double pivotX = anchor.getX() + 0.5D;
        double pivotY = anchor.getY() + beamHeight();
        double pivotZ = anchor.getZ() + 0.5D;
        double ropeLen = Math.max(0.75D, beamHeight() - SEAT_REST_Y);

        double horiz = Math.sin(angle) * ropeLen;
        double seatY = pivotY - Math.cos(angle) * ropeLen;
        double x = pivotX + facing.getStepX() * horiz;
        double z = pivotZ + facing.getStepZ() * horiz;
        setPos(x, seatY - 0.12D, z);
    }

    @Override
    public double getPassengersRidingOffset() {
        return 0.08D;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}
