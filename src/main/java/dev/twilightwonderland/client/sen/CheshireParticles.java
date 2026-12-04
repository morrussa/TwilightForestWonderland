package dev.twilightwonderland.client.sen;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.sen.ClientSen;
import dev.twilightwonderland.sen.WonderlandParticles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.*;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import twilightforest.world.registration.TFGenerationSettings;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class CheshireParticles {
    @SubscribeEvent
    public static void register(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(WonderlandParticles.CHESHIRE_GRIN.get(), GrinProvider::new);
        event.registerSpriteSet(WonderlandParticles.CHESHIRE_MIST.get(), MistProvider::new);
    }

    private static boolean visible(ClientLevel level) {
        var player = Minecraft.getInstance().player;
        return player != null && player.isAlive() && !player.isSpectator() && !player.isSleeping()
                && level.dimension().equals(TFGenerationSettings.DIMENSION_KEY)
                && ClientSen.get() <= WonderlandConfig.LOW_SEN_THRESHOLD.get();
    }

    private static final class Grin extends TextureSheetParticle {
        private final Vec3 origin;
        private final Vec3 drift;

        private Grin(ClientLevel level, double x, double y, double z, double dx, double dy, double dz, SpriteSet sprites) {
            super(level, x, y, z);
            origin = new Vec3(x, y, z);
            drift = new Vec3(dx, dy, dz);
            lifetime = 60;
            quadSize = 0.85F;
            hasPhysics = false;
            alpha = 0;
            pickSprite(sprites);
        }

        @Override
        public void tick() {
            xo = x;
            yo = y;
            zo = z;
            if (++age >= lifetime || !visible(level)) {
                remove();
                return;
            }
            float progress = Mth.clamp((age - 10F) / 44F, 0, 1);
            float eased = progress * progress * (3 - 2 * progress);
            Vec3 point = origin.add(drift.scale(eased));
            setPos(point.x, point.y + Math.sin(age * 0.13) * 0.07, point.z);
            alpha = 0.92F * Math.min(Mth.clamp(age / 10F, 0, 1), Mth.clamp((lifetime - age) / 18F, 0, 1));
            if (age % 4 == 0 && age < 46) {
                level.addParticle(WonderlandParticles.CHESHIRE_MIST.get(),
                        x + (random.nextDouble() - 0.5) * 1.4, y + (random.nextDouble() - 0.5) * 0.5,
                        z + (random.nextDouble() - 0.5) * 0.6, drift.x * 0.005, 0.008, drift.z * 0.005);
            }
        }

        @Override public ParticleRenderType getRenderType() { return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT; }
        @Override protected int getLightColor(float partialTick) { return 0xF000F0; }
    }

    private static final class Mist extends TextureSheetParticle {
        private Mist(ClientLevel level, double x, double y, double z, double dx, double dy, double dz, SpriteSet sprites) {
            super(level, x, y, z);
            xd = dx;
            yd = dy;
            zd = dz;
            lifetime = 24;
            quadSize = 0.65F;
            friction = 0.96F;
            hasPhysics = false;
            setColor(0.78F, 0.68F, 0.9F);
            alpha = 0;
            pickSprite(sprites);
        }

        @Override public void tick() {
            super.tick();
            if (!visible(level)) remove();
            alpha = 0.35F * (float) Math.sin(Math.PI * Math.min(age, lifetime) / lifetime);
            quadSize += 0.012F;
        }

        @Override public ParticleRenderType getRenderType() { return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT; }
        @Override protected int getLightColor(float partialTick) { return 0xF000F0; }
    }

    private record GrinProvider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                                  double dx, double dy, double dz) {
            return visible(level) ? new Grin(level, x, y, z, dx, dy, dz, sprites) : null;
        }
    }

    private record MistProvider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                                  double dx, double dy, double dz) {
            return visible(level) ? new Mist(level, x, y, z, dx, dy, dz, sprites) : null;
        }
    }

    private CheshireParticles() {}
}
