package dev.twilightwonderland.narrative;

import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Pure registry-ID mapping for fragmented Alice-in-Wonderland / Black-Souls item lore tooltips
 * on key Twilight Forest boss trophies, relics, scepters, maps, and castle blocks.
 */
public final class WonderlandItemLore {
    public record LoreKeys(String baseKey, String lowSenKey) {}

    private static final Map<ResourceLocation, String> TF_ITEM_GROUPS = Map.ofEntries(
            // Stage I — Courtyard Serpent (Garden Gatekeeper)
            tf("naga_trophy", "naga"),
            tf("naga_scale", "naga"),
            // Stage II — Scholar Lich in the Spire
            tf("lich_trophy", "lich"),
            tf("twilight_scepter", "lich_scepter"),
            tf("lifedrain_scepter", "lich_scepter"),
            tf("zombie_scepter", "lich_scepter"),
            tf("fortification_scepter", "lich_scepter"),
            // Stage III — Duchess's Pepper Cellar & Boiling Cauldron
            tf("minoshroom_trophy", "minoshroom"),
            tf("meef_stroganoff", "minoshroom"),
            tf("maze_wafer", "minoshroom"),
            tf("hydra_trophy", "hydra"),
            tf("fiery_blood", "hydra"),
            tf("hydra_chop", "hydra"),
            // Stage IV — Headless Chess Knights & Clockwork Tower of Red Tears
            tf("knight_phantom_trophy", "knights"),
            tf("knightmetal_ingot", "knights"),
            tf("knightmetal_ring", "knights"),
            tf("ur_ghast_trophy", "ur_ghast"),
            tf("fiery_tears", "ur_ghast"),
            tf("carminite", "ur_ghast"),
            tf("tower_key", "ur_ghast"),
            tf("experiment_115", "experiment_115"),
            // Stage V — Winterbell Stuffed Bear & Looking-Glass Queen
            tf("alpha_yeti_trophy", "alpha_yeti"),
            tf("alpha_yeti_fur", "alpha_yeti"),
            tf("snow_queen_trophy", "snow_queen"),
            tf("ice_bow", "snow_queen"),
            tf("triple_bow", "snow_queen"),
            tf("seeker_bow", "snow_queen"),
            tf("ender_bow", "snow_queen"),
            // Stage VI & Unique Final Castle — Briar Trial & Empty White Throne
            tf("lamp_of_cinders", "lamp_of_cinders"),
            tf("glass_sword", "glass_sword"),
            tf("castle_brick", "final_castle"),
            tf("worn_castle_brick", "final_castle"),
            tf("cracked_castle_brick", "final_castle"),
            tf("pink_castle_door", "final_castle"),
            tf("blue_castle_door", "final_castle"),
            tf("yellow_castle_door", "final_castle"),
            tf("violet_castle_door", "final_castle"),
            // Wonderland Curiosities — Looking-Glass Sheep, Stage Maps, Time Tree, Unmaking, Cycle Charms
            tf("quest_ram_trophy", "quest_ram"),
            tf("crumble_horn", "quest_ram"),
            tf("peacock_feather_fan", "quest_ram"),
            tf("magic_map", "magic_map"),
            tf("filled_magic_map", "magic_map"),
            tf("magic_map_focus", "magic_map"),
            tf("maze_map", "magic_map"),
            tf("filled_maze_map", "magic_map"),
            tf("time_sapling", "time_tree"),
            tf("hollow_time_log", "time_tree"),
            tf("transformation_powder", "transformation"),
            tf("uncrafting_table", "uncrafting"),
            tf("charm_of_life_1", "cycle_charm"),
            tf("charm_of_life_2", "cycle_charm"),
            tf("charm_of_keeping_1", "cycle_charm"),
            tf("charm_of_keeping_2", "cycle_charm"),
            tf("charm_of_keeping_3", "cycle_charm"),
            // Alice Attire Set — Progressive "I am Alice" Identity Fragments
            wl("alice_ribbon", "alice_ribbon"),
            wl("alice_shoes", "alice_shoes"),
            wl("alice_skirt", "alice_skirt"),
            wl("alice_dress", "alice_dress"),
            // Naga Dismemberment Trophies & Serpent Armor
            wl("naga_steak", "naga_steak"),
            wl("cooked_naga_steak", "cooked_naga_steak"),
            wl("giant_bone", "giant_bone"),
            wl("serpent_tooth", "serpent_tooth"),
            wl("serpent_head_shell", "serpent_head_shell"),
            wl("serpent_tail", "serpent_tail"),
            wl("naga_helmet", "naga_helmet"),
            wl("naga_boots", "naga_boots")
    );

    private static Map.Entry<ResourceLocation, String> tf(String itemPath, String group) {
        return Map.entry(new ResourceLocation("twilightforest", itemPath), group);
    }

    private static Map.Entry<ResourceLocation, String> wl(String itemPath, String group) {
        return Map.entry(new ResourceLocation("twilight_wonderland", itemPath), group);
    }

    public static Optional<LoreKeys> lookup(@Nullable ResourceLocation itemId) {
        if (itemId == null) return Optional.empty();
        String group = TF_ITEM_GROUPS.get(itemId);
        if (group == null) return Optional.empty();
        return Optional.of(new LoreKeys(
                "tooltip.twilight_wonderland.tf_lore." + group,
                "tooltip.twilight_wonderland.tf_lore." + group + ".low"));
    }

    public static Set<String> allGroups() {
        return Set.copyOf(TF_ITEM_GROUPS.values());
    }

    private WonderlandItemLore() {}
}
