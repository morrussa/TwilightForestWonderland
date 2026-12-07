package dev.twilightwonderland.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Client-only configuration for visual / animation compatibility toggles.
 */
public final class WonderlandClientConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue CUSTOM_FIRST_PERSON_ITEM_ANIMATIONS;
    public static final ForgeConfigSpec.BooleanValue MEDICINE_SCREEN_EFFECTS;
    public static final ForgeConfigSpec.BooleanValue AMBIENT_ITEM_LORE;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.push("animations");
        CUSTOM_FIRST_PERSON_ITEM_ANIMATIONS = builder.comment(
                        "启用本模组物品的自定义第一人称使用动画（例如镇静针的扎针动作）。",
                        "如与第一人称动作/武器动画类模组冲突，关闭此项即可退回原版动作。",
                        "Enable custom first-person item use animations (e.g. Sedative Syringe self-injection).",
                        "Disable this for maximum compatibility with third-party first-person animation mods.")
                .define("customFirstPersonItemAnimations", true);
        MEDICINE_SCREEN_EFFECTS = builder.comment(
                        "Short camera recoil and vignette when medicine suppresses an active incident.",
                        "Disable independently of hand animations; also respects the vanilla screen effect intensity.")
                .define("medicineScreenEffects", true);
        builder.pop();
        builder.push("text");
        AMBIENT_ITEM_LORE = builder.comment("Show extra story text on Twilight Forest items without holding Shift.")
                .define("alwaysShowItemLore", false);
        builder.pop();
        SPEC = builder.build();
    }

    public static boolean customFirstPersonAnimationsEnabled() {
        try {
            return SPEC.isLoaded() ? CUSTOM_FIRST_PERSON_ITEM_ANIMATIONS.get() : true;
        } catch (RuntimeException ignored) {
            return true;
        }
    }

    private WonderlandClientConfig() {}

    public static boolean medicineScreenEffectsEnabled() {
        return !SPEC.isLoaded() || MEDICINE_SCREEN_EFFECTS.get();
    }

    public static boolean alwaysShowItemLore() {
        return SPEC.isLoaded() && AMBIENT_ITEM_LORE.get();
    }
}
