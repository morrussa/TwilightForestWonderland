package dev.twilightwonderland.guillotine;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.guillotine.GuillotineCinematicClient;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;
import java.util.function.Supplier;

public final class GuillotineNetwork {
    private static final String VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(TwilightWonderland.MOD_ID, "guillotine"),
            () -> VERSION, VERSION::equals, VERSION::equals);

    public static void register() {
        CHANNEL.registerMessage(0, StartCinematic.class, StartCinematic::encode, StartCinematic::decode,
                StartCinematic::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(1, WakeUp.class, WakeUp::encode, WakeUp::decode,
                WakeUp::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(2, AbortCinematic.class, AbortCinematic::encode, AbortCinematic::decode,
                AbortCinematic::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(3, QuickBlink.class, QuickBlink::encode, QuickBlink::decode,
                QuickBlink::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void startCinematic(ServerPlayer player, BlockPos core, Direction facing,
                                      Vec3 startEye, float startYaw, float startPitch) {
        if (player.connection != null) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                    new StartCinematic(core, facing, startEye.x, startEye.y, startEye.z, startYaw, startPitch));
        }
    }

    public static void wakeUp(ServerPlayer player) {
        if (player.connection != null) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new WakeUp());
        }
    }

    public static void abort(ServerPlayer player) {
        if (player.connection != null) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new AbortCinematic());
        }
    }

    public static void quickBlink(ServerPlayer player) {
        if (player.connection != null) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new QuickBlink());
        }
    }

    private record StartCinematic(BlockPos core, Direction facing, double ex, double ey, double ez,
                                  float startYaw, float startPitch) {
        private void encode(FriendlyByteBuf buf) {
            buf.writeBlockPos(core);
            buf.writeByte(facing.get2DDataValue());
            buf.writeDouble(ex);
            buf.writeDouble(ey);
            buf.writeDouble(ez);
            buf.writeFloat(startYaw);
            buf.writeFloat(startPitch);
        }

        private static StartCinematic decode(FriendlyByteBuf buf) {
            return new StartCinematic(
                    buf.readBlockPos(),
                    Direction.from2DDataValue(buf.readByte()),
                    buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readFloat(), buf.readFloat());
        }

        private void handle(Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context ctx = supplier.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> GuillotineCinematicClient.startFirstTime(
                            core, facing, new Vec3(ex, ey, ez), startYaw, startPitch)));
            ctx.setPacketHandled(true);
        }
    }

    private record WakeUp() {
        private void encode(FriendlyByteBuf buf) {}
        private static WakeUp decode(FriendlyByteBuf buf) { return new WakeUp(); }
        private void handle(Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context ctx = supplier.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> GuillotineCinematicClient::beginOverworldWakeUp));
            ctx.setPacketHandled(true);
        }
    }

    private record AbortCinematic() {
        private void encode(FriendlyByteBuf buf) {}
        private static AbortCinematic decode(FriendlyByteBuf buf) { return new AbortCinematic(); }
        private void handle(Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context ctx = supplier.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> GuillotineCinematicClient::abort));
            ctx.setPacketHandled(true);
        }
    }

    private record QuickBlink() {
        private void encode(FriendlyByteBuf buf) {}
        private static QuickBlink decode(FriendlyByteBuf buf) { return new QuickBlink(); }
        private void handle(Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context ctx = supplier.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> GuillotineCinematicClient::startQuickBlink));
            ctx.setPacketHandled(true);
        }
    }

    private GuillotineNetwork() {}
}
