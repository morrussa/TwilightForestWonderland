package dev.twilightwonderland.client.forest;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import javax.annotation.Nullable;
import java.util.Map;

/**
 * Pure color, fog-depth, aurora, and woodland foliage tint palette for Wonderland's
 * Magic Forest atmosphere.
 *
 * <p>Designed around Wonderland's dual-SEN visual language:
 * <ul>
 *   <li><b>High SEN</b>: Dreamy indigo-violet twilight haze, jewel-toned emerald-teal canopy tint,
 *       warm-gold vs. cool-indigo lighting contrast, and delicate sky aurora shimmer.</li>
 *   <li><b>Low SEN</b>: The fairytale stage peels back into desaturated bruised ash-violet fog,
 *       tighter sightlines, and pale eerie twilight.</li>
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
        /** Core Magic Forest (Forest, Dense Forest, Firefly Forest, Clearing, Oak Savannah, Streams). */
        MAGIC_WOODS(new FogProfile(
                new Rgb(0.215F, 0.185F, 0.390F),
                new Rgb(0.102F, 0.094F, 0.130F),
                0.08F, 0.60F, 88.0F,
                0.04F, 0.36F, 50.0F,
                1.05F, true)),
        /** Enchanted Forest ("油彩花园"): luminous twilight orchid-indigo mist. */
        PAINTED_GARDEN(new FogProfile(
                new Rgb(0.240F, 0.195F, 0.430F),
                new Rgb(0.132F, 0.090F, 0.132F),
                0.09F, 0.64F, 94.0F,
                0.04F, 0.38F, 54.0F,
                1.20F, false)),
        /** Mushroom Forests ("水烟孢子林"): glowing violet-plum spore haze. */
        SPORE_WOODS(new FogProfile(
                new Rgb(0.225F, 0.165F, 0.395F),
                new Rgb(0.110F, 0.085F, 0.135F),
                0.07F, 0.56F, 82.0F,
                0.04F, 0.34F, 48.0F,
                1.00F, true)),
        /** Spooky Forest ("六点钟茶席林"): moonlit lavender porcelain mist -> graveyard slate. */
        TEA_WOODS(new FogProfile(
                new Rgb(0.245F, 0.215F, 0.330F),
                new Rgb(0.118F, 0.112F, 0.138F),
                0.07F, 0.52F, 76.0F,
                0.04F, 0.32F, 44.0F,
                0.55F, false)),
        /** Lake of Tears ("泪水之湖"): misty cerulean-indigo horizon harmonizing with deep lake water. */
        LAKE_OF_TEARS(new FogProfile(
                new Rgb(0.155F, 0.210F, 0.345F),
                new Rgb(0.100F, 0.118F, 0.175F),
                0.22F, 0.88F, 140.0F,
                0.15F, 0.68F, 102.0F,
                1.05F, true)),
        /** Swamp ("胡椒浓汤厨房"): moody twilight plum-moss vapor. */
        BOILING_KITCHEN(new FogProfile(
                new Rgb(0.175F, 0.165F, 0.235F),
                new Rgb(0.130F, 0.112F, 0.132F),
                0.14F, 0.74F, 104.0F,
                0.10F, 0.56F, 76.0F,
                0.50F, false)),
        /** Fire Swamp: smoky ember-violet twilight haze. */
        FIRE_KITCHEN(new FogProfile(
                new Rgb(0.245F, 0.145F, 0.185F),
                new Rgb(0.170F, 0.092F, 0.105F),
                0.15F, 0.74F, 104.0F,
                0.10F, 0.58F, 78.0F,
                0.35F, false)),
        /** Dark Forest ("无名黑林"): deep midnight indigo, never brighter than TF's oppressive canopy. */
        NAMELESS_WOODS(new FogProfile(
                new Rgb(0.048F, 0.042F, 0.088F),
                new Rgb(0.028F, 0.022F, 0.045F),
                0.08F, 0.52F, 68.0F,
                0.06F, 0.42F, 52.0F,
                0.00F, false)),
        /** Snowy Forest & Glacier ("冬铃镜原"): moonlit frost-periwinkle crystal mist. */
        WINTERBELL_MIRROR(new FogProfile(
                new Rgb(0.275F, 0.315F, 0.445F),
                new Rgb(0.205F, 0.220F, 0.270F),
                0.20F, 0.85F, 128.0F,
                0.14F, 0.66F, 94.0F,
                1.25F, false)),
        /** Highlands & Thornlands ("荆棘审庭"): storm-slate rose-violet mist. */
        BRIAR_COURT(new FogProfile(
                new Rgb(0.185F, 0.165F, 0.255F),
                new Rgb(0.132F, 0.108F, 0.142F),
                0.18F, 0.82F, 124.0F,
                0.12F, 0.64F, 90.0F,
                0.45F, false)),
        /** Final Plateau ("纯白终城"): pale storybook ivory-lavender -> sterile ward gray-white. */
        WHITE_CASTLE(new FogProfile(
                new Rgb(0.355F, 0.345F, 0.435F),
                new Rgb(0.325F, 0.332F, 0.358F),
                0.24F, 0.90F, 148.0F,
                0.18F, 0.72F, 110.0F,
                0.65F, false));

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

    /**
     * Smoothly shifts Wonderland's default woodland foliage from flat yellow-green toward lush,
     * storybook emerald-teal with subtle moonlit blue-cyan and twilight-violet canopy variation.
     */
    public static int tintFoliage(int vanillaColor, @Nullable ResourceLocation biomeId, int x, int z) {
        Theme theme = themeForBiome(biomeId);
        if (!theme.profile().tintWoodlandFoliage()) {
            return vanillaColor;
        }
        float waveA = 0.5F + 0.5F * (float) Math.sin(x * 0.055D + z * 0.041D);
        float waveB = 0.5F + 0.5F * (float) Math.cos(x * 0.023D - z * 0.067D + 1.4D);
        float violetPocket = Mth.clamp((waveA * waveB - 0.35F) * 1.55F, 0.0F, 1.0F);

        int target;
        if (theme == Theme.SPORE_WOODS) {
            // Spore woods lean softly toward moonlit blue-violet teal
            target = lerpRgb(0x28706C, 0x45588A, 0.38F + violetPocket * 0.35F);
        } else {
            // Core magic woods: emerald-jade -> moonlit teal -> occasional twilight indigo-blue canopy accents
            int tealBase = lerpRgb(0x2A8767, 0x266F82, waveA * 0.72F);
            target = lerpRgb(tealBase, 0x435A94, violetPocket * 0.42F);
        }
        return lerpRgb(vanillaColor, target, 0.64F);
    }

    /**
     * Smoothly deepens Wonderland's woodland grass into lush mossy emerald-jade so warm lanterns,
     * glowing mushrooms, and white/pink flowers stand out crisply.
     */
    public static int tintGrass(int vanillaColor, @Nullable ResourceLocation biomeId, int x, int z) {
        Theme theme = themeForBiome(biomeId);
        if (!theme.profile().tintWoodlandFoliage()) {
            return vanillaColor;
        }
        float wave = 0.5F + 0.5F * (float) Math.sin(x * 0.048D - z * 0.037D + 0.7D);
        int target = theme == Theme.SPORE_WOODS
                ? lerpRgb(0x317A69, 0x3C6B82, wave * 0.55F)
                : lerpRgb(0x338A62, 0x2D7E74, wave * 0.68F);
        return lerpRgb(vanillaColor, target, 0.52F);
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
