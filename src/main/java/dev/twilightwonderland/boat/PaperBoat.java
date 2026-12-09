package dev.twilightwonderland.boat;

import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.network.NetworkHooks;

public final class PaperBoat extends Boat {
    // The low folded rim rides higher than a wooden hull, without changing boat collisions.
    private static final float SURFACE_LIFT = 0.32F;
    private float previousLift;
    private float lift;

    public PaperBoat(EntityType<? extends PaperBoat> type, Level level) {
        super(type, level);
    }

    @Override
    public void tick() {
        super.tick();
        previousLift = lift;
        lift = Mth.approach(lift, isInWater() && !isUnderWater() ? SURFACE_LIFT : 0.0F, 0.08F);
    }

    public float hullLift(float partialTick) {
        return Mth.lerp(partialTick, previousLift, lift);
    }

    @Override
    public Item getDropItem() {
        return WonderlandItems.PAPER_BOAT.get();
    }

    @Override
    protected void checkFallDamage(double movedY, boolean onGround, BlockState state, BlockPos pos) {
        if (onGround) {
            // Skip the wooden hull breaking path; still let Boat record lastYd for water entry.
            resetFallDistance();
        }
        super.checkFallDamage(movedY, onGround, state, pos);
    }

    @Override
    public double getPassengersRidingOffset() {
        return lift;
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}
