package dev.twilightwonderland;

import dev.twilightwonderland.boat.BoatEntities;
import dev.twilightwonderland.boat.PaperBoat;
import dev.twilightwonderland.decor.SwingSeatEntity;
import dev.twilightwonderland.decor.TearReedsBlock;
import dev.twilightwonderland.decor.WonderlandDecorContent;
import dev.twilightwonderland.decor.WonderlandSwingBlock;
import dev.twilightwonderland.decor.WonderlandSwingBlockEntity;
import dev.twilightwonderland.worldgen.BrokenSwingMemorialStructure;
import dev.twilightwonderland.worldgen.LakeOfTearsRegion;
import dev.twilightwonderland.worldgen.PaperBoatJettyStructure;
import dev.twilightwonderland.worldgen.WonderlandChunkGenerator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import twilightforest.init.TFBlocks;
import twilightforest.world.registration.TFGenerationSettings;

import java.util.List;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DarkFairyTaleStructuresGameTests {

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void lakeShoreJettySitesAreDeterministicAndPointInward(GameTestHelper helper) {
        LakeOfTearsRegion lake = new LakeOfTearsRegion(new ChunkPos(64, -48), 0.7D, 1.9D, 2.5D);
        List<PaperBoatJettyStructure.Site> first = PaperBoatJettyStructure.lakeShoreSites(lake, 424242L);
        List<PaperBoatJettyStructure.Site> repeat = PaperBoatJettyStructure.lakeShoreSites(lake, 424242L);
        helper.assertTrue(first.equals(repeat) && first.size() == 4,
                "Lake shore sites must be deterministic with 4 distinct shore docks");
        var seen = new java.util.HashSet<ChunkPos>();
        for (PaperBoatJettyStructure.Site site : first) {
            helper.assertTrue(site.lakeOfTears() && seen.add(site.chunk()), "Each shore jetty must occupy a distinct chunk");
            int dot = (lake.centerX() - site.targetX()) * site.waterFacing().getStepX()
                    + (lake.centerZ() - site.targetZ()) * site.waterFacing().getStepZ();
            helper.assertTrue(dot > 0, "Each shore jetty must point inward toward the Lake of Tears");
        }
        helper.assertTrue(!first.equals(PaperBoatJettyStructure.lakeShoreSites(lake, 987654321L)),
                "Different world seeds must vary shoreline jetty positions");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void lakeOfTearsShoreGeneratesStrandedPaperBoatJetty(GameTestHelper helper) {
        ServerLevel level = wonderland(helper);
        WonderlandChunkGenerator generator = WonderlandChunkGenerator.in(level);
        helper.assertTrue(generator != null, "Wonderland dimension must use WonderlandChunkGenerator");
        LakeOfTearsRegion lake = generator.lakeOfTears();

        var jettyHolder = level.registryAccess().registryOrThrow(Registries.STRUCTURE)
                .getHolderOrThrow(PaperBoatJettyStructure.KEY);
        var located = generator.findNearestMapStructure(level, HolderSet.direct(jettyHolder),
                lake.centerAt(generator.getSeaLevel()), 100, false);
        helper.assertTrue(located != null && located.getSecond().is(PaperBoatJettyStructure.KEY),
                "Locating paper_boat_jetty from the Lake of Tears must succeed");

        List<PaperBoatJettyStructure.Site> shoreSites = PaperBoatJettyStructure.lakeShoreSites(lake, level.getSeed());
        helper.assertTrue(shoreSites.size() >= 3, "Lake of Tears must provide shoreline jetty sites");
        PaperBoatJettyStructure.Site site = shoreSites.get(0);
        var startChunk = level.getChunkSource().getChunk(site.chunk().x, site.chunk().z, ChunkStatus.STRUCTURE_STARTS, true);
        StructureStart start = startChunk.getStartForStructure(jettyHolder.value());
        helper.assertTrue(start != null && start.isValid() && !start.getPieces().isEmpty(),
                "Lake shore site must persist a valid PaperBoatJetty structure start");

        // Verify NBT serialization round-trip
        var ctx = StructurePieceSerializationContext.fromLevel(level);
        StructureStart reloaded = StructureStart.loadStaticStart(ctx, start.createTag(ctx, site.chunk()), level.getSeed());
        helper.assertTrue(reloaded != null && reloaded.isValid(), "PaperBoatJetty piece must survive NBT serialization");

        PaperBoatJettyStructure.JettyPiece piece = (PaperBoatJettyStructure.JettyPiece) start.getPieces().get(0);
        BoundingBox bounds = piece.getBoundingBox();
        loadFullChunks(level, bounds);

        BlockPos anchor = piece.anchor();
        Direction facing = piece.facing();
        BlockPos signPos = localToWorld(anchor, facing, 2, 2, -2);
        BlockPos barrelPos = localToWorld(anchor, facing, -2, 0, -2);
        BlockPos lanternPos = localToWorld(anchor, facing, -2, 2, 9);
        BlockPos wardTilePos = localToWorld(anchor, facing, 0, -1, -2);

        helper.assertTrue(level.getBlockEntity(signPos) instanceof SignBlockEntity sign && sign.isWaxed(),
                "Jetty dock sign must exist and be waxed at " + signPos);
        helper.assertTrue(level.getBlockEntity(barrelPos) instanceof BarrelBlockEntity,
                "Jetty supply barrel must exist at " + barrelPos);
        helper.assertTrue(level.getBlockState(lanternPos).is(Blocks.SOUL_LANTERN),
                "Lake of Tears jetty beacon must hang a soul lantern at " + lanternPos);
        helper.assertTrue(level.getBlockState(wardTilePos).is(Blocks.QUARTZ_BRICKS),
                "Subtle Ward-115 white tile leak must exist in the shore mud at " + wardTilePos);

        BlockPos reedBase = localToWorld(anchor, facing, -4, -1, 0);
        var reedState = level.getBlockState(reedBase);
        helper.assertTrue(reedState.is(WonderlandDecorContent.TEAR_REEDS.get())
                        && reedState.getValue(TearReedsBlock.WATERLOGGED),
                "Waterlogged Tear Reeds must flank the jetty cove at " + reedBase);

        AABB boatArea = new AABB(bounds.minX() - 2, bounds.minY(), bounds.minZ() - 2,
                bounds.maxX() + 2, bounds.maxY(), bounds.maxZ() + 2);
        // FULL terrain does not imply that adjacent entity sections are visible yet.
        // Hold only this dock while the server integrates its entity chunks.
        var ticket = TicketType.<ChunkPos>create("jetty_test", java.util.Comparator.comparingLong(ChunkPos::toLong), 1200);
        var dock = new ChunkPos(anchor);
        level.getChunkSource().addRegionTicket(ticket, dock, 2, dock);
        helper.startSequence().thenWaitUntil(() -> {
            for (int x = bounds.minX() >> 4; x <= bounds.maxX() >> 4; x++) {
                for (int z = bounds.minZ() >> 4; z <= bounds.maxZ() >> 4; z++) {
                    helper.assertTrue(level.areEntitiesLoaded(ChunkPos.asLong(x, z)), "Waiting for jetty entities " + x + "," + z);
                }
            }
        }).thenExecute(() -> {
            var boats = level.getEntitiesOfClass(PaperBoat.class, boatArea);
            level.getChunkSource().removeRegionTicket(ticket, dock, 2, dock);
            helper.assertTrue(boats.size() == 2,
                    "Expected exactly 2 stranded PaperBoat entities beside the jetty, found " + boats.size());
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void woodlandGeneratesBrokenSwingAndScrapedMemorial(GameTestHelper helper) {
        ServerLevel level = wonderland(helper);
        WonderlandChunkGenerator generator = WonderlandChunkGenerator.in(level);
        helper.assertTrue(generator != null, "Wonderland dimension must use WonderlandChunkGenerator");

        var memorialHolder = level.registryAccess().registryOrThrow(Registries.STRUCTURE)
                .getHolderOrThrow(BrokenSwingMemorialStructure.KEY);
        var located = generator.findNearestMapStructure(level, HolderSet.direct(memorialHolder),
                new BlockPos(0, generator.getSeaLevel(), 0), 120, false);
        helper.assertTrue(located != null && located.getSecond().is(BrokenSwingMemorialStructure.KEY),
                "Locating broken_swing_memorial from Wonderland origin must find a real glade");

        BlockPos target = located.getFirst();
        ChunkPos startPos = new ChunkPos(target);
        StructureStart start = level.getChunkSource()
                .getChunk(startPos.x, startPos.z, ChunkStatus.STRUCTURE_STARTS, true)
                .getStartForStructure(memorialHolder.value());
        helper.assertTrue(start != null && start.isValid() && !start.getPieces().isEmpty(),
                "Located memorial chunk must hold a valid structure start");

        var ctx = StructurePieceSerializationContext.fromLevel(level);
        StructureStart reloaded = StructureStart.loadStaticStart(ctx, start.createTag(ctx, startPos), level.getSeed());
        helper.assertTrue(reloaded != null && reloaded.isValid(), "BrokenSwingMemorial piece must survive NBT serialization");

        BrokenSwingMemorialStructure.MemorialPiece piece = (BrokenSwingMemorialStructure.MemorialPiece) start.getPieces().get(0);
        loadFullChunks(level, piece.getBoundingBox());

        BlockPos anchor = piece.anchor();
        Direction facing = piece.facing();

        // Center broken WonderlandSwing block hanging beneath the y=5 timber crossbeam
        BlockPos swingPos = localToWorld(anchor, facing, 0, 1, -1);
        var swingState = level.getBlockState(swingPos);
        helper.assertTrue(swingState.is(WonderlandDecorContent.WONDERLAND_SWING.get())
                        && swingState.getValue(WonderlandSwingBlock.BROKEN),
                "Memorial glade must place a broken WonderlandSwing block at " + swingPos);
        helper.assertTrue(WonderlandSwingBlockEntity.findBeamHeight(level, swingPos) == 4,
                "Swing must detect the timber crossbeam 4 blocks above at " + swingPos);

        // Snapped iron chain resting horizontally on the ground right below the dropped right edge
        var fallenChain = level.getBlockState(localToWorld(anchor, facing, 1, 1, -1));
        helper.assertTrue(fallenChain.is(Blocks.CHAIN) && fallenChain.getValue(ChainBlock.AXIS) != Direction.Axis.Y,
                "Snapped chain link must lie horizontally on the ground");

        // Gothic wrought-iron fence, scraped gravestone sign, wither rose, Ward-115 tile leak & keepsake barrel
        helper.assertTrue(level.getBlockState(localToWorld(anchor, facing, 4, 1, 4)).is(TFBlocks.WROUGHT_IRON_FENCE.get()),
                "Corner wrought-iron fence post must be placed");
        helper.assertTrue(level.getBlockEntity(localToWorld(anchor, facing, 3, 1, 2)) instanceof SignBlockEntity sign && sign.isWaxed(),
                "Scraped gravestone sign must exist and be waxed");
        helper.assertTrue(level.getBlockState(localToWorld(anchor, facing, 3, 1, 1)).is(Blocks.WITHER_ROSE),
                "Wither rose must sit before the gravestone");
        helper.assertTrue(level.getBlockState(localToWorld(anchor, facing, 0, 0, 0)).is(Blocks.QUARTZ_BRICKS),
                "Subtle Ward-115 white tile leak must peek out under the fallen swing");
        helper.assertTrue(level.getBlockEntity(localToWorld(anchor, facing, -2, 1, 3)) instanceof BarrelBlockEntity,
                "Keepsake barrel must be tucked beside the fallen log");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void nativeTwilightForestGeneratesNeitherDarkFairyTaleStructure(GameTestHelper helper) {
        ServerLevel wonderland = wonderland(helper);
        ServerLevel nativeLevel = wonderland.getServer().getLevel(TFGenerationSettings.DIMENSION_KEY);
        helper.assertTrue(nativeLevel != null, "Original Twilight Forest dimension must exist");
        var nativeGen = nativeLevel.getChunkSource().getGenerator();
        var reg = nativeLevel.registryAccess().registryOrThrow(Registries.STRUCTURE);
        var jetty = reg.getHolderOrThrow(PaperBoatJettyStructure.KEY);
        var memorial = reg.getHolderOrThrow(BrokenSwingMemorialStructure.KEY);

        helper.assertTrue(nativeGen.findNearestMapStructure(nativeLevel, HolderSet.direct(jetty),
                        BlockPos.ZERO, 80, false) == null,
                "Native Twilight Forest must never locate PaperBoatJetty");
        helper.assertTrue(nativeGen.findNearestMapStructure(nativeLevel, HolderSet.direct(memorial),
                        BlockPos.ZERO, 80, false) == null,
                "Native Twilight Forest must never locate BrokenSwingMemorial");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void tearReedsCushionPaperBoatsAndSwingRepairsAndMounts(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();

        // 1. Tear Reeds waterlogged placement + PaperBoat mooring deceleration
        BlockPos mud = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockPos water = mud.above();
        level.setBlock(mud, Blocks.MUD.defaultBlockState(), 3);
        level.setBlock(water, Blocks.WATER.defaultBlockState(), 3);
        level.setBlock(water.above(), Blocks.AIR.defaultBlockState(), 3);
        TearReedsBlock.placeStalk(level, water, 2);

        var bottomReed = level.getBlockState(water);
        var topReed = level.getBlockState(water.above());
        helper.assertTrue(bottomReed.is(WonderlandDecorContent.TEAR_REEDS.get())
                        && bottomReed.getValue(TearReedsBlock.WATERLOGGED)
                        && bottomReed.getValue(TearReedsBlock.PART) == TearReedsBlock.ReedPart.BOTTOM,
                "Bottom Tear Reed in shallow water must be waterlogged BOTTOM part");
        helper.assertTrue(topReed.is(WonderlandDecorContent.TEAR_REEDS.get())
                        && !topReed.getValue(TearReedsBlock.WATERLOGGED)
                        && topReed.getValue(TearReedsBlock.PART) == TearReedsBlock.ReedPart.TOP,
                "Top Tear Reed must be dry TOP part with cattail plume");

        PaperBoat boat = BoatEntities.PAPER_BOAT.get().create(level);
        helper.assertTrue(boat != null, "PaperBoat must instantiate");
        boat.moveTo(water.getX() + 0.5D, water.getY() + 0.3D, water.getZ() + 0.5D, 0.0F, 0.0F);
        boat.setDeltaMovement(0.30D, 0.0D, 0.0D);
        bottomReed.entityInside(level, water, boat);
        helper.assertTrue(boat.getDeltaMovement().x < 0.25D,
                "Gliding through Tear Reeds must gently cushion PaperBoat velocity");
        boat.discard();

        // 2. Broken WonderlandSwing -> repair with Chain -> mount SwingSeatEntity
        BlockPos swingPos = helper.absolutePos(new BlockPos(5, 3, 2));
        level.setBlock(swingPos.above(3), Blocks.DARK_OAK_LOG.defaultBlockState(), 3);
        level.setBlock(swingPos, WonderlandDecorContent.WONDERLAND_SWING.get().defaultBlockState()
                .setValue(WonderlandSwingBlock.FACING, Direction.SOUTH)
                .setValue(WonderlandSwingBlock.BROKEN, true), 3);

        helper.assertTrue(WonderlandSwingBlockEntity.findBeamHeight(level, swingPos) == 3,
                "Swing must scan upward and detect beam height 3");

        Player mock = helper.makeMockPlayer();
        mock.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CHAIN, 1));
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(swingPos), Direction.SOUTH, swingPos, false);
        level.getBlockState(swingPos).use(level, mock, InteractionHand.MAIN_HAND, hit);
        helper.assertTrue(!level.getBlockState(swingPos).getValue(WonderlandSwingBlock.BROKEN),
                "Right-clicking broken swing with a Chain must repair it");
        helper.assertTrue(mock.getMainHandItem().isEmpty(),
                "Repairing swing in survival must consume one Chain");

        // Now interact with empty hand to sit on the repaired swing
        level.getBlockState(swingPos).use(level, mock, InteractionHand.MAIN_HAND, hit);
        helper.assertTrue(mock.getVehicle() instanceof SwingSeatEntity,
                "Right-clicking repaired swing with empty hand must seat the player on SwingSeatEntity");
        mock.stopRiding();
        helper.succeed();
    }

    private static ServerLevel wonderland(GameTestHelper helper) {
        ServerLevel level = helper.getLevel().getServer().getLevel(WonderlandLevels.KEY);
        helper.assertTrue(level != null, "The separate Wonderland dimension must exist");
        return level;
    }

    private static void loadFullChunks(ServerLevel level, BoundingBox bounds) {
        for (int cx = bounds.minX() >> 4; cx <= bounds.maxX() >> 4; cx++) {
            for (int cz = bounds.minZ() >> 4; cz <= bounds.maxZ() >> 4; cz++) {
                var chunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, true);
                if (!(chunk instanceof LevelChunk)) {
                    throw new IllegalStateException("Expected FULL chunk at " + cx + "," + cz);
                }
            }
        }
    }

    private static BlockPos localToWorld(BlockPos anchor, Direction facing, int x, int y, int z) {
        return switch (facing) {
            case SOUTH -> anchor.offset(x, y, z);
            case WEST -> anchor.offset(-z, y, x);
            case NORTH -> anchor.offset(-x, y, -z);
            case EAST -> anchor.offset(z, y, -x);
            default -> anchor.offset(x, y, z);
        };
    }
}
