package dev.twilightwonderland.client.forest;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import javax.annotation.Nullable;
import java.util.Map;

/**
 * Pure color, fog-depth, 00:00 sky dial strength, and dual-SEN woodland foliage tint palette for
 * Wonderland's dark-fairytale stage.
 *
 * <p>Designed around Wonderland's dual-SEN visual language:
 * <ul>
 *   <li><b>High SEN</b>: Painted Alice-storybook twilight—indigo-lavender mist, cool storybook
 *       slate-teal &amp; periwinkle-jade canopies (deliberately distinct from native Twilight
 *       Forest's warm yellow-green), and a champagne-gold 00:00 celestial clock dial overhead.</li>
 *   <li><b>Low SEN</b>: The fairytale stage peels back into cold clinical Ward-115 ash-slate fog,
 *       desaturated waterlogged-paper foliage, tighter sightlines, and a fractured cold dial.</li>
 * </ul>
 */
public final class ForestAtmospherePalette {
    public record Rgb(float r, float g, float b) {
        public Rgb lerp(Rgb other, float t) {
            float c = Mth.clamp(t, 0.0F, 1.0F);
            return new Rgb(
                    Mth.lerp(c, r, other.r),
                    Mth.lerp(c, g, other.g),
                    Mth.lerp(c, b, other.b));
        }
    }

    public record FogProfile(
            Rgb highSenColor,
            Rgb lowSenColor,
            float highSenNearScale,
            float highSenFarScale,
            float highSenMaxFar,
            float lowSenNearScale,
            float lowSenFarScale,
            float lowSenMaxFar,
            float auroraStrength,
            boolean tintWoodlandFoliage
    ) {
        public Rgb fogColor(float senFactor) {
            return lowSenColor.lerp(highSenColor, senFactor);
        }

        public float nearPlane(float renderDistance, float senFactor) {
            float scale = Mth.lerp(senFactor, lowSenNearScale, highSenNearScale);
            return Math.max(4.5F, renderDistance * scale);
        }

        public float farPlane(float renderDistance, float senFactor) {
            float scale = Mth.lerp(senFactor, lowSenFarScale, highSenFarScale);
            float maxFar = Mth.lerp(senFactor, lowSenMaxFar, highSenMaxFar);
            return Mth.clamp(renderDistance * scale, 28.0F, maxFar);
        }
    }

    public enum Theme {
        /** Core Wonderland Woods: storybook indigo-orchid mist -> cold clinical Ward-115 ash-slate. */
        MAGIC_WOODS(new FogProfile(
                new Rgb(0.205F, 0.185F, 0.385F),
                new Rgb(0.132F, 0.144F, 0.165F),
                0.08F, 0.58F, 86.0F,
                0.04F, 0.34F, 48.0F,
                1.05F, true)),
        /** Enchanted Forest ("油彩花园"): luminous orchid-indigo -> dried crimson-ash haze. */
        PAINTED_GARDEN(new FogProfile(
                new Rgb(0.238F, 0.188F, 0.425F),
                new Rgb(0.158F, 0.106F, 0.128F),
                0.09F, 0.62F, 92.0F,
                0.04F, 0.36F, 52.0F,
                1.15F, false)),
        /** Mushroom Forests ("水烟孢子林"): hookah blue-plum haze -> suffocating grey-violet smoke. */
        SPORE_WOODS(new FogProfile(
                new Rgb(0.205F, 0.180F, 0.375F),
                new Rgb(0.128F, 0.124F, 0.155F),
                0.07F, 0.54F, 80.0F,
                0.04F, 0.32F, 46.0F,
                0.95F, true)),
        /** Spooky Forest ("六点钟茶席林"): porcelain lavender tea-mist -> cold gravestone slate. */
        TEA_WOODS(new FogProfile(
                new Rgb(0.235F, 0.212F, 0.325F),
                new Rgb(0.126F, 0.130F, 0.148F),
                0.07F, 0.50F, 74.0F,
                0.04F, 0.30F, 42.0F,
                0.65F, false)),
        /** Lake of Tears ("泪水之湖"): misty cerulean-indigo horizon harmonizing with deep lake water. */
        LAKE_OF_TEARS(new FogProfile(
                new Rgb(0.155F, 0.210F, 0.345F),
                new Rgb(0.108F, 0.126F, 0.172F),
                0.22F, 0.88F, 140.0F,
                0.15F, 0.68F, 102.0F,
                1.05F, true)),
        /** Swamp ("胡椒浓汤厨房"): moody pepper-steam plum vapor. */
        BOILING_KITCHEN(new FogProfile(
                new Rgb(0.182F, 0.168F, 0.230F),
                new Rgb(0.138F, 0.122F, 0.132F),
                0.14F, 0.72F, 102.0F,
                0.09F, 0.54F, 74.0F,
                0.55F, false)),
        /** Fire Swamp: smoky ember-violet twilight haze. */
        FIRE_KITCHEN(new FogProfile(
                new Rgb(0.245F, 0.145F, 0.185F),
                new Rgb(0.172F, 0.095F, 0.108F),
                0.15F, 0.74F, 104.0F,
                0.10F, 0.56F, 76.0F,
                0.40F, false)),
        /** Dark Forest ("无名黑林"): deep midnight indigo, never brighter than TF's oppressive canopy. */
        NAMELESS_WOODS(new FogProfile(
                new Rgb(0.048F, 0.042F, 0.088F),
                new Rgb(0.028F, 0.024F, 0.045F),
                0.08F, 0.52F, 68.0F,
                0.06F, 0.42F, 52.0F,
                0.00F, false)),
        /** Snowy Forest & Glacier ("冬铃镜原"): moonlit frost-periwinkle mirror mist. */
        WINTERBELL_MIRROR(new FogProfile(
                new Rgb(0.275F, 0.315F, 0.445F),
                new Rgb(0.215F, 0.232F, 0.268F),
                0.20F, 0.85F, 128.0F,
                0.14F, 0.66F, 94.0F,
                1.20F, false)),
        /** Highlands & Thornlands ("荆棘审庭"): storm-slate rose-violet mist. */
        BRIAR_COURT(new FogProfile(
                new Rgb(0.190F, 0.165F, 0.258F),
                new Rgb(0.142F, 0.118F, 0.145F),
                0.18F, 0.82F, 124.0F,
                0.12F, 0.64F, 90.0F,
                0.55F, false)),
        /** Final Plateau ("纯白终城"): pale storybook ivory-lavender -> sterile fluorescent ward white-grey. */
        WHITE_CASTLE(new FogProfile(
                new Rgb(0.360F, 0.352F, 0.435F),
                new Rgb(0.338F, 0.352F, 0.362F),
                0.24F, 0.90F, 148.0F,
                0.18F, 0.72F, 110.0F,
                0.80F, false));

