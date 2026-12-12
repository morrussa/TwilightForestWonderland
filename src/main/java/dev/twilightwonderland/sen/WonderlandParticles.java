package dev.twilightwonderland.sen;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class WonderlandParticles {
    public static final DeferredRegister<ParticleType<?>> PARTICLES =
            DeferredRegister.create(ForgeRegistries.PARTICLE_TYPES, TwilightWonderland.MOD_ID);
    public static final RegistryObject<SimpleParticleType> CHESHIRE_GRIN =
            PARTICLES.register("cheshire_grin", () -> new SimpleParticleType(true));
    public static final RegistryObject<SimpleParticleType> CHESHIRE_MIST =
            PARTICLES.register("cheshire_mist", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> FAIRY_SPARKLE =
            PARTICLES.register("fairy_sparkle", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> FAIRY_PETAL =
            PARTICLES.register("fairy_petal", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> FOREST_FIREFLY =
            PARTICLES.register("forest_firefly", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> FOREST_PETAL =
            PARTICLES.register("forest_petal", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> BLOOD_BUBBLE =
            PARTICLES.register("blood_bubble", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> BLOOD_DROPLET =
            PARTICLES.register("blood_droplet", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> BLOOD_MIST =
            PARTICLES.register("blood_mist", () -> new SimpleParticleType(false));

    private WonderlandParticles() {}
}
