package dev.twilightwonderland.companion;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.companion.ClientCompanionState;
import dev.twilightwonderland.item.RabbitPocketWatchItem;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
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
    private static final String VERSION = "3";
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

    public static void register() {
        int id = 0;
        CHANNEL.registerMessage(id++, WatchKeyPacket.class, WatchKeyPacket::encode, WatchKeyPacket::decode,
                WatchKeyPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, CompanionActionPacket.class, CompanionActionPacket::encode, CompanionActionPacket::decode,
                CompanionActionPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, SwitchTabPacket.class, SwitchTabPacket::encode, SwitchTabPacket::decode,
                SwitchTabPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, TeleportCompanionPacket.class, TeleportCompanionPacket::encode, TeleportCompanionPacket::decode,
                TeleportCompanionPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, SyncUnlockPacket.class, SyncUnlockPacket::encode, SyncUnlockPacket::decode,
                SyncUnlockPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, OrderKeyPacket.class, OrderKeyPacket::encode, OrderKeyPacket::decode,
                OrderKeyPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    public static void sendWatchKey(boolean cycleTask) {
        CHANNEL.sendToServer(new WatchKeyPacket(cycleTask));
    }

    public static void sendOrderKey(boolean regroup) {
        CHANNEL.sendToServer(new OrderKeyPacket(regroup));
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

    public static void syncPocketWatchUnlock(ServerPlayer player, boolean unlocked) {
        if (player != null && player.connection != null) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new SyncUnlockPacket(unlocked));
        }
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

    private record OrderKeyPacket(boolean regroup) {
        static void encode(OrderKeyPacket msg, FriendlyByteBuf buf) {
            buf.writeBoolean(msg.regroup);
        }

        static OrderKeyPacket decode(FriendlyByteBuf buf) {
            return new OrderKeyPacket(buf.readBoolean());
        }

        static void handle(OrderKeyPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> {
                ServerPlayer player = ctx.getSender();
                if (player != null) CompanionOrders.issue(player, msg.regroup);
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
                if (player == null) return;
                boolean holdingWatch = player.getMainHandItem().is(WonderlandItems.RABBIT_POCKET_WATCH.get())
                        || player.getOffhandItem().is(WonderlandItems.RABBIT_POCKET_WATCH.get());
                if (!holdingWatch) return;
                if (player.getCooldowns().isOnCooldown(WonderlandItems.RABBIT_POCKET_WATCH.get())) return;
                if (CompanionVessel.teleportWithWatch(player, new Vec3(msg.x, msg.y, msg.z))) {
                    player.getCooldowns().addCooldown(
                            WonderlandItems.RABBIT_POCKET_WATCH.get(),
                            RabbitPocketWatchItem.COOLDOWN_TICKS);
                }
            });
            ctx.setPacketHandled(true);
        }
    }

    public record SyncUnlockPacket(boolean unlocked) {
        static void encode(SyncUnlockPacket msg, FriendlyByteBuf buf) {
            buf.writeBoolean(msg.unlocked);
        }

        static SyncUnlockPacket decode(FriendlyByteBuf buf) {
            return new SyncUnlockPacket(buf.readBoolean());
        }

        static void handle(SyncUnlockPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientCompanionState.setPocketWatchUnlocked(msg.unlocked)));
            ctx.setPacketHandled(true);
        }
    }

    private CompanionNetwork() {}
}
