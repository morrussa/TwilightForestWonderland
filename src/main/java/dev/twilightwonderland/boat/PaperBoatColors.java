package dev.twilightwonderland.boat;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * Pastel fairy-tale paper tint palette and NBT helpers for {@link PaperBoat} and {@link PaperBoatItem}.
 * Keeps undyed boats free of extra NBT so freshly folded boats remain stack/test clean.
 */
public final class PaperBoatColors {
    public static final int UNDYED = -1;
    public static final int WHITE_ID = 0;
    public static final String NBT_COLOR = "PaperColor";

    // Canonical Minecraft DyeColor diffuse RGB table (indexed by DyeColor#getId, 0..15).
    private static final int[] DYE_DIFFUSE_RGB = {
            0xF9FFFE, // 0  white
            0xF9801D, // 1  orange
            0xC74EBD, // 2  magenta
            0x3AB3DA, // 3  light_blue
            0xFED83D, // 4  yellow
            0x80C71F, // 5  lime
            0xF38BAA, // 6  pink
            0x474F52, // 7  gray
            0x9D9D97, // 8  light_gray
            0x169C9C, // 9  cyan
            0x8932B8, // 10 purple
            0x3C44AA, // 11 blue
            0x835432, // 12 brown
            0x5E7C16, // 13 green
            0xB02E26, // 14 red
            0x1D1D21  // 15 black
    };

    private static final float DYE_STRENGTH = 0.48F;
    private static final float PAPER_R = 1.0F;
    private static final float PAPER_G = 0.99F;
    private static final float PAPER_B = 0.96F;

    private PaperBoatColors() {}

    public static int sanitize(int colorId) {
        if (colorId < 0 || colorId >= DYE_DIFFUSE_RGB.length || colorId == WHITE_ID) {
            return UNDYED;
        }
        return colorId;
    }

    @Nullable
    public static DyeColor byId(int colorId) {
        int clean = sanitize(colorId);
        return clean == UNDYED ? null : DyeColor.byId(clean);
    }

    public static int getColor(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(NBT_COLOR)) {
            return UNDYED;
        }
        return sanitize(tag.getInt(NBT_COLOR));
    }

    public static void setColor(ItemStack stack, int colorId) {
        int clean = sanitize(colorId);
        if (clean == UNDYED) {
            CompoundTag tag = stack.getTag();
            if (tag != null) {
                tag.remove(NBT_COLOR);
                if (tag.isEmpty()) {
                    stack.setTag(null);
                }
            }
            return;
        }
        stack.getOrCreateTag().putInt(NBT_COLOR, clean);
    }

    /**
     * Softly blends the dye's diffuse color into warm storybook paper white so dyed origami boats
     * look like pastel craft paper rather than neon plastic.
     */
    public static float[] tintRgb(int colorId) {
        int clean = sanitize(colorId);
        if (clean == UNDYED) {
            return new float[] {1.0F, 1.0F, 1.0F};
        }
        int rgb = DYE_DIFFUSE_RGB[clean];
        float dr = ((rgb >> 16) & 0xFF) / 255.0F;
        float dg = ((rgb >> 8) & 0xFF) / 255.0F;
        float db = (rgb & 0xFF) / 255.0F;
        float r = PAPER_R * (1.0F - DYE_STRENGTH) + dr * DYE_STRENGTH;
        float g = PAPER_G * (1.0F - DYE_STRENGTH) + dg * DYE_STRENGTH;
        float b = PAPER_B * (1.0F - DYE_STRENGTH) + db * DYE_STRENGTH;
        return new float[] {r, g, b};
    }

    public static int tintPackedRgb(int colorId) {
        float[] rgb = tintRgb(colorId);
        int r = Math.min(255, Math.max(0, Math.round(rgb[0] * 255.0F)));
        int g = Math.min(255, Math.max(0, Math.round(rgb[1] * 255.0F)));
        int b = Math.min(255, Math.max(0, Math.round(rgb[2] * 255.0F)));
        return (r << 16) | (g << 8) | b;
    }
}
