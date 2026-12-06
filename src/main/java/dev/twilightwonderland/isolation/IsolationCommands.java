package dev.twilightwonderland.isolation;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class IsolationCommands {
    @SubscribeEvent public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("wonderland")
                .then(Commands.literal("isolation").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("enter").executes(c -> enter(c.getSource().getPlayerOrException(), false)))
                        .then(Commands.literal("fork").executes(c -> enter(c.getSource().getPlayerOrException(), true))
                                .then(Commands.argument("player", EntityArgument.player())
                                        .executes(c -> enter(EntityArgument.getPlayer(c, "player"), true))))
                        .then(Commands.literal("leave").executes(c -> IsolationService.get(c.getSource().getServer())
                                .leave(c.getSource().getPlayerOrException()) ? 1 : 0))
                        .then(Commands.literal("metrics").executes(c -> {
                            String metrics = IsolationService.get(c.getSource().getServer()).metrics.describe();
                            c.getSource().sendSuccess(() -> Component.literal(metrics), false);
                            return 1;
                        }))
                        .then(Commands.literal("retry_reset").executes(c -> {
                            IsolationService.get(c.getSource().getServer()).retryReset(
                                    IsolationArea.at(c.getSource().getPlayerOrException().blockPosition()));
                            return 1;
                        }))
                        .then(Commands.literal("status").executes(c -> {
                            var service = IsolationService.get(c.getSource().getServer());
                            String status = service.status(IsolationArea.at(c.getSource().getPlayerOrException().blockPosition()));
                            c.getSource().sendSuccess(() -> Component.literal(status), false);
                            return 1;
                        }))));
    }
    private static int enter(ServerPlayer player, boolean force) {
        boolean accepted = IsolationService.get(player.server).enter(player, force);
        if (!accepted) player.sendSystemMessage(Component.translatable("message.twilight_wonderland.isolation_unavailable"));
        return accepted ? 1 : 0;
    }
    private IsolationCommands() {}
}
