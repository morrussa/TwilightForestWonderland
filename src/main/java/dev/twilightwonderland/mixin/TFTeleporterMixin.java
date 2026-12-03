package dev.twilightwonderland.mixin;

import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.portal.PortalKind;
import dev.twilightwonderland.portal.PortalShape;
import dev.twilightwonderland.portal.WonderlandPortalBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.PortalInfo;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import twilightforest.world.TFTeleporter;
import twilightforest.TFConfig;
import twilightforest.world.registration.TFGenerationSettings;

import java.util.function.Function;

@Mixin(value = TFTeleporter.class, remap = false)
public abstract class TFTeleporterMixin {
    @Shadow @Final
    private boolean locked;

    @Unique
    private BlockPos twilightWonderland$arrivalWithoutPortal;
    @Unique
    private PortalKind twilightWonderland$kind = PortalKind.RABBIT;

    @Inject(method = "getPortalInfo", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$checkReturn(
            Entity entity, ServerLevel destination, Function<ServerLevel, PortalInfo> fallback,
            CallbackInfoReturnable<PortalInfo> cir) {
        twilightWonderland$arrivalWithoutPortal = null;
        twilightWonderland$kind = PortalKind.from(entity.level().getBlockState(entity.blockPosition()));
        if (entity.level().dimension().equals(TFGenerationSettings.DIMENSION_KEY)
                && !destination.dimension().equals(TFGenerationSettings.DIMENSION_KEY)
                && !WonderlandConfig.ALLOW_RETURN_FROM_WONDERLAND.get()) {
            // Forge treats a null PortalInfo as a cancelled dimension transfer.
            cir.setReturnValue(null);
        }
    }

    @Inject(method = "makePortalAt", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$skipReturnPortal(
            Level world, BlockPos pos, CallbackInfoReturnable<BlockPos> cir) {
        if (world.dimension().equals(TFGenerationSettings.DIMENSION_KEY)
                && !WonderlandConfig.ALLOW_RETURN_FROM_WONDERLAND.get()) {
            twilightWonderland$arrivalWithoutPortal = pos.immutable();
            cir.setReturnValue(pos);
        } else {
            cir.setReturnValue(PortalShape.createReturn(world, pos, twilightWonderland$kind,
                    locked || !TFConfig.COMMON_CONFIG.shouldReturnPortalBeUsable.get()));
        }
    }

    @Inject(method = "isPortal", at = @At("HEAD"), cancellable = true)
    private static void twilightWonderland$recognizePortal(BlockState state, CallbackInfoReturnable<Boolean> cir) {
        if (state.getBlock() instanceof WonderlandPortalBlock) cir.setReturnValue(true);
    }

    @Redirect(method = "placeInExistingPortal", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;is(Lnet/minecraft/world/level/block/Block;)Z",
            remap = true))
    private static boolean twilightWonderland$validateCachedPortal(BlockState state, Block block) {
        return state.is(block) || state.getBlock() instanceof WonderlandPortalBlock;
    }

    @Inject(method = "isIdealForPortal", at = @At("HEAD"), cancellable = true)
    private static void twilightWonderland$checkWideLanding(ServerLevel level, BlockPos pos,
                                                           CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(PortalShape.canPlaceReturn(level, pos, true));
    }

    @Inject(method = "isOkayForPortal", at = @At("HEAD"), cancellable = true)
    private static void twilightWonderland$checkWideFallback(ServerLevel level, BlockPos pos,
                                                            CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(PortalShape.canPlaceReturn(level, pos, false));
    }

    @Inject(method = "getPortalInfo", at = @At("RETURN"), cancellable = true)
    private void twilightWonderland$keepArrivalWithoutPortal(
            Entity entity, ServerLevel destination, Function<ServerLevel, PortalInfo> fallback,
            CallbackInfoReturnable<PortalInfo> cir) {
        if (twilightWonderland$arrivalWithoutPortal != null) {
            // Without a portal to find, the upstream implementation falls back to source coordinates.
            cir.setReturnValue(new PortalInfo(
                    Vec3.atBottomCenterOf(twilightWonderland$arrivalWithoutPortal.above()),
                    Vec3.ZERO, entity.getYRot(), entity.getXRot()));
            twilightWonderland$arrivalWithoutPortal = null;
        }
    }
}
