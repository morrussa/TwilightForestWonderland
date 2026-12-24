package dev.twilightwonderland.lake;

import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Gentle ocean & lake-side gift table for the mute Past Rabbit ("海兔子 / 过去兔", 23:59).
 * Unique story relics (Drowned Locket, Soaked Case Note) can be shown for bond without being consumed.
 */
public final class PastRabbitGifts {
    public static final int LOVED_BOND = 12;
    public static final int LIKED_BOND = 8;

    public static int bondGain(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 0;
        Item item = stack.getItem();
        if (item == WonderlandLakeContent.PALE_LACE_KELP_ITEM.get()
                || item == WonderlandLakeContent.TEAR_SALT_CRYSTAL.get()
                || item == WonderlandLakeContent.TEAR_AMPOULE.get()
                || item == WonderlandLakeContent.DROWNED_LOCKET.get()
                || item == WonderlandLakeContent.SOAKED_CASE_NOTE.get()
                || item == WonderlandItems.FUTURE_SUGAR.get()
                || item == Items.PRISMARINE_CRYSTALS
                || item == Items.NAUTILUS_SHELL
                || item == Items.HEART_OF_THE_SEA) {
            return LOVED_BOND;
        }
        if (stack.is(ItemTags.FLOWERS)
                || item == Items.KELP
                || item == Items.SEAGRASS
                || item == Items.SUGAR
                || item == Items.SWEET_BERRIES
                || item == Items.FEATHER
                || item == Items.GLOW_INK_SAC
                || item == Items.AMETHYST_SHARD) {
            return LIKED_BOND;
        }
        return 0;
    }

    /** Unique quest relics are shown gently rather than deleted from inventory. */
    public static boolean isNonConsumedRelic(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        Item item = stack.getItem();
        return item == WonderlandLakeContent.DROWNED_LOCKET.get()
                || item == WonderlandLakeContent.SOAKED_CASE_NOTE.get()
                || PastWatchItem.isPastRelic(stack);
    }

    public static int findGiftSlot(Player player) {
        if (player == null) return -1;
        if (bondGain(player.getMainHandItem()) > 0) return player.getInventory().selected;
        int bestSlot = -1;
        int bestVal = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            int val = bondGain(player.getInventory().getItem(i));
            if (val > bestVal) {
                bestVal = val;
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    private PastRabbitGifts() {}
}
