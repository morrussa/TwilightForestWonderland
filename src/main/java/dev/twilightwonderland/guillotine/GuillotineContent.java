package dev.twilightwonderland.guillotine;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** Independent registration entry point. Only the recoverable blade has a BlockItem. */
public final class GuillotineContent {
    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, TwilightWonderland.MOD_ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, TwilightWonderland.MOD_ID);
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, TwilightWonderland.MOD_ID);

    public static final RegistryObject<GuillotineFrameBlock> FRAME =
            BLOCKS.register("guillotine_frame", () -> new GuillotineFrameBlock(frameProperties()));
    public static final RegistryObject<GuillotinePartBlock> PART =
            BLOCKS.register("guillotine_part", () -> new GuillotinePartBlock(frameProperties()));
    public static final RegistryObject<GuillotineBladeBlock> BLADE =
            BLOCKS.register("guillotine_blade", () -> new GuillotineBladeBlock(BlockBehaviour.Properties.of()
                    .strength(4.0F, 12.0F).sound(SoundType.METAL).noOcclusion()
                    .pushReaction(PushReaction.BLOCK).noLootTable()));
    public static final RegistryObject<BlockEntityType<GuillotineBlockEntity>> FRAME_ENTITY =
            BLOCK_ENTITIES.register("guillotine_frame", () ->
                    BlockEntityType.Builder.of(GuillotineBlockEntity::new, FRAME.get()).build(null));
    public static final RegistryObject<BlockItem> BLADE_ITEM =
            ITEMS.register("guillotine_blade", () -> new GuillotineBladeItem(BLADE.get(), new Item.Properties()));

    private GuillotineContent() {}

    private static BlockBehaviour.Properties frameProperties() {
        return BlockBehaviour.Properties.of().strength(-1.0F, 3_600_000.0F).sound(SoundType.WOOD)
                .noOcclusion().noLootTable().pushReaction(PushReaction.BLOCK);
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        BLOCK_ENTITIES.register(bus);
        ITEMS.register(bus);
    }
}
