package dev.twilightwonderland.portal;

import dev.twilightwonderland.config.WonderlandConfig;
import net.minecraft.world.level.block.state.BlockState;

public enum PortalKind {
    RABBIT, BLOOD;

    public int entrySen() {
        return this == RABBIT ? WonderlandConfig.RABBIT_ENTRY_SEN.get() : WonderlandConfig.MEAT_ENTRY_SEN.get();
    }

    public BlockState state() {
        return (this == RABBIT ? WonderlandBlocks.RABBIT_PORTAL : WonderlandBlocks.BLOOD_PORTAL)
                .get().defaultBlockState();
    }

    public static PortalKind from(BlockState state) {
        return state.getBlock() instanceof WonderlandPortalBlock portal ? portal.kind() : RABBIT;
    }
}
