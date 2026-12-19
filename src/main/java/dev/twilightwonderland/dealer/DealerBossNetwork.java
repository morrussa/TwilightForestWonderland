package dev.twilightwonderland.dealer;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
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

public final class DealerBossNetwork {
    private static final String PROTOCOL = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "dealer_boss"),
            () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);

    public record State(
            int entityId,
            UUID uuid,
            int sequence,
            DealerBossAction action,
            int actionTick,
            int phase,
            int remainingChambers,
            int spentMask,
            boolean strafing,
            boolean aiming,
            float aimYaw,
            float aimPitch,
            float wagerProgress
    ) {
        static void encode(State s, FriendlyByteBuf b) {
            b.writeVarInt(s.entityId);
            b.writeUUID(s.uuid);
            b.writeVarInt(s.sequence);
            b.writeEnum(s.action);
            b.writeVarInt(s.actionTick);
            b.writeVarInt(s.phase);
            b.writeVarInt(s.remainingChambers);
            b.writeVarInt(s.spentMask);
            b.writeBoolean(s.strafing);
            b.writeBoolean(s.aiming);
            b.writeFloat(s.aimYaw);
            b.writeFloat(s.aimPitch);
            b.writeFloat(s.wagerProgress);
        }

        static State decode(FriendlyByteBuf b) {
            int entityId = b.readVarInt();
            UUID uuid = b.readUUID();
            int sequence = b.readVarInt();
            DealerBossAction action = b.readEnum(DealerBossAction.class);
            int actionTick = b.readVarInt();
            int phase = b.readVarInt();
            int remainingChambers = b.readVarInt();
            int spentMask = b.readVarInt();
            boolean strafing = b.readBoolean();
            boolean aiming = b.readBoolean();
            float aimYaw = b.readFloat();
            float aimPitch = b.readFloat();
            float wagerProgress = b.readFloat();
            if (phase < 1 || phase > 2 || remainingChambers < 0 || remainingChambers > 6
                    || actionTick < 0 || !Float.isFinite(aimYaw) || !Float.isFinite(aimPitch)
                    || !Float.isFinite(wagerProgress)) {
                throw new IllegalArgumentException("Invalid DealerBoss state");
            }
            return new State(entityId, uuid, sequence, action, actionTick, phase, remainingChambers, spentMask,
                    strafing, aiming, aimYaw, aimPitch, wagerProgress);
        }

        static void handle(State packet, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> dev.twilightwonderland.client.messenger.DealerBossClient.receive(packet)));
            ctx.get().setPacketHandled(true);
        }
    }

    private static boolean registered;

    public static void register() {
        if (registered) return;
        registered = true;
        CHANNEL.registerMessage(0, State.class, State::encode, State::decode, State::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void sync(DealerBoss boss, State state) {
        if (!boss.level().isClientSide) {
            CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> boss), state);
        }
    }

    private DealerBossNetwork() {}
}
