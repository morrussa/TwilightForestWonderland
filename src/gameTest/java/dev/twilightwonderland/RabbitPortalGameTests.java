package dev.twilightwonderland;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.portal.PortalActivation;
import dev.twilightwonderland.portal.PortalKind;
import dev.twilightwonderland.portal.PortalShape;
import dev.twilightwonderland.portal.PortalTravel;
import dev.twilightwonderland.portal.WonderlandBlocks;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraftforge.common.util.ITeleporter;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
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
        helper.assertTrue(!PortalActivation.tryActivate(level, diamond, null), "Diamonds must no longer open a portal");
        ItemEntity cooked = item(level, origin, Items.COOKED_RABBIT);
        helper.assertTrue(!PortalActivation.tryActivate(level, cooked, null), "Cooked rabbit is not raw rabbit");

        Rabbit rabbit = new Rabbit(EntityType.RABBIT, level);
        rabbit.setPos(origin.getX() + 1.5, origin.getY() + 0.2, origin.getZ() + 1.5);
        helper.assertTrue(PortalActivation.tryActivate(level, rabbit, null), "A live rabbit must open the flower pool");
        helper.assertTrue(rabbit.isAlive(), "The live rabbit must not be sacrificed");
        for (BlockPos pos : BlockPos.betweenClosed(origin, origin.offset(3, 0, 3))) {
            helper.assertTrue(level.getBlockState(pos).is(WonderlandBlocks.RABBIT_PORTAL.get()), "White portal must cover all 16 cells");
        }
        pool(level, origin);
        ItemEntity meat = item(level, origin, Items.RABBIT);
        helper.assertTrue(PortalActivation.tryActivate(level, meat, null), "Raw rabbit must open the flower pool");
        helper.assertTrue(meat.getItem().getCount() == 2, "Exactly one raw rabbit must be consumed");
        for (BlockPos pos : BlockPos.betweenClosed(origin, origin.offset(3, 0, 3))) {
            helper.assertTrue(level.getBlockState(pos).is(WonderlandBlocks.BLOOD_PORTAL.get()), "Red portal must cover all 16 cells");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void poolRequiresSquareSourcesFloorAndCompleteFlowers(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(2, 2, 2));
        PortalShape shape = new PortalShape(origin);
        pool(level, origin);
        helper.assertTrue(shape.validPool(level), "Complete 4x4 pool should be valid");
        level.setBlock(origin.offset(-1, 1, -1), Blocks.AIR.defaultBlockState(), 2);
        helper.assertTrue(!shape.validPool(level), "Missing corner flower must be rejected");
        pool(level, origin);
        level.setBlock(origin, Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 1), 2);
        helper.assertTrue(!shape.validPool(level), "Flowing water must be rejected");
        pool(level, origin);
        level.setBlock(origin.below(), Blocks.AIR.defaultBlockState(), 2);
        helper.assertTrue(!shape.validPool(level), "A missing pool floor must be rejected");
        pool(level, origin);
        level.setBlock(origin.offset(3, 0, 3), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
        helper.assertTrue(!shape.validPool(level), "Irregular water shapes must be rejected");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void senDependsOnlyOnSuccessfulEntryAndPersistsOnClone(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        ServerLevel wonderland = overworld.getServer().getLevel(TFGenerationSettings.DIMENSION_KEY);
        helper.assertTrue(wonderland != null, "Wonderland must exist");
        TestPlayer first = new TestPlayer(overworld, true);
        TestPlayer second = new TestPlayer(overworld, true);
        PlayerSen.set(first, 47);
        PlayerSen.set(second, 73);
        PortalTravel.transfer(first, PortalKind.RABBIT);
        helper.assertTrue(PlayerSen.get(first) == PortalKind.RABBIT.entrySen(), "White entry must set its configured SEN");
        helper.assertTrue(PlayerSen.get(second) == 73, "One player's entry must not change another player's SEN");
        PortalTravel.transfer(second, PortalKind.BLOOD);
        helper.assertTrue(PlayerSen.get(second) == PortalKind.BLOOD.entrySen(), "Red entry must set its configured SEN");
        TestPlayer blocked = new TestPlayer(overworld, false);
        PlayerSen.set(blocked, 42);
        PortalTravel.transfer(blocked, PortalKind.BLOOD);
        helper.assertTrue(PlayerSen.get(blocked) == 42, "Failed entry must not overwrite SEN");
        TestPlayer clone = new TestPlayer(wonderland, true);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new PlayerEvent.Clone(clone, second, true));
        helper.assertTrue(PlayerSen.get(clone) == PlayerSen.get(second), "Respawn must preserve SEN");
        PlayerSen.set(first, -20);
        PlayerSen.set(second, 200);
        helper.assertTrue(PlayerSen.get(first) == 0 && PlayerSen.get(second) == 100, "SEN must stay in the supported range");
        helper.succeed();
    }

    private static ItemEntity item(ServerLevel level, BlockPos origin, net.minecraft.world.item.Item item) {
        return new ItemEntity(level, origin.getX() + 1.5, origin.getY() + 0.2, origin.getZ() + 1.5,
                new ItemStack(item, 3));
    }

    private static void pool(ServerLevel level, BlockPos origin) {
        for (int x = -1; x <= 4; x++) for (int z = -1; z <= 4; z++) {
            BlockPos pos = origin.offset(x, 0, z);
            boolean edge = x == -1 || z == -1 || x == 4 || z == 4;
            level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), 2);
            level.setBlock(pos, (edge ? Blocks.GRASS_BLOCK : Blocks.WATER).defaultBlockState(), 2);
            level.setBlock(pos.above(), (edge ? Blocks.DANDELION : Blocks.AIR).defaultBlockState(), 2);
        }
    }

    private static final class TestPlayer extends ServerPlayer {
        private final boolean succeeds;

        private TestPlayer(ServerLevel level, boolean succeeds) {
            super(level.getServer(), level, new GameProfile(UUID.randomUUID(), "SenTest"));
            this.succeeds = succeeds;
        }

        @Override
        public Entity changeDimension(ServerLevel destination, ITeleporter teleporter) {
            if (succeeds) setServerLevel(destination);
            return succeeds ? this : null;
        }
    }
}
