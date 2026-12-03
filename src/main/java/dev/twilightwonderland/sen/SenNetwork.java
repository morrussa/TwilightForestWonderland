package dev.twilightwonderland.sen;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;
import java.util.function.Supplier;

public final class SenNetwork {
    private static final String VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(TwilightWonderland.MOD_ID, "sen"), () -> VERSION, VERSION::equals, VERSION::equals);

    public static void register() {
        CHANNEL.registerMessage(0, SenPacket.class, SenPacket::encode, SenPacket::decode, SenPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void send(ServerPlayer player, int value) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new SenPacket(value));
    }

    private record SenPacket(int value) {
        private void encode(FriendlyByteBuf buffer) {
            buffer.writeVarInt(value);
        }

        private static SenPacket decode(FriendlyByteBuf buffer) {
            return new SenPacket(Mth.clamp(buffer.readVarInt(), 0, 100));
        }

        private void handle(Supplier<NetworkEvent.Context> context) {
            context.get().enqueueWork(() -> ClientSen.update(value));
            context.get().setPacketHandled(true);
        }
    }

    private SenNetwork() {
    }
}
