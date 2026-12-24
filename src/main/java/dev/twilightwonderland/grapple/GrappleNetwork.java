package dev.twilightwonderland.grapple;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.grapple.GrappleClientState;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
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

public final class GrappleNetwork {
    private static final String VERSION = "3";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "grapple"),
            () -> VERSION, VERSION::equals, VERSION::equals);

    public enum ActionType {
        FIRE_OR_INTERACT,
        RELEASE_SWING,
        TOGGLE_MODE,
        CUT_SEAT
    }

    public static void register() {
        int id = 0;
        CHANNEL.registerMessage(id++, ActionPacket.class, ActionPacket::encode, ActionPacket::decode,
                ActionPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, SwingInputPacket.class, SwingInputPacket::encode, SwingInputPacket::decode,
                SwingInputPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, AdjustTetherPacket.class, AdjustTetherPacket::encode, AdjustTetherPacket::decode,
                AdjustTetherPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, SyncStatePacket.class, SyncStatePacket::encode, SyncStatePacket::decode,
                SyncStatePacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, HatterBondPacket.class, HatterBondPacket::encode, HatterBondPacket::decode,
                HatterBondPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void sendAction(ActionType action, InteractionHand hand, boolean sneak, boolean quickTrigger) {
        sendAction(action, hand, sneak, quickTrigger, 0);
    }

    public static void sendAction(ActionType action, InteractionHand hand, boolean sneak, boolean quickTrigger, int side) {
        CHANNEL.sendToServer(new ActionPacket(action, hand, sneak, quickTrigger, (byte) Integer.signum(side)));
    }

    public static void sendSwingInput(float strafe, float forward, boolean jumpPressed) {
        CHANNEL.sendToServer(new SwingInputPacket(strafe, forward, jumpPressed));
    }

    public static void sendAdjustTether(double delta) {
        CHANNEL.sendToServer(new AdjustTetherPacket(delta));
    }

    public static void syncHatterBond(ServerPlayer player, int bond) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new HatterBondPacket(bond));
    }

    public static void broadcastState(ServerPlayer player, GrappleManager.State st) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player), new SyncStatePacket(
                player.getId(),
                st.phase,
                st.mode,
                st.anchorPos.x,
                st.anchorPos.y,
                st.anchorPos.z,
                st.anchorFace,
                st.ropeLength,
                st.maxTetherLength,
                st.cooldownTicks,
                st.maxCooldownTicks,
                st.rightArm,
                st.tension
        ));
    }

    // ── Packets ──

    // Owner only: aim prediction needs the perk before the very first grapple, even when idle.
    public record HatterBondPacket(int bond) {
        static void encode(HatterBondPacket msg, FriendlyByteBuf buf) {
            buf.writeVarInt(msg.bond);
        }

        static HatterBondPacket decode(FriendlyByteBuf buf) {
            return new HatterBondPacket(buf.readVarInt());
        }

        static void handle(HatterBondPacket msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    GrappleClientState.applyHatterBond(msg.bond)));
            ctx.get().setPacketHandled(true);
        }
    }

    public record ActionPacket(ActionType action, InteractionHand hand, boolean sneak, boolean quickTrigger, byte side) {
        static void encode(ActionPacket msg, FriendlyByteBuf buf) {
            buf.writeEnum(msg.action);
            buf.writeEnum(msg.hand);
            buf.writeBoolean(msg.sneak);
            buf.writeBoolean(msg.quickTrigger);
            buf.writeByte(msg.side);
        }

        static ActionPacket decode(FriendlyByteBuf buf) {
            return new ActionPacket(
                    buf.readEnum(ActionType.class),
                    buf.readEnum(InteractionHand.class),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readByte()
            );
        }

        static void handle(ActionPacket msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> {
                ServerPlayer player = ctx.get().getSender();
                if (player == null) return;
                switch (msg.action) {
                    case FIRE_OR_INTERACT -> GrappleManager.handleFireOrInteract(player, msg.hand, msg.sneak, msg.quickTrigger, msg.side);
                    case RELEASE_SWING -> GrappleManager.handleReleaseSwing(player);
                    case TOGGLE_MODE -> GrappleManager.handleToggleMode(player, msg.hand);
                    case CUT_SEAT -> GrappleManager.handleCutSeat(player);
                }
            });
            ctx.get().setPacketHandled(true);
        }
    }

    public record SwingInputPacket(float strafe, float forward, boolean jumpPressed) {
        static void encode(SwingInputPacket msg, FriendlyByteBuf buf) {
            buf.writeFloat(msg.strafe);
            buf.writeFloat(msg.forward);
            buf.writeBoolean(msg.jumpPressed);
        }

        static SwingInputPacket decode(FriendlyByteBuf buf) {
            return new SwingInputPacket(buf.readFloat(), buf.readFloat(), buf.readBoolean());
        }

        static void handle(SwingInputPacket msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> {
                ServerPlayer player = ctx.get().getSender();
                if (player != null) {
                    GrappleManager.handleSwingInput(player, msg.strafe, msg.forward, msg.jumpPressed);
                }
            });
            ctx.get().setPacketHandled(true);
        }
    }

    public record AdjustTetherPacket(double delta) {
        static void encode(AdjustTetherPacket msg, FriendlyByteBuf buf) {
            buf.writeDouble(msg.delta);
        }

        static AdjustTetherPacket decode(FriendlyByteBuf buf) {
            return new AdjustTetherPacket(buf.readDouble());
        }

        static void handle(AdjustTetherPacket msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> {
                ServerPlayer player = ctx.get().getSender();
                if (player != null) {
                    GrappleManager.handleAdjustTether(player, msg.delta);
                }
            });
            ctx.get().setPacketHandled(true);
        }
    }

    public record SyncStatePacket(
            int entityId,
            GrappleManager.Phase phase,
            GrappleMode mode,
            double anchorX,
            double anchorY,
            double anchorZ,
            Direction anchorFace,
            double ropeLength,
            double maxTetherLength,
            int cooldownTicks,
            int maxCooldownTicks,
            boolean rightArm,
            float tension
    ) {
        static void encode(SyncStatePacket msg, FriendlyByteBuf buf) {
            buf.writeVarInt(msg.entityId);
            buf.writeEnum(msg.phase);
            buf.writeEnum(msg.mode);
            buf.writeDouble(msg.anchorX);
            buf.writeDouble(msg.anchorY);
            buf.writeDouble(msg.anchorZ);
            buf.writeEnum(msg.anchorFace);
            buf.writeDouble(msg.ropeLength);
            buf.writeDouble(msg.maxTetherLength);
            buf.writeVarInt(msg.cooldownTicks);
            buf.writeVarInt(msg.maxCooldownTicks);
            buf.writeBoolean(msg.rightArm);
            buf.writeFloat(msg.tension);
        }

        static SyncStatePacket decode(FriendlyByteBuf buf) {
            return new SyncStatePacket(
                    buf.readVarInt(),
                    buf.readEnum(GrappleManager.Phase.class),
                    buf.readEnum(GrappleMode.class),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readEnum(Direction.class),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readBoolean(),
                    buf.readFloat()
            );
        }

        static void handle(SyncStatePacket msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    GrappleClientState.applySync(
                            msg.entityId,
                            msg.phase,
                            msg.mode,
                            new Vec3(msg.anchorX, msg.anchorY, msg.anchorZ),
                            msg.anchorFace,
                            msg.ropeLength,
                            msg.maxTetherLength,
                            msg.cooldownTicks,
                            msg.maxCooldownTicks,
                            msg.rightArm,
                            msg.tension)));
            ctx.get().setPacketHandled(true);
        }
    }

    private GrappleNetwork() {}
}
