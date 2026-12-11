package dev.twilightwonderland.combat.revolver.menu;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.item.RevolverBallisticsRenderer;
import dev.twilightwonderland.client.revolver.GunAttachmentClient;
import dev.twilightwonderland.combat.revolver.Cartridge;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

public final class GunAttachmentNetwork {
    private static final String VERSION = "3";
    private static final int MAX_CHOICE_ID = 16;
    private static final int MAX_VISUAL_RAYS = 12;
    static final String SELF = "self";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "gun_attachments"),
            () -> VERSION, VERSION::equals, VERSION::equals);

    public enum Status { PREPARED, FIRED, REJECTED }

    public record VisualRay(Vec3 end, @Nullable BlockPos hitBlock, @Nullable Direction hitFace, boolean hitEntity) {}

    public static void register() {
        serverPacket(0, OpenPacket.class, (packet, buf) -> buf.writeVarInt(packet.slot),
                buf -> new OpenPacket(buf.readVarInt()), (player, packet) -> {
                    RevolverControlServer.revoke(player);
                    GunAttachmentMenus.open(player, packet.slot);
                });
        serverPacket(1, WheelStartPacket.class, (packet, buf) -> {
            buf.writeLong(packet.request);
            buf.writeVarInt(packet.slot);
        }, buf -> new WheelStartPacket(buf.readLong(), buf.readVarInt()),
                (player, packet) -> RevolverControlServer.begin(player, packet.request, packet.slot));
        serverPacket(2, ChoicePacket.class, (packet, buf) -> {
            buf.writeLong(packet.request);
            buf.writeUtf(packet.choice, MAX_CHOICE_ID);
        }, buf -> new ChoicePacket(buf.readLong(), buf.readUtf(MAX_CHOICE_ID)),
                (player, packet) -> RevolverControlServer.choose(player, packet.request, packet.choice));
        serverPacket(3, ConfirmPacket.class, (packet, buf) -> {
            buf.writeLong(packet.request);
            buf.writeUUID(packet.token);
        }, buf -> new ConfirmPacket(buf.readLong(), buf.readUUID()),
                (player, packet) -> RevolverControlServer.confirm(player, packet.request, packet.token));
        serverPacket(4, CancelPacket.class, (packet, buf) -> buf.writeLong(packet.request),
                buf -> new CancelPacket(buf.readLong()), (player, packet) -> RevolverControlServer.cancel(player, packet.request));
        CHANNEL.messageBuilder(StatusPacket.class, 5, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(StatusPacket::encode).decoder(StatusPacket::decode).consumerMainThread(StatusPacket::handle).add();
        CHANNEL.messageBuilder(ShotVisualPacket.class, 6, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ShotVisualPacket::encode).decoder(ShotVisualPacket::decode).consumerMainThread(ShotVisualPacket::handle).add();
    }

    private static <T> void serverPacket(int id, Class<T> type, BiConsumer<T, FriendlyByteBuf> encode,
                                         Function<FriendlyByteBuf, T> decode, BiConsumer<ServerPlayer, T> handle) {
        CHANNEL.messageBuilder(type, id, NetworkDirection.PLAY_TO_SERVER)
                .encoder(encode).decoder(decode).consumerMainThread((packet, supplier) -> {
                    ServerPlayer player = supplier.get().getSender();
                    if (player != null) handle.accept(player, packet);
                }).add();
    }

    public static void sendOpenRequest(int selectedHotbarIndex) {
        CHANNEL.sendToServer(new OpenPacket(selectedHotbarIndex));
    }

    public static void sendWheelStart(long request, int slot) {
        CHANNEL.sendToServer(new WheelStartPacket(request, slot));
    }

    public static void sendCartridgeChoice(long request, Cartridge cartridge) {
        CHANNEL.sendToServer(new ChoicePacket(request, cartridge.id()));
    }

    public static void sendPrepareSelf(long request) {
        CHANNEL.sendToServer(new ChoicePacket(request, SELF));
    }

    public static void sendSelfConfirmation(long request, UUID token) {
        CHANNEL.sendToServer(new ConfirmPacket(request, token));
    }

    public static void sendCancel(long request) {
        CHANNEL.sendToServer(new CancelPacket(request));
    }

    public static void sendShotVisual(Player shooter, boolean rightArm, Cartridge cartridge,
                                      Vec3 muzzle, List<VisualRay> rays) {
        if (rays.isEmpty() || shooter.level().isClientSide()) return;
        List<VisualRay> clipped = rays.size() > MAX_VISUAL_RAYS ? rays.subList(0, MAX_VISUAL_RAYS) : rays;
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> shooter),
                new ShotVisualPacket(shooter.getId(), rightArm, cartridge, muzzle, List.copyOf(clipped)));
    }

    static void sendStatus(ServerPlayer player, long request, Status status, UUID token) {
        if (player.connection != null && player.connection.connection.isConnected()) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new StatusPacket(request, status, token));
        }
    }

    private record OpenPacket(int slot) {}
    private record WheelStartPacket(long request, int slot) {}
    private record ChoicePacket(long request, String choice) {}
    private record ConfirmPacket(long request, UUID token) {}
    private record CancelPacket(long request) {}

    private record StatusPacket(long request, Status status, UUID token) {
        static void encode(StatusPacket packet, FriendlyByteBuf buf) {
            buf.writeLong(packet.request);
            buf.writeEnum(packet.status);
            if (packet.status == Status.PREPARED) buf.writeUUID(packet.token);
        }

        static StatusPacket decode(FriendlyByteBuf buf) {
            long request = buf.readLong();
            Status status = buf.readEnum(Status.class);
            return new StatusPacket(request, status, status == Status.PREPARED ? buf.readUUID() : null);
        }

        static void handle(StatusPacket packet, Supplier<NetworkEvent.Context> ignored) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> GunAttachmentClient.receiveStatus(packet.request, packet.status, packet.token));
        }
    }

    private record ShotVisualPacket(int shooterId, boolean rightArm, Cartridge cartridge,
                                    Vec3 muzzle, List<VisualRay> rays) {
        static void encode(ShotVisualPacket packet, FriendlyByteBuf buf) {
            buf.writeVarInt(packet.shooterId);
            buf.writeBoolean(packet.rightArm);
            buf.writeEnum(packet.cartridge);
            buf.writeDouble(packet.muzzle.x);
            buf.writeDouble(packet.muzzle.y);
            buf.writeDouble(packet.muzzle.z);
            buf.writeVarInt(packet.rays.size());
            for (VisualRay ray : packet.rays) {
                buf.writeDouble(ray.end().x);
                buf.writeDouble(ray.end().y);
                buf.writeDouble(ray.end().z);
                buf.writeBoolean(ray.hitBlock() != null && ray.hitFace() != null);
                if (ray.hitBlock() != null && ray.hitFace() != null) {
                    buf.writeBlockPos(ray.hitBlock());
                    buf.writeEnum(ray.hitFace());
                }
                buf.writeBoolean(ray.hitEntity());
            }
        }

        static ShotVisualPacket decode(FriendlyByteBuf buf) {
            int shooterId = buf.readVarInt();
            boolean rightArm = buf.readBoolean();
            Cartridge cartridge = buf.readEnum(Cartridge.class);
            Vec3 muzzle = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            int count = Math.min(buf.readVarInt(), MAX_VISUAL_RAYS);
            List<VisualRay> rays = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                Vec3 end = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
                BlockPos pos = null;
                Direction face = null;
                if (buf.readBoolean()) {
                    pos = buf.readBlockPos();
                    face = buf.readEnum(Direction.class);
                }
                boolean hitEntity = buf.readBoolean();
                rays.add(new VisualRay(end, pos, face, hitEntity));
            }
            return new ShotVisualPacket(shooterId, rightArm, cartridge, muzzle, rays);
        }

        static void handle(ShotVisualPacket packet, Supplier<NetworkEvent.Context> ignored) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    RevolverBallisticsRenderer.onShot(packet.shooterId, packet.rightArm,
                            packet.cartridge, packet.muzzle, packet.rays));
        }
    }

    private GunAttachmentNetwork() {}
}
