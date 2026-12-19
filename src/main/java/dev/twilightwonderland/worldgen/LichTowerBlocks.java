package dev.twilightwonderland.worldgen;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.function.Supplier;

/**
 * Custom architectural blocks and 3D puzzle mechanisms for Wonderland's reworked Lich Tower.
 */
public final class LichTowerBlocks {
    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, TwilightWonderland.MOD_ID);
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, TwilightWonderland.MOD_ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, TwilightWonderland.MOD_ID);

    // --- Architectural Signature Blocks ---

    public static final RegistryObject<TowerAshlarBlock> TOWER_ASHLAR = register("tower_ashlar",
            () -> new TowerAshlarBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.STONE)
                    .strength(2.4F, 8.0F)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.STONE)));

    public static final RegistryObject<RotatedPillarBlock> RUNED_TOWER_PILLAR = register("runed_tower_pillar",
            () -> new RotatedPillarBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.DEEPSLATE)
                    .strength(2.8F, 9.0F)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.DEEPSLATE_BRICKS)));

    public static final RegistryObject<Block> GILDED_BIRCH_PANELYING = register("gilded_birch_paneling",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.SAND)
                    .strength(2.0F, 4.0F)
                    .sound(SoundType.WOOD)));

    public static final RegistryObject<Block> TOWER_ROOF_SHINGLE = register("tower_roof_shingle",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_CYAN)
                    .strength(2.2F, 6.0F)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.DEEPSLATE_TILES)));

    public static final RegistryObject<StairBlock> TOWER_ROOF_STAIRS = register("tower_roof_stairs",
            () -> new StairBlock(() -> TOWER_ROOF_SHINGLE.get().defaultBlockState(),
                    BlockBehaviour.Properties.copy(TOWER_ROOF_SHINGLE.get())));

    public static final RegistryObject<ScepterStainedGlassBlock> SCEPTER_STAINED_GLASS = register("scepter_stained_glass",
            () -> new ScepterStainedGlassBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_PURPLE)
                    .strength(0.6F)
                    .sound(SoundType.GLASS)
                    .noOcclusion()
                    .isValidSpawn((s, l, p, t) -> false)
                    .isRedstoneConductor((s, l, p) -> false)
                    .isSuffocating((s, l, p) -> false)
                    .isViewBlocking((s, l, p) -> false)));

    public static final RegistryObject<ScepterConduitBlock> SCEPTER_CONDUIT = register("scepter_conduit",
            () -> new ScepterConduitBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.DEEPSLATE)
                    .strength(-1.0F, 3600000.0F)
                    .noLootTable()
                    .pushReaction(PushReaction.BLOCK)
                    .sound(SoundType.AMETHYST)
                    .lightLevel(state -> state.getValue(ScepterConduitBlock.LIT) ? 11 : 0)));

    // --- 3D Showcase & Puzzle Mechanism Blocks ---

    public static final RegistryObject<LichSealBlock> LICH_SEAL = register("lich_seal", LichSealBlock::new);

    public static final RegistryObject<MemoryEaselBlock> MEMORY_EASEL = register("memory_easel",
            () -> new MemoryEaselBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD)
                    .strength(-1.0F, 3600000.0F)
                    .noLootTable()
                    .noOcclusion()
                    .pushReaction(PushReaction.BLOCK)
                    .sound(SoundType.WOOD)
                    .lightLevel(state -> state.getValue(MemoryEaselBlock.SOLVED) ? 11 : 2)));

    public static final RegistryObject<WardPrismBlock> WARD_PRISM = register("ward_prism",
            () -> new WardPrismBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_CYAN)
                    .strength(-1.0F, 3600000.0F)
                    .noLootTable()
                    .noOcclusion()
                    .pushReaction(PushReaction.BLOCK)
                    .sound(SoundType.AMETHYST)
                    .lightLevel(state -> 10)));

    public static final RegistryObject<ScepterEmitterBlock> SCEPTER_EMITTER = register("scepter_emitter",
            () -> new ScepterEmitterBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.DEEPSLATE)
                    .strength(-1.0F, 3600000.0F)
                    .noLootTable()
                    .noOcclusion()
                    .pushReaction(PushReaction.BLOCK)
                    .sound(SoundType.DEEPSLATE_BRICKS)
                    .lightLevel(state -> 10)));

    public static final RegistryObject<SoulValveBlock> SOUL_VALVE = register("soul_valve",
            () -> new SoulValveBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_RED)
                    .strength(-1.0F, 3600000.0F)
                    .noLootTable()
                    .noOcclusion()
                    .pushReaction(PushReaction.BLOCK)
                    .sound(SoundType.GLASS)
                    .lightLevel(state -> state.getValue(SoulValveBlock.LEVEL) * 5)));

    public static final RegistryObject<LichChandelierBlock> LICH_CHANDELIER = register("lich_chandelier",
            () -> new LichChandelierBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(2.5F, 6.0F)
                    .noOcclusion()
                    .sound(SoundType.LANTERN)
                    .lightLevel(state -> state.getValue(LichChandelierBlock.LIT) ? 15 : 0)));

    // --- Top-Floor Painter Studio Staging Props ---

    public static final RegistryObject<LichStudioAnchorBlock> LICH_STUDIO_ANCHOR = register("lich_studio_anchor",
            () -> new LichStudioAnchorBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD)
                    .strength(-1.0F, 3600000.0F)
                    .noLootTable()
                    .noOcclusion()
                    .pushReaction(PushReaction.BLOCK)
                    .sound(SoundType.WOOD)));

    public static final RegistryObject<LichStudioEaselBlock> LICH_STUDIO_EASEL = register("lich_studio_easel",
            () -> new LichStudioEaselBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD)
                    .strength(-1.0F, 3600000.0F)
                    .noLootTable()
                    .noOcclusion()
                    .pushReaction(PushReaction.BLOCK)
                    .sound(SoundType.WOOD)
                    .lightLevel(state -> state.getValue(LichStudioEaselBlock.STAGE) == LichStudioEaselBlock.Stage.REVEALED ? 7 : 0)));

    public static final RegistryObject<LichStudioStoolBlock> LICH_STUDIO_STOOL = register("lich_studio_stool",
            () -> new LichStudioStoolBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD)
                    .strength(-1.0F, 3600000.0F)
                    .noLootTable()
                    .noOcclusion()
                    .pushReaction(PushReaction.BLOCK)
                    .sound(SoundType.WOOD)));

    public static final RegistryObject<LichStudioSwordBlock> LICH_STUDIO_SWORD = register("lich_studio_sword",
            () -> new LichStudioSwordBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(-1.0F, 3600000.0F)
                    .noLootTable()
                    .noOcclusion()
                    .pushReaction(PushReaction.BLOCK)
                    .sound(SoundType.METAL)
                    .lightLevel(state -> 4)));

    public static final RegistryObject<BlockEntityType<LichStudioAnchorBlockEntity>> LICH_STUDIO_ANCHOR_BE =
            BLOCK_ENTITIES.register("lich_studio_anchor", () -> BlockEntityType.Builder.of(
                    LichStudioAnchorBlockEntity::new, LICH_STUDIO_ANCHOR.get()).build(null));

    private static <T extends Block> RegistryObject<T> register(String name, Supplier<T> factory) {
        RegistryObject<T> block = BLOCKS.register(name, factory);
        ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
        return block;
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
    }

    private LichTowerBlocks() {
    }
}
