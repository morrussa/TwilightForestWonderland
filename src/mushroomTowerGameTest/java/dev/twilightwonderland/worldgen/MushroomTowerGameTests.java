package dev.twilightwonderland.worldgen;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MushroomTowerGameTests {
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void sixOClockHasRealHomesAndAnEmptySeat(GameTestHelper helper) {
        var level = helper.getLevel().getServer().getLevel(WonderlandLevels.KEY);
        var generator = WonderlandChunkGenerator.in(level);
        var tower = level.registryAccess().registryOrThrow(Registries.STRUCTURE)
                .getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE, MushroomTower.ID));
        var located = generator.findNearestMapStructure(level, HolderSet.direct(tower), BlockPos.ZERO, 40, false);
        helper.assertTrue(located != null, "No mushroom tower near the Wonderland origin");
        var cp = new ChunkPos(located.getFirst());
        var start = level.getChunkSource().getChunk(cp.x, cp.z, ChunkStatus.STRUCTURE_STARTS, true)
                .getStartForStructure(tower.value());
        helper.assertTrue(start != null && start.isValid(), "Locate must refer to a real start");
        var ctx = StructurePieceSerializationContext.fromLevel(level);
        var tag = start.createTag(ctx, cp);
        var copy = StructureStart.loadStaticStart(ctx, tag, level.getSeed());
        helper.assertTrue(copy != null && copy.isValid() && copy.getBoundingBox().equals(start.getBoundingBox()),
                "Town bounds must survive a save/load");
        BlockPos base = cp.getMiddleBlockPosition(start.getBoundingBox().minY() + 12);
        for (int i = 0; i < 5; i++) for (int j = 0; j < 5; j++) {
            if (i % 4 == 0 && j % 4 == 0) continue;
            var id = MushroomTower.ID.withSuffix("/town_" + i + "_" + j);
            var piece = level.getStructureManager().get(id).orElseThrow();
            var origin = base.offset(16 * i - 40, 0, 16 * j - 40);
            level.getChunkAt(origin);
            var settings = new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings();
            // Compare an actual roofing block on every side of the chunk seams with the authored template.
            for (var block : piece.filterBlocks(origin, settings, Blocks.RED_CONCRETE)) {
                helper.assertTrue(level.getBlockState(block.pos()).is(Blocks.RED_CONCRETE), "Broken roof at " + block.pos());
            }
        }
        helper.assertTrue(level.getBlockEntity(base.offset(6, 49, 7)) instanceof SignBlockEntity sign && sign.isWaxed(),
                "Missing tea arch plaque");
        helper.assertTrue(level.getBlockState(base.offset(0, 68, 17)).is(Blocks.OCHRE_FROGLIGHT), "Missing dial");
        helper.assertTrue(level.getBlockState(base.offset(0, 47, 20)).is(Blocks.CAKE), "Missing cake");
        helper.assertTrue(level.getBlockState(base.offset(-2, 46, 23)).isAir()
                && level.getBlockState(base.offset(2, 46, 23)).is(Blocks.DARK_OAK_STAIRS), "Empty seat");
        helper.assertTrue(level.getBlockState(base.offset(0, 119, 0)).is(Blocks.LIGHTNING_ROD), "Missing rooftop");
        helper.succeed();
    }
}
