package dev.twilightwonderland.messenger;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.dealer.Dealer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class MessengerEntities {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, TwilightWonderland.MOD_ID);
    public static final RegistryObject<EntityType<Dealer>> DEALER = ENTITIES.register("dealer", () ->
            EntityType.Builder.<Dealer>of(Dealer::new, MobCategory.MISC).sized(.94f, 2.5f)
                    .noSave().noSummon().clientTrackingRange(6).build(TwilightWonderland.MOD_ID + ":dealer"));
    public static final RegistryObject<EntityType<RabbitMessenger>> RABBIT = ENTITIES.register("rabbit_messenger",
            () -> EntityType.Builder.<RabbitMessenger>of(RabbitMessenger::new, MobCategory.MISC)
                    .sized(.55F, .65F).clientTrackingRange(6).updateInterval(2)
                    .build(TwilightWonderland.MOD_ID + ":rabbit_messenger"));

    @SubscribeEvent
    public static void attributes(EntityAttributeCreationEvent event) {
        event.put(RABBIT.get(), RabbitMessenger.attributes().build());
    }

    private MessengerEntities() {}
}
