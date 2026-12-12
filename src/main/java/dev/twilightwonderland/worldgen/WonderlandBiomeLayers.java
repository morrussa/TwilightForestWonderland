package dev.twilightwonderland.worldgen;

import com.google.common.base.Suppliers;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.core.Holder;
import twilightforest.init.TFDimensionSettings;
import twilightforest.world.components.layer.vanillalegacy.BiomeLayerFactory;
import twilightforest.world.components.layer.vanillalegacy.BiomeLayerType;
import twilightforest.world.components.layer.vanillalegacy.area.LazyArea;
import twilightforest.world.components.layer.vanillalegacy.context.LazyAreaContext;

import java.util.List;
import java.util.function.LongFunction;
import java.util.function.Supplier;

/** Adds an instance-owned marker to a build of TF's registered graph, not to the shared graph itself. */
public final class WonderlandBiomeLayers implements BiomeLayerFactory {
    private final Holder<BiomeLayerFactory> upstream;
    private final Supplier<Layout> layout = Suppliers.memoize(this::buildLayout);

    WonderlandBiomeLayers(Holder<BiomeLayerFactory> upstream) {
        this.upstream = upstream;
    }

    Holder<BiomeLayerFactory> upstream() {
        return upstream;
    }

    @Override
    public LazyArea build(LongFunction<LazyAreaContext> contextFactory) {
        return layout.get().biomes();
    }

    @Override
    public BiomeLayerType getType() {
        // The provider's codec serializes the upstream holder, not this private adapter.
        throw new UnsupportedOperationException("Wonderland's layer adapter is not a registry entry");
    }

    UniqueFinalRegion finalRegion() {
        return layout.get().finalRegion();
    }

    LakeOfTearsRegion lakeOfTears() {
        return layout.get().primaryLake();
    }

    List<LakeOfTearsRegion> lakesOfTears() {
        return layout.get().lakesOfTears();
    }

    private Layout buildLayout() {
        // Use the seed the upstream key and zoom layers actually use, which can differ from the structure seed.
        var build = new Build(TFDimensionSettings.seed);
        LazyArea natural = upstream.value().build(build);
        if (build.region == null) {
            throw new IllegalStateException("Wonderland did not find a final plateau companion layer in " + upstream);
        }
        List<LakeOfTearsRegion> lakes = LakeOfTearsRegion.selectAll(build.seed, natural, build.region);
        LakeOfTearsRegion primary = LakeOfTearsRegion.primaryLighthouseLake(lakes);
        LazyArea biomes = new LazyArea(new Long2ObjectLinkedOpenHashMap<>(), 1024,
                (x, z) -> LakeOfTearsRegion.paintAll(lakes, x, z, natural.getBiome(x, z)));
        return new Layout(biomes, build.region, primary, lakes);
    }

    private record Layout(
            LazyArea biomes,
            UniqueFinalRegion finalRegion,
            LakeOfTearsRegion primaryLake,
            List<LakeOfTearsRegion> lakesOfTears
    ) {}

    /** Distinguishes the per-pixel evaluation of a Wonderland layer from native Twilight Forest. */
    public static final class Context extends LazyAreaContext {
        private Context(long salt) {
            super(25, salt);
        }
    }

    /** Passed to both branches of the registered graph during one build. */
    public static final class Build implements LongFunction<LazyAreaContext> {
        private final long seed;
        private UniqueFinalRegion region;

        private Build(long seed) {
            this.seed = seed;
        }

        @Override
        public LazyAreaContext apply(long salt) {
            return new Context(salt);
        }

        public LazyArea filterFinalCores(LazyArea companions) {
            if (region == null) region = UniqueFinalRegion.select(seed, companions);
            var selection = region;
            return new LazyArea(new Long2ObjectLinkedOpenHashMap<>(), 1024,
                    (x, z) -> selection.filterCore(x, z, companions.getBiome(x, z)));
        }
    }
}
