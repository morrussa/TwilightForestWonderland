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
    public static final ForgeConfigSpec.BooleanValue HALLUCINATION_VISUALS;
    public static final ForgeConfigSpec.BooleanValue HALLUCINATION_ENTITY_DESYNC;
    public static final ForgeConfigSpec.BooleanValue HALLUCINATION_GROUND_DECALS;
    public static final ForgeConfigSpec.BooleanValue HALLUCINATION_CAMERA_OVERLAY;
    public static final ForgeConfigSpec.BooleanValue HALLUCINATION_UI_TOOLTIPS;
    public static final ForgeConfigSpec.BooleanValue HALLUCINATION_PHANTOM_SOUNDS;
    public static final ForgeConfigSpec.DoubleValue HALLUCINATION_MOTION_SCALE;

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
        builder.push("hallucinations");
        HALLUCINATION_VISUALS = builder.comment(
                        "本地幻觉视听总开关（高兼容纯客户端渲染，不依赖 PostChain/光影）。",
                        "Master client toggle for personal hallucination visuals and audio.")
                .define("enabled", true);
        HALLUCINATION_ENTITY_DESYNC = builder.comment(
                        "模块 A：本地实体相位错位、反关节凝视与林间静立幻影。")
                .define("entityDesync", true);
        HALLUCINATION_GROUND_DECALS = builder.comment(
                        "模块 B：本地回身渗血与反向湿血脚印贴花。")
                .define("groundDecals", true);
        HALLUCINATION_CAMERA_OVERLAY = builder.comment(
                        "模块 C1：呼吸感失焦 FOV、微弱镜头倾角与屏幕边缘毛细血管暗角。")
                .define("cameraAndOverlay", true);
        HALLUCINATION_UI_TOOLTIPS = builder.comment(
                        "模块 C2：血条微颤坏心残影与普通物品 Tooltip 临时污化。")
                .define("uiAndTooltips", true);
        HALLUCINATION_PHANTOM_SOUNDS = builder.comment(
                        "模块 C3：停步后贴耳延迟脚步、箱子轻合与低语幻听（无突脸尖叫）。")
                .define("phantomSounds", true);
        HALLUCINATION_MOTION_SCALE = builder.comment(
                        "幻觉镜头微晕与 FOV 波动倍率（0.0 = 完全防晕，1.0 = 默认强度）。",
                        "Camera sway and FOV breathing scale for hallucinations (0.0 disables motion completely).")
                .defineInRange("motionScale", 1.0D, 0.0D, 1.0D);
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

    public static boolean hallucinationVisualsEnabled() {
        return !SPEC.isLoaded() || HALLUCINATION_VISUALS.get();
    }

    public static boolean hallucinationEntityDesyncEnabled() {
        return hallucinationVisualsEnabled() && (!SPEC.isLoaded() || HALLUCINATION_ENTITY_DESYNC.get());
    }

    public static boolean hallucinationGroundDecalsEnabled() {
        return hallucinationVisualsEnabled() && (!SPEC.isLoaded() || HALLUCINATION_GROUND_DECALS.get());
    }

    public static boolean hallucinationCameraOverlayEnabled() {
        return hallucinationVisualsEnabled() && (!SPEC.isLoaded() || HALLUCINATION_CAMERA_OVERLAY.get());
    }

    public static boolean hallucinationUiTooltipsEnabled() {
        return hallucinationVisualsEnabled() && (!SPEC.isLoaded() || HALLUCINATION_UI_TOOLTIPS.get());
    }

    public static boolean hallucinationPhantomSoundsEnabled() {
        return hallucinationVisualsEnabled() && (!SPEC.isLoaded() || HALLUCINATION_PHANTOM_SOUNDS.get());
    }

    public static float hallucinationMotionScale() {
        if (!SPEC.isLoaded()) return 1.0F;
        return HALLUCINATION_MOTION_SCALE.get().floatValue();
    }
}
