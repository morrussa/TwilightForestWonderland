package dev.twilightwonderland.client.portal;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.sen.WonderlandParticles;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Custom client-side particles for Wonderland's two portals:
 * - White Portal (Fairytale Mirror): twinkling 4-pointed golden-ivory starlight & fluttering storybook petals.
 * - Red Portal (Blood Pool): swelling/popping glossy blood bubbles, heavy wet droplets, and low-creeping crimson miasma.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class PortalParticles {
    @SubscribeEvent
    public static void register(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(WonderlandParticles.FAIRY_SPARKLE.get(), FairySparkleProvider::new);
        event.registerSpriteSet(WonderlandParticles.FAIRY_PETAL.get(), FairyPetalProvider::new);
        event.registerSpriteSet(WonderlandParticles.BLOOD_BUBBLE.get(), BloodBubbleProvider::new);
        event.registerSpriteSet(WonderlandParticles.BLOOD_DROPLET.get(), BloodDropletProvider::new);
        event.registerSpriteSet(WonderlandParticles.BLOOD_MIST.get(), BloodMistProvider::new);
    }

    private static int floorBlockLight(int packedLight, int minBlockLight) {
        int block = Math.max(LightTexture.block(packedLight), minBlockLight);
        int sky = LightTexture.sky(packedLight);
        return LightTexture.pack(block, sky);
    }

    private static final class FairySparkle extends TextureSheetParticle {
        private final float baseSize;
        private final float phase;
        private final float spiralSpeed;
        private final float spiralRadius;

        private FairySparkle(ClientLevel level, double x, double y, double z,
                             double dx, double dy, double dz, SpriteSet sprites) {
            super(level, x, y, z, dx, dy, dz);
            this.xd = dx * 0.4;
            this.yd = dy > 0.001 ? dy : (0.015 + random.nextDouble() * 0.016);
            this.zd = dz * 0.4;
            this.lifetime = 38 + random.nextInt(28);
            this.baseSize = 0.055F + random.nextFloat() * 0.055F;
            this.quadSize = 0.01F;
            this.phase = random.nextFloat() * Mth.TWO_PI;
            this.spiralSpeed = 0.13F + random.nextFloat() * 0.08F;
            this.spiralRadius = 0.0045F + random.nextFloat() * 0.005F;
            this.hasPhysics = false;
            this.friction = 0.985F;

            // Luminous storybook tint: warm ivory, champagne gold, or pastel sky-pearl
            int tone = random.nextInt(3);
            if (tone == 0) {
                setColor(1.0F, 0.98F, 0.90F);
            } else if (tone == 1) {
                setColor(1.0F, 0.91F, 0.66F);
            } else {
                setColor(0.88F, 0.95F, 1.0F);
            }
            this.alpha = 0.0F;
            pickSprite(sprites);
        }

        @Override
        public void tick() {
            this.xo = this.x;
            this.yo = this.y;
            this.zo = this.z;
            if (this.age++ >= this.lifetime) {
                this.remove();
                return;
            }
            float progress = this.age / (float) this.lifetime;
            float angle = this.age * this.spiralSpeed + this.phase;
            this.x += this.xd + Math.cos(angle) * this.spiralRadius;
            this.y += this.yd * (1.0 - progress * 0.35);
            this.z += this.zd + Math.sin(angle) * this.spiralRadius;
            this.xd *= this.friction;
            this.zd *= this.friction;

            float envelope = Mth.sin(progress * Mth.PI);
            float twinkle = 0.72F + 0.34F * Mth.sin(this.age * 0.42F + this.phase);
            this.quadSize = this.baseSize * envelope * twinkle;
            this.alpha = Mth.clamp(envelope * 1.15F * (0.78F + 0.22F * twinkle), 0.0F, 0.96F);
        }

        @Override
        public ParticleRenderType getRenderType() {
            return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
        }

        @Override
        protected int getLightColor(float partialTick) {
            return LightTexture.FULL_BRIGHT;
        }
    }

    private static final class FairyPetal extends TextureSheetParticle {
        private final float phase;
        private final float swayFreq;
        private final float spinRate;

        private FairyPetal(ClientLevel level, double x, double y, double z,
                           double dx, double dy, double dz, SpriteSet sprites) {
            super(level, x, y, z, dx, dy, dz);
            this.xd = dx;
            this.yd = dy > 0.001 ? dy : (0.012 + random.nextDouble() * 0.012);
            this.zd = dz;
            this.lifetime = 56 + random.nextInt(36);
            this.quadSize = 0.065F + random.nextFloat() * 0.045F;
            this.phase = random.nextFloat() * Mth.TWO_PI;
            this.swayFreq = 0.09F + random.nextFloat() * 0.06F;
            this.spinRate = (random.nextBoolean() ? 1.0F : -1.0F) * (0.045F + random.nextFloat() * 0.05F);
            this.roll = random.nextFloat() * Mth.TWO_PI;
            this.oRoll = this.roll;
            this.hasPhysics = false;

            int tone = random.nextInt(3);
            if (tone == 0) {
                setColor(1.0F, 0.98F, 0.96F); // ivory blossom
            } else if (tone == 1) {
                setColor(1.0F, 0.87F, 0.93F); // pastel fairytale rose
            } else {
                setColor(0.87F, 0.94F, 1.0F); // azure bluet petal
            }
            this.alpha = 0.0F;
            pickSprite(sprites);
        }

        @Override
        public void tick() {
            this.xo = this.x;
            this.yo = this.y;
            this.zo = this.z;
            this.oRoll = this.roll;
            if (this.age++ >= this.lifetime) {
                this.remove();
                return;
            }
            float t = this.age / (float) this.lifetime;
            float flutter = Mth.sin(this.age * this.swayFreq + this.phase);
            this.x += this.xd + flutter * 0.011;
            this.y += this.yd * (1.0 - t * 0.55) + Mth.cos(this.age * this.swayFreq * 1.4F + this.phase) * 0.0025;
            this.z += this.zd + Mth.cos(this.age * this.swayFreq * 0.85F + this.phase) * 0.011;
            this.xd *= 0.96;
            this.zd *= 0.96;
            this.roll += this.spinRate * (0.65F + 0.55F * Math.abs(flutter));

            float fadeIn = Mth.clamp(this.age / 10.0F, 0.0F, 1.0F);
            float fadeOut = Mth.clamp((this.lifetime - this.age) / 18.0F, 0.0F, 1.0F);
            this.alpha = 0.90F * Math.min(fadeIn, fadeOut);
        }

        @Override
        public ParticleRenderType getRenderType() {
            return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
        }

        @Override
        protected int getLightColor(float partialTick) {
            return floorBlockLight(super.getLightColor(partialTick), 13);
        }
    }

    private static final class BloodBubble extends TextureSheetParticle {
        private final SpriteSet sprites;
        private final float targetSize;
        private boolean popped;

        private BloodBubble(ClientLevel level, double x, double y, double z,
                            double dx, double dy, double dz, SpriteSet sprites) {
            super(level, x, y, z, 0, 0, 0);
            this.sprites = sprites;
            this.lifetime = 22 + random.nextInt(18);
            this.targetSize = 0.065F + random.nextFloat() * 0.055F;
            this.quadSize = this.targetSize * 0.45F;
            this.hasPhysics = false;
            this.xd = dx * 0.08;
            this.yd = 0.0012;
            this.zd = dz * 0.08;
            this.alpha = 0.94F;
            setSpriteFromAge(sprites);
        }

        @Override
        public void tick() {
            this.xo = this.x;
            this.yo = this.y;
            this.zo = this.z;
            if (this.age++ >= this.lifetime) {
                this.remove();
                return;
            }
            float progress = this.age / (float) this.lifetime;
            setSpriteFromAge(this.sprites);

            if (progress < 0.78F) {
                float swell = Mth.clamp(progress / 0.78F, 0.0F, 1.0F);
                this.quadSize = Mth.lerp(swell * swell, this.targetSize * 0.45F, this.targetSize * 1.15F);
                this.y += this.yd * (1.0 - swell);
                this.x += this.xd;
                this.z += this.zd;
            } else {
                // Burst phase: expand slightly into crimson pop ring and kick tiny wet droplets
                this.quadSize = this.targetSize * (1.15F + (progress - 0.78F) * 2.2F);
                this.alpha = Mth.clamp((1.0F - progress) / 0.22F, 0.0F, 1.0F) * 0.88F;
                if (!this.popped) {
                    this.popped = true;
                    int drops = 1 + random.nextInt(2);
                    for (int i = 0; i < drops; i++) {
                        double ang = random.nextDouble() * Mth.TWO_PI;
                        double spd = 0.015 + random.nextDouble() * 0.025;
                        level.addParticle(WonderlandParticles.BLOOD_DROPLET.get(),
                                this.x, this.y + 0.02, this.z,
                                Math.cos(ang) * spd, 0.055 + random.nextDouble() * 0.045, Math.sin(ang) * spd);
                    }
                }
            }
        }

        @Override
        public ParticleRenderType getRenderType() {
            return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
        }

        @Override
        protected int getLightColor(float partialTick) {
            return floorBlockLight(super.getLightColor(partialTick), 5);
        }
    }

    private static final class BloodDroplet extends TextureSheetParticle {
        private BloodDroplet(ClientLevel level, double x, double y, double z,
                             double dx, double dy, double dz, SpriteSet sprites) {
            super(level, x, y, z, dx, dy, dz);
            this.xd = dx;
            this.yd = dy;
            this.zd = dz;
            this.gravity = 0.42F;
            this.friction = 0.96F;
            this.lifetime = 16 + random.nextInt(14);
            this.quadSize = 0.042F + random.nextFloat() * 0.032F;
            this.alpha = 0.95F;
            pickSprite(sprites);
        }

        @Override
        public void tick() {
            super.tick();
            if (this.onGround) {
                this.remove();
                return;
            }
            float fade = Mth.clamp((this.lifetime - this.age) / 6.0F, 0.0F, 1.0F);
            this.alpha = 0.95F * fade;
        }

        @Override
        public ParticleRenderType getRenderType() {
            return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
        }

        @Override
        protected int getLightColor(float partialTick) {
            return floorBlockLight(super.getLightColor(partialTick), 4);
        }
    }

    private static final class BloodMist extends TextureSheetParticle {
        private final float maxAlpha;

        private BloodMist(ClientLevel level, double x, double y, double z,
                          double dx, double dy, double dz, SpriteSet sprites) {
            super(level, x, y, z, dx, dy, dz);
            this.xd = dx * 0.25 + (random.nextDouble() - 0.5) * 0.008;
            this.yd = dy > 0.001 ? dy : (0.0035 + random.nextDouble() * 0.004);
            this.zd = dz * 0.25 + (random.nextDouble() - 0.5) * 0.008;
            this.lifetime = 46 + random.nextInt(30);
            this.quadSize = 0.16F + random.nextFloat() * 0.10F;
            this.maxAlpha = 0.26F + random.nextFloat() * 0.12F;
            this.friction = 0.975F;
            this.hasPhysics = false;
            this.alpha = 0.0F;
            setColor(0.68F + random.nextFloat() * 0.16F, 0.08F, 0.12F);
            pickSprite(sprites);
        }

        @Override
        public void tick() {
            super.tick();
            float progress = this.age / (float) Math.max(1, this.lifetime);
            this.alpha = this.maxAlpha * Mth.sin(progress * Mth.PI);
            this.quadSize += 0.0045F;
            this.yd *= 0.975;
        }

        @Override
        public ParticleRenderType getRenderType() {
            return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
        }

        @Override
        protected int getLightColor(float partialTick) {
            return floorBlockLight(super.getLightColor(partialTick), 4);
        }
    }

    private record FairySparkleProvider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level,
                                       double x, double y, double z, double dx, double dy, double dz) {
            return new FairySparkle(level, x, y, z, dx, dy, dz, sprites);
        }
    }

    private record FairyPetalProvider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level,
                                       double x, double y, double z, double dx, double dy, double dz) {
            return new FairyPetal(level, x, y, z, dx, dy, dz, sprites);
        }
    }

    private record BloodBubbleProvider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level,
                                       double x, double y, double z, double dx, double dy, double dz) {
            return new BloodBubble(level, x, y, z, dx, dy, dz, sprites);
        }
    }

    private record BloodDropletProvider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level,
                                       double x, double y, double z, double dx, double dy, double dz) {
            return new BloodDroplet(level, x, y, z, dx, dy, dz, sprites);
        }
    }

    private record BloodMistProvider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level,
                                       double x, double y, double z, double dx, double dy, double dz) {
            return new BloodMist(level, x, y, z, dx, dy, dz, sprites);
        }
    }

    private PortalParticles() {}
}
