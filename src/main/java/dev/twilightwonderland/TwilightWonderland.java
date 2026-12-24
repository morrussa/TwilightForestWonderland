package dev.twilightwonderland;

import dev.twilightwonderland.boat.BoatEntities;
import dev.twilightwonderland.combat.revolver.RevolverSounds;
import dev.twilightwonderland.companion.PocketWatchSounds;
import dev.twilightwonderland.combat.revolver.menu.GunAttachmentMenus;
import dev.twilightwonderland.combat.revolver.menu.GunAttachmentNetwork;
import dev.twilightwonderland.config.WonderlandClientConfig;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.portal.WonderlandBlocks;
import dev.twilightwonderland.scale.WonderlandScale;
import dev.twilightwonderland.item.MedicineNetwork;
import dev.twilightwonderland.sen.SenNetwork;
import dev.twilightwonderland.sen.WonderlandParticles;
import dev.twilightwonderland.combat.lich.LichEntities;
import dev.twilightwonderland.combat.lich.LichNetwork;
import dev.twilightwonderland.combat.naga.NagaEntities;
import dev.twilightwonderland.combat.naga.NagaNetwork;
import dev.twilightwonderland.companion.CompanionEntities;
import dev.twilightwonderland.companion.CompanionMenus;
import dev.twilightwonderland.companion.CompanionNetwork;
import dev.twilightwonderland.item.WonderlandRecipes;
import dev.twilightwonderland.hallucination.HallucinationNetwork;
import dev.twilightwonderland.messenger.MessengerEntities;
import dev.twilightwonderland.narrative.WonderlandLootModifiers;
import dev.twilightwonderland.guillotine.GuillotineContent;
import dev.twilightwonderland.guillotine.GuillotineNetwork;
import dev.twilightwonderland.guillotine.GuillotineStructure;
import dev.twilightwonderland.town.TownResidents;
import dev.twilightwonderland.portal.GuillotineReturn;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(TwilightWonderland.MOD_ID)
public final class TwilightWonderland {
    public static final String MOD_ID = "twilight_wonderland";

    public TwilightWonderland(FMLJavaModLoadingContext context) {
        context.registerConfig(ModConfig.Type.SERVER, WonderlandConfig.SPEC);
        context.registerConfig(ModConfig.Type.CLIENT, WonderlandClientConfig.SPEC);
        WonderlandBlocks.BLOCKS.register(context.getModEventBus());
        dev.twilightwonderland.worldgen.LichTowerBlocks.register(context.getModEventBus());
        dev.twilightwonderland.morrow.MorrowBlocks.register(context.getModEventBus());
        dev.twilightwonderland.decor.WonderlandDecorContent.register(context.getModEventBus());
        dev.twilightwonderland.lake.WonderlandLakeContent.register(context.getModEventBus());
        GuillotineContent.register(context.getModEventBus());
        GuillotineNetwork.register();
        GuillotineStructure.setReturnHandler(GuillotineReturn::activate);
        WonderlandItems.ITEMS.register(context.getModEventBus());
        dev.twilightwonderland.relic.RabbitRelics.ITEMS.register(context.getModEventBus());
        WonderlandItems.TABS.register(context.getModEventBus());
        RevolverSounds.register(context.getModEventBus());
        PocketWatchSounds.register(context.getModEventBus());
        dev.twilightwonderland.sound.WonderlandSounds.register(context.getModEventBus());
        WonderlandParticles.PARTICLES.register(context.getModEventBus());
        SenNetwork.register();
        context.getModEventBus().addListener(WonderlandScale::setup);
        MedicineNetwork.register();
        NagaEntities.ENTITIES.register(context.getModEventBus());
        NagaNetwork.register();
        LichEntities.ENTITIES.register(context.getModEventBus());
        LichNetwork.register();
        dev.twilightwonderland.dealer.DealerBossNetwork.register();
        MessengerEntities.ENTITIES.register(context.getModEventBus());
        TownResidents.register(context.getModEventBus());
        dev.twilightwonderland.hatter.MadHatterEntities.register(context.getModEventBus());
        dev.twilightwonderland.hatter.MadHatterNetwork.register();
        CompanionEntities.ENTITIES.register(context.getModEventBus());
        BoatEntities.ENTITIES.register(context.getModEventBus());
        CompanionMenus.MENUS.register(context.getModEventBus());
        GunAttachmentMenus.MENUS.register(context.getModEventBus());
        GunAttachmentNetwork.register();
        WonderlandRecipes.SERIALIZERS.register(context.getModEventBus());
        CompanionNetwork.register();
        dev.twilightwonderland.timestop.TimeStopNetwork.register();
        dev.twilightwonderland.lake.LakeSonarNetwork.register();
        dev.twilightwonderland.lake.PastRabbitNetwork.register();
        HallucinationNetwork.register();
        WonderlandLootModifiers.LOOT_MODIFIERS.register(context.getModEventBus());
        dev.twilightwonderland.isolation.IsolationNetwork.register();
        dev.twilightwonderland.grapple.GrappleNetwork.register();
        dev.twilightwonderland.bond.NpcBondManager.init();
    }
}
