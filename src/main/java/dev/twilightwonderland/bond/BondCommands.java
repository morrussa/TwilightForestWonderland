package dev.twilightwonderland.bond;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Arrays;

/**
 * {@code /wonderland bond <status | <npc> <get|set|add|reset>>} command for checking and testing
 * unified NPC affinities (White Rabbit, Past Rabbit, Mad Hatter, Six O'Clock Town).
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class BondCommands {

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("wonderland")
                .then(Commands.literal("bond")
                        .then(Commands.literal("status").executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            player.sendSystemMessage(Component.translatable("command.twilight_wonderland.bond.header")
                                    .withStyle(ChatFormatting.GOLD));
                            for (WonderlandNpc npc : WonderlandNpc.values()) {
                                printSingle(player, npc);
                            }
                            return 1;
                        }))
                        .then(Commands.argument("npc", StringArgumentType.word())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                        Arrays.stream(WonderlandNpc.values()).map(WonderlandNpc::id), builder))
                                .then(Commands.literal("get").executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    WonderlandNpc npc = WonderlandNpc.byId(StringArgumentType.getString(ctx, "npc"));
                                    if (npc == null) return 0;
                                    printSingle(player, npc);
                                    return 1;
                                }))
                                .then(Commands.literal("set")
                                        .requires(src -> src.hasPermission(2))
                                        .then(Commands.argument("value", IntegerArgumentType.integer(0, NpcBondRecord.MAX_BOND))
                                                .executes(ctx -> {
                                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                                    WonderlandNpc npc = WonderlandNpc.byId(StringArgumentType.getString(ctx, "npc"));
                                                    if (npc == null) return 0;
                                                    int val = IntegerArgumentType.getInteger(ctx, "value");
                                                    NpcBondManager.setBond(player, npc, val);
                                                    printSingle(player, npc);
                                                    return 1;
                                                })))
                                .then(Commands.literal("add")
                                        .requires(src -> src.hasPermission(2))
                                        .then(Commands.argument("delta", IntegerArgumentType.integer(-100, 100))
                                                .executes(ctx -> {
                                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                                    WonderlandNpc npc = WonderlandNpc.byId(StringArgumentType.getString(ctx, "npc"));
                                                    if (npc == null) return 0;
                                                    int delta = IntegerArgumentType.getInteger(ctx, "delta");
                                                    NpcBondManager.addBond(player, npc, delta);
                                                    printSingle(player, npc);
                                                    return 1;
                                                })))
                                .then(Commands.literal("reset")
                                        .requires(src -> src.hasPermission(2))
                                        .executes(ctx -> {
                                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                                            WonderlandNpc npc = WonderlandNpc.byId(StringArgumentType.getString(ctx, "npc"));
                                            if (npc == null) return 0;
                                            NpcBondManager.reset(player, npc);
                                            printSingle(player, npc);
                                            return 1;
                                        })))));
    }

    private static void printSingle(ServerPlayer player, WonderlandNpc npc) {
        NpcBondRecord rec = NpcBondManager.get(player, npc);
        Component name = Component.translatable(npc.translationKey());
        Component tier = Component.translatable("bond.twilight_wonderland.tier." + rec.level());
        player.sendSystemMessage(Component.translatable("command.twilight_wonderland.bond.entry",
                name, rec.bond(), NpcBondRecord.MAX_BOND, rec.level(), tier)
                .withStyle(ChatFormatting.GRAY));
    }

    private BondCommands() {}
}
