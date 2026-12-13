package dev.twilightwonderland.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Client-only configuration for visual / animation compatibility toggles.
 */
public final class WonderlandClientConfig {
    public enum RabbitBodyRenderMode {
        COMPAT_ALEX,
        FULL_MODEL
    }

    public enum SkyClockStyle {
        ECLIPSE_DIAL,
        STAR_CONSTELLATION
    }

    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue CUSTOM_FIRST_PERSON_ITEM_ANIMATIONS;
    public static final ForgeConfigSpec.BooleanValue MEDICINE_SCREEN_EFFECTS;
    public static final ForgeConfigSpec.BooleanValue CINEMATIC_POST_PROCESSING;
    public static final ForgeConfigSpec.DoubleValue CINEMATIC_BLUR_INTENSITY;
    public static final ForgeConfigSpec.BooleanValue AMBIENT_ITEM_LORE;
    public static final ForgeConfigSpec.EnumValue<RabbitBodyRenderMode> RABBIT_BODY_RENDER_MODE;
    public static final ForgeConfigSpec.BooleanValue RABBIT_BODY_COMPAT_ACCESSORIES;
    public static final ForgeConfigSpec.BooleanValue RABBIT_BODY_FIRST_PERSON_HAND;
    public static final ForgeConfigSpec.BooleanValue HALLUCINATION_VISUALS;
    public static final ForgeConfigSpec.BooleanValue HALLUCINATION_ENTITY_DESYNC;
    public static final ForgeConfigSpec.BooleanValue HALLUCINATION_GROUND_DECALS;
    public static final ForgeConfigSpec.BooleanValue HALLUCINATION_CAMERA_OVERLAY;
    public static final ForgeConfigSpec.BooleanValue HALLUCINATION_UI_TOOLTIPS;
    public static final ForgeConfigSpec.BooleanValue HALLUCINATION_PHANTOM_SOUNDS;
    public static final ForgeConfigSpec.BooleanValue LOW_SEN_MUTES_BGM;
    public static final ForgeConfigSpec.DoubleValue HALLUCINATION_MOTION_SCALE;
    public static final ForgeConfigSpec.BooleanValue MAGIC_FOREST_ATMOSPHERE;
    public static final ForgeConfigSpec.BooleanValue MAGIC_FOREST_FOG;
    public static final ForgeConfigSpec.BooleanValue MAGIC_FOREST_PARTICLES;
    public static final ForgeConfigSpec.DoubleValue MAGIC_FOREST_PARTICLE_DENSITY;
    public static final ForgeConfigSpec.BooleanValue MAGIC_FOREST_FOLIAGE_TINT;
    public static final ForgeConfigSpec.BooleanValue MAGIC_FOREST_SKY_SHIMMER;
    public static final ForgeConfigSpec.EnumValue<SkyClockStyle> MAGIC_FOREST_SKY_CLOCK_STYLE;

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
        builder.push("cinematic");
        CINEMATIC_POST_PROCESSING = builder.comment(
                        "启用第一人称电影演出（如终城断头台）期间的真实 GPU 画面高斯模糊、视线重影、径向色散与光学暗角后处理。",
                        "采用独立私有 PostChain，不覆盖原版 GameRenderer 后处理；若与光影包或第三方渲染模组存在冲突，关闭此项即可平滑回退到纯叠加层模式。",
                        "Enable real GPU optical blur, double-vision ghosting, chromatic aberration, and lens vignette during first-person cinematics.",
                        "Uses a private PostChain with safe error fallback; disable if incompatible with specific shaderpacks or render mods.")
                .define("cinematicPostProcessing", true);
        CINEMATIC_BLUR_INTENSITY = builder.comment(
                        "电影演出 GPU 画面模糊与重影强度倍率（0.0 = 关闭模糊，1.0 = 默认电影强度，最大 1.5）。",
                        "Intensity multiplier for cinematic GPU optical blur and double-vision (0.0 disables blur, 1.0 is default).")
                .defineInRange("cinematicBlurIntensity", 1.0D, 0.0D, 1.5D);
        builder.pop();
        builder.push("text");
        AMBIENT_ITEM_LORE = builder.comment("Show extra story text on Twilight Forest items without holding Shift.")
                .define("alwaysShowItemLore", false);
        builder.pop();
        builder.push("rabbitBody");
        RABBIT_BODY_RENDER_MODE = builder.comment(
                        "玩家进入白兔躯壳后的外观渲染模式：",
                        "COMPAT_ALEX（默认）：原版 Alex 细臂白兔皮肤 + 轻量外部兔耳/小皇冠/怀表发饰/兔尾，对盔甲/光影/动作模组兼容性最高。",
                        "FULL_MODEL：OpenYSM 风格完整白兔 Geo 模型与第一人称手臂（实验性，如与第三方玩家模型模组冲突请切回 COMPAT_ALEX）。",
                        "Rendering mode while inhabiting the White Rabbit's body: COMPAT_ALEX (default, maximum mod compatibility) or FULL_MODEL (YSM-style full Geo model).")
                .defineEnum("renderMode", RabbitBodyRenderMode.COMPAT_ALEX);
        RABBIT_BODY_COMPAT_ACCESSORIES = builder.comment(
                        "兼容模式下是否显示附加在原版 Alex 模型上的外部兔子零件（立耳/折耳、小皇冠、怀表发饰、后腰蝴蝶结与兔尾）。",
                        "Show external rabbit accessories (ears, crown, watch bow, bustle bow & tail) in COMPAT_ALEX mode.")
                .define("compatAccessories", true);
        RABBIT_BODY_FIRST_PERSON_HAND = builder.comment(
                        "进入白兔躯壳后是否在第一人称视角使用白兔手臂外观。",
                        "Use White Rabbit arms in first-person view while inhabiting the White Rabbit's body.")
                .define("firstPersonHand", true);
        builder.pop();
        builder.push("hallucinations");
        HALLUCINATION_VISUALS = builder.comment(
                        "本地幻觉视听总开关（不安装 PostChain；光影兼容性需以实测为准）。",
                        "Master client toggle for personal hallucination visuals and audio.")
                .define("enabled", true);
        HALLUCINATION_ENTITY_DESYNC = builder.comment(
                        "模块 A：本地实体相位错位、反关节凝视与林间静立幻影。")
                .define("entityDesync", true);
        HALLUCINATION_GROUND_DECALS = builder.comment(
                        "模块 B：本地回身渗血与反向湿血脚印贴花。")
                .define("groundDecals", true);
        HALLUCINATION_CAMERA_OVERLAY = builder.comment(
                        "模块 C1：呼吸感 FOV 波动、微弱镜头倾角与屏幕边缘毛细血管暗角（不是真正的画面模糊）。")
                .define("cameraAndOverlay", true);
        HALLUCINATION_UI_TOOLTIPS = builder.comment(
                        "模块 C2：血条微颤坏心残影与普通物品 Tooltip 临时污化。")
                .define("uiAndTooltips", true);
        HALLUCINATION_PHANTOM_SOUNDS = builder.comment(
                        "模块 C3：停步后贴耳延迟脚步、箱子轻合与低语幻听（无突脸尖叫）。")
                .define("phantomSounds", true);
        LOW_SEN_MUTES_BGM = builder.comment(
                        "低 SEN（低于阈值）或白兔失控时自动静音背景音乐，营造《Black Souls》式死寂氛围。",
                        "Mute background music at Low SEN or during Future Rabbit meltdown (Black Souls style silence).")
                .define("lowSenMutesBgm", true);
        HALLUCINATION_MOTION_SCALE = builder.comment(
                        "幻觉镜头微晕与 FOV 波动倍率（0.0 = 完全防晕，1.0 = 默认强度）。",
                        "Camera sway and FOV breathing scale for hallucinations (0.0 disables motion completely).")
                .defineInRange("motionScale", 1.0D, 0.0D, 1.0D);
        builder.pop();
        builder.push("magicForest");
        MAGIC_FOREST_ATMOSPHERE = builder.comment(
                        "仙境魔法森林客户端氛围总开关（仅在 Wonderland 维度生效，不影响原版暮色森林）。",
                        "Master client toggle for Wonderland's enchanted forest atmosphere (fog, particles, canopy tint, and sky shimmer).")
                .define("enabled", true);
        MAGIC_FOREST_FOG = builder.comment(
                        "仙境林间靛紫暮雾与高/低 SEN 景深渐变（高兼容 ViewportEvent，不安装 PostChain）。",
                        "Enchanted indigo-violet twilight haze and dual-SEN fog depth in Wonderland.")
                .define("fog", true);
        MAGIC_FOREST_PARTICLES = builder.comment(
                        "仙境林间漂浮的暖金萤火微粒、落英花瓣与群系魔法浮尘。",
                        "Ambient glowing fireflies, drifting canopy petals, and biome-themed magical motes in Wonderland.")
                .define("particles", true);
        MAGIC_FOREST_PARTICLE_DENSITY = builder.comment(
                        "仙境林间魔法环境粒子密度倍率（0.0 = 关闭，1.0 = 默认，2.0 = 浓郁梦幻）。",
                        "Density multiplier for ambient Wonderland forest particles (0.0 disables, 1.0 is default).")
                .defineInRange("particleDensity", 1.0D, 0.0D, 2.0D);
        MAGIC_FOREST_FOLIAGE_TINT = builder.comment(
                        "仙境常规林地树冠与草地的魔法祖母绿/月光青蓝微调色（切换后重进区块或按 F3+A 立即刷新）。",
                        "Enchanted emerald-teal & moonlit canopy/grass tinting in Wonderland's woodland biomes.")
                .define("foliageTint", true);
        MAGIC_FOREST_SKY_SHIMMER = builder.comment(
                        "仙境夜幕高空的 00:00 天穹星象叠层（仅在 Wonderland 维度生效）。",
                        "00:00 celestial sky overlay high across Wonderland's twilight sky.")
                .define("skyShimmer", true);
        MAGIC_FOREST_SKY_CLOCK_STYLE = builder.comment(
                        "仙境夜空 00:00 表盘视觉风格：",
                        "STAR_CONSTELLATION（方案B，默认）：极简克制的十二星宫星轨钟面，融入暮色原生星空，低SEN或高阶时隐约显露23:58星线与暗红零点。",
                        "ECLIPSE_DIAL（方案A）：像素风暮色蚀月星盘，0阶高SEN时如朦胧银月，随怀表反转阶数与低SEN逐渐剥落显露青铜刻度与卡死的23:58双针。",
                        "Visual style of Wonderland's twilight sky clock: STAR_CONSTELLATION (default, subtle 12-star constellation dial woven into the starfield) or ECLIPSE_DIAL (pixel-art twilight eclipse astrolabe moon).")
                .defineEnum("skyClockStyle", SkyClockStyle.STAR_CONSTELLATION);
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

