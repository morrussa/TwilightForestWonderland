package dev.twilightwonderland.mixin;

import com.google.common.base.Suppliers;
import dev.twilightwonderland.worldgen.FinalRegionSource;
import dev.twilightwonderland.worldgen.UniqueFinalRegion;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import twilightforest.init.TFDimensionSettings;
import twilightforest.world.components.biomesources.TFBiomeProvider;
import twilightforest.world.components.layer.vanillalegacy.area.LazyArea;

import java.util.function.Supplier;

@Mixin(value = TFBiomeProvider.class, remap = false)
public abstract class TFBiomeProviderMixin implements FinalRegionSource {
    @Shadow @Final @Mutable
    private Supplier<LazyArea> genBiomes;
    @Unique
    private volatile UniqueFinalRegion twilightWonderland$region;

    @Inject(method = "<init>(Ljava/util/Map;FFLnet/minecraft/core/Holder;)V", at = @At("RETURN"))
    private void twilightWonderland$bindToBiomeSeed(CallbackInfo ci) {
        Supplier<LazyArea> upstream = genBiomes;
        genBiomes = Suppliers.memoize(() -> {
            twilightWonderland$region = UniqueFinalRegion.forSeed(TFDimensionSettings.seed);
            return upstream.get();
        });
    }

    @Override
    public UniqueFinalRegion twilightWonderland$finalRegion() {
        genBiomes.get();
        return twilightWonderland$region;
    }
}
