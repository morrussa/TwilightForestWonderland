package dev.twilightwonderland.dealer;

import dev.twilightwonderland.client.item.DealerScene;
import dev.twilightwonderland.dealer.Roulette.Action;
import dev.twilightwonderland.dealer.Roulette.Scene;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;
import java.util.function.Supplier;

public record DealerDialogue(int entity, int revision, Scene scene, Component speech, Component score,
                             int choices, boolean live, int wins, int losses, int playerChips, int houseChips,
                             int liveCount, int blankCount, int sen, boolean known) {
    private static SimpleChannel channel;

    public static void register(SimpleChannel bus, int id) {
        channel = bus;
        bus.registerMessage(id, DealerDialogue.class, DealerDialogue::write, DealerDialogue::read,
                DealerDialogue::receive, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        bus.registerMessage(id + 1, Choice.class, Choice::write, Choice::read, Choice::receive,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    public boolean allows(Action action) { return (choices & (1 << action.ordinal())) != 0; }
    public void choose(Action action) { channel.sendToServer(new Choice(entity, revision, action)); }
    void send(ServerPlayer player) { channel.send(PacketDistributor.PLAYER.with(() -> player), this); }

    private void write(FriendlyByteBuf buf) {
        buf.writeVarInt(entity).writeVarInt(revision).writeEnum(scene);
        buf.writeComponent(speech).writeComponent(score).writeVarInt(choices).writeBoolean(live);
        buf.writeByte(wins).writeByte(losses).writeByte(playerChips).writeByte(houseChips);
        buf.writeByte(liveCount).writeByte(blankCount);
        buf.writeVarInt(sen).writeBoolean(known);
    }
    private static DealerDialogue read(FriendlyByteBuf buf) {
        return new DealerDialogue(buf.readVarInt(), buf.readVarInt(), buf.readEnum(Scene.class),
                buf.readComponent(), buf.readComponent(), buf.readVarInt(), buf.readBoolean(),
                buf.readByte(), buf.readByte(), buf.readByte(), buf.readByte(),
                buf.readByte(), buf.readByte(), buf.readVarInt(), buf.readBoolean());
    }
    private void receive(Supplier<NetworkEvent.Context> supplier) {
        var ctx = supplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> DealerScene.receive(this)));
        ctx.setPacketHandled(true);
    }

    private record Choice(int entity, int revision, Action action) {
        void write(FriendlyByteBuf buf) { buf.writeVarInt(entity).writeVarInt(revision).writeEnum(action); }
        static Choice read(FriendlyByteBuf buf) {
            return new Choice(buf.readVarInt(), buf.readVarInt(), buf.readEnum(Action.class));
        }
        void receive(Supplier<NetworkEvent.Context> supplier) {
            var ctx = supplier.get();
            ServerPlayer sender = ctx.getSender();
            ctx.enqueueWork(() -> {
                if (sender != null && sender.level().getEntity(entity) instanceof Dealer dealer)
                    dealer.choose(sender, revision, action);
            });
            ctx.setPacketHandled(true);
        }
    }
}
