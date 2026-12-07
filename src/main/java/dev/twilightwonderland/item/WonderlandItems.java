package dev.twilightwonderland.item;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.config.WonderlandConfig;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class WonderlandItems {
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, TwilightWonderland.MOD_ID);
    public static final RegistryObject<Item> DRINK_ME = ITEMS.register("drink_me",
            () -> new SenConsumableItem(new Item.Properties().stacksTo(16), true, WonderlandConfig.DRINK_ME_SEN_CHANGE::get));
    public static final RegistryObject<Item> EAT_ME = ITEMS.register("eat_me",
            () -> new SenConsumableItem(new Item.Properties().food(new FoodProperties.Builder()
                    .nutrition(4).saturationMod(0.3F).alwaysEat().build()), false, WonderlandConfig.EAT_ME_SEN_CHANGE::get));
    public static final RegistryObject<Item> RABBIT_CHARM = ITEMS.register("rabbit_charm", RabbitCharmItem::new);
    public static final RegistryObject<Item> SEDATIVE_SYRINGE = ITEMS.register("sedative_syringe", SedativeSyringeItem::new);
    public static final RegistryObject<Item> SEDATIVE_TABLETS = ITEMS.register("sedative_tablets", () -> new SedativeItem(false));
    public static final RegistryObject<Item> MUSHROOM_CHARM = ITEMS.register("mushroom_charm", MushroomCharmItem::new);

    @SubscribeEvent
    public static void creativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().equals(CreativeModeTabs.FOOD_AND_DRINKS)) {
            event.accept(DRINK_ME);
            event.accept(EAT_ME);
            event.accept(SEDATIVE_SYRINGE);
            event.accept(SEDATIVE_TABLETS);
        }
        if (event.getTabKey().equals(CreativeModeTabs.TOOLS_AND_UTILITIES)) {
            event.accept(RABBIT_CHARM);
            event.accept(MUSHROOM_CHARM);
            event.accept(SEDATIVE_SYRINGE);
        }
    }

    private WonderlandItems() {}
}
