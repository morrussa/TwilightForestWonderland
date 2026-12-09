package dev.twilightwonderland.mixin;

import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.isolation.*;
import net.minecraft.server.level.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
public abstract class IsolationTransferMixin {
    @Inject(method = "teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDFF)V",
            at = @At(value = "NEW", target = "net/minecraft/network/protocol/game/ClientboundRespawnPacket"))
    private void isolation$beforeRespawn(ServerLevel destination, double x, double y, double z,
                                         float yaw, float pitch, CallbackInfo ci) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        ServerLevel source = player.serverLevel();
        if (source != destination && WonderlandLevels.isWonderland(source) && WonderlandLevels.isWonderland(destination)
                && (source instanceof ForkLevel || destination instanceof ForkLevel))
            IsolationNetwork.beforeTransfer(player);
    }
    @Inject(method = "teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDFF)V", at = @At("TAIL"))
    private void isolation$afterTransfer(ServerLevel destination, double x, double y, double z,
                                        float yaw, float pitch, CallbackInfo ci) {
        IsolationService.teleported((ServerPlayer) (Object) this);
    }
}
