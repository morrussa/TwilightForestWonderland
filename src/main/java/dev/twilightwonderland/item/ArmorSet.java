package dev.twilightwonderland.item;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The same roster is used for combat, item attributes, and the client tooltip. */
public enum ArmorSet {
    ALICE(List.of(
            wl("alice_ribbon"), wl("alice_dress"), wl("alice_skirt"), wl("alice_shoes"))),
    NAGA(List.of(
            wl("naga_helmet"), tf("naga_chestplate"), tf("naga_leggings"), wl("naga_boots"))),
    IRONWOOD(material("ironwood")),
    STEELEAF(material("steeleaf")),
    KNIGHTMETAL(material("knightmetal")),
    PHANTOM(List.of(tf("phantom_helmet"), tf("phantom_chestplate"))),
    FIERY(material("fiery")),
    ARCTIC(material("arctic")),
    YETI(material("yeti"));

    private static final Map<ResourceLocation, ArmorSet> BY_ITEM = new HashMap<>();
    static {
        for (ArmorSet set : values()) {
            for (ResourceLocation item : set.pieces) {
                BY_ITEM.put(item, set);
            }
        }
    }

    private final String translationKey = "tooltip.twilight_wonderland.armor_set." + name().toLowerCase(Locale.ROOT);
    private final List<ResourceLocation> pieces;

    ArmorSet(List<ResourceLocation> pieces) {
        this.pieces = List.copyOf(pieces);
    }

    private static List<ResourceLocation> material(String material) {
        return List.of(tf(material + "_helmet"), tf(material + "_chestplate"),
                tf(material + "_leggings"), tf(material + "_boots"));
    }

    private static ResourceLocation tf(String path) {
        return new ResourceLocation("twilightforest", path);
    }

    private static ResourceLocation wl(String path) {
        return new ResourceLocation(TwilightWonderland.MOD_ID, path);
    }

    public List<ResourceLocation> pieces() {
        return pieces;
    }

    public String translationKey() {
        return translationKey;
    }

    @Nullable
    public static ArmorSet of(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof ArmorItem
                ? BY_ITEM.get(ForgeRegistries.ITEMS.getKey(stack.getItem())) : null;
    }

    @Nullable
    public static ArmorSet inSlot(ItemStack stack, EquipmentSlot slot) {
        return stack.getItem() instanceof ArmorItem armor && armor.getEquipmentSlot() == slot ? of(stack) : null;
    }

    public static Worn inspect(LivingEntity wearer) {
        return new Worn(wornIn(wearer, EquipmentSlot.HEAD), wornIn(wearer, EquipmentSlot.CHEST),
                wornIn(wearer, EquipmentSlot.LEGS), wornIn(wearer, EquipmentSlot.FEET));
    }

    @Nullable
    private static ArmorSet wornIn(LivingEntity wearer, EquipmentSlot slot) {
        return inSlot(wearer.getItemBySlot(slot), slot);
    }

    public record Worn(@Nullable ArmorSet head, @Nullable ArmorSet chest,
                       @Nullable ArmorSet legs, @Nullable ArmorSet feet) {
        public int count(ArmorSet set) {
            return (head == set ? 1 : 0) + (chest == set ? 1 : 0) + (legs == set ? 1 : 0) + (feet == set ? 1 : 0);
        }

        public boolean hasPair(ArmorSet set) {
            return count(set) >= 2;
        }

        public boolean hasFour(ArmorSet set) {
            return head == set && chest == set && legs == set && feet == set;
        }
    }
}
