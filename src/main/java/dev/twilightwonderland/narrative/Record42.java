package dev.twilightwonderland.narrative;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.WonderlandCompanion;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class Record42 {
    private static final String TAG = "twilight_wonderland:record42";

    static ItemStack book() {
        var item = new ItemStack(Items.WRITTEN_BOOK);
        var tag = item.getOrCreateTag();
        tag.putString("author", "00:01");
        tag.putString("title", "№ 42");
        tag.putBoolean("resolved", true);
        tag.putBoolean(TAG, true);
        ListTag pages = new ListTag();
        for (int i = 1; i <= 2; i++) pages.add(StringTag.valueOf(Component.Serializer.toJson(
                Component.translatable("rule.twilight_wonderland.page" + i))));
        tag.put("pages", pages);
        return item;
    }

    @SubscribeEvent
    public static void ask(PlayerInteractEvent.EntityInteract event) {
        var stack = event.getItemStack();
        if (!stack.is(Items.WRITTEN_BOOK) || !stack.hasTag() || !stack.getTag().getBoolean(TAG)
                || !(event.getTarget() instanceof WonderlandCompanion rabbit) || !rabbit.belongsTo(event.getEntity())) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
        if (event.getEntity() instanceof ServerPlayer p) {
            rabbit.gestureTalk(50);
            p.sendSystemMessage(Component.translatable("rule.twilight_wonderland.ask"));
        }
    }
}
