package dev.twilightwonderland.portal;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class WonderlandBlocks {
    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, TwilightWonderland.MOD_ID);
    public static final RegistryObject<WonderlandPortalBlock> RABBIT_PORTAL = register("rabbit_portal", PortalKind.RABBIT);
    public static final RegistryObject<WonderlandPortalBlock> BLOOD_PORTAL = register("blood_portal", PortalKind.BLOOD);

    private static RegistryObject<WonderlandPortalBlock> register(String name, PortalKind kind) {
        int light = kind == PortalKind.RABBIT ? 14 : 4;
        SoundType sound = kind == PortalKind.RABBIT ? SoundType.AMETHYST : SoundType.HONEY_BLOCK;
        return BLOCKS.register(name, () -> new WonderlandPortalBlock(kind, BlockBehaviour.Properties.of()
                .pushReaction(PushReaction.BLOCK).strength(-1.0F).sound(sound)
                .lightLevel(state -> light).noCollission().noOcclusion().noLootTable()));
    }

    private WonderlandBlocks() {
    }
}
