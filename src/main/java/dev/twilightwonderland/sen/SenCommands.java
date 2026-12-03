package dev.twilightwonderland.sen;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class SenCommands {
    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("wonderland")
                .then(Commands.literal("sen")
                        .then(Commands.literal("get")
                                .executes(context -> {
                                    int value = PlayerSen.get(context.getSource().getPlayerOrException());
                                    context.getSource().sendSuccess(() -> Component.literal("SEN = " + value), false);
                                    return value;
                                })
                                .then(Commands.argument("player", EntityArgument.player())
                                        .requires(source -> source.hasPermission(2))
                                        .executes(context -> {
                                            int value = PlayerSen.get(EntityArgument.getPlayer(context, "player"));
                                            context.getSource().sendSuccess(() -> Component.literal("SEN = " + value), false);
                                            return value;
                                        })))
                        .then(Commands.literal("set").requires(source -> source.hasPermission(2))
                                .then(Commands.argument("players", EntityArgument.players())
                                        .then(Commands.argument("value", IntegerArgumentType.integer(0, 100))
                                                .executes(context -> {
                                                    var players = EntityArgument.getPlayers(context, "players");
                                                    int value = IntegerArgumentType.getInteger(context, "value");
                                                    players.forEach(player -> PlayerSen.set(player, value));
                                                    context.getSource().sendSuccess(
                                                            () -> Component.literal("SEN = " + value + " (" + players.size() + ")"), true);
                                                    return players.size();
                                                }))))));
    }

    private SenCommands() {
    }
}
