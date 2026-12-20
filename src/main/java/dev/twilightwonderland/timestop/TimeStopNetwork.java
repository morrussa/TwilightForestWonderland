package dev.twilightwonderland.timestop;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.companion.ClientRabbitBodyState;
import dev.twilightwonderland.client.timestop.ClientTimeStopState;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

public final class TimeStopNetwork {
    private static final String VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(TwilightWonderland.MOD_ID, "timestop"),
            () -> VERSION, VERSION::equals, VERSION::equals);

    public static void register() {
        int id = 0;
        CHANNEL.registerMessage(id++, SyncZonesPacket.class, SyncZonesPacket::encode, SyncZonesPacket::decode,
                SyncZonesPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id, CastAnimPacket.class, CastAnimPacket::encode, CastAnimPacket::decode,
                CastAnimPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void broadcastSceneZones(ServerLevel level, List<ZoneSnapshot> zones) {
        var packet = CHANNEL.toVanillaPacket(new SyncZonesPacket(level.dimension().location(), zones),
                NetworkDirection.PLAY_TO_CLIENT);
        for (ServerPlayer player : level.players()) {
            if (player.serverLevel() == level && !(player instanceof FakePlayer) && player.connection != null) {
                player.connection.send(packet);
            }
        }
    }

    public static void sendZonesToPlayer(ServerPlayer player, ResourceLocation dimId, List<ZoneSnapshot> zones) {
        if (player instanceof FakePlayer || player.connection == null
                || !player.connection.connection.isConnected()) return;
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new SyncZonesPacket(dimId, zones));
    }

    public static void broadcastCastAnim(ServerPlayer caster) {
        if (caster instanceof FakePlayer) return;
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> caster),
                new CastAnimPacket(caster.getUUID(), 18));
    }

    public record ZoneSnapshot(UUID ownerId, double x, double y, double z, double radius,
                               int remainingTicks, int maxTicks) {}

    record SyncZonesPacket(ResourceLocation dimensionId, List<ZoneSnapshot> zones) {
        static void encode(SyncZonesPacket msg, FriendlyByteBuf buf) {
            buf.writeResourceLocation(msg.dimensionId);
            buf.writeVarInt(msg.zones.size());
            for (ZoneSnapshot z : msg.zones) {
                buf.writeUUID(z.ownerId());
                buf.writeDouble(z.x());
                buf.writeDouble(z.y());
                buf.writeDouble(z.z());
                buf.writeDouble(z.radius());
                buf.writeVarInt(z.remainingTicks());
                buf.writeVarInt(z.maxTicks());
            }
        }

        static SyncZonesPacket decode(FriendlyByteBuf buf) {
            ResourceLocation dim = buf.readResourceLocation();
            int count = buf.readVarInt();
            List<ZoneSnapshot> list = new ArrayList<>(Math.max(0, Math.min(count, 64)));
            for (int i = 0; i < count; i++) {
                list.add(new ZoneSnapshot(buf.readUUID(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                        buf.readDouble(), buf.readVarInt(), buf.readVarInt()));
            }
            return new SyncZonesPacket(dim, list);
        }

        static void handle(SyncZonesPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientTimeStopState.syncZones(msg.dimensionId, msg.zones)));
            ctx.setPacketHandled(true);
        }
    }

    record CastAnimPacket(UUID casterId, int ticks) {
        static void encode(CastAnimPacket msg, FriendlyByteBuf buf) {
            buf.writeUUID(msg.casterId);
            buf.writeVarInt(msg.ticks);
        }

        static CastAnimPacket decode(FriendlyByteBuf buf) {
            return new CastAnimPacket(buf.readUUID(), buf.readVarInt());
        }

        static void handle(CastAnimPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientRabbitBodyState.triggerTimeStopCastAnim(msg.casterId, msg.ticks)));
            ctx.setPacketHandled(true);
        }
    }

    private TimeStopNetwork() {}
}
