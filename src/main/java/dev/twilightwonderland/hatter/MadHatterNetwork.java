package dev.twilightwonderland.hatter;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.hatter.MadHatterDialogueScreen;
import dev.twilightwonderland.client.hatter.MadHatterTeaCinematicClient;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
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

public final class MadHatterNetwork {
    private static final String VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "mad_hatter"),
            () -> VERSION, VERSION::equals, VERSION::equals);

    public static void register() {
        int id = 0;
        CHANNEL.registerMessage(id++, OpenDialoguePacket.class, OpenDialoguePacket::encode, OpenDialoguePacket::decode,
                OpenDialoguePacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, DialogueActionPacket.class, DialogueActionPacket::encode, DialogueActionPacket::decode,
                DialogueActionPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, StartTeaScenePacket.class, StartTeaScenePacket::encode, StartTeaScenePacket::decode,
                StartTeaScenePacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void sendOpenDialogue(ServerPlayer player, OpenDialoguePacket packet) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }

    public static void sendAction(int entityId, MadHatterDialogue.Action action) {
        CHANNEL.sendToServer(new DialogueActionPacket(entityId, action));
    }

    public static void sendStartTeaScene(ServerPlayer player, MadHatterEntity hatter, boolean lowSen, int durationTicks) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new StartTeaScenePacket(
                hatter.getId(), hatter.getX(), hatter.getY(), hatter.getZ(), lowSen, durationTicks));
    }

    public record OpenDialoguePacket(
            int entityId,
            int bond,
            int level,
            boolean grappleClaimed,
            boolean broochClaimed,
            boolean lowSen,
            int giftCooldownSec,
            int teaCooldownSec,
            boolean hasGift,
            String giftName,
            Component speech,
            byte mood,
            boolean mayOpen
    ) {
        static void encode(OpenDialoguePacket msg, FriendlyByteBuf buf) {
            buf.writeVarInt(msg.entityId);
            buf.writeVarInt(msg.bond);
            buf.writeByte(msg.level);
            buf.writeBoolean(msg.grappleClaimed);
            buf.writeBoolean(msg.broochClaimed);
            buf.writeBoolean(msg.lowSen);
            buf.writeVarInt(msg.giftCooldownSec);
            buf.writeVarInt(msg.teaCooldownSec);
            buf.writeBoolean(msg.hasGift);
            buf.writeUtf(msg.giftName, 64);
            buf.writeComponent(msg.speech);
            buf.writeByte(msg.mood);
            buf.writeBoolean(msg.mayOpen);
        }

        static OpenDialoguePacket decode(FriendlyByteBuf buf) {
            return new OpenDialoguePacket(
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readByte(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readBoolean(),
                    buf.readUtf(64),
                    buf.readComponent(),
                    buf.readByte(),
                    buf.readBoolean()
            );
        }

        static void handle(OpenDialoguePacket msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    MadHatterDialogueScreen.receiveState(msg)));
            ctx.get().setPacketHandled(true);
        }
    }

    public record DialogueActionPacket(int entityId, MadHatterDialogue.Action action) {
        static void encode(DialogueActionPacket msg, FriendlyByteBuf buf) {
            buf.writeVarInt(msg.entityId);
            buf.writeEnum(msg.action);
        }

        static DialogueActionPacket decode(FriendlyByteBuf buf) {
            return new DialogueActionPacket(buf.readVarInt(), buf.readEnum(MadHatterDialogue.Action.class));
        }

        static void handle(DialogueActionPacket msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> {
                ServerPlayer player = ctx.get().getSender();
                if (player != null) {
                    MadHatterDialogue.handleAction(player, msg.entityId, msg.action);
                }
            });
            ctx.get().setPacketHandled(true);
        }
    }

    public record StartTeaScenePacket(int entityId, double x, double y, double z, boolean lowSen, int durationTicks) {
        static void encode(StartTeaScenePacket msg, FriendlyByteBuf buf) {
            buf.writeVarInt(msg.entityId);
            buf.writeDouble(msg.x);
            buf.writeDouble(msg.y);
            buf.writeDouble(msg.z);
            buf.writeBoolean(msg.lowSen);
            buf.writeVarInt(msg.durationTicks);
        }

        static StartTeaScenePacket decode(FriendlyByteBuf buf) {
            return new StartTeaScenePacket(
                    buf.readVarInt(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readBoolean(),
                    buf.readVarInt()
            );
        }

        static void handle(StartTeaScenePacket msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
                MadHatterDialogueScreen.closeForScene(msg.entityId);
                MadHatterTeaCinematicClient.start(msg.entityId, new Vec3(msg.x, msg.y, msg.z), msg.lowSen, msg.durationTicks);
            }));
            ctx.get().setPacketHandled(true);
        }
    }

    private MadHatterNetwork() {}
}
