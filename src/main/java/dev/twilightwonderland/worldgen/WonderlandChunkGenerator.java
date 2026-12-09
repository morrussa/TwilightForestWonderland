package dev.twilightwonderland.worldgen;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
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
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.GenerationStep;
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
import twilightforest.world.components.chunkgenerators.ChunkGeneratorTwilight;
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
        // A seed-local biome feature, not a repeating structure set. Store a normal start so the
        // vanilla REFERENCES and FEATURES stages place and persist the template in every intersecting chunk.
        if (!manager.shouldGenerateStructures() || !lakeOfTears().centerChunk().equals(chunk.getPos())) return;
        Structure lighthouse = access.registryOrThrow(Registries.STRUCTURE).get(LakeLighthouseStructure.KEY);
        if (lighthouse == null) return;
        SectionPos section = SectionPos.bottomOf(chunk);
        StructureStart existing = manager.getStartForStructure(section, lighthouse, chunk);
        if (existing != null && existing.isValid()) return;
        StructureStart start = lighthouse.generate(access, this, biomes, state.randomState(), templates,
                state.getLevelSeed(), chunk.getPos(), 0, chunk, lighthouse.biomes()::contains);
        if (start.isValid()) manager.setStartForStructure(section, lighthouse, start, chunk);
    }

    @Override
    @Nullable
    public Pair<BlockPos, Holder<Structure>> findNearestMapStructure(ServerLevel level, HolderSet<Structure> structures,
                                                                     BlockPos from, int radius, boolean skipKnown) {
        boolean uniqueCastle = !skipKnown && in(level) == this;
        Holder<Structure> castle = null;
        Holder<Structure> lighthouse = null;
        var others = new ArrayList<Holder<Structure>>();
        for (Holder<Structure> structure : structures) {
            if (uniqueCastle && structure.is(TFStructures.FINAL_CASTLE)) castle = structure;
            else if (structure.is(LakeLighthouseStructure.KEY)) lighthouse = structure;
            else others.add(structure);
        }
        if (castle == null && lighthouse == null) return super.findNearestMapStructure(level, structures, from, radius, skipKnown);

        var best = others.isEmpty() ? null
                : super.findNearestMapStructure(level, HolderSet.direct(others), from, radius, skipKnown);
        // These singletons have known coordinates even beyond TF's landmark search area.
        if (castle != null) {
            BlockPos location = finalRegion().castleLocation();
            if (best == null || location.distSqr(from) < best.getFirst().distSqr(from)) best = Pair.of(location, castle);
        }
        if (lighthouse != null && level.getChunkSource().getGenerator() == this
                && level.structureManager().shouldGenerateStructures()) {
            LakeOfTearsRegion lake = lakeOfTears();
            BlockPos location = lake.centerAt(getSeaLevel());
            if (best == null || location.distSqr(from) < best.getFirst().distSqr(from)) {
                var chunk = lake.centerChunk();
                // Do not guess from biome coordinates: an older generated chunk or a missing template
                // can have no lighthouse. A fresh chunk can supply a start without being decorated yet.
                var start = level.getChunkSource().getChunk(chunk.x, chunk.z, ChunkStatus.STRUCTURE_STARTS, true)
                        .getStartForStructure(lighthouse.value());
                if (start != null && start.isValid() && (!skipKnown || start.canBeReferenced())) {
                    if (skipKnown) level.structureManager().addReference(start);
                    best = Pair.of(location, lighthouse);
                }
            }
        }
        return best;
    }

    @Override
    public void buildSurface(WorldGenRegion world, StructureManager structures, RandomState state, ChunkAccess chunk) {
        if (!lakeOfTears().reachesChunk(chunk.getPos()) || SharedConstants.debugVoidTerrain(chunk.getPos())) {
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
