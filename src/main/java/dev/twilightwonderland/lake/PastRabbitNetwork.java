package dev.twilightwonderland.lake;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.lake.PastRabbitStrangleCinematicClient;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.function.Supplier;

/**
 * Server-to-client cinematic synchronization channel for the Past Rabbit ("23:59")
 * vessel-hijack strangulation encounter.
 */
public final class PastRabbitNetwork {
    private static final String VERSION = "1";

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
