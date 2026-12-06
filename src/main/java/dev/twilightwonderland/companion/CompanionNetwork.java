package dev.twilightwonderland.companion;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;
import java.util.function.Supplier;

public final class CompanionNetwork {
    private static final String VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(TwilightWonderland.MOD_ID, "companion"),
            () -> VERSION, VERSION::equals, VERSION::equals);

    public static void register() {
        CHANNEL.registerMessage(0, WatchKeyPacket.class, WatchKeyPacket::encode, WatchKeyPacket::decode,
                WatchKeyPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    public static void sendWatchKey(boolean cycleTask) {
        CHANNEL.sendToServer(new WatchKeyPacket(cycleTask));
    }

    public record WatchKeyPacket(boolean cycleTask) {
        static void encode(WatchKeyPacket msg, FriendlyByteBuf buf) {
            buf.writeBoolean(msg.cycleTask);
        }

        static WatchKeyPacket decode(FriendlyByteBuf buf) {
            return new WatchKeyPacket(buf.readBoolean());
        }

        static void handle(WatchKeyPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> {
                ServerPlayer player = ctx.getSender();
                if (player == null) return;
                if (!SevenCursesWatch.isEquipped(player)) return;
                if (msg.cycleTask) {
                    CompanionVessel.cycleTask(player, null);
                } else {
                    if (CompanionVessel.active(player) != null) {
                        CompanionVessel.recall(player, false);
                    } else {
                        CompanionVessel.manifest(player, null);
                    }
                }
            });
            ctx.setPacketHandled(true);
        }
    }

    private CompanionNetwork() {}
}
