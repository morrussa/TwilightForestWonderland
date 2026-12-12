package dev.twilightwonderland.worldgen;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class WonderlandForestDecoratorTest {
    @Test
    void mapsEveryWoodlandBiomeToExpectedDecoratorProfile() {
        assertEquals(WonderlandForestDecorator.Profile.MAGIC_WOODS,
                WonderlandForestDecorator.profileForBiome(new ResourceLocation("twilightforest", "forest")));
        assertEquals(WonderlandForestDecorator.Profile.MAGIC_WOODS,
                WonderlandForestDecorator.profileForBiome(new ResourceLocation("twilightforest", "dense_forest")));
        assertEquals(WonderlandForestDecorator.Profile.MAGIC_WOODS,
                WonderlandForestDecorator.profileForBiome(new ResourceLocation("twilightforest", "firefly_forest")));
        assertEquals(WonderlandForestDecorator.Profile.PAINTED_GARDEN,
                WonderlandForestDecorator.profileForBiome(new ResourceLocation("twilightforest", "enchanted_forest")));
        assertEquals(WonderlandForestDecorator.Profile.SPORE_WOODS,
                WonderlandForestDecorator.profileForBiome(new ResourceLocation("twilightforest", "mushroom_forest")));
        assertEquals(WonderlandForestDecorator.Profile.TEA_WOODS,
                WonderlandForestDecorator.profileForBiome(new ResourceLocation("twilightforest", "spooky_forest")));
        assertEquals(WonderlandForestDecorator.Profile.STREAM_RIBBON,
                WonderlandForestDecorator.profileForBiome(new ResourceLocation("twilightforest", "stream")));
        assertEquals(WonderlandForestDecorator.Profile.NAMELESS_WOODS,
                WonderlandForestDecorator.profileForBiome(new ResourceLocation("twilightforest", "dark_forest")));
        assertEquals(WonderlandForestDecorator.Profile.WINTERBELL_MIRROR,
                WonderlandForestDecorator.profileForBiome(new ResourceLocation("twilightforest", "snowy_forest")));
    }

    @Test
    void leavesLakeOfTearsAndEndgamePlateausUntouched() {
        assertEquals(WonderlandForestDecorator.Profile.NONE,
                WonderlandForestDecorator.profileForBiome(new ResourceLocation(TwilightWonderland.MOD_ID, "lake_of_tears")));
        assertEquals(WonderlandForestDecorator.Profile.NONE,
                WonderlandForestDecorator.profileForBiome(new ResourceLocation("twilightforest", "final_plateau")));
        assertEquals(WonderlandForestDecorator.Profile.NONE,
                WonderlandForestDecorator.profileForBiome(new ResourceLocation("twilightforest", "thornlands")));
        assertEquals(WonderlandForestDecorator.Profile.NONE,
                WonderlandForestDecorator.profileForBiome(new ResourceLocation("twilightforest", "highlands")));
        assertEquals(WonderlandForestDecorator.Profile.NONE,
                WonderlandForestDecorator.profileForBiome(null));
    }
}
