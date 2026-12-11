package dev.twilightwonderland.mixin;

import dev.twilightwonderland.timestop.TimeStopSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Optional (config-gated, default OFF) block-entity tick suspension inside spherical Time Stop domains.
 * Uses a safe HEAD inject on shouldTickBlocksAt(BlockPos) instead of redirecting tickBlockEntities
 * so third-party optimization mods remain compatible.
 */
@Mixin(Level.class)
public abstract class TimeStopLevelBlockTickMixin {

    @Inject(method = "shouldTickBlocksAt(Lnet/minecraft/core/BlockPos;)Z", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$freezeBlockTicks(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        Level self = (Level) (Object) this;
        if (!self.isClientSide() && TimeStopSystem.isBlockPosFrozen(self, pos)) {
            cir.setReturnValue(false);
        }
    }
}
