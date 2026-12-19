package dev.twilightwonderland.messenger;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.dealer.Dealer;
import dev.twilightwonderland.dealer.DealerBoss;
import dev.twilightwonderland.dealer.DealerBulletProjectile;
import dev.twilightwonderland.dealer.DealerCardProjectile;
import dev.twilightwonderland.dealer.DealerChipEntity;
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
    public static final RegistryObject<EntityType<DealerBoss>> DEALER_BOSS = ENTITIES.register("dealer_boss", () ->
            EntityType.Builder.<DealerBoss>of(DealerBoss::new, MobCategory.MONSTER).sized(0.85F, 2.35F)
                    .clientTrackingRange(10).updateInterval(1).build(TwilightWonderland.MOD_ID + ":dealer_boss"));
    public static final RegistryObject<EntityType<DealerCardProjectile>> DEALER_CARD = ENTITIES.register("dealer_card", () ->
            EntityType.Builder.<DealerCardProjectile>of(DealerCardProjectile::new, MobCategory.MISC).sized(0.55F, 0.35F)
                    .clientTrackingRange(8).updateInterval(1).build(TwilightWonderland.MOD_ID + ":dealer_card"));
    public static final RegistryObject<EntityType<DealerBulletProjectile>> DEALER_BULLET = ENTITIES.register("dealer_bullet", () ->
            EntityType.Builder.<DealerBulletProjectile>of(DealerBulletProjectile::new, MobCategory.MISC).sized(0.35F, 0.35F)
                    .clientTrackingRange(8).updateInterval(1).build(TwilightWonderland.MOD_ID + ":dealer_bullet"));
    public static final RegistryObject<EntityType<DealerChipEntity>> DEALER_CHIP = ENTITIES.register("dealer_chip", () ->
            EntityType.Builder.<DealerChipEntity>of(DealerChipEntity::new, MobCategory.MISC).sized(0.65F, 0.25F)
                    .clientTrackingRange(8).updateInterval(2).build(TwilightWonderland.MOD_ID + ":dealer_chip"));
    public static final RegistryObject<EntityType<RabbitMessenger>> RABBIT = ENTITIES.register("rabbit_messenger",
            () -> EntityType.Builder.<RabbitMessenger>of(RabbitMessenger::new, MobCategory.MISC)
                    .sized(.55F, .65F).clientTrackingRange(6).updateInterval(2)
                    .build(TwilightWonderland.MOD_ID + ":rabbit_messenger"));

    @SubscribeEvent
    public static void attributes(EntityAttributeCreationEvent event) {
        event.put(RABBIT.get(), RabbitMessenger.attributes().build());
        event.put(DEALER_BOSS.get(), DealerBoss.attributes().build());
    }

    private MessengerEntities() {}
}
