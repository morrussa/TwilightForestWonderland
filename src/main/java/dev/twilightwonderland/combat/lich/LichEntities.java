package dev.twilightwonderland.combat.lich;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class LichEntities {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, TwilightWonderland.MOD_ID);

    public static final RegistryObject<EntityType<WonderlandLich>> WONDERLAND_LICH = ENTITIES.register("wonderland_lich",
            () -> EntityType.Builder.<WonderlandLich>of(WonderlandLich::new, MobCategory.MONSTER)
                    .sized(1.15F, 3.65F)
                    .clientTrackingRange(12)
                    .updateInterval(1)
                    .build("twilight_wonderland:wonderland_lich"));

    public static final RegistryObject<EntityType<LichCrownOrb>> CROWN_ORB = ENTITIES.register("lich_crown_orb",
            () -> EntityType.Builder.<LichCrownOrb>of(LichCrownOrb::new, MobCategory.MISC)
                    .sized(0.75F, 0.75F)
                    .clientTrackingRange(10)
                    .updateInterval(1)
                    .build("twilight_wonderland:lich_crown_orb"));

    @SubscribeEvent
    public static void attributes(EntityAttributeCreationEvent event) {
        event.put(WONDERLAND_LICH.get(), WonderlandLich.registerWonderlandAttributes().build());
    }

    private LichEntities() {
    }
}
