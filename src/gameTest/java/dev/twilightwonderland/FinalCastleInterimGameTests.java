package dev.twilightwonderland;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.guillotine.GuillotineBlockEntity;
import dev.twilightwonderland.guillotine.GuillotineStructure;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.portal.GuillotineReturn;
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
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import twilightforest.world.components.structures.finalcastle.FinalCastleBossGazeboComponent;
import twilightforest.world.components.structures.finalcastle.FinalCastleMainComponent;
import twilightforest.world.registration.TFGenerationSettings;

import java.util.UUID;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FinalCastleInterimGameTests {
    @GameTest(template = "empty", timeoutTicks = 160)
    public static void nativeGazeboBuildsCompleteGothicGuillotineSanctum(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos horizontal = helper.absolutePos(new BlockPos(128, 0, 128));
        BlockPos start = new BlockPos(horizontal.getX(), 220, horizontal.getZ());
        FinalCastleMainComponent keep = new FinalCastleMainComponent(0, start.getX(), 0, start.getZ());
        FinalCastleBossGazeboComponent gazebo = new FinalCastleBossGazeboComponent(1, keep, 0, 0, 0);
        BoundingBox old = gazebo.getBoundingBox();
        gazebo.move(start.getX() - old.minX(), start.getY() - old.minY(), start.getZ() - old.minZ());
        gazebo.addChildren(keep, new StructurePiecesBuilder(), RandomSource.create(0));
        BoundingBox box = gazebo.getBoundingBox();
        for (BlockPos pos : BlockPos.betweenClosed(start, start.offset(20, 11, 20))) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
        }
        for (int x = box.minX(); x <= box.maxX(); x++) {
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                level.setBlock(new BlockPos(x, box.minY() - 1, z), Blocks.STONE.defaultBlockState(), 2);
            }
        }
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
            for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
                var clip = new BoundingBox(cx * 16, level.getMinBuildHeight(), cz * 16,
                        cx * 16 + 15, level.getMaxBuildHeight() - 1, cz * 16 + 15);
                gazebo.postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(),
                        RandomSource.create(0), clip, new ChunkPos(cx, cz), start);
            }
        }
        BlockPos core = start.offset(10, 0, 10);
        Direction approach = Direction.NORTH;
        helper.assertTrue(GuillotineStructure.isComplete(level, core),
                "Final Castle sanctum must assemble a complete, armed 5-block guillotine");
        helper.assertTrue(level.getBlockState(core).getValue(GuillotineStructure.FACING) == approach,
                "The guillotine must face the entrance");
        BlockPos carpet = GuillotineStructure.worldPosition(core, approach, new BlockPos(0, 0, -4));
        helper.assertTrue(level.getBlockState(carpet).is(Blocks.RED_CARPET),
                "Processional crimson carpet must lead to the guillotine");
        BlockPos book = GuillotineStructure.worldPosition(core, approach, new BlockPos(-4, 0, -3));
        helper.assertTrue(level.getBlockEntity(book) instanceof LecternBlockEntity lectern && !lectern.getBook().isEmpty(),
                "The final folio lectern remains beside the aisle");
        helper.assertTrue(level.getBlockState(start.offset(10, 0, 0)).isAir(), "The force field needs an entrance");
        helper.assertTrue(level.getEntitiesOfClass(ArmorStand.class, new AABB(start, start.offset(21, 12, 21))).isEmpty(),
                "Upstream WIP hologram should not remain in fresh generation");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void firstUsePlaysCinematicAndAwardsApronOnceThenRepeatsImmediately(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        ServerLevel forest = overworld.getServer().getLevel(TFGenerationSettings.DIMENSION_KEY);
        BlockPos landing = helper.absolutePos(new BlockPos(2, 3, 2));
        overworld.setBlock(landing.below(), Blocks.STONE.defaultBlockState(), 2);
        overworld.setBlock(landing, Blocks.AIR.defaultBlockState(), 2);
        overworld.setBlock(landing.above(), Blocks.AIR.defaultBlockState(), 2);
        BlockPos core = new BlockPos(landing.getX(), 140, landing.getZ());
        var bounds = GuillotineStructure.bounds(core);
        for (BlockPos pos : BlockPos.betweenClosed(core.offset(-1, 0, -1), core.offset(1, 4, 1))) {
            forest.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
        }
        GuillotineStructure.placeComplete(forest, core, Direction.SOUTH, bounds);
        ExitPlayer player = new ExitPlayer(forest);
        player.setPos(core.getX() + .5, core.getY() + .25, core.getZ() + 1.8);
        player.setRespawnPosition(Level.OVERWORLD, landing, 0, true, false);
        player.getInventory().add(new ItemStack(Items.DIAMOND, 3));
        player.setExperienceLevels(7);
        player.setHealth(12);
        GuillotineBlockEntity frame = (GuillotineBlockEntity) forest.getBlockEntity(core);

        helper.assertTrue(GuillotineReturn.activate(player, frame), "First use must start the cinematic sequence");
        helper.assertTrue(GuillotineReturn.isInSequence(player), "Player must enter active sequence");
        helper.assertTrue(frame.animState() == GuillotineBlockEntity.ANIM_EXECUTING,
                "BlockEntity must enter EXECUTING animation state");
        helper.assertTrue(player.serverLevel() == forest, "First use must not teleport before the blade drops");

        helper.runAfterDelay(GuillotineReturn.CINEMATIC_TRANSFER_TICKS + 4, () -> {
            try {
                helper.assertTrue(player.serverLevel() == overworld, "First use must transfer to Overworld after drop");
                helper.assertTrue(GuillotineReturn.hasCompletedFirstUse(player), "First use must be marked complete");
                helper.assertTrue(player.getInventory().countItem(WonderlandItems.ALICE_DRESS.get()) == 1,
                        "First use must award Alice's Blue Apron Dress");
                helper.assertTrue(player.getInventory().countItem(Items.DIAMOND) == 3
                        && player.experienceLevel == 7 && player.getHealth() == 12, "Return is not a death");
                helper.assertTrue(landing.equals(player.getRespawnPosition()), "Spawn must not be rewritten");

                // Simulate a repeat visit: return immediately without replaying the cinematic or duplicating the apron
                frame.cancelExecutionAnimation();
                for (int i = 0; i < GuillotineBlockEntity.RESET_TICKS + 2; i++) {
                    GuillotineBlockEntity.serverTick(forest, core, forest.getBlockState(core), frame);
                }
                player.teleportTo(forest, core.getX() + .5, core.getY() + .25, core.getZ() + 1.8, 0, 0);
                helper.assertTrue(GuillotineReturn.activate(player, frame), "Repeat use must succeed");
                helper.assertTrue(!GuillotineReturn.isInSequence(player), "Repeat use must not replay the long cinematic");
                helper.assertTrue(player.serverLevel() == overworld, "Repeat use returns immediately");
                helper.assertTrue(player.getInventory().countItem(WonderlandItems.ALICE_DRESS.get()) == 1,
                        "Repeat use must never grant a second apron");
            } finally {
                player.discard();
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void landingRejectsHazardsAndInsufficientHeadroom(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ExitPlayer player = new ExitPlayer(level);
        BlockPos at = helper.absolutePos(new BlockPos(2, 3, 2));
        Vec3 landing = Vec3.atBottomCenterOf(at);
        level.setBlock(at.below(), Blocks.STONE.defaultBlockState(), 2);
        level.setBlock(at, Blocks.AIR.defaultBlockState(), 2);
        level.setBlock(at.above(), Blocks.AIR.defaultBlockState(), 2);
        helper.assertTrue(GuillotineReturn.safe(level, player, landing), "An unobstructed solid platform should be safe");
        level.setBlock(at.above(), Blocks.STONE.defaultBlockState(), 2);
        helper.assertTrue(!GuillotineReturn.safe(level, player, landing), "Solid headroom must be rejected");
        level.setBlock(at.above(), Blocks.AIR.defaultBlockState(), 2);
        level.setBlock(at.below(), Blocks.MAGMA_BLOCK.defaultBlockState(), 2);
        helper.assertTrue(!GuillotineReturn.safe(level, player, landing), "A damaging floor must be rejected");
        Vec3 borderOverlap = new Vec3(level.getWorldBorder().getMaxX() - .1, landing.y, 0);
        helper.assertTrue(!GuillotineReturn.safe(level, player, borderOverlap),
                "The entire player hitbox must fit inside the border, not merely overlap it");
        helper.succeed();
    }

    private static final class ExitPlayer extends ServerPlayer {
        private ExitPlayer(ServerLevel level) {
            super(level.getServer(), level, new GameProfile(UUID.randomUUID(), "ExitFixture"));
            connection = new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), this) {
                @Override public void send(Packet<?> packet) {}
                @Override public void disconnect(Component reason) {}
            };
        }
    }
}
