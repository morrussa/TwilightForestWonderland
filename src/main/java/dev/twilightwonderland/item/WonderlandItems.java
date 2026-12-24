package dev.twilightwonderland.item;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.boat.PaperBoatItem;
import dev.twilightwonderland.bond.BrineTearKeepsakeItem;
import dev.twilightwonderland.bond.SeatTagBroochItem;
import dev.twilightwonderland.charcoal.PainterCharcoalItem;
import dev.twilightwonderland.combat.revolver.RevolverItem;
import dev.twilightwonderland.combat.revolver.ScalpelItem;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.decor.WonderlandDecorContent;
import dev.twilightwonderland.grapple.HatterGrappleHookItem;
import dev.twilightwonderland.guillotine.GuillotineContent;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class WonderlandItems {
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, TwilightWonderland.MOD_ID);
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, TwilightWonderland.MOD_ID);
    public static final RegistryObject<Item> DRINK_ME = ITEMS.register("drink_me",
            () -> new SenConsumableItem(new Item.Properties().stacksTo(16), true, WonderlandConfig.DRINK_ME_SEN_CHANGE::get));
    public static final RegistryObject<Item> EAT_ME = ITEMS.register("eat_me",
            () -> new SenConsumableItem(new Item.Properties().food(new FoodProperties.Builder()
                    .nutrition(4).saturationMod(0.3F).alwaysEat().build()), false, WonderlandConfig.EAT_ME_SEN_CHANGE::get));
    public static final RegistryObject<Item> RABBIT_CHARM = ITEMS.register("rabbit_charm", RabbitCharmItem::new);
    public static final RegistryObject<Item> RABBIT_POCKET_WATCH = ITEMS.register("rabbit_pocket_watch", RabbitPocketWatchItem::new);
    public static final RegistryObject<Item> MORROW_KEY = ITEMS.register("morrow_key", MorrowKeyItem::new);
    public static final RegistryObject<Item> SEDATIVE_SYRINGE = ITEMS.register("sedative_syringe", SedativeSyringeItem::new);
    public static final RegistryObject<Item> SEDATIVE_TABLETS = ITEMS.register("sedative_tablets", () -> new SedativeItem(false));
    public static final RegistryObject<Item> FUTURE_SUGAR = ITEMS.register("future_sugar", FutureSugarItem::new);
    public static final RegistryObject<Item> MUSHROOM_CHARM = ITEMS.register("mushroom_charm", MushroomCharmItem::new);
    public static final RegistryObject<Item> ALICE_RIBBON = ITEMS.register("alice_ribbon",
            () -> new AliceArmorItem(ArmorItem.Type.HELMET, "ribbon"));
    public static final RegistryObject<Item> ALICE_DRESS = ITEMS.register("alice_dress",
            () -> new AliceArmorItem(ArmorItem.Type.CHESTPLATE, "dress"));
    public static final RegistryObject<Item> ALICE_SKIRT = ITEMS.register("alice_skirt",
            () -> new AliceArmorItem(ArmorItem.Type.LEGGINGS, "skirt"));
    public static final RegistryObject<Item> ALICE_SHOES = ITEMS.register("alice_shoes",
            () -> new AliceArmorItem(ArmorItem.Type.BOOTS, "shoes"));
    public static final RegistryObject<Item> ALICE_DREAM_CHARM = ITEMS.register("alice_dream_charm",
            AliceDreamCharmItem::new);
    public static final RegistryObject<Item> REVOLVER = ITEMS.register("revolver", RevolverItem::new);
    public static final RegistryObject<Item> INVITATION = ITEMS.register("devils_invitation",
            dev.twilightwonderland.dealer.InvitationItem::new);
    public static final RegistryObject<Item> STANDARD_CARTRIDGE = ITEMS.register("standard_cartridge", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> TRACER_CARTRIDGE = ITEMS.register("tracer_cartridge", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> SCATTER_CARTRIDGE = ITEMS.register("scatter_cartridge", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> BLANK_CARTRIDGE = ITEMS.register("blank_cartridge", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> SCALPEL = ITEMS.register("scalpel", ScalpelItem::new);
    public static final RegistryObject<Item> HATTER_GRAPPLE_HOOK = ITEMS.register("hatter_grapple_hook", HatterGrappleHookItem::new);
    public static final RegistryObject<Item> HATTER_TEACUP = ITEMS.register("hatter_teacup",
            () -> new net.minecraft.world.item.BlockItem(WonderlandDecorContent.CHIPPED_CUP.get(), new Item.Properties().stacksTo(1)));
    public static final RegistryObject<Item> SEAT_TAG_BROOCH = ITEMS.register("seat_tag_brooch", SeatTagBroochItem::new);
    public static final RegistryObject<Item> BRINE_TEAR_KEEPSAKE = ITEMS.register("brine_tear_keepsake", BrineTearKeepsakeItem::new);
    public static final RegistryObject<Item> PAINTER_CHARCOAL = ITEMS.register("painter_charcoal", PainterCharcoalItem::new);
    public static final RegistryObject<Item> PAPER_BOAT = ITEMS.register("paper_boat", PaperBoatItem::new);
    public static final RegistryObject<Item> NAGA_STEAK = ITEMS.register("naga_steak",
            () -> new Item(new Item.Properties().food(new FoodProperties.Builder()
                    .nutrition(8).saturationMod(0.8F).meat().build())));
    public static final RegistryObject<Item> COOKED_NAGA_STEAK = ITEMS.register("cooked_naga_steak",
            () -> new Item(new Item.Properties().food(new FoodProperties.Builder()
                    .nutrition(12).saturationMod(1.0F).meat().build())));
    public static final RegistryObject<Item> GIANT_BONE = ITEMS.register("giant_bone", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> SERPENT_TOOTH = ITEMS.register("serpent_tooth", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> SERPENT_HEAD_SHELL = ITEMS.register("serpent_head_shell", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> SERPENT_TAIL = ITEMS.register("serpent_tail", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> NAGA_HELMET = ITEMS.register("naga_helmet",
            () -> new NagaArmorItem(ArmorItem.Type.HELMET));
    public static final RegistryObject<Item> NAGA_BOOTS = ITEMS.register("naga_boots",
            () -> new NagaArmorItem(ArmorItem.Type.BOOTS));

    public static final RegistryObject<CreativeModeTab> TAB = TABS.register("items",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.twilight_wonderland"))
                    .icon(() -> new ItemStack(RABBIT_CHARM.get()))
                    .displayItems((parameters, output) -> {
                        output.accept(RABBIT_CHARM.get());
                        output.accept(RABBIT_POCKET_WATCH.get());
                        output.accept(MORROW_KEY.get());
                        output.accept(REVOLVER.get());
                        output.accept(INVITATION.get());
                        output.accept(STANDARD_CARTRIDGE.get());
                        output.accept(TRACER_CARTRIDGE.get());
                        output.accept(SCATTER_CARTRIDGE.get());
                        output.accept(BLANK_CARTRIDGE.get());
                        output.accept(dev.twilightwonderland.lake.WonderlandLakeContent.BRINE_CARTRIDGE.get());
                        output.accept(SCALPEL.get());
                        output.accept(HATTER_GRAPPLE_HOOK.get());
                        output.accept(HATTER_TEACUP.get());
                        output.accept(WonderlandDecorContent.TEA_CHAIR_ITEM.get());
                        output.accept(WonderlandDecorContent.TEA_TABLE_ITEM.get());
                        output.accept(WonderlandDecorContent.TEAPOT_ITEM.get());
                        output.accept(WonderlandDecorContent.TEACUP_ITEM.get());
                        output.accept(WonderlandDecorContent.CAKE_STAND_ITEM.get());
                        output.accept(SEAT_TAG_BROOCH.get());
                        output.accept(BRINE_TEAR_KEEPSAKE.get());
                        output.accept(PAINTER_CHARCOAL.get());
                        output.accept(dev.twilightwonderland.lake.WonderlandLakeContent.DIVING_PEARL_WEIGHT.get());
                        output.accept(PAPER_BOAT.get());
                        output.accept(WonderlandDecorContent.TEAR_REEDS_ITEM.get());
                        output.accept(dev.twilightwonderland.lake.WonderlandLakeContent.PALE_LACE_KELP_ITEM.get());
                        output.accept(dev.twilightwonderland.lake.WonderlandLakeContent.TEAR_CRYSTAL_CLUSTER_ITEM.get());
                        output.accept(dev.twilightwonderland.lake.WonderlandLakeContent.TEAR_VENT_ITEM.get());
                        output.accept(dev.twilightwonderland.lake.WonderlandLakeContent.ABYSSAL_BELL_LANTERN_ITEM.get());
                        output.accept(dev.twilightwonderland.lake.WonderlandLakeContent.WARD_DRAIN_GRATE_ITEM.get());
                        output.accept(dev.twilightwonderland.lake.WonderlandLakeContent.TEAR_SALT_CRYSTAL.get());
                        output.accept(dev.twilightwonderland.lake.WonderlandLakeContent.TEAR_AMPOULE.get());
                        output.accept(dev.twilightwonderland.lake.WonderlandLakeContent.DROWNED_LOCKET.get());
                        output.accept(dev.twilightwonderland.lake.WonderlandLakeContent.ABYSSAL_ANCHOR_CHARM.get());
                        for (int i = 0; i < dev.twilightwonderland.lake.SoakedCaseNoteItem.VARIANT_COUNT; i++) {
                            output.accept(dev.twilightwonderland.lake.SoakedCaseNoteItem.createVariant(i));
                        }
                        output.accept(dev.twilightwonderland.lake.WonderlandLakeContent.PAST_WATCH.get());
                        output.accept(dev.twilightwonderland.lake.PastWatchItem.createPastFolio());
                        output.accept(WonderlandDecorContent.WONDERLAND_SWING_ITEM.get());
                        output.accept(WonderlandDecorContent.WARD_TILE_ITEM.get());
                        output.accept(WonderlandDecorContent.PAINTED_ROSE_ITEM.get());
                        output.accept(WonderlandDecorContent.SCATTERED_PAGES_ITEM.get());
                        output.accept(WonderlandDecorContent.ZERO_CLOCK_POST_ITEM.get());
                        output.accept(DRINK_ME.get());
                        output.accept(EAT_ME.get());
                        output.accept(SEDATIVE_SYRINGE.get());
                        output.accept(SEDATIVE_TABLETS.get());
                        output.accept(FUTURE_SUGAR.get());
                        output.accept(MUSHROOM_CHARM.get());
                        output.accept(GuillotineContent.BLADE_ITEM.get());
                        output.accept(ALICE_RIBBON.get());
                        output.accept(ALICE_DRESS.get());
                        output.accept(ALICE_SKIRT.get());
                        output.accept(ALICE_SHOES.get());
                        output.accept(ALICE_DREAM_CHARM.get());
                        output.accept(NAGA_STEAK.get());
                        output.accept(COOKED_NAGA_STEAK.get());
                        output.accept(GIANT_BONE.get());
                        output.accept(SERPENT_TOOTH.get());
                        output.accept(SERPENT_HEAD_SHELL.get());
                        output.accept(SERPENT_TAIL.get());
                        output.accept(NAGA_HELMET.get());
                        output.accept(NAGA_BOOTS.get());
                    })
                    .build());

    private WonderlandItems() {}
}
