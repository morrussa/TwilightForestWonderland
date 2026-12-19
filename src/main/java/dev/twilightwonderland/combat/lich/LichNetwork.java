package dev.twilightwonderland.combat.lich;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

public final class LichNetwork {
    private static final String PROTOCOL = "4";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(TwilightWonderland.MOD_ID, "lich"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);

    public enum GrabStage {
        SLAM,
        BLINK,
        WALK,
        PLANT,
        EXECUTE,
        RELEASE
    }

    public record State(
            int entityId,
            UUID uuid,
            int sequence,
            LichAction action,
            int actionTick,
            int phase,
            int shields,
            int shieldBreakHits,
            boolean strafing,
            boolean flankOpening,
            float beamYaw,
            float extractProgress,
            @Nullable BlockPos studioEaselPos
    ) {
        public State(int entityId, UUID uuid, int sequence, LichAction action, int actionTick, int phase,
                     int shields, int shieldBreakHits, boolean strafing, boolean flankOpening,
                     float beamYaw, float extractProgress) {
            this(entityId, uuid, sequence, action, actionTick, phase, shields, shieldBreakHits,
                    strafing, flankOpening, beamYaw, extractProgress, null);
        }

        static void encode(State s, FriendlyByteBuf b) {
            b.writeVarInt(s.entityId);
            b.writeUUID(s.uuid);
            b.writeVarInt(s.sequence);
            b.writeEnum(s.action);
            b.writeVarInt(s.actionTick);
            b.writeVarInt(s.phase);
            b.writeVarInt(s.shields);
            b.writeVarInt(s.shieldBreakHits);
            b.writeBoolean(s.strafing);
            b.writeBoolean(s.flankOpening);
            b.writeFloat(s.beamYaw);
            b.writeFloat(s.extractProgress);
            b.writeBoolean(s.studioEaselPos != null);
            if (s.studioEaselPos != null) {
                b.writeBlockPos(s.studioEaselPos);
            }
        }

        static State decode(FriendlyByteBuf b) {
            int entityId = b.readVarInt();
            UUID uuid = b.readUUID();
            int sequence = b.readVarInt();
            LichAction action = b.readEnum(LichAction.class);
            int actionTick = b.readVarInt();
            int phase = b.readVarInt();
            int shields = b.readVarInt();
            int shieldBreakHits = b.readVarInt();
            boolean strafing = b.readBoolean();
            boolean flankOpening = b.readBoolean();
            float beamYaw = b.readFloat();
            float extractProgress = b.readFloat();
            BlockPos easelPos = b.readBoolean() ? b.readBlockPos() : null;
            if (phase < 1 || phase > 3 || shields < 0 || shields > 12 || shieldBreakHits < 0 || shieldBreakHits > 12
                    || actionTick < 0 || !Float.isFinite(beamYaw) || !Float.isFinite(extractProgress)) {
                throw new IllegalArgumentException("Invalid WonderlandLich state");
            }
            return new State(entityId, uuid, sequence, action, actionTick, phase, shields, shieldBreakHits,
                    strafing, flankOpening, beamYaw, extractProgress, easelPos);
        }

        static void handle(State packet, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> dev.twilightwonderland.client.LichClient.receive(packet)));
            ctx.get().setPacketHandled(true);
        }
    }

    /**
     * Brief non-locking ambient darkness flicker when the tower candles extinguish during the Painter's
     * transformation into the Runic Greatsword giant.
     */
    public record BlackoutCue(int lichEntityId, int durationTicks) {
        static void encode(BlackoutCue p, FriendlyByteBuf b) {
            b.writeVarInt(p.lichEntityId);
            b.writeVarInt(p.durationTicks);
        }

        static BlackoutCue decode(FriendlyByteBuf b) {
            int entityId = b.readVarInt();
            int duration = b.readVarInt();
            if (duration < 0 || duration > 100) {
                throw new IllegalArgumentException("Invalid blackout cue duration");
            }
            return new BlackoutCue(entityId, duration);
        }

        static void handle(BlackoutCue packet, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> dev.twilightwonderland.client.LichClient.receiveBlackout(packet)));
            ctx.get().setPacketHandled(true);
        }
    }

    public record GrabCinematic(
            int lichEntityId,
            UUID lichUuid,
            GrabStage stage,
            int stageTick,
            boolean heavy,
            boolean escaped,
            float lichYaw
    ) {
        static void encode(GrabCinematic p, FriendlyByteBuf b) {
            b.writeVarInt(p.lichEntityId);
            b.writeUUID(p.lichUuid);
            b.writeEnum(p.stage);
            b.writeVarInt(p.stageTick);
            b.writeBoolean(p.heavy);
            b.writeBoolean(p.escaped);
            b.writeFloat(p.lichYaw);
        }

        static GrabCinematic decode(FriendlyByteBuf b) {
            int lichEntityId = b.readVarInt();
            UUID lichUuid = b.readUUID();
            GrabStage stage = b.readEnum(GrabStage.class);
            int stageTick = b.readVarInt();
            boolean heavy = b.readBoolean();
            boolean escaped = b.readBoolean();
            float lichYaw = b.readFloat();
            if (stageTick < 0 || !Float.isFinite(lichYaw)) {
                throw new IllegalArgumentException("Invalid WonderlandLich grab cinematic packet");
            }
            return new GrabCinematic(lichEntityId, lichUuid, stage, stageTick, heavy, escaped, lichYaw);
        }

        static void handle(GrabCinematic packet, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> dev.twilightwonderland.client.LichClient.receiveGrab(packet)));
            ctx.get().setPacketHandled(true);
        }
    }

    public record GrabStruggle(int lichEntityId) {
        static void encode(GrabStruggle p, FriendlyByteBuf b) {
            b.writeVarInt(p.lichEntityId);
        }

        static GrabStruggle decode(FriendlyByteBuf b) {
            return new GrabStruggle(b.readVarInt());
        }

        static void handle(GrabStruggle packet, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context c = ctx.get();
            c.enqueueWork(() -> {
                ServerPlayer sender = c.getSender();
                if (sender != null && sender.level().getEntity(packet.lichEntityId) instanceof WonderlandLich lich) {
                    lich.twilightWonderland$combat().onGrabStruggle(sender);
                }
            });
            c.setPacketHandled(true);
        }
    }

    public static void register() {
        CHANNEL.registerMessage(0, State.class, State::encode, State::decode, State::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(1, GrabCinematic.class, GrabCinematic::encode, GrabCinematic::decode, GrabCinematic::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(2, GrabStruggle.class, GrabStruggle::encode, GrabStruggle::decode, GrabStruggle::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(3, BlackoutCue.class, BlackoutCue::encode, BlackoutCue::decode, BlackoutCue::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    private static State snapshot(WonderlandLich lich) {
        LichCombat c = lich.twilightWonderland$combat();
        return new State(
                lich.getId(),
                lich.getUUID(),
                c.sequence(),
                c.action(),
                c.actionTick(),
                c.phase(),
                lich.getShieldStrength(),
                c.shieldBreakHits(),
                c.isStrafing(),
                c.flankOpening(),
                c.beamYaw(),
                c.extractProgress(),
                c.studioEaselPos()
        );
    }

    public static void sync(WonderlandLich lich) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> lich), snapshot(lich));
    }

    public static void send(ServerPlayer player, WonderlandLich lich) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), snapshot(lich));
    }

    public static void sendBlackout(WonderlandLich lich, int durationTicks) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> lich), new BlackoutCue(lich.getId(), durationTicks));
    }

    public static void sendGrabCinematic(
            ServerPlayer player,
            WonderlandLich lich,
            GrabStage stage,
            int stageTick,
            boolean heavy,
            boolean escaped
    ) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new GrabCinematic(
                lich.getId(), lich.getUUID(), stage, stageTick, heavy, escaped, lich.getYRot()));
    }

    public static void sendGrabStruggle(int lichEntityId) {
        CHANNEL.sendToServer(new GrabStruggle(lichEntityId));
    }

    private LichNetwork() {
    }
}
