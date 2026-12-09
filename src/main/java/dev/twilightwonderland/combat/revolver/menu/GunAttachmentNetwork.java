package dev.twilightwonderland.combat.revolver.menu;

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

public final class GunAttachmentNetwork {
    private static final String VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "gun_attachments"),
            () -> VERSION, VERSION::equals, VERSION::equals);

    public static void register() {
        CHANNEL.registerMessage(0, OpenPacket.class, OpenPacket::encode, OpenPacket::decode, OpenPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    public static void sendOpenRequest(int selectedHotbarIndex) {
        CHANNEL.sendToServer(new OpenPacket(selectedHotbarIndex));
    }

    private record OpenPacket(int hotbarSlot) {
        static void encode(OpenPacket packet, FriendlyByteBuf buf) {
            buf.writeVarInt(packet.hotbarSlot);
        }

        static OpenPacket decode(FriendlyByteBuf buf) {
            return new OpenPacket(buf.readVarInt());
        }

        static void handle(OpenPacket packet, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                if (player != null) GunAttachmentMenus.open(player, packet.hotbarSlot);
            });
            context.setPacketHandled(true);
        }
    }

    private GunAttachmentNetwork() {}
}
