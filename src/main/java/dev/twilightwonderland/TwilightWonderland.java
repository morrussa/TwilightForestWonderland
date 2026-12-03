package dev.twilightwonderland;

import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.portal.WonderlandBlocks;
import dev.twilightwonderland.sen.SenNetwork;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(TwilightWonderland.MOD_ID)
public final class TwilightWonderland {
    public static final String MOD_ID = "twilight_wonderland";

    public TwilightWonderland(FMLJavaModLoadingContext context) {
        context.registerConfig(ModConfig.Type.SERVER, WonderlandConfig.SPEC);
        WonderlandBlocks.BLOCKS.register(context.getModEventBus());
        SenNetwork.register();
    }
}
