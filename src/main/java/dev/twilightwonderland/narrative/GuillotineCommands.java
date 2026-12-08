package dev.twilightwonderland.narrative;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.guillotine.GuillotineStructure;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Explicit operator authoring aid; places a complete ready-to-use gothic guillotine. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class GuillotineCommands {
    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("wonderland")
                .then(Commands.literal("guillotine").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("place").executes(context -> {
                            var player = context.getSource().getPlayerOrException();
                            var level = player.serverLevel();
                            Direction facing = player.getDirection().getOpposite();
                            BlockPos core = player.blockPosition().relative(player.getDirection(), 3);
                            var bounds = GuillotineStructure.bounds(core);
                            for (BlockPos pos : BlockPos.betweenClosed(core.offset(-1, 0, -1), core.offset(1, 4, 1))) {
                                if (level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos)
                                        || !level.getBlockState(pos).canBeReplaced() || level.getBlockEntity(pos) != null) {
                                    context.getSource().sendFailure(Component.translatable(
                                            "command.twilight_wonderland.guillotine.obstructed"));
                                    return 0;
                                }
                            }
                            GuillotineStructure.placeComplete(level, core, facing, bounds);
                            if (!GuillotineStructure.isComplete(level, core)) return 0;
                            context.getSource().sendSuccess(() -> Component.translatable(
                                    "command.twilight_wonderland.guillotine.placed"), true);
                            return 1;
                        }))));
    }

    private GuillotineCommands() {}
}
