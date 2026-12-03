package dev.twilightwonderland.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import twilightforest.world.NoReturnTeleporter;
import twilightforest.world.TFTeleporter;
import twilightforest.world.registration.TFGenerationSettings;

@Mixin(value = NoReturnTeleporter.class, remap = false)
public abstract class NoReturnTeleporterMixin extends TFTeleporter {
    protected NoReturnTeleporterMixin(boolean locked) {
        super(locked);
    }

    @Inject(method = "makePortalAt", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$useConfiguredReturn(
            Level world, BlockPos pos, CallbackInfoReturnable<BlockPos> cir) {
        if (world.dimension().equals(TFGenerationSettings.DIMENSION_KEY)) {
            // Route special entry paths through the same generation policy as ordinary portals.
            cir.setReturnValue(super.makePortalAt(world, pos));
        }
    }
}
