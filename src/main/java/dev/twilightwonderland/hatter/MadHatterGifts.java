package dev.twilightwonderland.hatter;

import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Tea sweets & millinery gift preferences for Mad Hatter.
 * Loved gifts (+12 bond): wonderland tea sweets & confections.
 * Liked gifts (+8 bond): sugar, berries, red thread/dyes, brass/clockwork curios, flowers.
 */
public final class MadHatterGifts {
    public static final int LOVED_BOND = 12;
    public static final int LIKED_BOND = 8;

    public static int bondGain(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 0;
        Item item = stack.getItem();
        if (item == WonderlandItems.FUTURE_SUGAR.get()
                || item == WonderlandItems.EAT_ME.get()
                || item == WonderlandItems.DRINK_ME.get()
                || item == Items.CAKE
                || item == Items.COOKIE
                || item == Items.PUMPKIN_PIE
                || item == Items.HONEY_BOTTLE
                || item == Items.GOLDEN_APPLE) {
            return LOVED_BOND;
        }
        if (item == Items.SUGAR
                || item == Items.SWEET_BERRIES
                || item == Items.STRING
                || item == Items.RED_WOOL
                || item == Items.RED_DYE
                || item == Items.GOLD_INGOT
                || item == Items.CLOCK
                || item == Items.FEATHER
                || item == Items.POPPY
                || item == Items.ROSE_BUSH) {
            return LIKED_BOND;
        }
        return 0;
    }

    /** Returns inventory slot index (prioritizing main hand / offhand, then highest-value gift), or -1 if none. */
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

    private MadHatterGifts() {}
}
