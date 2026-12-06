package dev.twilightwonderland.mixin;

import dev.twilightwonderland.isolation.IsolationService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(ServerPlayerGameMode.class)
public abstract class IsolationPlayerBreakMixin {
    @Shadow protected ServerLevel level;
    @Shadow @Final protected ServerPlayer player;
    @Redirect(method = "removeBlock", remap = false, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;onDestroyedByPlayer(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/player/Player;ZLnet/minecraft/world/level/material/FluidState;)Z",
            remap = false))
    private boolean isolation$confirmedBreak(BlockState state, net.minecraft.world.level.Level world, BlockPos pos,
                                               net.minecraft.world.entity.player.Player actor, boolean harvest, FluidState fluid) {
        boolean removed = state.onDestroyedByPlayer(world, pos, actor, harvest, fluid);
        if (removed) IsolationService.broken(player, pos, state);
        return removed;
    }
}
