package dev.twilightwonderland.companion;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.companion.ClientCompanionState;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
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

public final class CompanionNetwork {
    private static final String VERSION = "4";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(TwilightWonderland.MOD_ID, "companion"),
            () -> VERSION, VERSION::equals, VERSION::equals);

    public enum Action {
        CYCLE_TASK,
        SET_STRATEGY,
        SET_COMBAT_STYLE,
        TOGGLE_PICKUP,
        RECALL,
        TALK,
        LORE,
        CALIBRATE
    }

    public enum WatchCommand {
        TOGGLE_MANIFEST, FOLLOW, GUARD, GUIDE, STAY, FOCUS, REGROUP
    }

    public static void register() {
        int id = 0;
        CHANNEL.registerMessage(id++, WatchCommandPacket.class, WatchCommandPacket::encode, WatchCommandPacket::decode,
                WatchCommandPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, CompanionActionPacket.class, CompanionActionPacket::encode, CompanionActionPacket::decode,
                CompanionActionPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, SwitchTabPacket.class, SwitchTabPacket::encode, SwitchTabPacket::decode,
                SwitchTabPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, TeleportCompanionPacket.class, TeleportCompanionPacket::encode, TeleportCompanionPacket::decode,
                TeleportCompanionPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id, SyncWatchStatePacket.class, SyncWatchStatePacket::encode, SyncWatchStatePacket::decode,
                SyncWatchStatePacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void sendWatchCommand(WatchCommand command, InteractionHand hand) {
        CHANNEL.sendToServer(new WatchCommandPacket(command, hand));
    }

    public static void sendAction(int entityId, Action action, int value) {
        CHANNEL.sendToServer(new CompanionActionPacket(entityId, action, value));
    }

    public static void sendSwitchTab(int entityId, int tab, int curiosPage) {
        CHANNEL.sendToServer(new SwitchTabPacket(entityId, tab, curiosPage));
    }

    public static void sendTeleport(Vec3 target) {
        CHANNEL.sendToServer(new TeleportCompanionPacket(target.x, target.y, target.z));
    }

    static void syncWatchState(ServerPlayer player, SyncWatchStatePacket state) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), state);
    }

    record WatchCommandPacket(WatchCommand command, InteractionHand hand) {
        static void encode(WatchCommandPacket msg, FriendlyByteBuf buf) {
            buf.writeEnum(msg.command);
            buf.writeEnum(msg.hand);
        }

        static WatchCommandPacket decode(FriendlyByteBuf buf) {
            return new WatchCommandPacket(buf.readEnum(WatchCommand.class), buf.readEnum(InteractionHand.class));
        }

        static void handle(WatchCommandPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> {
                ServerPlayer player = ctx.getSender();
                if (player != null) CompanionVessel.handleWatchCommand(player, msg.command, msg.hand);
            });
            ctx.setPacketHandled(true);
        }
    }

    public record CompanionActionPacket(int entityId, Action action, int value) {
        static void encode(CompanionActionPacket msg, FriendlyByteBuf buf) {
            buf.writeVarInt(msg.entityId);
            buf.writeEnum(msg.action);
            buf.writeVarInt(msg.value);
        }

        static CompanionActionPacket decode(FriendlyByteBuf buf) {
            return new CompanionActionPacket(buf.readVarInt(), buf.readEnum(Action.class), buf.readVarInt());
        }

        static void handle(CompanionActionPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> {
                ServerPlayer player = ctx.getSender();
                if (player == null) return;
                Entity entity = player.serverLevel().getEntity(msg.entityId);
                if (!(entity instanceof WonderlandCompanion companion)
                        || !companion.isAlive()
                        || !companion.belongsTo(player)
                        || companion.distanceToSqr(player) > 144.0) {
                    return;
                }
                switch (msg.action) {
                    case CYCLE_TASK -> CompanionVessel.cycleTask(player, null);
                    case SET_STRATEGY -> CompanionVessel.setTargetStrategy(player, CompanionTargetStrategy.byOrdinal(msg.value));
                    case SET_COMBAT_STYLE -> CompanionVessel.setCombatStyle(player, CompanionCombatStyle.byOrdinal(msg.value));
                    case TOGGLE_PICKUP -> CompanionVessel.setPickupEnabled(player, !CompanionVessel.record(player).pickupEnabled());
                    case RECALL -> CompanionVessel.recall(player, false);
                    case TALK -> CompanionSync.openDialogueMenu(player, companion);
                    case LORE -> CompanionSync.askWonderlandLore(player);
                    case CALIBRATE -> CompanionSync.performCalibration(player);
                }
            });
            ctx.setPacketHandled(true);
        }
    }

    public record SwitchTabPacket(int entityId, int tab, int curiosPage) {
        static void encode(SwitchTabPacket msg, FriendlyByteBuf buf) {
            buf.writeVarInt(msg.entityId);
            buf.writeByte(msg.tab);
            buf.writeVarInt(msg.curiosPage);
        }

        static SwitchTabPacket decode(FriendlyByteBuf buf) {
            return new SwitchTabPacket(buf.readVarInt(), buf.readByte(), buf.readVarInt());
        }

        static void handle(SwitchTabPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> {
                ServerPlayer player = ctx.getSender();
                if (player == null) return;
                Entity entity = player.serverLevel().getEntity(msg.entityId);
                if (entity instanceof WonderlandCompanion companion
                        && companion.isAlive()
                        && companion.belongsTo(player)
                        && companion.distanceToSqr(player) <= 144.0) {
                    CompanionMenus.openCompanionScreen(player, companion, msg.tab, msg.curiosPage);
                }
            });
            ctx.setPacketHandled(true);
        }
    }

    public record TeleportCompanionPacket(double x, double y, double z) {
        static void encode(TeleportCompanionPacket msg, FriendlyByteBuf buf) {
            buf.writeDouble(msg.x);
            buf.writeDouble(msg.y);
            buf.writeDouble(msg.z);
        }

        static TeleportCompanionPacket decode(FriendlyByteBuf buf) {
            return new TeleportCompanionPacket(buf.readDouble(), buf.readDouble(), buf.readDouble());
        }

        static void handle(TeleportCompanionPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> {
                ServerPlayer player = ctx.getSender();
                if (player != null) CompanionVessel.teleportWithWatch(player, new Vec3(msg.x, msg.y, msg.z));
            });
            ctx.setPacketHandled(true);
        }
    }

    record SyncWatchStatePacket(boolean equipped, boolean unlocked, boolean manifested, boolean rewinding,
                                ResourceLocation taskId) {
        boolean canCraft() {
            return equipped || unlocked;
        }

        static void encode(SyncWatchStatePacket msg, FriendlyByteBuf buf) {
            buf.writeBoolean(msg.equipped);
            buf.writeBoolean(msg.unlocked);
            buf.writeBoolean(msg.manifested);
            buf.writeBoolean(msg.rewinding);
            buf.writeResourceLocation(msg.taskId);
        }

        static SyncWatchStatePacket decode(FriendlyByteBuf buf) {
            return new SyncWatchStatePacket(buf.readBoolean(), buf.readBoolean(), buf.readBoolean(),
                    buf.readBoolean(), buf.readResourceLocation());
        }

        static void handle(SyncWatchStatePacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientCompanionState.setWatchState(msg.equipped, msg.unlocked, msg.manifested,
                            msg.rewinding, msg.taskId)));
            ctx.setPacketHandled(true);
        }
    }

    private CompanionNetwork() {}
}
