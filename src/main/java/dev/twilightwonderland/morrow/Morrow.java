package dev.twilightwonderland.morrow;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

public final class Morrow {
    static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "morrow");
    public static final ResourceKey<Level> KEY = ResourceKey.create(Registries.DIMENSION, ID);

    public static boolean in(Level level) { return level.dimension().equals(KEY); }
    private Morrow() {}
}
