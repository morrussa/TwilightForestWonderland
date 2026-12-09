package dev.twilightwonderland;

import com.mojang.serialization.JsonOps;
import dev.twilightwonderland.worldgen.LakeLighthouseStructure;
import dev.twilightwonderland.worldgen.LakeOfTearsRegion;
import dev.twilightwonderland.worldgen.UniqueFinalRegion;
import dev.twilightwonderland.worldgen.WonderlandChunkGenerator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import twilightforest.init.TFBiomes;
import twilightforest.world.components.biomesources.TFBiomeProvider;
import twilightforest.world.components.chunkgenerators.ChunkGeneratorTwilight;
import twilightforest.world.components.layer.vanillalegacy.Area;
import twilightforest.world.registration.TFGenerationSettings;

import java.util.Arrays;
import java.util.HashSet;
import java.util.stream.Collectors;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LakeOfTearsGameTests {
    private static final String SIGN = "这里有小美人鱼，但是我暂时没做她的建模，也没有设计具体的剧情或者战斗或者任何有关的东西";

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void worldSeedDistinguishesSitesAndShorelines(GameTestHelper helper) {
        // Four synthetic, separated natural lakes (in quart coordinates). Do not change TF's
        // global seed in a running test server; vary the selector's explicit world seed instead.
        Area natural = (x, z) -> Math.abs(Math.abs(x) - 384) <= 24 && Math.abs(Math.abs(z) - 384) <= 24
                ? TFBiomes.LAKE : TFBiomes.FOREST;
        var finalRegion = new UniqueFinalRegion(0, 0, new ChunkPos(0, 0));
        var basins = new HashSet<Integer>();
        var shorelines = new HashSet<Double>();
        for (long seed = 0; seed < 8; seed++) {
            var lake = LakeOfTearsRegion.select(seed, natural, finalRegion);
            helper.assertTrue(lake.equals(LakeOfTearsRegion.select(seed, natural, finalRegion)),
                    "The same overworld seed must give the same center and shoreline");
            helper.assertTrue(natural.getBiome(QuartPos.fromBlock(lake.centerX()), QuartPos.fromBlock(lake.centerZ())).equals(TFBiomes.LAKE),
                    "The center must be selected from a natural lake");
            basins.add((lake.centerX() < 0 ? 1 : 0) + (lake.centerZ() < 0 ? 2 : 0));
            shorelines.add(lake.shorePhase());
        }
        helper.assertTrue(basins.size() > 1 && shorelines.size() == 8,
                "Changing the overworld seed must vary the chosen basin and shore");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void lakeLayoutIsUniqueAndRetainsTwilightTerrainWarp(GameTestHelper helper) {
        ServerLevel level = wonderland(helper);
        var generator = WonderlandChunkGenerator.in(level);
        helper.assertTrue(generator != null, "The Wonderland root must use its own generator");
        var lake = generator.lakeOfTears();
        var source = (TFBiomeProvider) generator.getBiomeSource();
        var naturalColumn = source.getTerrainColumn(TFBiomes.LAKE).orElseThrow();
        var customColumn = source.getTerrainColumn(LakeOfTearsRegion.BIOME).orElseThrow();
        helper.assertTrue(customColumn.depth() == -1.97F && customColumn.scale() == 0F
                        && customColumn.depth() == naturalColumn.depth() && customColumn.scale() == naturalColumn.scale(),
                "The distinct biome must use the original lake terrain parameters");
        helper.assertTrue(lake.centerX() == 16 * lake.centerChunk().x + 8 && lake.centerZ() == 16 * lake.centerChunk().z + 8,
                "The lighthouse center must be the block center of the selected chunk");
        var finalRegion = generator.finalRegion();
        helper.assertTrue(Math.hypot(lake.centerX() - finalRegion.centerX(), lake.centerZ() - finalRegion.centerZ())
                        > UniqueFinalRegion.REGION_ENVELOPE + LakeOfTearsRegion.MAX_RADIUS,
                "The lake must leave room for the full final region");

        var sampler = level.getChunkSource().randomState().sampler();
        int wet = 0, dry = 0;
        for (int dx = -256; dx <= 256; dx += 8) for (int dz = -256; dz <= 256; dz += 8) {
            int x = lake.centerX() + dx, z = lake.centerZ() + dz;
            var biome = source.getNoiseBiome(QuartPos.fromBlock(x), 0, QuartPos.fromBlock(z), sampler);
            boolean painted = biome.is(LakeOfTearsRegion.BIOME);
            if (painted) wet++; else dry++;
            helper.assertTrue(painted == lake.contains(x, z), "Only the single continuous shoreline mask should be painted");
        }
        helper.assertTrue(wet > 1700 && dry > 1000, "The footprint must have both an expansive lake and an outside shore");
        var outside = lake.centerAt(0).offset(4096, 0, 4096);
        helper.assertTrue(!source.getNoiseBiome(QuartPos.fromBlock(outside.getX()), 0,
                        QuartPos.fromBlock(outside.getZ()), sampler).is(LakeOfTearsRegion.BIOME),
                "The lake must not repeat elsewhere");

        var ops = RegistryOps.create(JsonOps.INSTANCE, level.registryAccess());
        var encoded = ChunkGenerator.CODEC.encodeStart(ops, generator).getOrThrow(false, helper::fail);
        var decoded = ChunkGenerator.CODEC.parse(ops, encoded).getOrThrow(false, helper::fail);
        helper.assertTrue(decoded instanceof WonderlandChunkGenerator copy && lake.equals(copy.lakeOfTears()),
                "An independent copy of the same generator must select the same lake and shoreline");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void lighthouseLocatesAndAppearsInFullChunks(GameTestHelper helper) {
        ServerLevel level = wonderland(helper);
        var generator = WonderlandChunkGenerator.in(level);
        helper.assertTrue(generator != null, "The Wonderland root must use its own generator");
        var lake = generator.lakeOfTears();
        var lighthouse = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(LakeLighthouseStructure.KEY);
        BlockPos center = lake.centerAt(generator.getSeaLevel());
        // The same generator path used by /locate; ask before requesting any FULL chunks.
        var located = generator.findNearestMapStructure(level, HolderSet.direct(lighthouse), new BlockPos(12000, 80, -12000), 100, false);
        helper.assertTrue(located != null && located.getFirst().equals(center) && located.getSecond().is(LakeLighthouseStructure.KEY),
                "Locating from far away must return the real start at the lake's center");
        LevelChunk centerChunk = fullChunk(helper, level, center);
        var start = centerChunk.getStartForStructure(lighthouse.value());
        helper.assertTrue(start != null && start.isValid() && start.getChunkPos().equals(lake.centerChunk()),
                "The center FULL chunk must contain a persisted structure start");
        var serialization = StructurePieceSerializationContext.fromLevel(level);
        StructureStart loaded = StructureStart.loadStaticStart(serialization, start.createTag(serialization, lake.centerChunk()), level.getSeed());
        helper.assertTrue(loaded != null && loaded.isValid() && loaded.getBoundingBox().isInside(center.above(25)),
                "The registered piece must survive start serialization");

        BlockPos origin = center.offset(-15, -2, -15);
        helper.assertTrue(centerChunk.getBlockState(origin.offset(15, 27, 15)).is(Blocks.SEA_LANTERN),
                "The template's lantern core must be present at its authored offset");
        BlockPos pier = origin.offset(0, 2, 15);
        LevelChunk pierChunk = fullChunk(helper, level, pier);
        helper.assertTrue(pierChunk.getBlockState(pier).is(Blocks.POLISHED_ANDESITE),
                "A template block in a neighboring FULL chunk must be placed from the same start");
        var skirt = centerChunk.getBlockState(center.below(3));
        helper.assertTrue(skirt.is(Blocks.TUFF) || skirt.is(Blocks.COBBLED_DEEPSLATE),
                "The real lighthouse must have masonry below the template");
        helper.assertTrue((frontText(helper, centerChunk, origin.offset(14, 5, 12))
                        + frontText(helper, centerChunk, origin.offset(15, 5, 12))).equals(SIGN),
                "The original Chinese notice must be in the generated sign block entities");
        assertContinuousWater(helper, level, center);

        for (ChunkPos chunk : ChunkPos.rangeClosed(lake.centerChunk(), 1).toList()) {
            if (chunk.equals(lake.centerChunk())) continue;
            var nearby = level.getChunkSource().getChunk(chunk.x, chunk.z, ChunkStatus.STRUCTURE_STARTS, true)
                    .getStartForStructure(lighthouse.value());
            helper.assertTrue(nearby == null || !nearby.isValid(), "Adjacent chunks must not repeat the lighthouse start");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void nativeTwilightKeepsTheOriginalLakeAndNoLighthouse(GameTestHelper helper) {
        ServerLevel level = wonderland(helper);
        var generator = WonderlandChunkGenerator.in(level);
        helper.assertTrue(generator != null, "The Wonderland root must use its own generator");
        ServerLevel nativeLevel = level.getServer().getLevel(TFGenerationSettings.DIMENSION_KEY);
        helper.assertTrue(nativeLevel != null, "The original Twilight Forest level must still exist");
        var nativeGenerator = nativeLevel.getChunkSource().getGenerator();
        helper.assertTrue(nativeGenerator.getClass() == ChunkGeneratorTwilight.class,
                "Native Twilight Forest must keep its original generator");
        var nativeSource = nativeGenerator.getBiomeSource();
        helper.assertTrue(nativeSource.possibleBiomes().stream().noneMatch(biome -> biome.is(LakeOfTearsRegion.BIOME)),
                "The original TF biome source must not advertise the Wonderland lake");
        var lake = generator.lakeOfTears();
        var nativeSampler = nativeLevel.getChunkSource().randomState().sampler();
        helper.assertTrue(nativeSource.getNoiseBiome(QuartPos.fromBlock(lake.centerX()), 0,
                        QuartPos.fromBlock(lake.centerZ()), nativeSampler).is(TFBiomes.LAKE),
                "The Wonderland basin should be anchored at a natural TF lake");
        var lighthouse = nativeLevel.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(LakeLighthouseStructure.KEY);
        ChunkPos chunk = lake.centerChunk();
        var nativeStart = nativeLevel.getChunkSource().getChunk(chunk.x, chunk.z, ChunkStatus.STRUCTURE_STARTS, true)
                .getStartForStructure(lighthouse.value());
        helper.assertTrue((nativeStart == null || !nativeStart.isValid()) && nativeGenerator.findNearestMapStructure(nativeLevel,
                        HolderSet.direct(lighthouse), lake.centerAt(0), 100, false) == null,
                "The original dimension must neither generate nor locate a lighthouse");
        helper.succeed();
    }

    private static ServerLevel wonderland(GameTestHelper helper) {
        ServerLevel level = helper.getLevel().getServer().getLevel(WonderlandLevels.KEY);
        helper.assertTrue(level != null, "The separate Wonderland level must exist");
        return level;
    }

    private static LevelChunk fullChunk(GameTestHelper helper, ServerLevel level, BlockPos pos) {
        ChunkPos chunk = new ChunkPos(pos);
        var result = level.getChunkSource().getChunk(chunk.x, chunk.z, ChunkStatus.FULL, true);
        helper.assertTrue(result instanceof LevelChunk, "Expected a real FULL chunk at " + chunk);
        return (LevelChunk) result;
    }

    private static void assertContinuousWater(GameTestHelper helper, ServerLevel level, BlockPos center) {
        // A 321-block path through fully decorated chunks, offset from the lighthouse and docks.
        int fromX = center.getX() - 160, toX = center.getX() + 160;
        int y = center.getY() - 1, z = center.getZ() + 24;
        for (int cx = fromX >> 4; cx <= toX >> 4; cx++) {
            int first = Math.max(fromX, cx << 4), last = Math.min(toX, (cx << 4) + 15);
            LevelChunk chunk = fullChunk(helper, level, new BlockPos(first, y, z));
            for (int x = first; x <= last; x++) {
                BlockPos pos = new BlockPos(x, y, z);
                helper.assertTrue(chunk.getFluidState(pos).is(FluidTags.WATER), "Expected connected lake water at " + pos);
            }
        }
    }

    private static String frontText(GameTestHelper helper, LevelChunk chunk, BlockPos pos) {
        var entity = chunk.getBlockEntity(pos);
        helper.assertTrue(entity instanceof SignBlockEntity, "Expected a template sign block entity at " + pos);
        var sign = (SignBlockEntity) entity;
        return Arrays.stream(sign.getFrontText().getMessages(false)).map(Component::getString).collect(Collectors.joining());
    }
}
