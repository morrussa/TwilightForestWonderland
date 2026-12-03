package dev.twilightwonderland;

import dev.twilightwonderland.worldgen.UniqueFinalRegion;
import dev.twilightwonderland.worldgen.FinalRegionSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import twilightforest.init.TFBiomes;
import twilightforest.init.TFDimensionSettings;
import twilightforest.init.TFLandmark;
import twilightforest.init.TFStructures;
import twilightforest.util.LegacyLandmarkPlacements;
import twilightforest.world.components.biomesources.TFBiomeProvider;
import twilightforest.world.components.chunkgenerators.ChunkGeneratorTwilight;
import twilightforest.world.registration.TFGenerationSettings;
import twilightforest.world.components.layer.KeyBiomesLayer;
import twilightforest.world.components.layer.CompanionBiomesLayer;
import twilightforest.world.components.layer.vanillalegacy.context.LazyAreaContext;
import com.mojang.datafixers.util.Pair;

import java.util.List;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class UniqueFinalRegionGameTests {
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void layoutIsDeterministicAndInsideFiveThousandBlocks(GameTestHelper helper) {
        long seed = TFDimensionSettings.seed;
        UniqueFinalRegion region = UniqueFinalRegion.forSeed(seed);
        helper.assertTrue(region.equals(UniqueFinalRegion.forSeed(seed)), "The seed must produce stable coordinates");
        double distance = Math.hypot(region.centerX(), region.centerZ());
        helper.assertTrue(distance + UniqueFinalRegion.REGION_ENVELOPE < 5000, "The entire final biome group must be within radius 5000");
        helper.assertTrue(LegacyLandmarkPlacements.chunkHasLandmarkCenter(region.castleChunk()),
                "The castle must align with the upstream landmark grid");
        KeyBiomesLayer keys = new KeyBiomesLayer(List.of(TFBiomes.GLACIER, TFBiomes.FIRE_SWAMP,
                TFBiomes.DARK_FOREST_CENTER, TFBiomes.FINAL_PLATEAU));
        var keyArea = keys.run(new LazyAreaContext(25, 1000),
                new LazyAreaContext(25, 1).createResult((x, z) -> TFBiomes.FOREST));
        var natural = new CompanionBiomesLayer(List.of(Pair.of(TFBiomes.FINAL_PLATEAU, TFBiomes.HIGHLANDS)))
                .run(new LazyAreaContext(25, 1000), keyArea);
        int cores = 0;
        for (int x = -64; x <= 64; x++) for (int z = -64; z <= 64; z++) {
            var original = natural.getBiome(x, z);
            var filtered = region.filterCore(x, z, original);
            if (filtered.equals(TFBiomes.FINAL_PLATEAU)) cores++;
            if (!original.equals(TFBiomes.FINAL_PLATEAU))
                helper.assertTrue(filtered.equals(original), "All original companion biomes must remain unchanged");
        }
        helper.assertTrue(cores == 1, "Only one natural final plateau core may remain");
        for (int[] offset : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int x = region.coreX() + offset[0], z = region.coreZ() + offset[1];
            helper.assertTrue(region.filterCore(x, z, natural.getBiome(x, z)).equals(TFBiomes.HIGHLANDS),
                    "The original cross must retain its four highland arms");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void realGeneratorHasOneValidCastleAndMatchingTerrain(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel().getServer().getLevel(TFGenerationSettings.DIMENSION_KEY);
        helper.assertTrue(level != null, "Wonderland must exist");
        ChunkGeneratorTwilight generator = (ChunkGeneratorTwilight) level.getChunkSource().getGenerator();
        TFBiomeProvider biomes = (TFBiomeProvider) generator.getBiomeSource();
        UniqueFinalRegion region = ((FinalRegionSource) biomes).twilightWonderland$finalRegion();
        var sampler = level.getChunkSource().randomState().sampler();
        helper.assertTrue(biomes.getNoiseBiome(region.centerX() >> 2, 32, region.centerZ() >> 2, sampler)
                        .is(TFBiomes.FINAL_PLATEAU), "Real biome queries must use the unique plateau at " + region);
        helper.assertTrue(biomes.getBiomeDepth(region.centerX() >> 2, region.centerZ() >> 2) > 10,
                "Terrain depth must match the plateau instead of the replaced underlying biome");
        BufferedImage map = new BufferedImage(512, 512, BufferedImage.TYPE_INT_RGB);
        int plateauSamples = 0, thornsSamples = 0, highlandsSamples = 0;
        for (int x = 0; x < 512; x++) for (int z = 0; z < 512; z++) {
            var biome = biomes.getNoiseBiome((region.centerX() >> 2) + x - 256, 32,
                    (region.centerZ() >> 2) + z - 256, sampler);
            int color = 0x344E41;
            if (biome.is(TFBiomes.FINAL_PLATEAU)) { color = 0xC6B6CF; plateauSamples++; }
            else if (biome.is(TFBiomes.THORNLANDS)) { color = 0x753C52; thornsSamples++; }
            else if (biome.is(TFBiomes.HIGHLANDS)) { color = 0xAD885A; highlandsSamples++; }
            else if (biome.is(TFBiomes.STREAM) || biome.is(TFBiomes.LAKE)) color = 0x387C98;
            map.setRGB(x, z, color);
        }
        helper.assertTrue(plateauSamples > 0 && thornsSamples > 0 && highlandsSamples > 0,
                "All three original biome roles must survive the final zoom and river stages");
        Files.createDirectories(Path.of("verification"));
        ImageIO.write(map, "png", Path.of("verification/unique-final-region.png").toFile());
        int accepted = 0;
        var plateau = level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(TFBiomes.FINAL_PLATEAU);
        for (int x = -320; x <= 320; x++) for (int z = -320; z <= 320; z++) {
            if (generator.isLandmarkPickedForChunk(TFLandmark.FINAL_CASTLE, plateau, x, z, level.getSeed())) accepted++;
        }
        helper.assertTrue(accepted == 1, "Exactly one castle start must be accepted within the 5000-block search area");
        helper.assertTrue(!generator.isLandmarkPickedForChunk(TFLandmark.FINAL_CASTLE, plateau,
                100_000, -100_000, level.getSeed()), "Castle generation outside the chosen chunk must be rejected");

        var castle = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(TFStructures.FINAL_CASTLE);
        var chunk = level.getChunkSource().getChunk(region.castleChunk().x, region.castleChunk().z,
                ChunkStatus.STRUCTURE_STARTS, true);
        StructureStart start = chunk.getStartForStructure(castle.value());
        helper.assertTrue(start != null && start.isValid() && !start.getPieces().isEmpty(),
                "The actual fresh chunk must contain a valid castle structure with pieces");
        var bounds = start.getBoundingBox();
        for (int x : new int[]{bounds.minX(), bounds.maxX()}) for (int z : new int[]{bounds.minZ(), bounds.maxZ()}) {
            helper.assertTrue(Math.hypot(x, z) < 5000, "The castle structure bounds must remain within radius 5000");
        }
        var location = generator.findNearestMapStructure(level, HolderSet.direct(castle),
                new BlockPos(12000, 80, -12000), 100, false);
        helper.assertTrue(location != null && location.getFirst().equals(region.castleLocation()),
                "Locating from far away must return the same unique castle");
        helper.assertTrue(LegacyLandmarkPlacements.pickLandmarkForChunk(
                region.castleChunk().x, region.castleChunk().z, level) == TFLandmark.FINAL_CASTLE,
                "The magic map must still identify the actual unique castle");
        helper.succeed();
    }
}
