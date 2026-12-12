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
 * Seven scattered Wonderland archive folios found across Twilight Forest structure chests and the
 * Final Castle gazebo. Each records an incomplete, in-world observation of the forest stopped at
 * 00:00, its overwritten scars, and the wardens pinning its chapters in place.
 */
public final class WonderlandArchiveBooks {
    public static final String FOLIO_TAG = TwilightWonderland.MOD_ID + ":archive_folio";
    public static final int ALL_FOLIOS_MASK = 0x7F;

    public enum Folio {
        RABBIT_HOLE("rabbit_hole", 3, "— / 00:00"),
        TEA_PARTY("tea_party", 3, "05:59"),
        DUCHESS_SOUP("duchess_soup", 3, "No. 14"),
        SPIRE_PORTRAIT("spire_portrait", 3, "Unsigned"),
        RED_TRIAL("red_trial", 3, "115"),
        LOOKING_GLASS("looking_glass", 3, "00:00"),
        GOING_TO_ALICE("going_to_alice", 4, "A. / 00:00");

        private final String id;
        private final int pageCount;
        private final String archiveAuthor;

        Folio(String id, int pageCount, String archiveAuthor) {
            this.id = id;
            this.pageCount = pageCount;
            this.archiveAuthor = archiveAuthor;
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

        public String archiveAuthor() {
            return archiveAuthor;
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
            Map.entry(new ResourceLocation(TwilightWonderland.MOD_ID, "chests/paper_boat_jetty"), new LootRoll(Folio.RABBIT_HOLE, 0.55F)),
            Map.entry(new ResourceLocation(TwilightWonderland.MOD_ID, "chests/sunken_lake_salvage"), new LootRoll(Folio.RABBIT_HOLE, 0.45F)),
            Map.entry(new ResourceLocation(TwilightWonderland.MOD_ID, "chests/lighthouse_sunken_crypt"), new LootRoll(Folio.RABBIT_HOLE, 0.70F)),
            // Folio II: Medium/Large Hills, Graveyards, Basements (Endless Tea Party & Dormouse)
            entry("chests/hill_2", Folio.TEA_PARTY, 0.38F),
            entry("chests/hill_3", Folio.TEA_PARTY, 0.45F),
            entry("chests/graveyard", Folio.TEA_PARTY, 0.60F),
            Map.entry(new ResourceLocation(TwilightWonderland.MOD_ID, "chests/broken_swing_memorial"), new LootRoll(Folio.TEA_PARTY, 0.55F)),
            Map.entry(new ResourceLocation(TwilightWonderland.MOD_ID, "chests/sunken_tea_table"), new LootRoll(Folio.TEA_PARTY, 0.50F)),
            Map.entry(new ResourceLocation(TwilightWonderland.MOD_ID, "chests/sunken_ward_cache"), new LootRoll(Folio.RED_TRIAL, 0.40F)),
            Map.entry(new ResourceLocation(TwilightWonderland.MOD_ID, "chests/sunken_ward_sanctum"), new LootRoll(Folio.LOOKING_GLASS, 0.65F)),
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
        tag.putString("title", "00:00 · " + (folio.ordinal() + 1));
        tag.putString("author", folio.archiveAuthor());
        // Generation 2 ("Tattered") fits waterlogged / singed archive fragments
        tag.putInt("generation", 2);
        tag.putBoolean("resolved", true);

        ListTag pages = new ListTag();
        for (int page = 1; page <= folio.pageCount(); page++) {
            pages.add(StringTag.valueOf(Component.Serializer.toJson(
                    Component.translatable(folio.pageKey(page)))));
        }
        tag.put("pages", pages);
        book.setHoverName(Component.translatable(folio.titleKey())
                .withStyle(style -> style.withItalic(false).withColor(ChatFormatting.GRAY)));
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
