package dev.twilightwonderland.messenger;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class MessengerBook {
    public static final String MARKER = TwilightWonderland.MOD_ID + ":rabbit_letter";

    public static ItemStack create() {
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        var tag = book.getOrCreateTag();
        tag.putBoolean(MARKER, true);
        tag.putString("title", "00:00");
        tag.putString("author", "Alice / 00:00");
        tag.putInt("generation", 3);
        // Translation components resolve on the recipient's client, not the server's locale.
        tag.putBoolean("resolved", true);
        ListTag pages = new ListTag();
        for (int page = 1; page <= 4; page++)
            pages.add(StringTag.valueOf(Component.Serializer.toJson(
                    Component.translatable("book.twilight_wonderland.rabbit.page" + page))));
        tag.put("pages", pages);
        book.setHoverName(Component.translatable("book.twilight_wonderland.rabbit.title"));
        return book;
    }

    private MessengerBook() {}
}
