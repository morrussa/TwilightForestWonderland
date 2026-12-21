package dev.twilightwonderland.morrow;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.function.Supplier;

/** The city's patinas are finishes, not weathering copper: the skyline never needs random ticks. */
public final class MorrowBlocks {
    private static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, TwilightWonderland.MOD_ID);
    private static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, TwilightWonderland.MOD_ID);
    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, TwilightWonderland.MOD_ID);
    public static final RegistryObject<Block> IVORY_STONE = block("ivory_stone", () -> new Block(ivory()));
    public static final RegistryObject<Block> IVORY_BRICKS = block("ivory_bricks", () -> new Block(ivory()));
    public static final RegistryObject<SlabBlock> IVORY_BRICK_SLAB = slab("ivory_brick_slab", IVORY_BRICKS);
    public static final RegistryObject<StairBlock> IVORY_BRICK_STAIRS = stairs("ivory_brick_stairs", IVORY_BRICKS);
    public static final RegistryObject<RotatedPillarBlock> FLUTED_PILLAR =
            block("fluted_pillar", () -> new RotatedPillarBlock(ivory()));
    public static final RegistryObject<Block> BROKEN_CREST = block("broken_crest", () -> new Block(ivory()));
    public static final RegistryObject<Block> FADED_COPPER_TILES =
            block("faded_copper_tiles", () -> new Block(metal(MapColor.TERRACOTTA_WHITE)));
    public static final RegistryObject<SlabBlock> FADED_COPPER_TILE_SLAB = slab("faded_copper_tile_slab", FADED_COPPER_TILES);
    public static final RegistryObject<StairBlock> FADED_COPPER_TILE_STAIRS = stairs("faded_copper_tile_stairs", FADED_COPPER_TILES);
    public static final RegistryObject<Block> VERDIGRIS = block("verdigris", () -> new Block(metal(MapColor.TERRACOTTA_CYAN)));
    public static final RegistryObject<Block> BRASS = block("brass", () -> new Block(metal(MapColor.TERRACOTTA_YELLOW)));
    public static final RegistryObject<Block> DIAL_BRICKS = block("dial_bricks", () -> new Block(metal(MapColor.TERRACOTTA_YELLOW)));
    public static final RegistryObject<Block> INKSTONE =
            block("inkstone", () -> new Block(Properties.copy(Blocks.DEEPSLATE_TILES)));
    public static final RegistryObject<Block> TIMEKEEPER_TILES = block("timekeeper_tiles", () ->
            new Block(Properties.copy(Blocks.DEEPSLATE_BRICKS).mapColor(MapColor.STONE)));
    public static final RegistryObject<SlabBlock> TIMEKEEPER_TILE_SLAB = slab("timekeeper_tile_slab", TIMEKEEPER_TILES);
    public static final RegistryObject<StairBlock> TIMEKEEPER_TILE_STAIRS = stairs("timekeeper_tile_stairs", TIMEKEEPER_TILES);
    public static final RegistryObject<Block> LAMP = block("lamp", () -> new Block(metal(MapColor.SAND)
            .sound(SoundType.LANTERN).lightLevel(state -> 15)));
    public static final RegistryObject<GlassBlock> GLASS = block("glass", () -> new GlassBlock(
            Properties.copy(Blocks.GLASS).mapColor(MapColor.ICE).requiresCorrectToolForDrops()
                    .isValidSpawn((state, level, pos, type) -> false)
                    .isRedstoneConductor((state, level, pos) -> false)
                    .isSuffocating((state, level, pos) -> false)
                    .isViewBlocking((state, level, pos) -> false)));
    public static final RegistryObject<RotatedPillarBlock> CHARRED_LOG = block("charred_log", () ->
            new RotatedPillarBlock(Properties.of().mapColor(MapColor.TERRACOTTA_BLACK).strength(1.6F).sound(SoundType.WOOD)));
    public static final RegistryObject<Block> PALE_PLANKS = block("pale_planks", () ->
            new Block(Properties.copy(Blocks.BIRCH_PLANKS).mapColor(MapColor.TERRACOTTA_WHITE)));
    public static final RegistryObject<Block> ASH = block("ash", () ->
            new Block(Properties.of().mapColor(MapColor.SAND).strength(.55F).sound(SoundType.SOUL_SOIL)));
    // Mineralised crowns, not living leaves: no decay, scheduled leaf updates or biome tint.
    public static final RegistryObject<Block> ASHEN_LEAVES = block("ashen_leaves", () ->
            new HalfTransparentBlock(Properties.of().mapColor(MapColor.COLOR_GRAY).strength(.2F)
                    .sound(SoundType.AZALEA_LEAVES).noOcclusion().isViewBlocking((s, l, p) -> false)));
    public static final RegistryObject<Block> DRY_GRASS = block("dry_grass", () ->
            new BushBlock(Properties.copy(Blocks.DEAD_BUSH).offsetType(net.minecraft.world.level.block.state.BlockBehaviour.OffsetType.XZ)) {
                @Override protected boolean mayPlaceOn(BlockState ground, BlockGetter world, BlockPos pos) {
                    return ground.is(ASH.get()) || super.mayPlaceOn(ground, world, pos);
                }
            });
    public static final RegistryObject<CreativeModeTab> TAB = TABS.register("morrow", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.twilight_wonderland.morrow"))
            .icon(() -> new ItemStack(BROKEN_CREST.get()))
            .displayItems((parameters, output) -> ITEMS.getEntries().forEach(item -> output.accept(item.get())))
            .build());

    private static Properties ivory() {
        return Properties.copy(Blocks.QUARTZ_BRICKS).mapColor(MapColor.SAND).sound(SoundType.CALCITE).strength(1.8F, 6);
    }

    private static Properties metal(MapColor color) {
        return Properties.copy(Blocks.WAXED_CUT_COPPER).mapColor(color);
    }

    private static RegistryObject<SlabBlock> slab(String name, RegistryObject<Block> full) {
        return block(name, () -> new SlabBlock(Properties.copy(full.get())));
    }

    private static RegistryObject<StairBlock> stairs(String name, RegistryObject<Block> full) {
        return block(name, () -> new StairBlock(() -> full.get().defaultBlockState(), Properties.copy(full.get())));
    }

    private static <B extends Block> RegistryObject<B> block(String name, Supplier<B> factory) {
        var block = BLOCKS.register("morrow_" + name, factory);
        ITEMS.register("morrow_" + name, () -> new BlockItem(block.get(), new Item.Properties()));
        return block;
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        TABS.register(bus);
    }

    private MorrowBlocks() {}
}
