package dev.twilightwonderland.isolation;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;
import java.util.function.Supplier;

public final class IsolationNetwork {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(TwilightWonderland.MOD_ID, "isolation"), () -> "1", "1"::equals, "1"::equals);
    private record Reset() {
        static void encode(Reset packet, FriendlyByteBuf buf) {}
        static Reset decode(FriendlyByteBuf buf) { return new Reset(); }
        static void handle(Reset packet, Supplier<NetworkEvent.Context> supplier) {
            supplier.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> dev.twilightwonderland.client.isolation.IsolationClient.prepare()));
            supplier.get().setPacketHandled(true);
        }
    }
    public static void register() {
        CHANNEL.registerMessage(0, Reset.class, Reset::encode, Reset::decode, Reset::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    public static void beforeTransfer(ServerPlayer player) {
        player.connection.send(CHANNEL.toVanillaPacket(new Reset(), NetworkDirection.PLAY_TO_CLIENT));
    }
    private IsolationNetwork() {}
}
