package dev.twilightwonderland.combat.naga;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class NagaEntities {
    public static final net.minecraft.resources.ResourceKey<net.minecraft.world.damagesource.DamageType> ERUPTION =
            net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DAMAGE_TYPE,
                    new net.minecraft.resources.ResourceLocation(TwilightWonderland.MOD_ID, "naga_eruption"));
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, TwilightWonderland.MOD_ID);
    public static final RegistryObject<EntityType<ResonantScale>> SCALE = ENTITIES.register("resonant_scale",
            () -> EntityType.Builder.<ResonantScale>of(ResonantScale::new, MobCategory.MISC)
                    .sized(0.75F, 0.4F).clientTrackingRange(8).updateInterval(2)
                    .build("twilight_wonderland:resonant_scale"));
    private NagaEntities() {}
}
