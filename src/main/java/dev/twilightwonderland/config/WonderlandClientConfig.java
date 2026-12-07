package dev.twilightwonderland.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Client-only configuration for visual / animation compatibility toggles.
 */
public final class WonderlandClientConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue CUSTOM_FIRST_PERSON_ITEM_ANIMATIONS;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.push("animations");
        CUSTOM_FIRST_PERSON_ITEM_ANIMATIONS = builder.comment(
                        "启用本模组物品的自定义第一人称使用动画（例如镇静针的扎针动作）。",
                        "如与第一人称动作/武器动画类模组冲突，关闭此项即可退回原版动作。",
                        "Enable custom first-person item use animations (e.g. Sedative Syringe self-injection).",
                        "Disable this for maximum compatibility with third-party first-person animation mods.")
                .define("customFirstPersonItemAnimations", true);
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
}
