package dev.twilightwonderland.lake;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Registry entry point for Lake of Tears & Twilight Lake underwater blocks, harvestables,
 * revolver gear, Curios artifacts, salvaged Ward-115 records, and the abyssal Past Rabbit.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class WonderlandLakeContent {
    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, TwilightWonderland.MOD_ID);
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, TwilightWonderland.MOD_ID);
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, TwilightWonderland.MOD_ID);

    // --- Underwater Abyssal Blocks ---

    public static final RegistryObject<TearCrystalClusterBlock> TEAR_CRYSTAL_CLUSTER = BLOCKS.register(
            "tear_crystal_cluster",
            () -> new TearCrystalClusterBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_LIGHT_BLUE)
                    .strength(1.6F, 2.0F)
                    .sound(SoundType.AMETHYST_CLUSTER)
                    .noOcclusion()
                    .lightLevel(state -> 11)
                    .pushReaction(PushReaction.DESTROY)));

    public static final RegistryObject<PaleLaceKelpBlock> PALE_LACE_KELP = BLOCKS.register(
            "pale_lace_kelp",
            () -> new PaleLaceKelpBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WATER)
                    .noCollission()
                    .randomTicks()
                    .instabreak()
                    .sound(SoundType.WET_GRASS)
                    .lightLevel(state -> 7)
                    .pushReaction(PushReaction.DESTROY)));

    public static final RegistryObject<PaleLaceKelpPlantBlock> PALE_LACE_KELP_PLANT = BLOCKS.register(
            "pale_lace_kelp_plant",
            () -> new PaleLaceKelpPlantBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WATER)
                    .noCollission()
                    .instabreak()
                    .sound(SoundType.WET_GRASS)
                    .lightLevel(state -> 3)
                    .pushReaction(PushReaction.DESTROY)));

    public static final RegistryObject<TearVentBlock> TEAR_VENT = BLOCKS.register(
            "tear_vent",
            () -> new TearVentBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.DEEPSLATE)
                    .strength(3.0F, 6.0F)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.BASALT)
                    .lightLevel(state -> 10)));

    public static final RegistryObject<AbyssalBellLanternBlock> ABYSSAL_BELL_LANTERN = BLOCKS.register(
            "abyssal_bell_lantern",
            () -> new AbyssalBellLanternBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(3.2F)
                    .sound(SoundType.LANTERN)
                    .noOcclusion()
                    .lightLevel(state -> 14)
                    .pushReaction(PushReaction.DESTROY)));

    public static final RegistryObject<WardDrainGrateBlock> WARD_DRAIN_GRATE = BLOCKS.register(
            "ward_drain_grate",
            () -> new WardDrainGrateBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.QUARTZ)
                    .strength(2.5F, 5.0F)
                    .sound(SoundType.METAL)
                    .noOcclusion()));

    // --- Block Items ---

    public static final RegistryObject<BlockItem> TEAR_CRYSTAL_CLUSTER_ITEM = ITEMS.register(
            "tear_crystal_cluster", () -> new BlockItem(TEAR_CRYSTAL_CLUSTER.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> PALE_LACE_KELP_ITEM = ITEMS.register(
            "pale_lace_kelp", () -> new BlockItem(PALE_LACE_KELP.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> TEAR_VENT_ITEM = ITEMS.register(
            "tear_vent", () -> new BlockItem(TEAR_VENT.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> ABYSSAL_BELL_LANTERN_ITEM = ITEMS.register(
            "abyssal_bell_lantern", () -> new BlockItem(ABYSSAL_BELL_LANTERN.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> WARD_DRAIN_GRATE_ITEM = ITEMS.register(
            "ward_drain_grate", () -> new BlockItem(WARD_DRAIN_GRATE.get(), new Item.Properties()));

    // --- Abyssal Rewards, Revolver Gear & Curios ---

    public static final RegistryObject<Item> TEAR_SALT_CRYSTAL = ITEMS.register(
            "tear_salt_crystal", () -> new Item(new Item.Properties().rarity(Rarity.UNCOMMON)));
    public static final RegistryObject<Item> BRINE_CARTRIDGE = ITEMS.register(
            "brine_cartridge", () -> new Item(new Item.Properties()));
    public static final RegistryObject<DivingPearlWeightItem> DIVING_PEARL_WEIGHT = ITEMS.register(
            "diving_pearl_weight", DivingPearlWeightItem::new);
    public static final RegistryObject<TearAmpouleItem> TEAR_AMPOULE = ITEMS.register(
            "tear_ampoule", TearAmpouleItem::new);
    public static final RegistryObject<DrownedLocketItem> DROWNED_LOCKET = ITEMS.register(
            "drowned_locket", DrownedLocketItem::new);
    public static final RegistryObject<AbyssalAnchorCharmItem> ABYSSAL_ANCHOR_CHARM = ITEMS.register(
            "abyssal_anchor_charm", AbyssalAnchorCharmItem::new);
    public static final RegistryObject<SoakedCaseNoteItem> SOAKED_CASE_NOTE = ITEMS.register(
            "soaked_case_note", SoakedCaseNoteItem::new);
    public static final RegistryObject<PastWatchItem> PAST_WATCH = ITEMS.register(
            "past_watch", PastWatchItem::new);

    // --- Abyssal Entities ---

    public static final RegistryObject<EntityType<PastRabbitEntity>> PAST_RABBIT = ENTITIES.register(
            "past_rabbit",
            () -> EntityType.Builder.<PastRabbitEntity>of(PastRabbitEntity::new, MobCategory.MISC)
                    .sized(0.55F, 1.32F)
                    .clientTrackingRange(6)
                    .updateInterval(2)
                    .build(TwilightWonderland.MOD_ID + ":past_rabbit"));

    @SubscribeEvent
    public static void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(PAST_RABBIT.get(), PastRabbitEntity.attributes().build());
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
    }

    private WonderlandLakeContent() {}
}
