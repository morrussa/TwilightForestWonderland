package dev.twilightwonderland.worldgen;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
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
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegisterEvent;
import org.jetbrains.annotations.Nullable;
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

    @Override
    public boolean isLandmarkPickedForChunk(TFLandmark landmark, Holder<Biome> biome, int chunkX, int chunkZ, long seed) {
        if (landmark == TFLandmark.FINAL_CASTLE) return finalRegion().isCastleChunk(chunkX, chunkZ);
        return super.isLandmarkPickedForChunk(landmark, biome, chunkX, chunkZ, seed);
    }

    @Override
    @Nullable
    public Pair<BlockPos, Holder<Structure>> findNearestMapStructure(ServerLevel level, HolderSet<Structure> structures,
                                                                     BlockPos from, int radius, boolean skipKnown) {
        if (skipKnown || in(level) != this || !structures.stream().anyMatch(holder -> holder.is(TFStructures.FINAL_CASTLE))) {
            return super.findNearestMapStructure(level, structures, from, radius, skipKnown);
        }

        Holder<Structure> castle = null;
        var otherStructures = new ArrayList<Holder<Structure>>();
        for (Holder<Structure> structure : structures) {
            if (structure.is(TFStructures.FINAL_CASTLE)) castle = structure;
            else otherStructures.add(structure);
        }
        // The single castle's location is known even beyond the normal landmark search area.
        BlockPos location = finalRegion().castleLocation();
        var other = otherStructures.isEmpty() ? null
                : super.findNearestMapStructure(level, HolderSet.direct(otherStructures), from, radius, false);
        return other == null || location.distSqr(from) < other.getFirst().distSqr(from)
                ? Pair.of(location, castle) : other;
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
