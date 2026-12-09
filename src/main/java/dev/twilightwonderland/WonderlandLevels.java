package dev.twilightwonderland;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.LevelStem;

public final class WonderlandLevels {
    private static final ResourceLocation ID = new ResourceLocation(TwilightWonderland.MOD_ID, "wonderland");
    public static final ResourceKey<Level> KEY = ResourceKey.create(Registries.DIMENSION, ID);
    public static final ResourceKey<LevelStem> STEM = ResourceKey.create(Registries.LEVEL_STEM, ID);

    public static boolean isWonderland(Level level) {
        return level.dimension().equals(KEY);
    }

    private WonderlandLevels() {
    }
}
