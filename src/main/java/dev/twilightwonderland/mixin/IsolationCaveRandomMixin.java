package dev.twilightwonderland.mixin;

import dev.twilightwonderland.worldgen.WonderlandChunkGenerator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.carver.CarvingContext;
import net.minecraft.world.level.levelgen.carver.CaveCarverConfiguration;
import org.apache.commons.lang3.mutable.MutableBoolean;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import twilightforest.world.components.TFCavesCarver;

import java.util.function.Function;

/** Make TF's cave decorations repeatable within a Wonderland fork, without replacing native TF's RNG. */
@Mixin(value = TFCavesCarver.class, remap = false)
public abstract class IsolationCaveRandomMixin {
    @Shadow @Final private RandomSource rand;

    @Inject(method = "carveBlock(Lnet/minecraft/world/level/levelgen/carver/CarvingContext;Lnet/minecraft/world/level/levelgen/carver/CaveCarverConfiguration;Lnet/minecraft/world/level/chunk/ChunkAccess;Ljava/util/function/Function;Lnet/minecraft/world/level/chunk/CarvingMask;Lnet/minecraft/core/BlockPos$MutableBlockPos;Lnet/minecraft/core/BlockPos$MutableBlockPos;Lnet/minecraft/world/level/levelgen/Aquifer;Lorg/apache/commons/lang3/mutable/MutableBoolean;)Z",
            at = @At("HEAD"))
    private void isolation$seedRoof(CarvingContext context, CaveCarverConfiguration config, ChunkAccess chunk,
                                    Function<BlockPos, Holder<Biome>> biome, CarvingMask mask,
                                    BlockPos.MutableBlockPos pos, BlockPos.MutableBlockPos above, Aquifer aquifer,
                                    MutableBoolean surface, CallbackInfoReturnable<Boolean> cir) {
        RandomSource random = WonderlandChunkGenerator.activeCarvingRandom();
        if (random != null) {
            random.setSeed(Mth.getSeed(pos.getX(), pos.getY(), pos.getZ()) ^ 0x574F4E444552L);
        }
    }

    @Redirect(method = "carveBlock(Lnet/minecraft/world/level/levelgen/carver/CarvingContext;Lnet/minecraft/world/level/levelgen/carver/CaveCarverConfiguration;Lnet/minecraft/world/level/chunk/ChunkAccess;Ljava/util/function/Function;Lnet/minecraft/world/level/chunk/CarvingMask;Lnet/minecraft/core/BlockPos$MutableBlockPos;Lnet/minecraft/core/BlockPos$MutableBlockPos;Lnet/minecraft/world/level/levelgen/Aquifer;Lorg/apache/commons/lang3/mutable/MutableBoolean;)Z",
            at = @At(value = "FIELD", target = "Ltwilightforest/world/components/TFCavesCarver;rand:Lnet/minecraft/util/RandomSource;"))
    private RandomSource isolation$ownRandom(TFCavesCarver carver) {
        RandomSource random = WonderlandChunkGenerator.activeCarvingRandom();
        return random == null ? this.rand : random;
    }
}
