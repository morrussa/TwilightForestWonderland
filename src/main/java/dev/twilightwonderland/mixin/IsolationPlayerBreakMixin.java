package dev.twilightwonderland.mixin;

import dev.twilightwonderland.isolation.IsolationService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Observes confirmed survival block removals via non-conflicting HEAD/RETURN injects
 * (instead of {@code @Redirect}) so third-party block-break mixins stay compatible in modpacks.
 */
@Mixin(ServerPlayerGameMode.class)
public abstract class IsolationPlayerBreakMixin {
    @Shadow protected ServerLevel level;
    @Shadow @Final protected ServerPlayer player;
    @Unique private final Deque<BlockState> isolation$pendingRemovedStates = new ArrayDeque<>(2);

    @Inject(method = "removeBlock", at = @At("HEAD"), remap = false)
    private void isolation$captureBeforeBreak(BlockPos pos, boolean canHarvest, CallbackInfoReturnable<Boolean> cir) {
        isolation$pendingRemovedStates.push(this.level.getBlockState(pos));
    }

    @Inject(method = "removeBlock", at = @At("RETURN"), remap = false)
    private void isolation$confirmedBreak(BlockPos pos, boolean canHarvest, CallbackInfoReturnable<Boolean> cir) {
        BlockState state = isolation$pendingRemovedStates.isEmpty() ? null : isolation$pendingRemovedStates.pop();
        if (cir.getReturnValueZ() && state != null) {
            IsolationService.broken(this.player, pos, state);
        }
    }
}
