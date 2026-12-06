package dev.twilightwonderland.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.carver.*;
import org.apache.commons.lang3.mutable.MutableBoolean;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import twilightforest.world.components.TFCavesCarver;
import java.util.function.Function;

/** TF 4.3.2508 uses a carver-singleton RandomSource for decorative roof blocks. */
@Mixin(value = TFCavesCarver.class, remap = false)
public abstract class IsolationCaveRandomMixin {
    @Unique private static final ThreadLocal<RandomSource> isolation$random = ThreadLocal.withInitial(() -> RandomSource.create(0));
    @Inject(method = "carveBlock(Lnet/minecraft/world/level/levelgen/carver/CarvingContext;Lnet/minecraft/world/level/levelgen/carver/CaveCarverConfiguration;Lnet/minecraft/world/level/chunk/ChunkAccess;Ljava/util/function/Function;Lnet/minecraft/world/level/chunk/CarvingMask;Lnet/minecraft/core/BlockPos$MutableBlockPos;Lnet/minecraft/core/BlockPos$MutableBlockPos;Lnet/minecraft/world/level/levelgen/Aquifer;Lorg/apache/commons/lang3/mutable/MutableBoolean;)Z",
            at = @At("HEAD"))
    private void isolation$seedRoof(CarvingContext context, CaveCarverConfiguration config, ChunkAccess chunk,
                                    Function<BlockPos, Holder<Biome>> biome, CarvingMask mask,
                                    BlockPos.MutableBlockPos pos, BlockPos.MutableBlockPos above, Aquifer aquifer,
                                    MutableBoolean surface, CallbackInfoReturnable<Boolean> cir) {
        isolation$random.get().setSeed(net.minecraft.util.Mth.getSeed(pos.getX(), pos.getY(), pos.getZ()) ^ 0x574F4E444552L);
    }
    @Redirect(method = "carveBlock(Lnet/minecraft/world/level/levelgen/carver/CarvingContext;Lnet/minecraft/world/level/levelgen/carver/CaveCarverConfiguration;Lnet/minecraft/world/level/chunk/ChunkAccess;Ljava/util/function/Function;Lnet/minecraft/world/level/chunk/CarvingMask;Lnet/minecraft/core/BlockPos$MutableBlockPos;Lnet/minecraft/core/BlockPos$MutableBlockPos;Lnet/minecraft/world/level/levelgen/Aquifer;Lorg/apache/commons/lang3/mutable/MutableBoolean;)Z",
            at = @At(value = "FIELD", target = "Ltwilightforest/world/components/TFCavesCarver;rand:Lnet/minecraft/util/RandomSource;"))
    private RandomSource isolation$ownRandom(TFCavesCarver carver) { return isolation$random.get(); }
}
