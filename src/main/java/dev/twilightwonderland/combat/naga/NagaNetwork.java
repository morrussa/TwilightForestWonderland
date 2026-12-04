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
import java.util.*;
import java.util.function.Supplier;

/** Version seven deliberately rejects peers running the removed animation controller. */
public final class NagaNetwork {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(TwilightWonderland.MOD_ID, "naga"), () -> "7", "7"::equals, "7"::equals);
    public record State(int id, UUID uuid, long tick, int sequence, NagaAction action, int age, int count,
                        List<NagaCombat.PartPose> poses, boolean recovering) {
        static void encode(State s, FriendlyByteBuf b) {
            b.writeVarInt(s.id); b.writeUUID(s.uuid); b.writeLong(s.tick); b.writeVarInt(s.sequence);
            b.writeEnum(s.action); b.writeVarInt(s.age); b.writeVarInt(s.count); b.writeBoolean(s.recovering);
            b.writeVarInt(s.poses.size());
            for (var p : s.poses) {
                b.writeDouble(p.center().x); b.writeDouble(p.center().y); b.writeDouble(p.center().z);
                b.writeFloat(p.yaw()); b.writeFloat(p.pitch());
            }
        }
        static State decode(FriendlyByteBuf b) {
            int id = b.readVarInt(); UUID uuid = b.readUUID(); long tick = b.readLong(); int sequence = b.readVarInt();
            NagaAction action = b.readEnum(NagaAction.class); int age = b.readVarInt(), count = b.readVarInt();
            boolean recovering = b.readBoolean(); int size = b.readVarInt();
            if (count < 2 || count > 12 || size != count + 1 || age < 0 || age > 100)
                throw new IllegalArgumentException("Invalid Naga state");
            List<NagaCombat.PartPose> poses = new ArrayList<>();
            for (int i = 0; i < size; i++) {
                Vec3 p = new Vec3(b.readDouble(), b.readDouble(), b.readDouble());
                float yaw = b.readFloat(), pitch = b.readFloat();
                if (!Double.isFinite(p.x + p.y + p.z) || !Float.isFinite(yaw) || !Float.isFinite(pitch))
                    throw new IllegalArgumentException("Nonfinite Naga pose");
                poses.add(new NagaCombat.PartPose(p, yaw, pitch));
            }
            return new State(id, uuid, tick, sequence, action, age, count, poses, recovering);
        }
        static void handle(State packet, Supplier<NetworkEvent.Context> context) {
            context.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> dev.twilightwonderland.client.NagaClient.receive(packet)));
            context.get().setPacketHandled(true);
        }
    }
    public static void register() {
        CHANNEL.registerMessage(0, State.class, State::encode, State::decode, State::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    private static State state(Naga naga) {
        var c = ((NagaAccess) naga).twilightWonderland$combat();
        return new State(naga.getId(), naga.getUUID(), naga.level().getGameTime(), c.sequence(), c.action(), c.age(), c.count(), c.poses(), c.recovering());
    }
    public static void sync(Naga naga) { CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> naga), state(naga)); }
    public static void send(ServerPlayer player, Naga naga) {
        if (((NagaAccess) naga).twilightWonderland$combat().hasPose()) CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), state(naga));
    }
    private NagaNetwork() {}
}
