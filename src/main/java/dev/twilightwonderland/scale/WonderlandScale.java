package dev.twilightwonderland.scale;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import virtuoel.pehkui.api.ScaleModifier;
import virtuoel.pehkui.api.ScaleRegistries;
import virtuoel.pehkui.api.ScaleType;
import virtuoel.pehkui.api.ScaleTypes;
import virtuoel.pehkui.api.TypedScaleModifier;

/** A separate multiplier: removing the charm never resets another mod's Pehkui scale. */
public final class WonderlandScale {
    private static ScaleType mushroom;

    public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(WonderlandScale::register);
    }

    private static void register() {
        ScaleModifier multiplier = ScaleRegistries.register(ScaleRegistries.SCALE_MODIFIERS,
                new ResourceLocation(TwilightWonderland.MOD_ID, "mushroom"),
                new TypedScaleModifier(() -> mushroom));
        mushroom = ScaleRegistries.register(ScaleRegistries.SCALE_TYPES,
                new ResourceLocation(TwilightWonderland.MOD_ID, "mushroom"),
                ScaleType.Builder.create().affectsDimensions().addDependentModifier(multiplier)
                        .defaultPersistence(false).build());
        // Apply directly to the leaves so cache invalidation includes every affected scale.
        // Movement, reach and combat remain under their existing rules.
        for (ScaleType type : new ScaleType[]{ScaleTypes.HITBOX_WIDTH, ScaleTypes.HITBOX_HEIGHT,
                ScaleTypes.MODEL_WIDTH, ScaleTypes.MODEL_HEIGHT, ScaleTypes.EYE_HEIGHT, ScaleTypes.THIRD_PERSON}) {
            type.getDefaultBaseValueModifiers().add(multiplier);
        }
    }

    public static void set(Player player, float scale) {
        if (mushroom == null || player == null) return;
        mushroom.getScaleData(player).setScale(scale);
    }

    public static float get(Player player) {
        if (mushroom == null || player == null) return 1.0F;
        return mushroom.getScaleData(player).getBaseScale();
    }

    private WonderlandScale() {}
}
