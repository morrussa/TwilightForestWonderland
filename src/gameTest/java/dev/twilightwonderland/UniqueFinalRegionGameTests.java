package dev.twilightwonderland;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.JsonOps;
import dev.twilightwonderland.worldgen.UniqueFinalRegion;
import dev.twilightwonderland.worldgen.WonderlandChunkGenerator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.Structure;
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
import twilightforest.world.components.layer.CompanionBiomesLayer;
import twilightforest.world.components.layer.KeyBiomesLayer;
import twilightforest.world.components.layer.vanillalegacy.context.LazyAreaContext;
import twilightforest.world.registration.TFGenerationSettings;

import java.util.ArrayList;
import java.util.List;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class UniqueFinalRegionGameTests {
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void layoutIsDeterministicAndInsideFiveThousandBlocks(GameTestHelper helper) {
        long seed = TFDimensionSettings.seed;
        KeyBiomesLayer keys = new KeyBiomesLayer(List.of(TFBiomes.GLACIER, TFBiomes.FIRE_SWAMP,
                TFBiomes.DARK_FOREST_CENTER, TFBiomes.FINAL_PLATEAU));
        var keyArea = keys.run(new LazyAreaContext(25, 1000),
                new LazyAreaContext(25, 1).createResult((x, z) -> TFBiomes.FOREST));
        var natural = new CompanionBiomesLayer(List.of(Pair.of(TFBiomes.FINAL_PLATEAU, TFBiomes.HIGHLANDS)))
                .run(new LazyAreaContext(25, 1000), keyArea);
        UniqueFinalRegion region = UniqueFinalRegion.select(seed, natural);
        helper.assertTrue(region.equals(UniqueFinalRegion.select(seed, natural)), "The seed and layer must produce stable coordinates");
        double distance = Math.hypot(region.centerX(), region.centerZ());
        helper.assertTrue(distance + UniqueFinalRegion.REGION_ENVELOPE < 5000, "The entire final biome group must be within radius 5000");
        helper.assertTrue(LegacyLandmarkPlacements.chunkHasLandmarkCenter(region.castleChunk()),
                "The castle must align with the upstream landmark grid");

        int cores = 0;
        for (int x = -16; x <= 16; x++) for (int z = -16; z <= 16; z++) {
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
    public static void realGeneratorHasOneValidCastleAndMatchingTerrain(GameTestHelper helper) {
        ServerLevel level = helper.getLevel().getServer().getLevel(WonderlandLevels.KEY);
        helper.assertTrue(level != null, "The separate Wonderland root must exist");
        WonderlandChunkGenerator generator = WonderlandChunkGenerator.in(level);
        helper.assertTrue(generator != null, "The Wonderland root must use its own generator");
        TFBiomeProvider biomes = (TFBiomeProvider) generator.getBiomeSource();
        UniqueFinalRegion region = generator.finalRegion();
        var sampler = level.getChunkSource().randomState().sampler();
        int quartX = region.centerX() >> 2, quartZ = region.centerZ() >> 2;
        helper.assertTrue(biomes.getNoiseBiome(quartX, 32, quartZ, sampler).is(TFBiomes.FINAL_PLATEAU),
                "Real biome queries must use the unique plateau at " + region);
        helper.assertTrue(biomes.getBiomeDepth(quartX, quartZ) > 10,
                "Terrain depth must match the plateau instead of the replaced underlying biome");
        boolean thorns = false, highlands = false;
        for (int x = -256; x <= 256; x += 4) for (int z = -256; z <= 256; z += 4) {
            var biome = biomes.getNoiseBiome(quartX + x, 32, quartZ + z, sampler);
            thorns |= biome.is(TFBiomes.THORNLANDS);
            highlands |= biome.is(TFBiomes.HIGHLANDS);
        }
        helper.assertTrue(thorns && highlands, "Thornlands and highlands must survive the final zoom and river stages");

        int accepted = 0;
        var plateau = level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(TFBiomes.FINAL_PLATEAU);
        for (int x = -320; x <= 320; x++) for (int z = -320; z <= 320; z++) {
            if (generator.isLandmarkPickedForChunk(TFLandmark.FINAL_CASTLE, plateau, x, z, level.getSeed())) accepted++;
        }
        helper.assertTrue(accepted == 1, "Exactly one castle start must be accepted within the 5000-block search area");
        helper.assertTrue(!generator.isLandmarkPickedForChunk(TFLandmark.FINAL_CASTLE, plateau,
                100_000, -100_000, level.getSeed()), "Castle generation outside the chosen chunk must be rejected");

        var castle = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(TFStructures.FINAL_CASTLE);
        StructureStart start = castleStart(level, castle, region.castleChunk());
        helper.assertTrue(start != null && start.isValid() && !start.getPieces().isEmpty(),
                "The actual fresh chunk must contain a valid castle structure with pieces");
        var bounds = start.getBoundingBox();
        for (int x : new int[]{bounds.minX(), bounds.maxX()}) for (int z : new int[]{bounds.minZ(), bounds.maxZ()}) {
            helper.assertTrue(Math.hypot(x, z) < 5000, "The castle structure bounds must remain within radius 5000");
        }
        var location = generator.findNearestMapStructure(level, HolderSet.direct(castle),
                new BlockPos(12000, 80, -12000), 100, false);
        helper.assertTrue(location != null && new ChunkPos(location.getFirst()).equals(region.castleChunk()),
                "Locating from far away must return the actual unique castle chunk");
        helper.assertTrue(LegacyLandmarkPlacements.pickLandmarkForChunk(
                region.castleChunk().x, region.castleChunk().z, level) == TFLandmark.FINAL_CASTLE,
                "The magic map must still identify the actual unique castle");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void nativeTwilightKeepsMultipleCastlesInTheSameSave(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        ServerLevel nativeLevel = server.getLevel(TFGenerationSettings.DIMENSION_KEY);
        ServerLevel wonderland = server.getLevel(WonderlandLevels.KEY);
        helper.assertTrue(nativeLevel != null && wonderland != null && nativeLevel != wonderland,
                "The fresh save must contain both independent roots");
        var nativeGenerator = nativeLevel.getChunkSource().getGenerator();
        var wonderlandGenerator = WonderlandChunkGenerator.in(wonderland);
        helper.assertTrue(nativeGenerator.getClass() == ChunkGeneratorTwilight.class && wonderlandGenerator != null,
                "Only the Wonderland root may use the custom generator");

        var region = wonderlandGenerator.finalRegion();
        var sampler = nativeLevel.getChunkSource().randomState().sampler();
        List<ChunkPos> nativeCastles = new ArrayList<>();
        for (int x = -10; x <= 10 && nativeCastles.size() < 2; x++) {
            for (int z = -10; z <= 10 && nativeCastles.size() < 2; z++) {
                var chunk = new ChunkPos(LegacyLandmarkPlacements.getNearestCenterXZ(x * 16, z * 16));
                if (chunk.equals(region.castleChunk())) continue;
                var biome = nativeGenerator.getBiomeSource().getNoiseBiome(chunk.x << 2, 256, chunk.z << 2, sampler);
                if (((ChunkGeneratorTwilight) nativeGenerator).isLandmarkPickedForChunk(
                        TFLandmark.FINAL_CASTLE, biome, chunk.x, chunk.z, nativeLevel.getSeed())) {
                    nativeCastles.add(chunk);
                }
            }
        }
        helper.assertTrue(nativeCastles.size() == 2, "Native Twilight Forest must retain repeated final plateaus and castles");
        var castle = nativeLevel.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(TFStructures.FINAL_CASTLE);
        for (ChunkPos chunk : nativeCastles) {
            var nativeStart = castleStart(nativeLevel, castle, chunk);
            helper.assertTrue(nativeStart != null && nativeStart.isValid(), "Native TF lost a valid castle at " + chunk);
            helper.assertTrue(LegacyLandmarkPlacements.pickLandmarkForChunk(chunk.x, chunk.z, nativeLevel) == TFLandmark.FINAL_CASTLE,
                    "Native magic maps must still see each castle");
            var located = nativeGenerator.findNearestMapStructure(nativeLevel, HolderSet.direct(castle),
                    chunk.getWorldPosition(), 100, false);
            helper.assertTrue(located != null && new ChunkPos(located.getFirst()).equals(chunk),
                    "Native locate must still return the nearby castle at " + chunk);
            var rejected = castleStart(wonderland, castle, chunk);
            helper.assertTrue(rejected == null || !rejected.isValid(), "Wonderland must not inherit the native castle at " + chunk);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void forkGeneratorCodecKeepsLayoutWithoutSharingTheBiomeSource(GameTestHelper helper) {
        ServerLevel level = helper.getLevel().getServer().getLevel(WonderlandLevels.KEY);
        helper.assertTrue(level != null, "The Wonderland root must exist before cloning its generator");
        var root = WonderlandChunkGenerator.in(level);
        helper.assertTrue(root != null, "The Wonderland root must use its own generator");
        // ForkLevel uses this same registry-aware generator encode/decode.
        var ops = RegistryOps.create(JsonOps.INSTANCE, level.registryAccess());
        var encoded = ChunkGenerator.CODEC.encodeStart(ops, root).getOrThrow(false, helper::fail);
        var decoded = ChunkGenerator.CODEC.parse(ops, encoded).getOrThrow(false, helper::fail);
        helper.assertTrue(decoded instanceof WonderlandChunkGenerator && root != decoded,
                "A fork must retain the custom generator type without reusing the root instance");
        var fork = (WonderlandChunkGenerator) decoded;
        helper.assertTrue(root.getBiomeSource() != fork.getBiomeSource(), "A fork must own its biome source");
        var region = root.finalRegion();
        helper.assertTrue(region.equals(fork.finalRegion()), "A new fork must choose the same final region as the root");
        var sampler = level.getChunkSource().randomState().sampler();
        for (int x = -96; x <= 96; x += 16) for (int z = -96; z <= 96; z += 16) {
            int quartX = (region.centerX() >> 2) + x, quartZ = (region.centerZ() >> 2) + z;
            helper.assertTrue(root.getBiomeSource().getNoiseBiome(quartX, 32, quartZ, sampler)
                            .equals(fork.getBiomeSource().getNoiseBiome(quartX, 32, quartZ, sampler)),
                    "Fresh fork and root biome columns must agree regardless of sample order");
        }
        helper.succeed();
    }

    private static StructureStart castleStart(ServerLevel level, Holder<Structure> castle, ChunkPos chunk) {
        return level.getChunkSource().getChunk(chunk.x, chunk.z, ChunkStatus.STRUCTURE_STARTS, true)
                .getStartForStructure(castle.value());
    }
}
