package dev.twilightwonderland.scale;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

public final class PlayerScaleNetwork {
    private static final String VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(TwilightWonderland.MOD_ID, "scale"),
            () -> VERSION, VERSION::equals, VERSION::equals);

    public static void register() {
        CHANNEL.registerMessage(0, ScaleSyncPacket.class, ScaleSyncPacket::encode, ScaleSyncPacket::decode,
                ScaleSyncPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void syncToTrackingAndSelf(ServerPlayer player, float scale) {
        if (player.connection == null) return;
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                new ScaleSyncPacket(player.getUUID(), scale));
    }

    public static void syncToViewer(ServerPlayer viewer, UUID targetId, float scale) {
        if (viewer.connection == null) return;
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> viewer),
                new ScaleSyncPacket(targetId, scale));
    }

    public record ScaleSyncPacket(UUID playerId, float scale) {
        static void encode(ScaleSyncPacket msg, FriendlyByteBuf buf) {
            buf.writeUUID(msg.playerId);
            buf.writeFloat(msg.scale);
        }

        static ScaleSyncPacket decode(FriendlyByteBuf buf) {
            return new ScaleSyncPacket(buf.readUUID(), Mth.clamp(buf.readFloat(), 0.25F, 2.5F));
        }

        static void handle(ScaleSyncPacket msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
                PlayerScaleState.setClientScale(msg.playerId, msg.scale);
                Minecraft mc = Minecraft.getInstance();
                if (mc.level != null) {
                    Player target = mc.level.getPlayerByUUID(msg.playerId);
                    if (target != null) {
                        target.refreshDimensions();
                    }
                }
            }));
            ctx.get().setPacketHandled(true);
        }
    }

    private PlayerScaleNetwork() {}
}
