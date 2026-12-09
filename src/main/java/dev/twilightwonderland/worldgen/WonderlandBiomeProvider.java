package dev.twilightwonderland.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryFileCodec;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import twilightforest.init.TFBiomes;
import twilightforest.init.custom.BiomeLayerStack;
import twilightforest.world.components.biomesources.TFBiomeProvider;
import twilightforest.world.components.layer.vanillalegacy.BiomeLayerFactory;
import twilightforest.world.registration.biomes.BiomeMaker;

/** Keep TF's biome/depth lookups in sync by giving its provider one scoped layer stack. */
final class WonderlandBiomeProvider extends TFBiomeProvider {
    static final MapCodec<WonderlandBiomeProvider> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            RegistryOps.retrieveGetter(Registries.BIOME),
            RegistryFileCodec.create(BiomeLayerStack.BIOME_STACK_KEY, BiomeLayerStack.DISPATCH_CODEC, false)
                    .fieldOf("biome_layer").forGetter(provider -> provider.layers.upstream())
    ).apply(instance, WonderlandBiomeProvider::new));
    static final Codec<WonderlandBiomeProvider> CODEC = MAP_CODEC.codec();

    private final WonderlandBiomeLayers layers;

    private WonderlandBiomeProvider(HolderGetter<Biome> biomes, Holder<BiomeLayerFactory> upstream) {
        this(biomes, new WonderlandBiomeLayers(upstream));
    }

    private WonderlandBiomeProvider(HolderGetter<Biome> biomes, WonderlandBiomeLayers layers) {
        super(BiomeMaker.makeBiomeList(biomes, biomes.getOrThrow(TFBiomes.UNDERGROUND)),
                -1.25F, 2.5F, Holder.direct(layers));
        this.layers = layers;
    }

    @Override
    protected Codec<? extends BiomeSource> codec() {
        return CODEC;
    }

    UniqueFinalRegion finalRegion() {
        return layers.finalRegion();
    }
}
