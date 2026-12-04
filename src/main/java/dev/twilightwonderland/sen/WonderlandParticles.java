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

    private WonderlandParticles() {}
}
