package dev.twilightwonderland.lake;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.lake.PastRabbitStrangleCinematicClient;
import dev.twilightwonderland.client.lake.PastWatchClient;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Past Rabbit ("23:59") cinematic and rusted watch synchronization.
 */
public final class PastRabbitNetwork {
    private static final String VERSION = "2";

    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "past_rabbit"),
            () -> VERSION, VERSION::equals, VERSION::equals);

    public static void register() {
        CHANNEL.messageBuilder(StartStranglePacket.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(StartStranglePacket::encode)
                .decoder(StartStranglePacket::decode)
                .consumerMainThread(StartStranglePacket::handle)
                .add();
        CHANNEL.messageBuilder(AbortStranglePacket.class, 1, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(AbortStranglePacket::encode)
                .decoder(AbortStranglePacket::decode)
                .consumerMainThread(AbortStranglePacket::handle)
                .add();
        CHANNEL.messageBuilder(ToggleRewind.class, 2, NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> {})
                .decoder(buf -> new ToggleRewind())
                .consumerMainThread((msg, ctx) -> {
                    ServerPlayer sender = ctx.get().getSender();
                    if (sender != null) PastWatchRewind.toggle(sender);
                }).add();
        CHANNEL.messageBuilder(RewindCue.class, 3, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(RewindCue::encode)
                .decoder(RewindCue::decode)
                .consumerMainThread((msg, ctx) -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                        () -> () -> PastWatchClient.sync(msg.id, msg.target, msg.owner, msg.path)))
                .add();
    }

    private record ToggleRewind() {}

    public static void requestRewind() {
        CHANNEL.sendToServer(new ToggleRewind());
    }

    static void rewind(Entity target, ServerPlayer owner, Collection<WatchTrail.Frame> path) {
        var msg = new RewindCue(target.getId(), target.getUUID(), owner.getUUID(),
                path.stream().map(WatchTrail.Frame::pos).toList());
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> target), msg);
    }

    private record RewindCue(int id, UUID target, UUID owner, List<Vec3> path) {
        void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(id);
            buf.writeUUID(target);
            buf.writeUUID(owner);
            buf.writeCollection(path, (out, point) -> {
                out.writeDouble(point.x);
                out.writeDouble(point.y);
                out.writeDouble(point.z);
            });
        }

        static RewindCue decode(FriendlyByteBuf buf) {
            return new RewindCue(buf.readVarInt(), buf.readUUID(), buf.readUUID(),
                    buf.readList(in -> new Vec3(in.readDouble(), in.readDouble(), in.readDouble())));
        }
    }

    public static void sendStartStrangle(
            ServerPlayer player, int entityId, Vec3 anchorPos, float faceYaw, int durationTicks) {
        if (player instanceof FakePlayer || player.connection == null
                || !player.connection.connection.isConnected()) {
            return;
        }
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new StartStranglePacket(entityId, anchorPos.x, anchorPos.y, anchorPos.z, faceYaw, durationTicks));
    }

    public static void sendAbortStrangle(ServerPlayer player) {
        if (player instanceof FakePlayer || player.connection == null
                || !player.connection.connection.isConnected()) {
            return;
        }
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new AbortStranglePacket());
    }

    public record StartStranglePacket(
            int entityId,
            double anchorX,
            double anchorY,
            double anchorZ,
            float faceYaw,
            int durationTicks
    ) {
        public static void encode(StartStranglePacket msg, FriendlyByteBuf buf) {
            buf.writeVarInt(msg.entityId);
            buf.writeDouble(msg.anchorX);
            buf.writeDouble(msg.anchorY);
            buf.writeDouble(msg.anchorZ);
            buf.writeFloat(msg.faceYaw);
            buf.writeVarInt(msg.durationTicks);
        }

        public static StartStranglePacket decode(FriendlyByteBuf buf) {
            return new StartStranglePacket(
                    buf.readVarInt(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readFloat(),
                    Mth.clamp(buf.readVarInt(), 40, 400));
        }

        static void handle(StartStranglePacket msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> PastRabbitStrangleCinematicClient.start(
                            msg.entityId,
                            new Vec3(msg.anchorX, msg.anchorY, msg.anchorZ),
                            msg.faceYaw,
                            msg.durationTicks)));
            ctx.get().setPacketHandled(true);
        }
    }

    public record AbortStranglePacket() {
        public static void encode(AbortStranglePacket msg, FriendlyByteBuf buf) {}

        public static AbortStranglePacket decode(FriendlyByteBuf buf) {
            return new AbortStranglePacket();
        }

        static void handle(AbortStranglePacket msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> PastRabbitStrangleCinematicClient::abort));
            ctx.get().setPacketHandled(true);
        }
    }

    private PastRabbitNetwork() {}
}
