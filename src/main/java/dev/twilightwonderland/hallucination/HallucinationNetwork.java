package dev.twilightwonderland.hallucination;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.hallucination.ClientHallucinationState;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;
import java.util.function.Supplier;

/**
 * Strictly per-player network channel syncing personal hallucination, sedation, and phase-invulnerability
 * state exclusively to the afflicted player.
 */
public final class HallucinationNetwork {
    private static final String VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(TwilightWonderland.MOD_ID, "hallucination"),
            () -> VERSION, VERSION::equals, VERSION::equals);

    public static void register() {
        CHANNEL.registerMessage(0, SyncPacket.class, SyncPacket::encode, SyncPacket::decode,
                SyncPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void send(ServerPlayer player, SyncPacket packet) {
        if (player != null && player.connection != null) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
        }
    }

    public record SyncPacket(
            int activeTier,
            int rawTier,
            boolean rewinding,
            int sedationTicks,
            boolean strongSedation,
            int phaseInvulnTicks,
            int featureFlags,
            int hostileMinStage,
            float intensity,
            boolean clearNow
    ) {
        static void encode(SyncPacket msg, FriendlyByteBuf buf) {
            buf.writeVarInt(msg.activeTier);
            buf.writeVarInt(msg.rawTier);
            buf.writeBoolean(msg.rewinding);
            buf.writeVarInt(msg.sedationTicks);
            buf.writeBoolean(msg.strongSedation);
            buf.writeVarInt(msg.phaseInvulnTicks);
            buf.writeVarInt(msg.featureFlags);
            buf.writeVarInt(msg.hostileMinStage);
            buf.writeFloat(msg.intensity);
            buf.writeBoolean(msg.clearNow);
        }

        static SyncPacket decode(FriendlyByteBuf buf) {
            return new SyncPacket(
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readBoolean(),
                    buf.readVarInt(),
                    buf.readBoolean(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readFloat(),
                    buf.readBoolean()
            );
        }

        static void handle(SyncPacket msg, Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context ctx = supplier.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientHallucinationState.applySync(msg)));
            ctx.setPacketHandled(true);
        }
    }

    private HallucinationNetwork() {}
}
