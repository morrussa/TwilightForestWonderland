package dev.twilightwonderland.charcoal;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayer;

/** Both discovery and progress_lich (including old saves) consume the same per-player claim. */
public final class CharcoalReward {
    private static final String CLAIMED = "painterCharcoalGranted";

    public static boolean grant(ServerPlayer player, boolean discovered) {
        if (player instanceof FakePlayer || !player.isAlive() || player.isSpectator()) return false;
        var root = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        if (root.getBoolean(CLAIMED)) return false;
        ItemStack stack = new ItemStack(WonderlandItems.PAINTER_CHARCOAL.get());
        var inventory = player.getInventory();
        boolean held = false;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (inventory.getItem(slot).is(stack.getItem())) {
                held = true;
                break;
            }
        }
        if (!held && (inventory.getFreeSlot() < 0 || !inventory.add(stack))) {
            var drop = player.drop(stack, false);
            if (drop == null) return false;
            drop.setTarget(player.getUUID());
            drop.setNoPickUpDelay();
        }
        root.putBoolean(CLAIMED, true);
        player.getPersistentData().put(TwilightWonderland.MOD_ID, root);
        if (!held) {
            player.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8F, 0.85F);
            player.sendSystemMessage(Component.translatable(discovered
                    ? "message.twilight_wonderland.charcoal.found" : "message.twilight_wonderland.charcoal.inherited")
                    .withStyle(ChatFormatting.GOLD));
        }
        return true;
    }

    private CharcoalReward() {}
}
