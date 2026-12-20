package dev.twilightwonderland.charcoal;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.charcoal.CharcoalPresentation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/** Private S2C only: even a rejected prediction must end the client's vanilla use animation. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class CharcoalNetwork {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "charcoal"), () -> "1", "1"::equals, "1"::equals);

    public enum Phase { LOCK, CANCEL, RELEASE }
    public record Portrait(Phase phase, int target, int ticks, float absorption) {}

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        CHANNEL.messageBuilder(Portrait.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((p, buf) -> {
                    buf.writeEnum(p.phase());
                    buf.writeVarInt(p.target());
                    buf.writeVarInt(p.ticks());
                    buf.writeFloat(p.absorption());
                })
                .decoder(buf -> new Portrait(buf.readEnum(Phase.class), buf.readVarInt(), buf.readVarInt(), buf.readFloat()))
                .consumerMainThread((p, ctx) -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                        () -> () -> CharcoalPresentation.receive(p)))
                .add();
    }

    static void send(ServerPlayer player, Phase phase, Entity target, int ticks, float absorption) {
        var packet = new Portrait(phase, target == null ? 0 : target.getId(), ticks, absorption);
        player.connection.send(CHANNEL.toVanillaPacket(packet, NetworkDirection.PLAY_TO_CLIENT));
    }

    private CharcoalNetwork() {}
}
