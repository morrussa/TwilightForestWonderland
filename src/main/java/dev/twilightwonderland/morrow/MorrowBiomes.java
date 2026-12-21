package dev.twilightwonderland.morrow;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;

import java.util.stream.Stream;

/** Keep the original "biome" field as the heart of the city, including in existing level.dat files. */
final class MorrowBiomes extends BiomeSource {
    static final MapCodec<MorrowBiomes> FIELDS = RecordCodecBuilder.mapCodec(instance -> instance.group(
            RegistryOps.retrieveGetter(Registries.BIOME),
            Biome.CODEC.fieldOf("biome").forGetter(source -> source.heart)
    ).apply(instance, MorrowBiomes::new));
    static final Codec<MorrowBiomes> CODEC = FIELDS.codec();

    private final Holder<Biome> heart, chalk, ashwood, viaduct, sea;
    // Non-noise generators receive a constant climate sampler. ChunkMap calls createState
    // with this level's RandomState before it schedules any biome/structure work.
    private volatile long seed;

    private MorrowBiomes(HolderGetter<Biome> registry, Holder<Biome> heart) {
        this.heart = heart;
        chalk = lookup(registry, "chalk_quarter");
        ashwood = lookup(registry, "ashwood");
        viaduct = lookup(registry, "viaducts");
        sea = lookup(registry, "cloud_sea");
    }

    private static Holder<Biome> lookup(HolderGetter<Biome> registry, String name) {
        return registry.getOrThrow(ResourceKey.create(Registries.BIOME, Morrow.ID.withSuffix("_" + name)));
    }

    void setSeed(long seed) { this.seed = seed; }

    @Override protected Codec<? extends BiomeSource> codec() { return CODEC; }

    @Override protected Stream<Holder<Biome>> collectPossibleBiomes() {
        return Stream.of(heart, chalk, ashwood, viaduct, sea);
    }

    @Override public Holder<Biome> getNoiseBiome(int x, int y, int z, Climate.Sampler sampler) {
        return switch (MorrowFrontier.region(seed, QuartPos.toBlock(x), QuartPos.toBlock(z))) {
            case HEART -> heart;
            case CHALK -> chalk;
            case ASHWOOD -> ashwood;
            case VIADUCT -> viaduct;
            case SEA -> sea;
        };
    }
}
