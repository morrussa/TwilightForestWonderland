package dev.twilightwonderland;

import com.mojang.serialization.JsonOps;
import dev.twilightwonderland.lake.WonderlandLakeContent;
import dev.twilightwonderland.worldgen.LakeLighthouseStructure;
import dev.twilightwonderland.worldgen.LakeOfTearsRegion;
import dev.twilightwonderland.worldgen.SunkenLakePoiStructure;
import dev.twilightwonderland.worldgen.SunkenSanctumStructure;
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
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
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
        var styles = EnumSet.noneOf(LakeLighthouseStructure.Style.class);
        for (long seed = 0; seed < 24; seed++) {
            List<LakeOfTearsRegion> lakes = LakeOfTearsRegion.selectAll(seed, natural, finalRegion);
            helper.assertTrue(lakes.equals(LakeOfTearsRegion.selectAll(seed, natural, finalRegion)),
                    "The same overworld seed must give the exact same multi-lake layout");
            helper.assertTrue(lakes.size() == 4, "All 4 synthetic lakes should be discovered");

            long withLighthouse = lakes.stream().filter(LakeOfTearsRegion::hasLighthouse).count();
            helper.assertTrue(withLighthouse >= 1 && withLighthouse < lakes.size(),
                    "Not all Lakes of Tears may have a lighthouse, and at least one must have one");
            for (LakeOfTearsRegion lake : lakes) {
                helper.assertTrue(natural.getBiome(QuartPos.fromBlock(lake.centerX()), QuartPos.fromBlock(lake.centerZ())).equals(TFBiomes.LAKE),
                        "Every center must be selected from a natural lake");
                if (lake.hasLighthouse()) {
                    helper.assertTrue(lake.lighthouseStyle() != null, "Lighthouse lake must carry a concrete style");
                    styles.add(lake.lighthouseStyle());
                } else {
                    helper.assertTrue(lake.lighthouseStyle() == null, "Empty lake must carry no lighthouse style");
                }
            }
            LakeOfTearsRegion primary = LakeOfTearsRegion.primaryLighthouseLake(lakes);
            basins.add((primary.centerX() < 0 ? 1 : 0) + (primary.centerZ() < 0 ? 2 : 0));
            shorelines.add(primary.shorePhase());
        }
        helper.assertTrue(basins.size() > 1 && shorelines.size() == 24,
                "Changing the overworld seed must vary the chosen primary basin and shore");
        helper.assertTrue(styles.size() == LakeLighthouseStructure.Style.values().length,
                "All three lighthouse styles must appear probabilistically across seeds");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void lakeLayoutHasMultipleBasinsAndRetainsTwilightTerrainWarp(GameTestHelper helper) {
        ServerLevel level = wonderland(helper);
        var generator = WonderlandChunkGenerator.in(level);
        helper.assertTrue(generator != null, "The Wonderland root must use its own generator");
        List<LakeOfTearsRegion> lakes = generator.lakesOfTears();
        helper.assertTrue(lakes.size() >= 2, "Wonderland should generate multiple Lakes of Tears, found " + lakes.size());

        long withLighthouse = lakes.stream().filter(LakeOfTearsRegion::hasLighthouse).count();
        long withoutLighthouse = lakes.size() - withLighthouse;
        helper.assertTrue(withLighthouse >= 1, "At least one Lake of Tears must host a lighthouse");
        helper.assertTrue(withoutLighthouse >= 1, "Not all Lakes of Tears may host a lighthouse");

        var lake = generator.lakeOfTears();
        helper.assertTrue(lake.hasLighthouse(), "Primary Lake of Tears should host a lighthouse");
        var source = (TFBiomeProvider) generator.getBiomeSource();
        var naturalColumn = source.getTerrainColumn(TFBiomes.LAKE).orElseThrow();
        var customColumn = source.getTerrainColumn(LakeOfTearsRegion.BIOME).orElseThrow();
        helper.assertTrue(customColumn.depth() == -1.97F && customColumn.scale() == 0F
                        && customColumn.depth() == naturalColumn.depth() && customColumn.scale() == naturalColumn.scale(),
                "The distinct biome must use the original lake terrain parameters");

        var finalRegion = generator.finalRegion();
        for (int i = 0; i < lakes.size(); i++) {
            LakeOfTearsRegion entry = lakes.get(i);
            helper.assertTrue(entry.centerX() == 16 * entry.centerChunk().x + 8 && entry.centerZ() == 16 * entry.centerChunk().z + 8,
                    "Each lake center must be the block center of its selected chunk");
            helper.assertTrue(Math.hypot(entry.centerX() - finalRegion.centerX(), entry.centerZ() - finalRegion.centerZ())
                            > UniqueFinalRegion.REGION_ENVELOPE + LakeOfTearsRegion.MAX_RADIUS,
                    "Every Lake of Tears must leave room for the full final region");
            for (int j = i + 1; j < lakes.size(); j++) {
                LakeOfTearsRegion other = lakes.get(j);
                helper.assertTrue(Math.hypot(entry.centerX() - other.centerX(), entry.centerZ() - other.centerZ())
                                >= LakeOfTearsRegion.MIN_LAKE_SEPARATION,
                        "Distinct Lakes of Tears must remain well separated");
            }
        }

        var sampler = level.getChunkSource().randomState().sampler();
        int wet = 0, dry = 0;
        for (int dx = -368; dx <= 368; dx += 8) for (int dz = -368; dz <= 368; dz += 8) {
            int x = lake.centerX() + dx, z = lake.centerZ() + dz;
            var biome = source.getNoiseBiome(QuartPos.fromBlock(x), 0, QuartPos.fromBlock(z), sampler);
            boolean painted = biome.is(LakeOfTearsRegion.BIOME);
            if (painted) wet++; else dry++;
            helper.assertTrue(painted == lake.contains(x, z), "Only the continuous shoreline mask should be painted around a lake");
        }
        helper.assertTrue(wet > 3200 && dry > 1800, "The expanded footprint must have both an expansive lake and an outside shore");

        // Verify an empty (no-lighthouse) Lake of Tears is also painted with the Lake of Tears biome and has NO lighthouse.
        LakeOfTearsRegion emptyLake = lakes.stream().filter(l -> !l.hasLighthouse()).findFirst().orElseThrow();
        helper.assertTrue(source.getNoiseBiome(QuartPos.fromBlock(emptyLake.centerX()), 0,
                        QuartPos.fromBlock(emptyLake.centerZ()), sampler).is(LakeOfTearsRegion.BIOME),
                "A lighthouse-free Lake of Tears must still be painted with the lake_of_tears biome");

        var ops = RegistryOps.create(JsonOps.INSTANCE, level.registryAccess());
        var encoded = ChunkGenerator.CODEC.encodeStart(ops, generator).getOrThrow(false, helper::fail);
        var decoded = ChunkGenerator.CODEC.parse(ops, encoded).getOrThrow(false, helper::fail);
        helper.assertTrue(decoded instanceof WonderlandChunkGenerator copy && lakes.equals(copy.lakesOfTears()),
                "An independent copy of the same generator must select the exact same lakes and lighthouse layout");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 1600)
    public static void lighthouseLocatesAndAppearsWhileEmptyLakesStayClear(GameTestHelper helper) {
        ServerLevel level = wonderland(helper);
        var generator = WonderlandChunkGenerator.in(level);
        helper.assertTrue(generator != null, "The Wonderland root must use its own generator");
        var lake = generator.lakeOfTears();
        var lighthouse = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(LakeLighthouseStructure.KEY);
        BlockPos center = lake.centerAt(generator.getSeaLevel());

        // 1. Verify an empty Lake of Tears generates NO lighthouse at its center and remains open water.
        LakeOfTearsRegion emptyLake = generator.lakesOfTears().stream()
                .filter(l -> !l.hasLighthouse()).findFirst().orElseThrow();
        BlockPos emptyCenter = emptyLake.centerAt(generator.getSeaLevel());
        LevelChunk emptyCenterChunk = fullChunk(helper, level, emptyCenter);
        var emptyStart = emptyCenterChunk.getStartForStructure(lighthouse.value());
        helper.assertTrue(emptyStart == null || !emptyStart.isValid(),
                "A lighthouse-free Lake of Tears must never generate a lighthouse structure start");
        helper.assertTrue(emptyCenterChunk.getFluidState(emptyCenter.below()).is(FluidTags.WATER)
                        && emptyCenterChunk.getBlockState(emptyCenter).isAir(),
                "The center of a lighthouse-free Lake of Tears must stay open water");

        // 2. Verify /locate from the empty lake skips it and locates a real lighthouse lake!
        var locatedFromEmpty = generator.findNearestMapStructure(level, HolderSet.direct(lighthouse), emptyCenter, 200, false);
        helper.assertTrue(locatedFromEmpty != null
                        && locatedFromEmpty.getSecond().is(LakeLighthouseStructure.KEY)
                        && !locatedFromEmpty.getFirst().equals(emptyCenter),
                "Locating from an empty Lake of Tears must skip it and return a real lighthouse lake");

        // 3. Verify /locate near the primary lighthouse lake returns its exact center.
        var located = generator.findNearestMapStructure(level, HolderSet.direct(lighthouse), center, 100, false);
        helper.assertTrue(located != null && located.getFirst().equals(center) && located.getSecond().is(LakeLighthouseStructure.KEY),
                "Locating near the primary lighthouse lake must return its real start at the lake's center");

        LevelChunk centerChunk = fullChunk(helper, level, center);
        var start = centerChunk.getStartForStructure(lighthouse.value());
        helper.assertTrue(start != null && start.isValid() && start.getChunkPos().equals(lake.centerChunk()),
                "The center FULL chunk must contain a persisted structure start");
        var serialization = StructurePieceSerializationContext.fromLevel(level);
        StructureStart loaded = StructureStart.loadStaticStart(serialization, start.createTag(serialization, lake.centerChunk()), level.getSeed());
        helper.assertTrue(loaded != null && loaded.isValid() && loaded.getBoundingBox().isInside(center.above(40)),
                "The registered piece must survive start serialization");
        helper.assertTrue(loaded.getPieces().get(0) instanceof LakeLighthouseStructure.LighthousePiece loadedPiece
                        && loadedPiece.style() == lake.lighthouseStyle()
                        && loadedPiece.rotation() == lake.lighthouseRotation(),
                "Serialized LighthousePiece must preserve style and rotation");

        var piece = (LakeLighthouseStructure.LighthousePiece) start.getPieces().get(0);
        BlockPos beaconPos = piece.worldPos(LakeLighthouseStructure.BEACON_CORE_OFFSET);
        helper.assertTrue(centerChunk.getBlockState(beaconPos).is(Blocks.SEA_LANTERN),
                "The template's blazing Fresnel beacon core must be present at " + beaconPos);

        // Verify neighboring chunk placement (south harbor pier extends outside center chunk)
        BlockPos pierPos = piece.worldPos(LakeLighthouseStructure.SOUTH_PIER_DECK_OFFSET);
        LevelChunk pierChunk = fullChunk(helper, level, pierPos);
        helper.assertTrue(!pierChunk.getBlockState(pierPos).isAir(),
                "A template pier block in a neighboring FULL chunk must be placed from the same start at " + pierPos);

        // Verify underwater foundation masonry below the template's lowest layer (originY - 1 = center.below(4))
        var skirt = centerChunk.getBlockState(center.below(4));
        helper.assertTrue(skirt.is(Blocks.TUFF) || skirt.is(Blocks.COBBLED_DEEPSLATE) || skirt.is(Blocks.MOSSY_COBBLESTONE),
                "The real lighthouse must have underwater reef masonry below the template");

        // Verify the preserved original Chinese mermaid notice in the ground sanctum sign block entities
        BlockPos leftSign = piece.worldPos(LakeLighthouseStructure.SIGN_LEFT_OFFSET);
        BlockPos rightSign = piece.worldPos(LakeLighthouseStructure.SIGN_RIGHT_OFFSET);
        LevelChunk leftChunk = fullChunk(helper, level, leftSign);
        LevelChunk rightChunk = fullChunk(helper, level, rightSign);
        helper.assertTrue((frontText(helper, leftChunk, leftSign)
                        + frontText(helper, rightChunk, rightSign)).equals(SIGN),
                "The original Chinese notice must be preserved in the redesigned lighthouse sign block entities");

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

    @GameTest(template = "empty", timeoutTicks = 1600)
    public static void abyssalChasmDepthHollowCryptAndSunkenSanctumGenerate(GameTestHelper helper) {
        ServerLevel level = wonderland(helper);
        var generator = WonderlandChunkGenerator.in(level);
        helper.assertTrue(generator != null, "The Wonderland root must use its own generator");
        int sea = generator.getSeaLevel();

        // 1. Verify lighthouse lake hosts a hollowed underwater crypt with air-bell pocket & Tear Vent
        LakeOfTearsRegion lighthouseLake = generator.lakeOfTears();
        BlockPos lhCenter = lighthouseLake.centerAt(sea);
        LevelChunk lhChunk = fullChunk(helper, level, lhCenter);
        // originY = sea - 3, so depth 2 = sea - 5 (air-bell dome pocket with hanging bell lantern), depth 10 = sea - 13 (drain grate)
        helper.assertTrue(lhChunk.getBlockState(lhCenter.below(5)).is(WonderlandLakeContent.ABYSSAL_BELL_LANTERN.get()),
                "Hollowed lighthouse crypt air-bell dome must hang an Abyssal Bell Lantern at " + lhCenter.below(5));
        helper.assertTrue(lhChunk.getBlockState(lhCenter.below(6)).isAir(),
                "Hollowed lighthouse crypt ceiling must trap a dry air-bell pocket");
        helper.assertTrue(lhChunk.getBlockState(lhCenter.below(13)).is(WonderlandLakeContent.WARD_DRAIN_GRATE.get()),
                "Hollowed lighthouse crypt mid floor must have a Ward-115 Drain Grate");
        helper.assertTrue(lhChunk.getBlockState(lhCenter.below(19)).is(WonderlandLakeContent.TEAR_VENT.get()),
                "Hollowed lighthouse crypt vault floor must host a central Abyssal Tear Vent");

        // 2. Verify deep Abyssal Chasm bathymetry outside the lighthouse spire (dist = 80 blocks -> depth >= 18)
        BlockPos deepSample = new BlockPos(lhCenter.getX() + 80, sea - 18, lhCenter.getZ());
        LevelChunk deepChunk = fullChunk(helper, level, deepSample);
        helper.assertTrue(deepChunk.getFluidState(deepSample).is(FluidTags.WATER),
                "Abyssal Chasm core must remain submerged water at depth 18 (" + deepSample + ")");

        // 3. Verify lighthouse-free Lake of Tears hosts the deep Sunken Ward-115 Sanctum beneath open water
        LakeOfTearsRegion emptyLake = generator.lakesOfTears().stream()
                .filter(l -> !l.hasLighthouse()).findFirst().orElseThrow();
        var sanctumHolder = level.registryAccess().registryOrThrow(Registries.STRUCTURE)
                .getHolderOrThrow(SunkenSanctumStructure.KEY);
        var locatedSanctum = generator.findNearestMapStructure(level, HolderSet.direct(sanctumHolder),
                emptyLake.centerAt(sea), 100, false);
        helper.assertTrue(locatedSanctum != null && locatedSanctum.getSecond().is(SunkenSanctumStructure.KEY),
                "Locating sunken_sanctum from a lighthouse-free Lake of Tears must succeed");
        BlockPos sanctumAnchor = locatedSanctum.getFirst();
        LevelChunk sanctumChunk = fullChunk(helper, level, sanctumAnchor);
        helper.assertTrue(sanctumChunk.getBlockState(sanctumAnchor).is(WonderlandLakeContent.WARD_DRAIN_GRATE.get()),
                "Sunken Ward-115 Sanctum altar must place a Ward Drain Grate at " + sanctumAnchor);

        // 4. Verify terrace Sunken Lake POIs generate around the expanded Lake of Tears
        List<SunkenLakePoiStructure.Site> poiSites = SunkenLakePoiStructure.lakeTerraceSites(lighthouseLake, level.getSeed());
        helper.assertTrue(poiSites.size() >= 5, "Expanded Lake of Tears must schedule terrace sunken POIs");
        var poiHolder = level.registryAccess().registryOrThrow(Registries.STRUCTURE)
                .getHolderOrThrow(SunkenLakePoiStructure.KEY);
        var locatedPoi = generator.findNearestMapStructure(level, HolderSet.direct(poiHolder),
                lighthouseLake.centerAt(sea), 200, false);
        helper.assertTrue(locatedPoi != null && locatedPoi.getSecond().is(SunkenLakePoiStructure.KEY),
                "Locating sunken_lake_poi inside Lake of Tears must succeed");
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
        int y = center.getY() - 1, z = center.getZ() + 28;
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
