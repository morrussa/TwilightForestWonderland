package dev.twilightwonderland.narrative;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Seven scattered Wonderland dark-fairytale folios ("仙境童话残卷") found across Twilight Forest
 * structure chests and the Final Castle gazebo. Reading them pieces together the fate of "Alice"
 * and the previous watch-bearers; showing them to the Zero-Hour White Rabbit records them in her
 * archive, deepens your Covenant bond, and draws out unsettling mastermind commentary.
 */
public final class WonderlandArchiveBooks {
    public static final String FOLIO_TAG = TwilightWonderland.MOD_ID + ":archive_folio";
    public static final int ALL_FOLIOS_MASK = 0x7F;

    public enum Folio {
        RABBIT_HOLE("rabbit_hole", 3),
        TEA_PARTY("tea_party", 3),
        DUCHESS_SOUP("duchess_soup", 3),
        SPIRE_PORTRAIT("spire_portrait", 3),
        RED_TRIAL("red_trial", 3),
        LOOKING_GLASS("looking_glass", 3),
        GOING_TO_ALICE("going_to_alice", 4);

        private final String id;
        private final int pageCount;

        Folio(String id, int pageCount) {
            this.id = id;
            this.pageCount = pageCount;
        }

        public String id() {
            return id;
        }

        public int bit() {
            return 1 << ordinal();
        }

        public int pageCount() {
            return pageCount;
        }

        public String titleKey() {
            return "book.twilight_wonderland.folio." + id + ".title";
        }

        public String subtitleKey() {
            return "tooltip.twilight_wonderland.folio." + id;
        }

        public String pageKey(int page) {
            return "book.twilight_wonderland.folio." + id + ".page" + page;
        }

        public String companionCommentKey() {
            return "dialogue.twilight_wonderland.companion.folio." + id;
        }

        @Nullable
        public static Folio byId(@Nullable String raw) {
            if (raw == null || raw.isEmpty()) return null;
            String normalized = raw.toLowerCase(Locale.ROOT);
            for (Folio folio : values()) {
                if (folio.id.equals(normalized)) return folio;
            }
            return null;
        }
    }

    public record LootRoll(Folio folio, float chance) {}

    private static final Map<ResourceLocation, LootRoll> CHEST_ROLLS = Map.ofEntries(
            // Folio I: Wells, Hedge Mazes, Small Hills, Tree Caches
            entry("chests/well", Folio.RABBIT_HOLE, 0.50F),
            entry("chests/fancy_well", Folio.RABBIT_HOLE, 0.70F),
            entry("chests/hedge_maze", Folio.RABBIT_HOLE, 0.45F),
            entry("chests/hill_1", Folio.RABBIT_HOLE, 0.35F),
            entry("chests/tree_cache", Folio.RABBIT_HOLE, 0.40F),
            entry("chests/quest_grove_dropper", Folio.RABBIT_HOLE, 0.65F),
            // Folio II: Medium/Large Hills, Graveyards, Basements (Endless Tea Party & Dormouse)
            entry("chests/hill_2", Folio.TEA_PARTY, 0.38F),
            entry("chests/hill_3", Folio.TEA_PARTY, 0.45F),
            entry("chests/graveyard", Folio.TEA_PARTY, 0.60F),
            entry("chests/basement", Folio.TEA_PARTY, 0.50F),
            entry("chests/foundation_basement", Folio.TEA_PARTY, 0.50F),
            // Folio III: Labyrinth & Pepper Swamp (Duchess's Kitchen)
            entry("chests/labyrinth_room", Folio.DUCHESS_SOUP, 0.35F),
            entry("chests/labyrinth_dead_end", Folio.DUCHESS_SOUP, 0.42F),
            entry("chests/labyrinth_vault", Folio.DUCHESS_SOUP, 0.70F),
            entry("chests/labyrinth_vault_jackpot", Folio.DUCHESS_SOUP, 0.85F),
            // Folio IV: Lich Spire Libraries (Scholar's Portraits of Alice)
            entry("chests/tower_library", Folio.SPIRE_PORTRAIT, 0.65F),
            entry("chests/tower_room", Folio.SPIRE_PORTRAIT, 0.35F),
            // Folio V: Stronghold & Dark Tower (Headless Knights & Red Court)
            entry("chests/stronghold_room", Folio.RED_TRIAL, 0.32F),
            entry("chests/stronghold_cache", Folio.RED_TRIAL, 0.45F),
            entry("chests/stronghold_boss", Folio.RED_TRIAL, 0.75F),
            entry("chests/darktower_cache", Folio.RED_TRIAL, 0.40F),
            entry("chests/darktower_key", Folio.RED_TRIAL, 0.55F),
            entry("chests/darktower_boss", Folio.RED_TRIAL, 0.80F),
            // Folio VI: Aurora Palace & Winterbell Mirrors (Alice 02-D)
            entry("chests/aurora_cache", Folio.LOOKING_GLASS, 0.45F),
            entry("chests/aurora_room", Folio.LOOKING_GLASS, 0.60F),
            // Folio VII: Highlands & Troll Vaults ("I'm going to Alice")
            entry("chests/troll_garden", Folio.GOING_TO_ALICE, 0.45F),
            entry("chests/troll_vault", Folio.GOING_TO_ALICE, 0.75F),
            entry("chests/troll_vault_with_lamp", Folio.GOING_TO_ALICE, 0.90F)
    );

    private static Map.Entry<ResourceLocation, LootRoll> entry(String path, Folio folio, float chance) {
        return Map.entry(new ResourceLocation("twilightforest", path), new LootRoll(folio, chance));
    }

    public static Optional<LootRoll> lootMapping(@Nullable ResourceLocation tableId) {
        if (tableId == null) return Optional.empty();
        return Optional.ofNullable(CHEST_ROLLS.get(tableId));
    }

    public static ItemStack create(Folio folio) {
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        CompoundTag tag = book.getOrCreateTag();
        tag.putString(FOLIO_TAG, folio.id());
        tag.putString("title", "Alice #" + (folio.ordinal() + 1));
        tag.putString("author", "L. C. / 00:00");
        // Generation 2 ("Tattered") fits torn black-fairytale archive manuscripts
        tag.putInt("generation", 2);
        tag.putBoolean("resolved", true);

        ListTag pages = new ListTag();
        for (int page = 1; page <= folio.pageCount(); page++) {
            pages.add(StringTag.valueOf(Component.Serializer.toJson(
                    Component.translatable(folio.pageKey(page)))));
        }
        tag.put("pages", pages);
        book.setHoverName(Component.translatable(folio.titleKey()).withStyle(ChatFormatting.LIGHT_PURPLE));
        return book;
    }

    public static Optional<Folio> identify(ItemStack stack) {
        if (stack.isEmpty() || !stack.is(Items.WRITTEN_BOOK) || !stack.hasTag()) {
            return Optional.empty();
        }
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(FOLIO_TAG, Tag.TAG_STRING)) {
            return Optional.empty();
        }
        return Optional.ofNullable(Folio.byId(tag.getString(FOLIO_TAG)));
    }

    public static int countCollected(int archiveMask) {
        return Integer.bitCount(archiveMask & ALL_FOLIOS_MASK);
    }

    private WonderlandArchiveBooks() {}
}
