package dev.twilightwonderland.companion;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public record RuleDisplay(int ticks) {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "forty_two"), () -> "1", "1"::equals, "1"::equals);

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        CHANNEL.messageBuilder(RuleDisplay.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((msg, buf) -> buf.writeVarInt(msg.ticks))
                .decoder(buf -> new RuleDisplay(buf.readVarInt()))
                .consumerMainThread((msg, ctx) -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                        () -> () -> dev.twilightwonderland.client.companion.RuleHud.receive(msg.ticks)))
                .add();
    }

    static void send(ServerPlayer p, int t) {
        if (p.connection != null) p.connection.send(CHANNEL.toVanillaPacket(new RuleDisplay(t), NetworkDirection.PLAY_TO_CLIENT));
    }
}
