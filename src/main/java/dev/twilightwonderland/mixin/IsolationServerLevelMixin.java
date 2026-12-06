package dev.twilightwonderland.mixin;

import dev.twilightwonderland.isolation.*;
import net.minecraft.network.protocol.Packet;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.*;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import net.minecraft.world.level.levelgen.structure.StructureCheck;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(ServerLevel.class)
public abstract class IsolationServerLevelMixin implements IsolationAccess.Level {
    @Shadow @Final private PersistentEntitySectionManager<Entity> entityManager;
    @Shadow @Final private StructureCheck structureCheck;
    @Override public PersistentEntitySectionManager<Entity> isolation$entities() { return entityManager; }
    @Override public void isolation$clearStructureCache(IsolationArea area) { ((IsolationAccess.StructureCache) structureCheck).isolation$clear(area); }

    @Redirect(method = {
            "playSeededSound(Lnet/minecraft/world/entity/player/Player;DDDLnet/minecraft/core/Holder;Lnet/minecraft/sounds/SoundSource;FFJ)V",
            "playSeededSound(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/core/Holder;Lnet/minecraft/sounds/SoundSource;FFJ)V",
            "levelEvent", "runBlockEvents"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;broadcast(Lnet/minecraft/world/entity/player/Player;DDDDLnet/minecraft/resources/ResourceKey;Lnet/minecraft/network/protocol/Packet;)V"))
    private void isolation$localBroadcast(PlayerList list, Player except, double x, double y, double z,
                                           double radius, ResourceKey<Level> dimension, Packet<?> packet) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (!IsolationService.managedDimension(self)) { list.broadcast(except, x, y, z, radius, dimension, packet); return; }
        for (ServerPlayer player : self.players())
            if (player != except && player.distanceToSqr(x, y, z) < radius * radius) player.connection.send(packet);
    }
    @Redirect(method = "globalLevelEvent", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;broadcastAll(Lnet/minecraft/network/protocol/Packet;)V"))
    private void isolation$localGlobalEvent(PlayerList list, Packet<?> packet) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (!IsolationService.managedDimension(self)) list.broadcastAll(packet);
        else self.players().forEach(player -> player.connection.send(packet));
    }
    @Redirect(method = "advanceWeatherCycle", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;broadcastAll(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/resources/ResourceKey;)V"))
    private void isolation$localWeather(PlayerList list, Packet<?> packet, ResourceKey<Level> dimension) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (!IsolationService.managedDimension(self)) list.broadcastAll(packet, dimension);
        else self.players().forEach(player -> player.connection.send(packet));
    }
}
