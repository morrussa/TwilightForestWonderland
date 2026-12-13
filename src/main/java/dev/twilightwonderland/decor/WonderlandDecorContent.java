package dev.twilightwonderland.decor;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Registration entry point for Wonderland's Minecraft-native decorative & interactive blocks:
 * Tear Reeds (shoreline waterlogged reeds) and the repairable, rideable Wonderland Swing.
 */
public final class WonderlandDecorContent {
    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, TwilightWonderland.MOD_ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, TwilightWonderland.MOD_ID);
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, TwilightWonderland.MOD_ID);
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, TwilightWonderland.MOD_ID);

    public static final RegistryObject<TearReedsBlock> TEAR_REEDS = BLOCKS.register("tear_reeds",
            () -> new TearReedsBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.PLANT)
                    .noCollission()
                    .instabreak()
                    .sound(SoundType.WET_GRASS)
                    .offsetType(BlockBehaviour.OffsetType.XZ)
                    .ignitedByLava()
                    .pushReaction(PushReaction.DESTROY)));

    public static final RegistryObject<WonderlandSwingBlock> WONDERLAND_SWING = BLOCKS.register("wonderland_swing",
            () -> new WonderlandSwingBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD)
                    .strength(2.0F, 3.0F)
                    .sound(SoundType.WOOD)
                    .noOcclusion()
                    .pushReaction(PushReaction.DESTROY)));

    public static final RegistryObject<Block> WARD_TILE = BLOCKS.register("ward_tile",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.QUARTZ)
                    .strength(1.8F, 4.5F)
                    .sound(SoundType.STONE)));

    public static final RegistryObject<PaintedRoseBlock> PAINTED_ROSE = BLOCKS.register("painted_rose",
            () -> new PaintedRoseBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_RED)
                    .noCollission()
                    .instabreak()
                    .sound(SoundType.GRASS)
                    .offsetType(BlockBehaviour.OffsetType.XZ)
                    .pushReaction(PushReaction.DESTROY)));

    public static final RegistryObject<ScatteredPagesBlock> SCATTERED_PAGES = BLOCKS.register("scattered_pages",
            () -> new ScatteredPagesBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.SAND)
                    .noCollission()
                    .instabreak()
                    .sound(SoundType.WOOL)
                    .noOcclusion()
                    .pushReaction(PushReaction.DESTROY)));

    public static final RegistryObject<ZeroClockPostBlock> ZERO_CLOCK_POST = BLOCKS.register("zero_clock_post",
            () -> new ZeroClockPostBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.GOLD)
                    .strength(2.0F, 4.0F)
                    .sound(SoundType.LANTERN)
                    .noOcclusion()
                    .lightLevel(state -> 10)
                    .pushReaction(PushReaction.DESTROY)));

    public static final RegistryObject<BlockEntityType<WonderlandSwingBlockEntity>> SWING_ENTITY =
            BLOCK_ENTITIES.register("wonderland_swing", () ->
                    BlockEntityType.Builder.of(WonderlandSwingBlockEntity::new, WONDERLAND_SWING.get()).build(null));

    public static final RegistryObject<EntityType<SwingSeatEntity>> SWING_SEAT =
            ENTITIES.register("swing_seat", () -> EntityType.Builder
                    .<SwingSeatEntity>of(SwingSeatEntity::new, MobCategory.MISC)
                    .sized(0.6F, 0.35F)
                    .noSummon()
                    .noSave()
                    .clientTrackingRange(8)
                    .updateInterval(1)
                    .build(TwilightWonderland.MOD_ID + ":swing_seat"));

    public static final RegistryObject<BlockItem> TEAR_REEDS_ITEM = ITEMS.register("tear_reeds",
            () -> new BlockItem(TEAR_REEDS.get(), new Item.Properties()));

    public static final RegistryObject<BlockItem> WONDERLAND_SWING_ITEM = ITEMS.register("wonderland_swing",
            () -> new BlockItem(WONDERLAND_SWING.get(), new Item.Properties()));

    public static final RegistryObject<BlockItem> WARD_TILE_ITEM = ITEMS.register("ward_tile",
            () -> new BlockItem(WARD_TILE.get(), new Item.Properties()));

    public static final RegistryObject<BlockItem> PAINTED_ROSE_ITEM = ITEMS.register("painted_rose",
            () -> new BlockItem(PAINTED_ROSE.get(), new Item.Properties()));

    public static final RegistryObject<BlockItem> SCATTERED_PAGES_ITEM = ITEMS.register("scattered_pages",
            () -> new BlockItem(SCATTERED_PAGES.get(), new Item.Properties()));

    public static final RegistryObject<BlockItem> ZERO_CLOCK_POST_ITEM = ITEMS.register("zero_clock_post",
            () -> new BlockItem(ZERO_CLOCK_POST.get(), new Item.Properties()));

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        BLOCK_ENTITIES.register(bus);
        ENTITIES.register(bus);
        ITEMS.register(bus);
    }

    private WonderlandDecorContent() {}
}
