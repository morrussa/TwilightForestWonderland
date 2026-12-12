package dev.twilightwonderland.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.floats.Float2ObjectAVLTreeMap;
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
import twilightforest.world.components.chunkgenerators.warp.TerrainColumn;
import twilightforest.world.components.layer.vanillalegacy.BiomeLayerFactory;
import twilightforest.world.registration.biomes.BiomeMaker;

import java.util.ArrayList;
import java.util.List;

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
        super(terrainColumns(biomes), -1.25F, 2.5F, Holder.direct(layers));
        this.layers = layers;
    }

    private static List<TerrainColumn> terrainColumns(HolderGetter<Biome> biomes) {
        Holder<Biome> underground = biomes.getOrThrow(TFBiomes.UNDERGROUND);
        var columns = new ArrayList<>(BiomeMaker.makeBiomeList(biomes, underground));
        // A distinct biome ID, but the same depth, scale and vertical transition as TF's natural lake.
        TerrainColumn upstreamLake = columns.stream().filter(column -> column.is(TFBiomes.LAKE)).findFirst().orElseThrow();
        var lake = biomes.getOrThrow(LakeOfTearsRegion.BIOME);
        lake.bindKey(LakeOfTearsRegion.BIOME);
        var layers = new Float2ObjectAVLTreeMap<Holder<Biome>>();
        // Keep the Lake of Tears biome all the way down through its Abyssal Chasm water column.
        layers.put(Math.min(upstreamLake.depth() - 1, -1), lake);
        layers.put(-30.0F, underground);
        columns.add(new TerrainColumn(lake, layers, upstreamLake.depth(), upstreamLake.scale()));
        return columns;
    }

    @Override
    protected Codec<? extends BiomeSource> codec() {
        return CODEC;
    }

    UniqueFinalRegion finalRegion() {
        return layers.finalRegion();
    }

    LakeOfTearsRegion lakeOfTears() {
        return layers.lakeOfTears();
    }

    List<LakeOfTearsRegion> lakesOfTears() {
        return layers.lakesOfTears();
    }
}
