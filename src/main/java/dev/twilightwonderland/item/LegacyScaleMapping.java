package dev.twilightwonderland.item;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.MissingMappingsEvent;
import twilightforest.init.TFItems;

/** Preserve stacks created by the briefly shipped, redundant scale item. No new item is registered. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class LegacyScaleMapping {
    private static final ResourceLocation OLD_SCALE = new ResourceLocation(TwilightWonderland.MOD_ID, "resonant_scale");

    @SubscribeEvent
    public static void remap(MissingMappingsEvent event) {
        for (MissingMappingsEvent.Mapping<Item> mapping : event.getAllMappings(Registries.ITEM))
            if (mapping.getKey().equals(OLD_SCALE)) mapping.remap(TFItems.NAGA_SCALE.get());
    }

    private LegacyScaleMapping() {}
}
