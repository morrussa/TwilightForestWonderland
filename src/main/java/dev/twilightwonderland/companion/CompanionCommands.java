package dev.twilightwonderland.companion;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class CompanionCommands {
    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("wonderland")
                .then(Commands.literal("companion").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("summon").executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            CompanionVessel.record(player).clearRewind();
                            return CompanionVessel.manifest(player, null) != null ? 1 : 0;
                        }))
                        .then(Commands.literal("recall").executes(ctx ->
                                CompanionVessel.recall(ctx.getSource().getPlayerOrException(), false) ? 1 : 0))
                        .then(Commands.literal("status").executes(ctx -> status(ctx.getSource().getPlayerOrException())))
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
                                        })))));
    }

    private static int status(ServerPlayer player) {
        CompanionRecord rec = CompanionVessel.record(player);
        WonderlandCompanion active = CompanionVessel.active(player);
        player.sendSystemMessage(Component.translatable(
                "message.twilight_wonderland.companion_status",
                Component.translatable(CompanionTasks.byId(rec.taskId()).translationKey()),
                (int) Math.ceil(active != null ? active.getHealth() : rec.health()),
                (int) CompanionRecord.MAX_HEALTH,
                rec.occupiedSlots(),
                CompanionRecord.SATCHEL_SLOTS,
                active != null ? "✓" : (rec.rewinding() ? ("⏳" + (rec.rewindTicks() + 19) / 20 + "s") : "—"))
                .withStyle(ChatFormatting.LIGHT_PURPLE));
        return 1;
    }

    private CompanionCommands() {}
}
