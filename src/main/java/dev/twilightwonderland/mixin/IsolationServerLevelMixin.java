package dev.twilightwonderland.mixin;

import dev.twilightwonderland.isolation.IsolationAccess;
import dev.twilightwonderland.isolation.IsolationArea;
import dev.twilightwonderland.isolation.IsolationNetwork;
import dev.twilightwonderland.isolation.IsolationService;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import net.minecraft.world.level.levelgen.structure.StructureCheck;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.annotation.Nullable;

@Mixin(ServerLevel.class)
public abstract class IsolationServerLevelMixin implements IsolationAccess.Level {
    @Shadow @Final private PersistentEntitySectionManager<Entity> entityManager;
    @Shadow @Final private StructureCheck structureCheck;

    @Override public PersistentEntitySectionManager<Entity> isolation$entities() { return entityManager; }
    @Override public void isolation$clearStructureCache(IsolationArea area) { ((IsolationAccess.StructureCache) structureCheck).isolation$clear(area); }

    @Inject(method = "levelEvent", at = @At("HEAD"), cancellable = true)
    private void isolation$localLevelEvent(@Nullable Player except, int type, BlockPos pos, int data, CallbackInfo ci) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (!IsolationService.managedDimension(self)) return;
        IsolationNetwork.broadcastNearby(self, except, pos.getX(), pos.getY(), pos.getZ(), 64.0D,
                new ClientboundLevelEventPacket(type, pos, data, false));
        ci.cancel();
    }

    @Inject(method = "globalLevelEvent", at = @At("HEAD"), cancellable = true)
    private void isolation$localGlobalEvent(int type, BlockPos pos, int data, CallbackInfo ci) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (!IsolationService.managedDimension(self)) return;
        Packet<?> packet = new ClientboundLevelEventPacket(type, pos, data, true);
        self.players().forEach(player -> player.connection.send(packet));
        ci.cancel();
    }

    @Redirect(method = {
            "playSeededSound(Lnet/minecraft/world/entity/player/Player;DDDLnet/minecraft/core/Holder;Lnet/minecraft/sounds/SoundSource;FFJ)V",
            "playSeededSound(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/core/Holder;Lnet/minecraft/sounds/SoundSource;FFJ)V",
            "runBlockEvents"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;broadcast(Lnet/minecraft/world/entity/player/Player;DDDDLnet/minecraft/resources/ResourceKey;Lnet/minecraft/network/protocol/Packet;)V"))
    private void isolation$localBroadcast(PlayerList list, Player except, double x, double y, double z,
                                           double radius, ResourceKey<Level> dimension, Packet<?> packet) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (!IsolationService.managedDimension(self)) { list.broadcast(except, x, y, z, radius, dimension, packet); return; }
        IsolationNetwork.broadcastNearby(self, except, x, y, z, radius, packet);
    }

    @Redirect(method = "advanceWeatherCycle", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;broadcastAll(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/resources/ResourceKey;)V"))
    private void isolation$localWeather(PlayerList list, Packet<?> packet, ResourceKey<Level> dimension) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (!IsolationService.managedDimension(self)) list.broadcastAll(packet, dimension);
        else self.players().forEach(player -> player.connection.send(packet));
    }
}
