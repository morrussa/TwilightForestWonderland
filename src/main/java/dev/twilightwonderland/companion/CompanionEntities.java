package dev.twilightwonderland.companion;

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
public final class CompanionEntities {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, TwilightWonderland.MOD_ID);

    public static final RegistryObject<EntityType<WonderlandCompanion>> ALICE_COMPANION =
            ENTITIES.register("alice_companion", () -> EntityType.Builder
                    .<WonderlandCompanion>of(WonderlandCompanion::new, MobCategory.CREATURE)
                    .sized(0.55F, 1.78F)
                    .clientTrackingRange(8)
                    .updateInterval(2)
                    .build(TwilightWonderland.MOD_ID + ":alice_companion"));

    @SubscribeEvent
    public static void attributes(EntityAttributeCreationEvent event) {
        event.put(ALICE_COMPANION.get(), WonderlandCompanion.attributes().build());
    }

    private CompanionEntities() {}
}