    public static boolean cinematicPostProcessingEnabled() {
        try {
            return !SPEC.isLoaded() || CINEMATIC_POST_PROCESSING.get();
        } catch (RuntimeException ignored) {
            return true;
        }
    }

    public static float cinematicBlurIntensity() {
        try {
            return !SPEC.isLoaded() ? 1.0F : CINEMATIC_BLUR_INTENSITY.get().floatValue();
        } catch (RuntimeException ignored) {
            return 1.0F;
        }
    }

    public static boolean alwaysShowItemLore() {
        return SPEC.isLoaded() && AMBIENT_ITEM_LORE.get();
    }

    public static RabbitBodyRenderMode rabbitBodyRenderMode() {
        try {
            return SPEC.isLoaded() ? RABBIT_BODY_RENDER_MODE.get() : RabbitBodyRenderMode.COMPAT_ALEX;
        } catch (RuntimeException ignored) {
            return RabbitBodyRenderMode.COMPAT_ALEX;
        }
    }

    public static boolean rabbitBodyCompatAccessoriesEnabled() {
        try {
            return !SPEC.isLoaded() || RABBIT_BODY_COMPAT_ACCESSORIES.get();
        } catch (RuntimeException ignored) {
            return true;
        }
    }

    public static boolean rabbitBodyFirstPersonHandEnabled() {
        try {
            return !SPEC.isLoaded() || RABBIT_BODY_FIRST_PERSON_HAND.get();
        } catch (RuntimeException ignored) {
            return true;
        }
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

    public static boolean lowSenMutesBgmEnabled() {
        try {
            return !SPEC.isLoaded() || LOW_SEN_MUTES_BGM.get();
        } catch (RuntimeException ignored) {
            return true;
        }
    }

    public static float hallucinationMotionScale() {
        if (!SPEC.isLoaded()) return 1.0F;
        return HALLUCINATION_MOTION_SCALE.get().floatValue();
    }

    public static boolean magicForestAtmosphereEnabled() {
        try {
            return !SPEC.isLoaded() || MAGIC_FOREST_ATMOSPHERE.get();
        } catch (RuntimeException ignored) {
            return true;
        }
    }

    public static boolean magicForestFogEnabled() {
        try {
            return magicForestAtmosphereEnabled() && (!SPEC.isLoaded() || MAGIC_FOREST_FOG.get());
        } catch (RuntimeException ignored) {
            return true;
        }
    }

    public static boolean magicForestParticlesEnabled() {
        try {
            return magicForestAtmosphereEnabled() && (!SPEC.isLoaded() || MAGIC_FOREST_PARTICLES.get());
        } catch (RuntimeException ignored) {
            return true;
        }
    }

    public static float magicForestParticleDensity() {
        try {
            if (!SPEC.isLoaded()) return 1.0F;
            return MAGIC_FOREST_PARTICLE_DENSITY.get().floatValue();
        } catch (RuntimeException ignored) {
            return 1.0F;
        }
    }

    public static boolean magicForestFoliageTintEnabled() {
        try {
            return magicForestAtmosphereEnabled() && (!SPEC.isLoaded() || MAGIC_FOREST_FOLIAGE_TINT.get());
        } catch (RuntimeException ignored) {
            return true;
        }
    }

    public static boolean magicForestSkyShimmerEnabled() {
        try {
            return magicForestAtmosphereEnabled() && (!SPEC.isLoaded() || MAGIC_FOREST_SKY_SHIMMER.get());
        } catch (RuntimeException ignored) {
            return true;
        }
    }

    public static SkyClockStyle magicForestSkyClockStyle() {
        try {
            return SPEC.isLoaded() ? MAGIC_FOREST_SKY_CLOCK_STYLE.get() : SkyClockStyle.STAR_CONSTELLATION;
        } catch (RuntimeException ignored) {
            return SkyClockStyle.STAR_CONSTELLATION;
        }
    }
}
