package dev.twilightwonderland.worldgen;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.decor.TearReedsBlock;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegisterEvent;
import org.jetbrains.annotations.Nullable;
import twilightforest.init.TFBiomes;
import twilightforest.init.TFLandmark;
import twilightforest.init.TFStructures;
import twilightforest.util.LegacyLandmarkPlacements;
import twilightforest.world.components.chunkgenerators.ChunkGeneratorTwilight;
import twilightforest.world.components.structures.placements.BiomeForcedLandmarkPlacement;
import twilightforest.world.registration.biomes.BiomeMaker;

import java.util.ArrayList;
import java.util.Optional;

/** The Wonderland stem reuses Twilight Forest content but owns its generation rules. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class WonderlandChunkGenerator extends ChunkGeneratorTwilight {
    private static final ResourceLocation ID = new ResourceLocation(TwilightWonderland.MOD_ID, "wonderland");
    private static final Codec<WonderlandChunkGenerator> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            NoiseGeneratorSettings.CODEC.fieldOf("noise_settings").forGetter(generator -> generator.noiseSettings),
            WonderlandBiomeProvider.MAP_CODEC.forGetter(generator -> generator.biomes)
    ).apply(instance, WonderlandChunkGenerator::new));

    private static final ThreadLocal<RandomSource> CARVING_RANDOM = new ThreadLocal<>();
    private final Holder<NoiseGeneratorSettings> noiseSettings;
    private final WonderlandBiomeProvider biomes;

    private WonderlandChunkGenerator(Holder<NoiseGeneratorSettings> noiseSettings, WonderlandBiomeProvider biomes) {
        super(new NoiseBasedChunkGenerator(biomes, noiseSettings), noiseSettings, true, Optional.of(19),
                BiomeMaker.BIOME_FEATURES_SETS);
        this.noiseSettings = noiseSettings;
        this.biomes = biomes;
    }

    @SubscribeEvent
    public static void registerCodecs(RegisterEvent event) {
        event.register(Registries.CHUNK_GENERATOR, ID, () -> CODEC);
        event.register(Registries.BIOME_SOURCE, ID, () -> WonderlandBiomeProvider.CODEC);
    }

    @Override
    protected Codec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    @Nullable
    public static WonderlandChunkGenerator in(ServerLevel level) {
        if (WonderlandLevels.isWonderland(level)
                && level.getChunkSource().getGenerator() instanceof WonderlandChunkGenerator generator) {
            return generator;
        }
        return null;
    }

    public UniqueFinalRegion finalRegion() {
        return biomes.finalRegion();
    }

    public LakeOfTearsRegion lakeOfTears() {
        return biomes.lakeOfTears();
    }

    public java.util.List<LakeOfTearsRegion> lakesOfTears() {
        return biomes.lakesOfTears();
    }

    public Optional<LakeOfTearsRegion> lakeByCenterChunk(ChunkPos chunk) {
        for (LakeOfTearsRegion lake : lakesOfTears()) {
            if (lake.centerChunk().equals(chunk)) return Optional.of(lake);
        }
        return Optional.empty();
    }

    private boolean anyLakeReachesChunk(ChunkPos chunk) {
        for (LakeOfTearsRegion lake : lakesOfTears()) {
            if (lake.reachesChunk(chunk)) return true;
        }
        return false;
    }

    @Override
    public boolean isLandmarkPickedForChunk(TFLandmark landmark, Holder<Biome> biome, int chunkX, int chunkZ, long seed) {
        if (landmark == TFLandmark.FINAL_CASTLE) return finalRegion().isCastleChunk(chunkX, chunkZ);
        if (biome.is(LakeOfTearsRegion.BIOME)) return false;
        return super.isLandmarkPickedForChunk(landmark, biome, chunkX, chunkZ, seed);
    }

    @Override
    public void createStructures(RegistryAccess access, ChunkGeneratorStructureState state, StructureManager manager,
                                 ChunkAccess chunk, StructureTemplateManager templates) {
        super.createStructures(access, state, manager, chunk, templates);
        // Wonderland-exclusive structures are placed after TF's structure steps so TF decoration seed indices stay unchanged.
        if (!manager.shouldGenerateStructures()) return;
        LakeOfTearsRegion centerLake = lakeByCenterChunk(chunk.getPos()).orElse(null);
        if (centerLake != null) {
            if (centerLake.hasLighthouse()) {
                tryStartStructure(access, state, manager, chunk, templates, LakeLighthouseStructure.KEY);
            } else {
                tryStartStructure(access, state, manager, chunk, templates, SunkenSanctumStructure.KEY);
            }
        }
        if (PaperBoatJettyStructure.candidateForChunk(this, chunk.getPos(), state.getLevelSeed()) != null) {
            tryStartStructure(access, state, manager, chunk, templates, PaperBoatJettyStructure.KEY);
        }
        if (BrokenSwingMemorialStructure.candidateForChunk(this, chunk.getPos(), state.getLevelSeed()) != null) {
            tryStartStructure(access, state, manager, chunk, templates, BrokenSwingMemorialStructure.KEY);
        }
        if (SunkenLakePoiStructure.candidateForChunk(this, chunk.getPos(), state.getLevelSeed()) != null) {
            tryStartStructure(access, state, manager, chunk, templates, SunkenLakePoiStructure.KEY);
        }
    }

    private void tryStartStructure(RegistryAccess access, ChunkGeneratorStructureState state, StructureManager manager,
                                   ChunkAccess chunk, StructureTemplateManager templates,
                                   net.minecraft.resources.ResourceKey<Structure> key) {
        Structure structure = access.registryOrThrow(Registries.STRUCTURE).get(key);
        if (structure == null) return;
        SectionPos section = SectionPos.bottomOf(chunk);
        StructureStart existing = manager.getStartForStructure(section, structure, chunk);
        if (existing != null && existing.isValid()) return;
        StructureStart start = structure.generate(access, this, biomes, state.randomState(), templates,
                state.getLevelSeed(), chunk.getPos(), 0, chunk, structure.biomes()::contains);
        if (start.isValid()) manager.setStartForStructure(section, structure, start, chunk);
    }

    @Override
    @Nullable
    public Pair<BlockPos, Holder<Structure>> findNearestMapStructure(ServerLevel level, HolderSet<Structure> structures,
                                                                     BlockPos from, int radius, boolean skipKnown) {
        boolean uniqueCastle = !skipKnown && in(level) == this;
        Holder<Structure> castle = null;
        Holder<Structure> tower = null;
        boolean legacyTower = false;
        Holder<Structure> lighthouse = null;
        Holder<Structure> sunkenSanctum = null;
        Holder<Structure> jetty = null;
        Holder<Structure> swingMemorial = null;
        Holder<Structure> sunkenPoi = null;
        var others = new ArrayList<Holder<Structure>>();
        for (Holder<Structure> structure : structures) {
            if (uniqueCastle && structure.is(TFStructures.FINAL_CASTLE)) castle = structure;
            else if ((structure.is(LichTower.KEY) || structure.is(TFStructures.LICH_TOWER)) && in(level) == this) {
                tower = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(LichTower.KEY);
                legacyTower |= structure.is(TFStructures.LICH_TOWER);
            }
            else if (structure.is(LakeLighthouseStructure.KEY)) lighthouse = structure;
            else if (structure.is(SunkenSanctumStructure.KEY)) sunkenSanctum = structure;
            else if (structure.is(PaperBoatJettyStructure.KEY)) jetty = structure;
            else if (structure.is(BrokenSwingMemorialStructure.KEY)) swingMemorial = structure;
            else if (structure.is(SunkenLakePoiStructure.KEY)) sunkenPoi = structure;
            else others.add(structure);
        }
        if (castle == null && tower == null && lighthouse == null && sunkenSanctum == null && jetty == null && swingMemorial == null && sunkenPoi == null) {
            return super.findNearestMapStructure(level, structures, from, radius, skipKnown);
        }

        var best = others.isEmpty() ? null
                : super.findNearestMapStructure(level, HolderSet.direct(others), from, radius, skipKnown);
        if (tower != null && level.structureManager().shouldGenerateStructures()) {
            var original = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(TFStructures.LICH_TOWER);
            var state = level.getChunkSource().getGeneratorState();
            var placements = state.getPlacementsForStructure(original);
            var centers = new ArrayList<ChunkPos>();
            for (BlockPos pos : LegacyLandmarkPlacements.landmarkCenterScanner(from, (int) Math.ceil(Math.sqrt(radius)))) {
                ChunkPos cp = new ChunkPos(pos);
                if (placements.stream().anyMatch(p -> p instanceof BiomeForcedLandmarkPlacement forced
                        && forced.isTFPlacementChunk(this, state, cp.x, cp.z) || p.isStructureChunk(state, cp.x, cp.z))) {
                    centers.add(cp);
                }
            }
            centers.sort(java.util.Comparator.comparingDouble(cp -> cp.getMiddleBlockPosition(from.getY()).distSqr(from)));
            for (ChunkPos cp : centers) {
                BlockPos center = cp.getMiddleBlockPosition(from.getY());
                if (best != null && center.distSqr(from) >= best.getFirst().distSqr(from)) break;
                ChunkAccess chunk = level.getChunkSource().getChunk(cp.x, cp.z, ChunkStatus.STRUCTURE_STARTS, true);
                var match = tower;
                StructureStart start = chunk.getStartForStructure(tower.value());
                if (legacyTower && (start == null || !start.isValid())) {
                    match = original;
                    start = chunk.getStartForStructure(original.value());
                }
                if (start == null || !start.isValid() || (skipKnown && !start.canBeReferenced())) continue;
                if (skipKnown) level.structureManager().addReference(start);
                best = Pair.of(center.atY(start.getPieces().get(0).getBoundingBox().minY() + 6), match);
                break;
            }
        }
        // These singletons have known coordinates even beyond TF's landmark search area.
        if (castle != null) {
            BlockPos location = finalRegion().castleLocation();
            if (best == null || location.distSqr(from) < best.getFirst().distSqr(from)) best = Pair.of(location, castle);
        }
        if (lighthouse != null && level.getChunkSource().getGenerator() == this
                && level.structureManager().shouldGenerateStructures()) {
            var candidates = new ArrayList<LakeOfTearsRegion>();
            for (LakeOfTearsRegion lake : lakesOfTears()) {
                if (lake.hasLighthouse()) candidates.add(lake);
            }
            int seaLevel = getSeaLevel();
            candidates.sort(java.util.Comparator.comparingDouble(lake -> lake.centerAt(seaLevel).distSqr(from)));
            for (LakeOfTearsRegion lake : candidates) {
                BlockPos location = lake.centerAt(seaLevel);
                if (best != null && location.distSqr(from) >= best.getFirst().distSqr(from)) break;
                var chunk = lake.centerChunk();
                // Do not guess from biome coordinates: an older generated chunk or a missing template
                // can have no lighthouse. A fresh chunk can supply a start without being decorated yet.
                var start = level.getChunkSource().getChunk(chunk.x, chunk.z, ChunkStatus.STRUCTURE_STARTS, true)
                        .getStartForStructure(lighthouse.value());
                if (start != null && start.isValid() && (!skipKnown || start.canBeReferenced())) {
                    if (skipKnown) level.structureManager().addReference(start);
                    best = Pair.of(location, lighthouse);
                    break;
                }
            }
        }
        if (jetty != null && level.getChunkSource().getGenerator() == this
                && level.structureManager().shouldGenerateStructures()) {
            BlockPos found = locateNearestJetty(level, jetty, from, radius, skipKnown);
            if (found != null && (best == null || found.distSqr(from) < best.getFirst().distSqr(from))) {
                best = Pair.of(found, jetty);
            }
        }
        if (swingMemorial != null && level.getChunkSource().getGenerator() == this
                && level.structureManager().shouldGenerateStructures()) {
            BlockPos found = locateNearestSwingMemorial(level, swingMemorial, from, radius, skipKnown);
            if (found != null && (best == null || found.distSqr(from) < best.getFirst().distSqr(from))) {
                best = Pair.of(found, swingMemorial);
            }
        }
        if (sunkenSanctum != null && level.getChunkSource().getGenerator() == this
                && level.structureManager().shouldGenerateStructures()) {
            var candidates = new ArrayList<LakeOfTearsRegion>();
            for (LakeOfTearsRegion lake : lakesOfTears()) {
                if (!lake.hasLighthouse()) candidates.add(lake);
            }
            int seaLevel = getSeaLevel();
            candidates.sort(java.util.Comparator.comparingDouble(lake -> lake.centerAt(seaLevel - 23).distSqr(from)));
            for (LakeOfTearsRegion lake : candidates) {
                BlockPos approx = lake.centerAt(seaLevel - 23);
                if (best != null && approx.distSqr(from) >= best.getFirst().distSqr(from)) break;
                BlockPos verified = verifiedStartAnchor(level, sunkenSanctum, lake.centerChunk(), skipKnown);
                if (verified != null) {
                    best = Pair.of(verified, sunkenSanctum);
                    break;
                }
            }
        }
        if (sunkenPoi != null && level.getChunkSource().getGenerator() == this
                && level.structureManager().shouldGenerateStructures()) {
            BlockPos found = locateNearestSunkenPoi(level, sunkenPoi, from, skipKnown);
            if (found != null && (best == null || found.distSqr(from) < best.getFirst().distSqr(from))) {
                best = Pair.of(found, sunkenPoi);
            }
        }
        return best;
    }

    @Nullable
    private BlockPos locateNearestJetty(ServerLevel level, Holder<Structure> holder, BlockPos from, int radius, boolean skipKnown) {
        long seed = level.getSeed();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (LakeOfTearsRegion lake : lakesOfTears()) {
            for (PaperBoatJettyStructure.Site site : PaperBoatJettyStructure.lakeShoreSites(lake, seed)) {
                double approx = new BlockPos(site.targetX(), from.getY(), site.targetZ()).distSqr(from);
                if (best != null && approx > bestDist + 4096.0D) continue;
                BlockPos verified = verifiedStartAnchor(level, holder, site.chunk(), skipKnown);
                if (verified != null) {
                    double d = verified.distSqr(from);
                    if (d < bestDist) {
                        bestDist = d;
                        best = verified;
                    }
                }
            }
        }
        int searchCells = Math.max(2, Math.min(12, radius / 14 + 2));
        int baseCellX = Math.floorDiv(from.getX() >> 4, 14);
        int baseCellZ = Math.floorDiv(from.getZ() >> 4, 14);
        for (int ring = 0; ring <= searchCells; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                    int cellX = baseCellX + dx;
                    int cellZ = baseCellZ + dz;
                    long hash = WonderlandStructureHelper.hash2D(seed, cellX, cellZ, 0x4A4554545957494CL);
                    if (Math.floorMod(hash, 10) >= 6) continue;
                    int cx = cellX * 14 + 2 + (int) Math.floorMod(hash >>> 8, 10);
                    int cz = cellZ * 14 + 2 + (int) Math.floorMod(hash >>> 16, 10);
                    ChunkPos cp = new ChunkPos(cx, cz);
                    if (PaperBoatJettyStructure.candidateForChunk(this, cp, seed) == null) continue;
                    double approxDist = new BlockPos(cp.getMiddleBlockX(), from.getY(), cp.getMiddleBlockZ()).distSqr(from);
                    if (best != null && approxDist >= bestDist) continue;
                    BlockPos verified = verifiedStartAnchor(level, holder, cp, skipKnown);
                    if (verified != null) {
                        double d = verified.distSqr(from);
                        if (d < bestDist) {
                            bestDist = d;
                            best = verified;
                        }
                    }
                }
            }
        }
        return best;
    }

    @Nullable
    private BlockPos locateNearestSwingMemorial(ServerLevel level, Holder<Structure> holder, BlockPos from, int radius, boolean skipKnown) {
        long seed = level.getSeed();
        int step = BrokenSwingMemorialStructure.CELL_CHUNKS;
        int searchCells = Math.max(2, Math.min(14, radius / step + 2));
        int baseCellX = Math.floorDiv(from.getX() >> 4, step);
        int baseCellZ = Math.floorDiv(from.getZ() >> 4, step);
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (int ring = 0; ring <= searchCells; ring++) {
            boolean foundInRing = false;
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                    int cellX = baseCellX + dx;
                    int cellZ = baseCellZ + dz;
                    long hash = WonderlandStructureHelper.hash2D(seed, cellX, cellZ, 0x5357494E474D454DL);
                    if (Math.floorMod(hash, 100) >= 65) continue;
                    int cx = cellX * step + 2 + (int) Math.floorMod(hash >>> 8, step - 4);
                    int cz = cellZ * step + 2 + (int) Math.floorMod(hash >>> 16, step - 4);
                    ChunkPos cp = new ChunkPos(cx, cz);
                    if (BrokenSwingMemorialStructure.candidateForChunk(this, cp, seed) == null) continue;
                    BlockPos verified = verifiedStartAnchor(level, holder, cp, skipKnown);
                    if (verified != null) {
                        double d = verified.distSqr(from);
                        if (d < bestDist) {
                            bestDist = d;
                            best = verified;
                            foundInRing = true;
                        }
                    }
                }
            }
            if (foundInRing && ring >= 1) break;
        }
        return best;
    }

    @Nullable
    private BlockPos verifiedStartAnchor(ServerLevel level, Holder<Structure> holder, ChunkPos chunk, boolean skipKnown) {
        var start = level.getChunkSource().getChunk(chunk.x, chunk.z, ChunkStatus.STRUCTURE_STARTS, true)
                .getStartForStructure(holder.value());
        if (start == null || !start.isValid() || (skipKnown && !start.canBeReferenced())) return null;
        if (skipKnown) level.structureManager().addReference(start);
        if (!start.getPieces().isEmpty()) {
            var first = start.getPieces().get(0);
            if (first instanceof PaperBoatJettyStructure.JettyPiece jp) return jp.anchor();
            if (first instanceof BrokenSwingMemorialStructure.MemorialPiece mp) return mp.anchor();
            if (first instanceof SunkenLakePoiStructure.SunkenPoiPiece sp) return sp.anchor();
            if (first instanceof SunkenSanctumStructure.SanctumPiece ss) return ss.anchor();
        }
        return start.getBoundingBox().getCenter();
    }

    @Nullable
    private BlockPos locateNearestSunkenPoi(ServerLevel level, Holder<Structure> holder, BlockPos from, boolean skipKnown) {
        long seed = level.getSeed();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (LakeOfTearsRegion lake : lakesOfTears()) {
            for (SunkenLakePoiStructure.Site site : SunkenLakePoiStructure.lakeTerraceSites(lake, seed)) {
                double approx = new BlockPos(site.targetX(), from.getY(), site.targetZ()).distSqr(from);
                if (best != null && approx > bestDist + 4096.0D) continue;
                BlockPos verified = verifiedStartAnchor(level, holder, site.chunk(), skipKnown);
                if (verified != null) {
                    double d = verified.distSqr(from);
                    if (d < bestDist) {
                        bestDist = d;
                        best = verified;
                    }
                }
            }
        }
        return best;
    }

    @Override
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {
        super.applyBiomeDecoration(level, chunk, structures);
        decorateShorelineReeds(level, chunk);
        AbyssalLakeDecorator.decorateChunk(level, chunk, getSeaLevel(), lakesOfTears());
        WonderlandForestDecorator.decorateChunk(level, chunk, structures, getSeaLevel(), lakesOfTears(), finalRegion());
    }

    /**
     * Scatters natural waterlogged Tear Reed clusters along Wonderland's Lake of Tears perimeter
     * and quiet streams/lakes without altering native Twilight Forest decoration indices.
     */
    private void decorateShorelineReeds(WorldGenLevel level, ChunkAccess chunk) {
        ChunkPos cp = chunk.getPos();
        int minX = cp.getMinBlockX();
        int minZ = cp.getMinBlockZ();
        int seaLevel = getSeaLevel();

        // Skip the deep open water center of every Lake of Tears so navigation lanes remain clear.
        int midX = cp.getMiddleBlockX();
        int midZ = cp.getMiddleBlockZ();
        for (LakeOfTearsRegion lake : lakesOfTears()) {
            double distToLake = Math.hypot(midX - lake.centerX(), midZ - lake.centerZ());
            if (distToLake < LakeOfTearsRegion.MIN_RADIUS - 20) return;
        }

        boolean nearShoreBiome = false;
        for (int sx : new int[]{2, 8, 14}) {
            for (int sz : new int[]{2, 8, 14}) {
                Holder<Biome> b = level.getBiome(new BlockPos(minX + sx, seaLevel, minZ + sz));
                if (b.is(LakeOfTearsRegion.BIOME) || b.is(TFBiomes.LAKE) || b.is(TFBiomes.STREAM)) {
                    nearShoreBiome = true;
                    break;
                }
            }
            if (nearShoreBiome) break;
        }
        if (!nearShoreBiome) return;

        long seed = WonderlandStructureHelper.hash2D(level.getSeed(), cp.x, cp.z, 0x5245454453574C31L);
        RandomSource rng = RandomSource.create(seed);

        int clusters = 3;
        for (int c = 0; c < clusters; c++) {
            int cx = minX + 2 + rng.nextInt(12);
            int cz = minZ + 2 + rng.nextInt(12);
            for (int attempt = 0; attempt < 7; attempt++) {
                int x = cx + rng.nextInt(5) - 2;
                int z = cz + rng.nextInt(5) - 2;
                if ((x >> 4) != cp.x || (z >> 4) != cp.z) continue;

                int floorY = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
                BlockPos basePos;
                if (floorY == seaLevel - 1) {
                    // Shallow 1-block-deep water right at shoreline
                    basePos = new BlockPos(x, seaLevel - 1, z);
                    if (!level.getFluidState(basePos).is(net.minecraft.tags.FluidTags.WATER)) continue;
                } else if (floorY == seaLevel) {
                    // Damp shoreline bank immediately adjacent to water
                    basePos = new BlockPos(x, seaLevel, z);
                    if (!level.getBlockState(basePos).isAir()) continue;
                    boolean touchesWater = false;
                    for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                        if (level.getFluidState(basePos.below().relative(d)).is(net.minecraft.tags.FluidTags.WATER)) {
                            touchesWater = true;
                            break;
                        }
                    }
                    if (!touchesWater) continue;
                } else {
                    continue;
                }

                BlockState soil = level.getBlockState(basePos.below());
                if (!TearReedsBlock.isValidSoil(soil)) continue;
                int stalkHeight = (floorY == seaLevel - 1) ? (2 + rng.nextInt(2)) : (1 + rng.nextInt(2));
                boolean headroomClear = true;
                for (int dy = (floorY == seaLevel - 1 ? 1 : 0); dy < stalkHeight; dy++) {
                    BlockState cur = level.getBlockState(basePos.above(dy));
                    if (!cur.isAir() && !cur.is(Blocks.GRASS)) {
                        headroomClear = false;
                        break;
                    }
                }
                if (!headroomClear) continue;
                TearReedsBlock.placeStalk(level, basePos, stalkHeight);
            }
        }
    }

    @Override
    public void buildSurface(WorldGenRegion world, StructureManager structures, RandomState state, ChunkAccess chunk) {
        if (!anyLakeReachesChunk(chunk.getPos()) || SharedConstants.debugVoidTerrain(chunk.getPos())) {
            super.buildSurface(world, structures, state, chunk);
            return;
        }
        // TF's legacy hill terraform pass guesses landmarks even without a valid structure.
        // Do not let those hills interrupt the lake; alias only the surface lookup for TF's lake sand rule.
        var registry = world.registryAccess().registryOrThrow(Registries.BIOME);
        Holder<Biome> lake = registry.getHolderOrThrow(TFBiomes.LAKE);
        BiomeManager surfaceBiomes = world.getBiomeManager().withDifferentSource((x, y, z) -> {
            Holder<Biome> biome = world.getNoiseBiome(x, y, z);
            return biome.is(LakeOfTearsRegion.BIOME) ? lake : biome;
        });
        var noise = (NoiseBasedChunkGenerator) delegate;
        noise.buildSurface(chunk, new WorldGenerationContext(noise, world), state, structures,
                surfaceBiomes, registry, Blender.of(world));
        // Sculpt the expanded Lake of Tears into a three-tier Alex's Caves-inspired Abyssal Chasm basin.
        AbyssalLakeSculptor.sculptChunk(world.getSeed(), getSeaLevel(), lakesOfTears(), chunk);
    }

    @Override
    public void applyCarvers(WorldGenRegion region, long seed, RandomState state, BiomeManager biomes,
                             StructureManager structures, ChunkAccess chunk, GenerationStep.Carving step) {
        if (in(region.getLevel()) != this) {
            super.applyCarvers(region, seed, state, biomes, structures, chunk, step);
            return;
        }
        // TF's delegated carving is synchronous and does not carry a level into carveBlock.
        RandomSource previous = CARVING_RANDOM.get();
        CARVING_RANDOM.set(RandomSource.create(0L));
        try {
            super.applyCarvers(region, seed, state, biomes, structures, chunk, step);
        } finally {
            if (previous == null) CARVING_RANDOM.remove();
            else CARVING_RANDOM.set(previous);
        }
    }

    @Nullable
    public static RandomSource activeCarvingRandom() {
        return CARVING_RANDOM.get();
    }
}
