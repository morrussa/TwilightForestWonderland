package dev.twilightwonderland;

import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.portal.PortalKind;
import dev.twilightwonderland.portal.PortalShape;
import dev.twilightwonderland.portal.PortalTravel;
import dev.twilightwonderland.portal.WonderlandBlocks;
import dev.twilightwonderland.portal.WonderlandPortalBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PortalReturnGameTests {
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void returnConfigControlsTravelAndPortalCreation(GameTestHelper helper) {
        var allowReturn = WonderlandConfig.ALLOW_RETURN_FROM_WONDERLAND;
        helper.assertTrue(!allowReturn.getDefault(), "Wonderland portal return must default to off");
        ServerLevel overworld = helper.getLevel();
        ServerLevel wonderland = overworld.getServer().getLevel(WonderlandLevels.KEY);
        helper.assertTrue(wonderland != null, "Wonderland must be loaded");
        BlockPos source = helper.absolutePos(new BlockPos(2, 2, 2))
                .atY(Math.min(wonderland.getMaxBuildHeight(), overworld.getMaxBuildHeight()) - 16);
        Vec3 entry = Vec3.atBottomCenterOf(source);
        BlockPos center = mapped(overworld, wonderland, entry);
        for (BlockPos feet : BlockPos.betweenClosed(center.offset(-5, 0, -5), center.offset(5, 0, 5))) {
            prepareLanding(wonderland, feet);
        }
        wonderland.setBlock(center.below(), Blocks.MAGMA_BLOCK.defaultBlockState(), 2);

        boolean originalSetting = allowReturn.get();
        Rabbit first = rabbit(overworld, entry);
        Entity firstArrival = null;
        Rabbit second = null;
        Entity secondArrival = null;
        Rabbit outgoing = null;
        Entity returned = null;
        try {
            allowReturn.set(false);
            firstArrival = PortalTravel.transfer(first, PortalKind.RABBIT);
            helper.assertTrue(firstArrival instanceof Rabbit && firstArrival.level() == wonderland
                            && firstArrival.isOnPortalCooldown() && !firstArrival.blockPosition().equals(center)
                            && wonderland.getBlockState(firstArrival.blockPosition().below()).is(Blocks.GRASS_BLOCK),
                    "One-way entry must use a safe alternate floor instead of the damaging mapped floor");
            helper.assertTrue(wonderland.getBlockState(center.below()).is(Blocks.MAGMA_BLOCK)
                            && portalCount(wonderland, center, null) == 0,
                    "Disabled return must leave the destination pad unchanged and create no portal blocks");
            firstArrival.discard();

            allowReturn.set(true);
            second = rabbit(overworld, entry);
            secondArrival = PortalTravel.transfer(second, PortalKind.BLOOD);
            helper.assertTrue(secondArrival instanceof Rabbit && secondArrival.level() == wonderland,
                    "Opt-in must still allow real entry to Wonderland");
            helper.assertTrue(portalCount(wonderland, center, PortalKind.BLOOD) == PortalShape.WIDTH * PortalShape.WIDTH,
                    "Opt-in entry on suitable terrain must generate one complete portal of the incoming kind");
            helper.assertTrue(wonderland.getBlockState(secondArrival.blockPosition().below()).is(Blocks.GRASS_BLOCK),
                    "Counterpart placement must not replace the traveler's landing floor with a portal");
            secondArrival.discard();

            BlockPos returnCell = findReturnCell(wonderland, center);
            outgoing = rabbit(wonderland, Vec3.atBottomCenterOf(returnCell).add(0, 0.2, 0));
            BlockPos returnFeet = mapped(wonderland, overworld, outgoing.position());
            prepareLanding(overworld, returnFeet);
            var state = wonderland.getBlockState(returnCell);
            Vec3 beforeReturn = outgoing.position();
            allowReturn.set(false);
            state.getBlock().entityInside(state, wonderland, returnCell, outgoing);
            helper.assertTrue(outgoing.level() == wonderland && outgoing.isAddedToWorld() && !outgoing.isRemoved()
                            && outgoing.position().equals(beforeReturn) && !outgoing.isOnPortalCooldown(),
                    "Turning return off must block an existing Wonderland portal without consuming cooldown");

            allowReturn.set(true);
            returned = observeArrival(outgoing, overworld,
                    rabbit -> state.getBlock().entityInside(state, wonderland, returnCell, rabbit));
            helper.assertTrue(returned instanceof Rabbit && returned != outgoing && returned.isAddedToWorld()
                            && outgoing.getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION
                            && returned.isOnPortalCooldown() && returned.blockPosition().equals(returnFeet),
                    "Re-enabling return must perform a real transfer to a safe Overworld landing");
            helper.succeed();
        } finally {
            allowReturn.set(originalSetting);
            first.discard();
            if (firstArrival != null) firstArrival.discard();
            if (second != null) second.discard();
            if (secondArrival != null) secondArrival.discard();
            if (outgoing != null) outgoing.discard();
            if (returned != null) returned.discard();
        }
    }

    private static int portalCount(ServerLevel level, BlockPos center, PortalKind kind) {
        int count = 0;
        for (BlockPos pos : padFloor(center)) {
            var state = level.getBlockState(pos);
            if (state.getBlock() instanceof WonderlandPortalBlock portal && (kind == null || portal.kind() == kind)) count++;
        }
        return count;
    }

    private static BlockPos findReturnCell(ServerLevel level, BlockPos center) {
        for (BlockPos pos : padFloor(center)) {
            if (level.getBlockState(pos).is(WonderlandBlocks.BLOOD_PORTAL.get())) return pos.immutable();
        }
        throw new IllegalStateException("No return portal on the test pad");
    }

    private static Iterable<BlockPos> padFloor(BlockPos center) {
        return BlockPos.betweenClosed(center.offset(-5, -1, -5), center.offset(5, -1, 5));
    }

    /** Observe a synchronous Forge transfer even if its new chunk is not yet visible to ServerLevel.getEntity. */
    static Entity observeArrival(Entity traveler, ServerLevel destination, Consumer<Entity> travel) {
        var arrival = new AtomicReference<Entity>();
        Consumer<EntityJoinLevelEvent> listener = event -> {
            if (event.getLevel() == destination && !event.loadedFromDisk()
                    && event.getEntity().getUUID().equals(traveler.getUUID())) {
                arrival.set(event.getEntity());
            }
        };
        var bus = MinecraftForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST, false, EntityJoinLevelEvent.class, listener);
        try {
            travel.accept(traveler);
            return arrival.get();
        } finally {
            bus.unregister(listener);
        }
    }

    static BlockPos mapped(ServerLevel source, ServerLevel target, Vec3 at) {
        double scale = DimensionType.getTeleportationScale(source.dimensionType(), target.dimensionType());
        return target.getWorldBorder().clampToBounds(at.x * scale, at.y, at.z * scale);
    }

    static void prepareLanding(ServerLevel level, BlockPos feet) {
        level.setBlock(feet.below(), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
        for (int y = 0; y < 4; y++) level.setBlock(feet.above(y), Blocks.AIR.defaultBlockState(), 2);
    }

    private static Rabbit rabbit(ServerLevel level, Vec3 at) {
        var rabbit = new Rabbit(EntityType.RABBIT, level);
        rabbit.setPos(at);
        level.addFreshEntity(rabbit);
        return rabbit;
    }
}
