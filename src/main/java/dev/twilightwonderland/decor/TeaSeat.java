package dev.twilightwonderland.decor;

import dev.twilightwonderland.town.Capfolk;
import dev.twilightwonderland.town.TownAddress;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;

import java.util.List;

/** Unlike the swing, a seat carrying a persistent resident must save its passenger with the chunk. */
public final class TeaSeat extends Entity {
    public TeaSeat(EntityType<? extends TeaSeat> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    static List<TeaSeat> occupants(Level level, BlockPos pos) {
        return level.getEntitiesOfClass(TeaSeat.class, new AABB(pos), s -> s.blockPosition().equals(pos));
    }

    public static boolean sit(LivingEntity who, BlockPos pos) {
        var level = who.level();
        if (level.isClientSide || who.isPassenger() || !who.isAlive() || !level.hasChunkAt(pos)
                || !pos.closerToCenterThan(who.position(), 4.0)) return false;
        var state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof TeaChairBlock) || !occupants(level, pos).isEmpty()
                || who instanceof Capfolk && state.getValue(TeaChairBlock.GUEST)) return false;
        var dir = state.getValue(HorizontalDirectionalBlock.FACING);
        var center = Vec3.atBottomCenterOf(pos).relative(dir, .06).add(0, .51, 0);
        if (!level.noCollision(who, who.getDimensions(who.getPose()).makeBoundingBox(center))) return false;
        var seat = WonderlandDecorContent.TEA_SEAT.get().create(level);
        if (seat == null) return false;
        seat.moveTo(center.x, center.y, center.z, dir.toYRot(), 0);
        if (!level.addFreshEntity(seat)) return false;
        if (!who.startRiding(seat)) {
            seat.discard();
            return false;
        }
        who.setYBodyRot(dir.toYRot());
        if (who instanceof Capfolk mob) {
            mob.getNavigation().stop();
            mob.setYRot(dir.toYRot());
            mob.setYHeadRot(dir.toYRot());
            TeaParty.arrive(mob, pos);
        }
        return true;
    }

    @Override public void tick() {
        super.tick();
        if (level().isClientSide) return;
        var state = level().getBlockState(blockPosition());
        if (!(state.getBlock() instanceof TeaChairBlock) || !isVehicle()) {
            discard();
            return;
        }
        if (getFirstPassenger() instanceof Capfolk mob) {
            var shift = mob.address().activity(level().getGameTime(), level().isRaining() || mob.hurtTime > 0);
            if (shift != TownAddress.Activity.TEA || state.getValue(TeaChairBlock.GUEST)) {
                mob.stopRiding();
                discard();
            }
        } else if (getFirstPassenger() instanceof ServerPlayer viewer && state.getValue(TeaChairBlock.GUEST)) {
            if (tickCount == 18 || tickCount == 76) TeaParty.visit(viewer, blockPosition(), tickCount == 76);
        }
    }

    @Override public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        var facing = Direction.fromYRot(getYRot());
        for (var side : List.of(facing.getOpposite(), facing.getClockWise(), facing.getCounterClockWise(), facing)) {
            var pos = blockPosition().relative(side);
            if (!level().hasChunkAt(pos) || !level().getBlockState(pos.below()).isFaceSturdy(level(), pos.below(), Direction.UP)) continue;
            var point = Vec3.atBottomCenterOf(pos);
            if (level().noCollision(passenger, passenger.getDimensions(passenger.getPose()).makeBoundingBox(point))) return point;
        }
        return position().add(0, .08, 0);
    }

    @Override public double getPassengersRidingOffset() { return .01; }
    @Override public boolean isPickable() { return false; }
    @Override public boolean shouldBeSaved() { return getFirstPassenger() instanceof Capfolk && super.shouldBeSaved(); }
    @Override protected void defineSynchedData() {}
    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() { return NetworkHooks.getEntitySpawningPacket(this); }
}
