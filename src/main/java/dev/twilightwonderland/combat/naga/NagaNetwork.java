package dev.twilightwonderland.combat.naga;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;
import twilightforest.entity.boss.Naga;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

public final class NagaNetwork {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(TwilightWonderland.MOD_ID, "naga"), () -> "5", "5"::equals, "5"::equals);
    public record State(int id, UUID uuid, long tick, int sequence, NagaAction action, int age, int count,
                        List<NagaCombat.PartPose> poses, Vec3 origin, Vec3 target, Vec3 landing, boolean holding) {
        static void encode(State state, FriendlyByteBuf buffer) {
            buffer.writeVarInt(state.id); buffer.writeUUID(state.uuid); buffer.writeLong(state.tick); buffer.writeVarInt(state.sequence);
            buffer.writeEnum(state.action); buffer.writeVarInt(state.age); buffer.writeVarInt(state.count);
            buffer.writeVarInt(state.poses.size());
            for (var part : state.poses) {
                buffer.writeDouble(part.center().x); buffer.writeDouble(part.center().y); buffer.writeDouble(part.center().z);
                buffer.writeFloat(part.yaw()); buffer.writeFloat(part.pitch()); buffer.writeFloat(part.roll());
            }
            for (Vec3 point : List.of(state.origin, state.target, state.landing)) {
                buffer.writeDouble(point.x); buffer.writeDouble(point.y); buffer.writeDouble(point.z);
            }
            buffer.writeBoolean(state.holding);
        }
        static State decode(FriendlyByteBuf buffer) {
            int id = buffer.readVarInt(); UUID uuid = buffer.readUUID(); long tick=buffer.readLong(); int sequence = buffer.readVarInt();
            NagaAction action = buffer.readEnum(NagaAction.class); int age = buffer.readVarInt(), count = buffer.readVarInt();
            int size = buffer.readVarInt();
            if (count < 0 || count > 12 || size < 0 || size > 13) throw new IllegalArgumentException("Invalid Naga pose");
            List<NagaCombat.PartPose> poses = new ArrayList<>();
            for (int i = 0; i < size; i++) poses.add(new NagaCombat.PartPose(
                    readPoint(buffer), buffer.readFloat(), buffer.readFloat(), buffer.readFloat()));
            return new State(id, uuid, tick, sequence, action, age, count, poses, readPoint(buffer), readPoint(buffer), readPoint(buffer),buffer.readBoolean());
        }
        private static Vec3 readPoint(FriendlyByteBuf buffer) {
            Vec3 point = new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
            if (!Double.isFinite(point.x) || !Double.isFinite(point.y) || !Double.isFinite(point.z))
                throw new IllegalArgumentException("Non-finite Naga position");
            return point;
        }
        static void handle(State packet, Supplier<NetworkEvent.Context> context) {
            context.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> dev.twilightwonderland.client.NagaClient.receive(packet)));
            context.get().setPacketHandled(true);
        }
    }
    public static void register() {
        CHANNEL.registerMessage(0, State.class, State::encode, State::decode, State::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    private static State state(Naga naga) {
        NagaCombat c = ((NagaAccess) naga).twilightWonderland$combat();
        return new State(naga.getId(), naga.getUUID(), naga.level().getGameTime(), c.sequence(), c.action(), c.age(), c.count(), c.poses(),
                c.burrowOrigin(), c.burrowTarget(), c.burrowLanding(),c.holding());
    }
    public static void sync(Naga naga) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> naga), state(naga));
    }
    public static void send(ServerPlayer player, Naga naga) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), state(naga));
    }
    private NagaNetwork() {}
}
