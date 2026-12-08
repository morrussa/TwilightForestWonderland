package dev.twilightwonderland;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.guillotine.GuillotineBladeBlock;
import dev.twilightwonderland.guillotine.GuillotineContent;
import dev.twilightwonderland.guillotine.GuillotineStructure;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GuillotineGameTests {
    private GuillotineGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void clippedPlacementAndEveryOrientation(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos core = helper.absolutePos(new BlockPos(3, 1, 3));
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            clear(level, core);
            BoundingBox left = new BoundingBox(core.getX() - 1, core.getY(), core.getZ() - 1,
                    core.getX() - 1, core.getY() + 4, core.getZ() + 1);
            GuillotineStructure.placeIncomplete(level, core, direction, left);
            helper.assertTrue(level.getBlockState(core).isAir(), "A clip must not write its neighbouring core");
            helper.assertTrue(!GuillotineStructure.isFrameIntact(level, core), "Partial placement cannot activate");
            BoundingBox rest = new BoundingBox(core.getX(), core.getY(), core.getZ() - 1,
                    core.getX() + 1, core.getY() + 4, core.getZ() + 1);
            GuillotineStructure.placeIncomplete(level, core, direction, rest);
            helper.assertTrue(GuillotineStructure.isFrameIntact(level, core), "Clipped frame must join for " + direction);
            helper.assertTrue(!GuillotineStructure.isComplete(level, core), "Incomplete placement must not supply a blade");
            helper.assertTrue(GuillotineStructure.placeIncomplete(level, core, direction,
                    GuillotineStructure.bounds(core)) == 0, "Generation must be idempotent");
            for (BlockPos offset : GuillotineStructure.OFFSETS) {
                BlockPos part = GuillotineStructure.worldPosition(core, direction, offset);
                helper.assertTrue(core.equals(GuillotineStructure.findCore(level, part)),
                        "Every part must resolve its exact owner for " + direction);
            }
            // Verify clipped complete placement also assembles directly with its blade mounted.
            clear(level, core);
            GuillotineStructure.placeComplete(level, core, direction, left);
            GuillotineStructure.placeComplete(level, core, direction, rest);
            helper.assertTrue(GuillotineStructure.isComplete(level, core), "Clipped complete placement must be armed for " + direction);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void installationConsumesOnceAndRemovalReturnsOnce(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos core = prepare(helper);
        BladePlayer player = player(level, core);
        ItemStack blades = new ItemStack(GuillotineContent.BLADE_ITEM.get(), 2);
        helper.assertTrue(GuillotineStructure.tryInstall(level, core, player, blades), "First installation must succeed");
        helper.assertTrue(blades.getCount() == 1, "Installation must consume one blade");
        helper.assertTrue(GuillotineStructure.isComplete(level, core), "Installed frame must be complete");
        helper.assertTrue(!GuillotineStructure.tryInstall(level, core, player, blades), "Occupied slot must reject a second blade");
        helper.assertTrue(blades.getCount() == 1, "Failed installation must not consume");
        GuillotineStructure.placeIncomplete(level, core, Direction.NORTH, GuillotineStructure.bounds(core));
        helper.assertTrue(GuillotineStructure.isComplete(level, core), "Generation must preserve an installed blade");
        helper.assertTrue(GuillotineStructure.tryRemove(level, core, player), "Removal must return the blade");
        helper.assertTrue(countBlades(player) == 1, "Removal must deliver exactly one blade");
        helper.assertTrue(!GuillotineStructure.tryRemove(level, core, player), "Repeated removal must fail");
        helper.assertTrue(countBlades(player) == 1 && GuillotineStructure.isFrameIntact(level, core),
                "Repeated removal must neither duplicate nor break the frame");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void damagedWrongFacingAndFakePlayersAreRejected(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos core = prepare(helper);
        BladePlayer player = player(level, core);
        ItemStack blade = new ItemStack(GuillotineContent.BLADE_ITEM.get());
        var fake = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "GuillotineFake"));
        fake.setPos(core.getX() + 0.5, core.getY() + 1, core.getZ() - 0.5);
        helper.assertTrue(!GuillotineStructure.tryInstall(level, core, fake, blade), "Fake player cannot install");
        BlockPos post = GuillotineStructure.worldPosition(core, Direction.NORTH, GuillotineStructure.OFFSETS.get(9));
        level.setBlock(post, GuillotineStructure.expectedPart(9, Direction.EAST), 3);
        helper.assertTrue(!GuillotineStructure.isFrameIntact(level, core), "Wrong direction must invalidate the frame");
        helper.assertTrue(!GuillotineStructure.tryInstall(level, core, player, blade), "Damaged frame cannot accept a blade");
        helper.assertTrue(blade.getCount() == 1, "Rejected install must preserve inventory");
        level.setBlock(post, GuillotineStructure.expectedPart(9, Direction.NORTH), 3);
        helper.assertTrue(GuillotineStructure.tryInstall(level, core, player, blade), "Repaired frame must accept blade");
        level.setBlock(post, Blocks.AIR.defaultBlockState(), 3);
        helper.assertTrue(!GuillotineStructure.isComplete(level, core), "Damage must stop activation immediately");
        helper.assertTrue(GuillotineStructure.tryRemove(level, core, player), "Progression blade must be recoverable after damage");
        helper.assertTrue(countBlades(player) == 1, "Damaged-frame recovery must return one item");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void ordinaryBladeCannotImpersonateInstalledBlade(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos core = prepare(helper);
        BlockPos slot = GuillotineStructure.bladePosition(core);
        level.setBlock(slot, GuillotineContent.BLADE.get().defaultBlockState(), 3);
        helper.assertTrue(!GuillotineStructure.isComplete(level, core), "Loose blade must not count as an installed blade");
        helper.assertTrue(GuillotineStructure.findCore(level, slot) == null, "Loose blade must not forward interaction");
        level.setBlock(slot, GuillotineContent.BLADE.get().defaultBlockState().setValue(GuillotineBladeBlock.MOUNTED, true)
                .setValue(GuillotineStructure.FACING, Direction.SOUTH), 3);
        helper.assertTrue(!GuillotineStructure.isComplete(level, core), "Mismatched mounted blade must not activate");
        level.setBlock(slot, Blocks.STONE.defaultBlockState(), 3);
        GuillotineStructure.restoreEmptySocket(level, core);
        helper.assertTrue(level.getBlockState(slot).is(Blocks.STONE), "Socket recovery must preserve replacement blocks");
        level.setBlock(slot, Blocks.AIR.defaultBlockState(), 3);
        GuillotineStructure.restoreEmptySocket(level, core);
        helper.assertTrue(GuillotineStructure.isFrameIntact(level, core), "Empty mined socket must be repairable");
        helper.succeed();
    }

    private static BlockPos prepare(GameTestHelper helper) {
        BlockPos core = helper.absolutePos(new BlockPos(3, 1, 3));
        clear(helper.getLevel(), core);
        GuillotineStructure.placeIncomplete(helper.getLevel(), core, Direction.NORTH, GuillotineStructure.bounds(core));
        return core;
    }

    private static void clear(ServerLevel level, BlockPos core) {
        for (BlockPos pos : BlockPos.betweenClosed(core.offset(-1, 0, -1), core.offset(1, 4, 1)))
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
    }

    private static BladePlayer player(ServerLevel level, BlockPos core) {
        BladePlayer player = new BladePlayer(level);
        player.setPos(core.getX() + 0.5, core.getY() + 1, core.getZ() - 0.5);
        return player;
    }

    private static int countBlades(BladePlayer player) {
        int count = 0;
        for (ItemStack item : player.getInventory().items)
            if (item.is(GuillotineContent.BLADE_ITEM.get())) count += item.getCount();
        return count;
    }

    private static final class BladePlayer extends ServerPlayer {
        private BladePlayer(ServerLevel level) {
            super(level.getServer(), level, new GameProfile(UUID.randomUUID(), "GuillotineTest"));
            connection = new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), this) {
                @Override public void send(Packet<?> packet) {}
                @Override public void disconnect(Component reason) {}
            };
        }
    }
}
