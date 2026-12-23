package dev.twilightwonderland.town;

import dev.twilightwonderland.decor.WonderlandDecorContent;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.morrow.MorrowBlocks;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.ItemLike;

/** Each shop buys a local material and sells three wares. No watch, boss or archive gates. */
final class TownMarket {
    static void stock(TownAddress shop, MerchantOffers offers) {
        switch (shop) {
            case FLORIST -> {
                buy(offers, Items.DANDELION, 12);
                sell(offers, 1, Items.FLOWER_POT, 4);
                sell(offers, 2, Items.FLOWERING_AZALEA, 3);
                sell(offers, 3, WonderlandDecorContent.PAINTED_ROSE_ITEM.get(), 2);
            }
            case APOTHECARY -> {
                buy(offers, Items.SPIDER_EYE, 8);
                sell(offers, 1, Items.HONEY_BOTTLE, 2);
                sell(offers, 3, WonderlandItems.DRINK_ME.get(), 1);
                sell(offers, 6, WonderlandItems.SEDATIVE_TABLETS.get(), 1);
            }
            case COLLECTOR -> {
                buy(offers, Items.COPPER_INGOT, 12);
                sell(offers, 2, MorrowBlocks.BRASS.get(), 4);
                sell(offers, 3, MorrowBlocks.DIAL_BRICKS.get(), 4);
                sell(offers, 5, WonderlandDecorContent.ZERO_CLOCK_POST_ITEM.get(), 1);
            }
            case BAKER -> {
                buy(offers, Items.WHEAT, 20);
                sell(offers, 1, Items.BREAD, 5);
                sell(offers, 1, Items.COOKIE, 12);
                sell(offers, 3, WonderlandItems.EAT_ME.get(), 2);
            }
            case TAILOR -> {
                buy(offers, Items.STRING, 16);
                sell(offers, 1, Items.CYAN_CARPET, 6);
                sell(offers, 2, Items.PINK_CANDLE, 4);
                sell(offers, 4, WonderlandDecorContent.WONDERLAND_SWING_ITEM.get(), 1);
            }
            case POSTMASTER -> {
                buy(offers, Items.PAPER, 24);
                sell(offers, 1, WonderlandItems.PAPER_BOAT.get(), 1);
                sell(offers, 2, Items.WRITABLE_BOOK, 1);
                sell(offers, 2, WonderlandDecorContent.SCATTERED_PAGES_ITEM.get(), 4);
            }
            case GROWER -> {
                buy(offers, Items.BROWN_MUSHROOM, 12);
                sell(offers, 1, Items.RED_MUSHROOM, 5);
                sell(offers, 2, Items.MUSHROOM_STEM, 8);
                sell(offers, 2, Items.RED_MUSHROOM_BLOCK, 8);
            }
        }
    }

    private static void buy(MerchantOffers offers, ItemLike goods, int amount) {
        offers.add(new MerchantOffer(new ItemStack(goods, amount), new ItemStack(Items.EMERALD), 6, 1, 0));
    }

    private static void sell(MerchantOffers offers, int price, ItemLike goods, int amount) {
        offers.add(new MerchantOffer(new ItemStack(Items.EMERALD, price), new ItemStack(goods, amount), 6, 1, 0));
    }

    private TownMarket() {}
}
