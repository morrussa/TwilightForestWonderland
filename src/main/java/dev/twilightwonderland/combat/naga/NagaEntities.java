package dev.twilightwonderland.combat.naga;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=TwilightWonderland.MOD_ID,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class NagaEntities {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, TwilightWonderland.MOD_ID);
    public static final RegistryObject<EntityType<WonderlandNaga>> WONDERLAND_NAGA = ENTITIES.register("wonderland_naga",
            () -> EntityType.Builder.<WonderlandNaga>of(WonderlandNaga::new, MobCategory.MONSTER)
                    .sized(3.0F, 2.4F).clientTrackingRange(12).updateInterval(1)
                    .build("twilight_wonderland:wonderland_naga"));
    public static final RegistryObject<EntityType<ResonantScale>> SCALE = ENTITIES.register("resonant_scale",
            () -> EntityType.Builder.<ResonantScale>of(ResonantScale::new, MobCategory.MISC)
                    .sized(1.1F, 1.25F).clientTrackingRange(8).updateInterval(1)
                    .build("twilight_wonderland:resonant_scale"));
    public static final RegistryObject<EntityType<NagaRemnant>> REMNANT=ENTITIES.register("naga_remnant",
            ()->EntityType.Builder.<NagaRemnant>of(NagaRemnant::new,MobCategory.MONSTER).sized(3,2.5F)
                    .clientTrackingRange(12).updateInterval(1).build("twilight_wonderland:naga_remnant"));
    public static final RegistryObject<EntityType<NagaBloodStain>> BLOOD_STAIN=ENTITIES.register("naga_blood",
            ()->EntityType.Builder.<NagaBloodStain>of(NagaBloodStain::new,MobCategory.MISC).sized(6,.1F)
                    .clientTrackingRange(10).updateInterval(20).build("twilight_wonderland:naga_blood"));
    @SubscribeEvent public static void attributes(EntityAttributeCreationEvent event){
        event.put(WONDERLAND_NAGA.get(), WonderlandNaga.registerWonderlandAttributes().build());
        event.put(REMNANT.get(), NagaRemnant.attributes().build());
    }
    private NagaEntities() {}
}
