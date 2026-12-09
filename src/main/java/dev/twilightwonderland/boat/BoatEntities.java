package dev.twilightwonderland.boat;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class BoatEntities {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, TwilightWonderland.MOD_ID);

    public static final RegistryObject<EntityType<PaperBoat>> PAPER_BOAT =
            ENTITIES.register("paper_boat", () -> EntityType.Builder
                    .<PaperBoat>of(PaperBoat::new, MobCategory.MISC)
                    .sized(1.375F, 0.5625F)
                    .clientTrackingRange(10)
                    .build(TwilightWonderland.MOD_ID + ":paper_boat"));

    private BoatEntities() {}
}
