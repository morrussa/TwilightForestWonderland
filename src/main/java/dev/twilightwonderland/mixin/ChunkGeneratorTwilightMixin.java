package dev.twilightwonderland.mixin;

import com.mojang.datafixers.util.Pair;
import dev.twilightwonderland.worldgen.FinalRegionSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import twilightforest.init.TFLandmark;
import twilightforest.init.TFStructures;
import twilightforest.world.components.chunkgenerators.ChunkGeneratorTwilight;

@Mixin(value = ChunkGeneratorTwilight.class, remap = false)
public abstract class ChunkGeneratorTwilightMixin {
    @Inject(method = "isLandmarkPickedForChunk", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$onlyOneCastle(
            TFLandmark landmark, Holder<Biome> biome, int chunkX, int chunkZ, long seed,
            CallbackInfoReturnable<Boolean> cir) {
        if (landmark == TFLandmark.FINAL_CASTLE) {
            var source = ((ChunkGeneratorTwilight) (Object) this).getBiomeSource();
            if (source instanceof FinalRegionSource finalSource)
                cir.setReturnValue(finalSource.twilightWonderland$finalRegion().isCastleChunk(chunkX, chunkZ));
        }
    }

    @Inject(method = "findNearestMapStructure", at = @At("RETURN"), cancellable = true, remap = true)
    private void twilightWonderland$locateUniqueCastle(
            ServerLevel level, HolderSet<Structure> structures, BlockPos from, int radius, boolean skipKnown,
            CallbackInfoReturnable<Pair<BlockPos, Holder<Structure>>> cir) {
        if (skipKnown) return;
        for (Holder<Structure> structure : structures) {
            if (structure.is(TFStructures.FINAL_CASTLE)) {
                var source = ((ChunkGeneratorTwilight) (Object) this).getBiomeSource();
                if (!(source instanceof FinalRegionSource finalSource)) return;
                BlockPos location = finalSource.twilightWonderland$finalRegion().castleLocation();
                Pair<BlockPos, Holder<Structure>> current = cir.getReturnValue();
                if (current == null || current.getSecond().is(TFStructures.FINAL_CASTLE)
                        || location.distSqr(from) < current.getFirst().distSqr(from)) {
                    cir.setReturnValue(Pair.of(location, structure));
                }
                return;
            }
        }
    }
}
