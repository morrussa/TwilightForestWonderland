package dev.twilightwonderland.messenger;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.CompanionVessel;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class MessengerCommands {
    @SubscribeEvent public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("wonderland")
                .then(Commands.literal("messenger").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("summon")
                                .executes(context -> summon(context.getSource().getPlayerOrException()))
                                .then(Commands.argument("player", EntityArgument.player())
                                        .executes(context -> summon(EntityArgument.getPlayer(context, "player")))))));
    }

    private static int summon(ServerPlayer player) {
        if (CompanionVessel.record(player).whiteRabbitSlain()) {
            player.sendSystemMessage(Component.translatable("message.twilight_wonderland.white_rabbit_slain"));
            return 0;
        }
        if (!MessengerResources.packaged()) {
            player.sendSystemMessage(Component.translatable("message.twilight_wonderland.rabbit_assets_pending"));
            return 0;
        }
        boolean success = MessengerEncounters.spawn(player, true) != null;
        player.sendSystemMessage(Component.translatable("message.twilight_wonderland.rabbit_summon_" + (success ? "ok" : "failed")));
        return success ? 1 : 0;
    }

    private MessengerCommands() {}
}
