package dev.twilightwonderland;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.portal.PortalActivation;
import dev.twilightwonderland.portal.PortalKind;
import dev.twilightwonderland.portal.PortalShape;
import dev.twilightwonderland.portal.PortalTravel;
import dev.twilightwonderland.portal.WonderlandBlocks;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import twilightforest.TFTickHandler;
import twilightforest.block.TFPortalBlock;
import twilightforest.init.TFBlocks;
import twilightforest.world.registration.TFGenerationSettings;

import java.util.UUID;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RabbitPortalGameTests {
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void rabbitAndMeatOpenDistinctPersistentBlocks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(2, 2, 2));
        pool(level, origin);
        ItemEntity diamond = item(level, origin, Items.DIAMOND);
        helper.assertTrue(!PortalActivation.tryActivate(level, diamond, null), "Diamonds are not Wonderland catalysts");
        ItemEntity cooked = item(level, origin, Items.COOKED_RABBIT);
        helper.assertTrue(!PortalActivation.tryActivate(level, cooked, null), "Cooked rabbit is not raw rabbit");

        Rabbit rabbit = new Rabbit(EntityType.RABBIT, level);
        rabbit.setPos(center(origin));
        helper.assertTrue(PortalActivation.tryActivate(level, rabbit, null), "A live rabbit must open the 2x2 pool");
        helper.assertTrue(rabbit.isAlive(), "The live rabbit must not be sacrificed");
        for (BlockPos pos : BlockPos.betweenClosed(origin, origin.offset(1, 0, 1))) {
            helper.assertTrue(level.getBlockState(pos).is(WonderlandBlocks.RABBIT_PORTAL.get()), "White portal must cover all 4 cells");
        }
        pool(level, origin);
        ItemEntity meat = item(level, origin, Items.RABBIT);
        helper.assertTrue(PortalActivation.tryActivate(level, meat, null), "Raw rabbit must open the 2x2 pool");
        helper.assertTrue(meat.getItem().getCount() == 2, "Exactly one raw rabbit must be consumed");
        for (BlockPos pos : BlockPos.betweenClosed(origin, origin.offset(1, 0, 1))) {
            helper.assertTrue(level.getBlockState(pos).is(WonderlandBlocks.BLOOD_PORTAL.get()), "Red portal must cover all 4 cells");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void poolMatchesTwilightForestShapeAndDecorationRules(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(2, 2, 2));

        // Standard 2x2 pool without corner blocks or corner flowers must be valid, matching Twilight Forest.
        pool(level, origin);
        for (int dx : new int[]{-1, 2}) {
            for (int dz : new int[]{-1, 2}) {
                level.setBlock(origin.offset(dx, 0, dz), Blocks.AIR.defaultBlockState(), 2);
                level.setBlock(origin.offset(dx, 1, dz), Blocks.AIR.defaultBlockState(), 2);
            }
        }
        var standard = PortalShape.find(level, origin);
        helper.assertTrue(standard.isPresent() && standard.get().cells().size() == 4,
                "Standard 2x2 pool without corners must be valid");

        // Non-flower Twilight Forest portal decorations (e.g. grass, mushroom) must also be accepted.
        level.setBlock(origin.offset(-1, 1, 0), Blocks.GRASS.defaultBlockState(), 2);
        level.setBlock(origin.offset(-1, 1, 1), Blocks.RED_MUSHROOM.defaultBlockState(), 2);
        helper.assertTrue(PortalShape.find(level, origin).isPresent(),
                "Twilight Forest portal decorations besides flowers must be accepted");

        // Missing a cardinal edge decoration must be rejected.
        level.setBlock(origin.offset(-1, 1, 0), Blocks.AIR.defaultBlockState(), 2);
        helper.assertTrue(PortalShape.find(level, origin).isEmpty(),
                "Missing cardinal edge decoration must be rejected");

        // Flowing water must be rejected.
        pool(level, origin);
        level.setBlock(origin, Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 1), 2);
        helper.assertTrue(PortalShape.find(level, origin).isEmpty(), "Flowing water must be rejected");

        // Missing pool floor must be rejected.
        pool(level, origin);
        level.setBlock(origin.below(), Blocks.AIR.defaultBlockState(), 2);
        helper.assertTrue(PortalShape.find(level, origin).isEmpty(), "A missing pool floor must be rejected");

        // Pools smaller than 4 cells must be rejected.
        pool(level, origin);
        level.setBlock(origin.offset(1, 0, 1), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
        level.setBlock(origin.offset(1, 1, 1), Blocks.DANDELION.defaultBlockState(), 2);
        helper.assertTrue(PortalShape.find(level, origin).isEmpty(), "Pools smaller than 4 cells must be rejected");

        // Larger and irregular pools (e.g. 5-cell L-shape and 4x4) must also work and stay intact on open.
        pool(level, origin);
        // Extend the 2x2 pool by 1 cell to form a 5-cell L-shape.
        BlockPos extra = origin.offset(2, 0, 0);
        level.setBlock(extra.below(), Blocks.STONE.defaultBlockState(), 2);
        level.setBlock(extra, Blocks.WATER.defaultBlockState(), 2);
        level.setBlock(extra.above(), Blocks.AIR.defaultBlockState(), 2);
        for (BlockPos edge : new BlockPos[]{extra.east(), extra.north(), extra.south()}) {
            level.setBlock(edge.below(), Blocks.STONE.defaultBlockState(), 2);
            level.setBlock(edge, Blocks.GRASS_BLOCK.defaultBlockState(), 2);
            level.setBlock(edge.above(), Blocks.POPPY.defaultBlockState(), 2);
        }
        ItemEntity meat = item(level, origin, Items.RABBIT);
        helper.assertTrue(PortalActivation.tryActivate(level, meat, null),
                "Irregular 5-cell pools enclosed like Twilight Forest must open");
        for (BlockPos cell : new BlockPos[]{origin, origin.east(), origin.south(), origin.east().south(), extra}) {
            helper.assertTrue(level.getBlockState(cell).is(WonderlandBlocks.BLOOD_PORTAL.get()),
                    "Every cell in the irregular pool must become a persistent portal block");
        }

        // Larger 4x4 pools must remain supported too.
        squarePool(level, origin, 4);
        var large = PortalShape.find(level, origin);
        helper.assertTrue(large.isPresent() && large.get().cells().size() == 16,
                "Larger 4x4 pools must remain supported");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void stockOfferingWinsOnlyItsPoolAndEachPortalReachesItsOwnLevel(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        ServerLevel forest = overworld.getServer().getLevel(TFGenerationSettings.DIMENSION_KEY);
        ServerLevel wonderland = overworld.getServer().getLevel(WonderlandLevels.KEY);
        helper.assertTrue(forest != null && wonderland != null && forest != wonderland,
                "Both separate portal dimensions must be loaded in the fresh test world");
        BlockPos stockPool = helper.absolutePos(new BlockPos(2, 2, 2))
                .atY(Math.min(forest.getMaxBuildHeight(), overworld.getMaxBuildHeight()) - 24);
        BlockPos rabbitPool = stockPool.above(5);
        pool(overworld, stockPool);
        pool(overworld, rabbitPool);

        var owner = new TestPlayer(overworld);
        unlock(owner);
        owner.setPos(Vec3.atBottomCenterOf(stockPool.offset(-1, 1, 1)));
        overworld.addNewPlayer(owner);
        ItemEntity diamond = item(overworld, stockPool, Items.DIAMOND);
        diamond.setThrower(owner.getUUID());
        overworld.addFreshEntity(diamond);
        Rabbit rabbitOffering = rabbit(overworld, stockPool);
        Rabbit stockTraveler = null;
        ItemEntity rawRabbit = item(overworld, rabbitPool, Items.RABBIT);
        overworld.addFreshEntity(rawRabbit);
        ItemEntity unownedDiamond = item(overworld, rabbitPool, Items.DIAMOND);
        overworld.addFreshEntity(unownedDiamond);
        Rabbit wonderlandTraveler = null;
        Entity inForest = null;
        Entity stockReturned = null;
        Entity inWonderland = null;
        boolean originalReturn = WonderlandConfig.ALLOW_RETURN_FROM_WONDERLAND.get();
        try {
            WonderlandConfig.ALLOW_RETURN_FROM_WONDERLAND.set(false);
            var tick = new TickEvent.PlayerTickEvent(TickEvent.Phase.END, owner);
            // Deliberately run Wonderland first: its own tick must still defer the contested pool to TF.
            PortalActivation.onPlayerTick(tick);
            helper.assertTrue(overworld.getBlockState(stockPool).is(Blocks.WATER) && diamond.getItem().getCount() == 3,
                    "A valid stock offering reserves only its pool and is not consumed by Wonderland");
            helper.assertTrue(overworld.getBlockState(rabbitPool).is(WonderlandBlocks.BLOOD_PORTAL.get())
                            && rawRabbit.getItem().getCount() == 2 && unownedDiamond.getItem().getCount() == 3,
                    "The unrelated Wonderland pool must open; an unowned diamond does not reserve it");
            TFTickHandler.playerTick(tick);
            var stockPortal = TFBlocks.TWILIGHT_PORTAL.get();
            helper.assertTrue(overworld.getBlockState(stockPool).is(stockPortal) && diamond.getItem().getCount() == 2,
                    "TF's unmodified ritual must consume one diamond and open the stock block");

            // Provide an existing stock endpoint so this test does not depend on finding buildable natural terrain.
            stockTraveler = rabbit(overworld, stockPool);
            double forestScale = forest.dimensionType().coordinateScale();
            BlockPos stockCell = stockTraveler.blockPosition();
            BlockPos forestPool = BlockPos.containing(stockCell.getX() / forestScale, stockCell.getY(),
                    stockCell.getZ() / forestScale);
            pool(forest, forestPool);
            new PortalShape(forestPool).fill(forest, stockPortal.defaultBlockState());
            inForest = PortalReturnGameTests.observeArrival(stockTraveler, forest,
                    rabbit -> stockPortal.entityInside(overworld.getBlockState(stockCell), overworld, stockCell, rabbit));
            helper.assertTrue(inForest instanceof Rabbit && inForest != stockTraveler && inForest.isAddedToWorld()
                            && stockTraveler.getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION,
                    "A real stock portal contact must recreate the traveler in Twilight Forest, not Wonderland");
            stockReturned = PortalReturnGameTests.observeArrival(inForest, overworld,
                    rabbit -> TFPortalBlock.attemptSendEntity(rabbit, false, true));
            helper.assertTrue(stockReturned instanceof Rabbit && stockReturned != inForest && stockReturned.isAddedToWorld()
                            && inForest.getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION,
                    "The stock return must work even when Wonderland return is disabled");

            wonderlandTraveler = rabbit(overworld, rabbitPool);
            BlockPos arrival = PortalReturnGameTests.mapped(overworld, wonderland, wonderlandTraveler.position());
            PortalReturnGameTests.prepareLanding(wonderland, arrival);
            BlockPos cell = wonderlandTraveler.blockPosition();
            var state = overworld.getBlockState(cell);
            inWonderland = PortalReturnGameTests.observeArrival(wonderlandTraveler, wonderland,
                    rabbit -> state.getBlock().entityInside(state, overworld, cell, rabbit));
            helper.assertTrue(inWonderland instanceof Rabbit && inWonderland != wonderlandTraveler
                            && inWonderland.isAddedToWorld() && inWonderland.isOnPortalCooldown()
                            && wonderlandTraveler.getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION,
                    "A real Wonderland portal contact must recreate the traveler in Wonderland with a cooldown");
            helper.succeed();
        } finally {
            WonderlandConfig.ALLOW_RETURN_FROM_WONDERLAND.set(originalReturn);
            owner.discard();
            diamond.discard();
            rawRabbit.discard();
            unownedDiamond.discard();
            rabbitOffering.discard();
            for (Entity traveler : new Entity[]{stockTraveler, inForest, stockReturned, wonderlandTraveler, inWonderland}) {
                if (traveler != null) traveler.discard();
            }
        }
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void senDependsOnlyOnSuccessfulEntryAndPersistsOnClone(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        ServerLevel wonderland = overworld.getServer().getLevel(WonderlandLevels.KEY);
        helper.assertTrue(wonderland != null, "Wonderland must exist");
        BlockPos feet = helper.absolutePos(new BlockPos(2, 2, 2))
                .atY(Math.min(wonderland.getMaxBuildHeight(), overworld.getMaxBuildHeight()) - 16);
        var first = new TestPlayer(overworld);
        var second = new TestPlayer(overworld);
        var blocked = new TestPlayer(overworld);
        for (ServerPlayer player : new ServerPlayer[]{first, second, blocked}) {
            unlock(player);
            player.setPos(Vec3.atBottomCenterOf(player == second ? feet.east(2) : feet));
            overworld.addNewPlayer(player);
            PortalReturnGameTests.prepareLanding(wonderland, PortalReturnGameTests.mapped(overworld, wonderland, player.position()));
        }
        try {
            PlayerSen.set(first, 47);
            PlayerSen.set(second, 73);
            helper.assertTrue(PortalTravel.transfer(first, PortalKind.RABBIT) == first && first.serverLevel() == wonderland
                            && first.isOnPortalCooldown() && PlayerSen.get(first) == PortalKind.RABBIT.entrySen(),
                    "Real white entry must apply its configured SEN and cooldown");
            helper.assertTrue(PlayerSen.get(second) == 73, "One player's entry must not change another player's SEN");
            helper.assertTrue(PortalTravel.transfer(second, PortalKind.BLOOD) == second && second.serverLevel() == wonderland
                            && second.isOnPortalCooldown() && PlayerSen.get(second) == PortalKind.BLOOD.entrySen(),
                    "Real red entry must apply its configured SEN and cooldown");

            PlayerSen.set(blocked, 42);
            var border = wonderland.getWorldBorder();
            double originalSize = border.getSize();
            try {
                border.setSize(0.25);
                helper.assertTrue(PortalTravel.transfer(blocked, PortalKind.BLOOD) == null
                                && overworld.getEntity(blocked.getUUID()) == blocked && blocked.serverLevel() == overworld
                                && PlayerSen.get(blocked) == 42 && !blocked.isOnPortalCooldown(),
                        "With no safe landing, the player must remain registered in the source with unchanged SEN and cooldown");
            } finally {
                border.setSize(originalSize);
            }
            var clone = new TestPlayer(wonderland);
            MinecraftForge.EVENT_BUS.post(new PlayerEvent.Clone(clone, second, true));
            helper.assertTrue(PlayerSen.get(clone) == PlayerSen.get(second), "Respawn must preserve SEN");
            PlayerSen.set(first, -20);
            PlayerSen.set(second, 200);
            helper.assertTrue(PlayerSen.get(first) == 0 && PlayerSen.get(second) == 100, "SEN must stay in the supported range");
            helper.succeed();
        } finally {
            first.discard();
            second.discard();
            blocked.discard();
        }
    }

    private static void unlock(ServerPlayer player) {
        var id = net.minecraft.resources.ResourceLocation.tryParse(
                dev.twilightwonderland.config.WonderlandConfig.PORTAL_ADVANCEMENT.get());
        if (id == null) return;
        var advancement = player.server.getAdvancements().getAdvancement(id);
        if (advancement != null) for (String key : advancement.getCriteria().keySet())
            player.getAdvancements().award(advancement, key);
    }

    private static Vec3 center(BlockPos origin) {
        return new Vec3(origin.getX() + 0.5, origin.getY() + 0.2, origin.getZ() + 0.5);
    }

    private static ItemEntity item(ServerLevel level, BlockPos origin, Item item) {
        Vec3 at = center(origin);
        return new ItemEntity(level, at.x, at.y, at.z, new ItemStack(item, 3));
    }

    private static Rabbit rabbit(ServerLevel level, BlockPos origin) {
        var rabbit = new Rabbit(EntityType.RABBIT, level);
        rabbit.setPos(center(origin));
        level.addFreshEntity(rabbit);
        return rabbit;
    }

    private static void pool(ServerLevel level, BlockPos origin) {
        squarePool(level, origin, PortalShape.WIDTH);
    }

    private static void squarePool(ServerLevel level, BlockPos origin, int width) {
        for (int x = -1; x <= width; x++) for (int z = -1; z <= width; z++) {
            BlockPos pos = origin.offset(x, 0, z);
            boolean edge = x == -1 || z == -1 || x == width || z == width;
            level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), 2);
            level.setBlock(pos, (edge ? Blocks.GRASS_BLOCK : Blocks.WATER).defaultBlockState(), 2);
            level.setBlock(pos.above(), (edge ? Blocks.DANDELION : Blocks.AIR).defaultBlockState(), 2);
            level.setBlock(pos.above(2), Blocks.AIR.defaultBlockState(), 2);
        }
    }

    private static final class TestPlayer extends ServerPlayer {
        private TestPlayer(ServerLevel level) {
            super(level.getServer(), level, new GameProfile(UUID.randomUUID(), "PortalFixture"));
            connection = new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), this) {
                @Override public void send(Packet<?> packet) {}
                @Override public void disconnect(Component reason) {}
            };
        }
    }
}
