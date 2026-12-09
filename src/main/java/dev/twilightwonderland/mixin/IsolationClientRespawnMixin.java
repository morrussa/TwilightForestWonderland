package dev.twilightwonderland.mixin;

import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.client.isolation.IsolationClient;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Force vanilla's full client-world replacement when only the server-side branch changed. */
@Mixin(ClientPacketListener.class)
public abstract class IsolationClientRespawnMixin {
    @Redirect(method = "handleRespawn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;dimension()Lnet/minecraft/resources/ResourceKey;"))
    private ResourceKey<Level> isolation$replaceWorld(Level old, ClientboundRespawnPacket packet) {
        return IsolationClient.resetPending() && WonderlandLevels.isWonderland(old)
                && WonderlandLevels.KEY.equals(packet.getDimension()) ? Level.OVERWORLD : old.dimension();
    }
    @Inject(method = "handleRespawn", at = @At("TAIL"))
    private void isolation$resetFinished(ClientboundRespawnPacket packet, CallbackInfo ci) { IsolationClient.completed(); }
    @Inject(method = "onDisconnect", at = @At("HEAD"))
    private void isolation$disconnect(net.minecraft.network.chat.Component reason, CallbackInfo ci) { IsolationClient.completed(); }
}