        private final FogProfile profile;

        Theme(FogProfile profile) {
            this.profile = profile;
        }

        public FogProfile profile() {
            return profile;
        }
    }

    private static final Map<ResourceLocation, Theme> BIOME_THEMES = Map.ofEntries(
            tf("forest", Theme.MAGIC_WOODS),
            tf("dense_forest", Theme.MAGIC_WOODS),
            tf("firefly_forest", Theme.MAGIC_WOODS),
            tf("clearing", Theme.MAGIC_WOODS),
            tf("oak_savannah", Theme.MAGIC_WOODS),
            tf("stream", Theme.MAGIC_WOODS),
            tf("lake", Theme.MAGIC_WOODS),
            Map.entry(new ResourceLocation(TwilightWonderland.MOD_ID, "lake_of_tears"), Theme.LAKE_OF_TEARS),
            tf("enchanted_forest", Theme.PAINTED_GARDEN),
            tf("mushroom_forest", Theme.SPORE_WOODS),
            tf("dense_mushroom_forest", Theme.SPORE_WOODS),
            tf("spooky_forest", Theme.TEA_WOODS),
            tf("swamp", Theme.BOILING_KITCHEN),
            tf("fire_swamp", Theme.FIRE_KITCHEN),
            tf("dark_forest", Theme.NAMELESS_WOODS),
            tf("dark_forest_center", Theme.NAMELESS_WOODS),
            tf("snowy_forest", Theme.WINTERBELL_MIRROR),
            tf("glacier", Theme.WINTERBELL_MIRROR),
            tf("highlands", Theme.BRIAR_COURT),
            tf("thornlands", Theme.BRIAR_COURT),
            tf("final_plateau", Theme.WHITE_CASTLE)
    );

    private static Map.Entry<ResourceLocation, Theme> tf(String path, Theme theme) {
        return Map.entry(new ResourceLocation("twilightforest", path), theme);
    }

    public static Theme themeForBiome(@Nullable ResourceLocation biomeId) {
        if (biomeId == null) return Theme.MAGIC_WOODS;
        return BIOME_THEMES.getOrDefault(biomeId, Theme.MAGIC_WOODS);
    }

