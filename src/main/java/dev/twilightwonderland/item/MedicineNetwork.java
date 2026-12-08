package dev.twilightwonderland.item;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.firstperson.FirstPersonController;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;
import java.util.function.Supplier;

public final class MedicineNetwork {
    private static final String VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(TwilightWonderland.MOD_ID, "medicine"), () -> VERSION, VERSION::equals, VERSION::equals);

    public static void register() {
        CHANNEL.registerMessage(0, Finished.class, Finished::encode, Finished::decode, Finished::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void finished(ServerPlayer player, boolean suppressed, boolean injection) {
        if (player.connection != null) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Finished(suppressed, injection));
        }
    }

    private record Finished(boolean suppressed, boolean injection) {
        private void encode(FriendlyByteBuf buf) {
            buf.writeBoolean(suppressed);
            buf.writeBoolean(injection);
        }

        private static Finished decode(FriendlyByteBuf buf) {
            return new Finished(buf.readBoolean(), buf.readBoolean());
        }

        private void handle(Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context context = supplier.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> FirstPersonController.medicineFinished(suppressed, injection)));
            context.setPacketHandled(true);
        }
    }

    private MedicineNetwork() {}
}
