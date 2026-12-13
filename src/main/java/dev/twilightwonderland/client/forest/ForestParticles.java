package dev.twilightwonderland.client.forest;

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
 * Ambient Magic Forest client particles:
 * <ul>
 *   <li>{@link WonderlandParticles#FOREST_FIREFLY}: long-lived, gently meandering warm golden and
 *       moonlit-aqua fairy motes hovering between twilight tree trunks.</li>
 *   <li>{@link WonderlandParticles#FOREST_PETAL}: delicate fluttering petals drifting downward from
 *       enchanted forest canopies.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ForestParticles {
    @SubscribeEvent
    public static void register(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(WonderlandParticles.FOREST_FIREFLY.get(), ForestFireflyProvider::new);
        event.registerSpriteSet(WonderlandParticles.FOREST_PETAL.get(), ForestPetalProvider::new);
    }

    private static int floorBlockLight(int packedLight, int minBlockLight) {
        int block = Math.max(LightTexture.block(packedLight), minBlockLight);
        int sky = LightTexture.sky(packedLight);
        return LightTexture.pack(block, sky);
    }

    private static final class ForestFirefly extends TextureSheetParticle {
        private final float baseSize;
        private final float phaseX;
        private final float phaseY;
        private final float phaseZ;
        private final float pulseSpeed;
        private final float wanderFreq;
        private final float wanderAmp;

        private ForestFirefly(ClientLevel level, double x, double y, double z,
                              double dx, double dy, double dz, SpriteSet sprites) {
            super(level, x, y, z, 0.0D, 0.0D, 0.0D);
            this.xd = dx * 0.35D;
            this.yd = dy * 0.35D;
            this.zd = dz * 0.35D;
            this.lifetime = 95 + random.nextInt(70);
            this.baseSize = 0.068F + random.nextFloat() * 0.058F;
            this.quadSize = 0.01F;
            this.phaseX = random.nextFloat() * Mth.TWO_PI;
            this.phaseY = random.nextFloat() * Mth.TWO_PI;
            this.phaseZ = random.nextFloat() * Mth.TWO_PI;
            this.pulseSpeed = 0.14F + random.nextFloat() * 0.12F;
            this.wanderFreq = 0.055F + random.nextFloat() * 0.035F;
            this.wanderAmp = 0.009F + random.nextFloat() * 0.008F;
            this.hasPhysics = false;
            this.friction = 0.985F;

            // Warm storybook golden fireflies dominate, accented by ivory starlight & moonlit aqua-lavender
            float roll = random.nextFloat();
            if (roll < 0.56F) {
                setColor(1.0F, 0.86F + random.nextFloat() * 0.08F, 0.42F + random.nextFloat() * 0.18F); // warm lantern gold
            } else if (roll < 0.78F) {
                setColor(1.0F, 0.96F, 0.78F); // champagne starlight
            } else if (roll < 0.91F) {
                setColor(0.70F, 0.95F, 1.0F); // fairy moonlit aqua
            } else {
                setColor(0.88F, 0.76F, 1.0F); // soft twilight lavender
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
            float t = this.age * this.wanderFreq;
            this.x += this.xd + Math.cos(t + this.phaseX) * this.wanderAmp;
            this.y += this.yd + Math.sin(t * 1.15F + this.phaseY) * (this.wanderAmp * 0.55F) + 0.0018D;
            this.z += this.zd + Math.sin(t * 0.92F + this.phaseZ) * this.wanderAmp;
            this.xd *= this.friction;
            this.yd *= this.friction;
            this.zd *= this.friction;

            float progress = this.age / (float) this.lifetime;
            float fadeIn = Mth.clamp(progress / 0.18F, 0.0F, 1.0F);
            float fadeOut = Mth.clamp((1.0F - progress) / 0.24F, 0.0F, 1.0F);
            float envelope = Math.min(fadeIn, fadeOut);
            float twinkle = 0.62F + 0.38F * Mth.sin(this.age * this.pulseSpeed + this.phaseX);
            this.quadSize = this.baseSize * (0.78F + 0.28F * twinkle) * Math.min(1.0F, envelope * 1.25F);
            this.alpha = Mth.clamp(envelope * (0.68F + 0.32F * twinkle), 0.0F, 0.95F);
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

    private static final class ForestPetal extends TextureSheetParticle {
        private final float phase;
        private final float swayFreq;
        private final float spinRate;
        private final double driftX;
        private final double driftZ;
        private int groundAge = -1;

        private ForestPetal(ClientLevel level, double x, double y, double z,
                            double dx, double dy, double dz, SpriteSet sprites) {
            super(level, x, y, z, 0.0D, 0.0D, 0.0D);
            this.driftX = dx != 0.0D ? dx : (random.nextDouble() - 0.5D) * 0.014D;
            this.driftZ = dz != 0.0D ? dz : (random.nextDouble() - 0.5D) * 0.014D;
            this.yd = dy < -0.001D ? dy : -(0.012D + random.nextDouble() * 0.012D);
            this.lifetime = 90 + random.nextInt(55);
            this.quadSize = 0.060F + random.nextFloat() * 0.042F;
            this.phase = random.nextFloat() * Mth.TWO_PI;
            this.swayFreq = 0.08F + random.nextFloat() * 0.05F;
            this.spinRate = (random.nextBoolean() ? 1.0F : -1.0F) * (0.04F + random.nextFloat() * 0.045F);
            this.roll = random.nextFloat() * Mth.TWO_PI;
            this.oRoll = this.roll;
            this.hasPhysics = true;

            float rollTone = random.nextFloat();
            if (rollTone < 0.44F) {
                setColor(0.97F, 0.94F, 0.85F); // damp ivory storybook page fleck
            } else if (rollTone < 0.72F) {
                setColor(0.76F, 0.88F, 0.98F); // faded Alice-blue ribbon shred
            } else if (rollTone < 0.90F) {
                setColor(0.98F, 0.97F, 0.96F); // white rose petal
            } else {
                setColor(0.86F, 0.22F, 0.28F); // wet crimson paint-rose petal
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
            if (this.onGround) {
                if (this.groundAge < 0) this.groundAge = this.age;
                int rested = this.age - this.groundAge;
                if (rested >= 20) {
                    this.remove();
                    return;
                }
                this.alpha = 0.82F * (1.0F - rested / 20.0F);
                return;
            }

            float flutter = Mth.sin(this.age * this.swayFreq + this.phase);
            this.xd = this.driftX + flutter * 0.015D;
            this.zd = this.driftZ + Mth.cos(this.age * this.swayFreq * 0.82F + this.phase) * 0.015D;
            double fallY = this.yd + Mth.cos(this.age * this.swayFreq * 1.35F + this.phase) * 0.0035D;
            this.move(this.xd, fallY, this.zd);
            this.roll += this.spinRate * (0.6F + 0.55F * Math.abs(flutter));

            float fadeIn = Mth.clamp(this.age / 12.0F, 0.0F, 1.0F);
            float fadeOut = Mth.clamp((this.lifetime - this.age) / 22.0F, 0.0F, 1.0F);
            this.alpha = 0.86F * Math.min(fadeIn, fadeOut);
        }

        @Override
        public ParticleRenderType getRenderType() {
            return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
        }

        @Override
        protected int getLightColor(float partialTick) {
            return floorBlockLight(super.getLightColor(partialTick), 11);
        }
    }

    private record ForestFireflyProvider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level,
                                       double x, double y, double z, double dx, double dy, double dz) {
            return new ForestFirefly(level, x, y, z, dx, dy, dz, sprites);
        }
    }

    private record ForestPetalProvider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level,
                                       double x, double y, double z, double dx, double dy, double dz) {
            return new ForestPetal(level, x, y, z, dx, dy, dz, sprites);
        }
    }

    private ForestParticles() {}
}
