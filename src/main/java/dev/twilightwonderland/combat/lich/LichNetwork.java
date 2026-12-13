package dev.twilightwonderland.combat.lich;

import dev.twilightwonderland.TwilightWonderland;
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

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

public final class LichNetwork {
    private static final String PROTOCOL = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(TwilightWonderland.MOD_ID, "lich"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);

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
            float beamYaw,
            float extractProgress
    ) {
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
            b.writeFloat(s.beamYaw);
            b.writeFloat(s.extractProgress);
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
            float beamYaw = b.readFloat();
            float extractProgress = b.readFloat();
            if (phase < 1 || phase > 3 || shields < 0 || shields > 12 || shieldBreakHits < 0 || shieldBreakHits > 12
                    || actionTick < 0 || !Float.isFinite(beamYaw) || !Float.isFinite(extractProgress)) {
                throw new IllegalArgumentException("Invalid WonderlandLich state");
            }
            return new State(entityId, uuid, sequence, action, actionTick, phase, shields, shieldBreakHits,
                    strafing, beamYaw, extractProgress);
        }

        static void handle(State packet, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> dev.twilightwonderland.client.LichClient.receive(packet)));
            ctx.get().setPacketHandled(true);
        }
    }

    public static void register() {
        CHANNEL.registerMessage(0, State.class, State::encode, State::decode, State::handle,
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
                c.beamYaw(),
                c.extractProgress()
        );
    }

    public static void sync(WonderlandLich lich) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> lich), snapshot(lich));
    }

    public static void send(ServerPlayer player, WonderlandLich lich) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), snapshot(lich));
    }

    private LichNetwork() {
    }
}
