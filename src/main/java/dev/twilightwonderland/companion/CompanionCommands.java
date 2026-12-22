package dev.twilightwonderland.companion;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.narrative.WonderlandArchiveBooks;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Arrays;
import java.util.stream.Stream;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class CompanionCommands {
    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("wonderland")
                // Permission-0 player commands gated to wearing the watch
                .then(Commands.literal("watch")
                        .then(Commands.literal("talk").executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            if (!SevenCursesWatch.isEquipped(player) && CompanionVessel.active(player) == null) return 0;
                            CompanionSync.openDialogueMenu(player, CompanionVessel.active(player));
                            return 1;
                        }))
                        .then(Commands.literal("lore").executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            if (!SevenCursesWatch.isEquipped(player) && CompanionVessel.active(player) == null) return 0;
                            return CompanionSync.askWonderlandLore(player) ? 1 : 0;
                        }))
                        .then(Commands.literal("calibrate").executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            if (!SevenCursesWatch.isEquipped(player) && CompanionVessel.active(player) == null) return 0;
                            return CompanionSync.performCalibration(player) ? 1 : 0;
                        }))
                        .then(Commands.literal("hug").executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            if (!SevenCursesWatch.isEquipped(player) && !player.getAbilities().instabuild) return 0;
                            return CompanionVessel.startHugEmbrace(player, CompanionVessel.active(player)) ? 1 : 0;
                        }))
                        .then(Commands.literal("summon").executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            if (!SevenCursesWatch.isEquipped(player)) return 0;
                            return CompanionVessel.manifest(player, null) != null ? 1 : 0;
                        }))
                        .then(Commands.literal("recall").executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            if (!SevenCursesWatch.isEquipped(player)) return 0;
                            return CompanionVessel.recall(player, false) ? 1 : 0;
                        }))
                        .then(Commands.literal("task").executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            if (!SevenCursesWatch.isEquipped(player)) return 0;
                            CompanionVessel.cycleTask(player, null);
                            return 1;
                        }))
                        .then(Commands.literal("status").executes(ctx -> status(ctx.getSource().getPlayerOrException())))
                        .then(Commands.literal("body")
                                .then(Commands.literal("on").executes(ctx -> {
                                    CompanionVessel.setRabbitBodyDirectly(ctx.getSource().getPlayerOrException(), true);
                                    return 1;
                                }))
                                .then(Commands.literal("off").executes(ctx -> {
                                    CompanionVessel.setRabbitBodyDirectly(ctx.getSource().getPlayerOrException(), false);
                                    return 1;
                                }))))
                // Admin / testing commands (permission 2)
                .then(Commands.literal("companion").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("summon").executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            CompanionVessel.record(player).clearRewind();
                            return CompanionVessel.manifest(player, null) != null ? 1 : 0;
                        }))
                        .then(Commands.literal("recall").executes(ctx ->
                                CompanionVessel.recall(ctx.getSource().getPlayerOrException(), false) ? 1 : 0))
                        .then(Commands.literal("shatter").executes(ctx -> {
                            CompanionVessel.shatterWatchIntoFuture(ctx.getSource().getPlayerOrException(), false);
                            return 1;
                        }))
                        .then(Commands.literal("status").executes(ctx -> status(ctx.getSource().getPlayerOrException())))
                        .then(Commands.literal("body")
                                .then(Commands.literal("on").executes(ctx -> {
                                    CompanionVessel.setRabbitBodyDirectly(ctx.getSource().getPlayerOrException(), true);
                                    return 1;
                                }))
                                .then(Commands.literal("off").executes(ctx -> {
                                    CompanionVessel.setRabbitBodyDirectly(ctx.getSource().getPlayerOrException(), false);
                                    return 1;
                                })))
                        .then(Commands.literal("bond")
                                .then(Commands.argument("value", IntegerArgumentType.integer(0, CompanionRecord.MAX_BOND))
                                        .executes(ctx -> {
                                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                                            int val = IntegerArgumentType.getInteger(ctx, "value");
                                            CompanionRecord rec = CompanionVessel.record(player);
                                            rec.setBond(val);
                                            CompanionVessel.commitChanges(player);
                                            status(player);
                                            return 1;
                                        })))
                        .then(Commands.literal("task")
                                .then(Commands.argument("mode", StringArgumentType.word())
                                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                                CompanionTasks.all().stream().map(t -> t.id().getPath()), builder))
                                        .executes(ctx -> {
                                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                                            String raw = StringArgumentType.getString(ctx, "mode");
                                            ResourceLocation id = raw.contains(":")
                                                    ? ResourceLocation.tryParse(raw)
                                                    : new ResourceLocation(TwilightWonderland.MOD_ID, raw);
                                            CompanionTask task = CompanionTasks.byId(id);
                                            CompanionVessel.setTask(player, task, null);
                                            return 1;
                                        }))))
                .then(Commands.literal("archive").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("give")
                                .then(Commands.argument("folio", StringArgumentType.word())
                                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                                Stream.concat(Stream.of("all"),
                                                        Arrays.stream(WonderlandArchiveBooks.Folio.values())
                                                                .map(WonderlandArchiveBooks.Folio::id)),
                                                builder))
                                        .executes(ctx -> {
                                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                                            String raw = StringArgumentType.getString(ctx, "folio");
                                            if ("all".equalsIgnoreCase(raw)) {
                                                for (WonderlandArchiveBooks.Folio folio : WonderlandArchiveBooks.Folio.values()) {
                                                    giveBook(player, WonderlandArchiveBooks.create(folio));
                                                }
                                                return WonderlandArchiveBooks.Folio.values().length;
                                            }
                                            WonderlandArchiveBooks.Folio folio = WonderlandArchiveBooks.Folio.byId(raw);
                                            if (folio == null) return 0;
                                            giveBook(player, WonderlandArchiveBooks.create(folio));
                                            return 1;
                                        })))));
    }

    private static void giveBook(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }

    private static int status(ServerPlayer player) {
        CompanionRecord rec = CompanionVessel.record(player);
        if (rec.whiteRabbitSlain()) {
            player.sendSystemMessage(Component.translatable("message.twilight_wonderland.white_rabbit_slain")
                    .withStyle(ChatFormatting.GRAY));
            return 1;
        }
        SevenCursesWatch.refreshProgressMask(player);
        WonderlandCompanion active = CompanionVessel.active(player);
        String presence;
        if (active != null) {
            presence = "✓";
        } else if (rec.rewinding()) {
            int sec = Math.max(1, (rec.rewindTicks() + 19) / 20);
            presence = "⏳%02d:%02d".formatted(sec / 60, sec % 60);
        } else {
            presence = "—";
        }
        player.sendSystemMessage(Component.translatable(
                "message.twilight_wonderland.companion_status",
                Component.translatable(CompanionTasks.byId(rec.taskId()).translationKey()),
                (int) Math.ceil(active != null ? active.getHealth() : rec.health()),
                (int) CompanionRecord.MAX_HEALTH,
                rec.occupiedSlots(),
                CompanionRecord.SATCHEL_SLOTS,
                presence)
                .withStyle(ChatFormatting.LIGHT_PURPLE));
        player.sendSystemMessage(Component.translatable(
                "tooltip.twilight_wonderland.rabbit_charm.calibration",
                Component.translatable(CompanionSync.calibrationTitleKey(rec.covenantLevel())),
                rec.bond(),
                CompanionRecord.MAX_BOND,
                rec.archiveCount(),
                WonderlandArchiveBooks.Folio.values().length)
                .withStyle(ChatFormatting.AQUA));
        return 1;
    }

    private CompanionCommands() {}
}
