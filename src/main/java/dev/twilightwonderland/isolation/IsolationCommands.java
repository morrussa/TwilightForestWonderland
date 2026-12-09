package dev.twilightwonderland.isolation;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class IsolationCommands {
    private static final SimpleCommandExceptionType WRONG_LEVEL = new SimpleCommandExceptionType(
            Component.literal("This command requires a player in Wonderland."));

    @SubscribeEvent public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("wonderland")
                .then(Commands.literal("isolation").requires(source -> source.hasPermission(2)
                        && source.getServer().getLevel(WonderlandLevels.KEY) != null)
                        .then(Commands.literal("enter").executes(c -> enter(c.getSource().getPlayerOrException(), false)))
                        .then(Commands.literal("fork").executes(c -> enter(c.getSource().getPlayerOrException(), true))
                                .then(Commands.argument("player", EntityArgument.player())
                                        .executes(c -> enter(EntityArgument.getPlayer(c, "player"), true))))
                        .then(Commands.literal("leave").executes(c -> {
                            ServerPlayer player = localPlayer(c.getSource());
                            return IsolationService.get(player.server).leave(player) ? 1 : 0;
                        }))
                        .then(Commands.literal("metrics").executes(c -> {
                            String metrics = IsolationService.get(c.getSource().getServer()).metrics.describe();
                            c.getSource().sendSuccess(() -> Component.literal(metrics), false);
                            return 1;
                        }))
                        .then(Commands.literal("retry_reset").executes(c -> {
                            ServerPlayer player = localPlayer(c.getSource());
                            IsolationService.get(player.server).retryReset(IsolationArea.at(player.blockPosition()));
                            return 1;
                        }))
                        .then(Commands.literal("status").executes(c -> {
                            ServerPlayer player = localPlayer(c.getSource());
                            String status = IsolationService.get(player.server).status(IsolationArea.at(player.blockPosition()));
                            c.getSource().sendSuccess(() -> Component.literal(status), false);
                            return 1;
                        }))));
    }
    private static ServerPlayer localPlayer(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (!WonderlandLevels.isWonderland(player.serverLevel())) throw WRONG_LEVEL.create();
        return player;
    }
    private static int enter(ServerPlayer player, boolean force) {
        boolean accepted = WonderlandLevels.isWonderland(player.serverLevel())
                && IsolationService.get(player.server).enter(player, force);
        if (!accepted) player.sendSystemMessage(Component.translatable("message.twilight_wonderland.isolation_unavailable"));
        return accepted ? 1 : 0;
    }
    private IsolationCommands() {}
}