    /**
     * Smoothstep transition between Low SEN (0.0) and High SEN (1.0) centered gently above the
     * low-SEN threshold so visual atmosphere peels and blooms organically without abrupt popping.
     */
    public static float senFactor(int sen, int lowSenThreshold) {
        float low = lowSenThreshold - 8.0F;
        float high = lowSenThreshold + 24.0F;
        float t = Mth.clamp((sen - low) / Math.max(1.0F, high - low), 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    /** Quantizes {@code senFactor} into 4 discrete chunk-tint bands (0..3) to avoid frequent rebuilds. */
    public static int senTintBand(float senFactor) {
        return Mth.clamp(Math.round(Mth.clamp(senFactor, 0.0F, 1.0F) * 3.0F), 0, 3);
    }

    /** Converts a discrete chunk-tint band (0..3) back into a normalized {@code [0, 1]} factor. */
    public static float bandToSenFactor(int band) {
        return Mth.clamp(band, 0, 3) / 3.0F;
    }

    /** High-SEN default overload retained for callers and tests that do not supply a SEN factor. */
    public static int tintFoliage(int vanillaColor, @Nullable ResourceLocation biomeId, int x, int z) {
        return tintFoliage(vanillaColor, biomeId, x, z, 1.0F);
    }

    /**
     * Dual-SEN woodland canopy tint:
     * <ul>
     *   <li>High SEN (1.0): cool Alice-storybook slate-teal &amp; periwinkle-indigo canopy, clearly
     *       distinguished at a glance from native Twilight Forest's warm yellow-green oak leaves.</li>
     *   <li>Low SEN (0.0): desaturated cold waterlogged ash-slate foliage as the painted fairytale
     *       peels away toward Ward 115.</li>
     * </ul>
     */
    public static int tintFoliage(int vanillaColor, @Nullable ResourceLocation biomeId, int x, int z, float senFactor) {
        Theme theme = themeForBiome(biomeId);
        if (!theme.profile().tintWoodlandFoliage()) {
            return vanillaColor;
        }
        float sen = Mth.clamp(senFactor, 0.0F, 1.0F);
        float waveA = 0.5F + 0.5F * (float) Math.sin(x * 0.055D + z * 0.041D);
        float waveB = 0.5F + 0.5F * (float) Math.cos(x * 0.023D - z * 0.067D + 1.4D);
        float violetPocket = Mth.clamp((waveA * waveB - 0.30F) * 1.50F, 0.0F, 1.0F);

        int highTarget;
        if (theme == Theme.SPORE_WOODS) {
            highTarget = lerpRgb(0x2B6F6C, 0x455E88, 0.36F + violetPocket * 0.30F);
        } else {
            // Core Wonderland woods: keep native Twilight Forest deep evergreen identity,
            // nudged gently toward moonlit pine-teal with whisper-faint twilight indigo pockets.
            int pineTeal = lerpRgb(0x2A7A58, 0x266B76, waveA * 0.68F);
            highTarget = lerpRgb(pineTeal, 0x3D5A8C, violetPocket * 0.36F);
        }

        // Low SEN: cold desaturated Ward-115 ash-slate & damp paper grey-green
        int lowTarget = lerpRgb(0x465258, 0x3D434F, waveA * 0.58F + violetPocket * 0.25F);
        int target = lerpRgb(lowTarget, highTarget, sen);
        float blend = Mth.lerp(sen, 0.82F, 0.56F);
        return lerpRgb(vanillaColor, target, blend);
    }

    /** High-SEN default overload retained for callers and tests that do not supply a SEN factor. */
    public static int tintGrass(int vanillaColor, @Nullable ResourceLocation biomeId, int x, int z) {
        return tintGrass(vanillaColor, biomeId, x, z, 1.0F);
    }

    /**
     * Dual-SEN woodland grass tint: cool storybook blue-jade at High SEN so white/crimson painted
     * roses, yellowed case pages, brass 00:00 posts, and checkerboard flagstones pop crisply; peels
     * into pale sickly damp-moss ash at Low SEN.
     */
    public static int tintGrass(int vanillaColor, @Nullable ResourceLocation biomeId, int x, int z, float senFactor) {
        Theme theme = themeForBiome(biomeId);
        if (!theme.profile().tintWoodlandFoliage()) {
            return vanillaColor;
        }
        float sen = Mth.clamp(senFactor, 0.0F, 1.0F);
        float wave = 0.5F + 0.5F * (float) Math.sin(x * 0.048D - z * 0.037D + 0.7D);
        int highTarget = theme == Theme.SPORE_WOODS
                ? lerpRgb(0x327664, 0x3A687A, wave * 0.52F)
                : lerpRgb(0x307C5C, 0x2C6E72, wave * 0.64F);
        int lowTarget = lerpRgb(0x4E5A58, 0x434C50, wave * 0.65F);
        int target = lerpRgb(lowTarget, highTarget, sen);
        float blend = Mth.lerp(sen, 0.80F, 0.48F);
        return lerpRgb(vanillaColor, target, blend);
    }

    public static int lerpRgb(int rgbA, int rgbB, float t) {
        float c = Mth.clamp(t, 0.0F, 1.0F);
        int rA = (rgbA >> 16) & 0xFF;
        int gA = (rgbA >> 8) & 0xFF;
        int bA = rgbA & 0xFF;
        int rB = (rgbB >> 16) & 0xFF;
        int gB = (rgbB >> 8) & 0xFF;
        int bB = rgbB & 0xFF;
        int r = Mth.clamp(Math.round(Mth.lerp(c, rA, rB)), 0, 255);
        int g = Mth.clamp(Math.round(Mth.lerp(c, gA, gB)), 0, 255);
        int b = Mth.clamp(Math.round(Mth.lerp(c, bA, bB)), 0, 255);
        return (r << 16) | (g << 8) | b;
    }

    private ForestAtmospherePalette() {}
}
